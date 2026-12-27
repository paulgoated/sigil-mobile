package io.github.rafaelvons.riff

import androidx.compose.animation.togetherWith
import android.app.Activity
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Appearance
import io.github.rafaelvons.riff.playback.PlayerConnection
import io.github.rafaelvons.riff.ui.AddToPlaylistDialog
import io.github.rafaelvons.riff.ui.AmbientGlow
import io.github.rafaelvons.riff.ui.AppearanceScreen
import io.github.rafaelvons.riff.ui.Dock
import io.github.rafaelvons.riff.ui.DownloadMessages
import io.github.rafaelvons.riff.ui.FolderPage
import io.github.rafaelvons.riff.ui.FolderScreen
import io.github.rafaelvons.riff.ui.HomeScreen
import io.github.rafaelvons.riff.ui.LibraryScreen
import io.github.rafaelvons.riff.ui.LocalBottomInset
import io.github.rafaelvons.riff.ui.LocalGlass
import io.github.rafaelvons.riff.ui.LocalMorph
import io.github.rafaelvons.riff.ui.LocalOverlays
import io.github.rafaelvons.riff.ui.Look
import io.github.rafaelvons.riff.ui.Morph
import io.github.rafaelvons.riff.ui.NowPlayingScreen
import io.github.rafaelvons.riff.ui.OverlayHost
import io.github.rafaelvons.riff.ui.Overlays
import io.github.rafaelvons.riff.ui.PlaylistScreen
import io.github.rafaelvons.riff.ui.SearchScreen
import io.github.rafaelvons.riff.ui.SettingsScreen
import io.github.rafaelvons.riff.ui.Shelf
import io.github.rafaelvons.riff.ui.ShelfScreen
import io.github.rafaelvons.riff.ui.SigilScreen
import io.github.rafaelvons.riff.ui.SigilTheme
import io.github.rafaelvons.riff.ui.Smooth
import io.github.rafaelvons.riff.ui.Tab
import io.github.rafaelvons.riff.ui.ToastPill
import io.github.rafaelvons.riff.ui.Ui
import io.github.rafaelvons.riff.ui.along
import io.github.rafaelvons.riff.ui.at
import io.github.rafaelvons.riff.ui.behindGlass
import io.github.rafaelvons.riff.ui.buildLook
import io.github.rafaelvons.riff.ui.dockHeight
import io.github.rafaelvons.riff.ui.glass
import io.github.rafaelvons.riff.ui.glassSupported
import io.github.rafaelvons.riff.ui.rememberCoverColors
import io.github.rafaelvons.riff.ui.rememberDockFold
import io.github.rafaelvons.riff.ui.rememberGlassBackdrop
import io.github.rafaelvons.riff.ui.springy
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
        // The app may be ended any time from now on.
        Thread { SigilApp.instance.library.flush() }.start()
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
    var last by rememberSaveable { mutableStateOf(Tab.HOME) } // the one before Search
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
    val glass = settings.glass && glassSupported && !a.performance
    val (look, scheme) = remember(a, isDark, cover.accent, system, glass) { buildLook(a, isDark, cover.accent, system, glass) }

    // status bar icons follow light / dark
    val view = LocalView.current
    val window = (view.context as? Activity)?.window
    SideEffect {
        if (window == null) return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
    }
    if (glass && window != null) DisposableEffect(window) {
        Smooth.watch(window)
        onDispose { Smooth.leave(window) }
    }

    // What's open: a playlist (by its id), a folder or shelf of the library, or a tab.
    val page: Any = Ui.openPlaylist ?: folder.takeIf { tab == Tab.LIBRARY } ?: shelf.takeIf { tab == Tab.LIBRARY } ?: tab
    val keep = rememberSaveableStateHolder()
    fun closePage() {
        if (page is String) Ui.openPlaylist = null else if (page is FolderPage) folder = null else shelf = null
        keep.removeState(page) // it opens at its top again
    }
    fun go(to: Tab) { if (tab != Tab.SEARCH) last = tab; Ui.openPlaylist = null; tab = to }
    BackHandler(enabled = page !is Tab) { closePage() }

    // Now Playing grows out of the mini player. It's there from the first touch until it's all the way back.
    val scope = rememberCoroutineScope()
    val morph = remember { Morph(scope, nowPlaying) }
    val present by remember { derivedStateOf { morph.taken || morph.at.value > 0f } }
    LaunchedEffect(nowPlaying) {
        if (nowPlaying && morph.at.value == 0f) repeat(2) { withFrameNanos { } } // it's put together before it moves
        morph.go(nowPlaying, morph.toss)
        morph.toss = 0f
    }

    val density = LocalDensity.current
    // "Interface size" makes things smaller, but never harder to tap.
    val touch = 48.dp / a.uiScale.coerceAtMost(1f)
    val scaled = Density(density.density * a.uiScale, density.fontScale * a.fontScale)
    val overlays = remember { Overlays() }

    CompositionLocalProvider(LocalDensity provides scaled, LocalMinimumInteractiveComponentSize provides touch, LocalOverlays provides overlays, LocalMorph provides morph) {
        SigilTheme(look, scheme) {
            DownloadMessages()
            val whole = rememberGlassBackdrop(glass) // what menus and sheets are in front of
            val behind = rememberGlassBackdrop(glass) // what the bars are in front of
            val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            val bars = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().behindGlass(whole) { overlays.any }.then(if (overlays.any) Modifier.clearAndSetSemantics {} else Modifier)) {
                    BoxWithConstraints(
                        // What covers this does so for TalkBack too.
                        (if (nowPlaying || showSettings || showAppearance) Modifier.clearAndSetSemantics {} else Modifier).fillMaxSize().background(Color.Black).stepsBack(morph),
                    ) {
                        val wide = maxWidth >= 600.dp
                        val fold = rememberDockFold(glass && !wide, tab == Tab.SEARCH)
                        LaunchedEffect(page) { fold.set(false) }
                        val dock = dockHeight(glass, player.current != null, wide) + bars.asPaddingValues().calculateBottomPadding()
                        Box(Modifier.fillMaxSize().behindGlass(behind)) {
                            Backdrop(a, look, player.current?.artwork)
                            CompositionLocalProvider(LocalBottomInset provides dock) {
                                AnimatedContent(
                                    page, Modifier.windowInsetsPadding(sides).nestedScroll(fold),
                                    { fadeIn(springy(0.36f, 1f)) + scaleIn(springy(0.36f, 1f), 0.985f) togetherWith fadeOut(springy(0.2f, 1f)) }, label = "page",
                                ) { shown ->
                                    // Keeps scroll positions, and what was typed, of the pages you're not on.
                                    keep.SaveableStateProvider(shown) {
                                        when (shown) {
                                            is String -> PlaylistScreen(shown, player, onAdd = { go(Tab.SEARCH) }, onBack = ::closePage)
                                            is Shelf -> ShelfScreen(shown, player, openFolder = { folder = it }, onBack = ::closePage)
                                            is FolderPage -> FolderScreen(shown, player, onBack = ::closePage)
                                            Tab.HOME -> HomeScreen(
                                                player,
                                                openFavorites = { go(Tab.LIBRARY); folder = null; shelf = Shelf.FAVORITES },
                                                openSearch = { go(Tab.SEARCH) },
                                                openSettings = { showSettings = true },
                                                openSigil = { go(Tab.SIGIL) },
                                            )
                                            Tab.SEARCH -> SearchScreen(player)
                                            Tab.LIBRARY -> LibraryScreen(player) { shelf = it }
                                            else -> SigilScreen(player, openAppearance = { showAppearance = true }, openSettings = { showSettings = true })
                                        }
                                    }
                                }
                            }
                            // Pages get quieter behind the glass bars.
                            if (glass) Box(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(dock + 24.dp)
                                    .background(Brush.verticalGradient(0f to look.base.copy(alpha = 0f), 1f to look.base.copy(alpha = 0.72f))),
                            )
                        }
                        Column(Modifier.align(Alignment.BottomCenter).leaves(morph)) {
                            if (!nowPlaying) ToastPill()
                            CompositionLocalProvider(LocalGlass provides behind) {
                                // On glass the search field is down here, so it stays above the keyboard.
                                val lower = if (glass && tab == Tab.SEARCH) bars.union(WindowInsets.ime.only(WindowInsetsSides.Bottom)) else bars
                                Dock(player, tab, last, fold, wide, Modifier.windowInsetsPadding(sides).windowInsetsPadding(lower), onOpen = { showNowPlaying = true }) { chosen ->
                                    when {
                                        chosen != tab -> go(chosen)
                                        page !is Tab -> closePage()
                                        else -> Ui.backToTop.tryEmit(Unit)
                                    }
                                }
                            }
                        }
                    }

                    if (nowPlaying || present) {
                        BackHandler(enabled = nowPlaying) { showNowPlaying = false }
                        NowPlayingScreen(player) { showNowPlaying = false }
                    }
                    if (nowPlaying) ToastPill(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 52.dp)) // over the cover, not the buttons
                    Slides(showSettings) { SettingsScreen(openAppearance = { showAppearance = true }) { showSettings = false } }
                    Slides(showAppearance) { AppearanceScreen { showAppearance = false } }
                }
                CompositionLocalProvider(LocalGlass provides whole) { OverlayHost(overlays) }
            }
            Ui.addToPlaylist?.let { t -> AddToPlaylistDialog(t) { Ui.addToPlaylist = null } }
        }
    }
}

/** A page over the whole app, which comes in from the side. */
@Composable
private fun Slides(shown: Boolean, content: @Composable () -> Unit) = AnimatedVisibility(
    shown, enter = slideInHorizontally(springy(0.42f, 1f)) { it }, exit = slideOutHorizontally(springy(0.36f, 1f)) { it },
) { content() }

/** The pages step back while Now Playing comes, and aren't drawn at all once it covers them. */
private fun Modifier.stepsBack(morph: Morph): Modifier = this
    .drawWithContent {
        val p = morph.at.value
        if (p >= 1f) return@drawWithContent
        drawContent()
        if (p > 0f) drawRect(Color.Black, alpha = 0.55f * p)
    }
    .graphicsLayer {
        val p = morph.at.value
        if (p <= 0f) return@graphicsLayer
        scaleX = 1f - 0.06f * p
        scaleY = scaleX
        shape = RoundedCornerShape(40.dp * p.coerceIn(0f, 1f))
        clip = true
    }

/** The bars go down out of its way. */
private fun Modifier.leaves(morph: Morph): Modifier = graphicsLayer {
    val p = morph.at.value.coerceIn(0f, 1f)
    alpha = 1f - p.along(0f, 0.4f)
    translationY = 96.dp.toPx() * p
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
