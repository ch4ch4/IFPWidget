# IFP Siap Instal: widget homescreen

Widget Android yang menampilkan unit **SIAP DIINSTAL** (belum ada teknisi) milik satu koordinator, dalam bentuk pohon yang bisa dibuka/ditutup dan di-scroll:

```
▼ 📁 JAWA TIMUR (9 Unit)
    ▼ 📁 Kab. Lumajang (9 Unit)
        ▼ 📁 Tempursari (9 Unit)
              📄 SD NEGERI BULUREJO 01 (3 Unit) ⚡
              📄 SD NEGERI KALIULING 03 (3 Unit) ⚡
▶ 📁 JAWA TENGAH (6 Unit)
```

Panah ▶ = tertutup, ▼ = terbuka. Ketuk baris provinsi, kabupaten/kota, atau kecamatan untuk membuka/menutup. Angka di tiap baris adalah total unit di bawahnya, baik terbuka maupun tertutup. ⚡ = sekolah sasaran listrik.

Di pengaturan aplikasi ada kotak centang **Tampilkan garis cabang pada pohon**: aktif = pohon dengan garis penghubung (├ └), nonaktif = hanya indentasi. Simpan lagi agar widget berubah.

## Build

Syarat: Android Studio Koala (2024.1) atau lebih baru, JDK 17 (bawaan Android Studio).

1. Buka folder `IfpWidget` di Android Studio, tunggu Gradle sync selesai.
2. Colok HP (USB debugging aktif) lalu klik Run, atau **Build → Build APK(s)** dan pasang `app/build/outputs/apk/debug/app-debug.apk`.
   Pakai build **debug**: sudah ditandatangani otomatis. Build release tanpa keystore tidak bisa dipasang.

Kalau membangun lewat terminal dan belum ada `gradlew`, jalankan sekali `gradle wrapper --gradle-version 8.7`, lalu `./gradlew assembleDebug`.

## Pemakaian

1. Buka aplikasi **IFP Siap Instal**, isi username dan password, lalu **Simpan dan sinkron sekarang**.
2. Tekan **Pasang widget ke homescreen** (atau tekan lama homescreen → Widget → IFP Siap Instal).
3. Di widget: **Tutup semua** merapikan pohon, ikon panah melingkar menyinkronkan manual, ketuk judul membuka pengaturan.

Username dan password disimpan terenkripsi (Android Keystore). Token login disimpan juga dan diperbarui otomatis saat server menjawab 401/403.

## Export gambar (PNG/JPG)

Buka lewat tombol **Export** di header widget, atau tombol **Export gambar** di layar utama aplikasi.

1. Centang wilayah yang mau diexport. Mencentang provinsi/kabupaten/kecamatan otomatis mencentang isinya. Ketuk baris (bukan kotaknya) untuk membuka/menutup. Di baris yang terpilih sebagian, angka tampil sebagai `2 / 3 Unit`.
2. Pilih format (PNG atau JPG), resolusi (1200 / 1800 / 2400 px lebar), dan opsi: **Sekolah** (sertakan daftar sekolah), **Gelap** (tema gelap, bawaan terang), **Garis** (garis cabang).
3. **Simpan ke galeri** (folder Pictures/IFP) atau **Bagikan** (WhatsApp, Telegram, dll.).

Gambar selalu menampilkan pohon terbuka penuh dengan jumlah unit di tiap baris. Nama panjang dibungkus ke baris berikutnya, jadi tidak ada yang terpotong. Teks dan garis digambar sebagai vektor sehingga tetap tajam di resolusi tinggi. Kalau hasilnya terlalu tinggi, otomatis dipecah menjadi beberapa gambar (halaman 1/2, 2/2, ...) tanpa memotong baris di tengah. Kalau muncul pesan memori tidak cukup, turunkan resolusi atau pilih lebih sedikit wilayah.

## Assign teknisi

Buka lewat tombol **Assign teknisi** di layar utama aplikasi. Halaman ini selalu menyinkron data dan daftar teknisi saat dibuka.

1. **Pilih teknisi** (cari dengan kode atau nama). Daftarnya hanya teknisi anggota tim yang `is_validated` dan `is_assignable`, dan mengikuti filter provinsi/kabupaten. Kalau filter kabupaten kosong tetapi semua sekolah yang dicentang berasal dari satu kabupaten/kota, daftar mengikuti kabupaten/kota itu.
2. Begitu teknisi dipilih, centangan dikosongkan, dan daftar hanya menampilkan titik di **provinsi dan kabupaten/kota yang sama** dengan teknisi (kecamatan tidak dipakai, karena tidak semua teknisi punya kecamatan). Dropdown provinsi/kabupaten terkunci sampai kamu menekan **Hapus teknisi**.
3. Centang sekolah (atau kecamatan/kabupaten/provinsi untuk memilih semuanya). Mencentang satu sekolah otomatis memilih **semua ID transaksinya**, dikelompokkan per NPSN. Ada kolom cari (ID transaksi, NPSN, nama sekolah, wilayah) dan filter ⚡ sasaran listrik.
4. Tekan **ASSIGN**, cek ringkasannya di dialog, lalu konfirmasi. Semua ID dikirim dalam satu request `PATCH /api/transaksi/bulk/assign_teknisi` dengan body `{ids, kode_teknisi}`.
5. Kalau berhasil: muncul pesan dari server, centangan dikosongkan, data dimuat ulang, dan teknisi tetap terpilih supaya kamu bisa lanjut memilih sekolah lain. Kalau gagal: pesan dari server ditampilkan di dialog (atau "Gagal assign teknisi." bila server tidak mengirim pesan), dan centangan dibiarkan.

**Mode debug:** aktifkan saklar *Mode debug* di layar utama untuk pengetesan. Saat aktif, menekan ASSIGN (setelah konfirmasi) **tidak mengirim apa pun**. Sebagai gantinya muncul popup berisi method, endpoint, header, jumlah ID, dan body JSON persis seperti yang akan dikirim (tanpa token), dengan tombol **Salin**. Judul halaman Assign menampilkan "(DEBUG)" selama mode ini aktif. Matikan saklarnya untuk assign sungguhan.

Hanya sekolah yang ID-nya sudah tersimpan yang bisa di-assign. Setelah memperbarui aplikasi dari versi lama, tekan **Muat ulang** sekali supaya ID transaksi ikut tersimpan (otomatis terjadi saat halaman dibuka).

## Interval sinkron

| Pilihan | Cara kerja |
|---|---|
| 15, 30, 60 menit | WorkManager periodik |
| 5 menit | WorkManager 15 menit sebagai cadangan, ditambah alarm yang menjadwalkan dirinya lagi |

Pilihan 5 menit adalah target, bukan jaminan: Android bisa menundanya saat HP idle (Doze) atau mode hemat baterai, dan sedikit lebih boros baterai. Matikan optimasi baterai untuk aplikasi ini, dan nyalakan *Autostart* di Xiaomi/Oppo/Vivo.

## Struktur kode

| File | Tugas |
|---|---|
| `ApiClient.kt` | Login, ambil semua halaman jadwal |
| `Syncer.kt` | Login/ulang login, ambil data, simpan, gambar ulang widget |
| `Store.kt` | Data, state buka/tutup, kredensial terenkripsi |
| `Models.kt` | Pohon provinsi → kabupaten → kecamatan → sekolah dan format baris |
| `IfpWidgetProvider.kt` | Widget, tombol, ketukan baris |
| `IfpListService.kt` | Isi `ListView` widget |
| `SyncScheduler.kt`, `SyncWorker.kt`, `Receivers.kt` | Jadwal sinkron dan pemasangan ulang setelah reboot |
| `MainActivity.kt` | Layar login, interval, tombol pasang widget |
| `AssignActivity.kt`, `Assigner.kt` | Halaman assign teknisi dan pemanggilan API (login ulang otomatis) |
| `ExportActivity.kt`, `ImageExporter.kt`, `Gallery.kt` | Pilih wilayah, gambar ke PNG/JPG, simpan ke galeri / bagikan |

## Yang diasumsikan tentang API

- Login: `POST /api/auth/login`, token ada di `data.token` pada respon (cadangan: `response_body.data.token`).
- Data: `GET /api/transaksi/jadwal?...` dengan header `Authorization: Bearer <token>`, daftar ada di `data.data`, jumlah halaman di `data.meta.page_count`.
- Satu "unit" = satu baris transaksi.
- Maksimal 20 halaman (2000 unit) diambil per sinkron.

Kode ini ditulis tanpa dikompilasi dan diuji langsung di perangkat. Kalau ada error build atau widget berperilaku aneh, kirim pesan error atau gejalanya.
