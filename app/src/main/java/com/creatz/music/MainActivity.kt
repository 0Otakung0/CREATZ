package com.creatz.music

import android.content.Intent
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Executor
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

private val bg = Color(0xFF101013)
private val card = Color(0xFF1D1D23)
private val muted = Color(0xFF9B9BA5)
private val accent = Color(0xFFCE82A0)
private const val DISCORD_INVITE_URL = "https://discord.gg/jPN7C5UQs"

private val releaseStages = listOf("Concept", "Writing", "Recording", "Mixing", "Mastering", "Completed")
private val trackStages = listOf("Idea", "Writing", "Recording", "Mixing", "Mastered")

data class DemoVersion(
    val name: String,
    val uri: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val favorite: Boolean = false,
    val id: String = UUID.randomUUID().toString()
)
data class Song(
    val name: String,
    val demos: List<DemoVersion> = emptyList(),
    val genre: String = "",
    val bpm: String = "",
    val musicalKey: String = "",
    val lyrics: String = "",
    val lyricsFormat: String = "Plain Text",
    val lyricsFileName: String = "",
    val productionNotes: String = "",
    val status: String = "Idea",
    val id: String = UUID.randomUUID().toString()
)
private data class ProjectLoadResult(
    val projects: List<Project>,
    val isCorrupt: Boolean,
    val rawJson: String,
    val normalizationNeedsSave: Boolean
)

data class Project(
    val name: String,
    val genre: String,
    val concept: String,
    val songs: List<Song> = emptyList(),
    val coverUri: String = "",
    val moodboard: String = "",
    val kind: String = "Album",
    val stage: String = "Concept",
    val id: String = UUID.randomUUID().toString()
)

internal fun backupArtworkExtension(displayName: String?, mimeType: String?): String {
    val normalizedMimeType = mimeType?.substringBefore(';')?.trim()?.lowercase()
    when (normalizedMimeType) {
        "image/jpeg", "image/jpg" -> return "jpg"
        "image/png" -> return "png"
        "image/webp" -> return "webp"
        "image/gif" -> return "gif"
    }
    val filenameExtension = displayName?.substringAfterLast('.', "")?.lowercase()
    return filenameExtension?.takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "img"
}

internal fun ensureStableProjectIds(json: String): String {
    val projects = JSONArray(json)
    val projectIds = mutableSetOf<String>()
    val songIds = mutableSetOf<String>()
    val demoIds = mutableSetOf<String>()

    fun ensureId(item: JSONObject, used: MutableSet<String>) {
        // JSONObject.optString() can turn JSON null into the literal "null".
        // Treat absent/null IDs as missing so they receive a generated stable ID.
        val current = if (item.isNull("id")) "" else item.optString("id").trim()
        if (current.isNotEmpty() && used.add(current)) return
        val generated = UUID.randomUUID().toString()
        item.put("id", generated)
        used.add(generated)
    }

    for (projectIndex in 0 until projects.length()) {
        val project = projects.getJSONObject(projectIndex)
        val songs = project.optJSONArray("songs") ?: JSONArray().also { project.put("songs", it) }
        for (songIndex in 0 until songs.length()) {
            val song = songs.getJSONObject(songIndex)
            val demos = song.optJSONArray("demos") ?: JSONArray().also { versions ->
                val legacyAudio = song.optString("audio")
                if (legacyAudio.isNotBlank()) {
                    versions.put(JSONObject().put("name", "Original demo").put("uri", legacyAudio))
                }
                song.put("demos", versions)
            }
            for (demoIndex in 0 until demos.length()) {
                ensureId(demos.getJSONObject(demoIndex), demoIds)
            }
            ensureId(song, songIds)
        }
        ensureId(project, projectIds)
    }
    return projects.toString()
}

internal fun parseProjects(json: String): List<Project> = runCatching {
    val arr = JSONArray(json)
    val projectIds = mutableSetOf<String>()
    val songIds = mutableSetOf<String>()
    val demoIds = mutableSetOf<String>()
    fun stableUniqueId(raw: String, used: MutableSet<String>): String {
        val candidate = raw.trim()
        if (candidate.isNotEmpty() && used.add(candidate)) return candidate
        return UUID.randomUUID().toString().also { used.add(it) }
    }

    (0 until arr.length()).map { i ->
        val p = arr.getJSONObject(i)
        val songs = p.optJSONArray("songs") ?: JSONArray()
        Project(
            p.optString("name"), p.optString("genre"), p.optString("concept"),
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
                            favorite = d.optBoolean("favorite", false),
                            id = stableUniqueId(d.optString("id"), demoIds)
                        )
                    }.filter { it.uri.isNotBlank() }
                } else {
                    val legacy = s.optString("audio")
                    if (legacy.isNotBlank()) listOf(
                        DemoVersion("Original demo", legacy, id = stableUniqueId("", demoIds))
                    ) else emptyList()
                }
                Song(
                    name = s.optString("name"), demos = demos,
                    genre = s.optString("genre"), bpm = s.optString("bpm"),
                    musicalKey = s.optString("musicalKey"), lyrics = s.optString("lyrics"),
                    lyricsFormat = s.optString("lyricsFormat", "Plain Text"),
                    lyricsFileName = s.optString("lyricsFileName"),
                    productionNotes = s.optString("productionNotes"),
                    status = s.optString("status", "Idea"),
                    id = stableUniqueId(s.optString("id"), songIds)
                )
            }
        ).copy(
            coverUri = p.optString("coverUri"),
            moodboard = p.optString("moodboard"),
            kind = p.optString("kind", "Album").let { if (it == "Single") "Single" else "Album" },
            stage = p.optString("stage", "Concept").ifBlank { "Concept" },
            id = stableUniqueId(p.optString("id"), projectIds)
        )
    }
}.getOrThrow()

internal fun serializeProjects(source: List<Project>, backupPaths: Map<String, String>? = null): String {
    val arr = JSONArray()
    source.forEach { p ->
        val songs = JSONArray()
        p.songs.forEach { s ->
            val demos = JSONArray()
            s.demos.forEach { d ->
                val path = backupPaths?.get(d.uri)
                demos.put(JSONObject()
                    .put("name", d.name)
                    .put("uri", if (backupPaths == null) d.uri else (path ?: ""))
                    .put("backupPath", path ?: "")
                    .put("note", d.note)
                    .put("createdAt", d.createdAt)
                    .put("favorite", d.favorite)
                    .put("id", d.id))
            }
            songs.put(JSONObject()
                .put("name", s.name).put("demos", demos)
                .put("genre", s.genre).put("bpm", s.bpm)
                .put("musicalKey", s.musicalKey).put("lyrics", s.lyrics)
                .put("lyricsFormat", s.lyricsFormat).put("lyricsFileName", s.lyricsFileName)
                .put("productionNotes", s.productionNotes).put("status", s.status)
                .put("id", s.id))
        }
        val coverPath = backupPaths?.get(p.coverUri)
        arr.put(JSONObject().put("name", p.name).put("genre", p.genre)
            .put("concept", p.concept).put("songs", songs)
            .put("coverUri", if (backupPaths == null) p.coverUri else (coverPath ?: ""))
            .put("coverBackupPath", coverPath ?: "")
            .put("moodboard", p.moodboard).put("kind", p.kind).put("stage", p.stage)
            .put("id", p.id))
    }
    return arr.toString()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CREATZ() }
    }
}

@Composable
fun CREATZ() {
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(650)
        showSplash = false
    }
    if (showSplash) {
        CREATZLoadingScreen()
    } else {
        CREATZMainContent()
    }
}

@Composable
private fun CREATZLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(bg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(92.dp)
                    .background(Color(0xFF241923), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "C",
                    color = accent,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "CREATZ",
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 5.sp
            )
            Text(
                "MUSIC IDEA STUDIO",
                color = muted,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(34.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = accent,
                strokeWidth = 2.5.dp
            )
            Text(
                "Preparing your studio…",
                color = muted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CREATZMainContent() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("creatz", 0) }

    val projectLoad = remember(prefs) {
        val raw = prefs.getString("projects", "[]") ?: "[]"
        val normalized = runCatching { ensureStableProjectIds(raw) }
        val parsed = normalized.mapCatching { parseProjects(it) }
        var normalizationNeedsSave = false
        if (parsed.isFailure) {
            // Preserve the exact original JSON before showing an empty recovery view.
            prefs.edit().putString("projects_corrupt_backup", raw).apply()
        } else {
            val normalizedJson = normalized.getOrThrow()
            if (normalizedJson != raw) {
                // Keep the parsed data available even if disk persistence temporarily fails.
                normalizationNeedsSave = !prefs.edit().putString("projects", normalizedJson).commit()
            }
        }
        ProjectLoadResult(parsed.getOrDefault(emptyList()), parsed.isFailure, raw, normalizationNeedsSave)
    }
    var projectDataCorrupt by remember { mutableStateOf(projectLoad.isCorrupt) }
    var projects by remember { mutableStateOf(projectLoad.projects) }
    var normalizationSavePending by remember { mutableStateOf(projectLoad.normalizationNeedsSave) }
    var normalizationSaveError by remember { mutableStateOf(false) }
    var normalizationRetry by remember { mutableIntStateOf(0) }
    val projectWriteLock = remember { Any() }
    val projectWriteRevision = remember { java.util.concurrent.atomic.AtomicInteger(0) }

    LaunchedEffect(normalizationSavePending, projects, normalizationRetry) {
        if (normalizationSavePending && !projectDataCorrupt) {
            val snapshot = serializeProjects(projects)
            val revision = projectWriteRevision.get()
            var saved = false
            for (attempt in 0 until 3) {
                val result = withContext(Dispatchers.IO) {
                    synchronized(projectWriteLock) {
                        if (projectWriteRevision.get() != revision) null
                        else prefs.edit().putString("projects", snapshot).commit()
                    }
                }
                if (result == null) return@LaunchedEffect
                saved = result
                if (saved) break
                if (attempt < 2) delay(500)
            }
            normalizationSavePending = !saved
            normalizationSaveError = !saved
        }
    }
    var autoAnalyze by remember { mutableStateOf(prefs.getBoolean("setting_auto_analyze", true)) }
    var showConfidence by remember { mutableStateOf(prefs.getBoolean("setting_show_confidence", true)) }
    var autoOpenPlayer by remember { mutableStateOf(prefs.getBoolean("setting_auto_open_player", true)) }
    var page by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var opened by remember { mutableIntStateOf(-1) }
    var pendingDeleteProject by remember { mutableIntStateOf(-1) }
    var infoProjectIndex by remember { mutableIntStateOf(-1) }
    var selectedTrack by remember { mutableIntStateOf(-1) }
    BackHandler(enabled = page == 2 && (opened >= 0 || selectedTrack >= 0)) {
        if (selectedTrack >= 0) selectedTrack = -1 else opened = -1
    }
    BackHandler(enabled = page == 5) { page = 4 }
    var showDialog by remember { mutableStateOf(false) }
    var projectKind by remember { mutableStateOf("Album") }
    var projectFilter by remember { mutableStateOf("All") }
    var singleTrackName by remember { mutableStateOf("") }
    var albumName by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Alternative R&B") }
    var concept by remember { mutableStateOf("") }
    var newProjectCoverUri by remember { mutableStateOf("") }
    var newProjectCoverBusy by remember { mutableStateOf(false) }
    var newProjectCoverError by remember { mutableStateOf<String?>(null) }
    var songName by remember { mutableStateOf("") }
    var player by remember { mutableStateOf<MediaController?>(null) }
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
    var trackLyricsFormat by remember { mutableStateOf("Plain Text") }
    var trackLyricsFileName by remember { mutableStateOf("") }
    var lyricsImportBusy by remember { mutableStateOf(false) }
    var lyricsImportError by remember { mutableStateOf<String?>(null) }
    var trackProductionNotes by remember { mutableStateOf("") }
    var trackStatus by remember { mutableStateOf("Idea") }
    var showTrackEditor by remember { mutableStateOf(false) }
    var moodboardText by remember { mutableStateOf("") }
    var analyzingUri by remember { mutableStateOf<String?>(null) }
    var analysisBusy by remember { mutableStateOf(false) }
    var analysisResult by remember { mutableStateOf<AudioAnalysisResult?>(null) }
    var analysisError by remember { mutableStateOf<String?>(null) }
    var showMetadataEditor by remember { mutableStateOf(false) }
    var metadataEditingUri by remember { mutableStateOf<String?>(null) }
    var metadataBusy by remember { mutableStateOf(false) }
    var metadataError by remember { mutableStateOf<String?>(null) }
    var metadataTitle by remember { mutableStateOf("") }
    var metadataArtist by remember { mutableStateOf("") }
    var metadataAlbum by remember { mutableStateOf("") }
    var metadataGenre by remember { mutableStateOf("") }
    var metadataYear by remember { mutableStateOf("") }
    var metadataTrack by remember { mutableStateOf("") }
    var pendingMetadataFile by remember { mutableStateOf<File?>(null) }
    var pendingMetadataUri by remember { mutableStateOf<String?>(null) }
    val analysisResults = remember { mutableStateMapOf<String, AudioAnalysisResult>() }
    val analysisStates = remember { mutableStateMapOf<String, String>() }
    var selectedPlayerUri by remember { mutableStateOf<String?>(null) }
    var showFullLyrics by remember { mutableStateOf(false) }
    var followLyricsPlayback by remember { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewPosition by remember { mutableIntStateOf(0) }
    var activeDemoUri by remember { mutableStateOf<String?>(null) }
    var playerPosition by remember { mutableIntStateOf(0) }
    var playerDuration by remember { mutableIntStateOf(0) }

    val backupExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var corruptExportStatus by remember { mutableStateOf<String?>(null) }
    val exportCorruptDataLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destination ->
        if (destination != null && projectDataCorrupt) {
            backupExecutor.execute {
                val result = runCatching {
                    val output = ctx.contentResolver.openOutputStream(destination)
                        ?: error("Could not open the selected destination.")
                    output.use { it.write(projectLoad.rawJson.toByteArray(Charsets.UTF_8)) }
                }
                mainHandler.post {
                    corruptExportStatus = if (result.isSuccess) {
                        "Recovery copy exported successfully."
                    } else {
                        "Could not export recovery copy. Please try another location."
                    }
                }
            }
        }
    }

    val controllerFuture = remember(ctx) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        MediaController.Builder(ctx, token).buildAsync()
    }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }
                .onSuccess { controller ->
                    player = controller
                    val restoredUri = controller.currentMediaItem?.localConfiguration?.uri?.toString()
                    activeDemoUri = restoredUri
                    playingUri = if (controller.isPlaying) restoredUri else null
                    playerPosition = controller.currentPosition.toInt().coerceAtLeast(0)
                    playerDuration = controller.duration.coerceAtLeast(0L)
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                }
                .onFailure { playbackMessage = "The audio service could not be connected." }
        }, Executor { command -> mainHandler.post(command) })
        onDispose {
            MediaController.releaseFuture(controllerFuture)
        }
    }

    fun stopPlayback() {
        runCatching {
            player?.stop()
            player?.clearMediaItems()
        }
        playingUri = null
        activeDemoUri = null
        playerPosition = 0
        playerDuration = 0
    }

    fun playDemo(uri: String) {
        val controller = player
        if (controller == null) {
            playbackMessage = "The audio player is still connecting. Please try again."
            return
        }

        playbackMessage = null
        if (activeDemoUri == uri && controller.currentMediaItem != null) {
            if (controller.isPlaying) {
                controller.pause()
                playingUri = null
            } else {
                controller.play()
                playingUri = uri
            }
            return
        }

        val details = projects.asSequence().flatMap { project ->
            project.songs.asSequence().flatMap { song ->
                song.demos.asSequence().map { demo -> Triple(project, song, demo) }
            }
        }.firstOrNull { it.third.uri == uri }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(details?.third?.name ?: "CREATZ Demo")
            .setArtist("CREATZ Studio")
            .setAlbumTitle(details?.first?.name ?: "CREATZ")
        details?.first?.coverUri?.takeIf { it.isNotBlank() }?.let { coverUri ->
            metadataBuilder.setArtworkUri(Uri.parse(coverUri))
        }
        val metadata = metadataBuilder.build()
        val item = MediaItem.Builder()
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metadata)
            .build()

        runCatching {
            controller.setMediaItem(item)
            controller.prepare()
            controller.play()
        }.onSuccess {
            activeDemoUri = uri
            playingUri = uri
            playerPosition = 0
            seekPreviewPosition = 0
            isSeeking = false
            playerDuration = 0
        }.onFailure {
            playbackMessage = "This audio file could not be opened."
            stopPlayback()
        }
    }

    DisposableEffect(player) {
        val controller = player
        if (controller == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    val uri = controller.currentMediaItem?.localConfiguration?.uri?.toString()
                    playingUri = if (isPlaying) uri else null
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    activeDemoUri = mediaItem?.localConfiguration?.uri?.toString()
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        controller.seekTo(0)
                        playingUri = null
                        playerPosition = 0
                    }
                }
            }
            controller.addListener(listener)
            onDispose { controller.removeListener(listener) }
        }
    }

    fun save() {
        // Never replace unreadable project data with an empty list.
        if (projectDataCorrupt) return
        synchronized(projectWriteLock) {
            // Invalidate any pending normalization retry before writing the latest state.
            projectWriteRevision.incrementAndGet()
            prefs.edit().putString("projects", serializeProjects(projects)).apply()
        }
        normalizationSavePending = false
        normalizationSaveError = false
    }

    fun updateDemo(uri: String, transform: (DemoVersion) -> DemoVersion) {
        projects = projects.map { project ->
            project.copy(songs = project.songs.map { song ->
                song.copy(demos = song.demos.map { demo -> if (demo.uri == uri) transform(demo) else demo })
            })
        }
        save()
    }

    fun startAnalysis(uri: String, showDialog: Boolean = true) {
        if (analysisStates[uri] == "Analyzing…") return
        if (showDialog) {
            analyzingUri = uri
            analysisBusy = true
            analysisResult = null
            analysisError = null
        }
        analysisStates[uri] = "Analyzing…"
        analysisResults.remove(uri)
        analysisExecutor.execute {
            val result = runCatching { AudioAnalyzer.analyze(ctx, Uri.parse(uri)) }
            mainHandler.post {
                result.onSuccess {
                    analysisResults[uri] = it
                    analysisStates[uri] = "Ready"
                    projects = projects.map { project ->
                        project.copy(songs = project.songs.map { song ->
                            if (song.demos.any { demo -> demo.uri == uri }) {
                                song.copy(bpm = it.bpm.toString(), musicalKey = it.keyLabel)
                            } else song
                        })
                    }
                    save()
                    if (showDialog && analyzingUri == uri) analysisResult = it
                }.onFailure {
                    val message = it.message ?: "Could not analyze this audio file."
                    analysisStates[uri] = message
                    if (showDialog && analyzingUri == uri) analysisError = message
                }
                if (showDialog && analyzingUri == uri) analysisBusy = false
            }
        }
    }

    fun startMetadataEdit(uri: String) {
        metadataEditingUri = uri
        showMetadataEditor = true
        metadataBusy = true
        metadataError = null
        backupExecutor.execute {
            val result = runCatching { Mp3MetadataEditor.read(ctx, Uri.parse(uri)) }
            mainHandler.post {
                metadataBusy = false
                result.onSuccess {
                    metadataTitle = it.title
                    metadataArtist = it.artist
                    metadataAlbum = it.album
                    metadataGenre = it.genre
                    metadataYear = it.year
                    metadataTrack = it.track
                }.onFailure {
                    metadataError = it.message ?: "Could not read MP3 metadata."
                }
            }
        }
    }

    LaunchedEffect(activeDemoUri, player) {
        while (activeDemoUri != null) {
            val controller = player
            playerPosition = runCatching { controller?.currentPosition?.toInt() ?: 0 }.getOrDefault(0)
            playerDuration = runCatching { (controller?.duration ?: 0L).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }.getOrDefault(0)
            playingUri = if (controller?.isPlaying == true) activeDemoUri else null
            delay(400)
        }
    }

    var backupBusy by remember { mutableStateOf(false) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showEditz by remember { mutableStateOf(false) }
    var editReleaseName by remember { mutableStateOf("") }
    var editReleaseGenre by remember { mutableStateOf("") }
    var editReleaseDescription by remember { mutableStateOf("") }
    var editReleaseCoverUri by remember { mutableStateOf("") }
    var editOriginalCoverUri by remember { mutableStateOf("") }
    var coverImportBusy by remember { mutableStateOf(false) }
    var coverImportError by remember { mutableStateOf<String?>(null) }
    var editReleaseStage by remember { mutableStateOf("Concept") }

    DisposableEffect(backupExecutor, analysisExecutor) {
        onDispose {
            backupExecutor.shutdown()
            analysisExecutor.shutdown()
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { destination: Uri? ->
        if (destination != null) {
            val snapshot = projects
            backupBusy = true
            backupMessage = "Creating backup…"
            backupExecutor.execute {
                try {
                    val paths = linkedMapOf<String, String>()
                    var skippedAudio = 0
                    var skippedImages = 0
                    ctx.contentResolver.openOutputStream(destination)?.use { output ->
                        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
                            var index = 0
                            snapshot.forEach { project ->
                                if (project.coverUri.isNotBlank() && !paths.containsKey(project.coverUri)) {
                                    val coverUri = Uri.parse(project.coverUri)
                                    val coverInput = runCatching { ctx.contentResolver.openInputStream(coverUri) }.getOrNull()
                                    if (coverInput != null) {
                                        val coverDisplayName = runCatching {
                                            ctx.contentResolver.query(
                                                coverUri,
                                                arrayOf(OpenableColumns.DISPLAY_NAME),
                                                null,
                                                null,
                                                null
                                            )?.use { cursor ->
                                                if (cursor.moveToFirst()) cursor.getString(0) else null
                                            }
                                        }.getOrNull()
                                        val coverMimeType = runCatching {
                                            ctx.contentResolver.getType(coverUri)
                                        }.getOrNull()
                                        val coverExtension = backupArtworkExtension(coverDisplayName, coverMimeType)
                                        val coverPath = "images/${++index}_cover.$coverExtension"
                                        zip.putNextEntry(ZipEntry(coverPath))
                                        coverInput.use { it.copyTo(zip, 16 * 1024) }
                                        zip.closeEntry()
                                        paths[project.coverUri] = coverPath
                                    } else skippedImages++
                                }
                                project.songs.forEach { song ->
                                    song.demos.forEach { demo ->
                                        if (!paths.containsKey(demo.uri)) {
                                            val sourceUri = Uri.parse(demo.uri)
                                            val input = runCatching { ctx.contentResolver.openInputStream(sourceUri) }.getOrNull()
                                            if (input != null) {
                                                val displayName = runCatching {
                                                    ctx.contentResolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                                                        if (cursor.moveToFirst()) cursor.getString(0) else null
                                                    }
                                                }.getOrNull()
                                                val safeName = (displayName ?: "audio").substringAfterLast('/')
                                                    .replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "audio" }
                                                val entryPath = "audio/${++index}_$safeName"
                                                zip.putNextEntry(ZipEntry(entryPath))
                                                input.use { it.copyTo(zip, 16 * 1024) }
                                                zip.closeEntry()
                                                paths[demo.uri] = entryPath
                                            } else {
                                                skippedAudio++
                                            }
                                        }
                                    }
                                }
                            }
                            if (skippedAudio > 0) {
                                throw IllegalStateException(
                                    "Backup stopped because $skippedAudio audio file(s) could not be read. Restore access to those files and try again."
                                )
                            }
                            val metadata = JSONObject()
                                .put("format", "CREATZ_BACKUP")
                                .put("version", 1)
                                .put("createdAt", System.currentTimeMillis())
                                .put("projects", JSONArray(serializeProjects(snapshot, paths)))
                            zip.putNextEntry(ZipEntry("backup.json"))
                            zip.write(metadata.toString().toByteArray(Charsets.UTF_8))
                            zip.closeEntry()
                        }
                    } ?: throw IllegalStateException("Could not create the backup file.")
                    mainHandler.post {
                        backupBusy = false
                        backupMessage = "Backup created. ${paths.values.count { it.startsWith("audio/") }} audio file(s), ${paths.values.count { it.startsWith("images/") }} cover image(s) included; ${skippedAudio} audio and ${skippedImages} image file(s) unavailable."
                    }
                } catch (error: Exception) {
                    mainHandler.post {
                        backupBusy = false
                        backupMessage = "Backup failed: ${error.message ?: "unknown error"}"
                    }
                }
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source: Uri? ->
        if (source != null) {
            backupBusy = true
            backupMessage = "Checking backup…"
            val restoreRevision = projectWriteRevision.get()
            backupExecutor.execute {
                val stagingDirectory = File(ctx.cacheDir, "creatz_restore_${System.currentTimeMillis()}").apply { mkdirs() }
                val stagedEntries = mutableMapOf<String, File>()
                val installedFiles = mutableListOf<File>()
                try {
                    var metadataText: String? = null
                    var totalBytes = 0L
                    var entryCount = 0
                    ctx.contentResolver.openInputStream(source)?.use { input ->
                        ZipInputStream(BufferedInputStream(input)).use { zip ->
                            var entry = zip.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    entryCount++
                                    if (entryCount > 20000) throw IllegalArgumentException("Backup contains too many files.")
                                    when (entry.name) {
                                        "backup.json" -> {
                                            if (metadataText != null) throw IllegalArgumentException("Backup contains duplicate metadata.")
                                            val metadataBytes = ByteArrayOutputStream()
                                            val metadataBuffer = ByteArray(8 * 1024)
                                            while (true) {
                                                val count = zip.read(metadataBuffer)
                                                if (count < 0) break
                                                if (count > 0) {
                                                    if (metadataBytes.size() + count > 20 * 1024 * 1024) {
                                                        throw IllegalArgumentException("Backup metadata is too large.")
                                                    }
                                                    metadataBytes.write(metadataBuffer, 0, count)
                                                }
                                            }
                                            metadataText = String(metadataBytes.toByteArray(), Charsets.UTF_8)
                                        }
                                        else -> {
                                            val isAudio = entry.name.startsWith("audio/")
                                            val isImage = entry.name.startsWith("images/")
                                            if (isAudio || isImage) {
                                                val expectedPrefix = if (isImage) "images/" else "audio/"
                                                val fileName = entry.name.removePrefix(expectedPrefix)
                                                if (fileName.isBlank() || fileName.contains('/') || fileName == "." || fileName == ".." ||
                                                    !fileName.matches(Regex("[A-Za-z0-9._-]+"))) {
                                                    throw IllegalArgumentException("Backup contains an invalid file path.")
                                                }
                                                if (stagedEntries.containsKey(entry.name)) {
                                                    throw IllegalArgumentException("Backup contains duplicate file entries.")
                                                }
                                                val target = File.createTempFile("entry_", ".tmp", stagingDirectory)
                                                target.outputStream().buffered().use { out ->
                                                    val buffer = ByteArray(16 * 1024)
                                                    while (true) {
                                                        val count = zip.read(buffer)
                                                        if (count < 0) break
                                                        if (count > 0) {
                                                            totalBytes += count
                                                            if (totalBytes > 2L * 1024 * 1024 * 1024) {
                                                                throw IllegalArgumentException("Backup exceeds the 2 GB safety limit.")
                                                            }
                                                            out.write(buffer, 0, count)
                                                        }
                                                    }
                                                }
                                                stagedEntries[entry.name] = target
                                            } else {
                                                throw IllegalArgumentException("Backup contains an unsupported file entry.")
                                            }
                                        }
                                    }
                                }
                                zip.closeEntry()
                                entry = zip.nextEntry
                            }
                        }
                    } ?: throw IllegalStateException("Could not open the selected backup.")

                    val metadata = JSONObject(metadataText ?: throw IllegalArgumentException("backup.json was not found."))
                    if (metadata.optString("format") != "CREATZ_BACKUP" || metadata.optInt("version") != 1) {
                        throw IllegalArgumentException("This backup format is not supported.")
                    }
                    val restoredProjects = metadata.optJSONArray("projects")
                        ?: throw IllegalArgumentException("Backup project data is missing.")
                    val expectedAudioPaths = mutableSetOf<String>()
                    val expectedImagePaths = mutableSetOf<String>()
                    for (i in 0 until restoredProjects.length()) {
                        val projectObject = restoredProjects.getJSONObject(i)
                        val coverPath = projectObject.optString("coverBackupPath")
                        if (coverPath.isNotBlank()) expectedImagePaths.add(coverPath)
                        val songs = projectObject.optJSONArray("songs") ?: JSONArray()
                        for (j in 0 until songs.length()) {
                            val song = songs.getJSONObject(j)
                            val demos = song.optJSONArray("demos") ?: JSONArray()
                            for (k in 0 until demos.length()) {
                                val demo = demos.getJSONObject(k)
                                val audioPath = demo.optString("backupPath")
                                if (audioPath.isBlank()) {
                                    throw IllegalArgumentException("A demo file is missing from this backup. Your current projects were not changed.")
                                }
                                expectedAudioPaths.add(audioPath)
                            }
                        }
                    }
                    val missingAudio = expectedAudioPaths.filter { !stagedEntries.containsKey(it) }
                    if (missingAudio.isNotEmpty()) {
                        throw IllegalArgumentException("${missingAudio.size} audio file(s) referenced by this backup are missing. Your current projects were not changed.")
                    }
                    val missingImages = expectedImagePaths.filter { !stagedEntries.containsKey(it) }
                    if (missingImages.isNotEmpty()) {
                        throw IllegalArgumentException("${missingImages.size} cover image(s) referenced by this backup are missing. Your current projects were not changed.")
                    }

                    val audioDirectory = File(ctx.filesDir, "creatz_audio").apply { mkdirs() }
                    val imageDirectory = File(ctx.filesDir, "creatz_images").apply { mkdirs() }
                    val restoredUris = mutableMapOf<String, String>()
                    (expectedAudioPaths + expectedImagePaths).forEachIndexed { index, path ->
                        val staged = stagedEntries[path] ?: return@forEachIndexed
                        val targetDirectory = if (path.startsWith("images/")) imageDirectory else audioDirectory
                        val extension = path.substringAfterLast('.', "bin").replace(Regex("[^A-Za-z0-9]"), "").take(8).ifBlank { "bin" }
                        val installed = File.createTempFile("restored_${index}_", ".$extension", targetDirectory)
                        installedFiles.add(installed)
                        staged.inputStream().buffered().use { input ->
                            installed.outputStream().buffered().use { output -> input.copyTo(output, 16 * 1024) }
                        }
                        restoredUris[path] = Uri.fromFile(installed).toString()
                    }

                    for (i in 0 until restoredProjects.length()) {
                        val projectObject = restoredProjects.getJSONObject(i)
                        val coverPath = projectObject.optString("coverBackupPath")
                        projectObject.put("coverUri", restoredUris[coverPath].orEmpty())
                        projectObject.remove("coverBackupPath")
                        val songs = projectObject.optJSONArray("songs") ?: JSONArray()
                        for (j in 0 until songs.length()) {
                            val demos = songs.getJSONObject(j).optJSONArray("demos") ?: JSONArray()
                            for (k in 0 until demos.length()) {
                                val demo = demos.getJSONObject(k)
                                val audioPath = demo.optString("backupPath")
                                demo.put("uri", restoredUris[audioPath]
                                    ?: throw IllegalArgumentException("A demo file could not be restored."))
                                demo.remove("backupPath")
                            }
                        }
                    }

                    val restoredJson = ensureStableProjectIds(restoredProjects.toString())
                    val parsedProjects = parseProjects(restoredJson)
                    if (parsedProjects.size != restoredProjects.length()) {
                        throw IllegalArgumentException("Backup project data is invalid. Your current projects were not changed.")
                    }
                    val restoreSaved = synchronized(projectWriteLock) {
                        if (projectWriteRevision.get() != restoreRevision) {
                            false
                        } else {
                            val committed = prefs.edit().putString("projects", restoredJson).commit()
                            if (committed) projectWriteRevision.incrementAndGet()
                            committed
                        }
                    }
                    if (!restoreSaved) {
                        throw IllegalStateException("Projects changed while the backup was being restored, or restored data could not be saved. No current project changes were replaced.")
                    }
                    mainHandler.post {
                        normalizationSavePending = false
                        normalizationSaveError = false
                        projectDataCorrupt = false
                        prefs.edit().remove("projects_corrupt_backup").apply()
                        projects = parsedProjects
                        opened = -1
                        page = 0
                        compareA = null
                        compareB = null
                        stopPlayback()
                        backupBusy = false
                        backupMessage = "Restore complete. ${projects.size} release(s) recovered."
                    }
                } catch (error: Exception) {
                    installedFiles.forEach { runCatching { it.delete() } }
                    mainHandler.post {
                        backupBusy = false
                        backupMessage = "Restore failed: ${error.message ?: "unknown error"}"
                    }
                } finally {
                    runCatching { stagingDirectory.deleteRecursively() }
                }
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val albumIndex = opened
        if (uri != null && albumIndex in projects.indices && !coverImportBusy) {
            coverImportBusy = true
            coverImportError = null
            backupExecutor.execute {
                val imported = runCatching {
                    val mimeType = ctx.contentResolver.getType(uri).orEmpty().lowercase()
                    if (mimeType !in setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")) {
                        throw IllegalArgumentException("Choose a JPG, PNG, WebP, or GIF image.")
                    }
                    val extension = when (mimeType) {
                        "image/jpeg", "image/jpg" -> "jpg"
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        "image/gif" -> "gif"
                        else -> "img"
                    }
                    val directory = File(ctx.filesDir, "creatz_images").apply { mkdirs() }
                    val temporary = File.createTempFile("cover_import_", ".$extension", directory)
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            temporary.outputStream().buffered().use { output ->
                                val buffer = ByteArray(16 * 1024)
                                var totalBytes = 0L
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    totalBytes += count
                                    if (totalBytes > 25L * 1024 * 1024) {
                                        throw IllegalArgumentException("Artwork must be 25 MB or smaller.")
                                    }
                                    output.write(buffer, 0, count)
                                }
                            }
                        } ?: throw IllegalStateException("The selected image could not be opened.")
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(temporary.absolutePath, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > 12000 || bounds.outHeight > 12000) {
                            throw IllegalArgumentException("The selected file is not a readable image.")
                        }
                        val destination = File(directory, "cover_${System.currentTimeMillis()}_${temporary.nameWithoutExtension}.$extension")
                        if (!temporary.renameTo(destination)) {
                            throw IllegalStateException("The image could not be saved to CREATZ storage.")
                        }
                        Uri.fromFile(destination).toString()
                    } catch (error: Exception) {
                        temporary.delete()
                        throw error
                    }
                }
                mainHandler.post {
                    coverImportBusy = false
                    imported.onSuccess { savedUri ->
                        if (opened == albumIndex && albumIndex in projects.indices) {
                            if (editReleaseCoverUri != editOriginalCoverUri && editReleaseCoverUri.isNotBlank()) {
                                deleteManagedCover(ctx, editReleaseCoverUri)
                            }
                            editReleaseCoverUri = savedUri
                        } else {
                            runCatching { File(Uri.parse(savedUri).path.orEmpty()).delete() }
                        }
                    }.onFailure { error ->
                        coverImportError = error.message ?: "The selected artwork could not be imported."
                    }
                }
            }
        }
    }

    val newProjectCoverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null && !newProjectCoverBusy) {
            newProjectCoverBusy = true
            newProjectCoverError = null
            backupExecutor.execute {
                val imported = runCatching {
                    val mimeType = ctx.contentResolver.getType(uri).orEmpty().lowercase()
                    if (mimeType !in setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")) throw IllegalArgumentException("Choose a JPG, PNG, WebP, or GIF image.")
                    val extension = when (mimeType) {
                        "image/jpeg", "image/jpg" -> "jpg"
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        "image/gif" -> "gif"
                        else -> "img"
                    }
                    val directory = File(ctx.filesDir, "creatz_images").apply { mkdirs() }
                    val temporary = File.createTempFile("new_cover_", ".$extension", directory)
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            temporary.outputStream().buffered().use { output ->
                                val buffer = ByteArray(16 * 1024)
                                var totalBytes = 0L
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    totalBytes += count
                                    if (totalBytes > 25L * 1024 * 1024) throw IllegalArgumentException("Artwork must be 25 MB or smaller.")
                                    output.write(buffer, 0, count)
                                }
                            }
                        } ?: throw IllegalStateException("The selected image could not be opened.")
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(temporary.absolutePath, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > 12000 || bounds.outHeight > 12000) throw IllegalArgumentException("The selected image is invalid or exceeds 12,000 pixels on one side.")
                        val destination = File(directory, "cover_${System.currentTimeMillis()}_${temporary.nameWithoutExtension}.$extension")
                        if (!temporary.renameTo(destination)) throw IllegalStateException("The image could not be saved to CREATZ storage.")
                        Uri.fromFile(destination).toString()
                    } catch (error: Exception) {
                        temporary.delete()
                        throw error
                    }
                }
                mainHandler.post {
                    newProjectCoverBusy = false
                    imported.onSuccess {
                        if (newProjectCoverUri.isNotBlank()) deleteManagedCover(ctx, newProjectCoverUri)
                        newProjectCoverUri = it
                    }.onFailure {
                        newProjectCoverError = it.message ?: "The selected artwork could not be imported."
                    }
                }
            }
        }
    }

    val metadataSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mpeg")
    ) { destination: Uri? ->
        val tempFile = pendingMetadataFile
        val sourceUri = pendingMetadataUri
        if (destination != null && tempFile != null && sourceUri != null) {
            metadataBusy = true
            backupExecutor.execute {
                val result = runCatching {
                    ctx.contentResolver.openOutputStream(destination, "w")?.use { output ->
                        tempFile.inputStream().buffered().use { input -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Could not create the edited MP3 file.")
                }
                mainHandler.post {
                    metadataBusy = false
                    result.onSuccess {
                        runCatching {
                            ctx.contentResolver.takePersistableUriPermission(
                                destination, Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        updateDemo(sourceUri) { it.copy(uri = destination.toString()) }
                        showMetadataEditor = false
                        metadataError = null
                    }.onFailure {
                        metadataError = "Could not save the edited copy: ${it.message ?: "unknown error"}"
                    }
                    tempFile.delete()
                    pendingMetadataFile = null
                    pendingMetadataUri = null
                }
            }
        } else {
            tempFile?.delete()
            pendingMetadataFile = null
            pendingMetadataUri = null
        }
    }

    val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val projectIndex = opened
        val trackIndex = editingTrack
        if (uri != null && projectIndex in projects.indices && trackIndex in projects[projectIndex].songs.indices) {
            lyricsImportBusy = true
            lyricsImportError = null
            backupExecutor.execute {
                val result = runCatching {
                    val displayName = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        .orEmpty()
                    val content = ctx.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count > 0) {
                                if (bytes.size() + count > 1_048_576) {
                                    throw IllegalStateException("Lyrics file is larger than 1 MB.")
                                }
                                bytes.write(buffer, 0, count)
                            }
                        }
                        String(bytes.toByteArray(), Charsets.UTF_8)
                    } ?: throw IllegalStateException("Could not read this lyrics file.")
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    val format = when {
                        extension == "lrc" || Regex("(?m)^\\s*\\[\\d{1,2}:\\d{2}").containsMatchIn(content) -> "LRC"
                        extension in listOf("ttml", "ttlm", "xml") || content.contains("<tt", ignoreCase = true) -> "TTML"
                        else -> "Plain Text"
                    }
                    Triple(content, format, displayName)
                }
                mainHandler.post {
                    lyricsImportBusy = false
                    result.onSuccess { (content, format, displayName) ->
                        val project = projects[projectIndex]
                        val song = project.songs[trackIndex]
                        projects = projects.toMutableList().also { list ->
                            list[projectIndex] = project.copy(songs = project.songs.toMutableList().also { songs ->
                                songs[trackIndex] = song.copy(lyrics = content, lyricsFormat = format, lyricsFileName = displayName)
                            })
                        }
                        trackLyrics = content
                        trackLyricsFormat = format
                        trackLyricsFileName = displayName
                        save()
                    }.onFailure {
                        lyricsImportError = it.message ?: "Could not import lyrics."
                    }
                }
            }
        }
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
            if (autoAnalyze) startAnalysis(uri.toString(), showDialog = false)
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
                Column {
                    val activeDemo = projects.asSequence().flatMap { project ->
                        project.songs.asSequence().flatMap { song ->
                            song.demos.asSequence().map { demo -> Triple(project, song, demo) }
                        }
                    }.firstOrNull { it.third.uri == activeDemoUri }
                    if (activeDemo != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp).animateContentSize(tween(240)), 
                            color = Color(0xFF211E26),
                            shape = RoundedCornerShape(20.dp),
                            tonalElevation = 5.dp,
                            shadowElevation = 5.dp
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable { selectedPlayerUri = activeDemo.third.uri }
                                        .padding(start = 11.dp, end = 8.dp, top = 10.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(48.dp).background(Color(0xFF3A2933), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (activeDemo.first.coverUri.isNotBlank()) CoverArt(activeDemo.first.coverUri, Modifier.fillMaxSize())
                                        else Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(24.dp))
                                    }
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Text(
                                            activeDemo.third.name,
                                            maxLines = 1,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                        Text(
                                            "CREATZ Studio  ·  ${activeDemo.first.name}",
                                            maxLines = 1,
                                            color = muted,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                    }
                                    IconButton(onClick = { playDemo(activeDemo.third.uri) }) {
                                        AnimatedContent(
                                            targetState = playingUri == activeDemo.third.uri,
                                            transitionSpec = { (fadeIn(tween(130)) + scaleIn(initialScale = 0.75f, animationSpec = tween(170))) togetherWith (fadeOut(tween(90)) + scaleOut(targetScale = 0.75f, animationSpec = tween(130))) },
                                            label = "mini-player-play-pause"
                                        ) { isPlaying ->
                                            Icon(
                                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (isPlaying) "Pause" else "Play",
                                                tint = Color.White,
                                                modifier = Modifier.size(27.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { selectedPlayerUri = activeDemo.third.uri }) {
                                        Icon(Icons.Default.OpenInFull, contentDescription = "Open full player", tint = muted)
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { if (playerDuration > 0) (playerPosition.toFloat() / playerDuration).coerceIn(0f, 1f) else 0f },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                    color = accent,
                                    trackColor = Color(0xFF39333D)
                                )
                            }
                        }
                    }
                    NavigationBar(containerColor = card) {
                    listOf("Home", "CREATZ", "Library", "Settings").forEachIndexed { i, label ->
                        val targetPage = when (i) { 0 -> 0; 1 -> 1; 2 -> 2; else -> 4 }
                        val icon = when (i) {
                            0 -> Icons.Default.Home
                            1 -> Icons.Default.Album
                            2 -> Icons.Default.LibraryMusic
                            else -> Icons.Default.Settings
                        }
                        NavigationBarItem(
                            selected = page == targetPage || (targetPage == 4 && page == 5),
                            onClick = { page = targetPage; opened = -1; selectedTrack = -1 },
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
                }
            },
            floatingActionButton = {
                if (page == 1) {
                    FloatingActionButton(
                        onClick = { projectKind = "Album"; showDialog = true },
                        containerColor = accent
                    ) { Icon(Icons.Default.Add, "Create release") }
                }
            }
        ) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad)
                    .animateContentSize(tween(260))
                    .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)
            ) {
                if (projectDataCorrupt) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        color = Color(0xFF4A321B),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Project data needs recovery", color = Color.White, fontWeight = FontWeight.Bold)
                            Text(
                                "CREATZ found unreadable project data and preserved the original data. Saving is paused to prevent overwriting it. Export a recovery copy before trying to restore a backup.",
                                color = Color(0xFFFFE0B2),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = {
                                    corruptExportStatus = null
                                    exportCorruptDataLauncher.launch("CREATZ-project-recovery.json")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accent)
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Export recovery copy")
                            }
                            corruptExportStatus?.let {
                                Text(it, color = Color.White, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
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
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 22.dp)) {
                            Text("YOUR STUDIO", color = accent, style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            Text("Make something\nthat feels like you.", style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold, lineHeight = 38.sp)
                            Text("Every sound starts somewhere. Keep it here.", color = muted,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        Surface(modifier = Modifier.fillMaxWidth(), color = Color(0xFF251D29),
                            shape = RoundedCornerShape(26.dp)) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("START A NEW RELEASE", color = accent, style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                        Text("What are we making?", color = Color.White, style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp))
                                    }
                                    Icon(Icons.Default.GraphicEq, null, tint = accent, modifier = Modifier.size(34.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = { projectKind = "Album"; showDialog = true }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Album, null); Spacer(Modifier.width(6.dp)); Text("Album")
                                    }
                                    OutlinedButton(onClick = { projectKind = "Single"; showDialog = true }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.MusicNote, null); Spacer(Modifier.width(6.dp)); Text("Single")
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Heading("Your projects")
                            TextButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }) { Text("See all", color = accent) }
                        }
                        val totalTracks = projects.sumOf { it.songs.size }
                        val totalDemos = projects.sumOf { release -> release.songs.sumOf { it.demos.size } }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("RELEASES" to projects.size.toString(), "TRACKS" to totalTracks.toString(),
                                "DEMOS" to totalDemos.toString()).forEach { item ->
                                Surface(Modifier.weight(1f), color = card, shape = RoundedCornerShape(17.dp)) {
                                    Column(Modifier.padding(vertical = 14.dp, horizontal = 12.dp)) {
                                        Text(item.first, color = muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        Text(item.second, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Heading("Recently worked on")
                        if (projects.isEmpty()) {
                            Surface(Modifier.fillMaxWidth(), color = card, shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.LibraryMusic, null, tint = accent, modifier = Modifier.size(30.dp))
                                    Text("Your first idea belongs here", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    Text("Create an Album or Single above. Your projects and demos will stay organized in Library.",
                                        color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        projects.take(3).forEachIndexed { i, p ->
                            ProjectRow(
                                p,
                                i,
                                onClick = { opened = i; selectedTrack = -1; page = 2 },
                                onLongClick = { infoProjectIndex = i }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.LibraryMusic, null); Spacer(Modifier.width(8.dp)); Text("Open Library")
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    1 -> {
                        Text("CREATE", color = accent, style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("A new world\nbegins with one idea.", style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold, lineHeight = 38.sp, modifier = Modifier.padding(top = 8.dp))
                        Text("Choose the format. Shape the sound. Build your release.", color = muted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
                        Surface(Modifier.fillMaxWidth(), color = Color(0xFF251D29), shape = RoundedCornerShape(24.dp)) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("CHOOSE YOUR FORMAT", color = accent, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Surface(Modifier.weight(1f).clickable { projectKind = "Album"; showDialog = true },
                                        color = card, shape = RoundedCornerShape(18.dp)) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Default.Album, null, tint = accent, modifier = Modifier.size(30.dp))
                                            Text("Album", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                            Text("A collection of tracks, one bigger story.", color = muted, style = MaterialTheme.typography.bodySmall)
                                            Text("CREATE ALBUM  →", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Surface(Modifier.weight(1f).clickable { projectKind = "Single"; showDialog = true },
                                        color = card, shape = RoundedCornerShape(18.dp)) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(30.dp))
                                            Text("Single", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                            Text("One track. One focused moment.", color = muted, style = MaterialTheme.typography.bodySmall)
                                            Text("CREATE SINGLE  →", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(26.dp))
                        Heading("THE CREATION FLOW")
                        listOf(
                            "01" to ("Build your release" to "Name your project, choose its genre and define the concept."),
                            "02" to ("Shape each song" to "Set the track stage, BPM, key, lyrics and production notes."),
                            "03" to ("Collect every version" to "Add demos, compare A/B and keep the creative process together.")
                        ).forEach { step ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).background(card, RoundedCornerShape(18.dp)).padding(16.dp),
                                verticalAlignment = Alignment.Top) {
                                Text(step.first, color = accent, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(step.second.first, fontWeight = FontWeight.Bold)
                                    Text(step.second.second, color = muted, style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                        TextButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }) {
                            Icon(Icons.Default.LibraryMusic, null); Spacer(Modifier.width(8.dp)); Text("Open Library")
                        }
                    }
                    2 -> {
                        if (opened !in projects.indices) {
                            Text("Library", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text("All your projects, from first idea to final version.", color = muted,
                                modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
                            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("All", "Albums", "Singles").forEach { filter ->
                                    FilterChip(selected = projectFilter == filter, onClick = { projectFilter = filter }, label = { Text(filter) })
                                }
                            }
                            OutlinedTextField(
                                value = searchQuery, onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                placeholder = { Text("Search projects, tracks or concepts") },
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                trailingIcon = { if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, "Clear search") } },
                                singleLine = true
                            )
                            val query = searchQuery.trim()
                            val filteredProjects = projects.withIndex().filter { (_, project) ->
                                (projectFilter == "All" || (projectFilter == "Albums" && project.kind == "Album") ||
                                    (projectFilter == "Singles" && project.kind == "Single")) &&
                                    (query.isBlank() ||
                                        listOf(project.name, project.genre, project.concept).any { it.contains(query, ignoreCase = true) } ||
                                        project.songs.any { song ->
                                            listOf(song.name, song.genre, song.status, song.musicalKey, song.lyrics, song.productionNotes)
                                                .any { it.contains(query, ignoreCase = true) }
                                        })
                            }
                            if (projects.isEmpty()) Placeholder("Your Library is empty", "Create an Album or Single in CREATZ. Every project will appear here automatically.")
                            else if (filteredProjects.isEmpty()) Placeholder("No matching projects", "Try another title, track name or concept.")
                            filteredProjects.forEach { (i, project) ->
                                ProjectRow(
                                    project,
                                    i,
                                    onClick = { opened = i; selectedTrack = -1; searchQuery = "" },
                                    onLongClick = { infoProjectIndex = i }
                                )
                            }
                            val projectInfo = projects.getOrNull(infoProjectIndex)
                            if (projectInfo != null) {
                                AlertDialog(
                                    onDismissRequest = { infoProjectIndex = -1 },
                                    title = { Text("Project info") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                CoverArt(projectInfo.coverUri, Modifier.size(68.dp))
                                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                                    Text(projectInfo.name, fontWeight = FontWeight.Bold)
                                                    Text(projectInfo.kind, color = accent, style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                            Text("Genre  ·  ${projectInfo.genre.ifBlank { "Not set" }}")
                                            Text("Stage  ·  ${projectInfo.stage}")
                                            Text("Tracks  ·  ${projectInfo.songs.size}")
                                            Text("Demos  ·  ${projectInfo.songs.sumOf { it.demos.size }}")
                                            if (projectInfo.concept.isNotBlank()) {
                                                Text("Concept", fontWeight = FontWeight.SemiBold)
                                                Text(projectInfo.concept, color = muted)
                                            }
                                            if (projectInfo.songs.isNotEmpty()) {
                                                Text("Tracklist", fontWeight = FontWeight.SemiBold)
                                                projectInfo.songs.forEachIndexed { index, song ->
                                                    Text("${index + 1}. ${song.name}  ·  ${song.status}", color = muted)
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            pendingDeleteProject = infoProjectIndex
                                            infoProjectIndex = -1
                                        }) { Text("Delete project", color = Color(0xFFFF7A7A)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { infoProjectIndex = -1 }) { Text("Close") }
                                    },
                                    containerColor = card,
                                    titleContentColor = Color.White,
                                    textContentColor = Color.White
                                )
                            }
                            val projectPendingDeletion = projects.getOrNull(pendingDeleteProject)
                            if (projectPendingDeletion != null) {
                                AlertDialog(
                                    onDismissRequest = { pendingDeleteProject = -1 },
                                    title = { Text("Delete project?") },
                                    text = {
                                        Text("Delete “${projectPendingDeletion.name}” from your Library? This removes the project and its saved details. Audio files you originally selected are not deleted.")
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            val deletedProject = projectPendingDeletion
                                            val deletedDemoUris = deletedProject.songs.flatMap { it.demos }.map { it.uri }.toSet()
                                            if (activeDemoUri?.let { it in deletedDemoUris } == true) stopPlayback()
                                            if (selectedPlayerUri?.let { it in deletedDemoUris } == true) selectedPlayerUri = null
                                            if (compareA?.let { it in deletedDemoUris } == true) compareA = null
                                            if (compareB?.let { it in deletedDemoUris } == true) compareB = null
                                            projects = projects.filterIndexed { index, _ -> index != pendingDeleteProject }
                                            save()
                                            if (deletedProject.coverUri.isNotBlank() &&
                                                projects.none { it.coverUri == deletedProject.coverUri }) {
                                                deleteManagedCover(ctx, deletedProject.coverUri)
                                            }
                                            pendingDeleteProject = -1
                                        }) { Text("Delete", color = Color(0xFFFF7A7A)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { pendingDeleteProject = -1 }) { Text("Cancel") }
                                    },
                                    containerColor = card,
                                    titleContentColor = Color.White,
                                    textContentColor = muted
                                )
                            }
                        } else {
                            val project = projects[opened]
                            if (selectedTrack in project.songs.indices) {
                                val song = project.songs[selectedTrack]
                                TextButton(onClick = { selectedTrack = -1 }) {
                                    Icon(Icons.Default.ArrowBack, null); Spacer(Modifier.width(6.dp)); Text(project.name)
                                }
                                LaunchedEffect(opened, selectedTrack) {
                                    val currentSong = projects.getOrNull(opened)?.songs?.getOrNull(selectedTrack)
                                    if (currentSong != null) {
                                        trackGenre = currentSong.genre
                                        trackBpm = currentSong.bpm
                                        trackKey = currentSong.musicalKey
                                        trackLyrics = currentSong.lyrics
                                        trackLyricsFormat = currentSong.lyricsFormat
                                        trackLyricsFileName = currentSong.lyricsFileName
                                        trackProductionNotes = currentSong.productionNotes
                                        trackStatus = currentSong.status
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArt(project.coverUri, Modifier.size(104.dp), animate = true)
                                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                        Text("NOW WORKING ON", color = accent, style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                        Text(song.name, style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp))
                                        Text(project.name, color = muted, style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    PlayerInfoTile(Modifier.weight(1f), "BPM", song.bpm.ifBlank { "—" })
                                    PlayerInfoTile(Modifier.weight(1f), "KEY", song.musicalKey.ifBlank { "—" })
                                    PlayerInfoTile(Modifier.weight(1f), "STAGE", song.status)
                                }
                                Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        editingTrack = selectedTrack
                                        trackGenre = song.genre; trackBpm = song.bpm; trackKey = song.musicalKey
                                        trackLyrics = song.lyrics; trackLyricsFormat = song.lyricsFormat
                                        trackLyricsFileName = song.lyricsFileName; trackProductionNotes = song.productionNotes
                                        trackStatus = song.status; lyricsImportError = null; showTrackEditor = true
                                    }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Edit, null); Spacer(Modifier.width(6.dp)); Text("Song details")
                                    }
                                    Button(onClick = { audioPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add demo")
                                    }
                                }
                                Heading("Demo Versions")
                                if (song.demos.isEmpty()) Placeholder("No demos yet", "Add an audio file to start building versions of this song.")
                                song.demos.forEachIndexed { versionIndex, demo ->
                                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)
                                        .background(card, RoundedCornerShape(16.dp)).padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.AudioFile, null, tint = accent, modifier = Modifier.size(22.dp))
                                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                                Text(demo.name, fontWeight = FontWeight.SemiBold)
                                                Text("Version ${versionIndex + 1}" + if (demo.note.isNotBlank()) " · ${demo.note}" else "",
                                                    color = muted, style = MaterialTheme.typography.bodySmall)
                                            }
                                            IconButton(onClick = { playDemo(demo.uri) }) {
                                                Icon(if (playingUri == demo.uri) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                    if (playingUri == demo.uri) "Pause demo" else "Play demo", tint = accent)
                                            }
                                            IconButton(onClick = { updateDemo(demo.uri) { it.copy(favorite = !it.favorite) } }) {
                                                Icon(if (demo.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                    "Toggle favorite", tint = if (demo.favorite) accent else muted)
                                            }
                                            IconButton(onClick = {
                                                editingUri = demo.uri; editName = demo.name; editNote = demo.note; showDemoEditor = true
                                            }) { Icon(Icons.Default.MoreHoriz, "Edit demo", tint = muted) }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = { compareA = demo.uri }, modifier = Modifier.weight(1f)) {
                                                Text(if (compareA == demo.uri) "✓ Set A" else "Set A")
                                            }
                                            OutlinedButton(onClick = { compareB = demo.uri }, modifier = Modifier.weight(1f)) {
                                                Text(if (compareB == demo.uri) "✓ Set B" else "Set B")
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = { startAnalysis(demo.uri) }, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Default.GraphicEq, null); Spacer(Modifier.width(5.dp)); Text("Key & BPM")
                                            }
                                            TextButton(onClick = { startMetadataEdit(demo.uri) }, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Default.Edit, null); Spacer(Modifier.width(5.dp)); Text("Edit tags")
                                            }
                                        }
                                        when (analysisStates[demo.uri]) {
                                            "Analyzing…" -> Text("Analyzing key & BPM…", color = muted, style = MaterialTheme.typography.labelSmall)
                                            "Ready" -> analysisResults[demo.uri]?.let { result ->
                                                Text("${result.keyLabel}  •  ${result.bpm} BPM" +
                                                    if (showConfidence) "  •  Key ${result.keyConfidence}% / BPM ${result.bpmConfidence}%" else "",
                                                    color = accent, style = MaterialTheme.typography.labelMedium)
                                            }
                                            null -> Unit
                                            else -> Text("Analysis unavailable: ${analysisStates[demo.uri]}", color = muted, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                if (compareA != null || compareB != null) {
                                    Surface(color = card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(14.dp)) {
                                            Text("A/B COMPARISON", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Text("A: ${song.demos.firstOrNull { it.uri == compareA }?.name ?: "Choose a version"}", color = muted)
                                            Text("B: ${song.demos.firstOrNull { it.uri == compareB }?.name ?: "Choose another version"}", color = muted)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(onClick = { compareA?.let { playDemo(it) } }, enabled = song.demos.any { it.uri == compareA }, modifier = Modifier.weight(1f)) { Text("Play A") }
                                                OutlinedButton(onClick = { compareB?.let { playDemo(it) } }, enabled = song.demos.any { it.uri == compareB }, modifier = Modifier.weight(1f)) { Text("Play B") }
                                            }
                                        }
                                    }
                                }
                                if (playbackMessage != null) Text(playbackMessage!!, color = accent, style = MaterialTheme.typography.bodySmall)
                            } else {
                                TextButton(onClick = { opened = -1; selectedTrack = -1 }) {
                                    Icon(Icons.Default.ArrowBack, null); Spacer(Modifier.width(6.dp)); Text("All projects")
                                }
                                LaunchedEffect(opened) { moodboardText = projects.getOrNull(opened)?.moodboard.orEmpty() }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CoverArt(project.coverUri, Modifier.size(148.dp), animate = true)
                                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                            Text(project.kind.uppercase(), color = accent,
                                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp)
                                            Text(project.name, style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                                            Text(project.genre.ifBlank { "Genre not set" }, color = muted,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(top = 5.dp))
                                            Text("${project.songs.size} ${if (project.kind == "Single") "track" else "tracks"}",
                                                color = muted, style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(top = 3.dp))
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Surface(color = Color(0xFF2A202A), shape = RoundedCornerShape(50)) {
                                            Text("Stage · ${project.stage}", color = accent,
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                                        }
                                        TextButton(onClick = {
                                            editReleaseName = project.name; editReleaseGenre = project.genre
                                            editReleaseDescription = project.concept; editReleaseCoverUri = project.coverUri
                                            editOriginalCoverUri = project.coverUri
                                            coverImportError = null
                                            editReleaseStage = project.stage; showEditz = true
                                        }) { Text("Edit project", color = accent, fontWeight = FontWeight.Bold) }
                                    }
                                }
                                Spacer(Modifier.height(24.dp))
                                Heading(if (project.kind == "Single") "Single Track" else "Track List")
                                if (project.songs.isEmpty()) Placeholder("No tracks yet", "Add a track to start collecting demo versions.")
                                project.songs.forEachIndexed { index, track ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(bottom = 9.dp).background(card, RoundedCornerShape(16.dp))
                                            .clickable { selectedTrack = index }.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${index + 1}".padStart(2, '0'), color = accent, fontWeight = FontWeight.Bold)
                                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                            Text(track.name, fontWeight = FontWeight.SemiBold)
                                            Text("${track.demos.size} demo(s)  ·  ${track.status}", color = muted, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Icon(Icons.Default.ChevronRight, null, tint = muted)
                                    }
                                }
                                if (project.kind != "Single") {
                                    OutlinedTextField(songName, { songName = it }, modifier = Modifier.fillMaxWidth(),
                                        label = { Text("New track title") }, singleLine = true)
                                    Button(onClick = {
                                        if (songName.isNotBlank() && opened in projects.indices) {
                                            val current = projects[opened]
                                            projects = projects.toMutableList().also { it[opened] = current.copy(songs = current.songs + Song(songName.trim())) }
                                            songName = ""; save()
                                        }
                                    }, modifier = Modifier.padding(top = 10.dp)) {
                                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add track")
                                    }
                                }
                            }
                        }
                    }
                    4 -> {
                        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Make CREATZ work the way you create.", color = muted,
                            modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                        Heading("Audio analysis")
                        SettingPreference("Auto Detect Key & BPM",
                            "Analyze each audio file as soon as it is added.", autoAnalyze) {
                            autoAnalyze = it
                            prefs.edit().putBoolean("setting_auto_analyze", it).apply()
                        }
                        SettingPreference("Show analysis confidence",
                            "Display estimated confidence with Key and BPM.", showConfidence) {
                            showConfidence = it
                            prefs.edit().putBoolean("setting_show_confidence", it).apply()
                        }
                        Spacer(Modifier.height(12.dp))
                        Heading("Playback")
                        SettingPreference("Open full player when playing a demo",
                            "Open Now Playing when you tap a demo's play button.", autoOpenPlayer) {
                            autoOpenPlayer = it
                            prefs.edit().putBoolean("setting_auto_open_player", it).apply()
                        }
                        Spacer(Modifier.height(12.dp))
                        Heading("Storage & backup")
                        Placeholder("Your files stay yours",
                            "Key & BPM analysis does not modify original audio. Metadata editing creates a separate edited MP3 copy.")
                        Button(
                            onClick = { backupLauncher.launch("CREATZ-Backup-${System.currentTimeMillis()}.zip") },
                            enabled = !backupBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Archive, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Create full backup")
                        }
                        OutlinedButton(
                            onClick = { showRestoreConfirm = true },
                            enabled = !backupBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Restore, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Restore from backup")
                        }
                        if (backupBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                        backupMessage?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp)) }
                        Spacer(Modifier.height(12.dp))
                        Heading("Community")
                        OutlinedButton(
                            onClick = { page = 5 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.NewReleases, null, tint = accent)
                            Spacer(Modifier.width(10.dp))
                            Text("What's New", modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ChevronRight, null, tint = muted)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DISCORD_INVITE_URL)))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                Modifier.size(34.dp).background(Color(0xFF5865F2), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Forum, contentDescription = "Discord community", tint = Color.White)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                Text("Join our Discord")
                                Text("Chat with the CREATZ community", color = muted,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Default.OpenInNew, null, tint = muted)
                        }
                        Spacer(Modifier.height(12.dp))
                        Heading("About")
                        Column(Modifier.fillMaxWidth().background(card, RoundedCornerShape(16.dp)).padding(16.dp)) {
                            Text("CREATZ", fontWeight = FontWeight.Bold, color = accent)
                            Text("Music Idea Studio • 0.1-demo", color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                            Text("Offline-first • Local library", color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    5 -> {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { page = 4 }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back to Settings")
                            }
                            Text("What's New", style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold)
                        }
                        Text("CREATZ 0.1 • Preview updates", color = accent,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(bottom = 18.dp))
                        Heading("Studio & library")
                        Placeholder("Project information",
                            "Long-press a project in the Library to view its details, tracklist, stages and demo count.")
                        Placeholder("Safer project deletion",
                            "Review project information first, then confirm before deleting. Original audio files are kept.")
                        Placeholder("Artwork controls",
                            "Add artwork when creating an Album or Single, replace it later, or remove it. Artwork is stored inside CREATZ.")
                        Heading("Listening experience")
                        Placeholder("Full-screen lyrics",
                            "Open lyrics in a dedicated reading view, with playback-follow support.")
                        Placeholder("Player refinements",
                            "Updated mini-player and full player layouts, animated play controls and smoother screen transitions.")
                        Heading("Coming next")
                        Placeholder("Animated artwork",
                            "Animated album artwork is still being developed and tested. Static artwork remains the supported option for now.")
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DISCORD_INVITE_URL)))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Forum, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Join the CREATZ Discord")
                        }
                    }
                }
            }
        }
        if (showEditz && opened in projects.indices) {
            val release = projects[opened]
            AlertDialog(
                onDismissRequest = { showEditz = false },
                title = { Text("Edit release · Editz") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(editReleaseName, { editReleaseName = it }, label = { Text("${release.kind} title") }, singleLine = true)
                        OutlinedTextField(editReleaseGenre, { editReleaseGenre = it }, label = { Text("Genre") }, singleLine = true)
                        OutlinedTextField(editReleaseDescription, { editReleaseDescription = it }, label = { Text("Description") }, minLines = 3)
                        Text("RELEASE STAGE", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            releaseStages.forEach { stage ->
                                FilterChip(
                                    selected = editReleaseStage == stage,
                                    onClick = { editReleaseStage = stage },
                                    label = { Text(stage) }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !coverImportBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Image, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (editReleaseCoverUri.isBlank()) "Add album artwork" else "Change album artwork")
                        }
                        Text("Choose an image from your device's photo library. CREATZ saves a private copy so the cover remains available after reopening the app.", color = muted, style = MaterialTheme.typography.bodySmall)
                        if (editReleaseCoverUri.isNotBlank()) {
                            TextButton(onClick = { editReleaseCoverUri = "" }, enabled = !coverImportBusy) {
                                Text("Remove artwork")
                            }
                        }
                        if (coverImportBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        coverImportError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = {
                    TextButton(enabled = !coverImportBusy, onClick = {
                        if (opened in projects.indices && editReleaseName.isNotBlank()) {
                            projects = projects.toMutableList().also { list ->
                                list[opened] = list[opened].copy(
                                    name = editReleaseName.trim(),
                                    genre = editReleaseGenre.trim(),
                                    concept = editReleaseDescription.trim(),
                                    coverUri = editReleaseCoverUri,
                                    stage = editReleaseStage
                                )
                            }
                            save()
                            if (editOriginalCoverUri != editReleaseCoverUri &&
                                projects.none { it.coverUri == editOriginalCoverUri } &&
                                editOriginalCoverUri.isNotBlank()) {
                                deleteManagedCover(ctx, editOriginalCoverUri)
                            }
                        }
                        showEditz = false
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = {
                    if (editReleaseCoverUri != editOriginalCoverUri && editReleaseCoverUri.isNotBlank()) {
                        deleteManagedCover(ctx, editReleaseCoverUri)
                    }
                    editReleaseCoverUri = editOriginalCoverUri
                    showEditz = false
                }) { Text("Cancel") } }
            )
        }
        if (showRestoreConfirm) {
            AlertDialog(
                onDismissRequest = { showRestoreConfirm = false },
                title = { Text("Replace current library?") },
                text = {
                    Text("Restoring a backup replaces the albums and tracks currently stored in CREATZ. Create a backup first if you want to keep the current version.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        showRestoreConfirm = false
                        restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                    }) { Text("Choose backup") }
                },
                dismissButton = {
                    TextButton(onClick = { showRestoreConfirm = false }) { Text("Cancel") }
                }
            )
        }
        if (selectedPlayerUri != null) {
            val allDemos = projects.flatMap { project ->
                project.songs.flatMap { song ->
                    song.demos.map { demo -> Triple(project, song, demo) }
                }
            }
            val currentIndex = allDemos.indexOfFirst { it.third.uri == selectedPlayerUri }
            val current = allDemos.getOrNull(currentIndex)
            Dialog(
                onDismissRequest = {
                    showFullLyrics = false
                    selectedPlayerUri = null
                },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.96f).padding(horizontal = 7.dp, vertical = 5.dp).animateContentSize(tween(300)), 
                    shape = RoundedCornerShape(30.dp),
                    color = Color(0xFF151319)
                ) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(horizontal = 25.dp, vertical = 17.dp).animateContentSize(tween(260)), 
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                showFullLyrics = false
                                selectedPlayerUri = null
                            }) {
                                Icon(Icons.Default.KeyboardArrowDown, "Minimize player", tint = Color.White)
                            }
                            Spacer(Modifier.weight(1f))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("NOW PLAYING", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text("CREATZ PLAYER", color = muted, style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.size(48.dp))
                        }
                        Spacer(Modifier.height(18.dp))
                        if (current != null) {
                            val artworkScale by animateFloatAsState(
                                targetValue = if (playingUri == current.third.uri) 1.018f else 1f,
                                animationSpec = tween(durationMillis = 850),
                                label = "now-playing-artwork-scale"
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                shape = RoundedCornerShape(26.dp),
                                color = Color(0xFF28222D),
                                shadowElevation = 14.dp
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer {
                                        scaleX = artworkScale
                                        scaleY = artworkScale
                                    }.animateContentSize(tween(300)), 
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (current.first.coverUri.isNotBlank()) {
                                        CoverArt(current.first.coverUri, Modifier.fillMaxSize(), animate = true)
                                    } else {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.Album, null, tint = Color(0xFFE3B6C9), modifier = Modifier.size(100.dp))
                                            Text("CREATZ", color = Color(0xFFE3B6C9), fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(27.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        current.third.name,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 2
                                    )
                                    Text(
                                        "CREATZ Studio",
                                        color = Color(0xFFE0B5C7),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(top = 5.dp),
                                        maxLines = 1
                                    )
                                    Text(
                                        current.first.name,
                                        color = muted,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 2.dp),
                                        maxLines = 1
                                    )
                                }
                                Icon(Icons.Default.GraphicEq, "Audio playback", tint = accent, modifier = Modifier.size(27.dp))
                            }
                            Spacer(Modifier.height(24.dp))
                            Slider(
                                value = (if (isSeeking) seekPreviewPosition else playerPosition)
                                    .coerceIn(0, playerDuration.coerceAtLeast(1)).toFloat(),
                                onValueChange = { value ->
                                    isSeeking = true
                                    seekPreviewPosition = value.toInt()
                                },
                                onValueChangeFinished = {
                                    val target = seekPreviewPosition.coerceIn(0, playerDuration.coerceAtLeast(0))
                                    runCatching { player?.seekTo(target.toLong()) }
                                    playerPosition = target
                                    isSeeking = false
                                },
                                valueRange = 0f..playerDuration.coerceAtLeast(1).toFloat(),
                                enabled = playerDuration > 0,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = Color(0xFF403844)
                                )
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                val displayedPosition = if (isSeeking) seekPreviewPosition else playerPosition
                                Text(formatPlayerTime(displayedPosition), color = muted, style = MaterialTheme.typography.labelSmall)
                                Text(
                                    if (playerDuration > 0) "-${formatPlayerTime((playerDuration - displayedPosition).coerceAtLeast(0))}" else "--:--",
                                    color = muted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        allDemos.getOrNull(currentIndex - 1)?.let {
                                            selectedPlayerUri = it.third.uri
                                            playDemo(it.third.uri)
                                        }
                                    },
                                    enabled = currentIndex > 0,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, "Previous demo", modifier = Modifier.size(35.dp),
                                        tint = if (currentIndex > 0) Color.White else muted)
                                }
                                FilledIconButton(
                                    onClick = { playDemo(current.third.uri) },
                                    modifier = Modifier.size(76.dp),
                                    shape = RoundedCornerShape(26.dp),
                                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent)
                                ) {
                                    AnimatedContent(
                                        targetState = playingUri == current.third.uri,
                                        transitionSpec = { (fadeIn(tween(140)) + scaleIn(initialScale = 0.72f, animationSpec = tween(180))) togetherWith (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f, animationSpec = tween(140))) },
                                        label = "play-pause-icon"
                                    ) { isPlaying ->
                                        Icon(
                                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isPlaying) "Pause" else "Play",
                                            modifier = Modifier.size(42.dp), tint = Color.White
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        allDemos.getOrNull(currentIndex + 1)?.let {
                                            selectedPlayerUri = it.third.uri
                                            playDemo(it.third.uri)
                                        }
                                    },
                                    enabled = currentIndex >= 0 && currentIndex < allDemos.lastIndex,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, "Next demo", modifier = Modifier.size(35.dp),
                                        tint = if (currentIndex >= 0 && currentIndex < allDemos.lastIndex) Color.White else muted)
                                }
                            }
                            Spacer(Modifier.height(27.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val result = analysisResults[current.third.uri]
                                PlayerInfoTile(
                                    Modifier.weight(1f),
                                    "KEY",
                                    result?.keyLabel ?: current.second.musicalKey.ifBlank {
                                        if (analysisStates[current.third.uri] == "Analyzing…") "Scanning…" else "—"
                                    }
                                )
                                PlayerInfoTile(
                                    Modifier.weight(1f),
                                    "BPM",
                                    result?.bpm?.toString() ?: current.second.bpm.ifBlank { "—" }
                                )
                            }
                            val lyricLines = remember(current.second.lyrics, current.second.lyricsFormat) {
                                LyricsParser.parse(current.second.lyrics, current.second.lyricsFormat)
                                    .filter { it.text.isNotBlank() }
                            }
                            val activeLyricIndex = lyricLines.indexOfLast { line ->
                                line.startMs != null && line.startMs <= playerPosition.toLong()
                            }
                            if (current.second.lyrics.isNotBlank()) {
                                Spacer(Modifier.height(24.dp))
                                Column(
                                    Modifier.fillMaxWidth().background(Color(0xFF211E26), RoundedCornerShape(20.dp)).padding(18.dp)
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("LYRICS", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        TextButton(
                                            onClick = { showFullLyrics = true },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text("Full lyrics", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                            Icon(Icons.Default.ChevronRight, null, tint = accent, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    if (lyricLines.isEmpty()) {
                                        Text("No readable lyric lines found.", color = muted)
                                    } else {
                                        val previewStart = if (activeLyricIndex >= 0) (activeLyricIndex - 1).coerceAtLeast(0) else 0
                                        val previewEnd = minOf(lyricLines.size, previewStart + 3)
                                        lyricLines.subList(previewStart, previewEnd).forEachIndexed { offset, line ->
                                            val index = previewStart + offset
                                            val isActive = line.startMs != null && index == activeLyricIndex
                                            Text(
                                                line.text,
                                                color = if (isActive) Color.White else Color.White.copy(alpha = 0.58f),
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = if (isActive) 19.sp else 16.sp,
                                                lineHeight = if (isActive) 26.sp else 23.sp,
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                                            )
                                        }
                                        if (lyricLines.size > 3) {
                                            Text(
                                                if (activeLyricIndex >= 0) "Showing the current part" else "Preview · ${lyricLines.size} lines",
                                                color = muted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(top = 5.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(18.dp))
                                Placeholder("No lyrics yet", "Add lyrics from Track details to see them here while listening.")
                            }
                            if (showFullLyrics) {
                                val lyricsListState = rememberLazyListState()
                                LaunchedEffect(activeLyricIndex, showFullLyrics, followLyricsPlayback) {
                                    if (showFullLyrics && followLyricsPlayback && activeLyricIndex >= 0) {
                                        lyricsListState.animateScrollToItem(activeLyricIndex, scrollOffset = -180)
                                    }
                                }
                                Dialog(
                                    onDismissRequest = { showFullLyrics = false },
                                    properties = DialogProperties(usePlatformDefaultWidth = false)
                                ) {
                                    Surface(
                                        modifier = Modifier.fillMaxSize(),
                                        color = Color(0xFF111014)
                                    ) {
                                        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(onClick = { showFullLyrics = false }) {
                                                    Icon(Icons.Default.KeyboardArrowDown, "Close lyrics", tint = Color.White)
                                                }
                                                Spacer(Modifier.weight(1f))
                                                Text(
                                                    if (lyricLines.any { it.startMs != null }) "SYNCED LYRICS" else "LYRICS",
                                                    color = accent,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 1.5.sp
                                                )
                                                Spacer(Modifier.weight(1f))
                                                TextButton(
                                                    onClick = { followLyricsPlayback = !followLyricsPlayback },
                                                    enabled = lyricLines.any { it.startMs != null },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                ) {
                                                    Text(
                                                        when {
                                                            lyricLines.none { it.startMs != null } -> "NO SYNC"
                                                            followLyricsPlayback -> "FOLLOWING"
                                                            else -> "FOLLOW"
                                                        },
                                                        color = if (followLyricsPlayback) accent else muted,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            Text(
                                                current.third.name,
                                                color = Color.White,
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(top = 10.dp),
                                                maxLines = 2
                                            )
                                            Text(
                                                current.first.name,
                                                color = muted,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                            Spacer(Modifier.height(18.dp))
                                            LazyColumn(
                                                state = lyricsListState,
                                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                                contentPadding = PaddingValues(top = 88.dp, bottom = 112.dp)
                                            ) {
                                                itemsIndexed(lyricLines) { index, line ->
                                                    val isSynced = line.startMs != null
                                                    val isActive = isSynced && index == activeLyricIndex
                                                    val isPast = isSynced && activeLyricIndex >= 0 && index < activeLyricIndex
                                                    Text(
                                                        line.text,
                                                        color = when {
                                                            isActive -> Color.White
                                                            isPast -> Color.White.copy(alpha = 0.30f)
                                                            isSynced -> Color.White.copy(alpha = 0.58f)
                                                            else -> Color.White.copy(alpha = 0.88f)
                                                        },
                                                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                        fontSize = if (isActive) 34.sp else 26.sp,
                                                        lineHeight = if (isActive) 43.sp else 36.sp,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(
                                                                if (isActive) Color(0xFF2B202B) else Color.Transparent,
                                                                RoundedCornerShape(18.dp)
                                                            )
                                                            .clickable(enabled = isSynced) {
                                                                val target = line.startMs ?: return@clickable
                                                                player?.seekTo(target)
                                                                playerPosition = target.toInt().coerceAtLeast(0)
                                                                seekPreviewPosition = playerPosition
                                                                followLyricsPlayback = true
                                                            }
                                                            .padding(horizontal = 16.dp, vertical = 15.dp)
                                                    )
                                                }
                                            }
                                            if (lyricLines.any { it.startMs != null }) {
                                                Text(
                                                    "Tap a lyric line to jump to that moment",
                                                    color = muted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)
                                                )
                                            } else {
                                                Text(
                                                    "Add LRC or TTML timestamps to sync lyrics with playback.",
                                                    color = muted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (current.third.note.isNotBlank()) {
                                Spacer(Modifier.height(16.dp))
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0xFF211E26),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(Modifier.padding(15.dp)) {
                                        Text("VERSION NOTES", color = accent, style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold)
                                        Text(current.third.note, color = muted, style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 6.dp))
                                    }
                                }
                            }
                        } else {
                            Text("This demo is no longer available.", color = muted)
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
        }
        if (showTrackEditor) {
            AlertDialog(
                onDismissRequest = { showTrackEditor = false },
                title = { Text("Track details") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(trackGenre, { trackGenre = it }, label = { Text("Genre") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(trackBpm, { trackBpm = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text("BPM") }, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(trackKey, { trackKey = it }, label = { Text("Key") }, modifier = Modifier.weight(1f), singleLine = true)
                        }
                        Text("TRACK STAGE", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            trackStages.forEach { stage ->
                                FilterChip(
                                    selected = trackStatus == stage,
                                    onClick = { trackStatus = stage },
                                    label = { Text(stage) }
                                )
                            }
                        }
                        Text("LYRICS  •  ${trackLyricsFormat.uppercase()}", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        if (trackLyricsFileName.isNotBlank()) Text(trackLyricsFileName, color = muted, style = MaterialTheme.typography.labelSmall)
                        OutlinedButton(onClick = { lyricsPicker.launch(arrayOf("*/*")) }, enabled = !lyricsImportBusy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(8.dp)); Text(if (lyricsImportBusy) "Importing lyrics…" else "Import LRC / TTML / Text file")
                        }
                        if (lyricsImportBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        lyricsImportError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                        OutlinedTextField(trackLyrics, { trackLyrics = it; trackLyricsFormat = "Plain Text"; trackLyricsFileName = "" }, label = { Text("Lyrics text") }, minLines = 5)
                        Text("Imported timestamped files keep their timing until you edit the text manually.", color = muted, style = MaterialTheme.typography.labelSmall)
                        OutlinedTextField(trackProductionNotes, { trackProductionNotes = it }, label = { Text("Production notes") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (opened in projects.indices && editingTrack in projects[opened].songs.indices) {
                            val project = projects[opened]
                            val updatedSong = project.songs[editingTrack].copy(
                                genre = trackGenre.trim(), bpm = trackBpm.trim(), musicalKey = trackKey.trim(),
                                lyrics = trackLyrics, lyricsFormat = trackLyricsFormat,
                                lyricsFileName = trackLyricsFileName, productionNotes = trackProductionNotes,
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
        if (analyzingUri != null) {
            AlertDialog(
                onDismissRequest = { if (!analysisBusy) analyzingUri = null },
                title = { Text("Key & BPM Detector") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (analysisBusy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("Decoding and analyzing audio on this device…", color = muted)
                        }
                        analysisError?.let { Text(it, color = accent) }
                        analysisResult?.let { result ->
                            Text(result.keyLabel, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text("${result.bpm} BPM", style = MaterialTheme.typography.titleLarge, color = accent)
                            Text("Key estimate confidence: ${result.keyConfidence}%  •  Tempo estimate confidence: ${result.bpmConfidence}%", color = muted, style = MaterialTheme.typography.bodySmall)
                            Text("Estimates can vary with short intros, changing tempo, heavy percussion or ambiguous harmony.", color = muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { analyzingUri = null },
                        enabled = !analysisBusy
                    ) { Text("Close") }
                }
            )
        }
        if (showMetadataEditor) {
            AlertDialog(
                onDismissRequest = { if (!metadataBusy) showMetadataEditor = false },
                title = { Text("MP3 Metadata Editor") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Edit the embedded ID3 tags. CREATZ saves a new MP3 copy and keeps the original file unchanged.",
                            color = muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (metadataBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        metadataError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                        OutlinedTextField(metadataTitle, { metadataTitle = it }, label = { Text("Title") }, singleLine = true, enabled = !metadataBusy && metadataError == null)
                        OutlinedTextField(metadataArtist, { metadataArtist = it }, label = { Text("Artist") }, singleLine = true, enabled = !metadataBusy && metadataError == null)
                        OutlinedTextField(metadataAlbum, { metadataAlbum = it }, label = { Text("Album") }, singleLine = true, enabled = !metadataBusy && metadataError == null)
                        OutlinedTextField(metadataGenre, { metadataGenre = it }, label = { Text("Genre") }, singleLine = true, enabled = !metadataBusy && metadataError == null)
                        OutlinedTextField(metadataYear, { metadataYear = it }, label = { Text("Year") }, singleLine = true, enabled = !metadataBusy && metadataError == null)
                        OutlinedTextField(metadataTrack, { metadataTrack = it }, label = { Text("Track number") }, singleLine = true, enabled = !metadataBusy && metadataError == null)
                        Text("First release supports MP3 files with ID3 tags. Other audio formats are not modified.", color = muted, style = MaterialTheme.typography.labelSmall)
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !metadataBusy && metadataError == null && metadataEditingUri != null,
                        onClick = {
                            val source = metadataEditingUri
                            if (source != null) {
                                metadataBusy = true
                                backupExecutor.execute {
                                    val output = File.createTempFile("creatz_edited_", ".mp3", ctx.cacheDir)
                                    val result = runCatching {
                                        Mp3MetadataEditor.writeCopy(
                                            ctx, Uri.parse(source), output,
                                            Mp3Metadata(metadataTitle, metadataArtist, metadataAlbum, metadataGenre, metadataYear, metadataTrack)
                                        )
                                    }
                                    mainHandler.post {
                                        result.onSuccess {
                                            pendingMetadataFile = output
                                            pendingMetadataUri = source
                                            metadataSaveLauncher.launch("CREATZ_edited.mp3")
                                        }.onFailure {
                                            metadataBusy = false
                                            output.delete()
                                            metadataError = "Metadata edit failed: ${it.message ?: "unknown error"}"
                                        }
                                    }
                                }
                            }
                        }
                    ) { Text("Save edited copy") }
                },
                dismissButton = {
                    TextButton(onClick = { if (!metadataBusy) showMetadataEditor = false }) { Text("Cancel") }
                }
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
                onDismissRequest = {
                    if (newProjectCoverUri.isNotBlank()) deleteManagedCover(ctx, newProjectCoverUri)
                    newProjectCoverUri = ""
                    showDialog = false
                },
                title = { Text("Create project") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Choose release type")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Album", "Single").forEach { type ->
                                FilterChip(
                                    selected = projectKind == type,
                                    onClick = { projectKind = type },
                                    label = { Text(type) }
                                )
                            }
                        }
                        OutlinedTextField(albumName, { albumName = it }, label = { Text(if (projectKind == "Single") "Single release title" else "Album title") }, singleLine = true)
                        if (projectKind == "Single") {
                            OutlinedTextField(singleTrackName, { singleTrackName = it }, label = { Text("Track title") }, singleLine = true)
                            Text("A single starts with one track. You can add demo versions to it.", color = muted, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, singleLine = true)
                        OutlinedTextField(concept, { concept = it }, label = { Text(if (projectKind == "Single") "Release notes (optional)" else "Album concept") }, minLines = 2)
                        OutlinedButton(
                            onClick = { newProjectCoverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !newProjectCoverBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Image, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (newProjectCoverUri.isBlank()) "Add album artwork (optional)" else "Change album artwork")
                        }
                        if (newProjectCoverUri.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CoverArt(newProjectCoverUri, Modifier.size(88.dp), animate = true)
                                TextButton(onClick = {
                                    deleteManagedCover(ctx, newProjectCoverUri)
                                    newProjectCoverUri = ""
                                }) { Text("Remove cover") }
                            }
                        }
                        if (newProjectCoverBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        newProjectCoverError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = {
                    TextButton(enabled = !newProjectCoverBusy, onClick = {
                        if (albumName.isNotBlank()) {
                            val title = albumName.trim()
                            val created = if (projectKind == "Single") {
                                Project(title, genre.trim(), concept.trim(),
                                    songs = listOf(Song(singleTrackName.trim().ifBlank { title })),
                                    coverUri = newProjectCoverUri, kind = "Single")
                            } else {
                                Project(title, genre.trim(), concept.trim(), coverUri = newProjectCoverUri, kind = "Album")
                            }
                            projects = projects + created
                            save()
                            albumName = ""
                            singleTrackName = ""
                            concept = ""
                            newProjectCoverUri = ""
                            newProjectCoverError = null
                            showDialog = false
                            page = 2
                            opened = -1
                            selectedTrack = -1
                        }
                    }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = {
                    if (newProjectCoverUri.isNotBlank()) deleteManagedCover(ctx, newProjectCoverUri)
                    newProjectCoverUri = ""
                    showDialog = false
                }) { Text("Cancel") } }
            )
        }
        if (normalizationSaveError && normalizationSavePending && !projectDataCorrupt) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("Project data needs another save attempt") },
                text = {
                    Text(
                        "Your projects were loaded successfully, but CREATZ could not confirm that updated project IDs were saved. Your current project data is still available. Retry saving before closing the app.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        normalizationSaveError = false
                        normalizationRetry++
                    }) { Text("Retry saving") }
                }
            )
        }
        if (projectDataCorrupt) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("Project data recovery required") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "CREATZ has locked editing because the saved project data could not be read. Export a recovery copy first, or restore a valid CREATZ backup. Your original data will remain preserved until recovery succeeds.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (backupBusy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        backupMessage?.let {
                            Text(it, color = if (it.startsWith("Restore failed")) Color(0xFFFFB4AB) else muted,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        corruptExportStatus?.let {
                            Text(it, color = Color.White, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !backupBusy,
                        onClick = {
                            corruptExportStatus = null
                            exportCorruptDataLauncher.launch("CREATZ-project-recovery.json")
                        }
                    ) { Text("Export recovery copy") }
                },
                dismissButton = {
                    TextButton(
                        enabled = !backupBusy,
                        onClick = {
                            backupMessage = null
                            restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        }
                    ) { Text("Restore from backup") }
                }
            )
        }
    }
}

private fun deleteManagedCover(context: Context, uri: String) {
    runCatching {
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file") return
        val target = File(parsed.path ?: return).canonicalFile
        val managedDirectory = File(context.filesDir, "creatz_images").canonicalFile
        if (target.parentFile == managedDirectory) target.delete()
    }
}

private fun formatPlayerTime(milliseconds: Int): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun SettingPreference(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .animateContentSize(tween(220))
            .background(card, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(description, color = muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PlayerInfoTile(modifier: Modifier, label: String, value: String) {
    Column(
        modifier.animateContentSize(tween(220)).background(card, RoundedCornerShape(16.dp)).padding(16.dp)
    ) {
        Text(label, color = muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp), maxLines = 1)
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
            .animateContentSize(tween(220))
            .background(card, RoundedCornerShape(18.dp)).padding(18.dp)
    ) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(body, color = muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CoverArt(uri: String, modifier: Modifier = Modifier, animate: Boolean = false) {
    val context = LocalContext.current
    val animatedDrawable by produceState<android.graphics.drawable.Drawable?>(initialValue = null, uri, animate) {
        value = if (animate && Build.VERSION.SDK_INT >= 28 && uri.isNotBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val longestSide = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                        val scale = minOf(1f, 1024f / longestSide)
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }.getOrNull()
            }
        } else null
    }
    // Reuse ImageDecoder's drawable for both static and animated artwork. This avoids
    // decoding the same image twice on large cover surfaces; BitmapFactory remains a fallback.
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, uri, animate, animatedDrawable) {
        value = if (animatedDrawable != null) null else {
            withContext(Dispatchers.IO) {
                if (uri.isBlank()) null else runCatching {
                    val parsed = Uri.parse(uri)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                        null
                    } else {
                        var sampleSize = 1
                        while (bounds.outWidth / sampleSize > 1024 || bounds.outHeight / sampleSize > 1024) {
                            sampleSize *= 2
                        }
                        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                        context.contentResolver.openInputStream(parsed)?.use {
                            BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()
                        }
                    }
                }.getOrNull()
            }
        }
    }
    val drawable = animatedDrawable as? AnimatedImageDrawable
    DisposableEffect(drawable) {
        drawable?.start()
        onDispose { drawable?.stop() }
    }
    Box(modifier.animateContentSize(tween(260)).background(Color(0xFF443442), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        if (animatedDrawable != null) {
            AndroidView(
                factory = { viewContext ->
                    ImageView(viewContext).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setImageDrawable(animatedDrawable)
                    }
                },
                update = { imageView ->
                    if (imageView.drawable !== animatedDrawable) imageView.setImageDrawable(animatedDrawable)
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (bitmap != null) {
            Image(bitmap!!, contentDescription = "Album artwork", modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectRow(
    p: Project,
    index: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp)
            .background(card, RoundedCornerShape(18.dp))
            .animateContentSize(tween(220))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(p.coverUri, Modifier.size(62.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(p.name, fontWeight = FontWeight.SemiBold)
            val totalDemos = p.songs.sumOf { it.demos.size }
            Text("${p.kind.uppercase()}  •  ${p.genre}  •  ${p.songs.size} ${if (p.kind == "Single") "track" else "tracks"}  •  $totalDemos demos", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
            Text("Stage · ${p.stage}", color = accent, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}