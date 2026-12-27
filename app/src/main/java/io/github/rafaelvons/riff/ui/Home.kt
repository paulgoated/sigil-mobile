package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlinx.coroutines.flow.map

private val TileSize: Dp @Composable get() = if (LocalLook.current.glass) 160.dp else 124.dp

@Composable
fun HomeScreen(player: PlayerConnection, openFavorites: () -> Unit, openSearch: () -> Unit, openSettings: () -> Unit, openSigil: () -> Unit) {
    val app = SigilApp.instance
    val history by app.library.history.collectAsState()
    val favorites by app.library.favorites.collectAsState()
    val playlists by app.library.playlists.collectAsState()
    val wave by app.library.wave.collectAsState()
    val downloaded by app.downloads.tracks.collectAsState()
    val glass = LocalLook.current.glass

    LaunchedEffect(app.settings.ready) { if (app.settings.ready) app.wave.refresh() }

    Page(
        "Home",
        buttons = if (!glass) null else ({ LogoButton(openSigil) }),
        head = if (glass) null else ({
            Icon(painterResource(R.drawable.sigil), "Sigil", Modifier.padding(start = PageSide - 6.dp, top = 6.dp).size(40.dp), tint = SigilColors.bone)
        }),
    ) {
        item { WaveCard(wave, player, openSearch, openSettings) }
        if (history.isNotEmpty() || favorites.isNotEmpty()) item {
            Tiles("Jump back in") {
                item { FavoritesTile(favorites.size, openFavorites) }
                songs(history.take(12), player)
            }
        }
        if (wave.isNotEmpty()) {
            item { SectionTitle("For you") }
            itemsIndexed(wave.take(6)) { i, track -> TrackRow(track, player) { player.play(wave, i) } }
        }
        if (playlists.isNotEmpty()) item {
            Tiles("Your playlists") {
                items(playlists, key = { it.id }) { p ->
                    Tile(p.name, songCount(p.tracks.size), onClick = { Ui.openPlaylist = p.id }) { PlaylistCover(p, Modifier.size(TileSize), 12.dp) }
                }
            }
        }
        if (downloaded.isNotEmpty()) item { Tiles("Downloaded") { songs(downloaded.take(12), player) } }
    }
}

@Composable
private fun LogoButton(onClick: () -> Unit) = Box(
    Modifier.clickable(interactionSource = null, indication = Squeeze, onClickLabel = "Open Sigil", role = Role.Button, onClick = onClick).size(44.dp).glass(pill()), Alignment.Center,
) { Icon(painterResource(R.drawable.sigil), "Sigil and its settings", Modifier.size(34.dp), tint = SigilColors.onGlass) }

/** How high each cover on the card stands, like the bars of an equalizer. */
private val strips = listOf(0.36f, 0.55f, 0.78f, 0.94f, 0.66f, 1f, 0.8f, 0.58f, 0.4f)

/** My Wave, the mix Sigil makes: the first thing you see, with the covers that are in it. */
@Composable
private fun WaveCard(wave: List<Track>, player: PlayerConnection, openSearch: () -> Unit, openSettings: () -> Unit) {
    val app = SigilApp.instance
    val loading by app.wave.loading.collectAsState()
    val error by app.wave.error.collectAsState()
    val ready = app.settings.ready
    val look = LocalLook.current
    val covers = rememberCovers(wave, strips.size)
    val tone = rememberTone(covers.getOrNull(covers.size / 2))
    val shape = rounded(if (look.glass) 24.dp else 14.dp)
    // The glass look's card has the covers' color, and is dark in light looks too.
    val paper = remember(tone, look) {
        if (look.glass) Brush.verticalGradient(listOf(tone.at(0.065f), tone.at(0.02f))) else Brush.verticalGradient(listOf(look.card, look.card))
    }
    val ink = if (look.glass) Color.White else look.bone
    val quiet = if (look.glass) Color.White.copy(alpha = 0.82f) else look.fog
    Column(Modifier.padding(horizontal = CardSide).padding(top = 8.dp).fillMaxWidth().clip(shape).background(paper).then(if (look.glass) Modifier else Modifier.border(1.dp, look.line, shape)).padding(16.dp)) {
        Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).widthIn(max = 420.dp).fillMaxWidth().height(if (look.glass) 188.dp else 118.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            strips.forEachIndexed { i, high ->
                val strip = Modifier.fillMaxHeight(high).width(28.dp).clip(if (look.glass) pill() else rounded(5.dp))
                if (covers.isEmpty()) Box(strip.background(ink.copy(alpha = 0.1f + 0.12f * high))) else CoverImage(covers[i % covers.size], strip)
            }
        }
        if (ready) Text("Made for you", Modifier.padding(top = 18.dp), color = quiet, fontSize = 14.sp, fontWeight = FontWeight.Normal)
        Title(if (ready) "My Wave" else "Connect your server", 30, Modifier.padding(top = if (ready) 0.dp else 18.dp), color = ink)
        Text(
            when {
                !ready -> "The cloud server is switched on but not filled in. Add its address and token, or turn it off to play straight from this phone."
                wave.isNotEmpty() -> wave.map { it.artist }.distinct().take(3).joinToString(", ") + " and more"
                loading -> "Mixing songs from what you've been playing…"
                else -> error ?: "Play a few songs and Sigil builds a mix around them."
            },
            Modifier.padding(top = 3.dp), color = quiet, fontSize = 14.sp, fontWeight = FontWeight.Normal, maxLines = 4, overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(top = 16.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val white = if (look.glass) Color.White else null
            val black = if (look.glass) Color(0xFF111113) else null
            val soft = if (look.glass) Color.White.copy(alpha = 0.16f) else null
            when {
                !ready -> Pill("Open settings", main = true, color = white, ink = black, onClick = openSettings)
                wave.isNotEmpty() -> {
                    Pill("Play", Modifier.weight(1f), icon = Glyphs.Play, main = true, label = "Play My Wave", color = white, ink = black) { player.play(wave) }
                    RoundButton(Glyphs.Shuffle, "Shuffle My Wave", color = soft ?: look.raise, tint = ink) { player.play(wave.shuffled()) }
                    if (loading) RoundButton(Glyphs.Refresh, "Making a new mix", color = soft ?: look.raise, tint = ink, busy = true, enabled = false) {}
                    else Pill("New mix", icon = Glyphs.Refresh, color = soft, ink = ink) { app.wave.refresh(force = true) }
                }
                loading -> RoundButton(Glyphs.Refresh, "Making a mix", color = soft ?: look.raise, tint = ink, busy = true, enabled = false) {}
                error != null -> Pill("Try again", icon = Glyphs.Refresh, main = true, color = white, ink = black) { app.wave.refresh(force = true) }
                else -> Pill("Find a song", icon = Glyphs.Search, main = true, color = white, ink = black, onClick = openSearch)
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
    Tile(track.title, track.artist, onClick = { player.play(tracks, i) }) { Artwork(track.artwork, size = TileSize, radius = 12.dp) }
}

@Composable
private fun Tile(title: String, body: String, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Column(Modifier.width(TileSize).clickable(interactionSource = null, indication = Squeeze, role = Role.Button, onClick = onClick)) {
        cover()
        Text(title, Modifier.padding(top = 8.dp), color = SigilColors.bone, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(body, color = SigilColors.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FavoritesTile(songs: Int, onClick: () -> Unit) = Tile("Favorites", songCount(songs), onClick) {
    Box(Modifier.size(TileSize).background(LocalLook.current.soft, rounded(12.dp)), Alignment.Center) {
        Icon(Glyphs.HeartOn, null, Modifier.size(TileSize * 0.27f), tint = LocalAccent.current)
    }
}

/** "1 song", "12 songs". */
fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"
