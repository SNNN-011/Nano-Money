# Catbit · hasil optimasi Android

Perbandingan lokal antara main 58194872abbae2b4fabe75fdce027d35979f3beb dan codex/catbit-performa. Pengujian dilakukan pada Redmi Note 8 Pro, Android 11, arm64, 60 Hz. Tidak ada permintaan inferensi atau sinkronisasi produksi dalam skenario ini.

## Cold start dengan 10.000 transaksi

| Median 10 percobaan per versi | Sebelum | Sesudah | Perubahan |
|---|---:|---:|---:|
| Sampai Beranda siap | 6.024,0 ms | 2.236,0 ms | -62,9% |
| Frame pertama menurut Android (TTID) | 382,0 ms | 400,5 ms | +4,8% |
| PSS sekitar 1 detik setelah siap | 79,07 MiB | 74,64 MiB | -5,6% |
| Baris riwayat pertama | 10.000 baris | 75 baris | -99,25% |
| Frame selama pemuatan | 137,0 frame | 53,5 frame | -60,9% |
| Tenggat frame terlewat | 4,0 frame | 5,5 frame | +37,5% |

Rentang waktu sampai Beranda siap 4.932–6.357 ms sebelum dan 1.564–2.373 ms sesudah. Saldo sintetis konsisten −Rp90.005.000 pada semua peluncuran. Perhitungan saldo meliputi semua transaksi. Halaman tampilan awal dipisahkan dari ringkasan, filter dan ekspor.

### Metode

Dua salinan sementara dibuat dengan varian produksi release, R8, ABI serta kunci debug uji yang sama. Sufiks paket .perfaudit, konfigurasi Firebase fiktif dan penghapusan izin INTERNET mengisolasi uji dari akun, aplikasi dan layanan asli. Onboarding ditandai sebagai instalasi lama di kedua versi. Satu peluncuran awal untuk membuat data dikeluarkan dari hitungan. Versi optimasi memperbarui paket uji dengan database yang sama. Hasil tidak dapat langsung dibandingkan dengan estimasi 4,92 detik dari audit awal pada isi buku berbeda.

Untuk indeks i dari 0 sampai 9.999, jumlah 10.000+i, pemasukan jika i kelipatan 5, sisanya pengeluaran. Waktu transaksi 1767110400000 − (i mod 1095) × 86400000 ms. Semua baris aktif dan beberapa tanggal identik. Setiap pengukuran meluncurkan proses baru lewat am start -W -S tanpa menghapus data. TTID berasal dari TotalTime Android. ready_ms berasal dari selisih elapsedRealtime dengan Process.getStartElapsedRealtime setelah saldo, ringkasan bulanan dan daftar pertama siap serta dua sinyal frame Compose. Penanda sama disisipkan di kedua salinan, tanpa log isi buku di kode aplikasi. Ini proksi waktu tampil dan belum mengukur ketukan pertama. Jam awal TTID dan ready_ms berbeda.

PSS dari dumpsys meminfo, frame dari gfxinfo. Jendela startup berhenti sekitar satu detik setelah siap dan durasinya berbeda. Jumlah frame tidak bisa disamakan dengan kelancaran gulir. Pengukuran berurutan pada satu HP memiliki variasi akibat beban perangkat, JIT dan cache. Ukuran paket uji berbeda dari APK distribusi. Tidak ada pengukuran langsung konsumsi baterai, latensi provider, RAM inferensi, atau biaya Firestore.

## Navigasi dan gulir

| Aksi | Tenggat terlewat / frame awal | Tenggat terlewat / frame baru | p95 awal | p95 baru |
|---|---:|---:|---:|---:|
| Masuk Kalender pertama | 2 / 40 | 2 / 40 | 93 ms | 53 ms |
| Masuk Kalender kedua | 1 / 45 | 1 / 42 | 11 ms | 11 ms |
| Masuk Kalender ketiga | 2 / 44 | 1 / 44 | 10 ms | 13 ms |
| Gulir 12 kali | 1 / 895 | 1 / 892 | 9 ms | 9 ms |

Posisi transaksi yang terbaca setelah 12 usapan dihitung dari urutan tanggal dan ID. Kedua versi memperlihatkan urutan 205–215 tanpa lompatan di antara baris yang terlihat. Hasil ini melewati dua batas pemuatan daftar. Kecepatan fling memengaruhi posisi akhir. Perbandingan tab adalah pengamatan pendek, sehingga tidak menjamin perubahan yang sama pada penggunaan sehari-hari.

## Membaca CSV

| Median 9 pengulangan setelah 4 pemanasan | Sebelum | Sesudah | Perubahan |
|---|---:|---:|---:|
| Parsing 10.000 baris | 76,08 ms | 48,79 ms | -35,9% |
| Alokasi kumulatif thread | 85,36 MiB | 33,54 MiB | -60,7% |

Parser diambil dari masing-masing versi dan dijalankan bergantian pada desktop JVM 17, dengan kelas data setara tanpa anotasi Android. Kedua versi memulai dari byte input sama. Versi awal membuat buffer utuh dan string, versi baru memakai pembaca bertahap. Hasil dibandingkan per objek sebelum mencatat kesimpulan. Durasi tidak memasukkan validasi UI atau penulisan Room. Alokasi kumulatif berbeda dari RAM puncak.

## Perubahan dan batas pengujian

- Splash mengikuti kesiapan aplikasi. Pemeriksaan PIN, pemulihan, layar aman, dan pembukaan database terenkripsi tetap berjalan. Query baca Room dijalankan secara serial untuk mengurangi pembukaan koneksi serentak. Jalur transaksi memakai pelaksana terpisah.
- Saldo dan jumlah transaksi dihitung dalam satu query. Ringkasan bulanan dipakai bersama. Riwayat dimuat dalam kelipatan 75 berdasarkan tanggal dan ID, sedangkan pencarian teks tetap memeriksa kandidat secara lengkap untuk mempertahankan pencocokan Unicode. Daftar bulan, isi Sampah, jumlah kategori dan riwayat Drive diminta ketika dibutuhkan.
- Input Chat lokal tetap tersedia selama pemeriksaan Cloud. Aksi Cloud tetap memeriksa izin. Pengolahan thumbnail dipindahkan dari thread utama. Runtime ONNX dan model offline dipertahankan. Kedua APK uji berukuran sama, 39.171.728 byte. Tidak ada penghematan paket yang diklaim.
- Penyimpanan menunggu commit lokal. Sinyal push dapat digabung, sedangkan status pending tersimpan di Room. Listener memproses perubahan per koleksi secara berurutan dan dalam batch kecil. Mekanisme rekonsiliasi penghapusan, pemeriksaan akun dan penanganan konflik dipertahankan. Pemeriksaan penghapusan penuh masih membutuhkan jaringan ketika sinkronisasi aktif.
- Dua periode Kalender diuji bergantian dua kali per versi di HP. Hasilnya 10.000 dan 0 transaksi sesuai tanggal sintetis. Setelah pengukuran, pemasukan Rp12.500 di versi optimasi tetap tampil sesudah proses ditutup dan dibuka kembali. Saldo menjadi −Rp89.992.500.
- PDF menghitung pemakaian tiap bulan dari data bulan tersebut berdasarkan ID kategori. Nama dipakai sebagai cadangan untuk transaksi lama yang tidak memiliki ID. Batas berasal dari konfigurasi saat laporan dibuat karena skema tidak menyimpan histori batas per bulan. Tes memakai Room dan fungsi penghitungan yang dipakai PDF. Tampilan berkas hasil ekspor di pembaca PDF belum diperiksa.
- Impor CSV membaca masukan bertahap dengan batas byte yang sama, memakai ulang formatter dan pencarian ID kategori. Mode ganti tetap atomik. Ekspor menulis ke buffer keluaran tanpa membuat string seluruh berkas. Daftar hasil impor dan snapshot data laporan masih dapat memakai RAM yang besar.
- Cadangan memeriksa prasyarat Drive dan ruang sementara. Pembacaan daftar tidak membuat folder baru. Restore menggunakan kembali hasil pemeriksaan awal tanpa menghapus verifikasi pascamigrasi. Registrasi Remote Config dibatasi sekali per proses.

### Verifikasi

Seluruh 335 tes staging debug dalam 57 kelas lulus pada pengujian akhir, tanpa tes terlewat. Tes perpindahan periode yang sempat timeout kini memproses antrean looper utama Robolectric setelah perpindahan query, tetap memiliki batas 5 detik dan juga memeriksa periode yang dipilih. Gradle dijalankan offline dengan ONNX 1.22.0 lokal dan SDK Robolectric 34. Pengujian penuh memakai maksimal satu proses tes sekaligus, dengan pergantian JVM setiap delapan kelas. Lint rilis tidak dijalankan karena paketnya belum tersedia di cache. APK pembanding dibuat dari sumber yang sama dengan penyesuaian isolasi dan pengukuran di luar branch. Setelah build uji, perubahan pada kode aplikasi hanya berupa spasi dan anotasi opt-in coroutine.

### Hal yang masih perlu diperhatikan

Beranda siap 3,788 detik lebih awal dalam median. TTID bertambah 18,5 ms dan median tenggat frame yang terlewat saat peluncuran bertambah 1,5. Jangan menyimpulkan bahwa seluruh animasi menjadi lebih mulus. Prioritas berikutnya adalah menelusuri komposisi layar saat database siap, menguji beberapa perangkat dan memeriksa jank selama inisialisasi. Profil tambahan perlu memisahkan biaya membuka basis data, pemetaan Room, dan render Compose.

Belum ada uji ujung ke ujung terhadap sinkronisasi multiakun lintas perangkat, penghapusan permanen, Drive, serta AI Cloud. Uji interaksi tersebut di lingkungan nonproduksi sebelum rilis. APK uji sementara di HP sudah dicopot setelah verifikasi. Tidak ada perubahan layanan produksi atau distribusi aplikasi.
