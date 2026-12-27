package io.github.rafaelvons.riff

import android.app.Activity
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.data.Appearance
import io.github.rafaelvons.riff.playback.PlayerConnection
import io.github.rafaelvons.riff.ui.AddToPlaylistDialog
import io.github.rafaelvons.riff.ui.AmbientGlow
import io.github.rafaelvons.riff.ui.AppearanceScreen
import io.github.rafaelvons.riff.ui.BottomBars
import io.github.rafaelvons.riff.ui.DownloadMessages
import io.github.rafaelvons.riff.ui.FolderPage
import io.github.rafaelvons.riff.ui.FolderScreen
import io.github.rafaelvons.riff.ui.HomeScreen
import io.github.rafaelvons.riff.ui.LibraryScreen
import io.github.rafaelvons.riff.ui.LocalBottomInset
import io.github.rafaelvons.riff.ui.LocalGlass
import io.github.rafaelvons.riff.ui.Look
import io.github.rafaelvons.riff.ui.NowPlayingScreen
import io.github.rafaelvons.riff.ui.PlaylistScreen
import io.github.rafaelvons.riff.ui.SearchScreen
import io.github.rafaelvons.riff.ui.SettingsScreen
import io.github.rafaelvons.riff.ui.Shelf
import io.github.rafaelvons.riff.ui.ShelfScreen
import io.github.rafaelvons.riff.ui.SigilScreen
import io.github.rafaelvons.riff.ui.SigilTheme
import io.github.rafaelvons.riff.ui.Tab
import io.github.rafaelvons.riff.ui.ToastPill
import io.github.rafaelvons.riff.ui.Ui
import io.github.rafaelvons.riff.ui.behindGlass
import io.github.rafaelvons.riff.ui.buildLook
import io.github.rafaelvons.riff.ui.rememberCoverColors
import io.github.rafaelvons.riff.ui.rememberGlassBackdrop
import java.io.File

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

    override fun onStart() {
        super.onStart()
        player.visible = true
    }

    override fun onStop() {
        player.visible = false
        super.onStop()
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
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var shelf by rememberSaveable { mutableStateOf<Shelf?>(null) }
    var folder by rememberSaveable { mutableStateOf<FolderPage?>(null) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(!settings.ready) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    val nowPlaying = showNowPlaying && player.current != null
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

    // status bar icons follow light / dark
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
    }

    // What's open: a playlist (by its id), a folder or shelf of the library, or a tab.
    val page: Any = Ui.openPlaylist ?: folder.takeIf { tab == Tab.LIBRARY } ?: shelf.takeIf { tab == Tab.LIBRARY } ?: tab
    val keep = rememberSaveableStateHolder()
    fun closePage() {
        if (page is String) Ui.openPlaylist = null else if (page is FolderPage) folder = null else shelf = null
        keep.removeState(page) // it opens at its top again
    }
    BackHandler(enabled = page !is Tab) { closePage() }
    BackHandler(enabled = nowPlaying) { showNowPlaying = false }

    val density = LocalDensity.current
    // "Interface size" makes things smaller, but never harder to tap.
    val touch = 48.dp / a.uiScale.coerceAtMost(1f)
    val scaled = Density(density.density * a.uiScale, density.fontScale * a.fontScale)

    CompositionLocalProvider(LocalDensity provides scaled, LocalMinimumInteractiveComponentSize provides touch) {
        SigilTheme(look, scheme) {
            DownloadMessages()
            val glass = rememberGlassBackdrop(settings.glass && !a.performance)
            val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    // What covers this does so for TalkBack too.
                    modifier = if (nowPlaying || showSettings || showAppearance) Modifier.clearAndSetSemantics {} else Modifier,
                    containerColor = Color.Transparent,
                    snackbarHost = { if (!nowPlaying) ToastPill() },
                    bottomBar = {
                        CompositionLocalProvider(LocalGlass provides glass) {
                            BottomBars(
                                player, tab,
                                Modifier.windowInsetsPadding(sides).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                                onOpen = { showNowPlaying = true },
                            ) { chosen ->
                                when {
                                    chosen != tab -> { Ui.openPlaylist = null; tab = chosen }
                                    page !is Tab -> closePage()
                                    else -> Ui.backToTop.tryEmit(Unit)
                                }
                            }
                        }
                    },
                ) { padding ->
                    // Everything goes on below the bars.
                    val below = padding.calculateBottomPadding()
                    Box(Modifier.fillMaxSize().behindGlass(glass)) {
                        Backdrop(a, look, player.current?.artwork)
                        CompositionLocalProvider(LocalBottomInset provides below) {
                            Crossfade(page, Modifier.windowInsetsPadding(sides), tween(180), label = "page") { shown ->
                                // Keeps scroll positions, and what was typed, of the pages you're not on.
                                keep.SaveableStateProvider(shown) {
                                    when (shown) {
                                        is String -> PlaylistScreen(shown, player, onBack = ::closePage)
                                        is Shelf -> ShelfScreen(shown, player, openFolder = { folder = it }, onBack = ::closePage)
                                        is FolderPage -> FolderScreen(shown, player, onBack = ::closePage)
                                        Tab.HOME -> HomeScreen(
                                            player,
                                            openFavorites = { tab = Tab.LIBRARY; folder = null; shelf = Shelf.FAVORITES },
                                            openSearch = { tab = Tab.SEARCH },
                                            openSettings = { showSettings = true },
                                        )
                                        Tab.SEARCH -> SearchScreen(player)
                                        Tab.LIBRARY -> LibraryScreen(player) { shelf = it }
                                        else -> SigilScreen(player, openAppearance = { showAppearance = true }, openSettings = { showSettings = true })
                                    }
                                }
                            }
                        }
                        // Pages fade out behind the bars.
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(below + 40.dp)
                                .background(Brush.verticalGradient(0f to look.base.copy(alpha = 0f), 0.6f to look.base.copy(alpha = 0.78f), 1f to look.base))
                        )
                    }
                }

                AnimatedVisibility(visible = nowPlaying, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                    NowPlayingScreen(player) { showNowPlaying = false }
                }
                if (nowPlaying) ToastPill(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 52.dp)) // over the cover, not the buttons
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
    if (look.glow > 0.01f && look.base != Color.Black) AmbientGlow(look.accent, strength = 0.34f * look.glow)
}
