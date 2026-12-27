# Catbit 1.0 build 8 · pengujian akhir sebelum review

Kode aplikasi f022442. Pengujian 27 Desember 2026 pada Redmi Note 8 Pro, Android 11, ARM64. HP utama tidak digunakan.

## Pembaruan langsung paket asli

APK terpasang build 7 cocok dengan SHA-256 dfa0580036c2152c02491f56442955e7e97a638f11465441c611ed0118385a58. Setelah install -r, SHA-256 base.apk cocok dengan 8c41cabaf2abf3197cf7dae8a9cec80ebef354d7f08f06a27fb9ddcc3bbf2c17. Buku sintetis yang sama menampilkan empat transaksi. Teks Beranda yang dapat diakses identik, termasuk saldo Rp17.100, pemasukan Rp32.100 dan pengeluaran Rp15.000. Pengujian sebelumnya atas isi kelima tabel ada di [validasi build 8](validasi-build-8.md).

| Metrik median | Build 7 asli, n=5 | Build 8 asli, n=10 |
|---|---:|---:|
| Frame pertama Android, am start -W | 292 ms | 375 ms |
| Fully drawn, ActivityTaskManager | Tidak terekam | 1.425 ms |
| PSS sekitar 4,5 detik setelah frame pertama | 83,11 MiB | 71,21 MiB |
| Deadline frame terlewat saat startup | 4 | 5 |

Semua sampel cold start menggunakan proses baru. Build 8 mencapai fully drawn dalam 1.294–2.426 ms dengan 9 dari 10 sampel di bawah 2 detik. Frame pertama melambat 83 ms dan PSS turun 14,3%. Sampel terbatas dan tidak bergantian. Metrik fully drawn mengikuti data Beranda yang sudah dimuat. Build 7 tidak menghasilkan penanda yang sama. Perbandingan 10.000 transaksi di [benchmark terisolasi](benchmark-perangkat.md) memakai metode berbeda.

## Dua klien Android

Dua APK uji sementara memiliki proses dan penyimpanan terpisah pada Redmi yang sama. Keduanya menjalankan implementasi SyncManager, Room, SQLCipher dan SDK Firestore dari branch ini dengan aktivitas pengujian. Emulator Firestore 1.19.8 memuat firestore.rules proyek. Penyedia identitas lokal menyediakan UID sintetis yang sama kepada Firebase Auth. Tidak ada pengujian penerbitan kredensial produksi.

1. A mengirim 120 transaksi. B menerima semuanya, lalu pull ulang menerapkan nol perubahan.
2. A menerima edit B secara realtime hingga nominal menjadi Rp56.789.
3. A menonaktifkan jaringan SDK lalu mengedit menjadi Rp22.222. Setelah proses dimulai ulang, nilai bertahan dan status pending berhasil disinkronkan. B membaca nilai baru.
4. B memindahkan transaksi ke Sampah dan A melihat status terhapus. Setelah penghapusan permanen oleh B, A dan B memiliki 119 baris aktif dan kunci tersebut tidak ada lagi.

Kedua APK sementara dilepas setelah hash diperiksa. Port reverse ADB khusus pengujian dan emulator lokal dihentikan.

## Google Drive nyata pada staging

Varian staging debug dari f022442 masih memakai versionCode 7 sesuai pengaturan branch. APK ini diperbarui dari staging 6, dengan akun uji yang sudah terhubung. Sinkronisasi cloud dan pencadangan otomatis nonaktif. Daftar awal berisi tiga arsip lama.

- Isi Data Contoh menghasilkan 13 transaksi selama tiga bulan, saldo Rp13.526.000. Saat frasa belum tersedia aplikasi menolak unggahan. Setelah frasa uji acak disimpan lewat UI, satu arsip terenkripsi baru berukuran tampilan 69 KB muncul di Drive.
- Gaji Bulanan Rp5.000.000 dipindahkan ke Sampah sehingga saldo turun ke Rp8.526.000. Pada dialog konfirmasi, nama cadangan baru dicocokkan sebelum memilih Pulihkan sekarang.
- Setelah unduhan, cadangan pengaman dan restart, log staging melaporkan skema 9, 13 transaksi aktif dan 4 preferensi terenkripsi yang dipulihkan. Saldo kembali ke Rp13.526.000 dan seluruh teks Beranda yang diambil lewat UI cocok. Daftar Drive berisi lima berkas, termasuk tiga arsip lama dengan nama yang sama.
- Frasa acak hanya tersimpan melalui aplikasi staging pada perangkat. Kedua arsip uji baru tidak ditujukan untuk pemulihan lintas perangkat. Arsip lama tidak dibuka atau dihapus. Tidak ada login OAuth dari nol atau pengujian ganti akun. Uji ini memakai sesi yang sudah diotorisasi.

## Penggunaan interaktif dan sisa risiko

Pengujian singkat mencakup Kalender, Simpan, Chat dan Beranda tanpa mengirim pesan. Pada kunjungan pertama, p95 Kalender 36 ms dengan 26 dari 39 frame diklasifikasi janky oleh gfxinfo dan 3 deadline terlewat. Simpan mencapai 53 ms. Pada empat siklus tambahan di proses yang sama, p95 per kunjungan sebagai berikut.

| Layar | Siklus 1 | Siklus 2 | Siklus 3 | Siklus 4 |
|---|---:|---:|---:|---:|
| Kalender | 13 ms | 13 ms | 10 ms | 11 ms |
| Simpan | 19 ms | 11 ms | 10 ms | 11 ms |
| Chat | 14 ms | 16 ms | 14 ms | 14 ms |
| Beranda | 12 ms | 12 ms | 13 ms | 12 ms |
| PSS setelah kembali | 124,87 MiB | 124,42 MiB | 126,64 MiB | 125,59 MiB |

Saldo tetap dan proses tidak berganti. PSS setelah rangkaian awal 137,21 MiB. Empat siklus tidak memperlihatkan kenaikan terus-menerus. Ini uji satu sesi pada satu perangkat, belum mewakili pemakaian berhari-hari. Tidak dilakukan perubahan PIN atau pengiriman permintaan AI. Pengujian model lokal dan visual PDF terdokumentasi pada tahap sebelumnya.

## Keputusan

Siap untuk review akhir. Tidak ditemukan masalah baru yang mengharuskan perubahan kode atau pembuatan ulang APK. Tinjau pertukaran antara waktu frame pertama dan kesiapan data, beban awal Kalender dan Simpan, serta batas pengujian satu perangkat sebelum menyetujui merge. Tidak ada perubahan layanan produksi, push, atau merge.
