# Draf PR lokal — Catbit Tahap 9 dan validasi Tahap 10

**Status draf.** Branch `codex/catbit-tahap-9` dibanding dasar `ba0a51d`. Checkpoint implementasi `8322f57`. Perubahan QA disimpan lokal setelah checkpoint. Tidak ada PR eksternal atau rilis.

## Ringkasan untuk peninjau

- Tahap 9 membawa tema Warm & Playful, navigasi dan panel baru, riwayat, laporan, Chat serta cadangan portabel Drive di appDataFolder. ZIP lokal terpisah.
- Tahap 10 menyamakan penulisan tipe kategori, transaksi dan rutin sesudah restore agar agregat SQL menghitung nominal. Format Catbit.book/1 dan skema Room tidak berubah.
- Panel PIN dapat digulir saat ruang vertikal terbatas. Tambahan tes memeriksa visibilitas, akses, transaksi, anggaran, pencarian, impor, ekspor, privasi dan pemulihan. Tes gambar laporan kini menunggu hasil akhir.

## Bukti dan tinjauan yang diminta

Sebelum optimasi, 390 tes di 64 kelas lulus, tanpa kegagalan, error atau skip. Tambahan 16 tes dalam 2 kelas dari checkpoint. Build staging debug dan kompilasi production debug berhasil. Lint produksi mencatat 0 error, 192 peringatan dan 3 saran. [Audit lengkap dan 70 kondisi](tahap-10.md) memisahkan tes lokal dari layanan dan perangkat. Tinjau khusus konsistensi buku portabel, risiko baris lama nonkanonis, perpindahan pemilik dan pengamanan sebelum penggantian buku. Periksa ulang kelima perbedaan produk di matriks.

## Sebelum merge atau rilis

- Verifikasi paket uji, tanda tangan dan draf lama. Selesaikan aksesibilitas, kamera, notifikasi serta benchmark fisik berpasangan.
- Dapatkan persetujuan pengujian layanan dan siapkan akun uji serta HP kedua. Validasi Drive, Auth, sinkronisasi dan Chat tanpa data pengguna.
- Jika perbaikan perlu ditarik, tinjau diff sesudah checkpoint dan batalkan hanya perubahan terkait melalui perubahan baru. Pertahankan database, sertifikat, arsip pengguna dan semua berkas lokal. Jangan gunakan format Drive lama untuk membaca buku portabel.

## Hasil optimasi terakhir

[Hasil sesudah optimasi](optimasi-tahap-10.md) mencakup 8 tes terarah dan 62 tes regresi. Median pencarian 50.000 transaksi turun dari 4.110 ke 351 ms. Tinjau kenaikan PSS dan startup 10.000 sebelum persetujuan. PIN dan notifikasi diuji sebagian di Redmi. Akses Google dan pengujian layanan nyata masih tertunda.
