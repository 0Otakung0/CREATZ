package com.creatz.music

import android.content.Intent
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.BufferedOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import coil3.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

private val bg = Color(0xFFF7F7F9)
private val card = Color.White
private val muted = Color(0xFF77777F)
private val accent = Color(0xFFE51D3E)
private val violet = Color(0xFFB8A8F5)
private val softPink = Color(0xFFE51D3E)
private val warmWhite = Color(0xFF111114)
private val glassBorder = Color(0x14000000)
private val glassFill = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.72f)))

private val releaseStages = listOf("Concept", "Writing", "Recording", "Mixing", "Mastering", "Completed")
private val trackStages = listOf("Idea", "Writing", "Recording", "Mixing", "Mastered")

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
    val lyricsFormat: String = "Plain Text",
    val lyricsFileName: String = "",
    val productionNotes: String = "",
    val status: String = "Idea"
)
data class Project(
    val name: String,
    val genre: String,
    val concept: String,
    val songs: List<Song> = emptyList(),
    val coverUri: String = "",
    val moodboard: String = "",
    val kind: String = "Album",
    val stage: String = "Concept"
)

private fun parseProjects(json: String): List<Project> = runCatching {
    val arr = JSONArray(json)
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
                            favorite = d.optBoolean("favorite", false)
                        )
                    }.filter { it.uri.isNotBlank() }
                } else {
                    val legacy = s.optString("audio")
                    if (legacy.isNotBlank()) listOf(DemoVersion("Original demo", legacy)) else emptyList()
                }
                Song(
                    name = s.optString("name"), demos = demos,
                    genre = s.optString("genre"), bpm = s.optString("bpm"),
                    musicalKey = s.optString("musicalKey"), lyrics = s.optString("lyrics"),
                    lyricsFormat = s.optString("lyricsFormat", "Plain Text"),
                    lyricsFileName = s.optString("lyricsFileName"),
                    productionNotes = s.optString("productionNotes"),
                    status = s.optString("status", "Idea")
                )
            }
        ).copy(
            coverUri = p.optString("coverUri"),
            moodboard = p.optString("moodboard"),
            kind = p.optString("kind", "Album").let { if (it == "Single") "Single" else "Album" },
            stage = p.optString("stage", "Concept").ifBlank { "Concept" }
        )
    }
}.getOrDefault(emptyList())

private fun serializeProjects(source: List<Project>, backupPaths: Map<String, String>? = null): String {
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
                    .put("favorite", d.favorite))
            }
            songs.put(JSONObject()
                .put("name", s.name).put("demos", demos)
                .put("genre", s.genre).put("bpm", s.bpm)
                .put("musicalKey", s.musicalKey).put("lyrics", s.lyrics)
                .put("lyricsFormat", s.lyricsFormat).put("lyricsFileName", s.lyricsFileName)
                .put("productionNotes", s.productionNotes).put("status", s.status))
        }
        val coverPath = backupPaths?.get(p.coverUri)
        arr.put(JSONObject().put("name", p.name).put("genre", p.genre)
            .put("concept", p.concept).put("songs", songs)
            .put("coverUri", if (backupPaths == null) p.coverUri else (coverPath ?: ""))
            .put("coverBackupPath", coverPath ?: "")
            .put("moodboard", p.moodboard).put("kind", p.kind).put("stage", p.stage))
    }
    return arr.toString()
}

class MainActivity : ComponentActivity() {
    private var incomingAudioUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingAudioUris = extractAudioUris(intent)
        setContent { CREATZ(incomingAudioUris) { incomingAudioUris = emptyList() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingAudioUris = extractAudioUris(intent)
    }

    @Suppress("DEPRECATION")
    private fun extractAudioUris(source: Intent?): List<Uri> {
        if (source == null) return emptyList()
        val clipUris = source.clipData?.let { clip ->
            (0 until clip.itemCount).mapNotNull { index -> clip.getItemAt(index).uri }
        }.orEmpty()
        val uris = when (source.action) {
            Intent.ACTION_VIEW -> listOfNotNull(source.data).ifEmpty { clipUris }
            Intent.ACTION_SEND -> clipUris.ifEmpty {
                listOfNotNull(source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            }
            Intent.ACTION_SEND_MULTIPLE -> clipUris.ifEmpty {
                source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            else -> emptyList()
        }
        return uris.distinct()
    }
}

@Composable
fun CREATZ(incomingAudioUris: List<Uri>, onIncomingAudioHandled: () -> Unit) {
    val context = LocalContext.current
    val appearancePrefs = remember { context.getSharedPreferences("creatz", 0) }
    var isDarkMode by remember { mutableStateOf(appearancePrefs.getBoolean("setting_dark_mode", false)) }
    var showSplash by remember {
        mutableStateOf(!appearancePrefs.getBoolean("has_completed_first_launch", false))
    }
    LaunchedEffect(Unit) {
        if (showSplash) {
            delay(650)
            appearancePrefs.edit().putBoolean("has_completed_first_launch", true).apply()
            showSplash = false
        }
    }
    MaterialTheme(colorScheme = if (isDarkMode) darkColorScheme(
        primary = accent, onPrimary = Color.White, secondary = violet, onSecondary = Color.White,
        background = Color(0xFF101014), onBackground = Color(0xFFF5F3F7),
        surface = Color(0xFF1B1920), onSurface = Color(0xFFF5F3F7),
        surfaceVariant = Color(0xFF292630), onSurfaceVariant = Color(0xFFBEB8C5)
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = violet, onSecondary = warmWhite,
        background = bg, onBackground = warmWhite, surface = card, onSurface = warmWhite,
        surfaceVariant = Color(0xFFF0F0F3), onSurfaceVariant = muted
    )) {
        if (showSplash) CREATZLoadingScreen()
        else CREATZMainContent(
            incomingAudioUris,
            onIncomingAudioHandled,
            isDarkMode,
            onDarkModeChange = {
                isDarkMode = it
                appearancePrefs.edit().putBoolean("setting_dark_mode", it).apply()
            }
        )
    }
}

@Composable
private fun CREATZLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.White, Color(0xFFF4F4F7), bg), radius = 900f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(92.dp)
                    .background(Color(0xFF111114), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "C",
                    color = Color.White,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "CREATZ",
                color = warmWhite,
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
private fun CREATZMainContent(
    incomingAudioUris: List<Uri>,
    onIncomingAudioHandled: () -> Unit,
    isDarkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit
) {
    // A single theme-aware palette is shared by every screen and bottom control.
    val bg = if (isDarkMode) Color(0xFF101014) else Color(0xFFF7F7F9)
    val card = if (isDarkMode) Color(0xFF1C1922) else Color.White
    val muted = if (isDarkMode) Color(0xFFBEB8C5) else Color(0xFF77777F)
    val warmWhite = if (isDarkMode) Color(0xFFF5F3F7) else Color(0xFF111114)
    val glassFill = remember(isDarkMode) {
        if (isDarkMode) Brush.linearGradient(listOf(Color(0xCC292431), Color(0xB31B1822)))
        else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.72f)))
    }
    val glassBorder = if (isDarkMode) Color.White.copy(alpha = 0.12f) else Color(0x14000000)
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("creatz", 0) }

    fun readProjects(): List<Project> = parseProjects(prefs.getString("projects", "[]") ?: "[]")

    var projects by remember { mutableStateOf(readProjects()) }
    var autoAnalyze by remember { mutableStateOf(prefs.getBoolean("setting_auto_analyze", true)) }
    var showConfidence by remember { mutableStateOf(prefs.getBoolean("setting_show_confidence", true)) }
    var autoOpenPlayer by remember { mutableStateOf(prefs.getBoolean("setting_auto_open_player", true)) }
    var repeatOne by remember { mutableStateOf(prefs.getBoolean("setting_repeat_one", false)) }
    var shuffleEnabled by remember { mutableStateOf(prefs.getBoolean("setting_shuffle", false)) }
    var page by remember {
        mutableIntStateOf(prefs.getInt("session_page", 0).coerceIn(0, 3))
    }
    val appVersion = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0.1" }
            .getOrDefault("0.1")
    }
    var showWhatsNew by remember { mutableStateOf(false) }
    LaunchedEffect(appVersion) {
        if (prefs.getString("whats_new_seen_version", "") != appVersion) {
            showWhatsNew = true
        }
    }
    fun dismissWhatsNew() {
        prefs.edit().putString("whats_new_seen_version", appVersion).apply()
        showWhatsNew = false
    }
    var searchQuery by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var opened by remember { mutableIntStateOf(prefs.getInt("session_opened_project", -1)) }
    var selectedTrack by remember { mutableIntStateOf(prefs.getInt("session_selected_track", -1)) }
    BackHandler(enabled = page == 2 && (opened >= 0 || selectedTrack >= 0)) {
        if (selectedTrack >= 0) selectedTrack = -1 else opened = -1
    }
    var showDialog by remember { mutableStateOf(false) }
    var projectKind by remember { mutableStateOf("Album") }
    var projectFilter by remember { mutableStateOf("All") }
    var singleTrackName by remember { mutableStateOf("") }
    var albumName by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Alternative R&B") }
    var concept by remember { mutableStateOf("") }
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
    var selectedPlayerUri by remember {
        mutableStateOf(prefs.getString("session_player_uri", null))
    }
    var showLyricsScreen by remember { mutableStateOf(false) }
    var showQueueScreen by remember { mutableStateOf(false) }
    // Player.Listener is keyed by the controller, so read the latest dialog selection.
    val currentSelectedPlayerUri by rememberUpdatedState(selectedPlayerUri)
    var activeDemoUri by remember { mutableStateOf<String?>(null) }
    var playerPosition by remember { mutableIntStateOf(0) }
    var playerDuration by remember { mutableIntStateOf(0) }
    // Reuse the UI-side band buffer; the frame counter invalidates only draw reads.
    val visualizerBars = remember { FloatArray(32) }
    val latestVisualizerBands = remember { FloatArray(32) }
    var visualizerFrame by remember { mutableIntStateOf(0) }

    LaunchedEffect(playingUri) {
        if (playingUri != null) {
            while (true) {
                AudioVisualizerState.copySnapshotInto(latestVisualizerBands)
                for (index in visualizerBars.indices) {
                    visualizerBars[index] =
                        (visualizerBars[index] * 0.42f + latestVisualizerBands[index] * 0.58f)
                            .coerceIn(0f, 1f)
                }
                visualizerFrame++
                delay(40)
            }
        } else {
            visualizerBars.fill(0f)
            visualizerFrame++
        }
    }

    val backupExecutor = remember { Executors.newSingleThreadExecutor() }
    val lyricsExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val persistenceExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val controllerFuture = remember(ctx) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        MediaController.Builder(ctx, token).buildAsync()
    }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }
                .onSuccess { controller ->
                    player = controller
                    controller.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    controller.shuffleModeEnabled = shuffleEnabled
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

    LaunchedEffect(incomingAudioUris, player) {
        if (incomingAudioUris.isEmpty()) return@LaunchedEffect
        val controller = player ?: return@LaunchedEffect
        val items = incomingAudioUris.map { uri ->
            val displayName = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Audio file"
            val externalMetadata = MediaMetadata.Builder()
                .setTitle(displayName)
                .setDisplayTitle(displayName)
                .setArtist("CREATZ")
                .setAlbumTitle("External audio")
                .setIsPlayable(true)
                .build()
            MediaItem.Builder()
                .setUri(uri)
                .setMediaMetadata(externalMetadata)
                .build()
        }
        val firstUri = incomingAudioUris.first()
        runCatching {
            controller.setMediaItems(items)
            controller.prepare()
            controller.play()
        }.onSuccess {
            activeDemoUri = firstUri.toString()
            playingUri = firstUri.toString()
            selectedPlayerUri = firstUri.toString()
            playerPosition = 0
            playerDuration = 0
            playbackMessage = null
        }.onFailure {
            playbackMessage = "CREATZ couldn't open these audio files."
        }
        onIncomingAudioHandled()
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
        // Apply the preference consistently to every play entry point (library,
        // project details, comparisons and queue controls), not just one screen.
        if (autoOpenPlayer) selectedPlayerUri = uri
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

        val queueDetails = projects.flatMap { project ->
            project.songs.flatMap { song ->
                song.demos.map { demo -> Triple(project, song, demo) }
            }
        }
        val startIndex = queueDetails.indexOfFirst { it.third.uri == uri }
        val queueItems = if (startIndex >= 0) {
            queueDetails.map { (project, _, demo) ->
                val metadataBuilder = MediaMetadata.Builder()
                    .setTitle(demo.name)
                    .setDisplayTitle(demo.name)
                    .setArtist(project.name)
                    .setAlbumTitle(project.name)
                    .setIsPlayable(true)
                project.coverUri.takeIf { it.isNotBlank() }?.let {
                    metadataBuilder.setArtworkUri(Uri.parse(it))
                }
                MediaItem.Builder()
                    .setUri(Uri.parse(demo.uri))
                    .setMediaMetadata(metadataBuilder.build())
                    .build()
            }
        } else {
            val externalMetadata = MediaMetadata.Builder()
                .setTitle("CREATZ Demo")
                .setDisplayTitle("CREATZ Demo")
                .setArtist("CREATZ")
                .setIsPlayable(true)
                .build()
            listOf(MediaItem.Builder().setUri(Uri.parse(uri)).setMediaMetadata(externalMetadata).build())
        }

        runCatching {
            controller.setMediaItems(queueItems, if (startIndex >= 0) startIndex else 0, 0L)
            controller.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            controller.shuffleModeEnabled = shuffleEnabled
            controller.prepare()
            controller.play()
        }.onSuccess {
            activeDemoUri = uri
            playingUri = uri
            playerPosition = 0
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
                    val currentUri = mediaItem?.localConfiguration?.uri?.toString()
                    activeDemoUri = currentUri
                    // A queue transition can happen without an isPlaying change callback.
                    // Keep the open player dialog and its artwork on the newly active item.
                    if (currentSelectedPlayerUri != null) selectedPlayerUri = currentUri
                    playingUri = if (controller.isPlaying) currentUri else null
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        // The queue advances automatically in order; only clear the
                        // UI state after the final item has actually finished.
                        playingUri = null
                        playerPosition = 0
                    }
                }
            }
            controller.addListener(listener)
            onDispose { controller.removeListener(listener) }
        }
    }

    LaunchedEffect(page, opened, selectedTrack, selectedPlayerUri) {
        prefs.edit()
            .putInt("session_page", page)
            .putInt("session_opened_project", opened)
            .putInt("session_selected_track", selectedTrack)
            .putString("session_player_uri", selectedPlayerUri)
            .apply()
    }

    fun save() {
        val snapshot = projects
        persistenceExecutor.execute {
            val serialized = serializeProjects(snapshot)
            prefs.edit().putString("projects", serialized).apply()
        }
    }

    fun reorderTrack(projectIndex: Int, fromIndex: Int, toIndex: Int) {
        if (projectIndex !in projects.indices) return
        val songs = projects[projectIndex].songs.toMutableList()
        if (fromIndex !in songs.indices || toIndex !in songs.indices || fromIndex == toIndex) return
        val track = songs.removeAt(fromIndex)
        songs.add(toIndex, track)
        projects = projects.toMutableList().also { list ->
            list[projectIndex] = list[projectIndex].copy(songs = songs)
        }
        save()
    }

    fun moveTrackToProject(sourceProjectIndex: Int, trackIndex: Int, targetProjectIndex: Int) {
        if (sourceProjectIndex !in projects.indices || targetProjectIndex !in projects.indices ||
            sourceProjectIndex == targetProjectIndex || trackIndex !in projects[sourceProjectIndex].songs.indices ||
            projects[targetProjectIndex].kind != "Album") return
        val updated = projects.toMutableList()
        val sourceSongs = updated[sourceProjectIndex].songs.toMutableList()
        val track = sourceSongs.removeAt(trackIndex)
        val targetSongs = updated[targetProjectIndex].songs.toMutableList()
        targetSongs.add(track)
        updated[sourceProjectIndex] = updated[sourceProjectIndex].copy(songs = sourceSongs)
        updated[targetProjectIndex] = updated[targetProjectIndex].copy(songs = targetSongs)
        projects = updated
        selectedTrack = -1
        save()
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
    var showMoveTrackDialog by remember { mutableStateOf(false) }
    var movingTrackIndex by remember { mutableIntStateOf(-1) }
    var moveTargetProjectIndex by remember { mutableIntStateOf(-1) }
    var editReleaseName by remember { mutableStateOf("") }
    var editReleaseGenre by remember { mutableStateOf("") }
    var editReleaseDescription by remember { mutableStateOf("") }
    var editReleaseCoverUri by remember { mutableStateOf("") }
    var newProjectCoverUri by remember { mutableStateOf("") }
    var artworkTarget by remember { mutableStateOf("create") }
    var artworkBusy by remember { mutableStateOf(false) }
    var artworkError by remember { mutableStateOf<String?>(null) }
    var editReleaseStage by remember { mutableStateOf("Concept") }
    var newProjectStage by remember { mutableStateOf("Concept") }

    DisposableEffect(backupExecutor, lyricsExecutor, analysisExecutor, persistenceExecutor) {
        onDispose {
            backupExecutor.shutdown()
            lyricsExecutor.shutdown()
            analysisExecutor.shutdown()
            persistenceExecutor.shutdown()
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
                                        val coverPath = "images/${++index}_cover.jpg"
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
            backupMessage = "Restoring backup…"
            backupExecutor.execute {
                val extracted = mutableMapOf<String, String>()
                val createdFiles = mutableListOf<File>()
                var restoreCommitted = false
                try {
                    val audioDirectory = File(ctx.filesDir, "creatz_audio").apply { mkdirs() }
                    val imageDirectory = File(ctx.filesDir, "creatz_images").apply { mkdirs() }
                    var metadataText: String? = null
                    var totalBytes = 0L
                    var entryCount = 0
                    ctx.contentResolver.openInputStream(source)?.use { input ->
                        ZipInputStream(BufferedInputStream(input)).use { zip ->
                            var entry = zip.nextEntry
                            while (entry != null) {
                                entryCount++
                                if (entryCount > 10_000) throw IllegalArgumentException("Backup contains too many entries.")
                                if (!entry.isDirectory && entry.name == "backup.json") {
                                    // Enforce the metadata limit while reading; readBytes() would
                                    // allocate the entire untrusted ZIP entry before checking it.
                                    val metadata = ByteArrayOutputStream()
                                    val buffer = ByteArray(8 * 1024)
                                    var count = zip.read(buffer)
                                    while (count >= 0) {
                                        if (count > 0) {
                                            if (metadata.size().toLong() + count > 20L * 1024 * 1024) {
                                                throw IllegalArgumentException("Backup metadata is too large.")
                                            }
                                            metadata.write(buffer, 0, count)
                                        }
                                        count = zip.read(buffer)
                                    }
                                    metadataText = metadata.toString(Charsets.UTF_8.name())
                                } else if (!entry.isDirectory && (entry.name.startsWith("audio/") || entry.name.startsWith("images/"))) {
                                    val fileName = entry.name.substringAfterLast('/')
                                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    if (fileName.isNotBlank() && fileName != "." && fileName != "..") {
                                        val targetDirectory = if (entry.name.startsWith("images/")) imageDirectory else audioDirectory
                                        val target = File.createTempFile("creatz_", "_$fileName", targetDirectory)
                                        createdFiles += target
                                        target.outputStream().buffered().use { out ->
                                            val buffer = ByteArray(16 * 1024)
                                            var count = zip.read(buffer)
                                            while (count >= 0) {
                                                if (count > 0) {
                                                    totalBytes += count
                                                    if (totalBytes > 2L * 1024 * 1024 * 1024) throw IllegalArgumentException("Backup audio exceeds the 2 GB safety limit.")
                                                    out.write(buffer, 0, count)
                                                }
                                                count = zip.read(buffer)
                                            }
                                        }
                                        extracted[entry.name] = target.absolutePath
                                    }
                                }
                                zip.closeEntry()
                                entry = zip.nextEntry
                            }
                        }
                    } ?: throw IllegalStateException("Could not open the selected backup.")
                    val metadata = JSONObject(metadataText ?: throw IllegalArgumentException("backup.json was not found."))
                    if (metadata.optString("format") != "CREATZ_BACKUP" || metadata.optInt("version") != 1) {
                        throw IllegalArgumentException("This backup format is not supported.")                    }
                    val restoredProjects = metadata.getJSONArray("projects")
                    for (i in 0 until restoredProjects.length()) {
                        val projectObject = restoredProjects.getJSONObject(i)
                        val coverPath = projectObject.optString("coverBackupPath")
                        extracted[coverPath]?.let { projectObject.put("coverUri", Uri.fromFile(File(it)).toString()) }
                        projectObject.remove("coverBackupPath")
                        val songs = projectObject.optJSONArray("songs") ?: JSONArray()
                        for (j in 0 until songs.length()) {
                            val demos = songs.getJSONObject(j).optJSONArray("demos") ?: JSONArray()
                            val validDemos = JSONArray()
                            for (k in 0 until demos.length()) {
                                val demo = demos.getJSONObject(k)
                                val audioPath = demo.optString("backupPath")
                                val restoredFile = extracted[audioPath]
                                if (restoredFile != null) {
                                    demo.put("uri", Uri.fromFile(File(restoredFile)).toString())
                                    demo.remove("backupPath")
                                    validDemos.put(demo)
                                }
                            }
                            songs.getJSONObject(j).put("demos", validDemos)
                        }
                    }
                    val restoredJson = restoredProjects.toString()
                    if (!prefs.edit().putString("projects", restoredJson).commit()) {
                        throw IllegalStateException("Could not save restored projects.")
                    }
                    restoreCommitted = true
                    // Restored media lives in dedicated directories. Once the new library is
                    // committed, remove old restore files and duplicate ZIP entries that are
                    // not referenced by the newly restored projects.
                    val retainedFiles = extracted.values.toSet()
                    listOf(audioDirectory, imageDirectory).forEach { directory ->
                        runCatching {
                            directory.listFiles()?.forEach { file ->
                                if (file.absolutePath !in retainedFiles) file.delete()
                            }
                        }
                    }
                    mainHandler.post {
                        projects = parseProjects(restoredJson)
                        opened = -1
                        page = 0
                        compareA = null
                        compareB = null
                        stopPlayback()
                        backupBusy = false
                        backupMessage = "Restore complete. ${projects.size} release(s) recovered."
                    }
                } catch (error: Exception) {
                    if (!restoreCommitted) {
                        createdFiles.forEach { file -> runCatching { file.delete() } }
                    }
                    mainHandler.post {
                        backupBusy = false
                        backupMessage = "Restore failed: ${error.message ?: "unknown error"}"
                    }
                }
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            artworkBusy = true
            artworkError = null
            backupExecutor.execute {
                val savedArtwork = runCatching {
                    val artworkDirectory = File(ctx.filesDir, "album_artwork").apply { mkdirs() }
                    val artworkFile = File(artworkDirectory, "cover_${System.currentTimeMillis()}.img")
                    try {
                        val input = ctx.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("The selected image could not be opened.")
                        input.use { source ->
                            artworkFile.outputStream().buffered().use { target ->
                                val buffer = ByteArray(16 * 1024)
                                var total = 0L
                                var count = source.read(buffer)
                                while (count >= 0) {
                                    if (count > 0) {
                                        total += count
                                        if (total > 30L * 1024 * 1024) {
                                            throw IllegalStateException("Artwork image is larger than 30 MB.")
                                        }
                                        target.write(buffer, 0, count)
                                    }
                                    count = source.read(buffer)
                                }
                            }
                        }
                        Uri.fromFile(artworkFile).toString()
                    } catch (error: Exception) {
                        artworkFile.delete()
                        throw error
                    }
                }
                mainHandler.post {
                    artworkBusy = false
                    savedArtwork.onSuccess {
                        if (artworkTarget == "edit") editReleaseCoverUri = it else newProjectCoverUri = it
                    }.onFailure { artworkError = it.message ?: "Could not save the selected artwork." }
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
            lyricsExecutor.execute {
                val result = runCatching {
                    val displayName = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        .orEmpty()
                    val content = ctx.contentResolver.openInputStream(uri)?.use { source ->
                        source.bufferedReader(Charsets.UTF_8).use { reader ->
                            val text = StringBuilder()
                            val buffer = CharArray(8 * 1024)
                            var count = reader.read(buffer)
                            while (count >= 0) {
                                if (count > 0) {
                                    if (text.length.toLong() + count > 1_048_576L) {
                                        throw IllegalStateException("Lyrics file is larger than 1 MB.")
                                    }
                                    text.append(buffer, 0, count)
                                }
                                count = reader.read(buffer)
                            }
                            text.toString()
                        }
                    } ?: throw IllegalStateException("Could not read this lyrics file.")
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    val format = when {
                        extension == "qrc" -> "QRC"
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

    Scaffold(
            containerColor = bg,
            bottomBar = {
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                if (isDarkMode) listOf(
                                    Color(0xFF191720),
                                    Color(0xFF0D0C11)
                                ) else listOf(
                                    bg,
                                    Color(0xFFF0F0F4)
                                )
                            )
                        )
                        .navigationBarsPadding()
                ) {
                    val activeDemo = projects.asSequence().flatMap { project ->
                        project.songs.asSequence().flatMap { song ->
                            song.demos.asSequence().map { demo -> Triple(project, song, demo) }
                        }
                    }.firstOrNull { it.third.uri == activeDemoUri } ?: activeDemoUri?.let { uri ->
                        val mediaItem = player?.currentMediaItem?.takeIf {
                            it.localConfiguration?.uri?.toString() == uri
                        }
                        val title = mediaItem?.mediaMetadata?.title?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: Uri.parse(uri).lastPathSegment?.takeIf { it.isNotBlank() }
                            ?: "Audio file"
                        val album = mediaItem?.mediaMetadata?.albumTitle?.toString()
                            ?.takeIf { it.isNotBlank() } ?: "External audio"
                        Triple(
                            Project(name = album, genre = "", concept = ""),
                            Song(name = title),
                            DemoVersion(name = title, uri = uri)
                        )
                    }
                    if (activeDemo != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                            color = if (isDarkMode) Color(0xE6221F29) else Color(0xEFFFFFFF),
                            shape = RoundedCornerShape(30.dp),
                            border = BorderStroke(1.dp, glassBorder),
                            tonalElevation = 0.dp,
                            shadowElevation = 12.dp
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable { selectedPlayerUri = activeDemo.third.uri }
                                        .padding(start = 11.dp, end = 8.dp, top = 10.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(44.dp).background(Brush.linearGradient(listOf(accent, violet)), RoundedCornerShape(22.dp)),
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
                                            color = warmWhite
                                        )
                                        Text(
                                            "Unknown  ·  ${activeDemo.first.name}",
                                            maxLines = 1,
                                            color = muted,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                    }
                                    IconButton(onClick = { playDemo(activeDemo.third.uri) }) {
                                        Icon(
                                            if (playingUri == activeDemo.third.uri) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (playingUri == activeDemo.third.uri) "Pause" else "Play",
                                            tint = accent,
                                            modifier = Modifier.size(27.dp)
                                        )
                                    }
                                    IconButton(onClick = { selectedPlayerUri = activeDemo.third.uri }) {
                                        Icon(Icons.Default.OpenInFull, contentDescription = "Open full player", tint = muted)
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { if (playerDuration > 0) (playerPosition.toFloat() / playerDuration).coerceIn(0f, 1f) else 0f },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                    color = accent,
                                    trackColor = if (isDarkMode) Color(0xFF45404D) else Color(0xFFE5E5EA)
                                )
                            }
                        }
                    }
                    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        color = if (isDarkMode) Color(0xE6221F29) else Color(0xEFFFFFFF), shape = RoundedCornerShape(34.dp),
                        border = BorderStroke(1.dp, glassBorder), shadowElevation = 14.dp) {
                        Row(Modifier.background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.035f))))
                            .padding(horizontal = 7.dp, vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            listOf("Home", "CREATZ", "Library", "Settings").forEachIndexed { i, label ->
                                val targetPage = when (i) { 0 -> 0; 1 -> 1; 2 -> 2; else -> 4 }
                                val icon = when (i) { 0 -> Icons.Default.Home; 1 -> Icons.Default.AutoAwesome; 2 -> Icons.Default.LibraryMusic; else -> Icons.Default.Tune }
                                val selected = page == targetPage
                                Column(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp))
                                    .background(if (selected) Brush.linearGradient(listOf(Color(0x22E51D3E), Color(0x12E51D3E)))
                                        else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                    .clickable { page = targetPage; opened = -1; selectedTrack = -1 },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Icon(icon, contentDescription = label, tint = if (selected) accent else muted, modifier = Modifier.size(21.dp))
                                    Text(label, color = if (selected) warmWhite else muted, style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            },
        ) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad)
                    .background(
                        if (isDarkMode) Brush.verticalGradient(
                            listOf(Color(0xFF111015), Color(0xFF191720), Color(0xFF0D0C11))
                        ) else Brush.verticalGradient(listOf(Color(0xFFFFFFFF), bg, Color(0xFFF0F0F4)))
                    )
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Home", color = warmWhite, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.headlineSmall)
                        Text("Your music space", color = muted, style = MaterialTheme.typography.labelMedium)
                    }
                    Box(Modifier.size(40.dp).background(if (isDarkMode) Color(0xFF302B38) else Color(0xFFE8E8ED), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) { Text("XO", color = warmWhite, fontWeight = FontWeight.ExtraBold) }
                }
                when (page) {
                    0 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 22.dp)) {
                            Text("YOUR CREATIVE SPACE", color = muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("Your Studio", style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold, lineHeight = 36.sp)
                            Text("Shape your next sound.", color = muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("Album" to Icons.Default.Album, "Single" to Icons.Default.MusicNote).forEachIndexed { index, item ->
                                Surface(Modifier.weight(1f).height(76.dp).clickable { projectKind = item.first; page = 1 },
                                    color = Color.Transparent, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, glassBorder), shadowElevation = 8.dp) {
                                    Row(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(glassFill).padding(horizontal = 15.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(item.second, null, tint = if (index == 0) Color(0xFFFF8FB5) else Color(0xFFB79CFF))
                                        Text("Create ${item.first}", color = warmWhite, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                        val totalTracks = projects.sumOf { it.songs.size }
                        val totalDemos = projects.sumOf { release -> release.songs.sumOf { it.demos.size } }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("RELEASES" to projects.size.toString(), "TRACKS" to totalTracks.toString(),
                                "DEMOS" to totalDemos.toString()).forEach { item ->
                                Surface(Modifier.weight(1f), color = Color.Transparent, shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, glassBorder), shadowElevation = 8.dp) {
                                    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(glassFill).padding(vertical = 12.dp, horizontal = 14.dp)) {
                                        Text(item.first, color = muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        Text(item.second, color = warmWhite, style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Heading("Recent Projects")
                        if (projects.isEmpty()) {
                            Surface(Modifier.fillMaxWidth(), color = card, shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.LibraryMusic, null, tint = accent, modifier = Modifier.size(30.dp))
                                    Text("Start your music collection", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    Text("Create an album or single and your releases will appear here.",
                                        color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        projects.firstOrNull()?.let { p ->
                            val index = projects.indexOf(p)
                            Surface(Modifier.fillMaxWidth().clickable { opened = index; selectedTrack = -1; page = 2 },
                                color = Color.Transparent, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, glassBorder), shadowElevation = 8.dp) {
                                Row(Modifier.clip(RoundedCornerShape(24.dp)).background(glassFill).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CoverArt(p.coverUri, Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)))
                                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                        Text(p.name, color = warmWhite, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                        Text("${p.kind} · ${p.songs.size} tracks", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp))
                                        Text(p.stage, color = softPink, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 7.dp))
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = muted)
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Heading("Your Releases")
                            TextButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }) { Text("Open Library", color = Color(0xFFFF8FB5)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            projects.take(3).forEachIndexed { i, p ->
                                Column(Modifier.width(108.dp).clickable { opened = i; selectedTrack = -1; page = 2 }) {
                                    Box(Modifier.size(108.dp).clip(RoundedCornerShape(20.dp))) {
                                        if (p.coverUri.isNotBlank()) CoverArt(p.coverUri, Modifier.fillMaxSize())
                                        else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A2A6E), if (i % 2 == 0) accent else violet))))
                                    }
                                    Text(p.name, color = warmWhite, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.LibraryMusic, null); Spacer(Modifier.width(8.dp)); Text("Open Library")
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    1 -> {
                        Text("CREATE", color = softPink, style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Create", color = warmWhite, style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
                        Surface(
                            Modifier.fillMaxWidth(),
                            color = Color.Transparent,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, glassBorder),
                            shadowElevation = 8.dp
                        ) {
                            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(glassFill).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("RELEASE TYPE", color = muted, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("Album", "Single").forEach { type ->
                                        FilterChip(
                                            selected = projectKind == type,
                                            onClick = { projectKind = type },
                                            label = { Text(type) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = Color(0x553A294C),
                                                selectedLabelColor = warmWhite,
                                                labelColor = muted
                                            )
                                        )
                                    }
                                }
                                Text("ARTWORK", color = muted, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    CoverArt(newProjectCoverUri, Modifier.size(96.dp).clip(RoundedCornerShape(20.dp)))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(if (newProjectCoverUri.isBlank()) "Add your cover" else "Artwork selected",
                                            color = warmWhite, fontWeight = FontWeight.SemiBold)
                                        Text("Square artwork for this release.", color = muted, style = MaterialTheme.typography.bodySmall)
                                        OutlinedButton(
                                            onClick = {
                                                artworkTarget = "create"
                                                coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                            enabled = !artworkBusy
                                        ) {
                                            Icon(Icons.Default.Image, null)
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (artworkBusy) "Saving…" else "Choose artwork")
                                        }
                                    }
                                }
                                artworkError?.let { Text(it, color = softPink, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = albumName, onValueChange = { albumName = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Project title") },
                            placeholder = { Text("Name your release") }, singleLine = true
                        )
                        OutlinedTextField(
                            value = genre, onValueChange = { genre = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Genre") },
                            placeholder = { Text("Alt Pop") }, singleLine = true
                        )
                        OutlinedTextField(
                            value = concept, onValueChange = { concept = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Concept") },
                            placeholder = { Text("What world does this release create?") }, minLines = 3
                        )
                        if (projectKind == "Single") {
                            OutlinedTextField(
                                value = singleTrackName, onValueChange = { singleTrackName = it },
                                modifier = Modifier.fillMaxWidth(), label = { Text("Track title") }, singleLine = true
                            )
                        }
                        Text("RELEASE STAGE", color = muted, style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(top = 4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            releaseStages.chunked(3).forEach { rowStages ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowStages.forEach { stage ->
                                        FilterChip(
                                            selected = newProjectStage == stage,
                                            onClick = { newProjectStage = stage },
                                            label = { Text(stage) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = Color(0x553A294C),
                                                selectedLabelColor = warmWhite,
                                                labelColor = muted
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (albumName.isNotBlank()) {
                                    val title = albumName.trim()
                                    val created = if (projectKind == "Single") {
                                        Project(title, genre.trim(), concept.trim(),
                                            songs = listOf(Song(singleTrackName.trim().ifBlank { title })),
                                            coverUri = newProjectCoverUri, kind = "Single", stage = newProjectStage)
                                    } else {
                                        Project(title, genre.trim(), concept.trim(),
                                            coverUri = newProjectCoverUri, kind = "Album", stage = newProjectStage)
                                    }
                                    projects = projects + created
                                    save()
                                    albumName = ""
                                    singleTrackName = ""
                                    concept = ""
                                    newProjectCoverUri = ""
                                    newProjectStage = "Concept"
                                    page = 2
                                    opened = projects.lastIndex
                                    selectedTrack = -1
                                }
                            },
                            enabled = albumName.isNotBlank() && !artworkBusy,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = bg)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (projectKind == "Single") "Create single" else "Create album",
                                fontWeight = FontWeight.Bold)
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
                                ProjectRow(project, i) { opened = i; selectedTrack = -1; searchQuery = "" }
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
                                    CoverArt(project.coverUri, Modifier.size(104.dp))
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
                                            IconButton(onClick = {
                                                                                                playDemo(demo.uri)
                                            }) {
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
                                                Text("${result.keyLabel}  •  ${result.bpm} BPM" + (result.camelot.takeIf { it.isNotBlank() }?.let { "  •  $it" } ?: "") +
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
                                        CoverArt(project.coverUri, Modifier.size(148.dp))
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
                                            artworkBusy = false; artworkError = null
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
                                        IconButton(
                                            enabled = index > 0,
                                            onClick = { reorderTrack(opened, index, index - 1) }
                                        ) { Icon(Icons.Default.ArrowUpward, "Move track up", tint = if (index > 0) muted else muted.copy(alpha = 0.35f)) }
                                        IconButton(
                                            enabled = index < project.songs.lastIndex,
                                            onClick = { reorderTrack(opened, index, index + 1) }
                                        ) { Icon(Icons.Default.ArrowDownward, "Move track down", tint = if (index < project.songs.lastIndex) muted else muted.copy(alpha = 0.35f)) }
                                        IconButton(
                                            onClick = {
                                                movingTrackIndex = index
                                                moveTargetProjectIndex = projects.indices.firstOrNull { it != opened && projects[it].kind == "Album" } ?: -1
                                                showMoveTrackDialog = true
                                            }
                                        ) { Icon(Icons.Default.DriveFileMove, "Move track to another album", tint = accent) }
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
                        Heading("Appearance")
                        SettingPreference("Dark mode", "Use the darker CREATZ color scheme.", isDarkMode) {
                            onDarkModeChange(it)
                        }
                        Spacer(Modifier.height(12.dp))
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
                        Heading("What's New")
                        OutlinedButton(
                            onClick = { showWhatsNew = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AutoAwesome, null)
                            Spacer(Modifier.width(8.dp))
                            Text("View what's new")
                            Spacer(Modifier.weight(1f))
                            Text("v$appVersion", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.height(12.dp))
                        Heading("About")
                        Column(Modifier.fillMaxWidth().background(card, RoundedCornerShape(16.dp)).padding(16.dp)) {
                            Text("CREATZ", fontWeight = FontWeight.Bold, color = accent)
                            Text("Music Idea Studio • v$appVersion", color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                            Text("Offline-first • Local library", color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        if (showWhatsNew) {
            AlertDialog(
                onDismissRequest = { dismissWhatsNew() },
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accent) },
                title = { Text("What's New in CREATZ") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("Version $appVersion", color = accent, style = MaterialTheme.typography.labelLarge)
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Album artwork", fontWeight = FontWeight.SemiBold)
                            Text("Choose or replace an album cover from your device's photo library, preview it, or remove it.", color = muted)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Track organization", fontWeight = FontWeight.SemiBold)
                            Text("Move tracks up or down to change their order, or move a track to another album.", color = muted)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("More reliable artwork handling", fontWeight = FontWeight.SemiBold)
                            Text("Selected cover images are copied into CREATZ's private storage so the app can keep using them.", color = muted)
                        }
                        Text("We're continuing to improve the studio experience. Thanks for creating with CREATZ.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dismissWhatsNew() }) { Text("Got it", color = accent) }
                }
            )
        }
        if (showEditz && opened in projects.indices) {
            val release = projects[opened]
            AlertDialog(
                onDismissRequest = { showEditz = false },
                title = { Text("Edit release · Editz") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CoverArt(editReleaseCoverUri, Modifier.size(84.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ALBUM ARTWORK", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text(if (editReleaseCoverUri.isBlank()) "No artwork selected" else "Artwork selected", color = muted, style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(
                                    onClick = {
                                        artworkTarget = "edit"
                                        coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    enabled = !artworkBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (artworkBusy) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Saving artwork…")
                                    } else {
                                        Icon(Icons.Default.Image, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (editReleaseCoverUri.isBlank()) "Choose artwork" else "Change artwork")
                                    }
                                }
                                artworkError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                                if (editReleaseCoverUri.isNotBlank()) {
                                    TextButton(onClick = { editReleaseCoverUri = "" }, enabled = !artworkBusy, modifier = Modifier.align(Alignment.Start)) {
                                        Text("Remove artwork", color = muted)
                                    }
                                }
                            }
                        }
                        Text("Choose an image from your device's photo library.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !artworkBusy, onClick = {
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
                        }
                        showEditz = false
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { showEditz = false }) { Text("Cancel") } }
            )
        }
        if (showMoveTrackDialog && opened in projects.indices && movingTrackIndex in projects[opened].songs.indices) {
            val destinationAlbums = projects.indices.filter { it != opened && projects[it].kind == "Album" }
            AlertDialog(
                onDismissRequest = { showMoveTrackDialog = false; movingTrackIndex = -1 },
                title = { Text("Move track to album") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Move “${projects[opened].songs[movingTrackIndex].name}” to:", color = muted)
                        if (destinationAlbums.isEmpty()) {
                            Text("Create another album in Demo Library first.", color = muted)
                        } else {
                            destinationAlbums.forEach { targetIndex ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { moveTargetProjectIndex = targetIndex }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = moveTargetProjectIndex == targetIndex,
                                        onClick = { moveTargetProjectIndex = targetIndex }
                                    )
                                    Column(Modifier.padding(start = 8.dp)) {
                                        Text(projects[targetIndex].name, fontWeight = FontWeight.SemiBold)
                                        Text("${projects[targetIndex].songs.size} tracks", color = muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = moveTargetProjectIndex in destinationAlbums,
                        onClick = {
                            moveTrackToProject(opened, movingTrackIndex, moveTargetProjectIndex)
                            showMoveTrackDialog = false
                            movingTrackIndex = -1
                            moveTargetProjectIndex = -1
                        }
                    ) { Text("Move track") }
                },
                dismissButton = {
                    TextButton(onClick = { showMoveTrackDialog = false; movingTrackIndex = -1 }) { Text("Cancel") }
                }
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
            val current = allDemos.getOrNull(currentIndex) ?: selectedPlayerUri?.let { uri ->
                // Audio opened from Android's Sharesheet is not part of the CREATZ project
                // library. Build a lightweight display model from the active MediaItem so
                // Now Playing still renders its artwork fallback, title and transport controls.
                val mediaItem = player?.currentMediaItem?.takeIf {
                    it.localConfiguration?.uri?.toString() == uri
                }
                val title = mediaItem?.mediaMetadata?.title?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: Uri.parse(uri).lastPathSegment?.takeIf { it.isNotBlank() }
                    ?: "Audio file"
                val album = mediaItem?.mediaMetadata?.albumTitle?.toString()
                    ?.takeIf { it.isNotBlank() } ?: "External audio"
                Triple(
                    Project(name = album, genre = "", concept = ""),
                    Song(name = title),
                    DemoVersion(name = title, uri = uri)
                )
            }
            Dialog(
                onDismissRequest = { selectedPlayerUri = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                val playerDialogView = LocalView.current
                SideEffect {
                    val window = (playerDialogView.parent as? DialogWindowProvider)?.window
                    window?.let {
                        WindowCompat.setDecorFitsSystemWindows(it, false)
                        it.setLayout(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        @Suppress("DEPRECATION")
                        it.decorView.systemUiVisibility = (
                            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            )
                        WindowInsetsControllerCompat(it, it.decorView).apply {
                            hide(WindowInsetsCompat.Type.systemBars())
                            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(0.dp),
                    color = Color(0xFF111019)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        current?.first?.coverUri?.takeIf { it.isNotBlank() }?.let { artworkUri ->
                            CoverArt(artworkUri, Modifier.fillMaxSize().blur(32.dp))
                        }
                        Column(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(Color(0xD9302638), Color(0xD917141E), Color(0xE0100F18)))
                            ).verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selectedPlayerUri = null }) {
                                Icon(Icons.Default.KeyboardArrowDown, "Close player", tint = Color.White)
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
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                shape = RoundedCornerShape(30.dp),
                                color = Color.Transparent,
                                border = BorderStroke(0.dp, Color.Transparent),
                                shadowElevation = 0.dp
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(Modifier.matchParentSize().blur(18.dp)) {
                                        // Multi-layer ambient halo follows the live FFT energy around the artwork.
                                        val active = playingUri != null && playingUri == selectedPlayerUri
                                        var totalEnergy = 0f
                                        var peakEnergy = 0f
                                        if (active) {
                                            for (band in visualizerBars.indices) {
                                                val value = visualizerBars[band].coerceIn(0f, 1f)
                                                totalEnergy += value
                                                if (value > peakEnergy) peakEnergy = value
                                            }
                                        }
                                        val averageEnergy = if (active) totalEnergy / visualizerBars.size else 0f
                                        val energy = (averageEnergy * 1.8f + peakEnergy * 0.42f)
                                            .coerceIn(0f, 1f)
                                        val inset = 12.dp.toPx()
                                        val bounds = Offset(inset, inset)
                                        val haloSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                                        val radius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx())
                                        val haloBrush = Brush.sweepGradient(listOf(
                                            accent.copy(alpha = 0.18f + energy * 0.42f),
                                            violet.copy(alpha = 0.16f + energy * 0.38f),
                                            Color(0xFFFF8AB5).copy(alpha = 0.20f + energy * 0.44f),
                                            Color(0xFF9C8BFF).copy(alpha = 0.16f + energy * 0.38f),
                                            accent.copy(alpha = 0.18f + energy * 0.42f)
                                        ))
                                        drawRoundRect(
                                            brush = haloBrush,
                                            topLeft = bounds,
                                            size = haloSize,
                                            cornerRadius = radius,
                                            style = Stroke(width = (24f + energy * 12f).dp.toPx())
                                        )
                                        drawRoundRect(
                                            brush = haloBrush,
                                            topLeft = bounds,
                                            size = haloSize,
                                            cornerRadius = radius,
                                            style = Stroke(width = (12f + energy * 8f).dp.toPx())
                                        )
                                        drawRoundRect(
                                            brush = haloBrush,
                                            topLeft = bounds,
                                            size = haloSize,
                                            cornerRadius = radius,
                                            style = Stroke(width = (3f + energy * 4f).dp.toPx())
                                        )
                                    }
                                    if (current.first.coverUri.isNotBlank()) {
                                        CoverArt(current.first.coverUri, Modifier.fillMaxSize().padding(12.dp), RoundedCornerShape(26.dp))
                                    } else {
                                        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
                                        current.second.name,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 2
                                    )
                                    Text(
                                        current.second.genre.ifBlank {
                                            if (currentIndex >= 0) "DEMO VERSION" else "AUDIO FILE"
                                        },
                                        color = Color(0xFFE0B5C7),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(top = 5.dp),
                                        maxLines = 1
                                    )
                                    Text(
                                        if (currentIndex >= 0) "${current.first.name} • ${current.third.name}" else current.first.name,
                                        color = Color(0xFFCBC5D0),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 2.dp),
                                        maxLines = 1
                                    )
                                }
                                Icon(Icons.Default.GraphicEq, "Audio playback", tint = accent, modifier = Modifier.size(25.dp))
                            }
                            Slider(
                                value = if (playerDuration > 0) playerPosition.coerceIn(0, playerDuration).toFloat() else 0f,
                                onValueChange = { value ->
                                    playerPosition = value.toInt()
                                    runCatching { player?.seekTo(value.toLong()) }
                                },
                                valueRange = 0f..playerDuration.coerceAtLeast(1).toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = Color(0xFF403844)
                                )
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatPlayerTime(playerPosition), color = Color(0xFFBEB8C5), style = MaterialTheme.typography.labelSmall)
                                Text(
                                    "-${formatPlayerTime((playerDuration - playerPosition).coerceAtLeast(0))}",
                                    color = Color(0xFFBEB8C5),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        shuffleEnabled = !shuffleEnabled
                                        prefs.edit().putBoolean("setting_shuffle", shuffleEnabled).apply()
                                        player?.shuffleModeEnabled = shuffleEnabled
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Shuffle,
                                        contentDescription = if (shuffleEnabled) "Turn shuffle off" else "Turn shuffle on",
                                        modifier = Modifier.size(27.dp),
                                        tint = if (shuffleEnabled) accent else Color(0xFFBEB8C5))
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White.copy(alpha = 0.10f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        val canGoPrevious = if (currentIndex >= 0 && !shuffleEnabled) currentIndex > 0
                                            else player?.let { it.currentMediaItemIndex > 0 } == true
                                        IconButton(
                                            onClick = {
                                                if (currentIndex >= 0 && !shuffleEnabled) {
                                                    allDemos.getOrNull(currentIndex - 1)?.let {
                                                        selectedPlayerUri = it.third.uri
                                                        playDemo(it.third.uri)
                                                    }
                                                } else player?.seekToPreviousMediaItem()
                                            },
                                            enabled = canGoPrevious,
                                            modifier = Modifier.size(50.dp)
                                        ) {
                                            Icon(Icons.Default.SkipPrevious, "Previous demo", modifier = Modifier.size(33.dp),
                                                tint = if (canGoPrevious) Color.White else Color(0xFF77717E))
                                        }
                                        FilledIconButton(
                                            onClick = { playDemo(current.third.uri) },
                                            modifier = Modifier.size(76.dp),
                                            shape = RoundedCornerShape(50),
                                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent)
                                        ) {
                                            Icon(if (playingUri == current.third.uri) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                "Play or pause", modifier = Modifier.size(42.dp), tint = Color.White)
                                        }
                                        val canGoNext = if (currentIndex >= 0 && !shuffleEnabled) currentIndex < allDemos.lastIndex
                                            else player?.let { it.currentMediaItemIndex < it.mediaItemCount - 1 } == true
                                        IconButton(
                                            onClick = {
                                                if (currentIndex >= 0 && !shuffleEnabled) {
                                                    allDemos.getOrNull(currentIndex + 1)?.let {
                                                        selectedPlayerUri = it.third.uri
                                                        playDemo(it.third.uri)
                                                    }
                                                } else player?.seekToNextMediaItem()
                                            },
                                            enabled = canGoNext,
                                            modifier = Modifier.size(50.dp)
                                        ) {
                                            Icon(Icons.Default.SkipNext, "Next demo", modifier = Modifier.size(33.dp),
                                                tint = if (canGoNext) Color.White else Color(0xFF77717E))
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        repeatOne = !repeatOne
                                        prefs.edit().putBoolean("setting_repeat_one", repeatOne).apply()
                                        player?.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Repeat,
                                        contentDescription = if (repeatOne) "Repeat one enabled" else "Repeat off",
                                        modifier = Modifier.size(27.dp),
                                        tint = if (repeatOne) accent else Color(0xFFBEB8C5))
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { showLyricsScreen = true }) {
                                    Icon(Icons.Default.FormatQuote, null, tint = Color.White)
                                    Spacer(Modifier.width(7.dp))
                                    Text("LYRICS", color = Color.White)
                                }
                                TextButton(onClick = { showQueueScreen = true }) {
                                    Icon(Icons.Default.QueueMusic, null, tint = Color.White)
                                    Spacer(Modifier.width(7.dp))
                                    Text("QUEUE", color = Color.White)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val result = analysisResults[current.third.uri]
                                PlayerInfoTile(
                                    Modifier.weight(1f),
                                    "KEY",
                                    result?.keyLabel ?: if (analysisStates[current.third.uri] == "Analyzing…") "Scanning…" else "—",
                                    dark = true
                                )
                                PlayerInfoTile(Modifier.weight(1f), "BPM", result?.bpm?.toString() ?: "—", dark = true)
                            }
                            val lyricLines = remember(current.second.lyrics, current.second.lyricsFormat) {
                                LyricsParser.parse(current.second.lyrics, current.second.lyricsFormat)
                            }
                            if (current.second.lyrics.isNotBlank()) {
                                val activeLyricIndex = lyricLines.indexOfLast { line ->
                                    line.startMs != null && line.startMs <= playerPosition.toLong()
                                }
                                Spacer(Modifier.height(24.dp))
                                Column(
                                    Modifier.fillMaxWidth().background(Color(0xFF211E26), RoundedCornerShape(20.dp)).padding(18.dp)
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("LYRICS", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        Text(current.second.lyricsFormat, color = muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    if (lyricLines.isEmpty()) {
                                        Text("No readable lyric lines found.", color = muted)
                                    } else {
                                        lyricLines.forEachIndexed { index, line ->
                                            val isActive = line.startMs != null && index == activeLyricIndex
                                            Text(
                                                line.text.ifBlank { "♪" },
                                                color = if (isActive) Color.White else muted,
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                                style = if (isActive) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(18.dp))
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0x66302B3A),
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
                                ) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text("NO LYRICS YET", color = Color(0xFFB9B4C2),
                                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Text("Add lyrics from Track details to see them here while listening.",
                                            color = Color(0xFFB9B4C2), style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 6.dp))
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
                        }
                        if (current == null) {
                            Text("This demo is no longer available.", color = muted)
                        }
                        Spacer(Modifier.height(18.dp))
                        }
                    }
                }
            }
        }
        if (showLyricsScreen && selectedPlayerUri != null) {
            val lyricEntry = projects.asSequence().flatMap { project ->
                project.songs.asSequence().flatMap { song ->
                    song.demos.asSequence().map { demo -> Triple(project, song, demo) }
                }
            }.firstOrNull { it.third.uri == selectedPlayerUri }
            if (lyricEntry != null) {
                val lines = remember(lyricEntry.second.lyrics, lyricEntry.second.lyricsFormat) {
                    LyricsParser.parse(lyricEntry.second.lyrics, lyricEntry.second.lyricsFormat)
                }
                val activeIndex = lines.indexOfLast { it.startMs != null && it.startMs <= playerPosition.toLong() }
                Dialog(
                    onDismissRequest = { showLyricsScreen = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                ) {
                    val lyricsDialogView = LocalView.current
                    SideEffect {
                        val window = (lyricsDialogView.parent as? DialogWindowProvider)?.window
                        window?.let {
                            WindowCompat.setDecorFitsSystemWindows(it, false)
                            it.setLayout(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            WindowInsetsControllerCompat(it, it.decorView).apply {
                                hide(WindowInsetsCompat.Type.systemBars())
                                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            }
                        }
                    }
                    val lyricsListState = rememberLazyListState()
                    LaunchedEffect(showLyricsScreen, playingUri, selectedPlayerUri) {
                        while (showLyricsScreen) {
                            val controller = player
                            if (controller != null && controller.currentMediaItem != null) {
                                playerPosition = controller.currentPosition.coerceAtLeast(0L)
                                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                playerDuration = controller.duration.coerceAtLeast(0L)
                                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            }
                            delay(100)
                        }
                    }
                    LaunchedEffect(activeIndex) {
                        if (activeIndex >= 0) lyricsListState.animateScrollToItem(activeIndex)
                    }
                    Box(Modifier.fillMaxSize().background(Color(0xFF100E15))) {
                        lyricEntry.first.coverUri.takeIf { it.isNotBlank() }?.let { uri ->
                            CoverArt(uri, Modifier.fillMaxSize().blur(38.dp))
                        }
                        Box(Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(0xB90D0B12), Color(0xD916111D), Color(0xF5100E15)))
                        ))
                        Column(
                            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { showLyricsScreen = false }) {
                                    Icon(Icons.Default.KeyboardArrowDown, "Back to player", tint = Color.White)
                                }
                                Spacer(Modifier.weight(1f))
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("LYRICS", color = Color.White, fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(lyricEntry.second.name, color = Color(0xFFCEC6D2),
                                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                                Spacer(Modifier.weight(1f))
                                Spacer(Modifier.size(48.dp))
                            }
                            Spacer(Modifier.height(18.dp))
                            if (lines.isEmpty()) {
                                Text(
                                    lyricEntry.second.lyrics.ifBlank { "No lyrics yet. Add lyrics from Track details." },
                                    color = Color(0xFFE3DDE7), style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                                )
                            } else {
                                LazyColumn(
                                    state = lyricsListState,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentPadding = PaddingValues(bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    items(lines.size) { index ->
                                        val line = lines[index]
                                        val active = index == activeIndex
                                        Text(
                                            line.text.ifBlank { "♪" },
                                            color = if (active) Color.White else Color(0xFFB8AFBF).copy(alpha = 0.62f),
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            style = if (active) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                                            modifier = Modifier.fillMaxWidth().clickable(enabled = line.startMs != null) {
                                                val timestamp = line.startMs ?: return@clickable
                                                playerPosition = timestamp.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                                player?.seekTo(timestamp)
                                                if (player?.isPlaying != true) player?.play()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showQueueScreen && selectedPlayerUri != null) {
            val queueEntries = projects.flatMap { project ->
                project.songs.flatMap { song ->
                    song.demos.map { demo -> Triple(project, song, demo) }
                }
            }
            Dialog(
                onDismissRequest = { showQueueScreen = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF17141D),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                ) {
                    Column(Modifier.fillMaxSize().padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("PLAY QUEUE", color = Color.White, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { showQueueScreen = false }) {
                                Icon(Icons.Default.Close, "Close queue", tint = Color.White)
                            }
                        }
                        Text("${queueEntries.size} tracks in your library queue", color = Color(0xFFBEB8C5),
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(queueEntries) { entry ->
                                val isCurrent = entry.third.uri == selectedPlayerUri
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(if (isCurrent) Color(0x553E3046) else Color.Transparent,
                                            RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedPlayerUri = entry.third.uri
                                            playDemo(entry.third.uri)
                                            showQueueScreen = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(if (isCurrent) Icons.Default.Equalizer else Icons.Default.MusicNote,
                                        null, tint = if (isCurrent) accent else Color(0xFFBEB8C5))
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.second.name, color = Color.White, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1)
                                        Text("${entry.first.name} • ${entry.third.name}", color = Color(0xFFBEB8C5),
                                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                    if (isCurrent) Text("PLAYING", color = accent,
                                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showTrackEditor) {
            AlertDialog(
                onDismissRequest = { if (!lyricsImportBusy) showTrackEditor = false },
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
                            Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(8.dp)); Text(if (lyricsImportBusy) "Importing lyrics…" else "Import LRC / QRC / TTML / Text file")
                        }
                        if (lyricsImportBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        lyricsImportError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                        OutlinedTextField(trackLyrics, { trackLyrics = it; trackLyricsFormat = "Plain Text"; trackLyricsFileName = "" }, label = { Text("Lyrics text") }, minLines = 5, enabled = !lyricsImportBusy)
                        Text("Imported timestamped files keep their timing until you edit the text manually.", color = muted, style = MaterialTheme.typography.labelSmall)
                        OutlinedTextField(trackProductionNotes, { trackProductionNotes = it }, label = { Text("Production notes") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !lyricsImportBusy, onClick = {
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
                dismissButton = { TextButton(enabled = !lyricsImportBusy, onClick = { showTrackEditor = false }) { Text("Cancel") } }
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
                            Text("${result.bpm} BPM${result.camelot.takeIf { it.isNotBlank() }?.let { "  •  $it" } ?: ""}", style = MaterialTheme.typography.titleLarge, color = accent)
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
                                    var output: File? = null
                                    val result = runCatching {
                                        File.createTempFile("creatz_edited_", ".mp3", ctx.cacheDir).also {
                                            output = it
                                        }
                                    }.mapCatching { tempFile ->
                                        Mp3MetadataEditor.writeCopy(
                                            ctx, Uri.parse(source), tempFile,
                                            Mp3Metadata(metadataTitle, metadataArtist, metadataAlbum, metadataGenre, metadataYear, metadataTrack)
                                        )
                                        tempFile
                                    }
                                    mainHandler.post {
                                        result.onSuccess { tempFile ->
                                            pendingMetadataFile = tempFile
                                            pendingMetadataUri = source
                                            metadataSaveLauncher.launch("CREATZ_edited.mp3")
                                        }.onFailure {
                                            metadataBusy = false
                                            output?.delete()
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
                onDismissRequest = { showDialog = false },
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
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (albumName.isNotBlank()) {
                            val title = albumName.trim()
                            val created = if (projectKind == "Single") {
                                Project(title, genre.trim(), concept.trim(),
                                    songs = listOf(Song(singleTrackName.trim().ifBlank { title })),
                                    kind = "Single")
                            } else {
                                Project(title, genre.trim(), concept.trim(), kind = "Album")
                            }
                            projects = projects + created
                            save()
                            albumName = ""
                            singleTrackName = ""
                            concept = ""
                            showDialog = false
                            page = 2
                            opened = -1
                            selectedTrack = -1
                        }
                    }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
            )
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
    val scheme = MaterialTheme.colorScheme
    val themedGlass = Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surface))
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.10f)),
        shadowElevation = 6.dp
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(themedGlass).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = scheme.onSurface, fontWeight = FontWeight.SemiBold)
                Text(description, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp))
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun PlayerInfoTile(modifier: Modifier, label: String, value: String, dark: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val themedGlass = Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surface))
    Surface(
        modifier,
        color = if (dark) Color(0x66302B3A) else Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (dark) Color.White.copy(alpha = 0.14f) else scheme.onSurface.copy(alpha = 0.10f)),
        shadowElevation = if (dark) 10.dp else 6.dp
    ) {
        Column(Modifier.background(
            if (dark) Brush.linearGradient(listOf(Color(0x553C3548), Color(0x33201D29))) else themedGlass
        ).padding(16.dp)) {
            Text(label, color = if (dark) Color(0xFFB9B4C2) else scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text(value, color = scheme.onSurface,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp), maxLines = 1)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
}

@Composable
private fun Placeholder(title: String, body: String) {
    val scheme = MaterialTheme.colorScheme
    val themedGlass = Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surface))
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 14.dp),
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.10f)),
        shadowElevation = 6.dp
    ) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(themedGlass).padding(18.dp)) {
            Text(title, color = scheme.onSurface, fontWeight = FontWeight.SemiBold)
            Text(body, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun CoverArt(
    uri: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A2A6E), Color(0xFFFF5C93)))),
        contentAlignment = Alignment.Center
    ) {
        if (uri.isNotBlank()) {
            AsyncImage(
                model = Uri.parse(uri),
                contentDescription = "Album artwork",
                modifier = Modifier.fillMaxSize().clip(shape),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

ckage com.creatz.music

import android.content.Intent
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.BufferedOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import coil3.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

private val bg = Color(0xFFF7F7F9)
private val card = Color.White
private val muted = Color(0xFF77777F)
private val accent = Color(0xFFE51D3E)
private val violet = Color(0xFFB8A8F5)
private val softPink = Color(0xFFE51D3E)
private val warmWhite = Color(0xFF111114)
private val glassBorder = Color(0x14000000)
private val glassFill = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.72f)))

private val releaseStages = listOf("Concept", "Writing", "Recording", "Mixing", "Mastering", "Completed")
private val trackStages = listOf("Idea", "Writing", "Recording", "Mixing", "Mastered")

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
    val lyricsFormat: String = "Plain Text",
    val lyricsFileName: String = "",
    val productionNotes: String = "",
    val status: String = "Idea"
)
data class Project(
    val name: String,
    val genre: String,
    val concept: String,
    val songs: List<Song> = emptyList(),
    val coverUri: String = "",
    val moodboard: String = "",
    val kind: String = "Album",
    val stage: String = "Concept"
)

private fun parseProjects(json: String): List<Project> = runCatching {
    val arr = JSONArray(json)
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
                            favorite = d.optBoolean("favorite", false)
                        )
                    }.filter { it.uri.isNotBlank() }
                } else {
                    val legacy = s.optString("audio")
                    if (legacy.isNotBlank()) listOf(DemoVersion("Original demo", legacy)) else emptyList()
                }
                Song(
                    name = s.optString("name"), demos = demos,
                    genre = s.optString("genre"), bpm = s.optString("bpm"),
                    musicalKey = s.optString("musicalKey"), lyrics = s.optString("lyrics"),
                    lyricsFormat = s.optString("lyricsFormat", "Plain Text"),
                    lyricsFileName = s.optString("lyricsFileName"),
                    productionNotes = s.optString("productionNotes"),
                    status = s.optString("status", "Idea")
                )
            }
        ).copy(
            coverUri = p.optString("coverUri"),
            moodboard = p.optString("moodboard"),
            kind = p.optString("kind", "Album").let { if (it == "Single") "Single" else "Album" },
            stage = p.optString("stage", "Concept").ifBlank { "Concept" }
        )
    }
}.getOrDefault(emptyList())

private fun serializeProjects(source: List<Project>, backupPaths: Map<String, String>? = null): String {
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
                    .put("favorite", d.favorite))
            }
            songs.put(JSONObject()
                .put("name", s.name).put("demos", demos)
                .put("genre", s.genre).put("bpm", s.bpm)
                .put("musicalKey", s.musicalKey).put("lyrics", s.lyrics)
                .put("lyricsFormat", s.lyricsFormat).put("lyricsFileName", s.lyricsFileName)
                .put("productionNotes", s.productionNotes).put("status", s.status))
        }
        val coverPath = backupPaths?.get(p.coverUri)
        arr.put(JSONObject().put("name", p.name).put("genre", p.genre)
            .put("concept", p.concept).put("songs", songs)
            .put("coverUri", if (backupPaths == null) p.coverUri else (coverPath ?: ""))
            .put("coverBackupPath", coverPath ?: "")
            .put("moodboard", p.moodboard).put("kind", p.kind).put("stage", p.stage))
    }
    return arr.toString()
}

class MainActivity : ComponentActivity() {
    private var incomingAudioUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingAudioUris = extractAudioUris(intent)
        setContent { CREATZ(incomingAudioUris) { incomingAudioUris = emptyList() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingAudioUris = extractAudioUris(intent)
    }

    @Suppress("DEPRECATION")
    private fun extractAudioUris(source: Intent?): List<Uri> {
        if (source == null) return emptyList()
        val clipUris = source.clipData?.let { clip ->
            (0 until clip.itemCount).mapNotNull { index -> clip.getItemAt(index).uri }
        }.orEmpty()
        val uris = when (source.action) {
            Intent.ACTION_VIEW -> listOfNotNull(source.data).ifEmpty { clipUris }
            Intent.ACTION_SEND -> clipUris.ifEmpty {
                listOfNotNull(source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            }
            Intent.ACTION_SEND_MULTIPLE -> clipUris.ifEmpty {
                source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            else -> emptyList()
        }
        return uris.distinct()
    }
}

@Composable
fun CREATZ(incomingAudioUris: List<Uri>, onIncomingAudioHandled: () -> Unit) {
    val context = LocalContext.current
    val appearancePrefs = remember { context.getSharedPreferences("creatz", 0) }
    var isDarkMode by remember { mutableStateOf(appearancePrefs.getBoolean("setting_dark_mode", false)) }
    var showSplash by remember {
        mutableStateOf(!appearancePrefs.getBoolean("has_completed_first_launch", false))
    }
    LaunchedEffect(Unit) {
        if (showSplash) {
            delay(650)
            appearancePrefs.edit().putBoolean("has_completed_first_launch", true).apply()
            showSplash = false
        }
    }
    MaterialTheme(colorScheme = if (isDarkMode) darkColorScheme(
        primary = accent, onPrimary = Color.White, secondary = violet, onSecondary = Color.White,
        background = Color(0xFF101014), onBackground = Color(0xFFF5F3F7),
        surface = Color(0xFF1B1920), onSurface = Color(0xFFF5F3F7),
        surfaceVariant = Color(0xFF292630), onSurfaceVariant = Color(0xFFBEB8C5)
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = violet, onSecondary = warmWhite,
        background = bg, onBackground = warmWhite, surface = card, onSurface = warmWhite,
        surfaceVariant = Color(0xFFF0F0F3), onSurfaceVariant = muted
    )) {
        if (showSplash) CREATZLoadingScreen()
        else CREATZMainContent(
            incomingAudioUris,
            onIncomingAudioHandled,
            isDarkMode,
            onDarkModeChange = {
                isDarkMode = it
                appearancePrefs.edit().putBoolean("setting_dark_mode", it).apply()
            }
        )
    }
}

@Composable
private fun CREATZLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.White, Color(0xFFF4F4F7), bg), radius = 900f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(92.dp)
                    .background(Color(0xFF111114), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "C",
                    color = Color.White,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "CREATZ",
                color = warmWhite,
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
private fun CREATZMainContent(
    incomingAudioUris: List<Uri>,
    onIncomingAudioHandled: () -> Unit,
    isDarkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit
) {
    // A single theme-aware palette is shared by every screen and bottom control.
    val bg = if (isDarkMode) Color(0xFF101014) else Color(0xFFF7F7F9)
    val card = if (isDarkMode) Color(0xFF1C1922) else Color.White
    val muted = if (isDarkMode) Color(0xFFBEB8C5) else Color(0xFF77777F)
    val warmWhite = if (isDarkMode) Color(0xFFF5F3F7) else Color(0xFF111114)
    val glassFill = remember(isDarkMode) {
        if (isDarkMode) Brush.linearGradient(listOf(Color(0xCC292431), Color(0xB31B1822)))
        else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.72f)))
    }
    val glassBorder = if (isDarkMode) Color.White.copy(alpha = 0.12f) else Color(0x14000000)
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("creatz", 0) }

    fun readProjects(): List<Project> = parseProjects(prefs.getString("projects", "[]") ?: "[]")

    var projects by remember { mutableStateOf(readProjects()) }
    var autoAnalyze by remember { mutableStateOf(prefs.getBoolean("setting_auto_analyze", true)) }
    var showConfidence by remember { mutableStateOf(prefs.getBoolean("setting_show_confidence", true)) }
    var autoOpenPlayer by remember { mutableStateOf(prefs.getBoolean("setting_auto_open_player", true)) }
    var repeatOne by remember { mutableStateOf(prefs.getBoolean("setting_repeat_one", false)) }
    var shuffleEnabled by remember { mutableStateOf(prefs.getBoolean("setting_shuffle", false)) }
    var page by remember {
        mutableIntStateOf(prefs.getInt("session_page", 0).coerceIn(0, 3))
    }
    val appVersion = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0.1" }
            .getOrDefault("0.1")
    }
    var showWhatsNew by remember { mutableStateOf(false) }
    LaunchedEffect(appVersion) {
        if (prefs.getString("whats_new_seen_version", "") != appVersion) {
            showWhatsNew = true
        }
    }
    fun dismissWhatsNew() {
        prefs.edit().putString("whats_new_seen_version", appVersion).apply()
        showWhatsNew = false
    }
    var searchQuery by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var opened by remember { mutableIntStateOf(prefs.getInt("session_opened_project", -1)) }
    var selectedTrack by remember { mutableIntStateOf(prefs.getInt("session_selected_track", -1)) }
    BackHandler(enabled = page == 2 && (opened >= 0 || selectedTrack >= 0)) {
        if (selectedTrack >= 0) selectedTrack = -1 else opened = -1
    }
    var showDialog by remember { mutableStateOf(false) }
    var projectKind by remember { mutableStateOf("Album") }
    var projectFilter by remember { mutableStateOf("All") }
    var singleTrackName by remember { mutableStateOf("") }
    var albumName by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Alternative R&B") }
    var concept by remember { mutableStateOf("") }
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
    var selectedPlayerUri by remember {
        mutableStateOf(prefs.getString("session_player_uri", null))
    }
    var showLyricsScreen by remember { mutableStateOf(false) }
    var showQueueScreen by remember { mutableStateOf(false) }
    // Player.Listener is keyed by the controller, so read the latest dialog selection.
    val currentSelectedPlayerUri by rememberUpdatedState(selectedPlayerUri)
    var activeDemoUri by remember { mutableStateOf<String?>(null) }
    var playerPosition by remember { mutableIntStateOf(0) }
    var playerDuration by remember { mutableIntStateOf(0) }
    // Reuse the UI-side band buffer; the frame counter invalidates only draw reads.
    val visualizerBars = remember { FloatArray(32) }
    val latestVisualizerBands = remember { FloatArray(32) }
    var visualizerFrame by remember { mutableIntStateOf(0) }

    LaunchedEffect(playingUri) {
        if (playingUri != null) {
            while (true) {
                AudioVisualizerState.copySnapshotInto(latestVisualizerBands)
                for (index in visualizerBars.indices) {
                    visualizerBars[index] =
                        (visualizerBars[index] * 0.42f + latestVisualizerBands[index] * 0.58f)
                            .coerceIn(0f, 1f)
                }
                visualizerFrame++
                delay(40)
            }
        } else {
            visualizerBars.fill(0f)
            visualizerFrame++
        }
    }

    val backupExecutor = remember { Executors.newSingleThreadExecutor() }
    val lyricsExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val persistenceExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val controllerFuture = remember(ctx) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        MediaController.Builder(ctx, token).buildAsync()
    }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }
                .onSuccess { controller ->
                    player = controller
                    controller.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    controller.shuffleModeEnabled = shuffleEnabled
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

    LaunchedEffect(incomingAudioUris, player) {
        if (incomingAudioUris.isEmpty()) return@LaunchedEffect
        val controller = player ?: return@LaunchedEffect
        val items = incomingAudioUris.map { uri ->
            val displayName = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Audio file"
            val externalMetadata = MediaMetadata.Builder()
                .setTitle(displayName)
                .setDisplayTitle(displayName)
                .setArtist("CREATZ")
                .setAlbumTitle("External audio")
                .setIsPlayable(true)
                .build()
            MediaItem.Builder()
                .setUri(uri)
                .setMediaMetadata(externalMetadata)
                .build()
        }
        val firstUri = incomingAudioUris.first()
        runCatching {
            controller.setMediaItems(items)
            controller.prepare()
            controller.play()
        }.onSuccess {
            activeDemoUri = firstUri.toString()
            playingUri = firstUri.toString()
            selectedPlayerUri = firstUri.toString()
            playerPosition = 0
            playerDuration = 0
            playbackMessage = null
        }.onFailure {
            playbackMessage = "CREATZ couldn't open these audio files."
        }
        onIncomingAudioHandled()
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
        // Apply the preference consistently to every play entry point (library,
        // project details, comparisons and queue controls), not just one screen.
        if (autoOpenPlayer) selectedPlayerUri = uri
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

        val queueDetails = projects.flatMap { project ->
            project.songs.flatMap { song ->
                song.demos.map { demo -> Triple(project, song, demo) }
            }
        }
        val startIndex = queueDetails.indexOfFirst { it.third.uri == uri }
        val queueItems = if (startIndex >= 0) {
            queueDetails.map { (project, _, demo) ->
                val metadataBuilder = MediaMetadata.Builder()
                    .setTitle(demo.name)
                    .setDisplayTitle(demo.name)
                    .setArtist(project.name)
                    .setAlbumTitle(project.name)
                    .setIsPlayable(true)
                project.coverUri.takeIf { it.isNotBlank() }?.let {
                    metadataBuilder.setArtworkUri(Uri.parse(it))
                }
                MediaItem.Builder()
                    .setUri(Uri.parse(demo.uri))
                    .setMediaMetadata(metadataBuilder.build())
                    .build()
            }
        } else {
            val externalMetadata = MediaMetadata.Builder()
                .setTitle("CREATZ Demo")
                .setDisplayTitle("CREATZ Demo")
                .setArtist("CREATZ")
                .setIsPlayable(true)
                .build()
            listOf(MediaItem.Builder().setUri(Uri.parse(uri)).setMediaMetadata(externalMetadata).build())
        }

        runCatching {
            controller.setMediaItems(queueItems, if (startIndex >= 0) startIndex else 0, 0L)
            controller.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            controller.shuffleModeEnabled = shuffleEnabled
            controller.prepare()
            controller.play()
        }.onSuccess {
            activeDemoUri = uri
            playingUri = uri
            playerPosition = 0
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
                    val currentUri = mediaItem?.localConfiguration?.uri?.toString()
                    activeDemoUri = currentUri
                    // A queue transition can happen without an isPlaying change callback.
                    // Keep the open player dialog and its artwork on the newly active item.
                    if (currentSelectedPlayerUri != null) selectedPlayerUri = currentUri
                    playingUri = if (controller.isPlaying) currentUri else null
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        // The queue advances automatically in order; only clear the
                        // UI state after the final item has actually finished.
                        playingUri = null
                        playerPosition = 0
                    }
                }
            }
            controller.addListener(listener)
            onDispose { controller.removeListener(listener) }
        }
    }

    LaunchedEffect(page, opened, selectedTrack, selectedPlayerUri) {
        prefs.edit()
            .putInt("session_page", page)
            .putInt("session_opened_project", opened)
            .putInt("session_selected_track", selectedTrack)
            .putString("session_player_uri", selectedPlayerUri)
            .apply()
    }

    fun save() {
        val snapshot = projects
        persistenceExecutor.execute {
            val serialized = serializeProjects(snapshot)
            prefs.edit().putString("projects", serialized).apply()
        }
    }

    fun reorderTrack(projectIndex: Int, fromIndex: Int, toIndex: Int) {
        if (projectIndex !in projects.indices) return
        val songs = projects[projectIndex].songs.toMutableList()
        if (fromIndex !in songs.indices || toIndex !in songs.indices || fromIndex == toIndex) return
        val track = songs.removeAt(fromIndex)
        songs.add(toIndex, track)
        projects = projects.toMutableList().also { list ->
            list[projectIndex] = list[projectIndex].copy(songs = songs)
        }
        save()
    }

    fun moveTrackToProject(sourceProjectIndex: Int, trackIndex: Int, targetProjectIndex: Int) {
        if (sourceProjectIndex !in projects.indices || targetProjectIndex !in projects.indices ||
            sourceProjectIndex == targetProjectIndex || trackIndex !in projects[sourceProjectIndex].songs.indices ||
            projects[targetProjectIndex].kind != "Album") return
        val updated = projects.toMutableList()
        val sourceSongs = updated[sourceProjectIndex].songs.toMutableList()
        val track = sourceSongs.removeAt(trackIndex)
        val targetSongs = updated[targetProjectIndex].songs.toMutableList()
        targetSongs.add(track)
        updated[sourceProjectIndex] = updated[sourceProjectIndex].copy(songs = sourceSongs)
        updated[targetProjectIndex] = updated[targetProjectIndex].copy(songs = targetSongs)
        projects = updated
        selectedTrack = -1
        save()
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
    var showMoveTrackDialog by remember { mutableStateOf(false) }
    var movingTrackIndex by remember { mutableIntStateOf(-1) }
    var moveTargetProjectIndex by remember { mutableIntStateOf(-1) }
    var editReleaseName by remember { mutableStateOf("") }
    var editReleaseGenre by remember { mutableStateOf("") }
    var editReleaseDescription by remember { mutableStateOf("") }
    var editReleaseCoverUri by remember { mutableStateOf("") }
    var newProjectCoverUri by remember { mutableStateOf("") }
    var artworkTarget by remember { mutableStateOf("create") }
    var artworkBusy by remember { mutableStateOf(false) }
    var artworkError by remember { mutableStateOf<String?>(null) }
    var editReleaseStage by remember { mutableStateOf("Concept") }
    var newProjectStage by remember { mutableStateOf("Concept") }

    DisposableEffect(backupExecutor, lyricsExecutor, analysisExecutor, persistenceExecutor) {
        onDispose {
            backupExecutor.shutdown()
            lyricsExecutor.shutdown()
            analysisExecutor.shutdown()
            persistenceExecutor.shutdown()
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
                                        val coverPath = "images/${++index}_cover.jpg"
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
            backupMessage = "Restoring backup…"
            backupExecutor.execute {
                val extracted = mutableMapOf<String, String>()
                val createdFiles = mutableListOf<File>()
                var restoreCommitted = false
                try {
                    val audioDirectory = File(ctx.filesDir, "creatz_audio").apply { mkdirs() }
                    val imageDirectory = File(ctx.filesDir, "creatz_images").apply { mkdirs() }
                    var metadataText: String? = null
                    var totalBytes = 0L
                    var entryCount = 0
                    ctx.contentResolver.openInputStream(source)?.use { input ->
                        ZipInputStream(BufferedInputStream(input)).use { zip ->
                            var entry = zip.nextEntry
                            while (entry != null) {
                                entryCount++
                                if (entryCount > 10_000) throw IllegalArgumentException("Backup contains too many entries.")
                                if (!entry.isDirectory && entry.name == "backup.json") {
                                    // Enforce the metadata limit while reading; readBytes() would
                                    // allocate the entire untrusted ZIP entry before checking it.
                                    val metadata = ByteArrayOutputStream()
                                    val buffer = ByteArray(8 * 1024)
                                    var count = zip.read(buffer)
                                    while (count >= 0) {
                                        if (count > 0) {
                                            if (metadata.size().toLong() + count > 20L * 1024 * 1024) {
                                                throw IllegalArgumentException("Backup metadata is too large.")
                                            }
                                            metadata.write(buffer, 0, count)
                                        }
                                        count = zip.read(buffer)
                                    }
                                    metadataText = metadata.toString(Charsets.UTF_8.name())
                                } else if (!entry.isDirectory && (entry.name.startsWith("audio/") || entry.name.startsWith("images/"))) {
                                    val fileName = entry.name.substringAfterLast('/')
                                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    if (fileName.isNotBlank() && fileName != "." && fileName != "..") {
                                        val targetDirectory = if (entry.name.startsWith("images/")) imageDirectory else audioDirectory
                                        val target = File.createTempFile("creatz_", "_$fileName", targetDirectory)
                                        createdFiles += target
                                        target.outputStream().buffered().use { out ->
                                            val buffer = ByteArray(16 * 1024)
                                            var count = zip.read(buffer)
                                            while (count >= 0) {
                                                if (count > 0) {
                                                    totalBytes += count
                                                    if (totalBytes > 2L * 1024 * 1024 * 1024) throw IllegalArgumentException("Backup audio exceeds the 2 GB safety limit.")
                                                    out.write(buffer, 0, count)
                                                }
                                                count = zip.read(buffer)
                                            }
                                        }
                                        extracted[entry.name] = target.absolutePath
                                    }
                                }
                                zip.closeEntry()
                                entry = zip.nextEntry
                            }
                        }
                    } ?: throw IllegalStateException("Could not open the selected backup.")
                    val metadata = JSONObject(metadataText ?: throw IllegalArgumentException("backup.json was not found."))
                    if (metadata.optString("format") != "CREATZ_BACKUP" || metadata.optInt("version") != 1) {
                        throw IllegalArgumentException("This backup format is not supported.")                    }
                    val restoredProjects = metadata.getJSONArray("projects")
                    for (i in 0 until restoredProjects.length()) {
                        val projectObject = restoredProjects.getJSONObject(i)
                        val coverPath = projectObject.optString("coverBackupPath")
                        extracted[coverPath]?.let { projectObject.put("coverUri", Uri.fromFile(File(it)).toString()) }
                        projectObject.remove("coverBackupPath")
                        val songs = projectObject.optJSONArray("songs") ?: JSONArray()
                        for (j in 0 until songs.length()) {
                            val demos = songs.getJSONObject(j).optJSONArray("demos") ?: JSONArray()
                            val validDemos = JSONArray()
                            for (k in 0 until demos.length()) {
                                val demo = demos.getJSONObject(k)
                                val audioPath = demo.optString("backupPath")
                                val restoredFile = extracted[audioPath]
                                if (restoredFile != null) {
                                    demo.put("uri", Uri.fromFile(File(restoredFile)).toString())
                                    demo.remove("backupPath")
                                    validDemos.put(demo)
                                }
                            }
                            songs.getJSONObject(j).put("demos", validDemos)
                        }
                    }
                    val restoredJson = restoredProjects.toString()
                    if (!prefs.edit().putString("projects", restoredJson).commit()) {
                        throw IllegalStateException("Could not save restored projects.")
                    }
                    restoreCommitted = true
                    // Restored media lives in dedicated directories. Once the new library is
                    // committed, remove old restore files and duplicate ZIP entries that are
                    // not referenced by the newly restored projects.
                    val retainedFiles = extracted.values.toSet()
                    listOf(audioDirectory, imageDirectory).forEach { directory ->
                        runCatching {
                            directory.listFiles()?.forEach { file ->
                                if (file.absolutePath !in retainedFiles) file.delete()
                            }
                        }
                    }
                    mainHandler.post {
                        projects = parseProjects(restoredJson)
                        opened = -1
                        page = 0
                        compareA = null
                        compareB = null
                        stopPlayback()
                        backupBusy = false
                        backupMessage = "Restore complete. ${projects.size} release(s) recovered."
                    }
                } catch (error: Exception) {
                    if (!restoreCommitted) {
                        createdFiles.forEach { file -> runCatching { file.delete() } }
                    }
                    mainHandler.post {
                        backupBusy = false
                        backupMessage = "Restore failed: ${error.message ?: "unknown error"}"
                    }
                }
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            artworkBusy = true
            artworkError = null
            backupExecutor.execute {
                val savedArtwork = runCatching {
                    val artworkDirectory = File(ctx.filesDir, "album_artwork").apply { mkdirs() }
                    val artworkFile = File(artworkDirectory, "cover_${System.currentTimeMillis()}.img")
                    try {
                        val input = ctx.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("The selected image could not be opened.")
                        input.use { source ->
                            artworkFile.outputStream().buffered().use { target ->
                                val buffer = ByteArray(16 * 1024)
                                var total = 0L
                                var count = source.read(buffer)
                                while (count >= 0) {
                                    if (count > 0) {
                                        total += count
                                        if (total > 30L * 1024 * 1024) {
                                            throw IllegalStateException("Artwork image is larger than 30 MB.")
                                        }
                                        target.write(buffer, 0, count)
                                    }
                                    count = source.read(buffer)
                                }
                            }
                        }
                        Uri.fromFile(artworkFile).toString()
                    } catch (error: Exception) {
                        artworkFile.delete()
                        throw error
                    }
                }
                mainHandler.post {
                    artworkBusy = false
                    savedArtwork.onSuccess {
                        if (artworkTarget == "edit") editReleaseCoverUri = it else newProjectCoverUri = it
                    }.onFailure { artworkError = it.message ?: "Could not save the selected artwork." }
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
            lyricsExecutor.execute {
                val result = runCatching {
                    val displayName = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        .orEmpty()
                    val content = ctx.contentResolver.openInputStream(uri)?.use { source ->
                        source.bufferedReader(Charsets.UTF_8).use { reader ->
                            val text = StringBuilder()
                            val buffer = CharArray(8 * 1024)
                            var count = reader.read(buffer)
                            while (count >= 0) {
                                if (count > 0) {
                                    if (text.length.toLong() + count > 1_048_576L) {
                                        throw IllegalStateException("Lyrics file is larger than 1 MB.")
                                    }
                                    text.append(buffer, 0, count)
                                }
                                count = reader.read(buffer)
                            }
                            text.toString()
                        }
                    } ?: throw IllegalStateException("Could not read this lyrics file.")
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    val format = when {
                        extension == "qrc" -> "QRC"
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

    Scaffold(
            containerColor = bg,
            bottomBar = {
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                if (isDarkMode) listOf(
                                    Color(0xFF191720),
                                    Color(0xFF0D0C11)
                                ) else listOf(
                                    bg,
                                    Color(0xFFF0F0F4)
                                )
                            )
                        )
                        .navigationBarsPadding()
                ) {
                    val activeDemo = projects.asSequence().flatMap { project ->
                        project.songs.asSequence().flatMap { song ->
                            song.demos.asSequence().map { demo -> Triple(project, song, demo) }
                        }
                    }.firstOrNull { it.third.uri == activeDemoUri } ?: activeDemoUri?.let { uri ->
                        val mediaItem = player?.currentMediaItem?.takeIf {
                            it.localConfiguration?.uri?.toString() == uri
                        }
                        val title = mediaItem?.mediaMetadata?.title?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: Uri.parse(uri).lastPathSegment?.takeIf { it.isNotBlank() }
                            ?: "Audio file"
                        val album = mediaItem?.mediaMetadata?.albumTitle?.toString()
                            ?.takeIf { it.isNotBlank() } ?: "External audio"
                        Triple(
                            Project(name = album, genre = "", concept = ""),
                            Song(name = title),
                            DemoVersion(name = title, uri = uri)
                        )
                    }
                    if (activeDemo != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                            color = if (isDarkMode) Color(0xE6221F29) else Color(0xEFFFFFFF),
                            shape = RoundedCornerShape(30.dp),
                            border = BorderStroke(1.dp, glassBorder),
                            tonalElevation = 0.dp,
                            shadowElevation = 12.dp
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable { selectedPlayerUri = activeDemo.third.uri }
                                        .padding(start = 11.dp, end = 8.dp, top = 10.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(44.dp).background(Brush.linearGradient(listOf(accent, violet)), RoundedCornerShape(22.dp)),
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
                                            color = warmWhite
                                        )
                                        Text(
                                            "Unknown  ·  ${activeDemo.first.name}",
                                            maxLines = 1,
                                            color = muted,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                    }
                                    IconButton(onClick = { playDemo(activeDemo.third.uri) }) {
                                        Icon(
                                            if (playingUri == activeDemo.third.uri) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (playingUri == activeDemo.third.uri) "Pause" else "Play",
                                            tint = accent,
                                            modifier = Modifier.size(27.dp)
                                        )
                                    }
                                    IconButton(onClick = { selectedPlayerUri = activeDemo.third.uri }) {
                                        Icon(Icons.Default.OpenInFull, contentDescription = "Open full player", tint = muted)
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { if (playerDuration > 0) (playerPosition.toFloat() / playerDuration).coerceIn(0f, 1f) else 0f },
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                    color = accent,
                                    trackColor = if (isDarkMode) Color(0xFF45404D) else Color(0xFFE5E5EA)
                                )
                            }
                        }
                    }
                    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        color = if (isDarkMode) Color(0xE6221F29) else Color(0xEFFFFFFF), shape = RoundedCornerShape(34.dp),
                        border = BorderStroke(1.dp, glassBorder), shadowElevation = 14.dp) {
                        Row(Modifier.background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.035f))))
                            .padding(horizontal = 7.dp, vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            listOf("Home", "CREATZ", "Library", "Settings").forEachIndexed { i, label ->
                                val targetPage = when (i) { 0 -> 0; 1 -> 1; 2 -> 2; else -> 4 }
                                val icon = when (i) { 0 -> Icons.Default.Home; 1 -> Icons.Default.AutoAwesome; 2 -> Icons.Default.LibraryMusic; else -> Icons.Default.Tune }
                                val selected = page == targetPage
                                Column(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp))
                                    .background(if (selected) Brush.linearGradient(listOf(Color(0x22E51D3E), Color(0x12E51D3E)))
                                        else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                    .clickable { page = targetPage; opened = -1; selectedTrack = -1 },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Icon(icon, contentDescription = label, tint = if (selected) accent else muted, modifier = Modifier.size(21.dp))
                                    Text(label, color = if (selected) warmWhite else muted, style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            },
        ) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad)
                    .background(
                        if (isDarkMode) Brush.verticalGradient(
                            listOf(Color(0xFF111015), Color(0xFF191720), Color(0xFF0D0C11))
                        ) else Brush.verticalGradient(listOf(Color(0xFFFFFFFF), bg, Color(0xFFF0F0F4)))
                    )
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Home", color = warmWhite, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.headlineSmall)
                        Text("Your music space", color = muted, style = MaterialTheme.typography.labelMedium)
                    }
                    Box(Modifier.size(40.dp).background(if (isDarkMode) Color(0xFF302B38) else Color(0xFFE8E8ED), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) { Text("XO", color = warmWhite, fontWeight = FontWeight.ExtraBold) }
                }
                when (page) {
                    0 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 22.dp)) {
                            Text("YOUR CREATIVE SPACE", color = muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("Your Studio", style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold, lineHeight = 36.sp)
                            Text("Shape your next sound.", color = muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("Album" to Icons.Default.Album, "Single" to Icons.Default.MusicNote).forEachIndexed { index, item ->
                                Surface(Modifier.weight(1f).height(76.dp).clickable { projectKind = item.first; page = 1 },
                                    color = Color.Transparent, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, glassBorder), shadowElevation = 8.dp) {
                                    Row(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(glassFill).padding(horizontal = 15.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(item.second, null, tint = if (index == 0) Color(0xFFFF8FB5) else Color(0xFFB79CFF))
                                        Text("Create ${item.first}", color = warmWhite, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                        val totalTracks = projects.sumOf { it.songs.size }
                        val totalDemos = projects.sumOf { release -> release.songs.sumOf { it.demos.size } }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("RELEASES" to projects.size.toString(), "TRACKS" to totalTracks.toString(),
                                "DEMOS" to totalDemos.toString()).forEach { item ->
                                Surface(Modifier.weight(1f), color = Color.Transparent, shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, glassBorder), shadowElevation = 8.dp) {
                                    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(glassFill).padding(vertical = 12.dp, horizontal = 14.dp)) {
                                        Text(item.first, color = muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        Text(item.second, color = warmWhite, style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Heading("Recent Projects")
                        if (projects.isEmpty()) {
                            Surface(Modifier.fillMaxWidth(), color = card, shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.LibraryMusic, null, tint = accent, modifier = Modifier.size(30.dp))
                                    Text("Start your music collection", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    Text("Create an album or single and your releases will appear here.",
                                        color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        projects.firstOrNull()?.let { p ->
                            val index = projects.indexOf(p)
                            Surface(Modifier.fillMaxWidth().clickable { opened = index; selectedTrack = -1; page = 2 },
                                color = Color.Transparent, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, glassBorder), shadowElevation = 8.dp) {
                                Row(Modifier.clip(RoundedCornerShape(24.dp)).background(glassFill).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CoverArt(p.coverUri, Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)))
                                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                        Text(p.name, color = warmWhite, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                        Text("${p.kind} · ${p.songs.size} tracks", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp))
                                        Text(p.stage, color = softPink, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 7.dp))
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = muted)
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Heading("Your Releases")
                            TextButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }) { Text("Open Library", color = Color(0xFFFF8FB5)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            projects.take(3).forEachIndexed { i, p ->
                                Column(Modifier.width(108.dp).clickable { opened = i; selectedTrack = -1; page = 2 }) {
                                    Box(Modifier.size(108.dp).clip(RoundedCornerShape(20.dp))) {
                                        if (p.coverUri.isNotBlank()) CoverArt(p.coverUri, Modifier.fillMaxSize())
                                        else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A2A6E), if (i % 2 == 0) accent else violet))))
                                    }
                                    Text(p.name, color = warmWhite, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { page = 2; opened = -1; selectedTrack = -1 }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.LibraryMusic, null); Spacer(Modifier.width(8.dp)); Text("Open Library")
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    1 -> {
                        Text("CREATE", color = softPink, style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Create", color = warmWhite, style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
                        Surface(
                            Modifier.fillMaxWidth(),
                            color = Color.Transparent,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, glassBorder),
                            shadowElevation = 8.dp
                        ) {
                            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(glassFill).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("RELEASE TYPE", color = muted, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("Album", "Single").forEach { type ->
                                        FilterChip(
                                            selected = projectKind == type,
                                            onClick = { projectKind = type },
                                            label = { Text(type) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = Color(0x553A294C),
                                                selectedLabelColor = warmWhite,
                                                labelColor = muted
                                            )
                                        )
                                    }
                                }
                                Text("ARTWORK", color = muted, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    CoverArt(newProjectCoverUri, Modifier.size(96.dp).clip(RoundedCornerShape(20.dp)))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(if (newProjectCoverUri.isBlank()) "Add your cover" else "Artwork selected",
                                            color = warmWhite, fontWeight = FontWeight.SemiBold)
                                        Text("Square artwork for this release.", color = muted, style = MaterialTheme.typography.bodySmall)
                                        OutlinedButton(
                                            onClick = {
                                                artworkTarget = "create"
                                                coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                            enabled = !artworkBusy
                                        ) {
                                            Icon(Icons.Default.Image, null)
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (artworkBusy) "Saving…" else "Choose artwork")
                                        }
                                    }
                                }
                                artworkError?.let { Text(it, color = softPink, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = albumName, onValueChange = { albumName = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Project title") },
                            placeholder = { Text("Name your release") }, singleLine = true
                        )
                        OutlinedTextField(
                            value = genre, onValueChange = { genre = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Genre") },
                            placeholder = { Text("Alt Pop") }, singleLine = true
                        )
                        OutlinedTextField(
                            value = concept, onValueChange = { concept = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Concept") },
                            placeholder = { Text("What world does this release create?") }, minLines = 3
                        )
                        if (projectKind == "Single") {
                            OutlinedTextField(
                                value = singleTrackName, onValueChange = { singleTrackName = it },
                                modifier = Modifier.fillMaxWidth(), label = { Text("Track title") }, singleLine = true
                            )
                        }
                        Text("RELEASE STAGE", color = muted, style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(top = 4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            releaseStages.chunked(3).forEach { rowStages ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowStages.forEach { stage ->
                                        FilterChip(
                                            selected = newProjectStage == stage,
                                            onClick = { newProjectStage = stage },
                                            label = { Text(stage) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = Color(0x553A294C),
                                                selectedLabelColor = warmWhite,
                                                labelColor = muted
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (albumName.isNotBlank()) {
                                    val title = albumName.trim()
                                    val created = if (projectKind == "Single") {
                                        Project(title, genre.trim(), concept.trim(),
                                            songs = listOf(Song(singleTrackName.trim().ifBlank { title })),
                                            coverUri = newProjectCoverUri, kind = "Single", stage = newProjectStage)
                                    } else {
                                        Project(title, genre.trim(), concept.trim(),
                                            coverUri = newProjectCoverUri, kind = "Album", stage = newProjectStage)
                                    }
                                    projects = projects + created
                                    save()
                                    albumName = ""
                                    singleTrackName = ""
                                    concept = ""
                                    newProjectCoverUri = ""
                                    newProjectStage = "Concept"
                                    page = 2
                                    opened = projects.lastIndex
                                    selectedTrack = -1
                                }
                            },
                            enabled = albumName.isNotBlank() && !artworkBusy,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = bg)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (projectKind == "Single") "Create single" else "Create album",
                                fontWeight = FontWeight.Bold)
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
                                ProjectRow(project, i) { opened = i; selectedTrack = -1; searchQuery = "" }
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
                                    CoverArt(project.coverUri, Modifier.size(104.dp))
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
                                            IconButton(onClick = {
                                                                                                playDemo(demo.uri)
                                            }) {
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
                                                Text("${result.keyLabel}  •  ${result.bpm} BPM" + (result.camelot.takeIf { it.isNotBlank() }?.let { "  •  $it" } ?: "") +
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
                                        CoverArt(project.coverUri, Modifier.size(148.dp))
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
                                            artworkBusy = false; artworkError = null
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
                                        IconButton(
                                            enabled = index > 0,
                                            onClick = { reorderTrack(opened, index, index - 1) }
                                        ) { Icon(Icons.Default.ArrowUpward, "Move track up", tint = if (index > 0) muted else muted.copy(alpha = 0.35f)) }
                                        IconButton(
                                            enabled = index < project.songs.lastIndex,
                                            onClick = { reorderTrack(opened, index, index + 1) }
                                        ) { Icon(Icons.Default.ArrowDownward, "Move track down", tint = if (index < project.songs.lastIndex) muted else muted.copy(alpha = 0.35f)) }
                                        IconButton(
                                            onClick = {
                                                movingTrackIndex = index
                                                moveTargetProjectIndex = projects.indices.firstOrNull { it != opened && projects[it].kind == "Album" } ?: -1
                                                showMoveTrackDialog = true
                                            }
                                        ) { Icon(Icons.Default.DriveFileMove, "Move track to another album", tint = accent) }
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
                        Heading("Appearance")
                        SettingPreference("Dark mode", "Use the darker CREATZ color scheme.", isDarkMode) {
                            onDarkModeChange(it)
                        }
                        Spacer(Modifier.height(12.dp))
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
                        Heading("What's New")
                        OutlinedButton(
                            onClick = { showWhatsNew = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AutoAwesome, null)
                            Spacer(Modifier.width(8.dp))
                            Text("View what's new")
                            Spacer(Modifier.weight(1f))
                            Text("v$appVersion", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.height(12.dp))
                        Heading("About")
                        Column(Modifier.fillMaxWidth().background(card, RoundedCornerShape(16.dp)).padding(16.dp)) {
                            Text("CREATZ", fontWeight = FontWeight.Bold, color = accent)
                            Text("Music Idea Studio • v$appVersion", color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                            Text("Offline-first • Local library", color = muted,
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        if (showWhatsNew) {
            AlertDialog(
                onDismissRequest = { dismissWhatsNew() },
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accent) },
                title = { Text("What's New in CREATZ") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("Version $appVersion", color = accent, style = MaterialTheme.typography.labelLarge)
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Album artwork", fontWeight = FontWeight.SemiBold)
                            Text("Choose or replace an album cover from your device's photo library, preview it, or remove it.", color = muted)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Track organization", fontWeight = FontWeight.SemiBold)
                            Text("Move tracks up or down to change their order, or move a track to another album.", color = muted)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("More reliable artwork handling", fontWeight = FontWeight.SemiBold)
                            Text("Selected cover images are copied into CREATZ's private storage so the app can keep using them.", color = muted)
                        }
                        Text("We're continuing to improve the studio experience. Thanks for creating with CREATZ.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dismissWhatsNew() }) { Text("Got it", color = accent) }
                }
            )
        }
        if (showEditz && opened in projects.indices) {
            val release = projects[opened]
            AlertDialog(
                onDismissRequest = { showEditz = false },
                title = { Text("Edit release · Editz") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CoverArt(editReleaseCoverUri, Modifier.size(84.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("ALBUM ARTWORK", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text(if (editReleaseCoverUri.isBlank()) "No artwork selected" else "Artwork selected", color = muted, style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(
                                    onClick = {
                                        artworkTarget = "edit"
                                        coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    enabled = !artworkBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (artworkBusy) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Saving artwork…")
                                    } else {
                                        Icon(Icons.Default.Image, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (editReleaseCoverUri.isBlank()) "Choose artwork" else "Change artwork")
                                    }
                                }
                                artworkError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                                if (editReleaseCoverUri.isNotBlank()) {
                                    TextButton(onClick = { editReleaseCoverUri = "" }, enabled = !artworkBusy, modifier = Modifier.align(Alignment.Start)) {
                                        Text("Remove artwork", color = muted)
                                    }
                                }
                            }
                        }
                        Text("Choose an image from your device's photo library.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !artworkBusy, onClick = {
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
                        }
                        showEditz = false
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { showEditz = false }) { Text("Cancel") } }
            )
        }
        if (showMoveTrackDialog && opened in projects.indices && movingTrackIndex in projects[opened].songs.indices) {
            val destinationAlbums = projects.indices.filter { it != opened && projects[it].kind == "Album" }
            AlertDialog(
                onDismissRequest = { showMoveTrackDialog = false; movingTrackIndex = -1 },
                title = { Text("Move track to album") },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Move “${projects[opened].songs[movingTrackIndex].name}” to:", color = muted)
                        if (destinationAlbums.isEmpty()) {
                            Text("Create another album in Demo Library first.", color = muted)
                        } else {
                            destinationAlbums.forEach { targetIndex ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { moveTargetProjectIndex = targetIndex }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = moveTargetProjectIndex == targetIndex,
                                        onClick = { moveTargetProjectIndex = targetIndex }
                                    )
                                    Column(Modifier.padding(start = 8.dp)) {
                                        Text(projects[targetIndex].name, fontWeight = FontWeight.SemiBold)
                                        Text("${projects[targetIndex].songs.size} tracks", color = muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = moveTargetProjectIndex in destinationAlbums,
                        onClick = {
                            moveTrackToProject(opened, movingTrackIndex, moveTargetProjectIndex)
                            showMoveTrackDialog = false
                            movingTrackIndex = -1
                            moveTargetProjectIndex = -1
                        }
                    ) { Text("Move track") }
                },
                dismissButton = {
                    TextButton(onClick = { showMoveTrackDialog = false; movingTrackIndex = -1 }) { Text("Cancel") }
                }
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
            val current = allDemos.getOrNull(currentIndex) ?: selectedPlayerUri?.let { uri ->
                // Audio opened from Android's Sharesheet is not part of the CREATZ project
                // library. Build a lightweight display model from the active MediaItem so
                // Now Playing still renders its artwork fallback, title and transport controls.
                val mediaItem = player?.currentMediaItem?.takeIf {
                    it.localConfiguration?.uri?.toString() == uri
                }
                val title = mediaItem?.mediaMetadata?.title?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: Uri.parse(uri).lastPathSegment?.takeIf { it.isNotBlank() }
                    ?: "Audio file"
                val album = mediaItem?.mediaMetadata?.albumTitle?.toString()
                    ?.takeIf { it.isNotBlank() } ?: "External audio"
                Triple(
                    Project(name = album, genre = "", concept = ""),
                    Song(name = title),
                    DemoVersion(name = title, uri = uri)
                )
            }
            Dialog(
                onDismissRequest = { selectedPlayerUri = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                val playerDialogView = LocalView.current
                SideEffect {
                    val window = (playerDialogView.parent as? DialogWindowProvider)?.window
                    window?.let {
                        WindowCompat.setDecorFitsSystemWindows(it, false)
                        it.setLayout(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        @Suppress("DEPRECATION")
                        it.decorView.systemUiVisibility = (
                            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            )
                        WindowInsetsControllerCompat(it, it.decorView).apply {
                            hide(WindowInsetsCompat.Type.systemBars())
                            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(0.dp),
                    color = Color(0xFF111019)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        current?.first?.coverUri?.takeIf { it.isNotBlank() }?.let { artworkUri ->
                            CoverArt(artworkUri, Modifier.fillMaxSize().blur(32.dp))
                        }
                        Column(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(Color(0xD9302638), Color(0xD917141E), Color(0xE0100F18)))
                            ).verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selectedPlayerUri = null }) {
                                Icon(Icons.Default.KeyboardArrowDown, "Close player", tint = Color.White)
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
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                shape = RoundedCornerShape(30.dp),
                                color = Color.Transparent,
                                border = BorderStroke(0.dp, Color.Transparent),
                                shadowElevation = 0.dp
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(Modifier.matchParentSize().blur(18.dp)) {
                                        // Multi-layer ambient halo follows the live FFT energy around the artwork.
                                        val active = playingUri != null && playingUri == selectedPlayerUri
                                        var totalEnergy = 0f
                                        var peakEnergy = 0f
                                        if (active) {
                                            for (band in visualizerBars.indices) {
                                                val value = visualizerBars[band].coerceIn(0f, 1f)
                                                totalEnergy += value
                                                if (value > peakEnergy) peakEnergy = value
                                            }
                                        }
                                        val averageEnergy = if (active) totalEnergy / visualizerBars.size else 0f
                                        val energy = (averageEnergy * 1.8f + peakEnergy * 0.42f)
                                            .coerceIn(0f, 1f)
                                        val inset = 12.dp.toPx()
                                        val bounds = Offset(inset, inset)
                                        val haloSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                                        val radius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx())
                                        val haloBrush = Brush.sweepGradient(listOf(
                                            accent.copy(alpha = 0.18f + energy * 0.42f),
                                            violet.copy(alpha = 0.16f + energy * 0.38f),
                                            Color(0xFFFF8AB5).copy(alpha = 0.20f + energy * 0.44f),
                                            Color(0xFF9C8BFF).copy(alpha = 0.16f + energy * 0.38f),
                                            accent.copy(alpha = 0.18f + energy * 0.42f)
                                        ))
                                        drawRoundRect(
                                            brush = haloBrush,
                                            topLeft = bounds,
                                            size = haloSize,
                                            cornerRadius = radius,
                                            style = Stroke(width = (24f + energy * 12f).dp.toPx())
                                        )
                                        drawRoundRect(
                                            brush = haloBrush,
                                            topLeft = bounds,
                                            size = haloSize,
                                            cornerRadius = radius,
                                            style = Stroke(width = (12f + energy * 8f).dp.toPx())
                                        )
                                        drawRoundRect(
                                            brush = haloBrush,
                                            topLeft = bounds,
                                            size = haloSize,
                                            cornerRadius = radius,
                                            style = Stroke(width = (3f + energy * 4f).dp.toPx())
                                        )
                                    }
                                    if (current.first.coverUri.isNotBlank()) {
                                        CoverArt(current.first.coverUri, Modifier.fillMaxSize().padding(12.dp), RoundedCornerShape(26.dp))
                                    } else {
                                        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
                                        current.second.name,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 2
                                    )
                                    Text(
                                        current.second.genre.ifBlank {
                                            if (currentIndex >= 0) "DEMO VERSION" else "AUDIO FILE"
                                        },
                                        color = Color(0xFFE0B5C7),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(top = 5.dp),
                                        maxLines = 1
                                    )
                                    Text(
                                        if (currentIndex >= 0) "${current.first.name} • ${current.third.name}" else current.first.name,
                                        color = Color(0xFFCBC5D0),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 2.dp),
                                        maxLines = 1
                                    )
                                }
                                Icon(Icons.Default.GraphicEq, "Audio playback", tint = accent, modifier = Modifier.size(25.dp))
                            }
                            Slider(
                                value = if (playerDuration > 0) playerPosition.coerceIn(0, playerDuration).toFloat() else 0f,
                                onValueChange = { value ->
                                    playerPosition = value.toInt()
                                    runCatching { player?.seekTo(value.toLong()) }
                                },
                                valueRange = 0f..playerDuration.coerceAtLeast(1).toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = Color(0xFF403844)
                                )
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatPlayerTime(playerPosition), color = Color(0xFFBEB8C5), style = MaterialTheme.typography.labelSmall)
                                Text(
                                    "-${formatPlayerTime((playerDuration - playerPosition).coerceAtLeast(0))}",
                                    color = Color(0xFFBEB8C5),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        shuffleEnabled = !shuffleEnabled
                                        prefs.edit().putBoolean("setting_shuffle", shuffleEnabled).apply()
                                        player?.shuffleModeEnabled = shuffleEnabled
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Shuffle,
                                        contentDescription = if (shuffleEnabled) "Turn shuffle off" else "Turn shuffle on",
                                        modifier = Modifier.size(27.dp),
                                        tint = if (shuffleEnabled) accent else Color(0xFFBEB8C5))
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White.copy(alpha = 0.10f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        val canGoPrevious = if (currentIndex >= 0 && !shuffleEnabled) currentIndex > 0
                                            else player?.let { it.currentMediaItemIndex > 0 } == true
                                        IconButton(
                                            onClick = {
                                                if (currentIndex >= 0 && !shuffleEnabled) {
                                                    allDemos.getOrNull(currentIndex - 1)?.let {
                                                        selectedPlayerUri = it.third.uri
                                                        playDemo(it.third.uri)
                                                    }
                                                } else player?.seekToPreviousMediaItem()
                                            },
                                            enabled = canGoPrevious,
                                            modifier = Modifier.size(50.dp)
                                        ) {
                                            Icon(Icons.Default.SkipPrevious, "Previous demo", modifier = Modifier.size(33.dp),
                                                tint = if (canGoPrevious) Color.White else Color(0xFF77717E))
                                        }
                                        FilledIconButton(
                                            onClick = { playDemo(current.third.uri) },
                                            modifier = Modifier.size(76.dp),
                                            shape = RoundedCornerShape(50),
                                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent)
                                        ) {
                                            Icon(if (playingUri == current.third.uri) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                "Play or pause", modifier = Modifier.size(42.dp), tint = Color.White)
                                        }
                                        val canGoNext = if (currentIndex >= 0 && !shuffleEnabled) currentIndex < allDemos.lastIndex
                                            else player?.let { it.currentMediaItemIndex < it.mediaItemCount - 1 } == true
                                        IconButton(
                                            onClick = {
                                                if (currentIndex >= 0 && !shuffleEnabled) {
                                                    allDemos.getOrNull(currentIndex + 1)?.let {
                                                        selectedPlayerUri = it.third.uri
                                                        playDemo(it.third.uri)
                                                    }
                                                } else player?.seekToNextMediaItem()
                                            },
                                            enabled = canGoNext,
                                            modifier = Modifier.size(50.dp)
                                        ) {
                                            Icon(Icons.Default.SkipNext, "Next demo", modifier = Modifier.size(33.dp),
                                                tint = if (canGoNext) Color.White else Color(0xFF77717E))
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        repeatOne = !repeatOne
                                        prefs.edit().putBoolean("setting_repeat_one", repeatOne).apply()
                                        player?.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Repeat,
                                        contentDescription = if (repeatOne) "Repeat one enabled" else "Repeat off",
                                        modifier = Modifier.size(27.dp),
                                        tint = if (repeatOne) accent else Color(0xFFBEB8C5))
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { showLyricsScreen = true }) {
                                    Icon(Icons.Default.FormatQuote, null, tint = Color.White)
                                    Spacer(Modifier.width(7.dp))
                                    Text("LYRICS", color = Color.White)
                                }
                                TextButton(onClick = { showQueueScreen = true }) {
                                    Icon(Icons.Default.QueueMusic, null, tint = Color.White)
                                    Spacer(Modifier.width(7.dp))
                                    Text("QUEUE", color = Color.White)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val result = analysisResults[current.third.uri]
                                PlayerInfoTile(
                                    Modifier.weight(1f),
                                    "KEY",
                                    result?.keyLabel ?: if (analysisStates[current.third.uri] == "Analyzing…") "Scanning…" else "—",
                                    dark = true
                                )
                                PlayerInfoTile(Modifier.weight(1f), "BPM", result?.bpm?.toString() ?: "—", dark = true)
                            }
                            val lyricLines = remember(current.second.lyrics, current.second.lyricsFormat) {
                                LyricsParser.parse(current.second.lyrics, current.second.lyricsFormat)
                            }
                            if (current.second.lyrics.isNotBlank()) {
                                val activeLyricIndex = lyricLines.indexOfLast { line ->
                                    line.startMs != null && line.startMs <= playerPosition.toLong()
                                }
                                Spacer(Modifier.height(24.dp))
                                Column(
                                    Modifier.fillMaxWidth().background(Color(0xFF211E26), RoundedCornerShape(20.dp)).padding(18.dp)
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("LYRICS", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        Text(current.second.lyricsFormat, color = muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    if (lyricLines.isEmpty()) {
                                        Text("No readable lyric lines found.", color = muted)
                                    } else {
                                        lyricLines.forEachIndexed { index, line ->
                                            val isActive = line.startMs != null && index == activeLyricIndex
                                            Text(
                                                line.text.ifBlank { "♪" },
                                                color = if (isActive) Color.White else muted,
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                                style = if (isActive) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(18.dp))
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0x66302B3A),
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
                                ) {
                                    Column(Modifier.padding(16.dp)) {
                                        Text("NO LYRICS YET", color = Color(0xFFB9B4C2),
                                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Text("Add lyrics from Track details to see them here while listening.",
                                            color = Color(0xFFB9B4C2), style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 6.dp))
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
                        }
                        if (current == null) {
                            Text("This demo is no longer available.", color = muted)
                        }
                        Spacer(Modifier.height(18.dp))
                        }
                    }
                }
            }
        }
        if (showLyricsScreen && selectedPlayerUri != null) {
            val lyricEntry = projects.asSequence().flatMap { project ->
                project.songs.asSequence().flatMap { song ->
                    song.demos.asSequence().map { demo -> Triple(project, song, demo) }
                }
            }.firstOrNull { it.third.uri == selectedPlayerUri }
            if (lyricEntry != null) {
                val lines = remember(lyricEntry.second.lyrics, lyricEntry.second.lyricsFormat) {
                    LyricsParser.parse(lyricEntry.second.lyrics, lyricEntry.second.lyricsFormat)
                }
                val activeIndex = lines.indexOfLast { it.startMs != null && it.startMs <= playerPosition.toLong() }
                Dialog(
                    onDismissRequest = { showLyricsScreen = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                ) {
                    val lyricsDialogView = LocalView.current
                    SideEffect {
                        val window = (lyricsDialogView.parent as? DialogWindowProvider)?.window
                        window?.let {
                            WindowCompat.setDecorFitsSystemWindows(it, false)
                            it.setLayout(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            WindowInsetsControllerCompat(it, it.decorView).apply {
                                hide(WindowInsetsCompat.Type.systemBars())
                                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            }
                        }
                    }
                    val lyricsListState = rememberLazyListState()
                    LaunchedEffect(showLyricsScreen, playingUri, selectedPlayerUri) {
                        while (showLyricsScreen) {
                            val controller = player
                            if (controller != null && controller.currentMediaItem != null) {
                                playerPosition = controller.currentPosition.coerceAtLeast(0L)
                                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                playerDuration = controller.duration.coerceAtLeast(0L)
                                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            }
                            delay(100)
                        }
                    }
                    LaunchedEffect(activeIndex) {
                        if (activeIndex >= 0) lyricsListState.animateScrollToItem(activeIndex)
                    }
                    Box(Modifier.fillMaxSize().background(Color(0xFF100E15))) {
                        lyricEntry.first.coverUri.takeIf { it.isNotBlank() }?.let { uri ->
                            CoverArt(uri, Modifier.fillMaxSize().blur(38.dp))
                        }
                        Box(Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(Color(0xB90D0B12), Color(0xD916111D), Color(0xF5100E15)))
                        ))
                        Column(
                            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { showLyricsScreen = false }) {
                                    Icon(Icons.Default.KeyboardArrowDown, "Back to player", tint = Color.White)
                                }
                                Spacer(Modifier.weight(1f))
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("LYRICS", color = Color.White, fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(lyricEntry.second.name, color = Color(0xFFCEC6D2),
                                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                                Spacer(Modifier.weight(1f))
                                Spacer(Modifier.size(48.dp))
                            }
                            Spacer(Modifier.height(18.dp))
                            if (lines.isEmpty()) {
                                Text(
                                    lyricEntry.second.lyrics.ifBlank { "No lyrics yet. Add lyrics from Track details." },
                                    color = Color(0xFFE3DDE7), style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                                )
                            } else {
                                LazyColumn(
                                    state = lyricsListState,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentPadding = PaddingValues(bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    items(lines.size) { index ->
                                        val line = lines[index]
                                        val active = index == activeIndex
                                        Text(
                                            line.text.ifBlank { "♪" },
                                            color = if (active) Color.White else Color(0xFFB8AFBF).copy(alpha = 0.62f),
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            style = if (active) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                                            modifier = Modifier.fillMaxWidth().clickable(enabled = line.startMs != null) {
                                                val timestamp = line.startMs ?: return@clickable
                                                playerPosition = timestamp.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                                player?.seekTo(timestamp)
                                                if (player?.isPlaying != true) player?.play()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showQueueScreen && selectedPlayerUri != null) {
            val queueEntries = projects.flatMap { project ->
                project.songs.flatMap { song ->
                    song.demos.map { demo -> Triple(project, song, demo) }
                }
            }
            Dialog(
                onDismissRequest = { showQueueScreen = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF17141D),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                ) {
                    Column(Modifier.fillMaxSize().padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("PLAY QUEUE", color = Color.White, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { showQueueScreen = false }) {
                                Icon(Icons.Default.Close, "Close queue", tint = Color.White)
                            }
                        }
                        Text("${queueEntries.size} tracks in your library queue", color = Color(0xFFBEB8C5),
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(queueEntries) { entry ->
                                val isCurrent = entry.third.uri == selectedPlayerUri
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(if (isCurrent) Color(0x553E3046) else Color.Transparent,
                                            RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedPlayerUri = entry.third.uri
                                            playDemo(entry.third.uri)
                                            showQueueScreen = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(if (isCurrent) Icons.Default.Equalizer else Icons.Default.MusicNote,
                                        null, tint = if (isCurrent) accent else Color(0xFFBEB8C5))
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.second.name, color = Color.White, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1)
                                        Text("${entry.first.name} • ${entry.third.name}", color = Color(0xFFBEB8C5),
                                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                    if (isCurrent) Text("PLAYING", color = accent,
                                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showTrackEditor) {
            AlertDialog(
                onDismissRequest = { if (!lyricsImportBusy) showTrackEditor = false },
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
                            Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(8.dp)); Text(if (lyricsImportBusy) "Importing lyrics…" else "Import LRC / QRC / TTML / Text file")
                        }
                        if (lyricsImportBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        lyricsImportError?.let { Text(it, color = accent, style = MaterialTheme.typography.bodySmall) }
                        OutlinedTextField(trackLyrics, { trackLyrics = it; trackLyricsFormat = "Plain Text"; trackLyricsFileName = "" }, label = { Text("Lyrics text") }, minLines = 5, enabled = !lyricsImportBusy)
                        Text("Imported timestamped files keep their timing until you edit the text manually.", color = muted, style = MaterialTheme.typography.labelSmall)
                        OutlinedTextField(trackProductionNotes, { trackProductionNotes = it }, label = { Text("Production notes") }, minLines = 3)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !lyricsImportBusy, onClick = {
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
                dismissButton = { TextButton(enabled = !lyricsImportBusy, onClick = { showTrackEditor = false }) { Text("Cancel") } }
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
                            Text("${result.bpm} BPM${result.camelot.takeIf { it.isNotBlank() }?.let { "  •  $it" } ?: ""}", style = MaterialTheme.typography.titleLarge, color = accent)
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
                                    var output: File? = null
                                    val result = runCatching {
                                        File.createTempFile("creatz_edited_", ".mp3", ctx.cacheDir).also {
                                            output = it
                                        }
                                    }.mapCatching { tempFile ->
                                        Mp3MetadataEditor.writeCopy(
                                            ctx, Uri.parse(source), tempFile,
                                            Mp3Metadata(metadataTitle, metadataArtist, metadataAlbum, metadataGenre, metadataYear, metadataTrack)
                                        )
                                        tempFile
                                    }
                                    mainHandler.post {
                                        result.onSuccess { tempFile ->
                                            pendingMetadataFile = tempFile
                                            pendingMetadataUri = source
                                            metadataSaveLauncher.launch("CREATZ_edited.mp3")
                                        }.onFailure {
                                            metadataBusy = false
                                            output?.delete()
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
                onDismissRequest = { showDialog = false },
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
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (albumName.isNotBlank()) {
                            val title = albumName.trim()
                            val created = if (projectKind == "Single") {
                                Project(title, genre.trim(), concept.trim(),
                                    songs = listOf(Song(singleTrackName.trim().ifBlank { title })),
                                    kind = "Single")
                            } else {
                                Project(title, genre.trim(), concept.trim(), kind = "Album")
                            }
                            projects = projects + created
                            save()
                            albumName = ""
                            singleTrackName = ""
                            concept = ""
                            showDialog = false
                            page = 2
                            opened = -1
                            selectedTrack = -1
                        }
                    }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
            )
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
    val scheme = MaterialTheme.colorScheme
    val themedGlass = Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surface))
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.10f)),
        shadowElevation = 6.dp
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(themedGlass).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = scheme.onSurface, fontWeight = FontWeight.SemiBold)
                Text(description, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp))
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun PlayerInfoTile(modifier: Modifier, label: String, value: String, dark: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val themedGlass = Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surface))
    Surface(
        modifier,
        color = if (dark) Color(0x66302B3A) else Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (dark) Color.White.copy(alpha = 0.14f) else scheme.onSurface.copy(alpha = 0.10f)),
        shadowElevation = if (dark) 10.dp else 6.dp
    ) {
        Column(Modifier.background(
            if (dark) Brush.linearGradient(listOf(Color(0x553C3548), Color(0x33201D29))) else themedGlass
        ).padding(16.dp)) {
            Text(label, color = if (dark) Color(0xFFB9B4C2) else scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text(value, color = scheme.onSurface,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp), maxLines = 1)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
}

@Composable
private fun Placeholder(title: String, body: String) {
    val scheme = MaterialTheme.colorScheme
    val themedGlass = Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surface))
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 14.dp),
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.10f)),
        shadowElevation = 6.dp
    ) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(themedGlass).padding(18.dp)) {
            Text(title, color = scheme.onSurface, fontWeight = FontWeight.SemiBold)
            Text(body, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun CoverArt(
    uri: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A2A6E), Color(0xFFFF5C93)))),
        contentAlignment = Alignment.Center
    ) {
        if (uri.isNotBlank()) {
            AsyncImage(
                model = Uri.parse(uri),
                contentDescription = "Album artwork",
                modifier = Modifier.fillMaxSize().clip(shape),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(Icons.Default.Album, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun ProjectRow(p: Project, index: Int, onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).clickable { onClick() },
        color = Color.Transparent,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, glassBorder),
        shadowElevation = 7.dp
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(22.dp)).background(glassFill).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArt(p.coverUri, Modifier.size(62.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(p.name, color = warmWhite, fontWeight = FontWeight.SemiBold)
                val totalDemos = p.songs.sumOf { it.demos.size }
                Text("${p.kind.uppercase()}  •  ${p.genre}  •  ${p.songs.size} ${if (p.kind == "Single") "track" else "tracks"}  •  $totalDemos demos",
                    color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
                Text("Stage · ${p.stage}", color = softPink, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
            Icon(Icons.Default.ChevronRight, null, tint = muted)
        }
    }
}