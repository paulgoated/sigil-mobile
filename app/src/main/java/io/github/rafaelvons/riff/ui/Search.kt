package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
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

    fun doSearch() {
        if (search.query.isBlank()) return
        focus.clearFocus()
        if (isLink) Ui.importPlaylist(search.query.trim()) else search.run()
    }

    Announce(search.error)
    Page {
        item { PageHeader("Search") }
        item { SearchField(search.query, isLink, onChange = { search.query = it }, onSearch = ::doSearch) }
        item {
            PillSwitch(Source.searchable, app.settings.searchSource, { it.label }, Modifier.padding(horizontal = PageSide)) { source ->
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
                    Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 64.dp), color = SigilColors.fog, fontSize = 15.sp, textAlign = TextAlign.Center,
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

@Composable
private fun SearchField(query: String, isLink: Boolean, onChange: (String) -> Unit, onSearch: () -> Unit) = TextField(
    value = query,
    onValueChange = onChange,
    modifier = Modifier.fillMaxWidth().padding(horizontal = PageSide, vertical = 12.dp),
    placeholder = { Text("Songs, artists, or a playlist link", maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = { Icon(if (isLink) Glyphs.Link else Glyphs.Search, null, Modifier.size(21.dp)) },
    trailingIcon = { if (query.isNotEmpty()) RoundButton(Glyphs.Close, "Clear", size = 30.dp, iconSize = 15.dp) { onChange("") } },
    singleLine = true,
    shape = pill(),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    colors = SigilColors.run {
        TextFieldDefaults.colors(
            focusedContainerColor = raise, unfocusedContainerColor = raise, cursorColor = LocalAccent.current,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = bone, unfocusedTextColor = bone, focusedPlaceholderColor = fog, unfocusedPlaceholderColor = fog,
            focusedLeadingIconColor = bone, unfocusedLeadingIconColor = fog,
        )
    },
)

/** The song that was most likely meant, on its own cover. */
@Composable
private fun TopResult(track: Track, player: PlayerConnection, onPlay: () -> Unit) {
    Box(
        Modifier.padding(start = PageSide, end = PageSide, top = 16.dp, bottom = 8.dp).fillMaxWidth().clip(rounded(28.dp))
            .clickable(onClickLabel = "Play", onClick = onPlay).heightIn(min = 226.dp),
        Alignment.BottomStart,
    ) {
        BigCover(track.artwork, Modifier.matchParentSize())
        Row(
            Modifier.fillMaxWidth().veil(SigilColors.base, 56.dp).padding(start = 18.dp, end = 12.dp, top = 56.dp, bottom = 12.dp),
            Arrangement.spacedBy(4.dp), Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f).padding(bottom = 3.dp)) {
                Title(track.title, 25, lines = 2)
                Text(
                    listOfNotNull(track.artist, track.duration?.let(::formatClock)).joinToString(" · "),
                    color = SigilColors.bone.copy(alpha = 0.84f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TrackMenu(track, player, size = 44.dp, color = SigilColors.bone.copy(alpha = 0.16f))
            Pill("Play", icon = Glyphs.Play, main = true, onClick = onPlay)
        }
    }
}

/** What to do with a playlist link that was typed into the search field. */
@Composable
private fun ImportCard(link: String, onImport: () -> Unit) {
    Card(Modifier.padding(start = PageSide, end = PageSide, top = 16.dp).fillMaxWidth()) {
        Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Import this ${Ui.linkService(link)} playlist", color = SigilColors.bone, fontSize = 17.sp)
                Text(
                    if (Importer.service(link) != null) "Sigil reads the song list and finds each song on YT Music."
                    else "Saves it to your Library so you can play it here.",
                    color = SigilColors.fog, fontSize = 13.sp,
                )
            }
            if (Ui.importing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), color = LocalAccent.current, strokeWidth = 2.dp)
            else Pill("Import", main = true, onClick = onImport)
        }
    }
}
