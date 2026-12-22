package io.github.rafaelvons.riff

import io.github.rafaelvons.riff.ui.rememberGlassBackdrop
import io.github.rafaelvons.riff.ui.behindGlass
import io.github.rafaelvons.riff.ui.LocalBottomInset
import io.github.rafaelvons.riff.ui.LocalGlass
import io.github.rafaelvons.riff.ui.GlassTabs
import io.github.rafaelvons.riff.ui.GlassTab
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import android.os.Bundle
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import java.io.File
import io.github.rafaelvons.riff.ui.rememberCoverColors
import io.github.rafaelvons.riff.ui.buildLook
import io.github.rafaelvons.riff.ui.Look
import io.github.rafaelvons.riff.ui.LocalLook
import io.github.rafaelvons.riff.ui.AppearanceScreen
import io.github.rafaelvons.riff.data.Appearance
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.blur
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.MaterialTheme
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.playback.PlayerConnection
import io.github.rafaelvons.riff.ui.AddToPlaylistDialog
import io.github.rafaelvons.riff.ui.AmbientGlow
import io.github.rafaelvons.riff.ui.DownloadMessages
import io.github.rafaelvons.riff.ui.PlaylistScreen
import io.github.rafaelvons.riff.ui.ToastPill
import io.github.rafaelvons.riff.ui.Ui
import io.github.rafaelvons.riff.ui.HomeScreen
import io.github.rafaelvons.riff.ui.LibraryScreen
import io.github.rafaelvons.riff.ui.LocalAccent
import io.github.rafaelvons.riff.ui.MiniPlayer
import io.github.rafaelvons.riff.ui.NowPlayingScreen
import io.github.rafaelvons.riff.ui.SigilColors
import io.github.rafaelvons.riff.ui.SearchScreen
import io.github.rafaelvons.riff.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private lateinit var player: PlayerConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        player = PlayerConnection(this)
        setContent { SigilRoot(player) }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

@Composable
private fun SigilRoot(player: PlayerConnection) {
    val app = SigilApp.instance
    val settings = app.settings
    val a = settings.appearance
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(!settings.ready) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    val cover = rememberCoverColors(player.current?.artwork)
    val isDark = when (a.mode) {
        "light" -> false
        "auto" -> cover.luminance < 0.55f
        else -> true
    }
    val system = if (Build.VERSION.SDK_INT >= 31) {
        val s = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        s.primary
    } else null
    val (look, scheme) = remember(a, isDark, cover.accent, system) { buildLook(a, isDark, cover.accent, system) }
    // Now Playing sits on the cover, so that decides whether it's light or dark.
    val coverIsDark = cover.luminance < 0.55f
    val (coverLook, coverScheme) = remember(a, cover.accent, system, isDark, coverIsDark) {
        if (isDark == coverIsDark) look to scheme else buildLook(a, coverIsDark, cover.accent, system)
    }
    val accent = look.accent

    // status bar icons follow light / dark
    val view = LocalView.current
    val darkBehindBars = if (showNowPlaying && player.current != null) coverIsDark else isDark
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkBehindBars
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkBehindBars
    }

    BackHandler(enabled = showNowPlaying) { showNowPlaying = false }
    BackHandler(enabled = !showNowPlaying && Ui.openPlaylist != null) { Ui.openPlaylist = null }

    val density = LocalDensity.current
    // "Interface size" makes things smaller, but never harder to tap.
    val touch = 48.dp / a.uiScale.coerceAtMost(1f)
    val scaled = Density(density.density * a.uiScale, density.fontScale * a.fontScale)

    CompositionLocalProvider(LocalLook provides look, LocalAccent provides accent, LocalDensity provides scaled, LocalMinimumInteractiveComponentSize provides touch) {
        MaterialTheme(colorScheme = scheme) {
            DownloadMessages()
            val glass = rememberGlassBackdrop(settings.glass && !a.performance)
            val keep = rememberSaveableStateHolder()
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    // Now Playing covers this, also for TalkBack.
                    modifier = if (showNowPlaying && player.current != null) Modifier.clearAndSetSemantics {} else Modifier,
                    containerColor = Color.Transparent,
                    bottomBar = {
                        val tabs = listOf(GlassTab("Home", Icons.Rounded.Home), GlassTab("Search", Icons.Rounded.Search), GlassTab("Library", Icons.Rounded.LibraryMusic))
                        CompositionLocalProvider(LocalGlass provides glass) {
                            Column {
                                ToastPill()
                                MiniPlayer(player) { showNowPlaying = true }
                                if (glass != null) GlassTabs(
                                    tabs, if (Ui.openPlaylist == null) tab else -1,
                                    Modifier.navigationBarsPadding().padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp),
                                ) { tab = it; Ui.openPlaylist = null }
                                else NavigationBar(containerColor = look.base.copy(alpha = look.panel)) {
                                    tabs.forEachIndexed { i, (label, icon) ->
                                        NavigationBarItem(
                                            selected = tab == i && Ui.openPlaylist == null,
                                            onClick = { tab = i; Ui.openPlaylist = null },
                                            icon = { Icon(icon!!, label) },
                                            label = { Text(label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = look.onAccent,
                                                selectedTextColor = SigilColors.bone,
                                                indicatorColor = accent,
                                                unselectedIconColor = SigilColors.fog,
                                                unselectedTextColor = SigilColors.fog,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) { padding ->
                    // With glass, everything goes on below the bars.
                    val below = padding.calculateBottomPadding()
                    Box(Modifier.fillMaxSize().behindGlass(glass)) {
                        Backdrop(a, look, player.current?.artwork)
                        val sides = LocalLayoutDirection.current
                        CompositionLocalProvider(LocalBottomInset provides if (glass != null) below else 0.dp) {
                            Box(
                                Modifier.padding(
                                    padding.calculateStartPadding(sides), 0.dp, padding.calculateEndPadding(sides), // the screens leave room for the status bar themselves
                                    if (glass != null) 0.dp else below,
                                )
                            ) {
                                // Keeps filters and scroll positions of the tabs you're not on.
                                keep.SaveableStateProvider(tab) {
                                    when (tab) {
                                        0 -> HomeScreen(player, openAppearance = { showAppearance = true }) { showSettings = true }
                                        1 -> SearchScreen(player)
                                        else -> LibraryScreen(player)
                                    }
                                }
                                val open = Ui.openPlaylist
                                AnimatedVisibility(visible = open != null, enter = fadeIn(), exit = fadeOut()) {
                                    if (open != null) PlaylistScreen(open, player) { Ui.openPlaylist = null }
                                }
                            }
                        }
                        // Lists fade out before the system's own buttons.
                        if (glass != null) Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .background(Brush.verticalGradient(0f to look.base.copy(alpha = 0f), 0.4f to look.base.copy(alpha = 0.9f), 1f to look.base))
                                .navigationBarsPadding().height(16.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showNowPlaying && player.current != null,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                ) {
                    CompositionLocalProvider(LocalLook provides coverLook, LocalAccent provides coverLook.accent) {
                        MaterialTheme(colorScheme = coverScheme) {
                            NowPlayingScreen(player) { showNowPlaying = false }
                        }
                    }
                }
            }
            if (showSettings) SettingsScreen(openAppearance = { showAppearance = true }) { showSettings = false }
            if (showAppearance) AppearanceScreen { showAppearance = false }
            Ui.addToPlaylist?.let { t -> AddToPlaylistDialog(t) { Ui.addToPlaylist = null } }
        }
    }
}

/** Background: the cover-colored glow, the blurred cover, or your own picture. */
@Composable
private fun Backdrop(a: Appearance, look: Look, artwork: String?) {
    Box(Modifier.fillMaxSize().background(look.base))
    if (a.coverBackground && artwork != null) {
        AsyncImage(
            model = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = a.coverBrightness,
            modifier = Modifier.fillMaxSize().then(if (look.performance) Modifier else Modifier.blur(40.dp)),
        )
    }
    val bg = a.bgImage
    if (bg != null && File(bg).exists()) {
        AsyncImage(
            model = File(bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = a.bgOpacity,
            modifier = Modifier.fillMaxSize().then(if (a.bgBlur > 0.5f && !look.performance) Modifier.blur(a.bgBlur.dp) else Modifier),
        )
    }
    if (look.glow > 0.01f && !a.amoled) AmbientGlow(look.accent, strength = 0.34f * look.glow, drawBase = false)
}
