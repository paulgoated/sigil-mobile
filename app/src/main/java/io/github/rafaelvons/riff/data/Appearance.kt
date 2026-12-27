package io.github.rafaelvons.riff.data

import android.util.Base64
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * How Sigil looks, like the Theme / Interface / Banners settings of the desktop app.
 * Saved as one JSON value, so looks can be saved as presets and shared.
 * What changed its default is always written out, so that looks from before can be told apart: see [read].
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Appearance(
    /** "dark", "light" or "auto" (light or dark from the current cover). */
    val mode: String = "dark",
    /** "classic" (Sigil's own neutrals) or a Material palette style. */
    val palette: String = "classic",
    /** Accent from "cover", "system" (wallpaper, Android 12+) or "custom". */
    @EncodeDefault val accentSource: String = "custom",
    @EncodeDefault val hue: Float = 165f,
    @EncodeDefault val intensity: Float = 0.66f,
    val brightness: Float = 0.5f,
    /** The colored glow behind everything (the desktop's mesh gradient). */
    @EncodeDefault val glow: Float = 0f,
    /** Fill each screen's main button with the accent. */
    @EncodeDefault val highlight: Boolean = true,
    val uiScale: Float = 1f,
    val fontScale: Float = 1f,
    /** "sans" (the same as text) or "serif" (Instrument Serif titles). */
    @EncodeDefault val displayFont: String = "sans",
    /** 0 sharp … 1 default … 2 round. */
    val corners: Float = 1f,
    val panelOpacity: Float = 0.95f,
    val textOpacity: Float = 1f,
    /** Black instead of near-black. Glass with Sigil's own neutrals is always on black. */
    @EncodeDefault val amoled: Boolean = false,
    /** How far glass bends what's behind its rim. */
    @EncodeDefault val refraction: Float = 0.72f,
    /** Blur in the middle of glass, in dp. */
    val frost: Float = 7f,
    /** How far red and blue come apart at the rim. */
    val fringe: Float = 0.3f,
    /** The light along the edge of glass. */
    val edge: Float = 0.65f,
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
        displayFont = displayFont.takeIf { it == "serif" } ?: "sans",
        corners = corners.coerceIn(0f, 2f),
        panelOpacity = panelOpacity.coerceIn(0.2f, 1f),
        textOpacity = textOpacity.coerceIn(0.5f, 1f),
        refraction = refraction.coerceIn(0f, 1f),
        frost = frost.coerceIn(0f, 20f),
        fringe = fringe.coerceIn(0f, 1f),
        edge = edge.coerceIn(0f, 1f),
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
            "classic" to "Classic",
            "tonalSpot" to "Tonal spot",
            "expressive" to "Expressive",
            "vibrant" to "Vibrant",
            "neutral" to "Neutral",
            "fidelity" to "Fidelity",
            "monochrome" to "Monochrome",
        )

        /** What a look has that doesn't say so, because it was made before those became other than this. */
        private val before = Appearance(accentSource = "cover", hue = 265f, intensity = 0.5f, glow = 0.6f, highlight = true, displayFont = "serif", amoled = false)

        /** What was usual before glass could be adjusted. It was always written out, so having it wasn't a choice. */
        private val usual = mapOf("highlight" to JsonPrimitive(false), "displayFont" to JsonPrimitive("sans"), "amoled" to JsonPrimitive(true))

        /** Reads the look that's in use. If it was the usual one, it follows what's usual now, except for what was changed in it. */
        fun readOwn(saved: String): Appearance {
            val look = CloudClient.json.parseToJsonElement(saved).jsonObject
            return when {
                "refraction" in look -> CloudClient.json.decodeFromJsonElement<Appearance>(look).sane()
                usual.all { (k, v) -> look[k] == v } -> CloudClient.json.decodeFromJsonElement<Appearance>(JsonObject(look - usual.keys)).sane()
                else -> read(look)
            }
        }

        /** Reads a saved or shared look, also an older one. */
        fun read(look: JsonElement): Appearance =
            CloudClient.json.run { decodeFromJsonElement<Appearance>(JsonObject(encodeToJsonElement(before).jsonObject + look.jsonObject)) }.sane()

        /** Looks that come with Sigil. */
        val presets = linkedMapOf(
            "Sigil" to Appearance(),
            "Afterglow" to before,
            "Midnight" to before.copy(palette = "neutral", accentSource = "custom", hue = 225f, intensity = 0.45f, amoled = true, glow = 0.35f, displayFont = "sans", corners = 0.8f),
            "Sakura" to before.copy(mode = "light", palette = "tonalSpot", accentSource = "custom", hue = 340f, intensity = 0.6f, brightness = 0.45f, corners = 1.6f, glow = 0.7f),
            "Paper" to before.copy(mode = "light", palette = "classic", accentSource = "custom", hue = 25f, intensity = 0.55f, brightness = 0.35f, corners = 0.5f, glow = 0.25f),
            "Neon" to before.copy(palette = "vibrant", intensity = 0.95f, brightness = 0.6f, glow = 1f, displayFont = "sans", corners = 1.4f),
            "Material You" to before.copy(palette = "tonalSpot", accentSource = "system", displayFont = "sans", glow = 0.3f, corners = 1.2f),
            "Album" to before.copy(mode = "auto", palette = "expressive", coverBackground = true, coverBrightness = 0.4f, glow = 0.4f),
        )

        /** Reads text from [export]. */
        fun import(text: String): Shared? = runCatching {
            var t = text.trim()
            if (t.startsWith("riff-theme:")) t = String(Base64.decode(t.removePrefix("riff-theme:"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
            val shared = CloudClient.json.parseToJsonElement(t).jsonObject
            Shared(shared.getValue("name").jsonPrimitive.content, read(shared.getValue("look")))
        }.getOrNull()
    }
}
