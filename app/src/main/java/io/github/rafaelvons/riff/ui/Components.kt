package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection

@Composable
fun TrackRow(track: Track, player: PlayerConnection, removeLabel: String = "Remove from playlist", onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val app = SigilApp.instance
    val library = app.library
    val favorites by library.favorites.collectAsState()
    val downloaded by app.downloads.tracks.collectAsState()
    val progress by app.downloads.progress.collectAsState()
    val isFav = favorites.any { it.key == track.key }
    val isDownloaded = downloaded.any { it.key == track.key }
    val downloading = progress[track.key]
    val isCurrent = player.current?.key == track.key
    var menu by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(rounded(14.dp))
            .background(if (isCurrent) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClickLabel = "Play", onClick = onClick)
            .semantics { if (isCurrent) stateDescription = if (player.isPlaying) "Playing now" else "Paused" }
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(track.artwork, size = 50.dp, radius = 9.dp)
            if (isCurrent) {
                Box(Modifier.size(50.dp).clip(rounded(9.dp)).background(Color.Black.copy(alpha = 0.45f)), Alignment.Center) {
                    Icon(if (player.isPlaying) Icons.Rounded.Equalizer else Icons.Rounded.Pause, null, tint = accent)
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title,
                color = if (isCurrent) accent else SigilColors.bone,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(track.artist, track.format, track.duration?.let(::formatClock)).joinToString("  ·  "),
                color = SigilColors.fog,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            downloading != null -> CircularProgressIndicator(
                progress = { downloading }, modifier = Modifier.size(16.dp).semantics { contentDescription = "Downloading" }, color = accent, strokeWidth = 2.dp, trackColor = SigilColors.line,
            )
            isDownloaded -> Icon(Icons.Rounded.DownloadDone, "Downloaded", tint = SigilColors.fog, modifier = Modifier.size(16.dp))
        }
        if (isFav) Icon(Icons.Rounded.Favorite, "Favorite", tint = accent, modifier = Modifier.padding(start = 6.dp).size(14.dp))
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${track.title}", tint = SigilColors.fog)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Play next") },
                    leadingIcon = { Icon(Icons.Rounded.Subscriptions, null) },
                    onClick = { player.playNext(track); menu = false },
                )
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, null) },
                    onClick = { player.addToQueue(track); menu = false },
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                    onClick = { Ui.addToPlaylist = track; menu = false },
                )
                DropdownMenuItem(
                    text = { Text(if (isFav) "Remove from favorites" else "Add to favorites") },
                    leadingIcon = { Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
                    onClick = { library.toggleFavorite(track); menu = false },
                )
                if (track.isStreaming) DropdownMenuItem(
                    text = {
                        Text(
                            when {
                                downloading != null -> "Cancel download"
                                isDownloaded -> "Remove download"
                                else -> "Download"
                            }
                        )
                    },
                    leadingIcon = { Icon(if (isDownloaded) Icons.Rounded.DeleteOutline else Icons.Rounded.Download, null) },
                    onClick = {
                        when {
                            downloading != null -> app.downloads.cancel(track)
                            isDownloaded -> app.downloads.remove(track)
                            else -> app.downloads.download(track)
                        }
                        menu = false
                    },
                )
                if (onRemove != null) DropdownMenuItem(
                    text = { Text(removeLabel) },
                    leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null) },
                    onClick = { onRemove(); menu = false },
                )
            }
        }
    }
}

@Composable
fun MiniPlayer(player: PlayerConnection, onOpen: () -> Unit) {
    Announce(player.error)
    val track = player.current ?: return
    val accent = LocalAccent.current
    val shape = rounded(22.dp)
    val glass = LocalGlass.current != null
    val text = if (glass) SigilColors.onGlass else SigilColors.bone
    Column(
        Modifier
            .padding(horizontal = 10.dp, vertical = if (glass) 4.dp else 6.dp)
            .fillMaxWidth()
            .then(
                if (glass) Modifier.glass(shape)
                else Modifier.clip(shape).background(
                    Brush.horizontalGradient(
                        listOf(
                            accent.copy(alpha = 0.22f).compositeOver(SigilColors.base).copy(alpha = LocalLook.current.panel),
                            SigilColors.base.copy(alpha = LocalLook.current.panel),
                        )
                    )
                ).border(0.5.dp, SigilColors.line, shape)
            )
            .clickable(onClickLabel = "Open Now Playing", onClick = onOpen)
    ) {
        Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artwork, size = 44.dp, radius = 10.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(track.title, color = text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val error = player.error
                Text(
                    error ?: track.artist,
                    color = if (glass) text else if (error != null) SigilColors.warn else SigilColors.fog,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { player.toggle() }) {
                if (player.isLoading && !player.isPlaying) {
                    CircularProgressIndicator(Modifier.size(22.dp).semantics { contentDescription = "Loading" }, color = text, strokeWidth = 2.dp)
                } else {
                    Icon(
                        if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (player.isPlaying) "Pause" else "Play",
                        tint = text,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            IconButton(onClick = { player.next() }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = text)
            }
        }
        LinearProgressIndicator(
            progress = { player.progress },
            modifier = Modifier.clearAndSetSemantics {}.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 4.dp).height(2.dp),
            color = if (glass) SigilColors.glassAccent else accent,
            trackColor = Color.Transparent,
            drawStopIndicator = {},
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, fontFamily = Serif, fontSize = 30.sp, color = SigilColors.bone, modifier = modifier.semantics { heading() })
}

@Composable
fun PillButton(text: String, icon: @Composable () -> Unit, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val look = LocalLook.current
    // "Highlight buttons": the Play button is filled with the accent
    val solid = look.highlight && text == "Play"
    val fg = if (solid) look.onAccent else accent
    Row(
        modifier
            .clip(rounded(14.dp))
            .background(if (solid) accent else SigilColors.raise)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fg) {
            icon()
        }
        Spacer(Modifier.width(8.dp))
        Text(text, color = fg, fontWeight = FontWeight.SemiBold)
    }
}
