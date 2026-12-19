package com.creatz.music

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private val Ink = Color(0xFF101013)
private val Panel = Color(0xFF1C1C22)
private val Muted = Color(0xFF9B9BA5)
private val Accent = Color(0xFFCA7899)

data class Track(val title: String, val audio: String = "")
data class Album(val title: String, val genre: String, val concept: String, val tracks: List<Track> = emptyList())

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CreatzApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatzApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("creatz_local", 0) }
    fun loadAlbums(): List<Album> = runCatching {
        val array = JSONArray(prefs.getString("albums", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val ts = o.optJSONArray("tracks") ?: JSONArray()
            Album(o.optString("title"), o.optString("genre"), o.optString("concept"),
                (0 until ts.length()).map { j ->
                    val t = ts.getJSONObject(j); Track(t.optString("title"), t.optString("audio"))
                })
        }
    }.getOrDefault(emptyList())
    var albums by remember { mutableStateOf(loadAlbums()) }
    var tab by remember { mutableStateOf(0) }
    var showCreate by remember { mutableStateOf(false) }
    var selectedAlbum by remember { mutableIntStateOf(-1) }
    var newTitle by remember { mutableStateOf("") }
    var newGenre by remember { mutableStateOf("Alternative R&B") }
    var newConcept by remember { mutableStateOf("") }
    var newTrack by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf<String?>(null) }

    fun persist() {
        val array = JSONArray()
        albums.forEach { a ->
            val o = JSONObject().put("title", a.title).put("genre", a.genre).put("concept", a.concept)
            val ts = JSONArray()
            a.tracks.forEach { t -> ts.put(JSONObject().put("title", t.title).put("audio", t.audio)) }
            o.put("tracks", ts); array.put(o)
        }
        prefs.edit().putString("albums", array.toString()).apply()
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && selectedAlbum in albums.indices) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val current = albums[selectedAlbum]
            if (current.tracks.isNotEmpty()) {
                val updated = current.copy(tracks = current.tracks.dropLast(1) + current.tracks.last().copy(audio = uri.toString()))
                albums = albums.toMutableList().also { it[selectedAlbum] = updated }; persist()
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Accent, onBackground = Color.White,
        onSurface = Color.White, secondary = Muted
    )) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Panel, tonalElevation = 0.dp) {
                    listOf("Home", "Albums", "Demos", "Library").forEachIndexed { index, label ->
                        val icon = when(index) { 0 -> Icons.Default.Home; 1 -> Icons.Default.Album; 2 -> Icons.Default.AudioFile; else -> Icons.Default.LibraryMusic }
                        NavigationBarItem(
                            selected = tab == index, onClick = { tab = index; selectedAlbum = -1 },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) }, colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Accent, selectedTextColor = Accent,
                                indicatorColor = Color(0xFF392833), unselectedIconColor = Muted, unselectedTextColor = Muted
                            )
                        )
                    }
                }
            },
            floatingActionButton = {
                if (tab == 1 || tab == 0) FloatingActionButton(
                    onClick = { showCreate = true }, containerColor = Accent, contentColor = Color.White
                ) { Icon(Icons.Default.Add, contentDescription = "Create album") }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("CREATZ", style = MaterialTheme.typography.titleMedium, color = Accent, fontWeight = FontWeight.Bold)
                        Text("MUSIC IDEA STUDIO", style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = Muted, modifier = Modifier.size(24.dp))
                }
                when(tab) {
                    0 -> {
                        Text("Your creative space", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Keep every idea moving.", color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                        SectionTitle("Recently worked on")
                        if (albums.isEmpty()) EmptyCard("Your first album starts here", "Create an album to collect concepts, tracks and demos.")
                        else albums.take(4).forEachIndexed { i, a -> AlbumRow(a, i) { selectedAlbum = i; tab = 1 } }
                        Spacer(Modifier.height(24.dp))
                        SectionTitle("Quick capture")
                        EmptyCard("Catch an idea", "Use Albums to start a project and add your first track.")
                    }
                    1 -> {
                        if (selectedAlbum in albums.indices) {
                            val a = albums[selectedAlbum]
                            TextButton(onClick = { selectedAlbum = -1 }) { Text("‹  All albums") }
                            Text(a.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text("${a.genre}  •  ${a.tracks.size} tracks", color = Muted, modifier = Modifier.padding(top = 5.dp, bottom = 12.dp))
                            if (a.concept.isNotBlank()) Text(a.concept, color = Muted, modifier = Modifier.padding(bottom = 20.dp))
                            SectionTitle("Tracklist")
                            a.tracks.forEachIndexed { index, t ->
                                ListItem(headlineContent = { Text("${index + 1}.  ${t.title}") }, supportingContent = { Text(if(t.audio.isBlank()) "No demo attached" else "Demo attached") }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))
                            }
                            OutlinedTextField(newTrack, { newTrack = it }, modifier = Modifier.fillMaxWidth(), label = { Text("New track title") }, singleLine = true)
                            Button(onClick = { if(newTrack.isNotBlank()) { albums = albums.toMutableList().also { it[selectedAlbum] = a.copy(tracks = a.tracks + Track(newTrack.trim())) }; newTrack = ""; persist() } }, modifier = Modifier.padding(top = 10.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add track") }
                        } else {
                            Text("Albums", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text("Your projects, one place.", color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 22.dp))
                            if (albums.isEmpty()) EmptyCard("No albums yet", "Tap + to create your first album.")
                            albums.forEachIndexed { i, a -> AlbumRow(a, i) { selectedAlbum = i } }
                        }
                    }
                    2 -> {
                        Text("Demo library", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Audio ideas attached to your tracks.", color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 22.dp))
                        val demos = albums.flatMapIndexed { ai, a -> a.tracks.mapIndexedNotNull { ti, t -> if(t.audio.isNotBlank()) Triple(ai, ti, t) else null } }
                        if(demos.isEmpty()) EmptyCard("No demos yet", "Open an album, add a track, then attach an audio file.")
                        demos.forEach { (ai, ti, t) ->
                            ListItem(
                                leadingContent = { Icon(Icons.Default.AudioFile, null, tint = Accent) },
                                headlineContent = { Text(t.title) },
                                supportingContent = { Text(albums[ai].title, color = Muted) },
                                trailingContent = { IconButton(onClick = {
                                    runCatching {
                                        val mp = MediaPlayer(); mp.setDataSource(context, Uri.parse(t.audio)); mp.prepare(); mp.start()
                                        playing = t.title
                                    }
                                }) { Icon(Icons.Default.PlayArrow, "Play", tint = Accent) } },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                    else -> {
                        Text("Your library", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("A home for the details behind the music.", color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 22.dp))
                        SectionTitle("Creative tools")
                        EmptyCard("Lyrics & notes", "Keep writing, stories and production notes together.")
                        EmptyCard("Moodboard", "Collect the visual direction for your next project.")
                        EmptyCard("Archive", "Completed ideas can live here.")
                    }
                }
            }
        }
        if(showCreate) AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(newTitle, { newTitle = it }, label = { Text("Album title") }, singleLine = true)
                    OutlinedTextField(newGenre, { newGenre = it }, label = { Text("Genre") }, singleLine = true)
                    OutlinedTextField(newConcept, { newConcept = it }, label = { Text("Album concept") }, minLines = 2)
                }
            },
            confirmButton = { TextButton(onClick = {
                if(newTitle.isNotBlank()) { albums = albums + Album(newTitle.trim(), newGenre.trim(), newConcept.trim()); persist(); newTitle = ""; newConcept = ""; showCreate = false; tab = 1; selectedAlbum = albums.lastIndex }
            }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
}

@Composable
private fun EmptyCard(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).background(Panel, RoundedCornerShape(18.dp)).padding(18.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun AlbumRow(album: Album, index: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).background(Panel, RoundedCornerShape(18.dp)).clickable { onClick() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(62.dp).background(
            listOf(Color(0xFF55384D), Color(0xFF34445B), Color(0xFF51443A), Color(0xFF3D4055))[index % 4],
            RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(album.title, fontWeight = FontWeight.SemiBold)
            Text("${album.genre}  •  ${album.tracks.size} tracks", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
