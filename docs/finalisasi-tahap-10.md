# Catbit Tahap 10 · penutupan beta

**Feature freeze.** Kandidat Android di 819999c, dasar ba0a51d. Hasil ini memperbarui status integrasi dan aksesibilitas pada laporan terdahulu. Cakupan persetujuan adalah penggabungan kode. Deployment dan distribusi APK tetap terpisah.

## Layanan staging pada Redmi Note 8 Pro

- Paket staging lama diperbarui tanpa uninstall atau clear data. Identitas proyek staging dan sertifikat Android sudah dicocokkan. Sesi Google yang ada berhasil menyegarkan token Firebase. Tidak dilakukan login ulang dengan akun lain.
- Firestore menerima satu dokumen transaksi sintetis Rp15.000 pada koleksi pengguna uji. Dua pembacaan dari server dipetakan melalui mapper aplikasi lalu diterapkan ke Room kosong. Hasil satu transaksi, nominal sesuai. Pengujian terarah ini tidak mengaktifkan sinkronisasi penuh yang dapat meneruskan antrean penghapusan. Sakelar awal mati dan antrean purge kosong.
- Setelah otorisasi Google Drive, daftar awal memuat nol arsip yang dikenali. Salinan pengaman sintetis di appDataFolder diunggah dan diunduh ulang. Digest cocok dan transaksi Rp15.000 beserta kunci yang sama ditemukan setelah pemulihan ke Room baru di HP yang sama. Versi staging biasa menampilkan arsip pada riwayat. Tidak ada rotasi atau penghapusan cloud. Satu dokumen Firestore dan satu salinan pengaman sengaja dipertahankan.
- Endpoint staging melaporkan rute Vikey pada waktu tes. Klien uji membatasi satu permintaan Chat dan satu scan gambar sintetis, tanpa retry. Hasil Chat sesuai Rp15.000. Total struk dan jumlah kelompok sesuai Rp20.000. Pengukuran meliputi parser, autentikasi dan permintaan layanan. Tidak ada foto atau kategori pengguna yang dikirim. Pengujian tidak mencakup pengambilan gambar kamera fisik atau endpoint produksi.
- Kode probe berada di luar repositori. APK staging dan APK UI offline biasa dikembalikan setelah pengujian. Tidak ada perubahan konsol atau proyek baru.

## Aksesibilitas dan startup

TalkBack aktif dengan touch exploration di perangkat. Lima gestur eksplorasi pada bilah navigasi menghasilkan lima kejadian fokus aksesibilitas. Sistem mengonfirmasi pengembalian daftar layanan dan status awal, tanpa TalkBack terikat. Bukti kejadian fokus tidak menilai pelafalan audio. PIN, panel, notifikasi dan animasi dicatat di [laporan optimasi](optimasi-tahap-10.md).

Sepuluh cold start per versi setelah pemanasan, 10.000 baris sintetis, stagingRelease R8, arm64, sumber sebelum optimasi dibanding kandidat akhir pada perangkat sama. Tiap peluncuran diperiksa COLD, jumlah baris dan halaman pertama 75. Waktu siap mencakup dua sinyal frame sesudah ringkasan dan daftar tersedia.

| Ukuran | Sebelum optimasi | Kandidat |
|---|---:|---:|
| Median siap dan rentang (ms) | 1.517 [1.463–2.490] | 1.533,5 [1.223–2.505] |
| Median TTID (ms) | 395 | 390 |
| Median PSS (MiB) | 71,17 | 71,50 |
| Median frame lambat saat startup | 7 | 6 |
| Suhu baterai (°C) | 34,9–35,0 | 35,2–35,9 |

Selisih median siap +16,5 ms atau +1,1%. Perlambatan 28% sebelumnya tidak terulang pada pasangan ini. Sampel kecil dan pengukuran berurutan. Risiko PSS pada 50.000 baris tetap dicatat, tanpa optimasi tambahan. Pencarian ASCII 50.000 baris turun dari 4.110 ke 351 ms dalam pengujian penyimpanan terdahulu.

## Regresi dan batas review

Sebelum optimasi, 390 tes lulus. Sesudah perubahan, delapan tes terarah dan 62 tes regresi lulus, tanpa gagal atau skip. Build staging debug dan kompilasi production debug lulus. Lint sebelumnya menghasilkan 0 error, 192 peringatan dan 3 hint. Tidak ada perubahan kode produk sesudah regresi terarah. Diff sejak dasar diperiksa untuk whitespace, kredensial dan sisa instrumentasi.

Tidak ada pengujian dua HP, penghapusan cloud nyata, proses mati tepat saat commit, alarm berkala di kondisi baterai rendah atau audit audio TalkBack. Seluruhnya tetap batas cakupan untuk tindak lanjut beta. Log mentah tetap lokal bersama bukti Tahap 10, termasuk stage-integration.log, stage-drive.log, stage-paid.log, acc-explore-events.log dan recheck-*.csv.
