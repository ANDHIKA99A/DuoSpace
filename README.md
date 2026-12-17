# DuoSpace — Dual Pane File Manager (Android)

Dua panel independen (SOURCE dan DESTINATION) untuk COPY, MOVE dan PASTE file/folder
tanpa bolak-balik folder. Kotlin + Jetpack Compose (Material 3), MVVM + Repository,
Storage Access Framework, Kotlin Coroutines.

| | |
|---|---|
| Package | `com.duospace.filemanager` |
| minSdk / targetSdk / compileSdk | 30 (Android 11) / 35 / 35 |
| Toolchain | AGP 8.7.3, Gradle 8.11.1 (wrapper), Kotlin 2.0.21, Compose BOM 2024.12.01, JDK 17 |
| Izin | Tidak ada izin storage. Hanya `FOREGROUND_SERVICE(_DATA_SYNC)`, `POST_NOTIFICATIONS`, dan untuk Sambung ke laptop `INTERNET` + `WAKE_LOCK` |

## Build

```bash
./gradlew testDebugUnitTest      # 92 test (operasi, ZIP, sesi shell, util, pencarian, server laptop, render tampilan)
./gradlew lintDebug
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
```

Salinan APK terakhir ada di `dist/`. APK release diperkecil dengan R8 dan, selama
`keystore.properties` belum ada, ditandatangani dengan **debug key** (bisa dipasang untuk
pengujian, tidak untuk Play Store). Untuk kunci rilis sendiri, buat `keystore.properties`
di root project:

```properties
storeFile=path/ke/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## Tampilan

- Semua teks di aplikasi berbahasa Indonesia: Sumber, Tujuan, Salin, Pindah, Tempel, Batal;
  dialog nama sama: Ganti, Beri nama baru, Lewati, Ganti semua, Lewati semua. Tanggal dan
  ukuran selalu format Indonesia ("15 Des 2025 07.00", "46,5 MB").
- Latar petrol (biru-hijau gelap) sebagai tema utama; **amber** = panel Sumber (asal item),
  **cyan** = panel Tujuan. Warna ada di `ui/theme/Color.kt`, tidak di layar masing-masing.
- Font Plus Jakarta Sans buatan Tokotype, Indonesia (`res/font/`, lisensi SIL OFL di
  `licenses/PlusJakartaSans-OFL.txt`): huruf terbuka dan bulat, tetap jelas di ukuran kecil.
- Garis rute di action bar: "Download ╌╌▶ files" menunggu Tempel; saat berjalan garis
  terisi sesuai progres.
- Kontras teks ≥ 4.5:1 dan ikon/batas checkbox ≥ 3:1 di tema gelap dan terang; target
  sentuh ≥ 48dp. Di layar pendek (landscape) status dan tombol jadi satu baris.
- Logo: map Sumber (amber) dan map Tujuan (cyan) dengan selembar dokumen yang menyeberang di
  antaranya. Geometri yang sama dipakai ikon launcher (`ic_launcher_foreground.xml`), ikon
  bertema Android 13+ (`ic_launcher_monochrome.xml`), ikon notifikasi, dan logo di aplikasi
  (`DuoSpaceLogo.kt`).
- Animasi pembuka (Android 12+, `splash_logo_animated.xml`, 840 ms, sekali jalan): kedua map
  masuk dari samping, lalu dokumen bergeser dari Sumber ke tengah. Frame terakhir sama dengan
  ikon launcher. `MainActivity` menahan splash sampai animasi selesai lalu memudarkannya;
  bila animasi dimatikan di Opsi pengembang, splash tidak ditahan.
- `ScreensRenderTest` merender 12 kondisi layar (tab, clipboard, progres, terang, lebar,
  HP kecil + teks 130%, landscape, cari di folder, cari di subfolder, isi ZIP, Sambung ke laptop
  belum mulai dan sedang berjalan) dan `BrandRenderTest`
  merender ikon ke `app/build/screens/` lewat Robolectric, tanpa perangkat.

## Struktur

```
app/src/main/java/com/duospace/filemanager/
  domain/model        FileItem, ClipboardState, TransferRequest, OperationProgress/Result, ConflictInfo, AppSettings
  domain/repository   DocumentStorage (antarmuka akses dokumen)
  domain/usecase      ValidateTransferUseCase (cegah salin ke diri sendiri, dll.), ListDirectoryUseCase
  data/storage        SafDocumentStorage (DocumentsContract: list, create, stream, rename, move, ruang kosong)
  data/repository     FileBrowserRepository (root/izin persisten, listing)
  data/preferences    SettingsRepository (DataStore)
  operations          CopyManager, MoveManager, ConflictManager, ProgressManager,
                      OperationController, FileClipboard, FileOperationService (foreground)
  share               LocalHttpServer, ShareApi (API untuk browser laptop), LaptopShareController, LaptopShareService
  viewmodel           MainViewModel, PanelViewModel (Source/DestinationViewModel), SettingsViewModel, LaptopShareViewModel
  ui                  home, panel, browser, components, dialogs, settings, share, theme
app/src/main/assets/web/index.html   halaman yang dibuka di browser laptop
  util                nama unik, sorting, path dokumen, format, tipe file
app/src/test/...      FakeDocumentStorage (filesystem in-memory) + test operasi dan util
```

## Cara kerja operasi file

- **COPY/MOVE** menaruh item terpilih (beserta URI sumber dan folder induknya) ke clipboard internal.
  **PASTE** menjalankan operasi ke folder yang sedang terbuka di panel DESTINATION.
- Sebelum menulis: item clipboard disegarkan, seluruh isi dihitung (file, byte), ruang kosong diperiksa,
  dan folder yang ditempel ke dalam dirinya sendiri/subfoldernya ditolak.
- **Salin rekursif**: struktur folder dipertahankan, termasuk folder kosong. Setiap file
  di-stream (buffer 256 KB), lalu diverifikasi ukurannya; checksum CRC32 bila diaktifkan (selalu untuk MOVE).
  File setengah jadi dihapus bila gagal/dibatalkan.
- **Konflik**: dialog Replace / Skip / Rename / Replace All / Skip All. Replace untuk folder = gabungkan.
  Replace file aman: tulis ke file sementara → verifikasi → file lama di-rename jadi cadangan →
  file baru di-rename ke nama asli → cadangan dihapus. Bila langkah mana pun gagal, file lama dikembalikan.
- **MOVE**: memakai `DocumentsContract.moveDocument` bila satu volume dan tidak ada konflik; selain itu
  salin → verifikasi checksum → hapus sumber per file. Folder sumber hanya dihapus jika sudah kosong,
  jadi item yang di-skip atau gagal tidak pernah hilang.
- **Penyimpanan penuh** (ENOSPC) menghentikan operasi; file yang sedang ditulis dihapus.
- Operasi berjalan di scope aplikasi + **foreground service** (notifikasi progres dengan tombol Batalkan),
  sehingga tetap berjalan saat aplikasi ditutup atau layar diputar.

## Sambung ke laptop (WiFi)

Ikon laptop di bar atas membuka layar **Sambung ke laptop**. Tekan **Mulai**, lalu di laptop buka
alamat yang tampil (mis. `192.168.1.5:8686`) di browser dan masukkan **PIN 6 angka** dari HP.
Tidak perlu kabel atau aplikasi di laptop. HP dan laptop harus di WiFi yang sama, atau laptop
tersambung ke hotspot HP (alamat hotspot ikut ditampilkan).

- Laptop melihat folder yang sama dengan panel: folder SAF yang sudah dipilih, ditambah
  Penyimpanan internal/Download/Android/data/obb bila Shizuku siap. Bisa unduh file, unduh folder
  sebagai ZIP, lihat gambar/video/audio/teks di tab baru, kirim file (tombol atau drag & drop,
  dengan progres per file) dan buat folder. Kiriman ke HP bisa dimatikan ("hanya unduh").
- Kiriman ditulis ke file sementara, ukurannya dicek, baru diberi nama asli; nama yang sudah ada
  jadi "nama (1).ext", file lama tidak ditimpa. Kiriman yang terputus dihapus. Ruang kosong dicek
  sebelum menerima. Panel yang sedang membuka folder tujuan langsung dimuat ulang.
- Keamanan: PIN baru setiap kali Mulai; PIN benar memberi cookie sesi (HttpOnly, SameSite=Strict)
  yang hanya berlaku selama server itu berjalan. 5 PIN salah mengunci login 30 detik, lalu dua kali
  lipat tiap salah lagi (maks. 10 menit). File dan folder diakses lewat handle dari daftar, bukan
  path, jadi browser tidak bisa keluar dari folder yang dibagikan. POST butuh header `X-DuoSpace`,
  Host harus alamat IP (menahan DNS rebinding), dan unduhan dikirim dengan `CSP: sandbox` agar file
  HTML dari HP tidak bisa menjalankan skrip di halaman ini. Koneksinya HTTP biasa (tanpa enkripsi),
  jadi pakai di WiFi yang dipercaya. PIN tidak tampil di notifikasi layar kunci.
- Server HTTP kecil buatan sendiri (`share/LocalHttpServer`, tanpa library): satu permintaan per
  koneksi, body hanya dengan Content-Length. Berjalan di foreground service `dataSync` dengan
  WiFi lock + wake lock selama aktif, dan berhenti otomatis setelah 15 menit tanpa aktivitas.
- Tanpa QR: laptop umumnya tidak bisa memindai QR, jadi alamat dan PIN ditampilkan besar.
- Di beberapa HP (terlihat di Infinix/HiOS), mengusap DuoSpace dari daftar aplikasi terbaru ikut
  mematikan foreground service, jadi sambungan putus. Layar menampilkan peringatan selama server aktif.

## Status

**Selesai**: dual pane independen (berdampingan ≥600dp; Tab atau Atas-bawah di layar kecil), breadcrumb,
kembali/root/refresh, sorting nama/ukuran/tanggal, ikon per tipe, multi-select, folder baru, tukar panel,
pemilihan folder via SAF + izin persisten, COPY/MOVE/PASTE rekursif, conflict manager, progress
(bar, file aktif, jumlah, ukuran, status, Cancel), notifikasi, Settings (tema gelap/terang/sistem,
tampilan file, urutan bawaan, tata letak, verifikasi checksum, kelola/cabut izin folder, info aplikasi),
pencarian (saring folder ini saat mengetik; "Cari di semua subfolder" untuk cari mendalam, maks. 500 hasil),
membuka file: ketuk .zip untuk melihat isinya seperti folder (hanya baca; isinya bisa disalin ke folder lain,
termasuk Android/data), ketuk file lain untuk "Buka dengan" aplikasi lain (file dari Shizuku atau dari dalam ZIP
disalin dulu ke cache lalu dibagikan hanya-baca lewat FileProvider). RAR/7z dan ZIP berpassword belum bisa
dibuka di dalam DuoSpace; APK tidak dipasang dari DuoSpace,
penjelasan batasan Android 11+.

**Belum diuji di perangkat**: belum ada perangkat/emulator terhubung saat pengembangan.
Sambung ke laptop diuji lewat unit test (server sungguhan di JVM + filesystem tiruan) dan halaman
webnya dicoba di Chrome (login, jelajah, unduh, kirim). Juga dicoba di Infinix NOTE 50X 5G (Android 16)
lewat WiFi: login, jelajah folder SAF dan Shizuku, unduh 20 MB dan kirim 3/10 MB (isi identik), sekitar 4–5 MB/s.
Logika operasi diuji lewat unit test dengan filesystem tiruan; jalur SAF dan UI perlu diuji manual
(lihat daftar di bawah).

**Belum dikerjakan (di luar lingkup)**: hapus/rename item dari UI, pratinjau di dalam aplikasi,
operasi antrean (lebih dari satu paste sekaligus), string resource untuk multi-bahasa (teks UI masih di kode, Bahasa Indonesia).

## Akses penuh lewat Shizuku (Download, root, Android/data, Android/obb)

Pemilih folder sistem (SAF) di Android 11+ menolak root penyimpanan, folder `Download` itu sendiri,
`Android/data` dan `Android/obb`. Untuk itu DuoSpace punya backend kedua:

- `data/shizuku/ShellFs` menjalankan perintah toybox kecil (`find`+`stat`, `cat`, `mkdir`, `mv`,
  `rm`, `stat -f`) sebagai **user shell** (uid 2000) di dalam proses Shizuku yang sudah berjalan
  (`Shizuku.newProcess`). Path selalu dikirim sebagai argumen `$1`/`$2`, tidak ditempel ke skrip.
  Perintah kecil berjalan di **satu sesi `sh`** yang tetap terbuka (bukan satu proses per perintah):
  di HP uji, satu program baru butuh ~20 ms dan `printf` bukan builtin, jadi sesi memakai builtin
  `print` mksh. File sampai 512 KB ditulis lewat sesi itu (teks dengan `print`, biner lewat
  `base64`); file lebih besar lewat pipa `cat` sendiri, dan saat stream ditutup kode keluar dicek,
  jadi error seperti "No space left on device" tetap terlapor. Mengganti file = satu `mv -f`
  (atomik). Uji di Infinix X6857 lewat adb: 100 file kecil diganti 5,7 detik (sebelumnya 34–36 detik). `mv` hanya dipakai bila sumber dan tujuan satu device.
- Dulu dipakai Shizuku *user service*, tetapi di sebagian Android 16 (terbukti di Infinix X6857)
  Shizuku gagal memulainya: `NullPointerException` di `LoadedApk.makeApplicationInner`.
- `ShizukuDocumentStorage` membungkusnya sebagai `DocumentStorage`; `RoutingDocumentStorage` memilih
  backend per item (URI `shizuku://shell/<path>` vs `content://`). Engine COPY/MOVE/konflik/verifikasi
  tetap sama, termasuk salin antar backend (mis. Download via SAF → Android/data via Shizuku).
- Di pemilih folder ada entri **Penyimpanan internal, Download, Android/data, Android/obb**.
  Status Shizuku dan tombol izin ada di pemilih folder dan di Settings.

Syarat: Shizuku terpasang dan di-Start (Wireless debugging; ulangi setelah HP restart), lalu DuoSpace
diizinkan di dialog Shizuku. Sudah diperiksa di Infinix X6857 (Android 16) bahwa user shell punya
grup `ext_data_rw`/`ext_obb_rw` dan bisa membaca/menulis `Android/data`.

## Batasan Android

- Sejak Android 11, pemilih folder tidak mengizinkan root penyimpanan internal/kartu SD,
  folder `Download` itu sendiri (subfoldernya boleh), dan `Android/data`, `Android/obb`.
  DuoSpace tidak mengakali ini dan tidak meminta `MANAGE_EXTERNAL_STORAGE`; aplikasi menampilkan
  penjelasan beserta alternatifnya.
- Foreground service tipe `dataSync` di Android 15+ punya batas waktu harian (6 jam);
  bila habis, operasi dibatalkan dengan rapi.
- Bila aplikasi dipaksa berhenti (Force stop) saat menyalin, file sementara `.<nama>.duospace-tmp`
  mungkin tertinggal di folder tujuan dan bisa dihapus manual.

## Uji manual yang disarankan (perangkat Android 11+)

1. Pilih folder sumber (mis. `Download/Data Mod`) dan tujuan (mis. `Documents/Game`), navigasi di kedua panel.
2. COPY satu folder bertingkat → PASTE → bandingkan isi.
3. COPY beberapa folder + file sekaligus; folder kosong; file besar (>1 GB) sambil memantau progres.
4. PASTE ulang ke tujuan yang sama → uji Replace, Skip, Rename, Replace All, Skip All.
5. Cancel di tengah file besar → pastikan tidak ada file setengah jadi.
6. MOVE dalam satu penyimpanan dan dari internal ke kartu SD.
7. Cabut izin folder di Settings / hapus folder dari aplikasi lain → panel menampilkan pesan, tidak crash.
8. Mulai salinan besar lalu tutup aplikasi dari Recents → notifikasi tetap berjalan sampai selesai.
9. Isi penyimpanan hampir penuh → salin → muncul pesan "Penyimpanan tujuan penuh".
