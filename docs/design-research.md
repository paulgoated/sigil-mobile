# Riset design Sigil (22 Desember 2026)

**Keputusan pemilik: UI tetap Compose di atas core Rust.** Core sudah tersambung ke app lewat JNI buatan sendiri (`core/bridge` dan `data/Core.kt`, commit `a545ebc` di branch `claude/charming-cori-6vsuaf`). Alasan singkat ada di bagian 4.

**Cara membaca label:** **[kode]** terbaca langsung dari sumber di repo · **[hitung]** dihitung dari nilai token · **[dibaca]** halaman sumbernya dibuka · **[cuplikan]** hanya ringkasan hasil pencarian, halamannya tidak dibuka · **[simpulan]** pendapat atau dugaan saya. Aplikasinya tidak dijalankan (tidak ada emulator), jadi semua perilaku di layar belum diuji.

Path relatif terhadap `app/src/main/java/io/github/rafaelvons/riff/`; nomor baris berlaku untuk `18eb717`. Di `a545ebc`, di antara file yang dikutip, hanya satu baris di `ui/Ui.kt` yang berubah, tanpa menggeser nomor baris. Mockup: [`design/mockups.png`](design/mockups.png) (sumber: [`design/mockups.html`](design/mockups.html); skema tata letak dalam skala 1 px = 1 dp, bukan design final). Daftar kerja ada di **3.1**.

## Ringkasan

- Identitasnya sudah kuat: judul Instrument Serif, aksen dari cover, netral hangat, glow.
- Masalah terbesar bukan gaya, tapi **aksesibilitas** (target sentuh, semantik, kontras), **Now Playing yang tidak adaptif**, dan **antrean yang salah saat shuffle** (sudah dipastikan dari source Media3).
- Rekomendasi: **arah A (Afterglow, dirapikan)**, dengan Now Playing satu layar tiga mode (Cover / Lirik / Antrean).
- UI tetap Compose; semua usulan di bawah dikerjakan di Compose.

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
| F1 | **Terbukti.** "Up next" mengambil lagu setelah indeks sekarang menurut urutan timeline, sedangkan shuffle Media3 memakai urutan terpisah. Lagu yang ditambahkan ("Play next", "Add to queue", radio) juga masuk ke posisi **acak** di urutan itu. Rincian di 3.1 B1. | **[kode]** `playback/PlayerConnection.kt:56,92,154`, source Media3 1.5.1 |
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
| Kuat | Murah, risiko rendah, memperbaiki semua temuan | Paling khas | Paling ringan dan paling mudah dibuat aksesibel |
| Lemah | Tidak terasa "baru" | Blur/animasi berat, gestur tersembunyi, kontras di atas cover sulit dijamin | Kurang emosional; My Wave dan lirik terpinggirkan |
| Biaya relatif | 1× | 2–3× | 1–1,5× |

Biaya adalah perkiraan kasar **[simpulan]**.

**Rekomendasi: A.** Alasannya: identitas dan preset pengguna tidak rusak; masalah yang nyata ada di aksesibilitas, adaptasi ukuran, dan antrean, bukan di arah visual; rewrite core sudah berisiko, jadi jangan menambah redesign besar di saat yang sama; dan A paling banyak memakai ulang kode Compose yang ada. Dari B, ambil hanya gagasan satu Now Playing tiga mode.

### 3.1 Daftar kerja P0

Urut menurut dampak ke pengguna. Perbaikan di bawah adalah usulan; belum ada yang dicoba atau dikompilasi.

#### Bug

**B1. Antrean salah saat shuffle (F1).** File: `playback/PlayerConnection.kt`, `ui/NowPlaying.kt` (`QueueSheet`), `playback/PlaybackService.kt`.

Yang dipastikan dari source Media3 1.5.1, versi yang dipakai app:
- Urutan acak terpisah dari indeks item; yang berlaku adalah `Timeline.getNextWindowIndex(i, REPEAT_MODE_OFF, true)` ([`Timeline.java`](https://github.com/androidx/media/blob/1.5.1/libraries/common/src/main/java/androidx/media3/common/Timeline.java)). Urutan ini ikut dikirim ke `MediaController`, jadi UI bisa membacanya.
- `addMediaItem(s)` memanggil `ShuffleOrder.cloneAndInsert`, yang memilih posisi dengan `random.nextInt` ([`ShuffleOrder.java`](https://github.com/androidx/media/blob/1.5.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/source/ShuffleOrder.java)). "Play next" bisa jatuh di mana saja, termasuk sebelum lagu sekarang (tidak diputar di putaran itu).
- `ExoPlayer.setShuffleOrder` bisa mengatur urutan, tapi hanya ada di `ExoPlayer` (service), bukan di `MediaController`.

Perubahan:
1. Satu fungsi bersama untuk urutan putar:
   ```kotlin
   fun playOrder(t: Timeline, shuffle: Boolean): List<Int> = buildList {
       var i = t.getFirstWindowIndex(shuffle)
       while (i != C.INDEX_UNSET) {
           add(i)
           i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle)
       }
   }
   ```
2. `upNext` = isi `playOrder(c.currentTimeline, c.shuffleModeEnabled)` setelah `currentMediaItemIndex`, sebagai pasangan `(indeksTimeline, track)`. Jangan hitung dari daftar hasil `mapNotNull` (indeksnya bisa bergeser).
3. `QueueSheet` memakai `indeksTimeline` itu untuk `jumpTo` dan `removeAt`, bukan `player.index + 1 + offset`.
4. "Play next": custom session command (daftarkan di `onConnect`, tangani di `onCustomCommand`, terima hanya dari package sendiri, isi URI dengan `uriFor` seperti di `onAddMediaItems`). Di service:
   ```kotlin
   val at = player.currentMediaItemIndex + 1
   player.addMediaItem(at, item)
   if (player.shuffleModeEnabled) {
       val order = playOrder(player.currentTimeline, true).toMutableList()
       order.remove(at) // menghapus nilai `at`, bukan posisi
       order.add(order.indexOf(player.currentMediaItemIndex) + 1, at)
       player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
   }
   ```
5. "Add to queue" dan radio (`extendWithRadio`): dengan cara yang sama, taruh di **akhir** urutan putar.
6. Prefetch dan pemicu radio di `queueKeeper` juga memakai indeks timeline (`PlaybackService.kt:114,118`). Ganti dengan lagu berikutnya dan sisa lagu menurut `playOrder`.
7. Saat shuffle dinyalakan, atau antrean baru diputar ketika shuffle aktif, taruh lagu sekarang di awal urutan supaya tidak ada lagu yang terlewat.

Cara memeriksa:
- Unit test JVM untuk fungsi penyusun urutan: lagu "play next" tepat setelah yang sekarang, "add to queue" di akhir, semua indeks muncul sekali.
- Di HP: putar 10 lagu, nyalakan shuffle, catat 3 teratas "Up next", tekan Next 3×: urutannya sama. "Play next" lalu Next: lagu itu yang diputar. Hapus satu lagu dari antrean: yang hilang lagu yang dipilih.

**B2. Pindah tab menghilangkan pencarian dan filter (F5).** File: `MainActivity.kt:171`, `ui/Screens.kt:284-285,400`.
- Perubahan: bungkus isi tab dengan `rememberSaveableStateHolder().SaveableStateProvider(tab)`; pindahkan `results`, `error`, dan job pencarian ke `ViewModel` (mereka `remember` biasa, holder saja tidak cukup).
- Periksa: cari sesuatu, gulir, pindah ke Library › Downloads, kembali ke Search (query, hasil, posisi tetap), lalu ke Library (masih Downloads). Ulangi setelah memutar layar.

**B3. Antrean menulis "Remove from playlist" (F2).** File: `ui/Components.kt:161`, `ui/NowPlaying.kt`.
- Perubahan: parameter `removeLabel` di `TrackRow`; antrean mengirim "Remove from queue".
- Periksa: menu di antrean dan di playlist masing-masing berbunyi benar.

**B4. Auto-scroll lirik melawan jari (F3).** File: `ui/Lyrics.kt:156`.
- Perubahan: tahan auto-scroll selama daftar digeser dan beberapa detik sesudahnya (`listState.interactionSource.collectIsDraggedAsState()`); beri tombol "kembali ke baris ini".
- Periksa: gulir saat lagu jalan; posisi tidak melompat saat baris berganti.

**B5. Isian server hilang saat back (F6).** File: `ui/SettingsScreen.kt:94`.
- Perubahan: `onDismissRequest` menyimpan alamat dan token sebelum menutup.
- Periksa: isi, tekan back, buka lagi.

#### Aksesibilitas dan tata letak

**K1. Teks di atas aksen.** File: `ui/Look.kt:170`, `ui/Ui.kt:197`, `ui/Screens.kt:413`, `ui/AudioSheet.kt:77`, `ui/Lyrics.kt:412,416`.
- Perubahan: `onColor` memilih hitam `#000000` atau putih, mana yang kontrasnya lebih tinggi (selalu ≥ 4,6:1 **[hitung]**; `#111015` tidak cukup, minimumnya 4,4). Pemakaian `SigilColors.base` di atas aksen diganti `onAccent`.
- Periksa: unit test menyapu hue/intensity/brightness, semua ≥ 4,5:1; lihat chip terpilih di preset Paper dan aksen kuning.

**K2. Tema terang: warna status dan tombol tak terlihat.** File: `ui/Components.kt:198`, `ui/Screens.kt:181,231,374,558,650`, `ui/SettingsScreen.kt:170`, `ui/Lyrics.kt:312`, `ui/Look.kt`.
- Perubahan: semua lewat token; nilai terang: warn `#9A4D00` (5,5:1; `#B85C00` yang ada hanya 4,1), bahaya `#B3261E` (5,9), sukses `#1E6E3A` (5,6) **[hitung]**. Putih transparan diganti `raise`/`bone` beralpha.
- Periksa: preset Paper dan Sakura; pesan error, tombol shuffle My Wave, chip format terbaca.

**K3. Now Playing di layar pendek dan landscape.** File: `ui/NowPlaying.kt:122-206`.
- Perubahan: cover mengisi sisa tinggi (`weight(1f, fill = false)` + `aspectRatio(1f)`); jika lebar > tinggi, dua kolom (lihat mockup).
- Periksa: `adb shell wm size 720x1120` dan `adb shell wm density 320` (360 × 560 dp), juga landscape, teks 130%: cover, judul, scrubber, transport tampil utuh. Kembalikan dengan `wm size reset` dan `wm density reset`.

**K4. Target sentuh 48 dp.** File: `ui/Ui.kt:183`, `ui/AppearanceScreen.kt:125,203,226`, `ui/NowPlaying.kt:229`, `ui/Screens.kt` (chip Library/format), `ui/AudioSheet.kt:74,194`.
- Perubahan: satu komponen chip dengan `heightIn(min = 48.dp)` pada area yang bisa diketuk; swatch dan fader diberi area 48 dp.
- Periksa: Accessibility Scanner atau Layout Inspector, juga dengan "Interface size" 85% (di situ perlu 57 dp logis agar tetap 48 dp fisik; minimal jangan turun dari 48 dp logis, dan pertimbangkan menaikkan batas bawah slider).

**K5. Label dan status untuk TalkBack.** File: komponen chip (K4), `ui/Screens.kt:233`, `ui/Components.kt:87,114`, `ui/NowPlaying.kt:326-355`.
- Perubahan: chip memakai `selectable(selected, role = Role.Tab/RadioButton)`; `contentDescription` untuk shuffle My Wave, favorit, dan "sedang diputar"; `stateDescription` on/off/one untuk shuffle dan repeat.
- Periksa: dengan TalkBack, pilihan aktif dan status shuffle/repeat dibacakan; tidak ada "tombol tanpa label".

**K6. Fader EQ.** File: `ui/AudioSheet.kt:176-218`.
- Perubahan: `semantics` dengan `contentDescription` ("125 Hz"), `stateDescription` ("+3 dB"), `progressBarRangeInfo` (−12..12, `steps = 47`), dan `setProgress` yang juga memanggil `onDone`.
- Periksa: dengan TalkBack, tiap band bisa difokus, diubah, dan nilainya tersimpan.

**K7. Pesan toast diumumkan.** File: `ui/Ui.kt:290-307`.
- Perubahan: `semantics { liveRegion = LiveRegionMode.Polite }`.
- Periksa: mulai unduhan dengan TalkBack aktif.

**K8. Kontras lirik non-aktif.** File: `ui/Lyrics.kt:159,176`.
- Perubahan: alpha berikutnya 0,38 → 0,5 (4,5:1), lewat 0,28 → 0,4 (≥ 3:1) **[hitung]**, terhadap hitam.
- Periksa: di atas cover terang, baris aktif tetap jelas paling menonjol.

**K9. Batas "Text opacity".** File: `ui/Look.kt:110,134`, `data/Appearance.kt:57`.
- Perubahan: alpha hanya untuk `bone` (minimum 0,6), tidak untuk `fog`; `fog` terang sudah di batas (4,8:1) **[hitung]**.
- Periksa: slider di minimum, kedua tema, teks sekunder tetap terbaca; look lama tetap bisa diimpor.

### 3.2 Sesudah P0

| Layar | P1 (inti arah A) | P2 |
|---|---|---|
| Fondasi | Token tipe (±6 gaya), jarak (4/8/12/16/24/32), sudut (3–4); satu baris switch; string resource (id + en); tombol solid tidak ditentukan dari teks "Play" | Tema mengikuti sistem |
| Now Playing | Tiga mode Cover / Lirik / Antrean dengan transport tetap; lirik ringkas di mode Cover | Geser cover untuk next/prev (tombol tetap ada) |
| Antrean | Seret urut, geser hapus, bagian "otomatis" terpisah | Simpan sebagai playlist |
| Lirik | Rekomposisi hanya pada baris aktif | Atur offset sinkron |
| Search | Riwayat; status kosong/error dengan "coba lagi" | Kategori hasil |
| Library | Cari dan urutkan; status unduhan gagal | Seleksi banyak |
| Home | Settings bisa dibuka dari luar Home; mode offline mendahulukan unduhan | Susunan rak bisa diatur |
| Settings / Appearance | Preset di atas, slider lanjutan dilipat | Peringatan kontras saat membuat look |
| Layar ≥ 600 dp | NavigationRail; Now Playing dua panel | |

## 4. Mengapa UI tetap Compose

Compose memberi TalkBack, input teks, animasi, daftar panjang, dan API Android secara langsung, dan kode UI yang ada bisa dipakai terus. Penghalang terbesar untuk UI Rust adalah aksesibilitas: dukungan Android di Slint masih berupa PR terbuka yang menyatakan "Slint apps on Android are invisible to TalkBack" dan belum diuji dengan TalkBack **[dibaca]** ([slint#14976](https://github.com/slint-ui/slint/pull/14976)); eframe (egui) mematikan AccessKit untuk NativeActivity di 0.32 **[dibaca]** ([changelog](https://github.com/emilk/egui/blob/main/crates/eframe/CHANGELOG.md)), dan keadaan versi terbarunya tidak saya verifikasi. Kontrol media di notifikasi tetap butuh `MediaSession` dan service Android apa pun toolkit-nya. Satu hal yang masih perlu diingat di Compose: blur cover hanya ada di API 31 ke atas **[dibaca]** ([`RenderEffect`](https://developer.android.com/reference/android/graphics/RenderEffect)), sedangkan `minSdk` 26.

## 5. Yang belum pasti

- Aplikasi tidak dijalankan. Penyebab F1 pasti dari source, tapi gejalanya belum dilihat di HP, dan perbaikan di 3.1 belum dikompilasi.
- Di Media3 1.5.1, `MediaController` menyusun timeline sementara **tanpa** urutan acak sesaat setelah ia sendiri menambah/menghapus item (`MediaControllerImplBase.createMaskingTimeline`). Daftar antrean mungkin berkedip sebelum kiriman dari service datang.
- F5, skala di `Dialog`, dan tata letak landscape saat ini belum diuji.
- Pola dari Spotify dan ScreensDesign hanya berasal dari cuplikan pencarian.
- Kontras di atas cover/blur tergantung gambar; angka di atas dihitung terhadap latar polos.
- Saya tidak tahu siapa penggunanya dan HP apa yang dipakai; itu bisa menggeser prioritas tablet, landscape, dan dukungan API < 31.
