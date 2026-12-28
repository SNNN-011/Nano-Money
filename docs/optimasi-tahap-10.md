> Catatan historis. [Hasil final beta dan integrasi staging](finalisasi-tahap-10.md) memperbarui status pengujian di bawah ini.

# Tahap 10 · validasi sesudah optimasi

**Draf lokal, belum siap rilis.** Audit awal dan hasil fisik sebelum optimasi disimpan sebagai riwayat. Tidak ada perubahan skema, konfigurasi produksi maupun pelonggaran FLAG_SECURE. Data dan angka berikut berasal dari paket uji terpisah.

## A · Pencarian dan performa

Pencarian dengan kata kunci ASCII kini memakai instr pada SQLite, kategori aktif melalui LEFT JOIN, urutan global dan LIMIT sebelum objek hasil dibentuk. Persen dan garis bawah tetap literal. Aksen dan kata kunci non-ASCII tetap memakai lowercase Kotlin untuk menjaga kecocokan Unicode. Jalur itu masih membaca seluruh hasil sebelum pemfilteran. Batas awal 75 baris bertambah saat menggulir dan kembali ke 75 saat riwayat ditutup. Tidak ada indeks teks baru. Kueri masih memindai baris sehingga waktu tidak konstan.

Kalender mengelompokkan tanggal tanpa list pasangan sementara, menggunakan satu snapshot untuk pilihan dan kisi, melepas cache sesudah tidak digunakan dan mengurangi lapisan clip pada sel biasa. Efek tekan sel biasa perlu inspeksi visual. Belum ada bukti penurunan PSS.

Pengukuran Redmi Note 8 Pro memakai stagingRelease R8 arm64 khusus uji. Ukuran 0/75/76 sudah diperiksa pada putaran fisik terdahulu. Dua ukuran besar diukur kembali untuk membandingkan jalur yang diubah. Tiga pengulangan operasi data. Waktu dalam ms, angka dalam kurung siku adalah minimum dan maksimum.

| Baris | Operasi | Kandidat sebelumnya | Setelah optimasi |
|---:|---|---:|---:|
| 10.000 | Cari Bakso | 159 | 49 [39–53] |
| 50.000 | Cari Bakso | 4.110 | 351 [308–374] |
| 10.000 | Merge | 486 | 597 [586–649] |
| 50.000 | Merge | 4.433 | 4.875 [4.592–5.201] |
| 10.000 | Snapshot | 208 | 191 [185–212] |
| 50.000 | Snapshot | 3.188 | 3.308 [3.085–3.327] |
| 10.000 | Restore | 805 | 684 [678–729] |
| 50.000 | Restore | 3.764 | 3.633 [3.558–3.633] |

Pencarian unik pada 50.000 baris turun 91,5%. Angka tersebut mengecualikan debounce 180 ms dan render. Pembanding menjalankan kueri dan filter setara di Kotlin. Restore mengukur penggantian buku lokal ke DB kosong tanpa transfer Drive atau penyelesaian preferensi. Total aktif dibandingkan, termasuk saldo −Rp90.005.000 pada 10.000 transaksi. Merge lebih lambat pada kedua ukuran walau kode merge tidak berubah. Sampel terbatas dan kondisi termal berbeda.

| N | Beranda siap lama → baru (ms) | TTID lama → baru (ms) | PSS lama → baru (MiB) | Frame lambat lama → baru |
|---:|---|---|---|---|
| 10.000 | 1.204 → 1.542 [1.460–2.520] | 292,5 → 417,5 | 80,8 → 81,45 | 7 → 6 |
| 50.000 | 1.448 → 1.432 [1.411–1.650] | 297,5 → 299,5 | 82,27 → 87,73 | 7 → 6 |

10 cold start sah per ukuran. Android sempat mengembalikan WARM dengan Activity Pengaturan sehingga sesi terhenti. Tiga sampel yang kurang dilanjutkan setelah verifikasi hash, tanpa mengulang tujuh sampel sah. Suhu baterai lebih rendah dibanding sebelumnya. Tema dan beban sistem tidak dikunci. Startup 10.000 melambat 28%, PSS 50.000 naik sekitar 6,6%. Ini risiko nyata untuk investigasi, bukan bukti bahwa kueri pencarian menyebabkan perubahan startup.

Kalender pada 50.000 transaksi menghasilkan 3/47, 0/49 dan 0/49 frame lambat. p95 26, 9 dan 7 ms. Lonjakan sebelumnya 32/75 tidak berulang, namun sebelumnya juga tidak konsisten. Dalam 12 usapan riwayat tidak ditemukan frame lambat dari 688 frame. Hasil ini tidak membuktikan seluruh animasi lancar.

## B · Pengujian perangkat

- APK debug dengan instrumentasi sementara menggunakan ID uji yang sama, DB sintetis terpisah dan preferensi PIN khusus tes. Tidak ada PIN pada buku biasa yang dibuat atau diganti. PIN salah menampilkan pesan penolakan. PIN benar membuka panel Catat. Android mencatat notifikasi pengingat 1003 dari receiver uji. Intent CATAT diuji terpisah. Belum mengetuk shade sistem atau menjalankan alarm harian dan Worker Drive nyata.
- Pada sampel komponen Teddy di HP, intensitas jari 0–100 dan yaw −3 sampai 363 derajat. Pada siang hari tercatat progres burung 0–100. Pembalikan cepat tema terdeteksi di Canvas. Ini log parameter gambar, belum bukti piksel layar aman, penilaian visual atau pengujian TalkBack penuh.
- TalkBack diaktifkan sementara dengan izin. Sistem mencatat accessibility_enabled=1 dan referensi layanan. Fokus aplikasi tidak bertahan untuk membuktikan pembacaan. Pengaturan dikembalikan, status akhir 0, tidak ada referensi TalkBack dan panjang daftar layanan kembali seperti semula. Uji suara, rotasi, skala font besar dan pengurangan gerak pada HP masih terbuka. Uji Compose sebelumnya tidak diklasifikasikan sebagai hasil fisik.
- APK UI biasa hasil optimasi tanpa probe dipasang kembali. Hash SHA-256 terpasang 2fbc95782de18eb1d3287116330e658ca83bdc10e19d7a48318db415ccd64215. Saldo uji Rp500.000 dan tema gelap awal terlihat. APK benchmark dan debug berinstrumentasi tidak untuk distribusi.

## C · Integrasi

Staging lama ada di profil utama, paket com.aistudio.pencatatkeuangan.nnomny.staging. Konfigurasi staging terdahulu cocok dan project ID berbeda dari konfigurasi utama. OAuth Android cocok dengan SHA-1 sertifikat uji. Penanda sesi Firebase ada di penyimpanan lokal, bukan bukti token aktif. Sinkronisasi normal dapat meneruskan antrean purge dan cadangan reguler dapat merotasi arsip. Jangan menjalankan penghapusan cloud atau unggahan yang memicu rotasi tanpa izin. Akses akun Google belum disetujui. Instalasi staging lama tidak diperbarui atau dihapus. Belum ada pengujian langsung login, Firestore, Drive, Chat AI atau scan online. Simulasi lokal memeriksa cakupan izin, respons 401, keamanan dan rollback arsip, pergantian akun, konflik sinkronisasi, persetujuan AI dan retry struk.

## D · Validasi

Delapan tes terarah optimasi dan 62 tes regresi di 11 kelas lulus. XML regresi akhir mencatat nol gagal, error dan skip. Assemble staging debug dan kompilasi production debug berhasil offline. Hasil 390 tes sebelumnya mendahului optimasi, bukan pengulangan penuh kode terakhir. Lint sebelumnya mencatat 192 peringatan dan 3 hint. Graphify update menyelesaikan 3.153 simpul dan 8.218 hubungan dengan keterbatasan parser. Dua exception internal AWT/KSP muncul pada log targetA, tetapi kompilasi dan tes selesai sukses.

Bukti lokal ada di ../../01a2b9df-842a-7a70-8e38-b701c518209b/ dari root worktree. Lihat targetA.log, final-regression.log, cold-opt-*.csv, frames-opt.txt, storage-opt.log, pin-res.log, talkback.log, birds.log, paw.log, sky.log, optimasi-final.json dan graph-optimized.log. Artefak tidak diikutkan dalam Git.
