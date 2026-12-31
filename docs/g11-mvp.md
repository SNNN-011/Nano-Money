# Catbit G11 · kandidat produksi 13

Kandidat ini membawa antarmuka dan optimasi G11 dari PR #24. Perubahan MVP menjaga integritas buku:

- Penulisan jadwal rutin memeriksa identitas dan revisi saat menyimpan ke Room. Jadwal lama yang masih terbuka tidak dapat menimpa jadwal lain yang memakai ulang ID setelah restore.
- Adopsi Firestore membaca dari server dan tidak menandai proses selesai setelah pembacaan atau penulisan gagal. Pemeriksaan konflik dan penulisan Room dijalankan dalam transaksi yang sama.

## Pengujian staging

- 279 kasus unit unik lulus berdasarkan hasil terakhir per kasus. Build dan lint vital staging release lulus.
- Redmi Note 10 Pro: startup, tab, tema, CRUD, laporan, PIN, Chat lokal dan backup/restore lokal polos dan berpassword. Password salah mempertahankan isi buku. Pemilik mengonfirmasi pengiriman pengingat otomatis pada jam terjadwal.
- Redmi Note 8 Pro: Drive akun A dan Firestore staging. Restore dibandingkan dengan isi buku. Sinkronisasi ulang tidak menggandakan transaksi; edit offline terkirim saat jaringan kembali dan dipulihkan lagi dari server. Konflik lokal/server diuji pada satu transaksi sintetis.
- Drive akun B di Redmi Note 10 Pro berhasil memuat daftar kosong tanpa menampilkan arsip akun A. Restore arsip lokal di Note 8 Pro berhasil melalui penyimpanan internal → Documents; jalur Unduhan perangkat tersebut menampilkan ukuran `0 B` dan tidak membuka berkas yang sama.

## Build produksi

`versionCode` 13 memisahkan kandidat G11 dari build 11 dan jalur Beta offline yang sudah menggunakan versi 12. Paket produksi tetap `com.aistudio.pencatatkeuangan.nnomny`, ARM64, Android 8 atau lebih baru. Gunakan konfigurasi Firebase produksi lokal yang diabaikan Git dan kunci produksi yang sama dengan build 11.

```powershell
.\gradlew.bat :app:assembleProductionRelease :app:lintVitalProductionRelease -x :app:uploadCrashlyticsMappingFileProductionRelease
```

APK produksi harus diverifikasi dengan `tools/verify_apk.py --certificate` dan sertifikat produksi tepercaya, lalu diuji pada pemasangan terisolasi. APK unsigned hanya untuk pemeriksaan lokal.

## Verifikasi kandidat produksi

- Build dan lint vital release lulus. APK ARM64 bertanda tangan v2/v3 dengan sertifikat produksi yang sama seperti build 11. SHA-256 APK: `be7b18cbc00d5b7ab51bdf4e93e2c6624c37447bb9bc317f7133274d15795ea6`. Lima library native memenuhi alignment 16 KB.
- Instalasi baru yang terisolasi di Redmi Note 8 Pro: startup, navigasi, tema, restore dan ekspor lokal lulus. Setelah restart, semua isi arsip sintetis cocok: tiga transaksi termasuk Sampah, dua kategori, satu anggaran dan dua jadwal. Aktivasi jadwal yang dijeda menghasilkan satu transaksi susulan; jadwal bisa dijeda lagi. Tidak ditemukan crash paket produksi selama pemeriksaan.
- Uji akun Google, Drive dan Firestore memakai staging. Pemasangan kandidat ini tidak mengganti build produksi yang sudah ada di perangkat lain.
