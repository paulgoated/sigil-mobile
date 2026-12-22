# Rencana prototipe: kaca di mini player dan navigasi bawah

Tujuannya menjawab satu pertanyaan di HP asli: **apakah kaca ini cukup bagus, terbaca, dan lancar untuk diteruskan?** Latar: [`liquid-glass.md`](liquid-glass.md). Belum ada kode yang ditulis; potongan di bawah belum dikompilasi.

Acuan kode: `claude/charming-cori-6vsuaf` di `983eb47`. Path relatif terhadap `app/src/main/java/io/github/rafaelvons/riff/`.

## Batas

- Hanya `MiniPlayer` dan navigasi bawah. Now Playing, sheet, dialog, dan Toast tidak disentuh.
- Sakelar "Kaca (eksperimen)", **mati secara default**. Saat mati, tampilan dan tata letak persis seperti sekarang.
- Tanpa pustaka baru dan tanpa menaikkan Compose/Kotlin.
- Branch sendiri dari branch utama (usul: `claude/glass-prototype`), tidak digabung sebelum dinilai.

| Perangkat | Yang tampil |
|---|---|
| Android 13+ | bias, pinggiran warna, blur, kilau |
| Android 12–12L | blur, tint, kilau |
| Android 8–11, atau mode performance | tampilan sekarang |

## Langkah

Tiap langkah punya pemeriksaan; jangan lanjut kalau gagal.

### 0. Uji kelayakan (paling berisiko, kerjakan dulu)

Compose tidak memberi akses ke piksel di belakang sebuah node, jadi isi layar direkam lalu digambar ulang di dalam panel:

```kotlin
val behind = rememberGraphicsLayer()
// pada Box yang berisi Backdrop dan isi tab:
Modifier.drawWithContent {
    behind.record { this@drawWithContent.drawContent() }
    drawLayer(behind)
}
// di panel: lapisan kedua seukuran panel, berisi potongan `behind`
glass.record(size = size.toIntSize()) {
    translate(-panelPos.x, -panelPos.y) { drawLayer(behind) }
}
glass.renderEffect = effect
drawLayer(glass)
```

Panel harus **saudara** dari Box yang direkam, bukan anaknya (kalau tidak, ia merekam dirinya sendiri).

Periksa di Android 13+ dengan blur saja: (a) `GraphicsLayer.renderEffect` tersedia di versi Compose yang dipakai; (b) kaca ikut berubah saat daftar digulir, tanpa tertinggal; (c) tidak ada kedipan saat pindah tab. **Kalau gagal, berhenti** dan pilih: naik toolchain untuk memakai Haze, atau batal.

### 1. Isi harus lewat di bawah panel

Sekarang `Box(Modifier.padding(padding))` di `MainActivity.kt` menghentikan isi di atas bottom bar, jadi tidak ada yang bisa dibiaskan. Ini perubahan terbesar di luar efeknya sendiri.

- Saat kaca aktif: pakai padding atas dan samping saja; sediakan tinggi bottom bar lewat `LocalBottomInset`.
- Tambahkan inset itu ke `contentPadding` semua daftar di `ui/Screens.kt` (sekitar baris 110, 382, 436, 465, 580) dan ke padding tampilan yang tidak bergulir (kosong, loading, izin musik HP).
- Saat kaca mati: inset 0 dan padding seperti sekarang.
- `Backdrop` dipindah ke dalam Box yang direkam.

Periksa: di Home, Search, Library (kelima bagian), dan Playlist, item terakhir bisa digulir sampai di atas mini player; pesan kosong tetap di tengah area yang terlihat; ulangi tanpa lagu diputar (mini player tidak ada) dan di landscape.

### 2. Komponen kaca

Berkas baru `ui/Glass.kt`: `Modifier.glass(behind, shape)` yang memilih tingkat menurut versi Android dan setting.

Urutan efek: blur (`TileMode.CLAMP`) → saturasi (`ColorMatrixColorFilter`) → shader pembiasan (API 33+). Tint, garis tepi, dan sorot digambar di atasnya dengan Canvas biasa.

```glsl
uniform shader content;
uniform float2 size;
uniform float radius, bezel, strength;

half4 main(float2 p) {
    float2 c = p - size * 0.5;
    float2 q = abs(c) - (size * 0.5 - radius);
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float2 n = (q.x > 0.0 && q.y > 0.0) ? normalize(q)
             : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    n *= sign(c);
    float t = clamp(1.0 + d / bezel, 0.0, 1.0);
    float2 off = -n * t * t * strength;
    half4 g = content.eval(p + off);
    return half4(content.eval(p + off * 1.18).r, g.g, content.eval(p + off * 0.82).b, g.a);
}
```

Nilai awal dari mockup: `bezel` 22 dp, `strength` 20 dp (diubah ke px). `radius` mengikuti setting Corners.

Periksa: tepi membiaskan isi ke arah dalam, tidak ada garis hitam atau transparan di pinggir; Corners di Sharp dan Round; rotasi layar.

### 3. Pasang di dua tempat

- `ui/Components.kt`, `MiniPlayer`: gradien latar diganti `glass` saat aktif.
- `MainActivity.kt`, `NavigationBar`: jadi kapsul mengambang dengan `containerColor` transparan di atas `glass`. Tetap komponen Material, supaya semantik dan target sentuhnya tidak hilang. Perhatikan inset navigasi sistem.

**Warna teks di atas kaca: pakai `bone` saja, jangan `fog`** (termasuk artis di mini player dan label tab yang tidak aktif). Dengan warna app, tint minimum agar `bone` tetap 4,5:1 di atas latar terburuk adalah 63% (gelap) dan 53% (terang); `fog` butuh 85% dan 97%, yang artinya bukan kaca lagi. Mulai dengan **tint 64% gelap, 55% terang** (dihitung dari token di `ui/Look.kt`; blur hanya akan memperbaiki angka ini). Ikon aktif tetap memakai pil aksen + `onAccent`.

Periksa: di atas cover putih polos, hitam polos, dan ramai; preset Afterglow, Paper, Midnight (AMOLED); teks 130%; TalkBack masih membaca mini player dan tab seperti sebelumnya.

### 4. Sakelar

Simpan di `data/Settings.kt` (bukan di `Appearance`, supaya format berbagi look tidak berubah). Baris switch di layar Appearance, disembunyikan di bawah Android 12.

Periksa: nyala dan mati langsung terlihat tanpa restart; mode performance mengalahkan sakelar.

### 5. Ukur dan nilai

- Build release di HP Android 13+, dan kalau ada, satu HP lama atau murah.
- `adb shell dumpsys gfxinfo <package> reset`, gulir daftar panjang 30 detik, lalu `adb shell dumpsys gfxinfo <package>`. Bandingkan persentase frame janky dan persentil ke-90, kaca mati vs nyala.
- Perhatikan juga saat lagu diputar tanpa disentuh: progress mini player tidak boleh membuat blur dihitung ulang terus-menerus kalau bisa dihindari.
- Screenshot di emulator CI (API 34) berguna untuk tata letak, **tidak** untuk menilai performa atau rupa efeknya.

## Teruskan atau tidak

Usulan ambang, silakan diubah:

| Teruskan kalau | Batalkan kalau |
|---|---|
| Frame janky naik tidak lebih dari beberapa persen | Gulir terasa tersendat di HP utama |
| Teks terbaca di semua cover uji | Harus menaikkan tint sampai efeknya tidak terlihat |
| Anda lebih suka tampilannya daripada yang sekarang | Bedanya tidak terasa |

Kalau dibatalkan, branch dibuang. Perubahan inset di langkah 1 tidak perlu dipertahankan.

## Yang belum pasti

- Apakah rekam-lalu-gambar-ulang di langkah 0 memperbarui dengan benar dan cukup cepat. Seluruh rencana bergantung pada ini.
- Apakah 64% tint masih terlihat seperti kaca; mockup eksperimen memakai 46–50% dan hanya aman untuk dua cover itu.
- Perilaku shader di GPU yang berbeda.
