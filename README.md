# 💸 Catbit — Catat Keuangan Semudah Chat Teman

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white&style=for-the-badge)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white&style=for-the-badge)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/UI_Framework-Jetpack_Compose-4285F4?logo=jetpackcompose&logoColor=white&style=for-the-badge)](https://developer.android.com/jetpack/compose)
[![Database](https://img.shields.io/badge/Database-Room_SQLite-005C84?logo=sqlite&logoColor=white&style=for-the-badge)](https://developer.android.com/training/data-storage/room)

**Catbit** adalah asisten pencatat keuangan pintar berbasis Android yang dirancang dengan antarmuka modern, intuitif, dan responsif menggunakan **Jetpack Compose** dan **Material Design 3**.

Aplikasi ini mendisrupsi cara pencatatan keuangan manual konvensional dengan menghadirkan fitur **AI Chat-to-Track**—memungkinkan pengguna mencatat setiap pemasukan dan pengeluaran secara kasual seolah mengirimkan pesan teks kepada asisten pribadi atau melakukan pemotretan struk belanja fisik secara presisi!

Catbit menyediakan AI Lokal untuk teks dan AI Cloud untuk teks dan foto struk. Dialog izin AI Cloud menjelaskan penyedia, model, dan kebijakan pemrosesan yang berlaku.

---

## 🎨 Tema Visual: Editorial Cream
Catbit kini memakai tema visual **Editorial Cream** yang terang, hangat, dan terinspirasi tata letak editorial:
* **Cream Canvas**: Latar krem terang dengan tinta gelap, tipografi serif, garis rambut, serta struktur bezel yang menjaga hierarki informasi tetap tenang dan mudah dibaca.
* **Editorial Components**: Tombol, pil pilihan, dialog, kolom isian, dan navigasi mengikuti bentuk, jarak, serta warna dari sistem visual editorial.
* **Warm Accent**: Aksen **Burnt Orange** dipakai untuk aksi dan perhatian, sementara tinta gelap menjaga kontras dan keterbacaan.

---

## ✨ Fitur aplikasi

> AI Cloud memerlukan akses yang diaktifkan pengelola Worker dan persetujuan pengguna.

### 💬 1. Asisten AI — AI Cloud & AI Lokal
* **AI Cloud** memproses teks dan foto melalui Cloudflare Worker. Pengelola mengatur provider, model dan kuota di server.
* **Lapisan Aturan Deterministik**: Arah uang, nominal, item, dan kategori diperiksa ulang oleh aturan aplikasi (kata kerja masuk/keluar, nama kategori milik user) sehingga hasilnya konsisten dan bisa diuji di JVM.
* **Kemampuan Multimodal OCR**: Unggah atau potret struk fisik Anda. AI melakukan pemindaian semantik (*Optical Character Recognition*) untuk mendeteksi item belanja dan nominal akhir secara instan.
* **Keamanan URL Endpoint & Multi-Model**: Mendukung peralihan model AI secara aman (seperti `gemma-4-31b-it` dan `gemini-3.5-flash-lite`) tanpa membocorkan infrastruktur serverless utama Anda.

### 🤖 1b. AI Lokal — Qwen3-0.6B On-Device
* **Nama model tidak tampil di UI**: aplikasi hanya menyebut **AI Cloud** dan **AI Lokal**; nama model, ukuran file, dan detail teknis lain hanya ada di kode serta dokumentasi ini.
* **Model khusus transaksi**: Fine-tune Qwen3-0.6B (GGUF Q4_K_M, 396,7 MB) yang dilatih hanya untuk empat field: `a` (nominal), `t` (`i`/`e`), `c` (kategori), dan `d` (deskripsi). Tanggal memakai hari saat input dan catatan memakai teks asli pesan kamu — keduanya diisi aplikasi, bukan model.
* **Nominal lebih akurat**: Angka diambil dari teks oleh `AmountReader` (regex) bila jumlah nominal cocok dengan jumlah transaksi; model dipakai sebagai cadangan. Jadi "2 juta" terbaca `2000000`, bukan `2000`.
* **Warm-up saat aplikasi dibuka**: Model dimuat dan prompt sistem di-prefill lebih awal (1,5 dtk setelah layar utama siap), sehingga pesan pertama hanya membayar sisa pesan user. Tanpa warm-up, pesan pertama menanggung load model ±7 dtk + prefill ±5 dtk.
* **Privat & cepat**: Berjalan lewat binding JNI ke `llama.cpp` dengan 2 thread pada core besar. Terukur: Redmi Note 10 Pro pesan pertama **±3,9 dtk** (dari ±8,9 dtk), Redmi Note 8 Pro **±3,1 dtk**.
* **Batas akurasi yang jujur**: Model kecil di perangkat belum seakurat AI Cloud. Model dilatih dengan kategori bawaan, jadi kategori buatan user belum dikenali dengan baik dan hasilnya sering jatuh ke kategori bawaan atau "Lainnya". Keterbatasan ini juga dinyatakan ke user di dialog info tab Chat.
* **Model tidak dibundel**: APK tetap ringan. Model diunduh on-demand dari GitHub Releases dan diverifikasi SHA-256 sebelum dipakai. Ganti mode kapan saja lewat preferensi `ai_engine` (`gemini` / `qwen3`).

### 📈 2. Real-Time Dashboard & Batas Anggaran (Budgets)
* **Glow Metric Cards**: Panel informasi dinamis yang memetakan akumulasi saldo, total pendapatan, dan total pengeluaran secara akurat dalam rupiah.
* **Sistem Rollover Saldo Akumulatif (Balance Carryover)**: Saldo total dihitung secara kumulatif dari seluruh transaksi historis hingga akhir bulan terpilih, sehingga saldo dari bulan sebelumnya otomatis terbawa (rollover) ketika berpindah ke bulan baru.
* **Batas Anggaran Bulanan (Monthly Limit)**: Menetapkan batas atas total pengeluaran Anda.
* **Anggaran Khusus Kategori (Category Limits)**: Mengontrol pengeluaran di bawah sektor atau kategori spesifik (Makanan, Belanja, Hiburan, dll.) lengkap dengan indikator grafis berupa persentase pemakaian dan pemberitahuan batas kritis.

### 🏷️ 2b. Kategori & Input Nominal yang Konsisten
* **Rename kategori merambat ke riwayat**: ID kategori tetap stabil, jadi rename langsung memperbarui nama di semua transaksi aktif—termasuk transaksi lama yang belum punya `categoryId` (dicocokkan lewat tipe + nama lama). Anggaran tetap tertaut karena disimpan per `categoryId`.
* **Repair data migrasi v8 → v9**: transaksi yang masih menyimpan nama bawaan lama (`Makanan`, `Tagihan`) diperbaiki otomatis saat aplikasi dibuka, termasuk bila kategorinya sudah di-rename lagi oleh user.
* **Hapus kategori atomik**: soft delete kategori, pemindahan transaksi ke kategori pengganti, dan pencabutan anggaran berjalan dalam satu transaksi Room—gagal di tengah berarti tidak ada perubahan setengah jalan.
* **Isian nominal konsisten**: form transaksi, chat, item struk, batas anggaran, dan transaksi rutin hanya menerima digit; tempelan seperti `Rp 50.000` dibersihkan, pemisah ribuan mengikuti locale, kursor tidak melompat saat menyunting di tengah, dan batas 12 digit mengikuti `MAX_AMOUNT`.

### 📄 3. Ekspor Laporan PDF Profesional
* **Android Native Canvas Generator**: Menghasilkan dokumen laporan fisik berformat `.pdf` berkualitas tinggi tanpa ketergantungan library pihak ketiga yang besar.
* **Sinkronisasi Filter Aktif**: Data finansial yang diekspor disesuaikan secara dinamis dengan filter aktif pada UI (pilihan rentang tanggal atau filter kategori khusus) guna menjamin kesesuaian dokumen yang diunduh.

### 💾 4. Sampah (Arsip Transaksi Terhapus)
* **Soft Delete**: Transaksi yang dihapus tidak benar-benar hilang. Database hanya menandai `isDeleted = 1`, sehingga data masih utuh dan bisa dikembalikan kapan saja.
* **Tab Sampah**: Berada di dalam tab **Simpan**. Berisi seluruh transaksi yang pernah dihapus, lengkap dengan tombol **PULIHKAN** per item maupun **PULIHKAN SEMUA**.
* **Kosongkan Sampah**: Penghapusan permanen tersedia dengan dialog konfirmasi karena tidak bisa dibatalkan.
* **Sinkron ke Cloud**: Setiap transaksi yang dipulihkan langsung diunggah ulang ke Firestore dengan `isDeleted = false` agar tidak terhapus kembali oleh sinkronisasi.

### ☁️ 5. Sinkronisasi Cloud & Pencadangan
* **Sinkronisasi Realtime (Firestore)**: Data tersinkron antar perangkat yang terhubung ke akun Google yang sama. Saat terjadi konflik, versi dengan `updatedAt` terbaru yang menang, bukan otomatis versi cloud.
* **Export / Import Excel & PDF**: Ekspor data ke berkas `.csv` dan laporan `.pdf`, serta impor kembali dari berkas `.csv`.
* **Backup Database Lokal (fitur tersembunyi)**: UI pencadangan ke penyimpanan internal dinonaktifkan lewat flag `SHOW_LOCAL_BACKUP_UI` di `DatabaseBackupSection.kt`. Kode dan parameternya tetap utuh; cukup ubah flag tersebut menjadi `true` untuk menghidupkan kembali.
* **Snapshot Konsisten (VACUUM INTO)**: Database berjalan pada journal mode WAL, di mana transaksi terbaru bisa berada di file `-wal` dan tidak ikut ter-copy. Cadangan memakai `VACUUM INTO` agar menghasilkan snapshot lengkap tanpa harus menutup database.

### 🛡️ 6. Proteksi Keamanan Berlapis (Security Compliance)
* **Root & Emulator Detection**: Mencegah jalannya aplikasi pada perangkat yang telah di-root atau lingkungan emulator tidak aman untuk menghindari eksploitasi data finansial.
* **API Protection**: Cloudflare Worker memverifikasi token Firebase dari Android sebelum memanggil provider AI.
* **Screen Capture Prevention (Remote Config Managed)**: Melarang sistem Android melakukan tangkapan layar (*screenshot*) atau perekaman layar guna menghindari kebocoran data finansial sensitif. Fitur pencegahan ini dapat dinyalakan atau dimatikan (*ON/OFF*) secara dinamis dari jauh melalui parameter `"prevent_screenshot"` di Firebase Remote Config.

---

## 🛠️ Arsitektur & Tech Stack

Catbit diimplementasikan menggunakan arsitektur modular yang direkomendasikan Google (**MVVM + Clean Architecture + State-Driven UI**):

| Komponen | Teknologi | Keterangan |
| :--- | :--- | :--- |
| **Pondasi Bahasa** | Kotlin (100%) | Null-safe, ekspresif, dan performa tinggi dengan Coroutines & Flow. |
| **Arsitektur UI** | Jetpack Compose | Deklaratif toolkit modern berbasis Material Design 3. |
| **Navigation** | Kotlinx Serialization | Navigasi aman berbasis objek tipe data asli (`@Serializable`). |
| **Data Engine** | Room + SQLCipher | Room untuk storage modular dengan validasi query waktu compile, SQLCipher untuk enkripsi database. |
| **API Client** | Retrofit 2 & OkHttp3 | Pengiriman data terstruktur dengan interceptor header dinamis. |
| **AI Cloud** | Cloudflare Worker | Pengaturan provider, kuota, dan persetujuan pengguna. |
| **AI Lokal** | llama.cpp via JNI (C++) + Qwen3-0.6B GGUF | Engine on-device; model diunduh on-demand dan diverifikasi SHA-256. |
| **Cloud Sync** | Firebase Auth + Firestore | Sinkronisasi antar perangkat dan proteksi biometrik. |
| **Asynchronous** | StateFlow & SharedFlow | Mekanisme transmisi status reaktif antara UI dan ViewModel. |
| **Background Work** | WorkManager | Menjadwalkan sinkronisasi dan pencadangan terjadwal. |

```
📁 app/src/
├── main/
│   ├── cpp/                  # nanomoney_llm.cpp — binding JNI ke llama.cpp
│   └── java/com/example/
│       ├── data/             # Room Entity/DAO/Database, Repositori, model AI
│       │   └── local/        # Qwen3Engine.kt, ModelDownloadManager.kt (unduh + verifikasi SHA)
│       ├── domain/           # Qwen3Prompt.kt, Qwen3TransactionParser.kt, AmountReader.kt
│       ├── ui/               # Compose per-tab + config/Qwen3Config.kt (URL/SHA model)
│       ├── util/             # BackupHelper, FirebaseSyncHelper, security check
│       └── worker/           # SyncWorker sinkronisasi terjadwal
└── test/java/com/example/    # tes parser, prompt, AmountReader, sanitizer
```

---

## Proteksi API key AI Cloud

Android mengirim teks dan foto yang disetujui pengguna ke Cloudflare Worker melalui HTTPS dengan token Firebase. Worker memvalidasi token, memilih provider, dan mengambil kredensial provider dari secret server.

Simpan kunci provider di Worker. Android mengambil alamat Worker dari properti publik `GEMINI_BASE_URL` dan memakai alias `nano-chat` serta `nano-receipt`.

---

## 🚀 Instalasi & Konfigurasi

### Kebutuhan Sistem
* Android Studio Jellyfish (atau versi yang lebih baru)
* JDK 17 atau JDK 21 (build memakai Android Studio JBR)
* Gradle dengan `compileSdk 36`, `targetSdk 36`, `minSdk 26` (Android 8.0 Oreo)
* Source/target compatibility: Java 11
* `applicationId`: `com.aistudio.pencatatkeuangan.nnomny` · `versionName`: 1.0

### Langkah Langkah Pengoperasian
1. **Clone Repositori**:
   ```bash
   git clone https://github.com/SNNN-011/Nano-Money.git
   cd Nano-Money
   ```
2. **Sinkronisasi Modul**:
   Buka direktori proyek Anda menggunakan editor Android Studio Anda, biarkan Gradle melakukan pengunduhan dependensi.
3. **Konfigurasi AI Cloud**:
   Gunakan `.env.example` sebagai referensi pengaturan publik di `local.properties`. Simpan kunci provider di Cloudflare Worker. Untuk staging privat, salin `cloudflare-worker/wrangler.deepseek-staging.example.toml` ke `cloudflare-worker/wrangler.deepseek-staging.toml` dan isi `TESTER_SHA256` secara lokal.
4. **Firebase**. Simpan konfigurasi asli aplikasi produksi di `app/google-services.json` dan staging di `app/src/staging/google-services.json`. Keduanya diabaikan Git. Jangan memakai file contoh atau mencampur project ID.
5. **Model lokal opsional**. Pengguna memilih unduh di Chat (sekitar 397 MB). Ukuran dan SHA-256 diperiksa sebelum dipakai. Untuk produksi, siapkan aset yang diizinkan di repo situs publik sesuai panduan. Tautan repo privat tidak dapat digunakan pengguna umum.
6. **Build & Run**. Pilih `stagingDebug` untuk uji berdampingan. Varian `productionRelease` tidak ditandatangani secara default.
   Hubungkan ponsel Android Anda atau aktifkan Emulator bawaan Studio, tekan **Run (Shift + F10)** untuk mendeploy aplikasi.

---

## 📊 Benchmark & Evaluasi AI Lokal

Angka dari `logcat` pada APK debug, model v6. Warm-up berjalan otomatis 1,5 dtk setelah aplikasi dibuka; kolom "pesan pertama" adalah sisa kerja model setelah warm-up.

| Skenario | Token | Redmi Note 10 Pro (732G) | Redmi Note 8 Pro (G90T) |
| :--- | :--- | :--- | :--- |
| Warm-up (load model + prefill sistem) | 354–376 | 14,3 s | 8,6–10,1 s |
| Cache prefix saat pesan asli | — | 347/360 | 369/382 |
| Pesan pertama sesudah warm-up | 29–33 | 0,83 s + 3,09 s ≈ **3,9 s** | 0,57 s + 2,52 s ≈ **3,1 s** |
| Warm transaksi tunggal | 29–30 | 3,6–4,0 s | — |
| Warm multi-transaksi | 35 | 4,1 s | — |

Kecepatan decode berbeda antar perangkat (10 Pro ~8–9 tok/dtk, 8 Pro ~13 tok/dtk), jadi setelah warm-up pun waktu jawaban tetap ditentukan panjang keluaran model. Warm-up juga hanya mempercepat pesan pertama.

Evaluasi holdout 400 sample: JSON valid **100%**, nominal **98,66%**, arah uang **98,21%**, kategori **94,87%**, deskripsi **87,28%**, exact match **77,75%**. Rata-rata generasi 32 token (v5: ~58 token).

Reproduksi di Kaggle:
* [Kernel training v6](https://www.kaggle.com/code/yasin154645/nanomoney-sft-v6-train)
* [Kernel evaluasi v6](https://www.kaggle.com/code/yasin154645/nanomoney-v6-eval) — berisi `eval_report_v6.json` dan prediksi per sample
* [Dataset v6](https://www.kaggle.com/datasets/yasin154645/nanomoney-sft-v6)

---

## Lisensi

Nano Money dilisensikan dengan [Apache License 2.0](LICENSE). Lisensi ini mengizinkan penggunaan, modifikasi, dan distribusi, termasuk untuk tujuan komersial, sesuai ketentuan lisensi.

---

## 🤝 Kontribusi & Dukungan

Laporan permasalahan (*bug reports*) dan saran perbaikan fitur dipersilakan melingkupi:
* Pengayaan representasi grafik analisis visual lainnya pada tab Analisis.
* Peningkatan performa render Canvas PDF untuk tabel bernominal baris ganda.
* Pengoptimalan pola translasi asisten chat AI multibahasa.

*Didesain dengan kepatuhan kode ketat dan visual bernilai seni tinggi demi ketenangan perencanaan finansial Anda sehari-hari.* 💸🚀
