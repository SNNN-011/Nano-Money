# Catbit 1.0 build 9 · tindak lanjut review independen

Dasar review adalah commit 50ab70a. Kode versi produksi naik dari 8 menjadi 9 agar dapat dipasang sebagai pembaruan. Varian staging tetap memakai kode 7. Tidak ada migrasi skema, penambahan dependensi, perubahan desain atau pengaturan server.

## Perbaikan dan bukti regresi

| Temuan | Perubahan | Tes pada ReviewRegressionTest |
|---|---|---|
| P1-01 | Form membawa revisi awal. UPDATE mensyaratkan kunci dan revisi yang sama serta baris aktif. Kegagalan mempertahankan draf dan meminta pengguna membuka ulang transaksi. | staleDraftCannotReplaceNewerAmount |
| P1-02 | Mutasi lokal mengambil revisi yang lebih besar dari revisi tersimpan. Konfirmasi push mensyaratkan status PENDING, kunci dan revisi sesuai. | lateAcknowledgementCannotConsumeRestoreBulkDeleteOrPurge, sameClockCannotReuseOtherCollectionsRevisions |
| P1-03 | Periksa generasi sesi, UID, ikatan buku, sakelar dan status pemulihan saat meneruskan batch ke SDK. Pencabutan menghentikan batch berikutnya. Permintaan yang sudah diserahkan ke SDK masih dapat selesai. | revocationDuringFirstCommitStopsNextBatch |
| P2-01 | Izin otomatis diikat ke ID akun Google yang cocok dengan akun Firebase. Tanpa pemilik atau setelah ganti akun, nyalakan ulang secara manual. Periksa kembali sebelum meminta token, saat retry dan sebelum unggah. Identitas izin tidak ikut backup. | backupRequiresFreshOptInOnAccountChangeAndRetry dan PrefsBackupCodecTest |
| P2-02 | Baca timestamp mentah. Sinkronisasi awal menerima waktu numerik tanpa memajukan kursor server dari jam perangkat. Kesalahan pemetaan satu dokumen tidak menggagalkan dokumen valid di sekitarnya. | malformedDocumentDoesNotDiscardNeighbours |
| P2-03 | Saat sinkronisasi, penanda hapus permanen cloud mengalahkan baris hasil pemulihan dengan kunci sama. Peringatan tampil sebelum restore lokal dan Drive. | permanentCloudPurgeWinsOverRestoredPendingRow |
| P2-04 | Lima tabel diperbarui di satu transaksi Room. Marker bertahan bila persiapan gagal dan dibersihkan sesudah commit. Sinkronisasi ditahan saat marker masih ada. | thirdTableFailureRollsBackAndKeepsMarkerForNextStart |

Tes dapat dijalankan lewat tugas Gradle :app:testStagingDebugUnitTest dengan filter --tests "*ReviewRegressionTest". Kelas pengujian berada di app/src/test/java/com/example/data/sync/ReviewRegressionTest.kt.

## Uji Redmi Note 8 Pro

Dua paket Android sementara menjalankan kode Room, SQLCipher dan SDK Firestore dari branch ini. Masing-masing punya proses dan database sendiri. Keduanya memakai identitas sintetis yang sama lewat emulator lokal. Tidak ada koneksi ke Firestore produksi. APK tes memasang titik interupsi setelah pemanggilan commit SDK dan sebelum menunggu jawabannya. Titik interupsi tersebut hanya ada di salinan pengujian di luar repo.

- A mengirim 120 transaksi. B menarik 120, lalu menarik ulang tanpa duplikasi. A membuka salinan lama dan menerima perubahan B menjadi Rp56.789 secara realtime. Upaya A menyimpan catatan Tunai dengan revisi lama ditolak. Nilai terbaru bertahan. Uji perangkat memanggil repository secara langsung untuk konflik, tanpa mengotomasi ketikan pada layar formulir.
- Ketika sinkronisasi manual dihentikan sesudah dispatch pertama, emulator menerima 20 dari 45 baris, dan 25 masih PENDING di Room. Hasil jalur otomatis sama. Setelah izin aktif lagi, 25 sisa di tiap skenario terkirim. Uji perangkat juga meliputi konfirmasi lama sesudah restore dari Sampah.
- Satu kelompok memuat waktu Long, Timestamp dan kolom tipe transaksi rusak. Dua dokumen valid berhasil diterapkan. Dokumen yang tidak dapat dipetakan tetap berada di emulator.
- Setelah B menghapus permanen satu transaksi, A memulihkan arsip terenkripsi yang dibuat saat buku masih memiliki 120 transaksi. Persiapan menandai 120 baris pending. Sinkronisasi hanya mengunggah 119 dan kunci yang dihapus permanen tidak muncul lagi.
- Trigger SQLite sementara menggagalkan pembaruan tabel ketiga. Antrean transaksi tidak berubah dan marker masih ada. Proses baru mencoba ulang, membersihkan marker dan berhasil menyinkronkan 119 transaksi dan satu kategori.
- Pengujian izin memakai preferensi terenkripsi pada Redmi dan ID akun sintetis. Pergantian akun membatalkan izin lama. Kedua APK uji dihapus seusai verifikasi hash. Emulator dan penerusan port ADB dihentikan.

## Drive, regresi dan batas pengujian

- Di Catbit Uji staging, sesi Drive uji yang sebelumnya terhubung digunakan untuk memilih arsip sintetis berisi 13 transaksi. Peringatan hapus permanen dan nama arsip diverifikasi sebelum konfirmasi. Pemulihan melaporkan 13 transaksi aktif dan 4 preferensi terenkripsi. Saldo Rp13.526.000 serta teks Beranda cocok dengan acuan. Daftar akhir berisi lima arsip sebelumnya dan satu cadangan pengaman tambahan. Pencadangan otomatis tetap nonaktif.
- Transfer Google Drive nyata dan rekonsiliasi purge dengan Firestore dijalankan secara terpisah. Pengujian kedua menggunakan arsip dengan enkripsi Drive pada paket sintetis dan server Firestore lokal. Tidak dilakukan perpindahan akun Google nyata, login OAuth baru atau pencabutan token nyata.
- Pengujian awal dengan beberapa kelas per JVM mengalami timeout Espresso pada onboarding. Proses tes yang macet dihentikan. Dengan konfigurasi standar proyek, seluruh 348 tes staging dalam 58 kelas dan dua tes konfigurasi production debug lulus tanpa skip, termasuk 11 tes OnboardingOverlayTest. Lint production release melaporkan 0 error dan 196 peringatan.
- Tidak ada benchmark ulang untuk startup, model atau PDF. Hasil terdahulu tetap merupakan pengukuran build sebelumnya. Build ini tidak mengubah query Beranda, mode jurnal, model lokal, renderer PDF atau skema Room.

## Artefak release

Kode aplikasi berasal dari commit 625baeb. APK Catbit-v1.0-9.apk berukuran 39.223.931 byte. SHA-256 fa8c768e9a2471567fd530f392db815e6cf2c582b502fef3a7383702df2eb4c3. Verifikasi apksigner v2 dan v3 lulus dengan satu sertifikat yang sama seperti build 8. Verifikasi alignment dan perbandingan entri kandidat sebelum dan setelah signing lulus.

Redmi menerima pembaruan langsung dari APK build 8 menggunakan install -r. Hash base.apk terpasang sesuai dengan kandidat bertanda tangan. Seluruh teks Beranda yang terbaca melalui ADB sama dengan acuan build 8, termasuk saldo Rp17.100, pemasukan Rp32.100 dan pengeluaran Rp15.000.

## Penutupan optimasi

Review independen ulang menyetujui revisi lokal 52afdd8 untuk digabungkan ke main. Ketiga temuan P1 dan keempat temuan P2 telah diselesaikan. Build 9 menggantikan build 7 sebagai kandidat rilis terbaru. Build 8 merupakan tahap pengujian antara keduanya.

Kode aplikasi yang disetujui dipertahankan. Riwayat publik diringkas untuk menjaga privasi metadata. Referensi commit pengujian pada laporan di direktori ini mengacu pada riwayat lokal.

Pengguna yang sebelumnya mengaktifkan pencadangan otomatis perlu memeriksa kembali pengaturan Drive setelah memperbarui aplikasi. Izin tanpa identitas pemilik dinonaktifkan. Saat sinkronisasi, transaksi yang sudah dihapus permanen di cloud akan dihapus kembali dari buku hasil pemulihan.

Pekerjaan optimasi ditutup. Tiga saran P3 dicatat di [backlog pemeliharaan](pemeliharaan.md). Persetujuan kode tidak mencakup publikasi APK atau aktivasi AI publik.
