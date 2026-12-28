> Catatan historis. [Hasil final beta dan integrasi staging](finalisasi-tahap-10.md) memperbarui status pengujian di bawah ini.

> [Hasil terbaru setelah optimasi](optimasi-tahap-10.md) memuat pengujian lanjutan, risiko RAM, dan status integrasi.

> **Pembaruan 28 Desember.** [Hasil fisik Redmi dan 150 cold start](redmi-tahap-10.md) menggantikan status perangkat dan benchmark awal di bawah ini.

# Catbit Tahap 10 — audit independen Android

**Belum siap rilis.** Dua cacat fungsional terbukti dan diperbaiki di worktree. Bukti lokal belum menutup uji Redmi, integrasi nonproduksi dua HP dan performa rilis. Tidak ada login, transfer data, inferensi, perubahan konsol, push, PR eksternal, merge atau publikasi.

## Checkpoint dan asal bukti

- Worktree `catbit9`, branch `codex/catbit-tahap-9`, dasar build 9 `ba0a51d37548cff19d68db3b8d70e15f3146a15c`. Checkpoint lokal **`8322f57ed3aa6c649ef6aab32a9f576c77b457f6`**. Staging awal kosong. 56 modifikasi, 28 file baru dan dua penghapusan. Seluruh 84 berkas yang masih ada cocok dengan Perubahan-Android.zip setelah normalisasi baris. Penghapusan meliputi DriveBackupEncryption dan tesnya. Aset, lisensi, kode, tes serta dokumen diperiksa. Pola kredensial dan path pribadi tidak ditemukan pada tambahan yang di-stage. File lokal, log, kunci, APK dan graf tidak masuk commit.
- Bukti lama ada di `../Catbit-Tahap-9/Audit/` (Hasil.html, Screenshot, Bukti), `../audit-done.log` sama persis dengan salinannya. XML lama dan log menyatakan 374 tes, 62 kelas, tanpa kegagalan, error atau skip. 70 ID unik di tahap-9.md ditemukan di Galeri. Hitung ulang menghasilkan 38 lulus, 5 berbeda dan 27 belum diuji sesuai klasifikasi waktu itu.
- Bukti sesi ini berada di folder lokal **`01a2b9df-842a-7a70-8e38-b701c518209b`** di sebelah direktori induk worktree, yaitu `../../01a2b9df-842a-7a70-8e38-b701c518209b/` dari root. Angka di bawah hanya berlaku untuk lingkup masing-masing. Log dan arsip XML tetap lokal.
- Acuan keputusan adalah [Tahap 9](tahap-9.md), [review build 9](review-build-9.md), [metode performa](performa-catbit.md), Galeri Catbit-08, tokens.json, audit lama dan UX Tahap 4. Palet latar dan permukaan terang/gelap sesuai token. Tidak ada perubahan warna, ilustrasi, atlas, font atau skema. Satu spasi akhir pada salinan lisensi Fredoka dibersihkan sesudah checkpoint.

## A. Audit dan reproduksi

1. **Saldo sesudah pemulihan.** Catbit.book/1 menerima variasi kapital dan nama tipe Indonesia. SQL di AnalysisDao hanya menjumlahkan `income` dan `expense`. Contoh buku dengan satu baris Pengeluaran 15000 menghasilkan activeCount 1 tetapi expense 0. Lihat `before-TEST-com.example.util.BookIntegrityTest.xml`. AccountArchive kini memetakan tipe kategori, transaksi dan rutin saat mengikat nilai ke SQLite. Format dan digest atas byte asal tetap sama. Tes memeriksa jumlah 15000, tipe tersimpan, status pending dan ketiadaan penanda preferensi sensitif. Ini tidak memigrasi baris nonkanonis dari pemulihan lama yang sudah telanjur tersimpan.
2. **PIN lanskap.** Pada 640×360 dp, skala font 1,6, tombol konfirmasi tidak terlihat. Lihat `landscape-before.xml`, baris pemanggil pin_submit_button. Tampilan sekarang dapat digulir ketika melebihi ruang. PIN salah tidak membuka buku dan PIN benar diterima di dua orientasi. Uji awal yang mewajibkan adanya scroll pada potret tidak valid dan tidak dipakai sebagai bukti. Uji akhir memeriksa visibilitas serta tinggi, lalu mengetuk tombol.
3. **Data dan navigasi.** Penulisan anggaran dibungkus transaksi Room dan diuji dengan kegagalan parsial. ORDER BY nominal mendahului LIMIT. Pencarian menunggu 180 ms lalu memfilter seluruh hasil dengan nama kategori terkini di luar thread UI. Ini tetap berbiaya linear. Konflik diuji dengan revisi berbeda serta aksi salin eksplisit. Jadwal 31 memakai akhir bulan lokal dan kunci deterministik per bulan termasuk saat baris lama ada di Sampah. Tes susulan menjalankan rekonsiliasi dua kali. Laporan tujuh hari memilih bulan yang beririsan, setiap bulan diekspor penuh.
4. **Nominal Chat.** AmountReader membaca “beli bakso 15k” sebagai 15000 dan “beli bakso” tanpa nominal. FormatUtils menolak 15k, pecahan, nilai negatif dan notasi ilmiah. Pembuktian ini tidak mengukur klasifikasi akhir model di perangkat.

## B. Perangkat dan bukti visual

Redmi Note 8 Pro (begonia, Android 11) sempat berstatus device di ADB. Paket uji terpasang berkode 7, versi 1.0-staging.6, debuggable, SHA-256 `e6c560d6827514dcf1f1bce221735286d684de5240e83ef95d16849222345dba`. Koneksi terputus ketika menyalin base.apk uji untuk memeriksa sertifikat. Salinan tidak lengkap dibuang. Sertifikat terpasang **belum terverifikasi**. Tidak ada instalasi, peluncuran, force-stop, clear, uninstall, ketukan Simpan atau perubahan FLAG_SECURE. Draf GajiUji dari bukti 05-Ready tidak disentuh. Keberadaannya saat ini belum bisa dilihat ulang.

Paket khusus `com.aistudio.pencatatkeuangan.nnomny.redesign9test`. APK lama Catbit-UI-9-Offline.apk cocok dengan output ../isolated dan SHA-256 `b4aebacf7266b9fbeddf09e94bc79ce5eeb9f6890f07fd92bfb6e3349e35e885`. Sumber main Kotlin dan aset yang diperiksa cocok dengan checkpoint. Overlay staging mengganti label, ID dan menghapus INTERNET. Sertifikat file lama SHA-256 `f91184678105c3a6fb3d084106de7551134b1dbadb9c9514fe4fd188ed622492`, SHA-1 `cabee3b68c13c416b8aab4ba6d1eebe18e42e142`. Versi 7, min 26, target 36. APK staging biasa sebelum audit `175757b44aeab27eda6fe2ccf672364f6a780dc40eede6e7778b3156670bfe0e`. Jangan memasangnya di Redmi untuk uji ini.

Kandidat Tahap 10 di folder bukti sesi ini bernama `Catbit-Tahap-10-Offline.apk`, SHA-256 `f87d265c8480337a24f98afcdb68b89ded15ed94dfc6b2c6e632b5118fde8d13`. Dibangun dari worktree lewat `isolated3.gradle` tanpa mengubah konfigurasi proyek. Dua percobaan awal gagal saat memilih tugas dan berkas konfigurasi Google. Percobaan ketiga memakai overlay sintetis ../isolated, output build/qa10-isolated terpisah, label Catbit UI 9, ID uji dan sertifikat SHA-256 sama dengan APK berkas lama, versi 7, verifikasi v2 lulus. Tidak ada izin INTERNET. Daftar izin lengkap ada di `apk.txt`. Lihat `isolated3.log`. SHA-256 staging biasa hasil akhir `b705427b24dbb451b2f53c62259bed35b08acbf9afb3002a7b7d4de8b51852e1`.

Compose memeriksa enam perjalanan kembali ke Beranda dan urutan cepat empat tab. Dalam tes lama area ikon dipilih dari Chat dan label dari Kalender/Laporan. Belum ada bukti seluruh kombinasi di HP. Canvas dipotong pada panel, bintang tersebar dan ada penjaga sekali terbang per ViewModel. Atlas Teddy 15×12 memuat rotasi horizontal dengan langkah dua derajat, lima lapisan bantalan bergerak saat mengetik. Pengaturan gerak dibaca komponen. Ini bukti kode dan render, belum penilaian kelancaran atau TalkBack fisik.

Semua 27 PNG lama dirujuk Hasil.html. Pada putaran pertama 25 sama byte demi byte. Area Teddy pada 15 kosong di gambar lama dan muncul pada render ulang. Gambar 19 bisa tertangkap ketika indikator masih aktif. Tes sekarang menunggu hasil kosong setelah memilih Semua bulan. Pada pengulangan akhir 26 dari 27 PNG cocok persis. Sisa perbedaan hanya pada area Teddy di 15. Bandingkan file bernomor di Render/ dengan Screenshot/ lama. Subfolder frames bila ada berasal dari perekaman Tahap 9 dan tidak dipakai sebagai bukti baru.

## C. Integrasi dan pemulihan

- Konfigurasi staging biasa memiliki OAuth web dan Android dengan SHA-1 cocok **untuk ID staging**. Konfigurasi sintetis redesign9test tidak memiliki klien OAuth Android yang cocok. Login belum diuji. APK tanpa INTERNET tidak dapat menjadi pembuktian OAuth.
- GoogleDriveHelper memakai drive.appdata dan appDataFolder. Otorisasi Drive terpisah dari masuk Google. Simulasi mencakup dua halaman, refresh 401, pemilik berubah, kegagalan jaringan, respons 403 saat unggah, unggah manual, verifikasi unduh ulang, retensi lima arsip biasa tanpa menghapus pengaman, arsip terpotong/rusak, ZIP dan versi lain ditolak. Respons 403 menguji kegagalan umum, bukan pesan spesifik kuota Google.
- AccountArchive memilih kolom bisnis eksplisit dan aturan per kategori. Identitas dan revisi baris ikut, token, kunci, PIN, izin dan status sinkronisasi tidak dipindahkan. Status tujuan diinisialisasi ulang. Maksimum 128 MiB dan batas writeUTF per nilai. SHA-256 mendeteksi kerusakan, bukan autentikasi pengirim. Drive memakai perlindungan Google sesuai keputusan produk. Tidak ada KMS, frasa atau enkripsi tambahan Catbit. SQLCipher dan ZIP lokal tidak diubah.
- Pemulihan mensyaratkan sync mati, salinan pengaman terverifikasi, cek ulang buku dan pemilik, commit Room serta penyelesaian jurnal preferensi. Tes memeriksa pemulihan ke DB kosong, pembacaan ulang, pengulangan finish, rollback dan perubahan setelah salinan. Belum ada kill proses fisik, perangkat kedua, simulasi disk penuh atau uji unggahan mendekati batas. Baris purge pending dapat menahan restore sampai rekonsiliasi. Login, sinkronisasi dan pencabutan aktif tidak dilakukan.
- Kebijakan persetujuan, UID, retry, privasi, foto tanpa izin dan koreksi struk diuji lokal. Tes menyuntikkan hasil sintetis dan kegagalan sebelum/sesudah commit. Tidak ada foto nyata atau biaya layanan. Penghapusan akun, backend, perpindahan pengguna Google dan revokasi token nyata masih terbuka.

## D. Benchmark

Pengukuran tambahan lokal, terpisah dari performa Android rilis. JDK 17, Gradle 9.5 offline, stagingDebug, Robolectric SDK 34, Room in-memory, satu proses tes, heap 768 MiB. Identitas data mengikuti rumus performa build 9 untuk jumlah, tipe dan tanggal. Nama unik Bakso ditempatkan di baris terakhir. Setiap ukuran memakai tiga basis data baru sesudah satu pemanasan 200 baris per JVM. Saldo 10.000 baris diperiksa −Rp90.005.000. Semua putaran memeriksa batas halaman dan digest snapshot setelah pemulihan ke DB kosong.

Percobaan awal dengan jam virtual Robolectric memberi nol dan dibuang. `bench/LocalBenchmarkTest.kt` memakai jam JVM host melalui refleksi. Log `benchmark-host.log` dan `benchmark-final.log`, data mentah `checkpoint.csv` dan `final.csv`. Isolasi jaringan tambahan di proses tes akhir tidak dipakai oleh operasi terukur. Kolom waktu dalam ms berisi median [min–maks]. Delta dihitung dari median sebelum pembulatan. Impor adalah merge baris yang sudah diurai. Baca berarti 75 baris awal dan agregat. Cari adalah pembacaan penuh dan predikat setara tanpa debounce 180 ms. Pulih mencakup verifikasi ulang, transaksi dan finish tanpa transfer.

| Baris | Operasi | Checkpoint | Kandidat | Δ |
|---:|---|---:|---:|---:|
| 0 | Impor | 1,27 [1,07–1,45] | 1,25 [0,93–1,32] | -1,9% |
| 0 | Baca | 6,81 [4,91–7,79] | 6,74 [4,54–8,15] | -1,0% |
| 0 | Cari | 3,23 [2,45–4,03] | 1,82 [1,80–2,61] | -43,5% |
| 0 | Arsip | 6,23 [4,94–6,88] | 4,01 [3,86–6,38] | -35,7% |
| 0 | Pulih | 10,22 [8,69–11,38] | 9,27 [7,72–9,32] | -9,3% |
| 75 | Impor | 6,84 [6,17–9,86] | 7,62 [7,53–7,87] | +11,5% |
| 75 | Baca | 9,88 [7,52–11,45] | 8,27 [8,04–9,89] | -16,3% |
| 75 | Cari | 4,14 [3,46–5,20] | 4,05 [3,23–4,39] | -2,2% |
| 75 | Arsip | 7,48 [6,69–10,91] | 9,43 [5,95–11,81] | +26,1% |
| 75 | Pulih | 21,08 [13,84–21,26] | 25,26 [14,15–27,46] | +19,8% |
| 76 | Impor | 9,86 [7,06–10,00] | 7,57 [6,73–11,73] | -23,2% |
| 76 | Baca | 9,63 [8,04–10,76] | 10,38 [8,80–11,00] | +7,8% |
| 76 | Cari | 5,04 [4,26–5,42] | 4,87 [4,72–5,58] | -3,3% |
| 76 | Arsip | 11,28 [10,93–11,37] | 13,14 [12,24–13,27] | +16,5% |
| 76 | Pulih | 24,48 [19,55–32,78] | 29,86 [22,15–36,18] | +22,0% |
| 10000 | Impor | 209,29 [176,60–522,45] | 249,31 [181,57–482,18] | +19,1% |
| 10000 | Baca | 11,16 [9,58–14,52] | 10,84 [8,17–13,62] | -2,8% |
| 10000 | Cari | 63,25 [49,02–125,55] | 58,07 [43,71–117,00] | -8,2% |
| 10000 | Arsip | 60,74 [47,65–201,23] | 56,61 [56,43–225,61] | -6,8% |
| 10000 | Pulih | 276,75 [118,77–473,73] | 248,59 [124,53–514,74] | -10,2% |
| 50000 | Impor | 711,58 [669,96–714,58] | 709,11 [705,31–809,11] | -0,3% |
| 50000 | Baca | 20,50 [19,94–20,64] | 25,48 [24,44–25,71] | +24,3% |
| 50000 | Cari | 271,29 [269,69–303,12] | 334,13 [257,85–376,93] | +23,2% |
| 50000 | Arsip | 256,72 [251,67–257,61] | 287,03 [272,29–487,85] | +11,8% |
| 50000 | Pulih | 679,80 [639,49–724,10] | 721,48 [707,92–768,30] | +6,1% |

Pada 50.000 baris, waktu baca, pencarian dan pemulihan perlu diulang di HP. Kode query tidak berubah dalam perbaikan ini. Pengukuran berurutan, variasi JIT, GC, kondisi host serta tiga sampel tidak cukup untuk mengatribusikan delta ke kode. Tidak ada pengukuran startup, PSS, TTID, frame, suhu, daya atau impor lewat UI pada kandidat. [Riwayat optimasi](performa-catbit.md) di Redmi untuk 10.000 baris mencatat Beranda siap 2.236 ms (1.564–2.373), TTID 400,5 ms, PSS 74,64 MiB, 5,5 tenggat terlewat saat startup dan 1/892 frame saat 12 usapan. Review build 9 tidak mengulang benchmark itu. Angka tersebut hanya referensi historis. Delta fisik terhadap build 9 belum tersedia.

## E. Validasi dan matriks Galeri

Gradle 9.5 lokal dengan `--offline`, ONNX 1.22.0 dan Robolectric 34 dari cache. Perintah utama `:app:assembleStagingDebug :app:compileProductionDebugKotlin :app:testStagingDebugUnitTest --rerun`. Flag terakhir mengulang tugas tes. Test JVM diganti setiap 8 kelas, maksimal satu fork. Pengaman validasi akhir menghentikan Gradle jika offline mati serta menonaktifkan resolusi jaringan Robolectric. Tidak ada unduhan dependensi.

| Putaran | Hasil | Bukti |
|---|---|---|
| Checkpoint | 374 tes di 62 kelas lulus ulang, 3 m 20 d. Build dan kompilasi masih mutakhir dari cache. | checkpoint.log |
| Sebelum perbaikan | 1 dari 7 gagal pada saldo, tes lanskap terpisah gagal pada tombol konfirmasi | before.log, landscape.log dan XML sebelum perbaikan |
| Perbaikan | Ketiga BookIntegrityTest, sepuluh AccessJourneyTest dan dua pilihan jadwal lolos setelah koreksi harness | regression.log, regression-2.log, regression-3.log |
| Gabungan pertama | 387 tes di 64 kelas, 0 gagal/error/skip. Staging dan kompilasi production debug berhasil | final.log dan xml/ |
| Gabungan akhir | 390 tes di 64 kelas lulus, tanpa kegagalan, error atau skip. Tambahan 16 tes dalam 2 kelas dari checkpoint. Build staging debug dan kompilasi production debug berhasil. | validation.log dan validation-xml/ |
| Lint production release | 0 error, 192 peringatan dan 3 hint. Cache lint memakai 56 artefak Gradle dan 11 JAR lokal | lint.log dan lint-results-productionRelease.txt |

Kegagalan antara mencakup sumber tes tambahan yang belum terbaca oleh plugin Kotlin, pencarian elemen di luar viewport atau ganda, serta antrean looper Robolectric yang belum diproses. Pemilih dipersempit, status ditunggu dan looper dijalankan tanpa mengubah logika bisnis untuk memuaskan tes. NPE internal KSP/AWT sempat muncul pada eksperimen awal. Validasi gabungan menjadi rujukan akhir. Lint menandai antara lain ExifInterface, API identifier lama, orientasi dan anjuran KTX. MainActivity meminta potret, sehingga lanskap adalah stres komponen pada ruang pendek dan tidak membuktikan rotasi Redmi. Graphify update selesai dengan 3.128 simpul dan 8.185 hubungan. Sembilan file mungkin diekstrak sebagian dan enam tanpa simbol, lihat graph-final.log. Pemeriksaan Git mencakup diff sejak ba0a51d serta file baru.

Matriks berikut mempertahankan status Tahap 9 di kolom terpisah. Ada 36 kondisi dengan interaksi Compose, 10 render, 9 tes model, 5 pemeriksaan komponen, 5 perbedaan produk, 4 pemeriksaan statis dan 1 kondisi belum diuji. **Compose** menunjukkan interaksi UI lokal, **Render** menunjukkan hasil visual, **Model** menguji jalur data atau ViewModel, **Komponen** hanya sebagian alur. **Statis**, **Berbeda** dan **Belum** tidak dihitung sebagai kelulusan penuh. Tidak ada baris yang menyatakan integrasi produksi atau validasi perangkat akhir.

| No. | Alur | Kondisi | Tahap 9 | Bukti Tahap 10 | Lingkup atau kekurangan |
|---:|---|---|---|---|---|
| 1 | Beranda | Beranda (home) | Lulus | Render | 02 dan 16, Beranda kosong dan berisi. BookJourneyTest kembali melalui ikon atau label dari tiga tab serta empat ketukan cepat. |
| 2 | Beranda | Nominal tersembunyi (hidden) | Lulus | Render | 03 menyamarkan nominal. Belum ada pemeriksaan pembacaan TalkBack. |
| 3 | Beranda | Sambutan (start) | Lulus | Render | 01 dan kebijakan onboarding. MainActivity memeriksa status instalasi tersimpan. Belum ada pembukaan D di HP. |
| 4 | Beranda | Beranda malam (night) | Lulus | Render | 04 dan 117 sampel transisi pada 320, 360, 400 dp dengan pembalikan. Pemeriksaan piksel membatasi gambar luar panel, bukan atribusi matahari per piksel. |
| 5 | Beranda | Pengaturan (settings) | Lulus | Compose | 13 dan GalleryJourneyTest. Kembali dari Pengaturan tidak membukanya ulang. |
| 6 | Beranda | Anggaran (budget) | Lulus | Compose | Buka dari Laporan, simpan. BookJourneyTest memaksa kegagalan parsial dan mengecek rollback. |
| 7 | Beranda | Batas bulanan (limit) | Lulus | Compose | Tolak pecahan meski sudah ada angka, simpan 50000. |
| 8 | Beranda | Rutin (routine) | Lulus | Compose | Daftar kosong, tambah jadwal dan validasi nominal. |
| 9 | Beranda | Susulan (backfill) | Belum diuji | Model | Dua pemrosesan tanggal 31, akhir bulan pendek, satu kunci sudah di Sampah. Jumlah dan tanggal diuji, dialog reaktivasi fisik belum. |
| 10 | Awal | Buku kosong (new) | Lulus | Render | 09 dengan Room sementara. |
| 11 | Awal | Chat tanpa akun (guest) | Lulus | Compose | 15 dan navigasi tab Chat tamu. |
| 12 | Awal | PIN (locked) | Belum diuji | Compose | PIN salah lalu benar, 360×640 dan 640×360, font 160%. Belum menguji penguncian saat resume fisik. |
| 13 | Awal | Gagal membuka (unavailable) | Belum diuji | Statis | MainActivity menahan buku, menyediakan Coba lagi dan Tutup. Belum ada simulasi Keystore gagal di HP. |
| 14 | Awal | Pengingat + PIN (notify) | Belum diuji | Compose | Harness PIN lalu CATAT dikonsumsi sekali. Tempel 15k setelah 15000 menonaktifkan Simpan. PendingIntent OS belum. |
| 15 | Awal | Drive + PIN (driveAlert) | Belum diuji | Compose | Harness PIN lalu DRIVE membuka layar tamu sekali. Worker dan ketukan notifikasi OS belum. |
| 16 | Awal | Izin ditolak (denied) | Belum diuji | Belum | Belum ada penolakan izin OS langsung. Kasus izin cloud diuji terpisah. |
| 17 | Chat | Chat baru (chat) | Belum diuji | Komponen | Header dan composer sintetis. Sesi pengguna Google baru belum. |
| 18 | Chat | Ganti nama (name) | Lulus | Compose | Nama Milo bertahan setelah komponen dibuat ulang. Reset diuji terpisah. Belum lewat kematian proses. |
| 19 | Chat | Kurang nominal (ask) | Belum diuji | Model | AmountReader tanpa nominal menghasilkan null. Dialog klarifikasi dan sambungan konteks belum diuji utuh. |
| 20 | Chat | Butuh bantuan (online) | Belum diuji | Statis | Pemanggilan requestOnline memeriksa UID, izin dan pencabutan tertunda. Belum ada permintaan nyata. |
| 21 | Chat | Dua transaksi (multi) | Lulus | Render | 05, antrean contoh. Tidak membuktikan inferensi dua transaksi. |
| 22 | Chat | Satu transaksi (review) | Lulus | Compose | ChatReviewDialogsTest menampilkan aksi simpan, pemilih kategori dan batal. |
| 23 | Chat | Gagal simpan (retry) | Lulus | Compose | Kartu gagal dan tombol ganda. Uji ViewModel menyuntikkan kegagalan SQL struk sebelum commit, lalu dua ketukan dan galat sesudah commit. |
| 24 | Chat | Pratinjau (photo) | Belum diuji | Komponen | Pemilih kamera atau galeri dan bitmap tanpa persetujuan. Preview kamera, EXIF dan keterbacaan belum. |
| 25 | Chat | Izin kirim (permission) | Berbeda | Berbeda | Disengaja. Tinjau izin tidak mengirim. Kode grantCloud terpisah dari Kirim. Pertahankan pemisahan ini. |
| 26 | Chat | Tinjau hasil (read) | Belum diuji | Model | Hasil struk sintetis dikoreksi 15000 menjadi 17000, hanya satu baris tersimpan. AI dan OCR nyata belum. |
| 27 | Chat | Offline (offline) | Belum diuji | Model | Parser lokal, aturan nominal dan pertanyaan lokal. Belum ada model di HP dalam mode pesawat. |
| 28 | Chat | Privasi Chat (private) | Belum diuji | Compose | Tinjau izin membuka callback tanpa pesan atau izin aktif. Pencabutan backend belum. |
| 29 | Catat | Catat baru (manual) | Lulus | Compose | 06 dan BookJourneyTest menyimpan lalu membuka transaksi. Bentuk ambigu ditolak. |
| 30 | Catat | Kategori (category) | Lulus | Compose | Kelola kategori serta pencarian dengan nama baru setelah rename. |
| 31 | Catat | Tambah kategori (newcat) | Lulus | Compose | Buat kategori dan cek aksi ubah. |
| 32 | Catat | Semua transaksi (history) | Lulus | Compose | 83 transaksi. Model memeriksa 75 ke 76, pencarian setelah rename dan reset halaman. |
| 33 | Catat | Detail (detail) | Lulus | Compose | Buka transaksi dari riwayat dan Beranda. |
| 34 | Catat | Sampah (trash) | Lulus | Compose | 20, pulihkan satu transaksi sintetis. |
| 35 | Catat | Ubah catatan (edit) | Lulus | Compose | Ubah, simpan, ulangi pencarian tanpa kehilangan filter. |
| 36 | Catat | Versi berubah (conflict) | Belum diuji | Compose | Editor kedua menulis 22000. Simpan draf ditolak. Salin eksplisit membuat baris 15000, total 37000. |
| 37 | Catat | Hapus semua (clear) | Lulus | Compose | Dua tahap konfirmasi dan batal. Tidak ada hapus massal di HP. |
| 38 | Perencanaan | Bulan (calendar) | Lulus | Render | 10 dan pemilihan tanggal. |
| 39 | Perencanaan | Per hari (day) | Lulus | Render | 17 pada hari tanpa catatan. |
| 40 | Perencanaan | Jadwal baru (schedule) | Lulus | Compose | Tolak 15k di formulir rutin. Kalender akhir Februari diperiksa terpisah. |
| 41 | Laporan | Satu bulan (report) | Lulus | Render | 11 serta total 83 transaksi dari seluruh data. |
| 42 | Laporan | Tujuh hari (week) | Lulus | Compose | 12 dan CashFlowTest untuk interval tujuh hari termasuk Desember ke Januari. |
| 43 | Laporan | Semua bulan (whole) | Lulus | Compose | 19 dan pemilihan semua bulan. |
| 44 | Laporan | Kosong (emptyReport) | Lulus | Render | 18 serta hasil kosong setelah retry. |
| 45 | Laporan | Pemasukan saja (income) | Lulus | Compose | 24, 90 pemasukan dan pengurutan sebelum LIMIT. |
| 46 | Laporan | Gagal memuat (failure) | Belum diuji | Compose | DAO sintetis gagal sekali, ketuk Coba lagi dan muat hasil kosong. |
| 47 | Laporan | Sedang memuat (loading) | Belum diuji | Compose | Flow ditahan, indikator progres terlihat sebelum data dilepas. |
| 48 | Laporan | Simpan laporan (export) | Lulus | Compose | Pemilih bulan dan batal. CSV dalam memori Desember–Januari menyertakan dua bulan penuh sekali saja tanpa Sampah. PDF dan pemilih OS belum. |
| 49 | Laporan | Impor CSV (csv) | Belum diuji | Model | CsvImportUseCaseTest dan CsvStreamingTest. Pemilih dokumen belum. |
| 50 | Laporan | Pratinjau impor (import) | Belum diuji | Compose | Pratinjau 76 baris dan 75 aktif. Batal tanpa merge atau replace. Repository replace diuji terpisah. |
| 51 | Data | Sinkronisasi (sync) | Belum diuji | Model | ReviewRegressionTest mencakup konflik, purge, pembatalan antarbatch dan marker. Dua perangkat nyata belum. |
| 52 | Data | Hubungkan Drive (drive) | Lulus | Compose | 14 dan alur tamu. OAuth belum. |
| 53 | Data | Akun lain (wrong) | Belum diuji | Model | Perubahan pemilik sebelum commit dan retry ditolak. Layar akun lain belum. |
| 54 | Data | Belum ada cadangan (noArchive) | Lulus | Compose | 21 dengan identitas sintetis. |
| 55 | Data | Riwayat (backups) | Lulus | Compose | 23, daftar contoh dan batal hapus. |
| 56 | Data | Detail arsip (archive) | Berbeda | Berbeda | Detail menyatu di konfirmasi. Buka dan batal diuji. Pastikan informasi cukup pada font besar. |
| 57 | Data | Otomatis (auto) | Lulus | Compose | Mingguan lalu Harian. Kode memakai WorkManager 7 atau 1 hari dengan koneksi dan baterai cukup. Eksekusi terjadwal belum. |
| 58 | Data | Arsip baru (restore) | Berbeda | Berbeda | Konfirmasi dan batal di panel. Pemulihan buku portabel dan jurnal diuji dengan Room kosong. Belum di HP kedua. |
| 59 | Data | Arsip lama (old) | Berbeda | Berbeda | Format Drive lama sengaja tidak ditawarkan. File lama dikecualikan dari rotasi. ZIP lokal terpisah. |
| 60 | Data | Koneksi gagal (driveFail) | Lulus | Compose | 22 koneksi terputus. HTTP 401, kuota 403 dan unduhan rusak disimulasikan. |
| 61 | Data | ZIP lokal (zip) | Belum diuji | Model | PrefsBackupCodecTest, RestoreFileTransactionTest dan penolakan ZIP oleh pembaca Drive. Pemilih ZIP fisik belum. |
| 62 | Data | Kelola data (manage) | Belum diuji | Komponen | Batal hapus dan pemulihan Sampah. Konsekuensi seluruh menu belum diuji di HP. |
| 63 | Pengaturan | Pengingat (reminders) | Belum diuji | Statis | Penjadwal dan penerima ada. Izin OS, boot dan ketepatan waktu belum. |
| 64 | Pengaturan | Bantuan (help) | Belum diuji | Komponen | Lisensi dibuka di GalleryJourneyTest. Isi semua tautan belum divalidasi. |
| 65 | Pengaturan | Panduan (guide) | Belum diuji | Komponen | OnboardingHost, Overlay, Policy dan Integration. Tur penuh di HP belum. |
| 66 | Pengaturan | Akun Google (account) | Berbeda | Berbeda | Masuk atau rincian sinkronisasi menggantikan layar tersendiri. Alur OAuth dan perpindahan nyata belum. |
| 67 | Pengaturan | Hapus akun (deleteAccount) | Belum diuji | Model | AccountDeletionSyncTest memeriksa penguncian sinkronisasi. Tidak ada penghapusan akun. |
| 68 | Pengaturan | Privasi dan PIN (security) | Lulus | Compose | Buka keamanan lalu batal. Lockout dan upgrade PIN diuji terpisah. |
| 69 | Pengaturan | Atur PIN (pin) | Lulus | Compose | Batal pengaturan PIN. Verifikasi PIN sintetis salah dan benar di layar kunci. |
| 70 | Pengaturan | Kebijakan (policy) | Belum diuji | Statis | Draf kebijakan lokal saja. Tautan publik dan kesesuaian layanan aktif belum diverifikasi. |

## Persyaratan sebelum keputusan rilis

1. Sambungkan Redmi lewat ADB stabil, pertahankan draf lama, periksa ulang hash, sertifikat, paket dan izin sebelum pembaruan terisolasi. Uji ikon serta label dari setiap tab, IME, Back, fokus, panel tunggal, rotasi, resume, notifikasi PIN, TalkBack, font besar, gerak dikurangi, kamera dan pemilih dokumen. Jika draf hanya berada di memori, jangan mengganti paket sebelum pemilik mengamankannya.
2. Dengan izin pemilik tersendiri, siapkan proyek Firebase/Google nonproduksi, Auth Google, klien Android untuk ID uji dan SHA-1 di atas, OAuth web yang sesuai, Drive API, test user serta scope drive.appdata. Gunakan varian khusus yang punya akses jaringan hanya untuk lingkungan uji. Sediakan HP kedua dan buku sintetis. Verifikasi relasi, saldo, aturan, Sampah, konflik, akun berganti, job harian/mingguan, kehabisan ruang, putus saat commit dan rollback. AI memerlukan endpoint uji dan persetujuan kredit terpisah. Jangan memakai produksi.
3. Ulangi pembanding build 9, checkpoint dan kandidat dengan rilis R8 terisolasi, ABI dan tanda tangan sama, 10 cold start per dataset, kondisi daya/suhu tercatat, PSS, gfxinfo, gulir dan navigasi. Catat pengaruh pemulihan dan pencarian pada 50.000 baris. Tanpa ini klaim kesetaraan performa belum terverifikasi.
