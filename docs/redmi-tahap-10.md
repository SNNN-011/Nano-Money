> Catatan historis. [Hasil final beta dan integrasi staging](finalisasi-tahap-10.md) memperbarui status pengujian di bawah ini.

# Catbit Tahap 10 — hasil fisik Redmi Note 8 Pro

Pengukuran dilakukan pada 28 Desember 2026. Laporan ini menggantikan status ADB tertahan di laporan awal. **Belum siap rilis** karena masih ada pekerjaan aksesibilitas, verifikasi integrasi, memori dan pengujian gerak.

## Hasil utama

- Pada 10.000 transaksi, Beranda siap dalam median 1.204 ms, turun 46 ms dari build 9. PSS naik dari 74,6 ke 80,8 MiB. Pada 50.000 transaksi waktu siap hampir sama (1.453,5 ke 1.448 ms) dan PSS naik dari 75,8 ke 82,3 MiB. Median frame lambat saat startup naik dari 6 ke 7 pada buku berisi. Perbandingan Tahap 10 dengan checkpoint lebih dekat, sehingga kenaikan RAM sudah terlihat pada Tahap 9.
- Kandidat tetap membatasi halaman pertama menjadi 75 baris. Gulir tidak menunjukkan frame lambat dalam sampel. Masuk Kalender pertama menghasilkan lonjakan yang tidak muncul lagi saat diulang. Ukur lagi saat perangkat dingin dan periksa dekode atlas dan komposisi dengan profiler sebelum menyimpulkan sebab.
- Pengukuran memakai paket uji com.aistudio.pencatatkeuangan.nnomny.redesign9test, Android 11, layar 1080×2340, density override 411, skala font 0,81, baterai 100%, suhu baterai saat cold start 30,4–31,9 °C. Daya AC terdeteksi saat pemeriksaan. Suhu CPU dan frekuensi tidak dikunci. Seluruh varian memakai stagingRelease arm64, R8, ID uji, tanda tangan debug yang sama, tanpa INTERNET. Ini perbandingan terkontrol antarsumber dengan harness uji, bukan APK produksi. Urutan tetap dapat menguntungkan versi yang lebih akhir.

## UI

Sertifikat v2 lama cocok dengan berkas kandidat, hash lama e6c560d6827514dcf1f1bce221735286d684de5240e83ef95d16849222345dba. Sebelum update, formulir Catat sudah kosong. Draf GajiUji yang tercatat di bukti historis tidak muncul. Tidak ada aksi buang atau simpan. Pembaruan paket uji menggunakan install -r. Aplikasi asli tidak diakses. Tidak ada penghapusan buku, perubahan PIN, pengaturan sistem atau FLAG_SECURE.

Ketukan fisik pada area ikon dan label Chat, Kalender dan Laporan lalu Beranda berhasil 6/6 berdasarkan isi layar yang dibaca lewat UI Automator. Urutan cepat Chat → Kalender → Laporan → Beranda berhasil. Pengaturan → Back kembali ke Beranda. Catat → fokus nama → keyboard terbuka → Back menutup keyboard dan mempertahankan panel → Back kedua kembali ke Beranda. Pembalikan tema cepat berakhir di Beranda. Pergantian tema awal terdeteksi dari label aksi. Pemeriksaan semantik tidak dapat membuktikan piksel matahari, jari paw, perjalanan burung atau kelancaran rotasi. Label navigasi dilaporkan dengan bounds nol walau ketukan fisik berhasil. Perlu TalkBack langsung sebelum menyatakan aksesibilitas lulus.

Belum ada uji fisik PIN/notifikasi, TalkBack, skala besar, reduced motion, kamera, akun masuk, perubahan orientasi dan siklus resume lengkap. MainActivity meminta potret. Pengujian sebelumnya dalam Compose tetap terpisah. Tidak mengubah preferensi sistem HP untuk simulasi ini.

## Startup

Masing-masing dataset memakai satu pemanasan yang dikeluarkan dan sepuluh cold start lewat am start -W -S, sehingga ada 150 sampel. Data SQLCipher dipisahkan dari buku uji, dan digunakan ulang per ukuran. Rumus nominal dan tanggal mengikuti performa-catbit.md. Ready dihitung setelah total, bulan, daftar dan dua frame. Ada pembacaan count tambahan untuk mengecek dataset. TTID memakai TotalTime. PSS dan gfxinfo diambil sekitar satu detik sesudah siap. Satu TotalTime Android 1.060.819 ms pada 75 baris kandidat bertentangan dengan ready 1.430 ms dan durasi sesi. Nilai TTID itu saja diganti dengan pengukuran ulang 309 ms. Data asli tetap ada. Tabel berisi median [min–maks]. Baseline = build 9 ba0a51d, checkpoint = 8322f57, redmi = kandidat Tahap 10.

| N | Varian | Siap ms | TTID ms | PSS MiB | Lambat | Frame | p95 ms | Suhu °C |
|---:|---|---|---|---|---|---|---|---|
| 0 | baseline | 1490.5 [1195.0–2436.0] | 392.5 [308.0–1133.0] | 70.5 [68.4–74.9] | 7.0 [5.0–9.0] | 55.5 [53.0–57.0] | 150.0 [57.0–250.0] | 30.5 [30.4–30.5] |
| 75 | baseline | 1224.0 [1193.0–1346.0] | 305.5 [299.0–420.0] | 74.5 [74.3–75.1] | 6.0 [6.0–7.0] | 53.0 [52.0–55.0] | 57.0 [57.0–73.0] | 30.5 [30.5–30.5] |
| 76 | baseline | 1211.5 [1187.0–1280.0] | 305.5 [291.0–342.0] | 74.4 [73.3–75.1] | 6.0 [6.0–6.0] | 52.5 [51.0–54.0] | 61.0 [57.0–93.0] | 31.2 [30.5–31.2] |
| 10000 | baseline | 1250.0 [1205.0–1288.0] | 320.0 [299.0–396.0] | 74.6 [74.1–75.7] | 6.0 [6.0–7.0] | 53.5 [52.0–54.0] | 59.0 [57.0–77.0] | 31.4 [31.2–31.5] |
| 50000 | baseline | 1453.5 [1418.0–1521.0] | 320.0 [312.0–384.0] | 75.8 [75.4–79.1] | 6.0 [6.0–6.0] | 55.0 [54.0–57.0] | 59.0 [57.0–121.0] | 31.5 [31.5–31.8] |
| 0 | checkpoint | 1470.0 [1412.0–2405.0] | 396.5 [360.0–1123.0] | 74.0 [71.6–77.7] | 7.0 [7.0–7.0] | 77.5 [65.0–80.0] | 95.0 [89.0–133.0] | 31.8 [31.6–31.9] |
| 75 | checkpoint | 1209.5 [1178.0–1412.0] | 295.5 [284.0–451.0] | 80.0 [78.9–82.8] | 7.0 [7.0–8.0] | 62.0 [60.0–64.0] | 29.0 [25.0–61.0] | 31.6 [31.6–31.6] |
| 76 | checkpoint | 1223.0 [1190.0–1273.0] | 304.0 [288.0–364.0] | 79.0 [78.6–79.9] | 7.0 [6.0–7.0] | 61.5 [59.0–65.0] | 48.5 [25.0–65.0] | 31.6 [31.6–31.6] |
| 10000 | checkpoint | 1226.5 [1201.0–1299.0] | 301.0 [287.0–393.0] | 81.3 [79.3–84.2] | 7.0 [7.0–8.0] | 62.0 [61.0–63.0] | 33.0 [28.0–65.0] | 31.5 [31.5–31.6] |
| 50000 | checkpoint | 1435.5 [1412.0–1577.0] | 300.0 [282.0–312.0] | 83.8 [83.1–84.3] | 7.0 [7.0–8.0] | 75.0 [68.0–80.0] | 36.0 [25.0–73.0] | 31.5 [31.5–31.6] |
| 0 | redmi | 1497.0 [1406.0–2503.0] | 414.5 [366.0–1164.0] | 73.3 [72.3–78.4] | 7.0 [7.0–8.0] | 80.5 [62.0–85.0] | 93.0 [69.0–150.0] | 31.3 [30.9–31.3] |
| 75 | redmi | 1217.0 [1204.0–1430.0] | 302.0 [287.0–363.0] | 79.5 [79.0–82.7] | 7.0 [6.0–8.0] | 78.0 [64.0–96.0] | 27.0 [23.0–38.0] | 30.9 [30.9–31.1] |
| 76 | redmi | 1209.0 [1177.0–1244.0] | 287.0 [278.0–307.0] | 79.8 [79.1–80.4] | 7.0 [7.0–7.0] | 85.0 [64.0–110.0] | 26.0 [22.0–57.0] | 31.1 [31.1–31.1] |
| 10000 | redmi | 1204.0 [1176.0–1223.0] | 292.5 [281.0–307.0] | 80.8 [80.0–81.2] | 7.0 [6.0–8.0] | 64.0 [62.0–111.0] | 32.5 [24.0–61.0] | 31.0 [31.0–31.1] |
| 50000 | redmi | 1448.0 [1416.0–1546.0] | 297.5 [286.0–333.0] | 82.3 [81.7–83.0] | 7.0 [6.0–8.0] | 86.5 [68.0–102.0] | 28.0 [24.0–38.0] | 31.0 [31.0–31.0] |

| N | Siap vs 9 | TTID vs 9 | PSS vs 9 | Siap vs checkpoint | TTID vs checkpoint | PSS vs checkpoint |
|---:|---:|---:|---:|---:|---:|---:|
| 0 | +0.4% | +5.6% | +3.9% | +1.8% | +4.5% | -1.0% |
| 75 | -0.6% | -1.1% | +6.7% | +0.6% | +2.2% | -0.6% |
| 76 | -0.2% | -6.1% | +7.2% | -1.1% | -5.6% | +1.0% |
| 10000 | -3.7% | -8.6% | +8.3% | -1.8% | -2.8% | -0.6% |
| 50000 | -0.4% | -7.0% | +8.6% | +0.9% | -0.8% | -1.8% |

## Transisi dan gulir pada 50.000 transaksi

| Versi | Kalender 1, 2, 3 (lambat/frame) | p95 ms | 12 usapan | p95 per 4 usapan, ms |
|---|---|---|---|---|
| Build 9 | 5/41, 1/44, 1/44 | 36, 9, 7 | 0/664 | 5, 8, 8 |
| Checkpoint | 2/62, 0/45, 0/45 | 11, 8, 8 | 0/690 | 6, 9, 9 |
| Tahap 10 | 32/75, 1/45, 1/45 | 20, 10, 9 | 0/686 | 8, 9, 8 |

Pengulangan tambahan setelah tiga cold start kandidat menghasilkan 1/65, 1/63 dan 1/63, dengan p95 8, 9 dan 8 ms. Pengulangan menunggu 3 detik setelah peluncuran sehingga kondisi waktunya berbeda. Build 9 menggulir daftar di Dashboard sedangkan dua versi baru menggulir Semua transaksi. Kecepatan dan jumlah frame tidak dapat dibandingkan persis.

## Operasi penyimpanan fisik

Tiga putaran per ukuran setelah pemanasan 200 baris. Angka dalam ms, median [min–maks]. Basis data SQLCipher baru dibuat khusus per putaran. Impor mengukur mergeAll untuk objek yang sudah diurai. Cari mengukur baca seluruh baris lalu filter Kotlin tanpa debounce, IME, UI atau peta nama kategori. Arsip adalah snapshot lokal. Pulih mencakup validasi dan penggantian transaksional ke DB kosong, tanpa finish preferensi atau jaringan. Hitungan dan total dibandingkan sesudah restore. Format book/1 belum ada pada build 9 sehingga tidak diukur untuk baseline. Pengujian terpisah ini tidak memulihkan apa pun ke buku pengguna.

| N | Varian | Impor | Cari | Arsip | Pulih |
|---:|---|---|---|---|---|
| 0 | iobaseline | 1 [1–1] | 3 [3–3] | N/A | N/A |
| 75 | iobaseline | 17 [17–18] | 10 [8–10] | N/A | N/A |
| 76 | iobaseline | 14 [14–21] | 7 [7–8] | N/A | N/A |
| 10000 | iobaseline | 526 [445–569] | 150 [146–161] | N/A | N/A |
| 50000 | iobaseline | 4396 [4111–4621] | 4034 [3961–4072] | N/A | N/A |
| 0 | iocheckpoint | 1 [1–2] | 4 [3–4] | 3 [2–6] | 9 [9–13] |
| 75 | iocheckpoint | 15 [14–15] | 7 [7–7] | 5 [4–6] | 22 [21–22] |
| 76 | iocheckpoint | 14 [12–19] | 6 [5–7] | 6 [5–7] | 20 [18–23] |
| 10000 | iocheckpoint | 429 [428–479] | 157 [144–204] | 201 [194–224] | 779 [647–790] |
| 50000 | iocheckpoint | 4151 [3979–4585] | 3993 [3775–4022] | 3228 [3095–3350] | 3678 [3639–3720] |
| 0 | storage | 1 [0–1] | 3 [3–4] | 3 [3–6] | 10 [9–17] |
| 75 | storage | 16 [12–22] | 6 [5–10] | 5 [5–5] | 23 [21–25] |
| 76 | storage | 18 [15–20] | 7 [5–8] | 5 [3–5] | 28 [23–39] |
| 10000 | storage | 486 [474–533] | 159 [157–200] | 208 [199–227] | 805 [781–816] |
| 50000 | storage | 4433 [4330–4558] | 4110 [4045–4135] | 3188 [3046–3440] | 3764 [3727–4296] |

## Penutupan

iobaseline = build 9, iocheckpoint = Tahap 9, storage = kandidat. Pada 50.000 transaksi pencarian penuh 4,11 detik perlu optimasi. Pengukuran startup tidak membuktikan pencarian cepat. Setelah tes APK UI Tahap 10 offline biasa dipasang kembali dan saldo uji awal tetap terlihat. Tidak ada uninstall atau clear data. DB benchmark terpisah tetap berada di ruang paket uji. Tugas mapping Crashlytics sempat dijalankan oleh build kandidat awal dengan ID sintetis. Penerimaan file tidak terkonfirmasi. Build pembanding dan penyimpanan mengecualikan tugas tersebut.

Bukti di ../../01a2b9df-842a-7a70-8e38-b701c518209b/ meliputi cold-*.csv, frames-*.txt, repeat.log, storage-*.log, *-apk.txt serta JSON UI. Tidak ada perubahan source produk dalam sesi fisik.
