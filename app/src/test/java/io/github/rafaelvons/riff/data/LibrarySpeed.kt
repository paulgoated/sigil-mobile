package io.github.rafaelvons.riff.data

import android.content.Context
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Not a test: how long the screen waits for the library. Runs with SIGIL_SPEED=1 and prints "SPEED" lines: middle, 95 %. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibrarySpeed {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun songs(n: Int, from: Int = 0) = List(n) {
        val i = it + from
        Track("id%08d".format(i), Source.YTM, "A song with a name of usual length $i", "Artist number ${i % 97}", "The album ${i % 311}", 180.0 + i % 90, "https://lh3.googleusercontent.com/a-cover-with-a-long-address-$i=w544-h544-l90-rj")
    }

    private fun measure(name: String, warmup: Int, times: Int, run: (Int) -> Unit) {
        repeat(warmup) { run(it) }
        val took = LongArray(times) { i -> val at = System.nanoTime(); run(warmup + i); System.nanoTime() - at }.sorted()
        println("SPEED library | $name | ${"%.3f".format(took[times / 2] / 1e6)} | ${"%.3f".format(took[times * 95 / 100] / 1e6)}")
    }

    @Test fun library() {
        assumeTrue(System.getenv("SIGIL_SPEED") == "1")
        for (n in listOf(200, 2000, 10_000)) {
            val all = songs(n)
            val list = Playlist("p", "Playlist", all.take(n / 2), 1)
            File(context.filesDir, "library.json").writeText(
                """{"favorites":${Core.json(all)},"history":${Core.json(songs(200, n))},"playlists":[${Core.json(list)}],"wave":${Core.json(songs(30, 3 * n))}}""",
            )
            measure("$n songs: open", 10, 20) { check(Library(context).favorites.value.size == n) }
            val library = Library(context)
            val more = songs(200, 5 * n)
            // On, then off, so it stays the same size.
            measure("$n songs: tap the heart", 20, 60) { library.toggleFavorite(more[it / 2]) }
            measure("$n songs: note a played song", 20, 60) { library.recordPlay(more[it]) }
            measure("$n songs: add to a playlist", 20, 60) { check(library.addToPlaylist("p", more[it])) }
            Thread.sleep(1500)
        }
    }
}
