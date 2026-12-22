# Eksperimen: liquid glass untuk Sigil

Eksperimen saja, bukan keputusan arah design; rekomendasi di `../design-research.md` tidak berubah. Mockup: [`liquid-glass.png`](liquid-glass.png), sumber [`liquid-glass.html`](liquid-glass.html) (1 px = 1 dp, buka di Chromium). Cover, ikon, dan efeknya dibuat sendiri.

Label: **[sumber]** dibaca dari halaman atau berkasnya · **[kode]** dari repo · **[ukur]** diukur pada render mockup · **[dugaan]** belum diverifikasi.

## Resep kaca di mockup

1. Isi di belakang di-blur ringan, lalu **dibiaskan** di bibir kaca (±22 dp): piksel digeser ke dalam, makin kuat makin ke tepi.
2. Pembiasan sedikit berbeda untuk merah, hijau, biru, sehingga ada pinggiran warna.
3. Saturasi dinaikkan, jadi warna kaca ikut isi di belakangnya.
4. Tint tipis (gelap 50%, terang 46%), kilau tepi diagonal, sorot di kiri atas, bayangan lembut.
5. Kaca hanya di lapisan kontrol (tombol, panel putar, tab, mini player, navigasi). Lirik dan daftar tidak di atas kaca.

## Kontras dan area sentuh

- Semua tombol, tab, dan item navigasi ≥ 48 × 48 dp **[ukur]**.
- Pada dua cover mockup: teks minimum **4,85:1**, ikon minimum 4,38:1 (ambang 3:1) **[ukur]**, persentil ke-1 piksel di belakang tiap teks. Teks yang tertutup sebagian oleh kaca tidak dihitung.
- **Ini tidak menjamin cover lain.** Kalau kaca gelap berada di atas putih penuh, teks putih hanya 3,6:1 dan teks sekunder 2,8:1; kaca terang di atas hitam 4,0:1 dan 3,0:1. Agar pasti ≥ 4,5:1, tint harus sekitar 64% (gelap) atau 58% (terang), atau tint dinaikkan mengikuti terang rata-rata isi di belakang panel (hitungan dari warna token). Versi nyata sebaiknya memakai cara kedua.
- Arah gelap/terang dipilih dari cover. App sudah menghitung luminans cover (`rememberCoverColors`) **[kode]**.

## Di Compose, per versi Android

| Versi | Yang realistis | Tampilan |
|---|---|---|
| 13+ (API 33) | `RuntimeShader`/AGSL untuk bias, pinggiran warna, kilau; `RenderEffect` untuk blur **[sumber]** | Penuh |
| 12–12L (API 31–32) | `RenderEffect.createBlurEffect` (API 31) tanpa shader **[sumber]** | Blur + tint + tepi |
| 8–11 (`minSdk 26`) | Tanpa blur bawaan | Solid |
| Mode performance (setting yang sudah ada) | Semua efek dimatikan **[kode]** | Solid |

Sumber: [`RenderEffect`](https://developer.android.com/reference/android/graphics/RenderEffect), [`RuntimeShader`](https://developer.android.com/reference/android/graphics/RuntimeShader).

Hal yang menentukan cara membangunnya:

- `RenderEffect` memproses isi node tempat ia dipasang, **bukan** apa yang ada di belakangnya **[sumber]**. Latar harus direkam ke layer (`rememberGraphicsLayer`, Compose 1.7) lalu digambar ulang di dalam panel kaca **[dugaan]**.
- Ada pustaka siap pakai, [Haze](https://github.com/chrisbanes/haze) (`haze-glass`) dan [Backdrop](https://github.com/Kyant0/AndroidLiquidGlass), tapi versi terbarunya (2.3.0 dan 2.0.2) bergantung pada **Compose 1.13 dan Kotlin 2.4.21** menurut POM-nya **[sumber]**. App memakai Compose BOM 2024.12.01 (seri 1.7) dan Kotlin 2.1.0 **[kode]**. Pilihannya: naikkan toolchain, pakai versi pustaka yang lebih lama (belum saya periksa), atau tulis satu komponen AGSL sendiri.
- Haze mendokumentasikan cadangan serupa tabel di atas: di Android 12/12L blur tanpa pembiasan **[sumber]** ([panduan Glass](https://github.com/chrisbanes/haze/blob/main/docs/effects/glass/index.md)).
- Kaca lintas jendela bermasalah: antrean, Settings, dan Appearance sekarang `ModalBottomSheet`/`Dialog` **[kode]**. Jalur "window backdrop" Haze tidak bisa menembus batas dialog **[sumber]**; layar-layar itu mungkin perlu jadi overlay biasa.

## Risiko

| Risiko | Tingkat | Catatan |
|---|---|---|
| Kontras di atas cover sembarang | Tinggi | Perlu tint adaptif, dan diuji dengan banyak cover |
| Performa: kaca digambar ulang saat lirik atau daftar bergerak | Tinggi di HP lama **[dugaan]** | Ukur di build release; sediakan sakelar |
| Toolchain harus naik kalau memakai pustaka | Sedang | Menyentuh seluruh build |
| Tiga tampilan cadangan harus dirawat | Sedang | Semua layar diuji di ketiganya |
| Bentrok dengan opsi Appearance (palet, sudut, panel opacity, AMOLED) | Sedang **[dugaan]** | Mungkin lebih pas sebagai preset sendiri daripada gaya untuk semua look |
| Terasa meniru iOS | Selera | Serif, aksen dari cover, dan bentuk Sigil membantu membedakan |

Kalau mau dicoba di app: mulai dari mini player dan navigasi bawah saja, di belakang sakelar, lalu nilai di HP asli.

**Belum diketahui:** tampilan dan performa di Android. Mockup memakai filter SVG di browser, bukan AGSL, jadi hasil di HP akan berbeda. Saya juga tidak membandingkannya dengan iOS 26 secara langsung.
