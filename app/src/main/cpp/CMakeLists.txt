cmake_minimum_required(VERSION 3.22.1)
project("nanomoney_llm" LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# llama.cpp di-fetch saat configure (shallow, tag pinned v1.0.0 — rilis stabil
# yang dipakai referensi examples/llama.android). Sumber tidak di-vendor ke repo
# supaya checkout app tetap ringan; build pertama butuh internet ±20 MB.
include(FetchContent)
FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG        v1.0.0
    GIT_SHALLOW    TRUE
)

# Build statis: ggml + llama masuk ke satu libnanomoney_llm.so, jadi tidak ada
# urutan load backend dinamis yang harus diurus dari Kotlin.
set(LLAMA_BUILD_APP       OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON    ON  CACHE BOOL "" FORCE) # diperlukan llama-bench (tools)
set(LLAMA_BUILD_TESTS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES  OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS     ON  CACHE BOOL "" FORCE) # sementara: llama-bench untuk ukur t/s di device
set(LLAMA_OPENSSL         OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE           OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL       OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE        OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS     OFF CACHE BOOL "" FORCE)

# Kernel ARM teroptimasi untuk trial di Redmi Note 8 Pro (Helio G90T: A76+A55,
# armv8.2-a + dotprod; i8mm TIDAK didukung A76 jadi tidak diaktifkan).
# Tanpa GGML_CPU_ARM_ARCH, build baseline armv8-a membuat kernel repack/dotprod
# mati (log device: "cannot be used with preferred buffer type CPU_REPACK").
# Catatan produksi: flag ini membuat APK butuh CPU armv8.2+; untuk distribusi
# luas nanti pindah ke GGML_CPU_ALL_VARIANTS + GGML_BACKEND_DL (dispatch runtime).
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_SYSTEM_ARCH "ARM" CACHE STRING "" FORCE)
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod" CACHE STRING "" FORCE)
    set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
    # OpenMP ON: threadpool ggml (OFF) terbukti +40% generasi TAPI prefill
    # batch besar 2.6x lebih lambat (51s vs 19s, terukur di G90T). OpenMP
    # menang overall; worker OMP di-fork dari thread pemanggil yang di-pin.
    set(GGML_OPENMP ON CACHE BOOL "" FORCE)
endif()

FetchContent_MakeAvailable(llama_cpp)

add_library(nanomoney_llm SHARED nanomoney_llm.cpp)
target_include_directories(nanomoney_llm PRIVATE
    ${llama_cpp_SOURCE_DIR}/include
    ${llama_cpp_SOURCE_DIR}/ggml/include)
target_link_libraries(nanomoney_llm llama android log)
