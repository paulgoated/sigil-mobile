package io.github.rafaelvons.riff.ui

import android.os.Looper
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class)
class SearchStateTest {
    @Test fun aSearchGoesOnAndTheLastOneWins() {
        val answers = mutableMapOf<String, CompletableDeferred<List<Track>?>>()
        val search = SearchState(CoroutineScope(Dispatchers.Main + Job())) { q, _ -> answers.getOrPut(q) { CompletableDeferred() }.await() }
        fun settle() = shadowOf(Looper.getMainLooper()).idle()
        search.query = "one"; search.run(); settle()
        search.query = "two"; search.run(); settle()
        assertTrue(search.loading)
        answers["one"]!!.complete(listOf(Track("1", Source.YTM, "One", "A"))); settle()
        assertTrue("the first search is over", search.loading && search.results.isEmpty())
        answers["two"]!!.complete(listOf(Track("2", Source.YTM, "Two", "A"))); settle()
        assertEquals(listOf("2"), search.results.map { it.id })
        assertFalse(search.loading)
        assertNull(search.error)
        search.query = "none"; search.run(); settle()
        answers["none"]!!.complete(emptyList()); settle()
        assertTrue(search.error!!.startsWith("No results"))
    }
}
