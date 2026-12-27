package io.github.rafaelvons.riff.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Server address, token and small preferences, kept in SharedPreferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("riff", Context.MODE_PRIVATE)

    var serverUrl by mutableStateOf(prefs.getString("serverUrl", "") ?: "")
        private set
    var token by mutableStateOf(prefs.getString("token", "") ?: "")
        private set
    var searchSource by mutableStateOf(Source.fromWire(prefs.getString("searchSource", "ytm") ?: "ytm") ?: Source.YTM)
        private set
    var autoplay by mutableStateOf(prefs.getBoolean("autoplay", true))
        private set
    /** Bars and panels of glass, where the phone can draw it. */
    var glass by mutableStateOf(prefs.getBoolean("glass", true))
        private set
    var useServer by mutableStateOf(prefs.getBoolean("useServer", false))
        private set

    /** Look for a new version each time the app starts. */
    var updateCheck by mutableStateOf(prefs.getBoolean("updateCheck", true))
        private set

    // ── look ──
    /** How Sigil looks. The older accent/background settings carry over the first time, and what someone never chose is as it is now. */
    var appearance by mutableStateOf(loadAppearance())
        private set

    private fun loadAppearance(): Appearance {
        prefs.getString("appearance", null)?.let { raw ->
            runCatching { return CloudClient.json.decodeFromString(Appearance.serializer(), raw).sane() }
        }
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(prefs.getInt("customAccent", 0xFFB9A4FF.toInt()), it) }
        return Appearance(
            accentSource = if (prefs.getString("accentMode", "cover") == "custom") "custom" else "cover",
            hue = hsv[0],
            bgImage = prefs.getString("backgroundImage", null),
            bgOpacity = 1f - prefs.getFloat("backgroundDim", 0.55f),
        )
    }

    fun updateAppearance(a: Appearance) {
        appearance = a
        prefs.edit().putString("appearance", CloudClient.json.encodeToString(Appearance.serializer(), a)).apply()
    }

    fun tweak(change: (Appearance) -> Appearance) = updateAppearance(change(appearance))

    private val looksSerializer = MapSerializer(String.serializer(), Appearance.serializer())

    /** Looks you saved: name → look. */
    var savedLooks by mutableStateOf(loadLooks())
        private set

    private fun loadLooks(): Map<String, Appearance> = runCatching {
        CloudClient.json.parseToJsonElement(prefs.getString("savedLooks", "{}") ?: "{}").jsonObject.mapValues { Appearance.read(it.value) }
    }.getOrDefault(emptyMap())

    fun saveLook(name: String, a: Appearance) = storeLooks(savedLooks + (name to a.copy(bgImage = null)))

    fun deleteLook(name: String) = storeLooks(savedLooks - name)

    private fun storeLooks(m: Map<String, Appearance>) {
        savedLooks = m
        prefs.edit().putString("savedLooks", CloudClient.json.encodeToString(looksSerializer, m)).apply()
    }

    // ── lyrics ──
    var translateTo by mutableStateOf(prefs.getString("translateTo", "id") ?: "id")
        private set
    var karaokeWords by mutableStateOf(prefs.getBoolean("karaokeWords", true))
        private set

    // ── audio ──
    /** "best" (highest bitrate, usually Opus), "aac" (M4A / AAC, default), "saver" (smallest). */
    var streamQuality by mutableStateOf(prefs.getString("streamQuality", "aac") ?: "aac")
        private set
    var eqEnabled by mutableStateOf(prefs.getBoolean("eqEnabled", false))
        private set
    var eqPreset by mutableStateOf(prefs.getString("eqPreset", "Flat") ?: "Flat")
        private set
    var eqGains by mutableStateOf(parseGains(prefs.getString("eqGains", null)))
        private set
    var preamp by mutableStateOf(prefs.getFloat("preamp", 0f))
        private set
    var crossfade by mutableStateOf(prefs.getInt("crossfade", 0))
        private set
    var normalize by mutableStateOf(prefs.getBoolean("normalize", false))
        private set

    fun updateTranslateTo(lang: String) {
        translateTo = lang
        prefs.edit().putString("translateTo", lang).apply()
    }

    fun updateKaraokeWords(on: Boolean) {
        karaokeWords = on
        prefs.edit().putBoolean("karaokeWords", on).apply()
    }

    fun updateEq(enabled: Boolean = eqEnabled, preset: String = eqPreset, gains: List<Float> = eqGains, pre: Float = preamp) {
        eqEnabled = enabled
        eqPreset = preset
        eqGains = gains
        preamp = pre
        prefs.edit().putBoolean("eqEnabled", enabled).putString("eqPreset", preset)
            .putString("eqGains", gains.joinToString(",")).putFloat("preamp", pre).apply()
    }

    fun updateStreamQuality(q: String) {
        streamQuality = q
        prefs.edit().putString("streamQuality", q).apply()
    }

    fun updateCrossfade(seconds: Int) {
        crossfade = seconds
        prefs.edit().putInt("crossfade", seconds).apply()
    }

    fun updateNormalize(on: Boolean) {
        normalize = on
        prefs.edit().putBoolean("normalize", on).apply()
    }

    private fun parseGains(s: String?): List<Float> {
        val parsed = s?.split(",")?.mapNotNull { it.toFloatOrNull() }
        return if (parsed != null && parsed.size == 10) parsed else List(10) { 0f }
    }

    fun updateServer(url: String, token: String) {
        serverUrl = url.trim()
        this.token = token.trim()
        prefs.edit().putString("serverUrl", serverUrl).putString("token", this.token).apply()
    }

    fun updateSearchSource(source: Source) {
        searchSource = source
        prefs.edit().putString("searchSource", source.wire).apply()
    }

    fun updateUseServer(on: Boolean) {
        useServer = on
        prefs.edit().putBoolean("useServer", on).apply()
    }

    fun updateUpdateCheck(on: Boolean) {
        updateCheck = on
        prefs.edit().putBoolean("updateCheck", on).apply()
    }

    fun updateAutoplay(on: Boolean) {
        autoplay = on
        prefs.edit().putBoolean("autoplay", on).apply()
    }

    fun updateGlass(on: Boolean) {
        glass = on
        prefs.edit().putBoolean("glass", on).apply()
    }

    /** Accepts "1.2.3.4:8787", "http://…" or "https://…". */
    val baseUrl: HttpUrl?
        get() {
            var s = serverUrl.trim().trimEnd('/')
            if (s.isEmpty()) return null
            if (!s.contains("://")) s = "http://$s"
            return s.toHttpUrlOrNull()
        }

    val isConfigured: Boolean get() = baseUrl != null && token.isNotBlank()

    /** Ready to play: always on the phone, or the server is filled in. */
    val ready: Boolean get() = !useServer || isConfigured
}
