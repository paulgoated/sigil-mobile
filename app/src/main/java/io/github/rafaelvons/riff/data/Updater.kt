package io.github.rafaelvons.riff.data

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import io.github.rafaelvons.riff.BuildConfig
import io.github.rafaelvons.riff.ui.Ui
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * In-app updates from GitHub Releases. Every release carries `Sigil.apk` and `latest.json`
 * (made by the build workflow). Android checks the signature and asks before installing.
 */
class Updater(private val context: Context, private val http: OkHttpClient) {
    @Serializable
    data class Release(val versionCode: Int, val version: String, val notes: String = "", val size: Long, val sha256: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val percent: Int) : State
        data class Ready(val release: Release, val apk: File) : State
        data class Failed(val message: String) : State
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val folder get() = File(context.cacheDir, "updates")

    /** A `quiet` check (at start) only speaks up when there is something new. */
    fun check(quiet: Boolean) {
        if (state is State.Checking || state is State.Downloading) return
        state = State.Checking
        scope.launch {
            state = try {
                val release = withContext(Dispatchers.IO) { fetchLatest() }
                if (release.versionCode > BuildConfig.VERSION_CODE) {
                    if (quiet) Ui.say("Sigil ${release.version} is available. Open the Sigil tab to update.")
                    State.Available(release)
                } else {
                    withContext(Dispatchers.IO) { folder.deleteRecursively() }
                    State.UpToDate
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (quiet) State.Idle else State.Failed(e.message ?: "Couldn't check for updates.")
            }
        }
    }

    fun download(release: Release) {
        if (state is State.Downloading) return
        state = State.Downloading(0)
        scope.launch {
            state = try {
                val apk = withContext(Dispatchers.IO) { fetchApk(release) }
                install(apk)
                State.Ready(release, apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                State.Failed(e.message ?: "Couldn't download the update.")
            }
        }
    }

    /** Hands the APK to Android's installer. */
    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
    }

    private fun fetchLatest(): Release {
        http.newCall(Request.Builder().url("$RELEASES/latest/download/latest.json").build()).execute().use { r ->
            if (r.code == 404) throw IOException("No release has been published yet.")
            if (!r.isSuccessful) throw IOException("GitHub answered with error ${r.code}.")
            return CloudClient.json.decodeFromString(Release.serializer(), r.body!!.string())
        }
    }

    private fun fetchApk(release: Release): File {
        folder.deleteRecursively()
        folder.mkdirs()
        val apk = File(folder, "Sigil.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        val url = "$RELEASES/download/v${release.version}/Sigil.apk"
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("GitHub answered with error ${r.code}.")
            r.body!!.byteStream().use { input ->
                apk.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        hash.update(buf, 0, n)
                        done += n
                        val percent = (done * 100 / release.size.coerceAtLeast(1)).toInt().coerceAtMost(100)
                        if (percent != shown) {
                            shown = percent
                            scope.launch { if (state is State.Downloading) state = State.Downloading(percent) }
                        }
                    }
                }
            }
        }
        val got = hash.digest().joinToString("") { "%02x".format(it) }
        if (!got.equals(release.sha256, ignoreCase = true)) {
            apk.delete()
            throw IOException("The download is damaged (checksum doesn't match). Try again.")
        }
        return apk
    }

    private companion object {
        const val RELEASES = "https://github.com/paulgoated/sigil-mobile/releases"
    }
}
