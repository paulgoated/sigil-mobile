package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Importer
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection

@Composable
fun SearchScreen(player: PlayerConnection) {
    val app = SigilApp.instance
    val focus = LocalFocusManager.current
    val search = rememberSaveable(saver = SearchState.saver) { Ui.search }
    val isLink = Ui.looksLikePlaylistLink(search.query)

    fun doSearch() { focus.clearFocus(); Ui.find() }

    Announce(search.error)
    val glass = LocalLook.current.glass
    Page("Search") {
        // On glass the field is in the dock, close to the thumb.
        if (!glass) item {
            val look = LocalLook.current
            val shape = buttonShape()
            Row(
                Modifier.padding(start = PageSide, end = PageSide, top = 6.dp, bottom = 12.dp).fillMaxWidth().height(52.dp).background(look.card, shape).border(1.dp, look.line, shape).padding(start = 16.dp, end = 4.dp),
                Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
            ) {
                Icon(if (isLink) Glyphs.Link else Glyphs.Search, null, Modifier.size(20.dp), tint = look.fog)
                SearchField(Modifier.fillMaxSize(), look.bone)
            }
        }
        item {
            PillSwitch(Source.searchable, app.settings.searchSource, { it.label }, Modifier.padding(horizontal = CardSide).fillMaxWidth()) { source ->
                app.settings.updateSearchSource(source)
                if (search.query.isNotBlank() && !isLink) doSearch()
            }
        }
        if (isLink) item { ImportCard(search.query) { focus.clearFocus(); Ui.importPlaylist(search.query.trim()) } }
        val results = search.results
        val error = search.error
        when {
            search.loading -> item { Box(Modifier.fillMaxWidth().padding(top = 56.dp), Alignment.Center) { CircularProgressIndicator(color = LocalAccent.current) } }
            error != null -> item { Text(error, Modifier.padding(PageSide), color = SigilColors.warn, fontSize = 15.sp) }
            results.isEmpty() -> if (!isLink) item {
                Text(
                    "Find something to play on ${app.settings.searchSource.label}.\nPaste a YouTube, YT Music or SoundCloud playlist link to import it.",
                    Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 64.dp), color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
                )
            }
            else -> {
                // Other results only share a word with the search. Autoplay follows with songs like the one that was picked.
                fun play(i: Int) = if (app.settings.autoplay && results[i].supportsRadio) player.play(listOf(results[i])) else player.play(results, i)
                item { TopResult(results.first(), player) { play(0) } }
                itemsIndexed(results.drop(1)) { i, track -> TrackRow(track, player) { play(i + 1) } }
            }
        }
    }
}

/** The song that was most likely meant. */
@Composable
private fun TopResult(track: Track, player: PlayerConnection, onPlay: () -> Unit) = Card(
    Modifier.padding(start = CardSide, end = CardSide, top = 14.dp, bottom = 8.dp).fillMaxWidth(), onClick = onPlay,
) {
    Row(Modifier.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Artwork(track.artwork, size = 104.dp, radius = 12.dp)
        Column(Modifier.weight(1f)) {
            Title(track.title, 21, lines = 2)
            Text(
                listOfNotNull(track.artist, track.duration?.let(::formatClock)).joinToString(" · "), Modifier.padding(top = 1.dp),
                color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Pill("Play", icon = Glyphs.Play, main = true, onClick = onPlay)
                TrackMenu(track, player)
            }
        }
    }
}

/** What to do with a playlist link that was typed into the search field. */
@Composable
private fun ImportCard(link: String, onImport: () -> Unit) {
    Card(Modifier.padding(start = CardSide, end = CardSide, top = 14.dp).fillMaxWidth()) {
        Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Import this ${Ui.linkService(link)} playlist", color = SigilColors.bone, fontSize = 17.sp)
                Text(
                    if (Importer.service(link) != null) "Sigil reads the song list and finds each song on YT Music."
                    else "Saves it to your Library so you can play it here.",
                    color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal,
                )
            }
            if (Ui.importing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), color = LocalAccent.current, strokeWidth = 2.dp)
            else Pill("Import", main = true, onClick = onImport)
        }
    }
}
