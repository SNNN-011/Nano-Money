# Backlog pemeliharaan Catbit

Tiga saran dari review independen ulang build 9. Semuanya berprioritas P3, belum diimplementasikan dan tidak menghalangi penggabungan kode. Belum ada target versi.

- [ ] **P3-01 · Beri tahu pengguna saat pencadangan otomatis perlu diaktifkan kembali.** Tampilkan pemberitahuan satu kali jika migrasi izin lama atau pergantian akun menonaktifkan pencadangan. Arahkan pengguna ke pengaturan Drive dan tetap minta persetujuan sebelum mengaktifkannya. Lihat [AutoBackupConsent](../app/src/main/java/com/example/util/AutoBackupConsent.kt).
- [ ] **P3-02 · Catat jumlah dokumen Firestore yang dilewati.** Hitung kegagalan pemetaan per koleksi tanpa mencatat isi transaksi, ID dokumen, identitas akun atau informasi sensitif lainnya. Lihat [decodeDocument](../app/src/main/java/com/example/data/sync/SyncSession.kt).
- [ ] **P3-03 · Periksa sesi saat membaca dokumen lama.** Periksa izin dan sesi sebelum memulai pembacaan migrasi serta sebelum memproses hasilnya. Uji pencabutan sesi sebelum permintaan dan ketika respons masih ditunggu. Lihat [LegacyAdoption](../app/src/main/java/com/example/data/sync/LegacyAdoption.kt).
