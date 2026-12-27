# Catbit 1.0 build 8 · validasi kandidat

## Perubahan sejak build 7

- Beranda membaca ringkasan dan halaman transaksi yang dibutuhkan. Penggunaan memori, waktu buka, hasil PDF dan keterbatasan benchmark dicatat di [benchmark perangkat](benchmark-perangkat.md).
- Pemulihan melindungi rollback journal. Hapus dan edit transaksi memeriksa revisi lokal. Skema Room tetap versi 9.
- Pada build 8, sinkronisasi manual dan realtime memeriksa konflik dan menulis dalam satu transaksi Room per kelompok maksimal 100 dokumen. Sebelumnya edit lokal bisa menyela pembacaan dan penulisan saat sinkronisasi manual. Permintaan jaringan berjalan di luar transaksi. Kursor manual hanya maju sesudah pembacaan server berhasil dan seluruh kelompok selesai.
- Respons HTTP Drive ditutup juga ketika operasi gagal, token kedaluwarsa, atau isi respons tidak diperlukan. Versi aplikasi 1.0, kode produksi 8, staging tetap 7.

## Pembaruan terisolasi pada Redmi Note 8 Pro, Android 11

Paket uji R8 arm64 dengan sufiks .perfaudit memakai konfigurasi Firebase fiktif, tanpa izin internet. Pengujian menjalankan fungsi database dan cadangan secara langsung lewat aktivitas uji. Build 7 berasal dari 5819487. Build 8 dipasang dengan adb install -r di atas paket itu. Paket uji dihapus setelah verifikasi SHA-256. Tidak ada pembaruan paket harian.

| Pemeriksaan | Hasil |
|---|---|
| Pembaruan | WAL 2.439.072 byte sebelum pembaruan. Hash SHA-256 semua kolom dengan urutan kunci tetap cocok di kelima tabel. Ada 10.000 transaksi dan masing-masing satu kategori, anggaran, transaksi berulang serta pengaturan. Penanda preferensi UI dan perubahan terakhir Rp7 bertahan. Jumlah nominal mentah Rp149.995.007, termasuk baris terhapus. |
| Jurnal | PRAGMA journal_mode melaporkan wal pada build 7 dan delete pada build 8 di perangkat ini. TRUNCATE adalah pilihan Room untuk menonaktifkan WAL. SQLCipher benar-benar memakai rollback journal DELETE pada pengujian ini. Tidak ada pemaksaan PRAGMA. |
| Konkurensi | 4 penulis menjalankan 300 transaksi dua langkah. 5 pembaca melakukan 1.000 pemeriksaan jumlah dan 1.000 pembacaan jumlah baris, dengan dua snapshot cadangan. Pemeriksaan jumlah berpasangan dan kenaikan akhir 300 lulus. Waktu sekitar 7,5 detik. |
| Interupsi | Sesudah semua nominal diubah ke nol dalam transaksi terbuka, proses dihentikan paksa. Hash kelima tabel setelah dibuka kembali sesuai keadaan sebelum interupsi. Pemeriksaan integritas SQLite dan foreign key lulus. |
| Konflik | Pada 100 baris, 29 revisi diterapkan dan 71 baris pending atau menunggu hapus dilindungi. Pemutaran ulang menerapkan nol revisi. Tes Room terpisah memeriksa rollback seluruh kelompok saat penulisan kedua gagal. |
| Firestore | Emulator lokal 1.19.8 dengan firestore.rules proyek dan identitas sintetis. REST menguji 6 commit berisi total 120 transaksi, kueri berturut waktu, satu delta, empat koleksi lain, isolasi akun, penolakan akses anonim, penanda hapus dan pembatalan atomik batch yang mencoba menghidupkan ulang transaksi. |
| Drive | Interceptor OkHttp lokal dan token sintetis. Jalur aplikasi menangani 401, mengulang permintaan, membuat metadata, mengunggah data terenkripsi, membaca daftar, mengunduh dan mendekripsi. ZIP cocok byte per byte. Pemotongan 11 byte ditolak dan target dibersihkan. |
| Restore | Frasa salah ditolak. Setelah restore arsip terenkripsi yang dibuat sebelum perubahan Rp7 pada build 7 dan restart proses, seluruh hash cocok dengan snapshot awal, preferensi kembali dan nominal mentah Rp149.995.000. |
| Regresi | 340 tes staging debug dalam 57 kelas dan dua tes ReleaseFlavorTest production debug lulus tanpa skip. Android Lint production release memakai cache build 7, 0 error dan 196 peringatan. |

## Batas bukti dan langkah rilis

Pengujian server Firestore dan penggabungan di Android dilakukan terpisah. Belum ada pengujian menyeluruh melalui SDK Firestore dengan dua klien online, login OAuth nyata, Drive nyata, perpindahan kunci lintas perangkat atau putus daya fisik. Uji interupsi menghentikan proses saat transaksi terbuka. Waktu Beranda yang tercatat berasal dari putaran optimasi sebelumnya. Pengujian ini tidak mengukur ulang startup APK produksi bertanda tangan.

Sebelum distribusi, lakukan uji terbatas pada akun khusus dengan izin pemilik. Cocokkan sertifikat dengan build 7, uji pembaruan paket asli, sinkron dua perangkat, dan pulihkan cadangan pada perangkat berbeda. Simpan APK, checksum dan mapping R8 sesuai build. Jangan menurunkan versi dengan menghapus data aplikasi.
