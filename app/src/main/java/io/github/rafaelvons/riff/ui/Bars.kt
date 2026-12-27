package io.github.rafaelvons.riff.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.playback.PlayerConnection

/** The mini player above the tabs, or beside them where there's room. */
@Composable
fun BottomBars(player: PlayerConnection, tab: Tab, modifier: Modifier = Modifier, onOpen: () -> Unit, onTab: (Tab) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth(), Alignment.Center) {
        if (maxWidth < 600.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniPlayer(player, Modifier.fillMaxWidth(), onOpen)
            Tabs(tab, Modifier.fillMaxWidth(), onTab)
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            MiniPlayer(player, Modifier.weight(1f, fill = false).fillMaxWidth(), onOpen)
            Tabs(tab, Modifier.width(300.dp), onTab)
        }
    }
}

@Composable
fun MiniPlayer(player: PlayerConnection, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Announce(player.error)
    val track = player.current ?: return
    val text = SigilColors.onGlass
    val accent = SigilColors.glassAccent
    Row(
        modifier
            .glass(rounded(20.dp))
            .drawWithContent {
                drawContent()
                val thick = 2.dp.toPx()
                drawRect(accent, Offset(0f, size.height - thick), Size(size.width * player.progress, thick))
            }
            .clickable(onClickLabel = "Open Now Playing", onClick = onOpen)
            .heightIn(min = 60.dp)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(track.artwork, Modifier.size(66.dp, 60.dp).fadeAlong(Brush.horizontalGradient(0.62f to Color.Black, 1f to Color.Transparent)))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(track.title, color = text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(player.error ?: track.artist, color = text.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val loading = player.isLoading && !player.isPlaying
        RoundButton(
            if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (loading) "Loading" else if (player.isPlaying) "Pause" else "Play",
            iconSize = 25.dp, color = Color.Transparent, tint = text, busy = loading,
        ) { player.toggle() }
        RoundButton(Glyphs.Next, "Next", iconSize = 27.dp, color = Color.Transparent, tint = text) { player.next() }
    }
}

/** The last tab shows the logo instead of an icon. */
enum class Tab(val label: String, val icon: ImageVector?, val filled: ImageVector?) {
    HOME("Home", Glyphs.Home, Glyphs.HomeOn),
    SEARCH("Search", Glyphs.Search, Glyphs.SearchOn),
    LIBRARY("Library", Glyphs.Library, Glyphs.LibraryOn),
    SIGIL("Sigil", null, null),
}

/** The pages of the app. The mark behind the open one slides along. */
@Composable
private fun Tabs(selected: Tab, modifier: Modifier = Modifier, onSelect: (Tab) -> Unit) {
    val at by animateFloatAsState(selected.ordinal.toFloat(), spring(dampingRatio = 0.8f, stiffness = 500f), label = "tab")
    val ink = SigilColors.onGlass
    val round = LocalLook.current.corners.coerceAtMost(1f)
    Row(
        modifier.height(62.dp).glass(pill()).padding(5.dp).selectableGroup().drawBehind {
            val width = size.width / Tab.entries.size
            val x = (if (layoutDirection == LayoutDirection.Ltr) at else Tab.entries.lastIndex - at) * width
            drawRoundRect(ink.copy(alpha = 0.15f), Offset(x, 0f), Size(width, size.height), CornerRadius(size.height / 2 * round))
        },
    ) {
        Tab.entries.forEach { tab ->
            val on = tab == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(pill()).selectable(on, role = Role.Tab) { onSelect(tab) }.semantics { contentDescription = tab.label },
                Alignment.Center,
            ) {
                val icon = if (on) tab.filled else tab.icon
                Icon(
                    if (icon != null) rememberVectorPainter(icon) else painterResource(R.drawable.sigil), null,
                    Modifier.size(if (icon != null) 25.dp else 34.dp), tint = if (on) ink else ink.copy(alpha = 0.86f),
                )
            }
        }
    }
}
