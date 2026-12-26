package com.example.ui.config

/**
 * Alias tugas AI yang dikirim aplikasi ke Cloudflare Worker.
 *
 * Nilai di sini BUKAN id model provider tertentu. Worker memetakannya ke
 * provider+model tujuan di `cloudflare-worker/src/providers.js`, perubahan
 * penyedia memerlukan persetujuan baru lewat kebijakan aktif. Nama alias harus
 * tetap sinkron dengan kunci routing di `getProviderRoutes` file tersebut.
 */
object AiModelConfig {

    /** Alias chat teks. */
    const val CHAT_MODEL = "nano-chat"

    /** Alias pembaca struk; dipisah supaya provider/model vision bisa beda. */
    const val RECEIPT_MODEL = "nano-receipt"

    /**
     * Batas waktu satu percobaan di sisi aplikasi.
     *
     * Worker membatasi total rantainya sendiri (~16 detik), jadi batas ini
     * hanya jaring pengaman agar layar tidak menggantung.
     */
    const val ATTEMPT_TIMEOUT_MS = 20_000L

    /** Alias yang benar-benar dikirim aplikasi untuk chat: satu saja. */
    fun modelsToTry(): List<String> = listOf(CHAT_MODEL)

    /** Alias yang benar-benar dikirim aplikasi untuk struk: satu saja. */
    fun receiptModelsToTry(): List<String> = listOf(RECEIPT_MODEL)
}
