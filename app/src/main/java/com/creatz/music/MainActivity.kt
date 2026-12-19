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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private val bg = Color(0xFF101013)
private val card = Color(0xFF1D1D23)
private val muted = Color(0xFF9B9BA5)
private val accent = Color(0xFFCE82A0)

data class DemoVersion(
    val name: String,
    val uri: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val favorite: Boolean = false
)
data class Song(
    val name: String,
    val demos: List<DemoVersion> = emptyList(),
    val genre: String = "",
    val bpm: String = "",
    val musicalKey: String = "",
    val lyrics: String = "",
    val productionNotes: String = "",
    val status: String = "Idea"
)
data class Project(
    val name: String,
    val genre: String,
    val concept: String,
    val songs: List<Song> = emptyList()
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CREATZ() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CREATZ() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("creatz", 0) }

    fun readProjects(): List<Project> = runCatching {
        val arr = JSONArray(prefs.getString("projects", "[]"))
        (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            val songs = p.optJSONArray("songs") ?: JSONArray()
            Project(
                p.optString("name"),
                p.optString("genre"),
                p.optString("concept"),
                (0 until songs.length()).map { j ->
                    val s = songs.getJSONObject(j)
                    val versions = s.optJSONArray("demos")
                    val demos = if (versions != null) {
                        (0 until versions.length()).map { k ->
                            val d = versions.getJSONObject(k)
                            DemoVersion(
                                name = d.optString("name", "Demo ${k + 1}"),
                                uri = d.optString("uri"),
                                note = d.optString("note"),
                                createdAt = d.optLong("createdAt", 0L),
                                favorite = d.optBoolean("favorite", false)
                            )
                        }.filter { it.uri.isNotBlank() }
                    } else {
                        // Backward compatibility with Build 0.1's single-audio field.
                        val legacy = s.optString("audio")
                        if (legacy.isNotBlank()) listOf(DemoVersion("Original demo", legacy)) else emptyList()
                    }
                    Song(
                        name = s.optString("name"), demos = demos,
                        genre = s.optString("genre"), bpm = s.optString("bpm"),
                        musicalKey = s.optString("musicalKey"), lyrics = s.optString("lyrics"),
                        productionNotes = s.optString("productionNotes"),
                        status = s.optString("status", "Idea")
                    )
                }
            )
        }
    }.getOrDefault(emptyList())

    var projects by remember { mutableStateOf(readProjects()) }
    var page by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var opened by remember { mutableIntStateOf(-1) }
    var selectedTrack by remember { mutableIntStateOf(-1) }
    var showDialog by remember { mutableStateOf(false) }
    var albumName by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Alternative R&B") }
    var concept by remember { mutableStateOf("") }
    var songName by remember { mutableStateOf("") }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingUri by remember { mutableStateOf<String?>(null) }
    var playbackMessage by remember { mutableStateOf<String?>(null) }
    var editingUri by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editNote by remember { mutableStateOf("") }
    var showDemoEditor by remember { mutableStateOf(false) }
    var compareA by remember { mutableStateOf<String?>(null) }
    var compareB by remember { mutableStateOf<String?>(null) }
    var editingTrack by remember { mutableIntStateOf(-1) }
    var trackGenre by remember { mutableStateOf("") }
    var trackBpm by remember { mutableStateOf("") }
    var trackKey by remember { mutableStateOf("") }
    var trackLyrics by remember { mutableStateOf("") }
    var trackProductionNotes by remember { mutableStateOf("") }
    var trackStatus by remember { mutableStateOf("Idea") }
    var showTrackEditor by remember { mutableStateOf(false) }

    fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingUri = null
    }

    fun playDemo(uri: String) {
        if (playingUri == uri) { stopPlayback(); return }
        stopPlayback()
        playbackMessage = null
        val created = runCatching { MediaPlayer.create(ctx, Uri.parse(uri)) }.getOrNull()
        if (created == null) { playbackMessage = "This audio file could not be opened."; return }
        player = created
        playingUri = uri
        created.setOnCompletionListener {
            runCatching { it.release() }
            if (playingUri == uri) { player = null; playingUri = null }
        }
        runCatching { created.start() }.onFailure {
            playbackMessage = "Unable to play this audio file."
            stopPlayback()
        }
    }

    fun updateDemo(uri: String, transform: (DemoVersion) -> DemoVersion) {
        projects = projects.map { project ->
            project.copy(songs = project.songs.map { song ->
                song.copy(demos = song.demos.map { demo -> if (demo.uri == uri) transform(demo) else demo })
            })
        }
        save()
    }

    DisposableEffect(Unit) {
        onDispose { stopPlayback() }
    }

    fun save() {
        val arr = JSONArray()
        projects.forEach { p ->
            val songs = JSONArray()
            p.songs.forEach { s ->
                val demos = JSONArray()
                s.demos.forEach { d ->
                    demos.put(JSONObject()
                        .put("name", d.name)
                        .put("uri", d.uri)
                        .put("note", d.note)
                        .put("createdAt", d.createdAt)
                        .put("favorite", d.favorite))
                }
                songs.put(JSONObject()
                    .put("name", s.name).put("demos", demos)
                    .put("genre", s.genre).put("bpm", s.bpm)
                    .put("musicalKey", s.musicalKey).put("lyrics", s.lyrics)
                    .put("productionNotes", s.productionNotes)
                    .put("status", s.status))
            }
            arr.put(JSONObject()
                .put("name", p.name)
                .put("genre", p.genre)
                .put("concept", p.concept)
                .put("songs", songs))
        }
        prefs.edit().putString("projects", arr.toString()).apply()
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val albumIndex = opened
        val trackIndex = selectedTrack
        if (uri != null && albumIndex in projects.indices &&
            trackIndex in projects[albumIndex].songs.indices) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val project = projects[albumIndex]
            val song = project.songs[trackIndex]
            val nextNumber = song.demos.size + 1
            val demo = DemoVersion(
                name = if (nextNumber == 1) "Original demo" else "Demo $nextNumber",
                uri = uri.toString()
            )
            projects = projects.toMutableList().also { list ->
                list[albumIndex] = project.copy(
                    songs = project.songs.toMutableList().also { songs ->
                        songs[trackIndex] = song.copy(demos = song.demos + demo)
                    }
                )
            }
            save()
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = bg, surface = card, primary = accent,
            onBackground = Color.White, onSurface = Color.White, secondary = muted
        )
    ) {
        Scaffold(
            containerColor = bg,
            bottomBar = {
                NavigationBar(containerColor = card) {
                    listOf("Home", "Albums", "Demos", "Library").forEachIndexed { i, label ->
                        val icon = when (i) {
                            0 -> Icons.Default.Home
                            1 -> Icons.Default.Album
                            2 -> Icons.Default.GraphicEq
                            else -> Icons.Default.LibraryMusic
                        }
                        NavigationBarItem(
                            selected = page == i,
                            onClick = { page = i; opened = -1 },
                            icon = { Icon(icon, label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = accent, selectedTextColor = accent,
                                indicatorColor = Color(0xFF3A2933),
                                unselectedIconColor = muted, unselectedTextColor = muted
                            )
                        )
                    }
                }
            },
            floatingActionButton = {
                if (page == 0 || page == 1) {
                    FloatingActionButton(
                        onClick = { showDialog = true },
                        containerColor = accent
                    ) { Icon(Icons.Default.Add, "New album") }
                }
            }
        ) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("CREATZ", color = accent, fontWeight = FontWeight.Bold)
                        Text("MUSIC IDEA STUDIO", color = muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Icon(Icons.Default.GraphicEq, "Music studio", tint = muted)
                }
                when (page) {
                    0 -> {
                        Text("Your creative space", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Keep every idea moving.", color = muted, modifier = Modifier.padding(top = 6.dp, bottom = 26.dp))
                        Heading("Recently worked on")
                        if (projects.isEmpty()) Placeholder("Your first album starts here", "Create an album to collect concepts, tracks and demos.")
                        projects.take(4).forEachIndexed { i, p -> ProjectRow(p, i) { opened = i; page = 1 } }
                        Spacer(Modifier.height(18.dp))
                        Heading("Quick capture")
                        Placeholder("Catch an idea", "Start a project and add your first track.")
                    }
                    1 -> if (opened in projects.indices) {
                        val p = projects[opened]
                        TextButton(onClick = { opened = -1 }) { Text("‹  All albums") }
                        Text(p.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("${p.genre}  •  ${p.songs.size} tracks", color = muted, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
                        if (p.concept.isNotBlank()) Text(p.concept, color = muted, modifier = Modifier.padding(bottom = 18.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            placeholder = { Text("Search tracks, lyrics, genre or status") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = { if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, "Clear search") } },
                            singleLine = true
                        )
                        Heading("Tracklist")
                        val query = searchQuery.trim()
                        val filteredSongs = p.songs.withIndex().filter { (_, song) ->
                            query.isBlank() || listOf(song.name, song.genre, song.status, song.musicalKey, song.lyrics, song.productionNotes)
                                .any { it.contains(query, ignoreCase = true) }
                        }
                        if (p.songs.isEmpty()) Placeholder("No tracks yet", "Add a track to start collecting demo versions.")
                        else if (filteredSongs.isEmpty()) Placeholder("No matching tracks", "Try another title, lyric, genre or status.")
                        filteredSongs.forEach { (i, s) ->
                            Column(
                                Modifier.fillMaxWidth().padding(bottom = 10.dp)
                                    .background(card, RoundedCornerShape(16.dp)).padding(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${i + 1}.  ${s.name}", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            (if (s.demos.isEmpty()) "No demo versions" else "${s.demos.size} demo version(s)") + "  •  " + s.status,
                                            color = muted, style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    TextButton(onClick = { selectedTrack = i; audioPicker.launch(arrayOf("audio/*")) }) {
                                        Icon(Icons.Default.Add, null)
                                        Text(" Add demo")
                                    }
                                    TextButton(onClick = {
                                        editingTrack = i
                                        trackGenre = s.genre
                                        trackBpm = s.bpm
                                        trackKey = s.musicalKey
                                        trackLyrics = s.lyrics
                                        trackProductionNotes = s.productionNotes
                                        trackStatus = s.status
                                        showTrackEditor = true
                                    }) { Icon(Icons.Default.Edit, null); Text(" Details") }
                                }
                                s.demos.forEachIndexed { versionIndex, d ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.AudioFile, null, tint = accent, modifier = Modifier.size(18.dp))
                                        Text(
                                            d.name,
                                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        if (d.favorite) Icon(Icons.Default.Favorite, "Favorite", tint = accent, modifier = Modifier.size(16.dp))
                                        Text("#${versionIndex + 1}", color = muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            songName, { songName = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("New track title") }, singleLine = true
                        )
                        Button(
                            onClick = {
                                if (songName.isNotBlank()) {
                                    projects = projects.toMutableList().also {
                                        it[opened] = p.copy(songs = p.songs + Song(songName.trim()))
                                    }
                                    songName = ""
                                    save()
                                }
                            },
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Add track")
                        }
                    } else {
                        Text("Albums", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Your projects, one place.", color = muted, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            placeholder = { Text("Search albums, tracks or concepts") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = { if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, "Clear search") } },
                            singleLine = true
                        )
                        val query = searchQuery.trim()
                        val filteredProjects = projects.withIndex().filter { (_, project) ->
                            query.isBlank() ||
                                listOf(project.name, project.genre, project.concept).any { it.contains(query, ignoreCase = true) } ||
                                project.songs.any { song ->
                                    listOf(song.name, song.genre, song.status, song.musicalKey, song.lyrics, song.productionNotes)
                                        .any { it.contains(query, ignoreCase = true) }
                                }
                        }
                        if (projects.isEmpty()) Placeholder("No albums yet", "Tap + to create your first album.")
                        else if (filteredProjects.isEmpty()) Placeholder("No matching albums", "Try a different album title, track name or concept.")
                        filteredProjects.forEach { (i, p) -> ProjectRow(p, i) { opened = i } }
                    }
                    2 -> {
                        Text("Demo library", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Every version, kept together.", color = muted, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                        val demos = projects.flatMap { project ->
                            project.songs.flatMap { song ->
                                song.demos.map { demo -> Triple(project.name, song.name, demo) }
                            }
                        }
                        val demoQuery = searchQuery.trim()
                        val visibleDemos = demos.filter { (album, song, demo) ->
                            (!favoritesOnly || demo.favorite) &&
                                (demoQuery.isBlank() || listOf(album, song, demo.name, demo.note)
                                    .any { it.contains(demoQuery, ignoreCase = true) })
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            placeholder = { Text("Search demos, tracks or albums") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = { if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, "Clear search") } },
                            singleLine = true
                        )
                        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                            FilterChip(
                                selected = favoritesOnly,
                                onClick = { favoritesOnly = !favoritesOnly },
                                label = { Text("Favorites only") },
                                leadingIcon = { Icon(Icons.Default.Favorite, null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                        if (demos.isEmpty()) Placeholder("No demos yet", "Open an album, add a track, then attach one or more audio files.")
                        else if (visibleDemos.isEmpty()) Placeholder("No matching demos", "Change your search or turn off Favorites only.")
                        if (demos.isNotEmpty()) {
                            val selectedA = demos.firstOrNull { it.third.uri == compareA }
                            val selectedB = demos.firstOrNull { it.third.uri == compareB }
                            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).background(card, RoundedCornerShape(18.dp)).padding(16.dp)) {
                                Text("A/B COMPARISON", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text("A: ${selectedA?.third?.name ?: "Choose a version"}", fontWeight = FontWeight.SemiBold)
                                Text("B: ${selectedB?.third?.name ?: "Choose another version"}", color = muted)
                                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { compareA?.let { playDemo(it) } }, enabled = selectedA != null, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.PlayArrow, null); Text(" Play A")
                                    }
                                    OutlinedButton(onClick = { compareB?.let { playDemo(it) } }, enabled = selectedB != null, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.PlayArrow, null); Text(" Play B")
                                    }
                                }
                                if (compareA != null && compareA == compareB) Text("Choose two different versions for a useful comparison.", color = accent, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        visibleDemos.forEach { (album, song, demo) ->
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 10.dp)
                                    .background(card, RoundedCornerShape(16.dp)).padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.AudioFile, null, tint = accent, modifier = Modifier.size(24.dp))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(demo.name, fontWeight = FontWeight.SemiBold)
                                    Text("$song  •  $album", color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { playDemo(demo.uri) }) {
                                    Icon(if (playingUri == demo.uri) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        if (playingUri == demo.uri) "Stop demo" else "Play demo", tint = accent)
                                }
                                IconButton(onClick = { updateDemo(demo.uri) { it.copy(favorite = !it.favorite) } }) {
                                    Icon(if (demo.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        "Toggle favorite", tint = if (demo.favorite) accent else muted)
                                }
                                IconButton(onClick = {
                                    editingUri = demo.uri; editName = demo.name; editNote = demo.note; showDemoEditor = true
                                }) { Icon(Icons.Default.Edit, "Edit demo", tint = muted) }
                            }
                            Row(Modifier.fillMaxWidth().padding(start = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { compareA = demo.uri }) { Text(if (compareA == demo.uri) "✓ A selected" else "Set as A") }
                                TextButton(onClick = { compareB = demo.uri }) { Text(if (compareB == demo.uri) "✓ B selected" else "Set as B") }
                            }
                            if (demo.note.isNotBlank()) Text(demo.note, color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 36.dp, top = 4.dp))
                        }
                        if (playbackMessage != null) Text(playbackMessage!!, color = accent, style = MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        Text("Your library", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("A home for the details behind the music.", color = muted, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                        Heading("Creative tools")
                        Placeholder("Lyrics & notes", "Keep writing, stories and production notes together.")
                        Placeholder("Moodboard", "Collect the visual direction for your next project.")
                        Placeholder("Archive", "Completed ideas can live here.")
                    }
                }
            }
        }
        if (showTrackEditor) {
            AlertDialog(
                onDismissRequest = { showTrackEditor = false },
                title = { Text("Track details") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(trackGenre, { trackGenre = it }, label = { Text("Genre") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(trackBpm, { trackBpm = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text("BPM") }, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(trackKey, { trackKey = it }, label = { Text("Key") }, modifier = Modifier.weight(1f), singleLine = true)
                        }
                        OutlinedTextField(trackStatus, { trackStatus = it }, label = { Text("Production status") }, singleLine = true)
                        OutlinedTextField(trackLyrics, { trackLyrics = it }, label = { Text("Lyrics") }, minLines = 4)
                        OutlinedTextField(trackProductionNotes, { trackProductionNotes = it }, label = { Text("Production notes") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (opened in projects.indices && editingTrack in projects[opened].songs.indices) {
                            val project = projects[opened]
                            val updatedSong = project.songs[editingTrack].copy(
                                genre = trackGenre.trim(), bpm = trackBpm.trim(), musicalKey = trackKey.trim(),
                                lyrics = trackLyrics, productionNotes = trackProductionNotes,
                                status = trackStatus.trim().ifBlank { "Idea" }
                            )
                            projects = projects.toMutableList().also { list ->
                                list[opened] = project.copy(songs = project.songs.toMutableList().also { it[editingTrack] = updatedSong })
                            }
                            save()
                        }
                        showTrackEditor = false
                    }) { Text("Save details") }
                },
                dismissButton = { TextButton(onClick = { showTrackEditor = false }) { Text("Cancel") } }
            )
        }
        if (showDemoEditor) {
            AlertDialog(
                onDismissRequest = { showDemoEditor = false },
                title = { Text("Edit demo version") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(editName, { editName = it }, label = { Text("Version name") }, singleLine = true)
                        OutlinedTextField(editNote, { editNote = it }, label = { Text("Notes") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val uri = editingUri
                        if (uri != null && editName.isNotBlank()) updateDemo(uri) { it.copy(name = editName.trim(), note = editNote.trim()) }
                        showDemoEditor = false
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { showDemoEditor = false }) { Text("Cancel") } }
            )
        }
        if (showDialog) {
            AlertDialog(
                onDismissRequest = { showDialog = false },
                title = { Text("New album") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(albumName, { albumName = it }, label = { Text("Album title") }, singleLine = true)
                        OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, singleLine = true)
                        OutlinedTextField(concept, { concept = it }, label = { Text("Album concept") }, minLines = 2)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (albumName.isNotBlank()) {
                            projects = projects + Project(albumName.trim(), genre.trim(), concept.trim())
                            save()
                            albumName = ""
                            concept = ""
                            showDialog = false
                            page = 1
                            opened = projects.lastIndex
                        }
                    }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
            )
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
}

@Composable
private fun Placeholder(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 14.dp)
            .background(card, RoundedCornerShape(18.dp)).padding(18.dp)
    ) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(body, color = muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun ProjectRow(p: Project, index: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp)
            .background(card, RoundedCornerShape(18.dp)).clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(62.dp)
                .background(
                    listOf(Color(0xFF55384D), Color(0xFF34445B), Color(0xFF51443A), Color(0xFF3D4055))[index % 4],
                    RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(p.name, fontWeight = FontWeight.SemiBold)
            val totalDemos = p.songs.sumOf { it.demos.size }
            Text("${p.genre}  •  ${p.songs.size} tracks  •  $totalDemos demos", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
        }
    }
}
