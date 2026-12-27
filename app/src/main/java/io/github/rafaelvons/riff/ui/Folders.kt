package io.github.rafaelvons.riff.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.rafaelvons.riff.data.LocalMusic
import io.github.rafaelvons.riff.data.MusicFolder
import io.github.rafaelvons.riff.data.MusicFolders
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The page of a folder: its path, and whether it's one that was added, with the folders in it. */
data class FolderPage(val path: String, val added: Boolean) : java.io.Serializable

/** The music on this phone, as one list or by folder. */
@Composable
internal fun PhoneSongs(player: PlayerConnection, openFolder: (FolderPage) -> Unit, onBack: () -> Unit) {
    val phone = rememberPhoneMusic()
    var byFolder by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val title = Shelf.PHONE.label
    val songs = phone.songs
    val add = @Composable { BarButton(Glyphs.Plus, "Add a folder", onClick = phone.addFolder) }
    if (!phone.readable || songs == null) return Page(title, onBack, { add() }) {
        item {
            if (phone.readable) Box(Modifier.fillParentMaxHeight(0.6f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = LocalAccent.current) }
            else EmptyState("Music on this phone", "Let Sigil read your music files to play them here, offline. Or choose just one folder.", Modifier.fillParentMaxHeight(0.6f)) {
                Pill("Allow access", Modifier.padding(top = 14.dp), main = true, onClick = phone.ask)
                Pill("Choose a folder", Modifier.padding(top = 8.dp), icon = Glyphs.Folder, onClick = phone.addFolder)
            }
        }
    }
    val switch: LazyListScope.() -> Unit = {
        item {
            PillSwitch(listOf(false, true), byFolder, { if (it) "Folders" else "Songs" }, Modifier.padding(start = PageSide, end = PageSide, top = 10.dp, bottom = 6.dp).fillMaxWidth()) { byFolder = it }
        }
    }
    if (byFolder) return Page(title, onBack, { add() }) {
        switch()
        if (songs.folders.isEmpty()) item { EmptyState("No folders with music", "Use + to choose a folder yourself.", Modifier.fillParentMaxHeight(0.6f)) }
        items(songs.folders, key = { "${it.added}-${it.path}" }) { folder ->
            FolderRow(folder, player) { openFolder(FolderPage(folder.path, folder.added)) }
        }
        if (!phone.allowed) item {
            Pill("Show all music on this phone", Modifier.padding(horizontal = PageSide, vertical = 14.dp), onClick = phone.ask)
        }
    }
    val all = songs.tracks
    val formats = remember(all) { all.groupingBy { it.format ?: "Audio" }.eachCount().entries.sortedByDescending { it.value } }
    val format = chosen?.takeIf { c -> formats.any { it.key == c } } // its last song may be gone by now
    val shown = remember(all, format) { if (format == null) all else all.filter { (it.format ?: "Audio") == format } }
    Songs(
        title, shown, player, onBack, "No music files found", "Songs saved on the phone (MP3, M4A, FLAC…) show up here. Use + if they're in a folder Android doesn't list.",
        note = songCount(shown.size) + if (format != null) " in $format" else " on this phone", button = add,
    ) {
        switch()
        if (formats.size > 1) item {
            LazyRow(Modifier.selectableGroup().padding(top = 4.dp), contentPadding = PaddingValues(horizontal = PageSide), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ChoiceChip("All formats", format == null) { chosen = null } }
                items(formats) { (name, songs) -> ChoiceChip("$name · $songs", name == format) { chosen = name } }
            }
        }
    }
}

@Composable
private fun FolderRow(folder: MusicFolder, player: PlayerConnection, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (LocalLook.current.glass) Modifier.lineBelow(PageSide + 60.dp) else Modifier).clickable(onClick = open)
            .padding(start = PageSide, end = PageSide - 10.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).background(if (folder.added) LocalLook.current.soft else SigilColors.button, rounded(8.dp)), Alignment.Center) {
            Icon(Glyphs.Folder, null, Modifier.size(24.dp), tint = if (folder.added) LocalAccent.current else SigilColors.fog)
        }
        Column(Modifier.weight(1f)) {
            Text(folder.name, color = SigilColors.bone, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(songCount(folder.tracks.size), if (folder.added) "Added by you" else folder.parent).filter { it.isNotEmpty() }.joinToString(" · "),
                color = SigilColors.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (folder.tracks.isNotEmpty()) RoundButton(Glyphs.Play, "Play ${folder.name}", iconSize = 18.dp, color = Color.Transparent) { player.play(folder.tracks) }
    }
}

@Composable
fun FolderScreen(page: FolderPage, player: PlayerConnection, onBack: () -> Unit) {
    val phone = rememberPhoneMusic()
    val context = LocalContext.current
    val found = phone.songs?.folders?.firstOrNull { it.path == page.path && it.added == page.added }
    val folder = found ?: MusicFolder(page.path, emptyList(), page.added)
    if (phone.songs == null) return Page(folder.name, onBack) {
        item { Box(Modifier.fillParentMaxHeight(0.6f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = LocalAccent.current) } }
    }
    Songs(
        folder.name, folder.tracks, player, onBack, "No music in this folder", "Songs you put in it show up here.",
        note = listOf(songCount(folder.tracks.size), folder.parent).filter { it.isNotEmpty() }.joinToString(" · "),
        button = {
            if (page.added) Pill("Remove", label = "Remove this folder from Sigil") {
                MusicFolders(context).remove(page.path)
                phone.refresh()
                Ui.say("Sigil doesn't read “${folder.name}” anymore. The files are still there.")
                onBack()
            }
        },
    )
}

/** [allowed] to read all music; [readable] also with only a folder that was added. */
internal class PhoneMusic(
    val allowed: Boolean, val readable: Boolean, val songs: LocalMusic.Songs?,
    val ask: () -> Unit, val addFolder: () -> Unit, val refresh: () -> Unit,
)

/** The music files on this phone, once Sigil may read them. */
@Composable
internal fun rememberPhoneMusic(): PhoneMusic {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    var folders by remember { mutableStateOf(MusicFolders(context).any) }
    val refresh = {
        folders = MusicFolders(context).any
        LocalMusic.refresh(context, allowed)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            if (runCatching { MusicFolders(context).add(tree) }.isFailure) Ui.say("Sigil can't read that folder.")
            refresh()
        }
    }
    LaunchedEffect(allowed) { refresh() }
    val songs by LocalMusic.songs.collectAsState()
    return PhoneMusic(
        allowed, allowed || folders, songs,
        ask = { ask.launch(permission) },
        addFolder = { try { pick.launch(null) } catch (e: ActivityNotFoundException) { Ui.say("This phone has no folder picker.") } },
        refresh = refresh,
    )
}
