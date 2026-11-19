// JNI bridge minimal llama.cpp v1.0.0 untuk parser Qwen3 Nano Money.
//
// Sengaja TIDAK memakai library `common` (arg parsing, chat template jinja):
// prompt sudah dirakit persis format training di Kotlin (Qwen3Prompt), jadi
// native hanya tokenize -> decode -> sample greedy -> kembalikan string.
// Satu sesi per handle; Kotlin (Qwen3Engine) yang memegang Mutex supaya tidak
// ada dua generate bersamaan.
#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cstring>
#include <string>
#include <vector>
#include <unistd.h>
#include <ctime>
#include <sched.h>
#include <cstdio>
#include <dirent.h>

#include "llama.h"
#include "ggml-cpu.h"

#define TAG "NanoMoneyLLM"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

constexpr int BATCH_SIZE = 512;

struct Session {
    llama_model * model = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_context * ctx = nullptr;
    llama_sampler * sampler = nullptr;
    int n_ctx = 0;
    std::vector<llama_token> prev_tokens; // untuk KV prefix cache antar pesan
};

void android_log_callback(ggml_log_level level, const char * text, void * /*user*/) {
    if (level < GGML_LOG_LEVEL_WARN) return; // buang spam INFO/DEBUG (dump tensor ribuan baris)
    int prio = ANDROID_LOG_INFO;
    if (level == GGML_LOG_LEVEL_ERROR) prio = ANDROID_LOG_ERROR;
    else if (level == GGML_LOG_LEVEL_WARN) prio = ANDROID_LOG_WARN;
    __android_log_write(prio, TAG, text);
}

double now_sec() {
    timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double) ts.tv_sec + (double) ts.tv_nsec * 1e-9;
}

int pick_threads() {
    // big.LITTLE (mis. Helio G90T 2xA76+6xA55): 2 thread cenderung terkunci di
    // core besar; 4 thread bisa jatuh ke A55 yang jauh lebih lambat. Angka t/s
    // dicatat di log "perf:" untuk membandingkan.
    const long n = sysconf(_SC_NPROCESSORS_ONLN);
    return (int) std::max(1L, std::min(2L, n));
}

// Pin thread pemanggil ke core "besar" (cpu_capacity EAS maksimum; Helio G90T:
// cpu6,7 A76=1024 vs cpu0-5 A55=435). Worker OpenMP dibuat oleh thread ini saat
// decode pertama dan mewarisi affinity mask-nya, jadi cukup pin thread pemanggil;
// thread UI/Render tidak terganggu.
bool big_core_set(cpu_set_t * set, int * nbig) {
    int caps[16];
    int ncpu = 0, maxcap = 0;
    for (int c = 0; c < 16; c++) {
        char path[96];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", c);
        FILE * f = fopen(path, "r");
        if (!f) break;
        int cap = 0;
        if (fscanf(f, "%d", &cap) != 1) cap = 0;
        fclose(f);
        caps[ncpu++] = cap;
        if (cap > maxcap) maxcap = cap;
    }
    if (ncpu == 0 || maxcap == 0) return false;
    CPU_ZERO(set);
    *nbig = 0;
    for (int c = 0; c < ncpu; c++) {
        if (caps[c] == maxcap) { CPU_SET(c, set); (*nbig)++; }
    }
    return *nbig > 0 && *nbig < ncpu; // CPU homogen: tidak perlu pin
}

void pin_to_big_cores() {
    cpu_set_t set;
    int nbig = 0;
    if (!big_core_set(&set, &nbig)) return;
    if (sched_setaffinity(0, sizeof(set), &set) == 0) {
        LOGI("thread inference di-pin ke %d core besar", nbig);
    }
}

// Tanpa OpenMP, worker threadpool ggml dibuat saat llama_init (bukan saat
// decode), jadi tidak mewarisi mask thread pemanggil generate. Pin semua
// thread proses saat load. Thread UI ikut ter-pin ke core besar — trade-off
// trial: sedikit jank UI saat inference, tapi inference tidak jatuh ke A55.
void pin_all_threads_to_big_cores() {
    cpu_set_t set;
    int nbig = 0;
    if (!big_core_set(&set, &nbig)) return;
    DIR * d = opendir("/proc/self/task");
    if (!d) return;
    int pinned = 0;
    struct dirent * e;
    while ((e = readdir(d)) != nullptr) {
        if (e->d_name[0] == '.') continue;
        const pid_t tid = (pid_t) atoi(e->d_name);
        if (sched_setaffinity(tid, sizeof(set), &set) == 0) pinned++;
    }
    closedir(d);
    LOGI("pin %d thread ke %d core besar (capacity maksimum)", pinned, nbig);
}

// Decode token per potongan BATCH_SIZE; logits hanya untuk token terakhir.
bool decode_chunks(Session * s, const std::vector<llama_token> & tokens, int start_pos) {
    llama_batch batch = llama_batch_init(BATCH_SIZE, 0, 1);
    bool ok = true;
    for (size_t i = 0; i < tokens.size(); i += BATCH_SIZE) {
        const int n = (int) std::min((size_t) BATCH_SIZE, tokens.size() - i);
        batch.n_tokens = n;
        for (int j = 0; j < n; j++) {
            batch.token[j]   = tokens[i + j];
            batch.pos[j]     = start_pos + (int) i + j;
            batch.n_seq_id[j] = 1;
            batch.seq_id[j][0] = 0;
            batch.logits[j]  = (i + j == tokens.size() - 1) ? 1 : 0;
        }
        if (llama_decode(s->ctx, batch) != 0) {
            LOGE("llama_process gagal saat prompt (chunk %zu)", i);
            ok = false;
            break;
        }
    }
    llama_batch_free(batch);
    return ok;
}

std::string token_piece(const llama_vocab * vocab, llama_token id) {
    char buf[256];
    int n = llama_token_to_piece(vocab, id, buf, sizeof(buf), 0, true);
    if (n < 0) {
        std::string big(-n, '\0');
        n = llama_token_to_piece(vocab, id, big.data(), (int) big.size(), 0, true);
        if (n < 0) return "";
        return big.substr(0, n);
    }
    return std::string(buf, n);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_data_local_Qwen3Engine_nativeLoad(JNIEnv * env, jobject, jstring jpath, jint nCtx) {
    llama_log_set(android_log_callback, nullptr);
    llama_backend_init();
    LOGI("cpu features: neon=%d dotprod=%d i8mm=%d fp16=%d",
         ggml_cpu_has_neon(), ggml_cpu_has_dotprod(), ggml_cpu_has_matmul_int8(), ggml_cpu_has_fp16_va());

    const char * path = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0; // CPU-only: laptop/HP target tidak pakai GPU native
    // mmap=false: seluruh bobot dibaca ke heap saat load. Dengan mmap, halaman
    // file model (terutama tensor q6_K spt lm_head) di-evict kernel saat RAM
    // tertekan -> dibaca ulang dari flash tiap token -> tg jatuh ke ~2 t/s
    // (terukur di Redmi Note 8 Pro; bench standalone tanpa tekanan = 26 t/s).
    mp.load_mode = LLAMA_LOAD_MODE_NONE; // baca bobot ke heap, tanpa mmap
    llama_model * model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!model) {
        LOGE("gagal load model");
        llama_backend_free();
        return 0;
    }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = BATCH_SIZE;
    cp.n_ubatch = BATCH_SIZE;
    cp.n_threads = pick_threads();
    cp.n_threads_batch = cp.n_threads;
    // KV tetap f16 (default). q8_0 TERUKUR: generasi +40% (5->7 t/s) TAPI
    // prefill batch 2.8x lebih lambat (19.5->55s) di CPU FA G90T -> cold
    // start 63s. Tidak seimbang; boost generasi datang dari Q4_0 saja.
    llama_context * ctx = llama_init_from_model(model, cp);
    if (!ctx) {
        LOGE("gagal init context");
        llama_model_free(model);
        llama_backend_free();
        return 0;
    }

    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_greedy());

    auto * s = new Session();
    s->model = model;
    s->vocab = llama_model_get_vocab(model);
    s->ctx = ctx;
    s->sampler = smpl;
    s->n_ctx = (int) llama_n_ctx(ctx);
    LOGI("model siap: n_ctx=%d threads=%d", s->n_ctx, cp.n_threads);
    // JANGAN pin semua thread: 61 thread app (UI/Render/Firebase) ikut ter-pin
    // ke 2 core besar -> berebut dengan prefill (cold 51s vs 19s terukur).
    // Cukup pin thread pemanggil generate; worker OMP mewarisi mask-nya.
    return (jlong) s;
}

JNIEXPORT jstring JNICALL
Java_com_example_data_local_Qwen3Engine_nativeGenerate(JNIEnv * env, jobject, jlong handle,
                                                       jstring jprompt, jint maxNewTokens) {
    auto * s = (Session *) handle;
    if (!s || !s->ctx) return nullptr;
    pin_to_big_cores();

    const char * prompt = env->GetStringUTFChars(jprompt, nullptr);
    const int len = (int) strlen(prompt);
    // add_special=true (BOS hanya ditambah bila vocab memang minta),
    // parse_special=true supaya <|im_start|>/<|im_end|> jadi token khusus.
    int n_needed = llama_tokenize(s->vocab, prompt, len, nullptr, 0, true, true);
    if (n_needed < 0) n_needed = -n_needed;
    std::vector<llama_token> tokens(n_needed);
    const int n_prompt = llama_tokenize(s->vocab, prompt, len, tokens.data(), n_needed, true, true);
    env->ReleaseStringUTFChars(jprompt, prompt);
    if (n_prompt < 0) {
        LOGE("tokenize gagal");
        return nullptr;
    }
    tokens.resize(n_prompt);
    if (n_prompt + maxNewTokens > s->n_ctx) {
        LOGE("prompt %d token + %d output melebihi context %d", n_prompt, maxNewTokens, s->n_ctx);
        return nullptr;
    }

    // KV prefix cache: prompt sistem + tabel tanggal identik antar pesan di
    // hari yang sama. Pakai ulang KV prefix yang sama, decode hanya suffix
    // yang berubah (pesan user). Prefill pesan kedua dst turun dari ~19s ke ~1-2s.
    int common = 0;
    const int maxcmp = (int) std::min(s->prev_tokens.size(), tokens.size());
    while (common < maxcmp && s->prev_tokens[common] == tokens[common]) common++;
    if (common >= n_prompt) common = n_prompt - 1; // sisakan >=1 token utk logits

    const double t0 = now_sec();
    llama_memory_t mem = llama_get_memory(s->ctx);
    if (common > 0) {
        llama_memory_seq_rm(mem, 0, common, -1); // buang KV suffix + sisa generate lama
    } else {
        llama_memory_clear(mem, true);
    }
    const std::vector<llama_token> suffix(tokens.begin() + common, tokens.end());
    if (!decode_chunks(s, suffix, common)) return nullptr;
    s->prev_tokens = tokens;
    const double t1 = now_sec();

    std::string out;
    int n_gen = 0;
    llama_batch batch = llama_batch_init(1, 0, 1);
    batch.n_tokens = 1;
    batch.n_seq_id[0] = 1;
    batch.seq_id[0][0] = 0;
    batch.logits[0] = 1;

    for (int i = 0; i < maxNewTokens; i++) {
        const llama_token id = llama_sampler_sample(s->sampler, s->ctx, -1);
        llama_sampler_accept(s->sampler, id);
        if (llama_vocab_is_eog(s->vocab, id)) break;
        out += token_piece(s->vocab, id);
        n_gen++;
        batch.token[0] = id;
        batch.pos[0] = n_prompt + i;
        if (llama_decode(s->ctx, batch) != 0) {
            LOGE("decode token ke-%d gagal", i);
            break;
        }
    }
    llama_batch_free(batch);
    const double t2 = now_sec();
    const double pp = t1 - t0, tg = t2 - t1;
    LOGI("perf: prompt %d tok (cache %d), prefill %.2fs (%.1f t/s), gen %d tok, %.2fs (%.1f t/s)",
         n_prompt, common, pp, pp > 0 ? (n_prompt - common) / pp : 0.0, n_gen, tg, tg > 0 ? n_gen / tg : 0.0);
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_example_data_local_Qwen3Engine_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto * s = (Session *) handle;
    if (!s) return;
    if (s->sampler) llama_sampler_free(s->sampler);
    if (s->ctx) llama_free(s->ctx);
    if (s->model) llama_model_free(s->model);
    delete s;
    llama_backend_free();
}

} // extern "C"
