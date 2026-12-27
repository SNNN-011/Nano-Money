# Catbit · putaran kedua pada Redmi Note 8 Pro

> Pembaruan untuk build 8 tersedia di [hasil migrasi dan uji konkurensi](validasi-build-8.md). Pada Redmi, SQLCipher melaporkan mode DELETE ketika Room menggunakan opsi TRUNCATE. Hasil di bawah ini berasal dari tahap sebelumnya.


Pengujian 27 Desember 2026 pada Android 11, arm64, layar 60 Hz. Semua aplikasi uji menggunakan sufiks .perfaudit, konfigurasi Firebase fiktif, izin INTERNET dihapus, dan basis data sintetis. Pengujian tidak memasukkan waktu login, aktivasi PIN, tur awal atau sinkronisasi. Data dua versi terdahulu berasal dari [pengukuran putaran pertama](performa-catbit.md). Seri baru menggunakan commit 72b79f1, dengan kumpulan data yang dibuat ulang dari rumus yang sama. Pengujian ini membandingkan paket perubahan secara keseluruhan.

## Perbandingan 10 cold start per versi dengan 10.000 transaksi

| Metrik | Build 7 · 5819487 | Putaran 1 · 5c8f07c | Putaran 2 · 72b79f1 |
|---|---:|---:|---:|
| Beranda siap, median | 6.024 ms | 2.236 ms | 1.535,5 ms |
| Waktu terendah–tertinggi | 4.932–6.357 ms | 1.564–2.373 ms | 1.498–2.529 ms |
| Di bawah 2 detik | 0/10 | 1/10 | 9/10 |
| Frame pertama Android, median | 382 ms | 400,5 ms | 398 ms |
| PSS awal, median | 79,07 MiB | 74,64 MiB | 74,59 MiB |
| Transaksi yang tampil dalam kumpulan pertama | 10.000 | 75 | 75 |
| Tenggat frame lewat saat startup, median | 4 | 5,5 | 5 |
| p95 gulir 12 usapan | 9 ms | 9 ms | 9 ms |
| Tenggat lewat / total frame gulir | 1/895 | 1/892 | 1/892 |
| p95 kunjungan Kalender 1, 2, 3 | 93, 11, 10 ms | 53, 11, 13 ms | 31, 53, 10 ms |

**Hasil.** Median kesiapan turun 74,5% dari build 7 dan 31,3% dari putaran pertama. Tidak seluruh peluncuran memenuhi target. Frame pertama masih 16 ms lebih lambat dari build 7. Median RAM hampir sama dengan putaran pertama. P95 gulir tetap, tetapi kunjungan Kalender kedua masih tersendat. Tidak ada dasar untuk menyatakan semua animasi membaik.

**Metode.** Setiap ulangan memulai proses baru dengan am start -W -S. Kolom ready_ms dihitung dari jam awal proses hingga saldo, ringkasan dan daftar pertama tersedia ditambah dua sinyal frame Compose. Ini proksi tampilan, belum mengukur ketukan pertama. TTID berasal dari Android TotalTime. Pengambilan memori dilakukan sekitar 0,9 detik setelah penanda terdeteksi, dengan polling awal setelah 2,3 detik. Karenanya versi cepat dapat lebih lama menganggur sebelum memori diukur. PSS mencakup bagian proporsional memori bersama. Statistik gfxinfo memakai Number Frame deadline missed. Waktu dan kondisi cache, JIT, proses lain, dan jarak antarseri dapat memengaruhi hasil. Tidak ada pengukuran energi.

## AI lokal IndoBERT

Tiga proses baru dengan 10.000 catatan. Mesin dipanggil langsung dengan teks sintetis “beli bakso 15k”. Setiap sesi memeriksa deskripsi dan nominal lalu menjalankan 20 permintaan tambahan. Semua 63 hasil cocok untuk contoh tersebut. Pengukuran tidak mencakup UI Chat, personalisasi, atau penyimpanan transaksi.

| Komponen | Hasil |
|---|---:|
| Panggilan pertama per proses | 455,8 / 444,8 / 449,3 ms |
| Median inferensi pertama | 449,3 ms |
| Median 60 inferensi berikutnya | 15,0 ms |
| p95 inferensi berikutnya | 22,3 ms |

| Fase | Median PSS aplikasi | Heap Java | Heap native |
|---|---:|---:|---:|
| Sebelum model dimuat | 85,85 MiB | 14,61 MiB | 15,30 MiB |
| Sesudah inferensi pertama | 138,97 MiB | 28,52 MiB | 45,83 MiB |
| Sesudah 20 inferensi berikutnya | 122,53 MiB | 14,68 MiB | 43,67 MiB |
| Segera sesudah menutup sesi | 122,25 MiB | 14,50 MiB | 43,64 MiB |

Selisih median PSS terhadap kondisi sebelum pemuatan sekitar 53,1 MiB setelah permintaan pertama dan 36,7 MiB pada kondisi hangat. Sampel sesaat tidak mengukur puncak alokasi. Memori native belum turun banyak segera setelah sesi ditutup. Cache pustaka, allocator dan objek yang masih dapat dijangkau memerlukan pengukuran terpisah untuk menilai kebocoran. Pertahankan pemuatan sesuai permintaan dan gunakan ulang sesi ketika Chat sedang digunakan. Hindari memuat AI setiap aplikasi dibuka.

## Buku besar dan konsistensi

Lima cold start dengan 50.000 baris setelah menambah 40.000 transaksi di luar jendela ukur. Rentang 1.294–1.331 ms, median 1.304 ms, PSS median 76,69 MiB. Saldo selalu −Rp1.050.025.000. Pada 10.000 transaksi saldo selalu −Rp90.005.000. Setelah gulir, baris yang terlihat berurutan di posisi 206–216. Perbandingan antarukuran dipengaruhi urutan uji. Hasil ini belum membuktikan biaya pemuatan konstan.

Mode jurnal TRUNCATE dipertahankan pada branch eksperimen untuk ditinjau lebih lanjut. Konfigurasi ini mengurangi kebutuhan koneksi pembaca tambahan, tetapi dapat membuat baca dan tulis saling menunggu. Sebelum rilis, perlu uji pembaruan dari buku SQLCipher berisi WAL, konkurensi sinkronisasi dan backup, serta kegagalan daya. Tes pergantian jurnal di Robolectric memakai SQLite pengujian.

## Tulis, cadangkan, ubah dan pulihkan

Pada 50.000 baris, 50 iterasi baca, ubah catatan dan baca ulang dengan commit terpisah memerlukan 8.005 ms. Pada 50.062 baris dan versi pengujian dengan perbaikan PDF, 50 iterasi serupa dalam satu transaksi Room memerlukan 346 ms. Kedua skenario memeriksa saldo sebelum dan sesudah. Masing-masing hanya diukur sekali, dengan keadaan cache dan isi berbeda. Selisih ini menunjukkan manfaat pengelompokan operasi massal dan tidak memprediksi kecepatan satu penyimpanan manual. Skenario batch dijalankan dari alat uji. Simpan manual tetap segera ditulis.

Arsip lokal kedua berukuran 6.864.223 byte. Setelah membuatnya, pengujian mengubah nominal transaksi pertama dari Rp10.000 menjadi Rp54.321 dan mengganti catatan. Nilai baru diperiksa sebelum memanggil restore. Setelah proses dimulai ulang, nominal dan catatan kembali seperti di arsip, jumlah baris 50.062, saldo −Rp1.050.466.387. Verifikasi ini mencakup agregat dan sampel data. Isi setiap baris belum dibandingkan byte demi byte. Tidak ada unggahan atau pengujian Drive, Firestore atau layanan AI produksi.

## Ekspor PDF dari Android

Pengujian menambah 62 baris jurnal khusus Januari–Februari 2026 ke buku 50.000 transaksi lama. Batas kategori Rp2.000.000 dan nama kategori panjang dipakai untuk menguji pemotongan teks. Pembacaan teks dan inspeksi visual keempat halaman dilakukan setelah ekspor pertama dan setelah perbaikan. Pada versi final, nama kolom diulang pada halaman lanjutan dan judul tidak tertinggal sendiri di ujung halaman. Setiap bulan dimulai di halaman baru. Halaman ketiga menyisakan ruang kosong karena hanya ada empat transaksi lanjutan.

| Bulan | Jumlah | Pemasukan | Pengeluaran | Saldo bersih | Sisa batas kategori |
|---|---:|---:|---:|---:|---:|
| Januari | 58 | Rp90.252 | Rp491.401 | −Rp401.149 | Rp1.508.599 |
| Februari | 4 | Rp0 | Rp40.238 | −Rp40.238 | Rp1.959.762 |

Seluruh nomor transaksi sintetis ditemukan tepat sekali, termasuk satu baris dengan deskripsi panjang. Nilai bulanan, sisa batas, dan posisi teks dibandingkan dengan data acuan. Pemeriksaan ini menggunakan fungsi ekspor aplikasi langsung ke berkas uji. Dialog pemilih lokasi Android tidak termasuk dalam pengukuran.

## Status verifikasi

- 339 tes dalam 57 kelas staging debug lulus. Tidak ada tes gagal atau dilewatkan.
- Lint productionRelease menggunakan kembali cache lokal build 7. Hasil akhir 0 error dan 196 peringatan. Pemilahan ada di [tinjauan stabilitas](tinjauan-stabilitas.md).
- Pengukuran startup diambil sebelum revisi tampilan PDF. Putaran kedua sesudah revisi dipakai untuk validasi PDF, batch dan restore. Perubahan kode produk setelah pengukuran hanya menyentuh fungsi render PDF.
- Aplikasi uji dilepas setelah hash diperiksa. Paket produksi dan staging tetap terpasang. Tidak ada perubahan pada perangkat utama atau layanan produksi.
