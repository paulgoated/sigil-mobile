package io.github.rafaelvons.riff.data

import android.util.Base64
import kotlinx.serialization.Serializable

/**
 * How Sigil looks, like the Theme / Interface / Banners settings of the desktop app.
 * Saved as one JSON value, so looks can be saved as presets and shared.
 */
@Serializable
data class Appearance(
    /** "dark", "light" or "auto" (light or dark from the current cover). */
    val mode: String = "dark",
    /** "classic" (warm neutrals) or a Material palette style. */
    val palette: String = "classic",
    /** Accent from "cover", "system" (wallpaper, Android 12+) or "custom". */
    val accentSource: String = "cover",
    val hue: Float = 265f,
    val intensity: Float = 0.5f,
    val brightness: Float = 0.5f,
    /** The colored glow behind everything (the desktop's mesh gradient). */
    val glow: Float = 0.6f,
    /** Fill each screen's main button with the accent. */
    val highlight: Boolean = true,
    val uiScale: Float = 1f,
    val fontScale: Float = 1f,
    /** "serif" (Instrument Serif titles) or "sans". */
    val displayFont: String = "serif",
    /** 0 sharp … 1 default … 2 round. */
    val corners: Float = 1f,
    val panelOpacity: Float = 0.95f,
    val textOpacity: Float = 1f,
    val amoled: Boolean = false,
    val performance: Boolean = false,
    val bgImage: String? = null,
    val bgOpacity: Float = 0.45f,
    val bgBlur: Float = 0f,
    val coverBackground: Boolean = false,
    val coverBrightness: Float = 0.35f,
    /** Blur of the cover behind Now Playing. */
    val npBlur: Float = 70f,
) {
    /** Keeps every value in range (imports can contain anything). */
    fun sane() = copy(
        mode = mode.takeIf { it in setOf("dark", "light", "auto") } ?: "dark",
        palette = palette.takeIf { it in palettes } ?: "classic",
        accentSource = accentSource.takeIf { it in setOf("cover", "system", "custom") } ?: "cover",
        hue = hue.coerceIn(0f, 360f),
        intensity = intensity.coerceIn(0f, 1f),
        brightness = brightness.coerceIn(0f, 1f),
        glow = glow.coerceIn(0f, 1f),
        uiScale = uiScale.coerceIn(0.85f, 1.2f),
        fontScale = fontScale.coerceIn(0.85f, 1.3f),
        displayFont = displayFont.takeIf { it == "sans" } ?: "serif",
        corners = corners.coerceIn(0f, 2f),
        panelOpacity = panelOpacity.coerceIn(0.2f, 1f),
        textOpacity = textOpacity.coerceIn(0.5f, 1f),
        bgOpacity = bgOpacity.coerceIn(0.05f, 1f),
        bgBlur = bgBlur.coerceIn(0f, 40f),
        coverBrightness = coverBrightness.coerceIn(0.05f, 1f),
        npBlur = npBlur.coerceIn(0f, 100f),
    )

    /** Shareable text (without the background picture, which stays on the phone). */
    fun export(name: String): String {
        val json = CloudClient.json.encodeToString(Shared.serializer(), Shared(name, copy(bgImage = null)))
        return "riff-theme:" + Base64.encodeToString(json.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    @Serializable
    data class Shared(val name: String, val look: Appearance)

    companion object {
        val palettes = linkedMapOf(
            "classic" to "Classic (Afterglow)",
            "tonalSpot" to "Tonal spot",
            "expressive" to "Expressive",
            "vibrant" to "Vibrant",
            "neutral" to "Neutral",
            "fidelity" to "Fidelity",
            "monochrome" to "Monochrome",
        )

        /** Looks that come with Sigil. */
        val presets = linkedMapOf(
            "Afterglow" to Appearance(),
            "Midnight" to Appearance(palette = "neutral", accentSource = "custom", hue = 225f, intensity = 0.45f, amoled = true, glow = 0.35f, displayFont = "sans", corners = 0.8f),
            "Sakura" to Appearance(mode = "light", palette = "tonalSpot", accentSource = "custom", hue = 340f, intensity = 0.6f, brightness = 0.45f, corners = 1.6f, glow = 0.7f),
            "Paper" to Appearance(mode = "light", palette = "classic", accentSource = "custom", hue = 25f, intensity = 0.55f, brightness = 0.35f, corners = 0.5f, glow = 0.25f),
            "Neon" to Appearance(palette = "vibrant", intensity = 0.95f, brightness = 0.6f, glow = 1f, displayFont = "sans", corners = 1.4f),
            "Material You" to Appearance(palette = "tonalSpot", accentSource = "system", displayFont = "sans", glow = 0.3f, corners = 1.2f),
            "Album" to Appearance(mode = "auto", palette = "expressive", coverBackground = true, coverBrightness = 0.4f, glow = 0.4f),
        )

        /** Reads text from [export]. */
        fun import(text: String): Shared? = runCatching {
            var t = text.trim()
            if (t.startsWith("riff-theme:")) t = String(Base64.decode(t.removePrefix("riff-theme:"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
            val s = CloudClient.json.decodeFromString(Shared.serializer(), t)
            s.copy(look = s.look.sane())
        }.getOrNull()
    }
}
