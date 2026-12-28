# Catbit · Tahap 9

Branch lokal `codex/catbit-tahap-9`, dasar `ba0a51d` dari main GitHub (PR 21). Isi identik dengan `1ca46b6`. Tidak ada commit setelah build 9 ketika diperiksa. Aset dan acuan di Catbit-08, Tahap-4 dan 06-Brand-Kit tetap di luar riwayat Git.

## Urutan kerja

1. Terapkan token, font, bentuk, aksi dan panel bersama di ui/theme dan ui/components. Pertahankan preferensi tema lama.
2. Gunakan MainActivity untuk pagar PIN, akses buku dan klasifikasi instalasi. FinancialTrackerScreen mengoordinasikan empat tujuan, Catat sementara, formulir, riwayat dan pengaturan. Pertahankan kontrak Room dan ViewModel.
3. Bangun lanskap, pintasan kategori, riwayat, kalender dan laporan. Jangan mengambil data laporan dari 75 baris yang tampil. Pertahankan pencarian 180 ms, revisi edit dan ekspor lintas bulan.
4. Perbarui Chat. Jalur HP untuk teks biasa, pengguna memilih pengiriman ke internet per permintaan. Pertahankan pemeriksaan akun, izin, batas dan pembelajaran sesudah commit.
5. Pisahkan cadangan Drive dari ZIP lokal. Gunakan drive.appdata dengan perlindungan bawaan Google Drive.
6. Uji offline memakai cache Gradle 9.5, ONNX Android 1.22 dan Robolectric 34. Gunakan data uji terisolasi. Tanpa publikasi, merge, deployment, inferensi berbayar atau perubahan buku asli.

## Catatan verifikasi

Baseline memakai konfigurasi staging lokal dari worktree performa. Berkas konfigurasi lokal dan kunci debug diabaikan Git. Lihat docs/review-build-9.md dan docs/performa-catbit.md untuk data pembanding historis.

## Status implementasi lokal

- Tema terang bawaan, tema gelap, opsi sistem dan pilihan tersimpan. Fredoka serta Pillow V4 dibundel. Teddy memakai lapisan jari dan atlas 180 sudut dari Catbit-08.
- Beranda memakai Canvas, transisi langit, penyamaran nominal, empat kategori, ringkasan dan riwayat. Navigasi utama terdiri dari Beranda, Chat, Kalender dan Laporan. Catat memakai panel sementara.
- Laporan memakai snapshot Room, kelompok 7 hari per bulan, periode harian dan semua bulan, ketukan batang, rincian dan pilihan beberapa bulan untuk CSV/PDF. Pengaturan memakai kembali fungsi lama untuk akun, sinkronisasi, pemulihan, Sampah dan PIN.
- Chat memakai pembaca HP, pratinjau foto dan persetujuan eksplisit, nama lokal, antrean tinjauan, kunci transaksi dan pengambilan detail terbaru. Perlu pengujian akun, kamera nyata, penolakan dan pencabutan izin, koreksi dan pemrosesan ulang tanpa duplikasi. Beberapa panel kompleks dan transisi belum sesuai acuan sepenuhnya.
- Build staging debug offline berhasil. Log suite.log di direktori induk mencatat hasil putaran awal, 353 tes dari 61 kelas tanpa gagal atau skip. Perubahan sesudahnya mencakup susulan rutin, Urungkan, pemisahan draf akun dan penyesuaian IME. Build berikutnya dan CatbitVisualTest berhasil (movie.log). Video ../Catbit-Compose.mp4 berasal dari 180 frame komponen dengan data sintetis, bukan rekaman HP. Salinan hasil, video dan 16 screenshot di ../Catbit-Tahap-9. Screenshot 01–08 memakai komponen, 09–16 memakai layar dengan Room sementara. Video memperlihatkan komponen terpisah, termasuk contoh kartu Chat dan grafik, bukan pengiriman AI sungguhan.
- BookJourneyTest lulus dengan Room sementara (journey3.log). Perbaikan pertama mendeteksi IME lewat tinggi sebenarnya. Tes kemudian membedakan kolom pencarian dari baris hasil yang berisi teks sama. Skenario mencatat, mencari, mengubah, mempertahankan filter dan mengunjungi halaman terkait dengan 83 transaksi sintetis.
- Build akhir :app:assembleStagingDebug dan :app:compileProductionDebugKotlin berhasil (finalbuild.log). SHA-256 APK staging 7ef1f7f913f3acf342570e329f104486405fcf0947de8f324742aea8e3a6c985. APK staging memakai ID staging yang sama dengan instalasi staging lama. Jangan menimpanya untuk pengujian terisolasi.
- Graphify selesai memperbarui 3.040 node dan 7.893 hubungan. Ada peringatan ekstraksi parsial delapan file. Periksa log graph9.log di direktori induk.
- Paket sementara com.aistudio.pencatatkeuangan.nnomny.redesign9test dipasang terpisah di Redmi Note 8 Pro, tanpa izin internet, dengan konfigurasi sintetis. Paket ini berasal dari salinan saat pengujian, bukan build terakhir. FLAG_SECURE dipertahankan. Label aksesibilitas membuktikan opening, buku kosong, panel Catat dan draf GajiUji. Tidak ada ketukan Simpan oleh agen. Uji dihentikan, paket masih terpasang. Cek kembali label navigasi bawah di Redmi.
- Tahap 10 perlu mengulang suite pada revisi akhir, uji perangkat fisik dengan data sintetis 0/75/76/10.000/50.000, pengukuran startup, RAM, scroll, TalkBack, font besar, reduced motion, perubahan akun, PIN, ekspor, impor, recovery, konflik dan semua kondisi Galeri. Tidak ada merge atau publikasi. Perubahan belum di-commit.

## Baseline sebelum audit

Seluruh 354 tes staging debug di 62 kelas lulus setelah perubahan kode terakhir. Tidak ada gagal, error atau tes dilewati. Durasi Gradle 5 menit 16 detik. Log di ../suite-final.log. Pemeriksaan git diff --check bersih. Pengujian ini tidak membuktikan status layanan nyata, kompatibilitas semua perangkat atau metrik performa build 9.



## Audit lanjutan

Perubahan dibuat pada worktree yang sama. Tidak ada pengiriman data asli, aktivasi layanan, pemasangan ke HP, perubahan akun, merge atau publikasi dalam putaran audit ini.

### Drive dan pemulihan

- Google Drive menyimpan berkas di appDataFolder dengan drive.appdata. Masuk Google biasa tidak meminta izin ini. Daftar membaca seluruh halaman. Penghapusan manual bersifat permanen setelah konfirmasi. Rotasi setelah verifikasi menyisakan lima berkas biasa terbaru dan mengecualikan salinan pengaman. Berkas lain di luar ruang aplikasi tidak disentuh.
- Catbit.book/1 memakai urutan kolom tetap untuk skema Room 9. Isi berupa kategori, batas, rutin, transaksi termasuk Sampah yang masih bisa dipulihkan, anggaran bulanan dan aturan kategori. Identitas baris dan revisi dipertahankan. Status pengiriman tidak ikut dan diinisialisasi ulang di tujuan. Tidak ada kunci perangkat, basis data mentah, identitas akun, PIN atau izin. Batas 128 MiB per arsip, 65.535 byte per bidang UTF, SHA-256 untuk mendeteksi kerusakan. Format berikutnya memerlukan pembaca versi tersendiri.
- Validasi di cache privat sebelum memulai penggantian. Unduh ulang unggahan untuk membandingkan isi. Bandingkan lagi buku dengan salinan pengaman saat memasuki transaksi tulis. Jika ada perbedaan, jangan lanjutkan. Room mengembalikan isi sebelumnya saat transaksi gagal. Setelah commit, jurnal di basis data terenkripsi menuntaskan penerapan preferensi pada pembukaan berikutnya jika aplikasi terhenti. Sinkronisasi harus mati. Kunci tujuan tetap digunakan. ZIP lokal terpisah.
- Konfirmasi ulang konfigurasi Drive API dan OAuth pada proyek Google yang benar sebelum uji nyata. Paket terisolasi dengan identitas sendiri perlu klien OAuth Android untuk pasangan ID paket dan SHA-1 penandatangan serta konfigurasi Firebase uji yang cocok. Periksa akun uji dan izin drive.appdata. Kebijakan di docs masih lokal. Acuan https://developers.google.com/workspace/drive/api/guides/appdata

### Alur Android

- Beranda kembali ke entri awal. Aksi membaca tujuan aktif langsung pada saat diketuk. Pemulihan state tetap dipakai untuk tab lain. Lanskap membatasi Canvas pada ukuran panel. Pada geometri asli titik terbawah matahari mencapai 192 dari tinggi 130. Pengujian 320/360/400 dp memakai bidang magenta di luar panel untuk mendeteksi gambar keluar batas. Ada 39 sampel per lebar, termasuk pembalikan.
- Validasi rupiah bulat terpusat, penulisan anggaran dalam transaksi Room, urutan nominal di SQL sebelum batas halaman, pencarian dengan nama kategori terbaru, ekspor bulan yang bersinggungan dengan tujuh hari, pemeriksaan tanggal lokal dan konflik versi. Pemilihan jam pengingat dan jadwal Drive menggunakan penjadwal yang tersedia.
- Foto kamera ke cache privat melalui FileProvider dan TakePicture. Pratinjau dibatasi 2048 piksel. Pengiriman terpisah dari izin. Ulangi lewat HP ditandai. Penghapusan sisa antrean perlu konfirmasi. Periksa orientasi kamera API 26–27 dan keterbacaan struk panjang secara fisik.
- Tahap 10 tetap perlu membandingkan performa dengan build 9 pada perangkat sama, TalkBack, font besar, Back prediktif, kamera berbagai produsen, izin Google, perpindahan akun, dua HP, pemberhentian proses saat commit, data 0/75/76/10.000/50.000 dan daya saat aplikasi di latar. Verifikasi perilaku Drive nyata terpisah dari tes sintetis.

### Galeri

Status berlaku untuk kondisi yang disebut dan bukti yang tersedia. Pengujian data atau komponen belum membuktikan integrasi layanan atau keseluruhan alur pada HP. Nomor merujuk PNG Compose di direktori hasil.

Lulus 38 · Belum diuji 27 · Berbeda 5

| Kelompok | Kondisi | Hasil | Bukti atau batas |
|---|---|---|---|
| Beranda | Beranda (home) | Lulus | 02, 16 |
| Beranda | Nominal tersembunyi (hidden) | Lulus | 03 |
| Beranda | Sambutan (start) | Lulus | 01 |
| Beranda | Beranda malam (night) | Lulus | 04 dan transisi |
| Beranda | Pengaturan (settings) | Lulus | 13 |
| Beranda | Anggaran (budget) | Lulus | GalleryJourneyTest, buka dari Laporan dan simpan |
| Beranda | Batas bulanan (limit) | Lulus | GalleryJourneyTest, tolak desimal lalu simpan 50000 |
| Beranda | Rutin (routine) | Lulus | GalleryJourneyTest, daftar kosong |
| Beranda | Susulan (backfill) | Belum diuji | Tanggal 31 pada Februari diuji terpisah di CalendarDateClampTest. Susulan rutin perlu uji perangkat. |
| Awal | Buku kosong (new) | Lulus | 09 |
| Awal | Chat tanpa akun (guest) | Lulus | 15 |
| Awal | PIN (locked) | Belum diuji | Perlu verifikasi interaksi. |
| Awal | Gagal membuka (unavailable) | Belum diuji | Perlu verifikasi interaksi. |
| Awal | Pengingat + PIN (notify) | Belum diuji | Perlu PIN dan notifikasi perangkat. |
| Awal | Drive + PIN (driveAlert) | Belum diuji | Perlu Worker dan PIN perangkat. |
| Awal | Izin ditolak (denied) | Belum diuji | Perlu verifikasi interaksi. |
| Chat | Chat baru (chat) | Belum diuji | Komponen nama dan input diuji terpisah. Sesi masuk belum diuji. |
| Chat | Ganti nama (name) | Lulus | GalleryJourneyTest, ubah dan reset |
| Chat | Kurang nominal (ask) | Belum diuji | Perlu verifikasi interaksi. |
| Chat | Butuh bantuan (online) | Belum diuji | Persetujuan dan pengiriman dipisah dalam kode. |
| Chat | Dua transaksi (multi) | Lulus | 05, komponen antrean |
| Chat | Satu transaksi (review) | Lulus | ChatReviewDialogsTest, panel konfirmasi |
| Chat | Gagal simpan (retry) | Lulus | GalleryJourneyTest, kartu gagal lalu coba lagi |
| Chat | Pratinjau (photo) | Belum diuji | Perlu kamera dan galeri perangkat. |
| Chat | Izin kirim (permission) | Berbeda | Izin hanya menyimpan persetujuan. Pengiriman memerlukan ketukan berikutnya. |
| Chat | Tinjau hasil (read) | Belum diuji | Belum ada hasil AI live. |
| Chat | Offline (offline) | Belum diuji | Perlu pengujian mode pesawat. |
| Chat | Privasi Chat (private) | Belum diuji | AiCloudConsentTest menguji identitas dan perubahan kebijakan. Panel belum diuji. |
| Catat | Catat baru (manual) | Lulus | 06, BookJourneyTest |
| Catat | Kategori (category) | Lulus | GalleryJourneyTest, Kelola kategori |
| Catat | Tambah kategori (newcat) | Lulus | GalleryJourneyTest, buat kategori dan cek tombol ubah |
| Catat | Semua transaksi (history) | Lulus | BookJourneyTest, 83 transaksi |
| Catat | Detail (detail) | Lulus | BookJourneyTest, buka dan ubah |
| Catat | Sampah (trash) | Lulus | 20, SimpanScreenTest memulihkan satu catatan |
| Catat | Ubah catatan (edit) | Lulus | BookJourneyTest, simpan dan cari ulang |
| Catat | Versi berubah (conflict) | Belum diuji | Perlu dua editor dan pemeriksaan salinan. |
| Catat | Hapus semua (clear) | Lulus | GalleryJourneyTest, konfirmasi dua langkah dan batal |
| Perencanaan | Bulan (calendar) | Lulus | 10 |
| Perencanaan | Per hari (day) | Lulus | 17, tanpa catatan |
| Perencanaan | Jadwal baru (schedule) | Lulus | GalleryJourneyTest, tolak nominal 15k |
| Laporan | Satu bulan (report) | Lulus | 11 |
| Laporan | Tujuh hari (week) | Lulus | 12 |
| Laporan | Semua bulan (whole) | Lulus | 19, pemilih Semua bulan. Data kosong juga diperiksa di 18. |
| Laporan | Kosong (emptyReport) | Lulus | 18 |
| Laporan | Pemasukan saja (income) | Lulus | 24, 90 pemasukan dan urut terbesar di luar halaman pertama |
| Laporan | Gagal memuat (failure) | Belum diuji | Perlu verifikasi interaksi. |
| Laporan | Sedang memuat (loading) | Belum diuji | Perlu verifikasi interaksi. |
| Laporan | Simpan laporan (export) | Lulus | SimpanScreenTest, pilihan bulan tak berurutan dan batal |
| Laporan | Impor CSV (csv) | Belum diuji | CsvImportUseCaseTest dan CsvStreamingTest lulus. Pemilih sistem belum diuji. |
| Laporan | Pratinjau impor (import) | Belum diuji | CsvImportReplaceTest lulus. Pratinjau UI perlu diperiksa. |
| Data | Sinkronisasi (sync) | Belum diuji | Perlu akun uji dua perangkat. |
| Data | Hubungkan Drive (drive) | Lulus | 14, tampilan tamu |
| Data | Akun lain (wrong) | Belum diuji | Tes perubahan pemilik dan larangan mencoba lagi dengan identitas lain lulus. Layar OAuth belum diuji. |
| Data | Belum ada cadangan (noArchive) | Lulus | 21, tampilan memakai akun uji sintetis |
| Data | Riwayat (backups) | Lulus | 23, daftar dan pembatalan hapus permanen |
| Data | Detail arsip (archive) | Berbeda | Rincian dalam panel konfirmasi. Uji buka dan batal lulus. |
| Data | Otomatis (auto) | Lulus | 23, memilih jadwal mingguan. Worker nyata belum diuji. |
| Data | Arsip baru (restore) | Berbeda | Tombol dan batal diuji dengan daftar sintetis. AccountArchiveTest menguji instalasi bersih dan rollback tanpa Google. |
| Data | Arsip lama (old) | Berbeda | Ditiadakan sesuai keputusan produk. ZIP lokal tetap terpisah. |
| Data | Koneksi gagal (driveFail) | Lulus | 22, tampilan koneksi terputus dan otorisasi ulang |
| Data | ZIP lokal (zip) | Belum diuji | RestoreFileTransactionTest dan PrefsBackupCodecTest lulus. Belum mencoba ZIP perangkat lewat pemilih. |
| Data | Kelola data (manage) | Belum diuji | Periksa konsekuensi dan konfirmasi akhir di perangkat uji. |
| Pengaturan | Pengingat (reminders) | Belum diuji | Izin OS dan boot perlu diperiksa pada HP. |
| Pengaturan | Bantuan (help) | Belum diuji | Menu lisensi dibuka di GalleryJourneyTest. |
| Pengaturan | Panduan (guide) | Belum diuji | OnboardingHostTest, OnboardingOverlayTest dan OnboardingIntegrationTest lulus. Tur penuh di HP belum diuji. |
| Pengaturan | Akun Google (account) | Berbeda | Pengaturan membuka masuk Google atau rincian sinkronisasi. |
| Pengaturan | Hapus akun (deleteAccount) | Belum diuji | Tidak dijalankan pada akun asli. |
| Pengaturan | Privasi dan PIN (security) | Lulus | GalleryJourneyTest, buka dan batal |
| Pengaturan | Atur PIN (pin) | Lulus | GalleryJourneyTest, pembatalan pengaturan PIN |
| Pengaturan | Kebijakan (policy) | Belum diuji | Draf lokal telah direvisi. |

### Bukti putaran akhir

- Pembanding memakai salinan isolasi dengan logika go lama dan Canvas tanpa clip. Dua tes gagal pada kode pembanding, lihat ../audit-before.log dan ../before-xml. Saat mengulang navigasi, nav_laporan tetap Selected=false pada BookJourneyTest baris 118. Kasus yang sama persis saat pengguna mengetuk Beranda di Redmi belum direproduksi. Tidak terbukti ada lapisan yang menutupi tombol. Aksi kini memeriksa tujuan saat diketuk, membuang Pengaturan dari tumpukan yang akan disimpan dan kembali langsung ke entri Beranda. Tes mengulang enam perjalanan, mengetuk area ikon dan label Beranda, serta empat ketukan berurutan dengan satu frame per aksi. Filter riwayat terjaga. Pengujian layar tamu tidak menguji keyboard Chat yang terhubung.
- Pada Canvas lama, pemeriksaan piksel pertama gagal di (1, 677) pada lebar 320 dp. Ini membuktikan gambar di luar area panel. Pengujian tidak mengidentifikasi setiap piksel sebagai bagian matahari. Bukit dan kurva digambar terakhir, clip membatasi seluruh bentuk ke tepi luar. Lulus 117 sampel setelah perubahan. Periksa juga transisi di HP asli.
- Tes Drive memakai objek respons HTTP sintetis dan Room sementara. Termasuk dua halaman daftar, 401, penyegaran token, kerusakan hasil unduh ulang, identitas berubah, koneksi terputus, isi buku berubah sesudah pengamanan, penolakan ZIP, versi tidak dikenal, pemulihan ke DB baru, pembacaan ulang aturan dan rollback. Pengujian pemutusan proses fisik, OAuth, kuota, retensi nyata dan penyimpanan Google masih perlu Tahap 10.
- Gradle offline menjalankan :app:assembleStagingDebug, :app:compileProductionDebugKotlin dan :app:testStagingDebugUnitTest. Lihat ../audit-done.log. Total 374 tes, 62 kelas, 0 gagal, 0 error, 0 dilewati. Dari baseline 354, 3 tes format lama AccountArchive diganti 8 tes portabel, 2 tes enkripsi Drive lama dipensiunkan, tambah 12 GalleryJourneyTest, 1 tes nominal, 1 tes gerak, 2 tes batas tanggal dan 1 tes anggaran. Dua tes kompatibilitas daftar diperbarui. Graphify memperbarui 3.087 simpul, 8.041 hubungan, 141 komunitas. Peringatan parser tercatat di ../graph-done.log.
- APK staging lokal memakai ID staging yang sudah ada. Jangan pasang untuk pengujian isolasi. SHA-256 175757b44aeab27eda6fe2ccf672364f6a780dc40eede6e7778b3156670bfe0e.
- APK terisolasi com.aistudio.pencatatkeuangan.nnomny.redesign9test tanpa internet, label Catbit UI 9. ID diverifikasi dengan aapt. APK ini memperbarui paket uji sebelumnya bila dipasang, tidak menyasar staging atau produksi. SHA-256 b4aebacf7266b9fbeddf09e94bc79ce5eeb9f6890f07fd92bfb6e3349e35e885.
- ../Catbit-Tahap-9/Audit/Hasil.html membuka screenshot dan film 8,64 detik, 180 frame tanpa suara. Video merekam komponen Compose saat putaran audit-isolated2. Perubahan akhir setelah video meliputi judul laporan, status Drive, Back dari Pengaturan dan orientasi kamera. Gambar 01–08 komponen, 09–20 alur buku uji, 21–23 komponen Drive dengan akun dan respons sintetis, 24 laporan pemasukan. Perubahan-Android.zip memuat file yang berubah beserta daftar penghapusan untuk baseline, tanpa kredensial dan hasil Graphify.
