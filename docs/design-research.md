# Riset design Sigil (22 Desember 2026)

Bahan untuk pemilik. Dokumen ini tidak memutuskan apakah UI tetap Compose atau pindah ke Rust.

**Cara membaca label:** **[kode]** terbaca langsung dari sumber di repo · **[hitung]** dihitung dari nilai token · **[dibaca]** halaman sumbernya dibuka · **[cuplikan]** hanya ringkasan hasil pencarian, halamannya tidak dibuka · **[simpulan]** pendapat atau dugaan saya. Aplikasinya tidak dijalankan (tidak ada emulator), jadi semua perilaku di layar belum diuji.

Path relatif terhadap `app/src/main/java/io/github/rafaelvons/riff/`. Mockup: [`design/mockups.png`](design/mockups.png) (sumber: [`design/mockups.html`](design/mockups.html); skema tata letak, bukan design final).

## Ringkasan

- Identitasnya sudah kuat: judul Instrument Serif, aksen dari cover, netral hangat, glow.
- Masalah terbesar bukan gaya, tapi **aksesibilitas** (target sentuh, semantik, kontras), **Now Playing yang tidak adaptif**, dan **antrean yang salah saat shuffle**.
- Rekomendasi: **arah A (Afterglow, dirapikan)**, dengan Now Playing satu layar tiga mode (Cover / Lirik / Antrean).
- Untuk arah mana pun, toolkit UI Rust di Android saat ini lebih berisiko daripada Compose, terutama untuk TalkBack. Kontrol media di notifikasi butuh lapisan Android apa pun pilihannya.

## 1. Audit design yang ada

### 1.1 Layar dan alur [kode]

```
Scaffold: [Home | Search | Library] + MiniPlayer + NavigationBar     MainActivity.kt:135-182
 ├─ PlaylistScreen       (overlay di dalam Scaffold)
 ├─ NowPlaying           (overlay geser dari bawah, selalu tema gelap)   MainActivity.kt:183-195
 │    ├─ lirik (mode di layar yang sama) → Edit lyrics / Tap to sync, Full screen (Dialog)
 │    └─ Up next, Audio (ModalBottomSheet)
 ├─ Settings             (Dialog, hanya bisa dibuka dari Home)
 └─ Appearance           (Dialog, dari Home atau Settings)
```

| Layar | Isi utama | File |
|---|---|---|
| Home | salam, wordmark, kartu My Wave, rak horizontal (For you, Jump back in, playlist, favorit, unduhan) | `ui/Screens.kt` |
| Search | satu kolom cari, pemilih sumber, daftar lagu; tautan playlist jadi kartu impor | `ui/Screens.kt:276-393` |
| Library | chip Favorites / Playlists / Downloads / On this phone / History | `ui/Screens.kt` |
| Now Playing | cover, judul, scrubber, transport, 4 aksi | `ui/NowPlaying.kt` |
| Lirik | sinkron, isi per kata (perkiraan), terjemahan, editor | `ui/Lyrics.kt` |

### 1.2 Token [kode]

| Token | Nilai | Catatan |
|---|---|---|
| Netral "classic" gelap | base `#111015`, bone `#EEE9E3`, fog `#A19CA8` | `ui/Look.kt:103-105` |
| Netral terang | base `#F5F2ED`, bone `#18161C`, fog `#6E6874` | idem |
| Raise / line | putih 7% / 9% (gelap), hitam 5% / 9% (terang) | `ui/Look.kt:108-109` |
| Aksen | dari cover (Palette API), wallpaper, atau custom; default `#B9A4FF` | `ui/Look.kt`, `ui/Theme.kt:53-77` |
| Warn | `#FFB066` / `#B85C00` | ada di token, tapi sering di-hardcode (lihat 1.5) |
| Font | Instrument Serif untuk judul, font sistem untuk teks | `ui/Theme.kt` |
| Ukuran teks | **22 nilai** (10–54 sp), ditulis langsung per `Text` | semua `ui/*.kt` |
| Sudut | **13 nilai** (0–40 dp) × pengali `corners` 0–2 | `rounded()`, `pill()` |
| Jarak | tidak ada skala; angka dp langsung | semua `ui/*.kt` |

Tidak ada `Typography`, skala jarak, atau skala bentuk. `MaterialTheme` hanya diberi `colorScheme` (`MainActivity.kt`).

### 1.3 Komponen [kode]

Bersama: `TrackRow`, `MiniPlayer`, `SectionTitle`, `PillButton` (`ui/Components.kt`), `PillSwitch`, `NameDialog`, `ToastPill`, `EmptyState`, `PlaylistCover` (`ui/Ui.kt`), `SwitchRow`, `LabeledSlider` (`ui/AudioSheet.kt`).

Duplikasi:
- Chip/segmented dibuat berulang: `PillSwitch` (`ui/Ui.kt:183`), `Pills` dan `Chips` (`ui/AppearanceScreen.kt:203, 226`), chip Library dan chip format (`ui/Screens.kt`), preset EQ (`ui/AudioSheet.kt`), `LyricChip` (`ui/NowPlaying.kt:229`).
- `SwitchRow` ada dua versi (`ui/AudioSheet.kt:136`, `ui/AppearanceScreen.kt:187`), ditambah baris switch manual di Settings.

### 1.4 Tema dan preset [kode]

- 7 preset: Afterglow (default), Midnight, Sakura, Paper, Neon, Material You, Album (`data/Appearance.kt:85-93`).
- 22 parameter `Appearance`, 7 gaya palet, look bisa disimpan dan dibagikan (`riff-theme:`).
- Kelebihan: kustomisasi jarang selengkap ini. Biayanya: tiap layar harus benar di kombinasi terang/gelap/AMOLED × palet × skala × opacity, dan sekarang belum (lihat 1.5) **[simpulan]**. Format `riff-theme:` juga sebaiknya tetap terbaca setelah rewrite.

### 1.5 Masalah nyata

**Aksesibilitas**

| # | Masalah | Bukti |
|---|---|---|
| A1 | Fader EQ hanya `pointerInput` + `drawBehind`, tanpa semantik: tidak bisa dipakai dengan TalkBack. Lebarnya 28 dp. | **[kode]** `ui/AudioSheet.kt:176-218` |
| A2 | Chip dan segmented setinggi kira-kira 32–36 dp (padding 7–9 dp + teks 13–14 sp), swatch warna 34 dp. Panduan Android: minimal 48 dp **[dibaca]** ([Compose a11y](https://developer.android.com/develop/ui/compose/accessibility/api-defaults)). | **[kode]** `ui/NowPlaying.kt:229-243`, `ui/Ui.kt:193-206`, `ui/AppearanceScreen.kt:125` |
| A3 | Chip/segmented memakai `clickable` tanpa `selected`/`role`: pilihan aktif hanya tampak lewat warna. | **[kode]** file yang sama |
| A4 | Tombol shuffle di kartu My Wave tidak berlabel. Status favorit dan "sedang diputar" di baris lagu tidak dibacakan. Label shuffle/repeat tidak menyebut on/off/one. | **[kode]** `ui/Screens.kt:233`, `ui/Components.kt:87,114`, `ui/NowPlaying.kt:322-358` |
| A5 | Toast buatan sendiri tanpa `liveRegion`, jadi pesan unduh/impor/error kemungkinan tidak diumumkan. | **[kode]** `ui/Ui.kt:290-307`; efeknya **[simpulan]** |
| A6 | Putih dipilih di atas aksen selama luminansnya ≤ 0,42; kontras bisa turun ke **2,2:1**. Aksen custom default (hue 265) dengan putih: 3,4:1, padahal teks gelap 5,5:1. | **[hitung]** `ui/Look.kt:170` |
| A7 | Mode terang: chip terpilih `PillSwitch`/Library memakai warna `base` di atas aksen, bukan `onAccent`. Untuk aksen kuning dengan brightness dan intensity maksimum kontrasnya mendekati **1:1**. | **[hitung]** `ui/Ui.kt:197` |
| A8 | Warna peringatan hardcoded di tema terang: `#FFB066` 1,6:1, `#FF8A80` 2,0:1, `#7BD88F` 1,6:1. | **[hitung]** `ui/Components.kt:198`, `ui/Screens.kt:374`, `ui/SettingsScreen.kt:170` |
| A9 | Lirik yang belum/sudah dinyanyikan: 3,0:1 / 2,1:1 di atas hitam. Untuk teks besar, hanya yang pertama sekitar batas 3:1. | **[hitung]** `ui/Lyrics.kt:159,176` |
| A10 | Slider "Text opacity" 50% membuat teks sekunder 2,6:1 (gelap) dan 2,0:1 (terang). | **[hitung]** `data/Appearance.kt:57` |

Ambang 4,5:1 (teks biasa) dan 3:1 (teks besar) adalah WCAG 2.2 SC 1.4.3 dari pengetahuan saya; w3.org diblokir sehingga halamannya tidak diperiksa.

**Fungsi yang terlihat sebagai masalah design**

| # | Masalah | Bukti |
|---|---|---|
| F1 | "Up next" mengambil lagu setelah indeks sekarang menurut urutan timeline. Saat shuffle aktif, Media3 memakai urutan acak terpisah, jadi daftarnya tidak sesuai urutan putar. "Play next" juga menyisip menurut indeks timeline. | **[kode]** `playback/PlayerConnection.kt:56,92,154`; perlu dicek di HP |
| F2 | Di antrean, menu hapus berbunyi "Remove from **playlist**". Antrean tidak bisa diurutkan ulang. | **[kode]** `ui/Components.kt:161`, `ui/NowPlaying.kt:379-394` |
| F3 | Lirik selalu auto-scroll tiap ganti baris, tanpa jeda saat pengguna menggulir sendiri. | **[kode]** `ui/Lyrics.kt:156` |
| F4 | Posisi halus dibaca di badan `LyricsList`, sehingga kemungkinan rekomposisi tiap frame. | **[kode]** `ui/Lyrics.kt:151`; dampak **[simpulan]** |
| F5 | Pindah tab kemungkinan menghapus hasil cari, query, dan filter Library (`when (tab)` tanpa `SaveableStateHolder`). | **[kode]** `MainActivity.kt:171`, `ui/Screens.kt:284-285,400`; perlu dicek |
| F6 | Settings: switch langsung berlaku, tapi alamat server baru tersimpan lewat "Save" di paling bawah; tombol back membuang isian. | **[kode]** `ui/SettingsScreen.kt:94,223` |

**Konsistensi**

- Tombol "solid" ditentukan dengan `text == "Play"`; begitu teksnya diterjemahkan, sorotannya hilang (`ui/Components.kt:238`).
- "Highlight buttons" menjanjikan tombol utama tiap layar, tapi My Wave dan tombol Save tetap warna bone.
- 39 baris memakai warna literal (`Color(0x…)`, `Color.White/Black`). Di tema terang, tombol shuffle My Wave (putih 12%) dan chip format terpilih (putih 16%) nyaris tak terlihat (`ui/Screens.kt:181,231,558`).
- Teks UI hardcoded berbahasa Inggris (tidak ada `stringResource`), sementara README dan bahasa terjemahan default adalah Indonesia (`data/Settings.kt:76`).

**Layar kecil dan besar**

- Tidak ada `WindowSizeClass`, `BoxWithConstraints`, atau `LocalConfiguration` sama sekali **[kode]**.
- Now Playing: cover `fillMaxWidth` berbentuk persegi dalam kolom tanpa scroll (`ui/NowPlaying.kt:169-187`). Di landscape, split screen, atau HP pendek dengan teks 130%, judul/kontrol kemungkinan terpotong **[simpulan]**.
- Di layar ≥ 600 dp, aplikasi yang menargetkan API 36 tidak bisa lagi mengunci orientasi/ukuran, dan opt-out hilang di API 37 **[dibaca]** ([Android adaptive](https://developer.android.com/develop/adaptive-apps/guides/app-orientation-aspect-ratio-resizability)). Proyek ini masih `targetSdk 35`.
- "Interface size" 85% mengecilkan target 48 dp menjadi sekitar 41 dp **[hitung]** (`MainActivity.kt:133`).
- Dugaan: `LocalDensity` yang diganti tidak diteruskan ke `Dialog`/bottom sheet, sehingga Settings, Appearance, dan antrean mengabaikan slider ukuran. Perlu dicek di HP **[simpulan]**.

## 2. Pola pemutar musik yang relevan

Sumber yang bisa dibuka sedikit. Halaman 9to5mac, screensdesign, w3.org, docs.slint.dev, dioxuslabs, docs.rs, dan mozilla.github.io diblokir jaringan. Halaman Apple HIG ["Playing audio"](https://developer.apple.com/design/human-interface-guidelines/playing-audio) terbuka tapi kosong. Saya tidak membandingkan layar aplikasi lain secara visual.

| Area | Dari sumber | Untuk Sigil **[simpulan]** |
|---|---|---|
| Now Playing + lirik | Spotify (Feb 2026) menaruh pratinjau lirik tepat di bawah cover, bisa dimatikan; juga terjemahan dan lirik offline **[cuplikan]** ([9to5mac](https://9to5mac.com/2026/02/04/spotify-upgrades-lyrics-support-with-three-new-features/)) | Tampilkan 1–2 baris lirik aktif di mode Cover. Simpan lirik bersama unduhan. |
| Lirik sinkron | Tidak ada sumber design primer yang terbaca | Baris aktif dominan, ketuk untuk lompat (sudah ada), jeda auto-scroll saat disentuh + tombol "kembali ke baris ini". |
| Antrean | Pisahkan lagu sekarang, urutan berikutnya, dan lanjutan otomatis; jangan tampilkan urutan yang akan diabaikan player **[cuplikan]** ([ScreensDesign](https://screensdesign.com/articles/mobile-playback-up-next-queue-ux/)) | Tiga bagian, urutan nyata (perbaiki F1), geser hapus, seret urut, "simpan sebagai playlist". |
| Offline | Unduhan butuh status eksplisit (antre, jalan, gagal, siap), terpisah dari status antrean **[cuplikan]** ([ScreensDesign](https://screensdesign.com/articles/mobile-app-offline-download-management-ux/)) | Status "gagal + coba lagi" di baris; saat tanpa jaringan, Home mendahulukan unduhan. |
| Pencarian | Tidak ada sumber yang terbaca | Riwayat pencarian, hasil bertahan saat pindah tab, pisahkan Lagu / Artis / Playlist bila core menyediakannya. |
| Library | Navigasi dalam dan bolak-balik antrean/library adalah kesulitan utama **[cuplikan]** ([Canonical](https://canonical.com/blog/music-app-focus-on-the-content)) | Cari di dalam Library, urutkan, jumlah per kategori. |
| Notifikasi / lock screen | Sampai 5 tombol diturunkan dari state `Player`; `MediaSessionService` menerbitkan notifikasi `MediaStyle` otomatis **[dibaca]** ([Media controls](https://developer.android.com/media/implement/surfaces/mobile)) | Sudah dipakai. Bisa ditambah tombol favorit sebagai custom button. |

## 3. Arah design

| | **A. Afterglow, dirapikan** | **B. Panggung** | **C. Rak** |
|---|---|---|---|
| Gagasan | Bentuk sekarang, dengan sistem token dan komponen; Now Playing satu layar tiga mode | Now Playing jadi pusat aplikasi: warna cover penuh, lirik sebagai tampilan utama, navigasi gestur | Koleksi dan offline dulu: daftar padat, permukaan solid, cari lokal; tanpa blur/glow |
| Identitas | Utuh | Serif dan aksen menonjol; preset netral kurang terasa | Serif dan aksen tetap, glow Afterglow hilang |
| Kuat | Murah, risiko rendah, memperbaiki semua temuan | Paling khas | Paling ringan, paling mudah diakses dan di-port |
| Lemah | Tidak terasa "baru" | Blur/animasi berat, gestur tersembunyi, kontras di atas cover sulit dijamin | Kurang emosional; My Wave dan lirik terpinggirkan |
| Biaya relatif | 1× | 2–3× | 1–1,5× |

Biaya adalah perkiraan kasar **[simpulan]**.

**Rekomendasi: A.** Alasannya: identitas dan preset pengguna tidak rusak; masalah yang nyata ada di aksesibilitas, adaptasi ukuran, dan antrean, bukan di arah visual; rewrite sudah berisiko, jadi jangan menambah redesign besar di saat yang sama; dan A tetap bisa dikerjakan di toolkit mana pun. Dari B, ambil hanya gagasan satu Now Playing tiga mode.

### 3.1 Perubahan per layar

**P0** = perbaiki dulu, di UI mana pun · **P1** = inti arah A · **P2** = nanti.

| Layar | P0 | P1 | P2 |
|---|---|---|---|
| Fondasi | Aturan `onAccent` pilih warna dengan kontras tertinggi; warna peringatan dari token; target ≥ 48 dp; `selected`/`role`; batas bawah text opacity yang aman | Token tipe (±6 gaya), jarak (4/8/12/16/24/32), sudut (3–4); satu komponen chip, satu baris switch; string resource (id + en) | Tema mengikuti sistem |
| Now Playing | Tata letak untuk layar pendek/landscape; label shuffle/repeat | Tiga mode Cover / Lirik / Antrean dengan transport tetap; lirik ringkas di mode Cover | Gestur geser cover untuk next/prev (tombol tetap ada) |
| Antrean | Urutan benar saat shuffle; label "Hapus dari antrean" | Seret urut, geser hapus, bagian "otomatis" terpisah | Simpan antrean sebagai playlist |
| Lirik | Jeda auto-scroll saat digulir; naikkan kontras baris non-aktif | Rekomposisi hanya pada baris aktif | Atur offset sinkron |
| Audio (EQ) | Fader dengan semantik (`progressSemantics` + `setProgress`) | Grafik respons sederhana | |
| Search | Hasil dan query bertahan antar tab | Riwayat pencarian; status kosong/error dengan "coba lagi" | Kategori hasil |
| Library | Ingat tab/filter | Cari dan urutkan; status unduhan gagal | Seleksi banyak |
| Home | Label tombol shuffle; warna My Wave di tema terang | Akses Settings juga dari luar Home; mode offline mendahulukan unduhan | Susunan rak bisa diatur |
| Settings / Appearance | Auto-save atau konfirmasi saat back | Appearance: preset di atas, slider lanjutan dilipat | Peringatan kontras saat membuat look |
| Layar ≥ 600 dp | | NavigationRail; Now Playing dua panel (cover + lirik/antrean) | |

## 4. Dampak pada pilihan UI

Versi terbaru menurut indeks crates.io saat riset: Slint 1.19.1, egui 0.38.1, Dioxus 0.8.0-alpha.4, accesskit_android 0.10.0, UniFFI 0.33.0.

### 4.1 Per kemampuan

| | Compose di atas core Rust | Slint | egui | Dioxus |
|---|---|---|---|---|
| TalkBack | Bawaan platform **[dibaca]** | **Belum ada**: PR [#14976](https://github.com/slint-ui/slint/pull/14976) masih terbuka, TalkBack belum diuji; "Slint apps on Android are invisible to TalkBack" **[dibaca]** | Riskan: AccessKit dimatikan untuk NativeActivity di eframe 0.32 **[dibaca]** ([changelog](https://github.com/emilk/egui/blob/main/crates/eframe/CHANGELOG.md)); keadaan 0.38 tidak terverifikasi | Mobile memakai WebView **[cuplikan]**, jadi kemungkinan ikut a11y WebView **[simpulan]** |
| Input teks / IME | Matang | Banyak diperbaiki di 1.19.0: seleksi, saran, Enter seperti native **[dibaca]** ([changelog](https://github.com/slint-ui/slint/blob/master/CHANGELOG.md)); belum saya uji | "Fix text input on Android" (0.32), "Much improved IME" (0.34) **[dibaca]**; masih ada laporan perlu tambalan Java **[cuplikan]** | Dari WebView **[simpulan]** |
| Blur cover | `Modifier.blur`; `RenderEffect` baru ada di API 31 **[dibaca]**, di bawahnya cover hanya diredupkan (`minSdk 26`) | `backdrop-blur` sejak 1.19.0, Skia/FemtoVG saja **[dibaca]** | Tidak ada bawaan; blur gambar di muka atau shader sendiri **[simpulan]** | CSS `filter`/`backdrop-filter` **[simpulan]** |
| Animasi | Lengkap | Animasi deklaratif; mengikuti "reduced motion" sejak 1.19.0 **[dibaca]** | Immediate mode: transisi lebih banyak dirakit sendiri, repaint terus saat animasi **[simpulan]** | CSS; kelancaran tergantung WebView **[simpulan]** |
| Daftar panjang (5000 lagu) | `LazyColumn` | `ListView` | Perlu virtualisasi per baris (`show_rows`) **[simpulan]** | Perlu virtualisasi sendiri **[simpulan]** |
| Dynamic color, picker file/foto, izin | Langsung | Lewat JNI/Java **[simpulan]** | Lewat JNI/Java **[simpulan]** | Lewat JNI/Java **[simpulan]** |
| Adaptif / foldable | Didukung resmi | Dirakit sendiri **[simpulan]** | Dirakit sendiri **[simpulan]** | CSS responsif **[simpulan]** |

### 4.2 Kontrol media di notifikasi

Ini bukan urusan toolkit UI. Butuh `MediaSession` dan foreground service di sisi Android; sekarang ditangani `playback/PlaybackService.kt` dengan Media3. Dengan UI Rust pun ada dua jalan **[simpulan]**: (a) pertahankan service Kotlin (ExoPlayer + Media3) dan hubungkan lewat JNI, atau (b) pindahkan audio ke Rust, lalu tetap menulis service, `MediaSession`, audio focus, dan penanganan headset dalam Kotlin/Java. Jalan (b) membuang banyak yang sekarang gratis.

### 4.3 Per arah

| Arah | Compose | UI Rust |
|---|---|---|
| A | Mudah: rapikan kode yang ada, pasang binding UniFFI ke `core/` | Sedang–sulit: semua layar ditulis ulang; TalkBack jadi penghalang utama |
| B | Sedang: gestur, transisi, blur sudah tersedia | Sulit: blur, transisi bersama, gestur, dan kontras dinamis |
| C | Mudah | Paling realistis: tanpa blur, komponen sederhana; a11y dan IME tetap risiko |

**Kalau pemilik ingin UI Rust** **[simpulan]**: sebelum memutuskan, buat prototipe satu layar pencarian + lirik + mini player di toolkit pilihan, lalu uji di HP asli: (1) TalkBack bisa memutar lagu, (2) mengetik dengan Gboard termasuk saran dan Enter, (3) scroll 5000 baris, (4) blur cover di HP lama, (5) notifikasi tetap jalan saat layar mati. Gagal di (1) atau (2) berarti belum siap.

## 5. Yang belum pasti

- Semua temuan berlabel "perlu dicek" (F1, F5, skala di Dialog, tata letak landscape) belum diuji di perangkat.
- Status TalkBack di egui 0.38 dan Dioxus 0.8 tidak bisa diperiksa; baris Dioxus di 4.1 paling lemah karena tidak ada halaman resminya yang terbaca.
- Pola dari Spotify dan ScreensDesign hanya berasal dari cuplikan pencarian.
- Kontras di atas cover/blur tergantung gambar; angka di 1.5 dihitung terhadap latar polos.
- Saya tidak tahu siapa penggunanya dan HP apa yang dipakai; itu bisa menggeser prioritas tablet, landscape, dan dukungan API < 31.
