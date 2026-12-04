# Nexus

Native Android music player (audio-only) (Kotlin + Jetpack Compose + Media3 + Room).
Dark AMOLED, Midnight Blue + Electric Blue. Reads the real device storage (MediaStore + Storage Access Framework). No fake/hardcoded library.

## Fitur yang sudah ada
- Scan MediaStore otomatis + rescan manual + auto-refresh saat ada file baru
- Folder custom via SAF (pilih folder), sembunyikan folder
- Musik: lagu / album / artis, antrian, shuffle, repeat, sleep timer, equalizer (band, bass, surround, preset, profil kustom)
- Mode player: Cover, Vinyl (berputar), Lirik (.lrc/.txt pilihan user, sinkron), Compact
- Mini player + full player, background playback (MediaSessionService + notifikasi), restore antrian terakhir
- Playlist, riwayat, deteksi duplikat, pencarian (Room)

## Build
Android Studio: buka folder ini -> Run.  
CLI: `gradle assembleDebug` (Gradle 8.9, JDK 17; proyek ini belum menyertakan Gradle wrapper, jalankan `gradle wrapper --gradle-version 8.9` sekali jika ingin `./gradlew`).  
GitHub Actions: lihat `.github/workflows/build.yml`, APK ada di tab Actions -> Artifacts.

## Catatan arsitektur
Paket: `core`, `data`, `media`, `player`, `features`, `ui`, `di`.
DI: Hilt menyediakan `AppContainer` (singleton) yang memegang database, repository, scanner, player, dan equalizer.

## Tambahan v0.2
- Hilt (DI) + `@HiltViewModel`
- Halaman detail audio (menu ⋮)
- Filter kategori storage: Music, Movies, Download, DCIM, Recordings, Kustom
- Navigation Drawer (tombol menu di Beranda)
- Lirik otomatis dari file `<lagu>.lrc` / `.txt` di folder yang sama (Android 10 ke bawah), atau pilih manual
- Tes: unit test (`gradle testDebugUnitTest`) dan instrumented test Room DAO (`gradle connectedDebugAndroidTest`, perlu emulator/perangkat)

## v0.3.1 (audit & perbaikan)
- Scan audio: file dengan flag ringtone/alarm/notifikasi bernilai NULL tidak lagi hilang dari pustaka
- ID file folder SAF memakai hash 64-bit (tidak ada lagi file hilang karena tabrakan hash)
- Pencarian: karakter `%` dan `_` dicari apa adanya
- MiniPlayer berhenti polling saat tidak ada lagu; angka waktu tidak mengikuti locale (Arab/Persia)
- Workflow GitHub Actions ditambahkan (`.github/workflows/build.yml`); versi di Pengaturan dibaca dari APK

## Glass UI & online search
- Glass look (`ui/Glass.kt`) uses translucent gradients + a drifting colour background, so it works on Android 8+ (no blur API needed).
- **Online** tab searches a Supabase `songs` table. Setup: run `supabase/schema.sql`, then put in `local.properties`:
  ```
  SUPABASE_URL=https://xxxx.supabase.co
  SUPABASE_ANON_KEY=your-anon-key
  ```
  (GitHub Actions: add the same names as repository secrets.)

### Catalogue columns
`songs` also has `format` (flac/mp3/m4a, lowercase), `bit_depth`, `sample_rate`, `bitrate_kbps`, `genre`, `year`, `plays`.
The Online tab shows a quality badge (e.g. "FLAC 24-bit / 96 kHz"), filters by format and pages 30 songs at a time.

## v0.3.2
- Izin: hanya `READ_MEDIA_AUDIO` (API 33+) / `READ_EXTERNAL_STORAGE`; `READ_MEDIA_VISUAL_USER_SELECTED` dihapus. Ada penanganan penolakan permanen + tombol Buka Pengaturan.
- Room: tanpa `fallbackToDestructiveMigration()` global (hanya dari v1); schema diekspor ke `app/schemas`; tambahkan Migration di `Migrations.kt` setiap naik versi.
- Scan inkremental: `MediaDao.sync()` hanya menulis baris yang berubah dan menghapus yang hilang.
- Sisa fitur video dihapus (`scanVideo`, `continueWatching`). `local.properties.example` disediakan; jangan bagikan `local.properties`.

## v0.13
- FullPlayer dipecah: FullPlayer.kt (layar), LyricsView.kt (lirik, karaoke, terjemahan), PlayerEffects.kt (cover, cahaya latar). Pemutar dibagi header, isi, dan kontrol.
- Layout lebar (tablet, lipat, landscape >= 600dp): cover atau lirik di kiri, kontrol di kanan.
- SleepTimer dipisah dari PlayerManager. Tes migrasi 2->3 dan 3->4.

## v0.12
- Rahasia (token ListenBrainz, kunci dan sesi Last.fm) dienkripsi dengan Android Keystore.
- Antrean scrobble disimpan di disk: yang gagal dikirim dicoba lagi nanti.
- Android Auto tidak lagi memblokir thread utama saat memilih lagu.
- Loop pemutar lebih hemat saat dijeda; jam lirik 80 ms; getar halus pada tombol favorit.
- Tes unit DSP (bypass, EQ datar, band naik, batas clip).

## v0.11
- Semua daftar diberi ruang bawah supaya baris terakhir tidak tertutup mini player dan nav.
- Equalizer dan EQ 10 band disatukan dalam satu panel dengan tab Preset | 10 band.
- Pemutar: geser cover kiri/kanan untuk ganti lagu, geser ke bawah untuk menutup.

## v0.10.1
- Lirik: cover tinggi di setengah kiri, menempel ke tepi layar, sudut membulat hanya di sisi dalam; lirik di sebelah kanannya.

## v0.10
- Seek bar digambar ulang: titik selalu tepat di garis. Latar pemutar memakai warna cover (tanpa blur GPU) dengan gerak pelan; aksen mengikuti cover.
- Lirik: cover besar di setengah kiri, ketuk baris untuk loncat; tombol Tunda/Majukan dihapus. Terjemahan pindah ke baris tombol pemutar.
- Nav bar kaca (tembus pandang, tanpa blur). Pilihan tema Sistem/Terang/Gelap. Pengaturan disederhanakan. Jarak atas halaman separuh tinggi notch.

## v0.9.1
- Padding notch: latar tetap fullscreen, isi halaman dan pemutar menjauh dari notch.

## v0.9
- Unslop seluruh app: palet graphite satu aksen amber, panel datar dengan garis tipis (tanpa glass, aurora, glow, gradien), baris lagu tanpa kartu, splash teks saja, nav melayang tenang, placeholder cover netral.
- Pengaturan dirombak: grup dengan baris seragam, ringkasan nilai di tiap baris, bagian Scrobbling dan Lanjutan bisa dilipat, grup Lirik dan Tentang baru.

## v0.8
- Pemutar: hanya Cover dan Lirik (Vinyl, Minimal, Compact, Visual dihapus); tombol Lirik pindah ke baris aksi pemutar; latar netral, tanpa aurora, salju, glow atau cover melayang.
- Beranda: kartu hero langsung membuka pemutar; baris geser tidak lagi meneruskan swipe ke tab lain saat mentok.
- Gaya mengikuti panduan unslop (tanpa sapaan, label huruf biasa, bobot maks 600, radius dan spasi kelipatan 4).

## v0.7.1
- Lirik: sapuan karaoke hanya untuk LRC enhanced (per kata); baris biasa disorot utuh. Jam lirik 50 ms, lead 60 ms. Tombol Tunda/Majukan 0,1 dtk per lagu.

## v0.7
- Beranda baru: kartu hero "Lanjutkan" (Putar + Acak), chip pintasan, baris Terakhir/Favorit/Baru/Terbanyak seragam.
- Pemutar baru: header rapi dengan nama album, judul rata kiri dengan tombol ♥, mode "Minimal" tanpa efek aurora, glow lebih tenang.

## v0.6
- EQ 10 band (DSP di dalam app, preamp, preset) lewat tombol di sheet Equalizer; level otomatis turun saat band dinaikkan.
- Visualizer tanpa izin RECORD_AUDIO (spektrum dari DSP, ketuk untuk ganti gaya: bar / cermin / lingkaran), jalan juga di bit-perfect.
- Crossfade (fade out lalu fade in, 0-12 dtk) di Pengaturan > Pemutar. Gapless bawaan ExoPlayer.
- Lirik karaoke: per kata untuk LRC enhanced `<mm:ss.xx>`, sapuan per baris untuk LRC biasa; offset lirik per lagu (-/+ 0,25 dtk).
- Edit tag (menu ⋮): disimpan di database Nexus dan bertahan setelah pindai ulang; file musik tidak diubah.
- Android Auto: Nexus kini MediaLibraryService (Terakhir, Favorit, Terbanyak, Baru, Playlist, Semua lagu).
- Scrobbling ListenBrainz (token) dan Last.fm (API key + secret + login).
- DB v4 (Migration 3->4).

## v0.5
- Backup & restore JSON (playlist, favorit, play count) dan impor playlist M3U/M3U8 (Pengaturan > Data).
- Panel info audio di pemutar (codec, sample rate, bitrate, bit depth, mode).
- Pengaturan: bagian lanjutan (DAC, folder kustom/tersembunyi) disembunyikan secara default.

## v0.4.1
- Fullscreen immersive (bar sistem disembunyikan, geser dari tepi untuk menampilkan sementara).

## v0.4
- Favorit (♥ di pemutar / menu ⋮), daftar pintar: Paling sering diputar (play count) dan Baru ditambahkan; muncul di Beranda dan Pustaka.
- Pencarian juga mencocokkan genre dan folder.
- Antrian: naik/turun, kosongkan antrian. Sleep timer: opsi "Akhir lagu ini".
- Ekspor playlist ke M3U8 (tombol bagikan di halaman playlist).
- DB v3 dengan Migration 2->3 (favorit + play count). CI: build debug otomatis bila `KEYSTORE_BASE64` belum diisi.
