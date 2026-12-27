# Tinjauan stabilitas Catbit · 27 Desember 2026

> Pembaruan untuk build 8 tersedia di [hasil migrasi dan uji konkurensi](validasi-build-8.md). Pada Redmi, SQLCipher melaporkan mode DELETE ketika Room menggunakan opsi TRUNCATE. Hasil di bawah ini berasal dari tahap sebelumnya.


Pemeriksaan lokal pada cabang `codex/catbit-performa` setelah 4ddb643. Perangkat tidak dioperasikan dalam putaran ini. Angka kinerja di [laporan terdahulu](performa-catbit.md) hanya berlaku untuk versi yang diukur waktu itu.

## Integritas transaksi

- Sebelumnya, penghapusan dari daftar menyalin seluruh objek yang dikirim UI. Bila transaksi telah berubah saat dialog masih terbuka, versi di Sampah bisa kehilangan revisi terakhir. Sekarang satu perintah SQL hanya mengubah metadata penghapusan. Kolom deskripsi, nominal, catatan dan kategori tetap mengikuti isi terbaru di database.
- Pengeditan menyimpan perubahan kolom formulir dengan identitas baris dan kunci sinkronisasi. Baris yang hilang, identitas berbeda, dan penghapusan permanen tertunda tidak boleh ditimpa. Edit terhadap baris di Sampah tetap mempertahankan status terhapus. Transaksi lama dengan kunci kosong tetap didukung.
- Perubahan lokal pada jalur edit dan hapus memajukan penanda waktu versi, bahkan saat dua operasi berada pada milidetik yang sama. Pengakuan sinkronisasi lama tidak boleh menandai versi baru selesai. Ini tidak menyelesaikan seluruh konflik jam antarperangkat.
- Kegagalan menjadwalkan push setelah penulisan Room tidak boleh membuat pengguna mengira transaksi lokal gagal. Status pending tetap tersimpan untuk percobaan sinkronisasi berikutnya.
- Penyimpanan frasa pemulihan menggunakan dispatcher IO. Dialog mencegah ketukan ganda dan menunggu hasil commit sebelum menutup.

## Hasil Lint

Android Lint varian productionRelease berjalan offline dengan cache build 7. Tidak ada aturan yang dinonaktifkan atau baseline baru yang menyembunyikan hasil.

| Kelompok | Sebelum | Setelah | Keputusan |
|---|---:|---:|---|
| Error | 0 | 0 | Tidak ditemukan |
| Peringatan | 214 | 196 | 18 temuan ditangani |
| Saran | 6 | 0 | Gunakan state primitif untuk angka di layar tanggal, PIN dan Sampah |

Sembilan percabangan SDK lama dibersihkan dengan tetap menggunakan PendingIntent immutable. Minimum SDK proyek sudah 26. Tujuh resource warna lama dan satu label duplikat dihapus. Animasi kesalahan PIN membaca posisi pada fase tata letak Compose. Pengurangan peringatan tidak mengukur peningkatan kecepatan aplikasi.

| Sisa peringatan | Jumlah | Tindak lanjut |
|---|---:|---|
| UseKtx | 161 | Evaluasi per API ketika menyentuh modul terkait. Hindari penggantian massal khususnya pada penyimpanan. |
| ApplySharedPref | 9 | Pertahankan jaminan tulis untuk keamanan dan pemulihan. Telaah pemindahan ke IO secara terpisah bila diperlukan. |
| ModifierParameter dan ModifierFactoryExtensionFunction | 8 | Perubahan konvensi API Compose berisiko memengaruhi pemanggil posisional. |
| IconDuplicates, IconLocation, UnusedResources, ObsoleteSdkInt | 8 | Pertahankan ikon, kualifikasi direktori, dan berkas lisensi hingga peninjauan paket. |
| GradleDependency, OldTargetApi, UseTomlInstead | 6 | Pisahkan pembaruan alat, SDK dan dependensi dari pembandingan performa. |
| LockedOrientationActivity, DiscouragedApi, ChromeOsAbiSupport | 3 | Perubahan orientasi dan ABI memerlukan uji tata letak dan kompatibilitas pustaka native. |
| HardwareIds | 1 | Jalur kompatibilitas pembukaan buku lama. Menghapusnya tanpa uji migrasi berisiko membuat data lama tidak dapat dibuka. |

## Validasi dan batasnya

Seluruh 339 tes staging debug lulus tanpa pengecualian. Tes baru mensimulasikan edit lalu hapus dengan objek lama, pengakuan sinkronisasi tertunda, penghapusan permanen tertunda, ID yang tidak lagi cocok, serta baris yang sudah tidak ada. Suite juga mencakup buku sintetis 50.000 transaksi, pembatalan transaksi, pergantian mode jurnal, dan pemulihan berkas.

Robolectric memakai SQLite pengujian. Pengujian tersebut tidak menilai biaya koneksi SQLCipher pada perangkat, ketahanan terhadap kegagalan daya fisik, atau sinkronisasi Firestore nyata. Mode TRUNCATE dari 4ddb643 masih eksperimental. Sebelum rilis, uji pemutakhiran langsung dari WAL pada salinan buku terenkripsi, baca bersamaan dengan impor dan backup, serta pembatalan restore. Buat ulang APK uji dari commit terbaru sebelum pengujian perangkat berikutnya.
