package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.playback.PlayerConnection

private val TileSize = 124.dp

@Composable
fun HomeScreen(player: PlayerConnection, openFavorites: () -> Unit, openSearch: () -> Unit, openSettings: () -> Unit) {
    val app = SigilApp.instance
    val history by app.library.history.collectAsState()
    val favorites by app.library.favorites.collectAsState()
    val playlists by app.library.playlists.collectAsState()
    val wave by app.library.wave.collectAsState()
    val downloaded by app.downloads.tracks.collectAsState()

    LaunchedEffect(app.settings.ready) { if (app.settings.ready) app.wave.refresh() }

    Page(hero = true) {
        item { WaveHero(wave, player, openSearch, openSettings) }
        if (history.isNotEmpty() || favorites.isNotEmpty()) item {
            Tiles("Jump back in") {
                item { FavoritesTile(favorites.size, openFavorites) }
                songs(history.take(12), player)
            }
        }
        if (wave.isNotEmpty()) {
            item { SectionTitle("For you") }
            itemsIndexed(wave.take(6)) { i, track -> TrackRow(track, player, number = i + 1) { player.play(wave, i) } }
        }
        if (playlists.isNotEmpty()) item {
            Tiles("Your playlists") {
                items(playlists, key = { it.id }) { p ->
                    Tile(p.name, songCount(p.tracks.size), onClick = { Ui.openPlaylist = p.id }) { PlaylistCover(p, TileSize, 20.dp) }
                }
            }
        }
        if (downloaded.isNotEmpty()) item { Tiles("Downloaded") { songs(downloaded.take(12), player) } }
    }
}

/** My Wave, the mix Sigil makes: the first thing you see, on the cover of its first song. */
@Composable
private fun WaveHero(wave: List<Track>, player: PlayerConnection, openSearch: () -> Unit, openSettings: () -> Unit) {
    val app = SigilApp.instance
    val loading by app.wave.loading.collectAsState()
    val error by app.wave.error.collectAsState()
    val ready = app.settings.ready
    val round = SigilColors.bone.copy(alpha = 0.16f)
    Hero(
        cover = wave.firstNotNullOfOrNull { it.artwork },
        top = { Icon(painterResource(R.drawable.sigil), "Sigil", Modifier.size(42.dp), tint = SigilColors.bone) },
    ) {
        if (ready) Text("Made for you", color = SigilColors.bone.copy(alpha = 0.86f), fontSize = 13.sp)
        Title(if (ready) "My Wave" else "Connect your server", 32)
        Text(
            when {
                !ready -> "The cloud server is switched on but not filled in. Add its address and token, or turn it off to play straight from this phone."
                wave.isNotEmpty() -> wave.map { it.artist }.distinct().take(3).joinToString(", ") + " and more"
                loading -> "Mixing songs from what you've been playing…"
                else -> error ?: "Play a few songs and Sigil builds a mix around them."
            },
            Modifier.padding(top = 2.dp), color = SigilColors.bone.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            when {
                !ready -> Pill("Open settings", main = true, onClick = openSettings)
                wave.isNotEmpty() -> {
                    Pill("Play", icon = Glyphs.Play, main = true, label = "Play My Wave") { player.play(wave) }
                    RoundButton(Glyphs.Shuffle, "Shuffle My Wave", color = round) { player.play(wave.shuffled()) }
                    RoundButton(Glyphs.Refresh, if (loading) "Making a new mix" else "New mix", color = round, busy = loading, enabled = !loading) {
                        app.wave.refresh(force = true)
                    }
                }
                loading -> RoundButton(Glyphs.Refresh, "Making a mix", color = round, busy = true, enabled = false) {}
                error != null -> Pill("Try again", icon = Glyphs.Refresh, main = true) { app.wave.refresh(force = true) }
                else -> Pill("Find a song", icon = Glyphs.SearchOn, main = true, onClick = openSearch)
            }
        }
    }
}

/** A row of covers that scrolls sideways. */
@Composable
private fun Tiles(title: String, content: LazyListScope.() -> Unit) {
    Column {
        SectionTitle(title)
        LazyRow(contentPadding = PaddingValues(horizontal = PageSide), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

private fun LazyListScope.songs(tracks: List<Track>, player: PlayerConnection) = itemsIndexed(tracks) { i, track ->
    Tile(track.title, track.artist, onClick = { player.play(tracks, i) }) { Artwork(track.artwork, size = TileSize, radius = 20.dp) }
}

@Composable
private fun Tile(title: String, body: String, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Column(Modifier.width(TileSize).clip(rounded(20.dp).copy(bottomStart = CornerSize(4.dp), bottomEnd = CornerSize(4.dp))).clickable(role = Role.Button, onClick = onClick)) {
        cover()
        Text(title, Modifier.padding(top = 8.dp), color = SigilColors.bone, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(body, color = SigilColors.fog, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FavoritesTile(songs: Int, onClick: () -> Unit) = Tile("Favorites", songCount(songs), onClick) {
    Box(
        Modifier.size(TileSize).clip(rounded(20.dp))
            .background(Brush.linearGradient(0f to Color(0xFF6D6680), 0.48f to Color(0xFF4C5F86), 1f to Color(0xFF2F74A8))),
        Alignment.Center,
    ) { Icon(Glyphs.Heart, null, Modifier.size(46.dp), tint = Color.White) }
}

/** "1 song", "12 songs". */
fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"
