package dev.getmoist.unabridged.ui

import android.app.Activity
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.*
import androidx.media3.session.MediaController
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State
import dev.getmoist.unabridged.playback.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private fun App.io(block: () -> Unit) {
    scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            show(R.string.action_failed)
        }
    }
}

private fun App.show(message: Int) {
    scope.launch(Dispatchers.Main) { Toast.makeText(this@show, message, Toast.LENGTH_LONG).show() }
}

private fun App.catalog() =
    combine(dao.observe(), dao.chapters()) { rows, chapters ->
            rows.map { row ->
                val available =
                    row.attempt.state == State.Ready &&
                        row.parts.isNotEmpty() &&
                        row.parts.all { audio(it).length() > 0L }
                Volume(
                    row,
                    chapters,
                    File(noBackupFilesDir, "${row.edition.id}/cover"),
                    available,
                    row.attempt.state == State.Waiting && transfers.scheduled(row.attempt),
                )
            }
        }
        .flowOn(Dispatchers.IO)

private fun MediaController.load(
    app: App,
    book: Volume,
    point: Point? = null,
    start: Boolean? = null,
) {
    if (!book.ready) return
    if (currentMediaItem?.mediaId?.startsWith("${book.id}/") != true) {
        sleep.value = Sleep()
        pause()
        val initial = point ?: if (book.finished) Point(0, 0) else book.saved
        setMediaItems(
            book.tracks.map {
                MediaItem.Builder()
                    .setMediaId("${book.id}/${it.id}")
                    .setUri(Uri.fromFile(app.audio(it)))
                    .setMediaMetadata(
                        MediaMetadata.Builder().setTitle(it.name).setArtist(book.title).build()
                    )
                    .build()
            },
            initial.index,
            initial.ms,
        )
        setPlaybackSpeed(book.shelf.position?.speed ?: 1f)
        prepare()
    } else if (point != null) seekTo(point.index, point.ms)
    when (start) {
        true -> {
            if (playbackState == Player.STATE_ENDED) seekTo(0, 0)
            prepare()
            play()
        }
        false -> pause()
        null -> Unit
    }
}

@Composable
fun Reader(player: MediaController?, incoming: List<Uri>, downloads: Boolean) {
    val context = LocalContext.current
    val app = context.app
    val prefs by
        produceState<android.content.SharedPreferences?>(null) {
            value =
                withContext(Dispatchers.IO) {
                    app.getSharedPreferences("reading", Context.MODE_PRIVATE).also { it.all }
                }
        }
    val settings = prefs ?: return
    var mode by remember { mutableStateOf(Mode.valueOf(settings.getString("mode", "System")!!)) }
    var wifi by remember { mutableStateOf(settings.getBoolean("unmetered", true)) }
    val dark =
        when (mode) {
            Mode.System -> isSystemInDarkTheme()
            Mode.Day -> false
            Mode.Night -> true
        }
    SideEffect {
        val window = (context as Activity).window
        window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val catalog by remember { app.catalog() }.collectAsStateWithLifecycle(initialValue = null)
    val books = catalog ?: return
    val timer by sleep.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    var live by remember { mutableStateOf(Live()) }
    val tick = remember { mutableLongStateOf(0) }
    LaunchedEffect(player, lifecycle) {
        if (player == null) return@LaunchedEffect
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            fun sync() {
                val id = player.currentMediaItem?.mediaId
                tick.longValue = player.currentPosition.coerceAtLeast(0)
                live =
                    Live(
                        id?.substringBefore('/'),
                        id?.substringAfter('/'),
                        player.isPlaying,
                        player.playbackParameters.speed,
                        player.playerError != null,
                    )
            }
            val listener =
                object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = sync()
                }
            player.addListener(listener)
            try {
                sync()
                while (isActive) {
                    delay(350)
                    if (player.isPlaying) tick.longValue = player.currentPosition
                }
            } finally {
                player.removeListener(listener)
            }
        }
    }
    var files by rememberSaveable { mutableStateOf<List<Uri>>(ArrayList(incoming)) }
    val picker =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) { files = ArrayList(it) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) {}
    StockTheme(dark) {
        Box(Modifier.fillMaxSize().stock().safeDrawingPadding()) {
            ReaderScreen(
                books,
                live,
                tick,
                timer,
                mode,
                wifi,
                downloads,
                files,
                { files = arrayListOf() },
            ) { event ->
                when (event) {
                    is Event.Appearance -> {
                        mode = event.mode
                        settings.edit().putString("mode", mode.name).apply()
                        context
                            .getSystemService(UiModeManager::class.java)
                            .setApplicationNightMode(
                                when (mode) {
                                    Mode.Day -> UiModeManager.MODE_NIGHT_NO
                                    Mode.Night -> UiModeManager.MODE_NIGHT_YES
                                    Mode.System -> UiModeManager.MODE_NIGHT_AUTO
                                }
                            )
                    }
                    is Event.Policy -> {
                        wifi = event.unmetered
                        settings.edit().putBoolean("unmetered", wifi).apply()
                    }
                    is Event.Load ->
                        if (player == null) app.show(R.string.player_unavailable)
                        else player.load(app, event.book, event.point, event.play)
                    is Event.Timer -> {
                        player?.load(app, event.book)
                        sleep.value = event.value
                    }
                    is Event.Rate -> {
                        player?.load(app, event.book)
                        player?.setPlaybackSpeed(event.speed)
                    }
                    is Event.Mark ->
                        app.io {
                            if (event.remove) app.dao.delete(event.mark)
                            else app.dao.save(event.mark)
                        }
                    is Event.Move ->
                        app.io {
                            app.db.runInTransaction {
                                val tracks = app.dao.get(event.book.id).tracks
                                val part = tracks[event.index]
                                val prev = tracks[event.index - 1]
                                app.dao.save(prev.copy(ordinal = part.ordinal))
                                app.dao.save(part.copy(ordinal = prev.ordinal))
                            }
                        }
                    Event.Pick -> picker.launch(arrayOf("*/*"))
                    Event.Browse ->
                        runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://libro.fm/user/library"),
                                    )
                                )
                            }
                            .onFailure { app.show(R.string.no_browser) }
                    is Event.Import -> {
                        if (event.link != null)
                            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        app.io {
                            val before = app.dao.all().map { it.edition.id }
                            val id =
                                app.transfers.add(
                                    event.files,
                                    event.link,
                                    event.unmetered,
                                    event.replace,
                                )
                            if (id in before && event.replace == null) app.show(R.string.duplicate)
                        }
                    }
                    is Event.Stop -> {
                        if (
                            event.state == State.Removed &&
                                player?.currentMediaItem?.mediaId?.startsWith("${event.id}/") ==
                                    true
                        ) {
                            player.stop()
                            player.clearMediaItems()
                            sleep.value = Sleep()
                        }
                        app.io { app.transfers.stop(event.id, event.state) }
                    }
                    is Event.Resume ->
                        app.io {
                            if (!app.transfers.resumeChecked(event.attempt, event.mobile))
                                app.show(R.string.changed)
                        }
                    is Event.Copy ->
                        context
                            .getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Transfer", event.summary))
                }
            }
        }
    }
}
