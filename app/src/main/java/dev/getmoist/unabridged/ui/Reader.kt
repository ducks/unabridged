package dev.getmoist.unabridged.ui

import android.content.*
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import dev.getmoist.unabridged.fixture
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State.*
import dev.getmoist.unabridged.playback.*
import dev.getmoist.unabridged.transfers.active
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun clock(ms: Long) = "%d:%02d:%02d".format(ms / 3600000, ms / 60000 % 60, ms / 1000 % 60)

private fun App.io(block: () -> Unit) {
    scope.launch {
        try {
            block()
        } catch (_: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(this@io, "Check the selection and try again", Toast.LENGTH_LONG)
                    .show()
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
    )

@Composable
private fun Action(label: String, click: () -> Unit) {
    OutlinedButton(onClick = click, modifier = Modifier.heightIn(48.dp)) { Text(label) }
}

@Composable
private fun Cover(row: Shelf, size: Int) {
    val app = LocalContext.current.app
    val bitmap by
        produceState<ImageBitmap?>(null, row.edition.id, row.attempt.state) {
            value =
                withContext(Dispatchers.IO) {
                    val path = File(app.folder(row.edition.id), "cover").path
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, opts)
                    opts.inSampleSize =
                        (maxOf(opts.outWidth, opts.outHeight) / 480).coerceAtLeast(1)
                    opts.inJustDecodeBounds = false
                    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
                }
        }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(size.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            bitmap?.let { Image(it, null, Modifier.fillMaxSize()) }
                ?: Heading(row.book.title.take(1))
        }
    }
}

@Composable
fun Reader(player: MediaController?, incoming: List<Uri>, downloads: Boolean) {
    val context = LocalContext.current
    val app = context.app
    val rows by remember { app.dao.observe() }.collectAsState(emptyList())
    val chapters by remember { app.dao.chapters() }.collectAsState(emptyList())
    var page by rememberSaveable { mutableStateOf(if (downloads) "Downloads" else "Library") }
    var selected by rememberSaveable { mutableStateOf("") }
    var replacing by rememberSaveable { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf(incoming) }
    var link by remember { mutableStateOf("") }
    var wifi by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var media by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(player) {
        if (player != null)
            while (isActive) {
                media = player.currentMediaItem?.mediaId.orEmpty()
                playing = player.isPlaying
                elapsed = player.currentPosition
                speed = player.playbackParameters.speed
                delay(300)
            }
    }
    val current = rows.find { it.edition.id == media.substringBefore('/') }
    val row = rows.find { it.edition.id == selected }
    fun open(r: Shelf, screen: String = "Details") {
        selected = r.edition.id
        page = screen
    }
    fun play(r: Shelf, point: Point? = null, toggle: Boolean = true) {
        if (player == null) return
        val id = r.edition.id
        if (player.currentMediaItem?.mediaId?.startsWith("$id/") != true) {
            sleep.value = Sleep()
            player.pause()
            val start = point ?: r.tracks.restore(r.position)
            player.setMediaItems(
                r.tracks.map {
                    MediaItem.Builder()
                        .setMediaId("$id/${it.id}")
                        .setUri(Uri.fromFile(app.audio(it)))
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(it.name)
                                .setArtist(r.book.title)
                                .build()
                        )
                        .build()
                },
                start.index,
                start.ms,
            )
            player.setPlaybackSpeed(r.position?.speed ?: 1f)
            player.prepare()
            if (toggle) player.play()
        } else if (point != null) player.seekTo(point.index, point.ms)
        else if (toggle) {
            if (player.isPlaying) player.pause()
            else {
                if (player.playbackState == androidx.media3.common.Player.STATE_ENDED)
                    player.seekTo(0, 0)
                player.prepare()
                player.play()
            }
        }
    }
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { files = it }
    val permission = rememberLauncherForActivityResult(RequestPermission()) {}
    fun pick(id: String? = null) {
        replacing = id
        picker.launch(arrayOf("*/*"))
    }
    fun submit(url: String?) {
        val inputs = files
        val id = replacing
        files = emptyList()
        link = ""
        replacing = null
        page = "Downloads"
        app.io { app.transfers.add(inputs, url, wifi, id) }
        if (url != null) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    fun back() {
        page = if (page == "Player") "Details" else "Library"
    }
    BackHandler(page != "Library") { back() }
    val scheme =
        if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xff9edace))
        else
            lightColorScheme(
                primary = Color(0xff116452),
                background = Color(0xfffaf8f1),
                primaryContainer = Color(0xffc4ebdb),
                onPrimaryContainer = Color(0xff103b31),
            )
    MaterialTheme(colorScheme = scheme) {
        Scaffold(
            bottomBar = {
                Surface(tonalElevation = 4.dp) {
                    Column(
                        Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 12.dp)
                    ) {
                        if (current != null && page != "Player")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    current.book.title,
                                    Modifier.weight(1f)
                                        .clickable { open(current, "Player") }
                                        .padding(12.dp),
                                    maxLines = 2,
                                )
                                Action(if (playing) "Pause" else "Play") { play(current) }
                            }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            listOf("Library", "Downloads", "Add").forEach { label ->
                                TextButton(
                                    onClick = {
                                        replacing = null
                                        page = label
                                    }
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }
                }
            }
        ) { inset ->
            key(page, selected) {
                LazyColumn(
                    Modifier.fillMaxSize().padding(inset),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        if (page != "Library") TextButton(onClick = ::back) { Text("‹ Back") }
                        Heading(if (page == "Library") "Unabridged" else page)
                    }
                    when (page) {
                        "Library" -> {
                            if (rows.isEmpty())
                                item {
                                    Text(
                                        "Your first audiobook",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        "Choose an M4B, MP3s or MP3 ZIPs. Your copy stays on this device."
                                    )
                                    Button(
                                        onClick = { pick() },
                                        Modifier.fillMaxWidth().heightIn(52.dp),
                                    ) {
                                        Text("Import from Files")
                                    }
                                    Action("More ways to add") { page = "Add" }
                                }
                            else
                                item {
                                    OutlinedTextField(
                                        query,
                                        { query = it },
                                        Modifier.fillMaxWidth(),
                                        label = { Text("Title or author") },
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("All", "Continue listening", "On device").forEach {
                                            FilterChip(filter == it, { filter = it }, { Text(it) })
                                        }
                                    }
                                }
                            items(
                                rows
                                    .filter {
                                        (it.book.title + " " + it.book.author).contains(
                                            query,
                                            true,
                                        ) &&
                                            when (filter) {
                                                "On device" -> it.attempt.state == Ready
                                                "Continue listening" ->
                                                    it.position != null && it.attempt.state == Ready
                                                else -> true
                                            }
                                    }
                                    .sortedByDescending {
                                        it.position?.touched ?: it.attempt.updated
                                    },
                                key = { it.edition.id },
                            ) { r ->
                                Card(onClick = { open(r) }, Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Cover(r, 66)
                                        Column(Modifier.padding(start = 14.dp)) {
                                            Text(r.book.title, fontWeight = FontWeight.Bold)
                                            if (r.book.author.isNotBlank()) Text(r.book.author)
                                            Text(
                                                if (r.attempt.state == Ready) "On device"
                                                else if (r.edition.remote)
                                                    "Link • ${r.attempt.state}"
                                                else "Files • ${r.attempt.state}"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        "Add" ->
                            item {
                                Text(
                                    "In your Libro.fm library choose Files → M4B or MP3 ZIPs. Wait for the browser to finish, then import one book at a time."
                                )
                                Action("Open Libro.fm library") {
                                    runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    Uri.parse("https://libro.fm/user/library"),
                                                )
                                            )
                                        }
                                        .onFailure {
                                            Toast.makeText(
                                                    context,
                                                    "Open libro.fm/user/library in a browser",
                                                    Toast.LENGTH_LONG,
                                                )
                                                .show()
                                        }
                                }
                                Button(onClick = { pick() }) { Text("Import from Files") }
                                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                                Text(
                                    "Use a direct HTTPS audio link that needs no sign-in. Web pages won’t work."
                                )
                                OutlinedTextField(
                                    link,
                                    { link = it.trim() },
                                    Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Audio URL") },
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(wifi, { wifi = it })
                                    Text("Unmetered networks only")
                                }
                                val url = link.toHttpUrlOrNull()
                                Button(
                                    onClick = { submit(link) },
                                    enabled =
                                        url?.isHttps == true &&
                                            url.username.isEmpty() &&
                                            url.password.isEmpty(),
                                ) {
                                    Text("Download from ${url?.host?:"link"}")
                                }
                                if (fixture.isNotEmpty())
                                    Action("Download test audio") { submit(fixture) }
                            }
                        "Downloads" -> {
                            if (rows.isEmpty()) item { Text("No transfers yet.") }
                            items(
                                rows.sortedByDescending { it.attempt.updated },
                                key = { it.edition.id },
                            ) { r ->
                                val a = r.attempt
                                val id = a.edition
                                val summary =
                                    "${a.state} • ${a.bytes} bytes saved" +
                                        (a.total?.let { " of $it" } ?: "") +
                                        "\n${DateFormat.getDateTimeInstance().format(Date(a.updated))} • ${a.retries} retries\n${a.message}"
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Text(r.book.title, fontWeight = FontWeight.Bold)
                                        Text(summary)
                                        a.total
                                            ?.takeIf { it > 0 }
                                            ?.let { total ->
                                                LinearProgressIndicator(
                                                    { a.bytes.toFloat() / total },
                                                    Modifier.fillMaxWidth(),
                                                )
                                            }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (a.state == Ready) Action("Open") { open(r) }
                                            else {
                                                if (a.state in active)
                                                    Action("Pause") {
                                                        app.io { app.transfers.stop(id, Paused) }
                                                    }
                                                if (a.state in listOf(Paused, Attention))
                                                    Action(
                                                        if (a.state == Paused) "Resume" else "Retry"
                                                    ) {
                                                        app.io { app.transfers.resume(id) }
                                                    }
                                                if (a.state == Waiting && a.unmetered)
                                                    Action("Use any network") {
                                                        app.io { app.transfers.resume(id, true) }
                                                    }
                                                if (a.state !in active)
                                                    Action("Select again") {
                                                        if (r.edition.remote) {
                                                            replacing = id
                                                            page = "Add"
                                                        } else pick(id)
                                                    }
                                                if (a.state in active + setOf(Paused, Attention))
                                                    Action("Cancel") {
                                                        app.io { app.transfers.stop(id, Canceled) }
                                                    }
                                            }
                                            Action("Copy diagnostic") {
                                                context
                                                    .getSystemService(
                                                        android.content.ClipboardManager::class.java
                                                    )
                                                    .setPrimaryClip(
                                                        ClipData.newPlainText("Transfer", summary)
                                                    )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else ->
                            if (row != null) {
                                val tracks = row.tracks
                                val id = row.edition.id
                                val loaded = current?.edition?.id == id
                                val index =
                                    if (loaded)
                                        tracks
                                            .indexOfFirst { it.id == media.substringAfter('/') }
                                            .coerceAtLeast(0)
                                    else tracks.restore(row.position).index
                                val local = if (loaded) elapsed else row.position?.ms ?: 0L
                                val time = tracks.take(index).sumOf { it.duration } + local
                                val total = tracks.sumOf { it.duration }
                                val track = tracks.getOrNull(index)
                                val sections = chapters.filter { it.part == track?.id }
                                val title =
                                    sections.lastOrNull { it.ms <= local }?.title ?: track?.name
                                val ready = row.attempt.state == Ready
                                item {
                                    Box(
                                        Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Cover(row, 148)
                                    }
                                    Heading(row.book.title)
                                    Text(
                                        "By ${row.book.author.ifEmpty{"Unknown"}} • Narrated by ${row.book.narrator.ifEmpty{"Unknown"}}"
                                    )
                                    Text(
                                        "${clock(time)} of ${clock(total)} • ${clock((total-time).coerceAtLeast(0))} left"
                                    )
                                    if (page == "Details") {
                                        Button(
                                            onClick = {
                                                if (ready) {
                                                    play(row)
                                                    open(row, "Player")
                                                } else page = "Downloads"
                                            },
                                            Modifier.fillMaxWidth().heightIn(56.dp),
                                        ) {
                                            Text(
                                                if (!ready) "Downloads"
                                                else if (playing && loaded) "Pause" else "Play"
                                            )
                                        }
                                    }
                                }
                                if (page == "Player" && ready && track != null)
                                    item {
                                        Text(title.orEmpty(), fontWeight = FontWeight.Bold)
                                        var drag by remember { mutableStateOf<Float?>(null) }
                                        Slider(
                                            drag ?: time.toFloat(),
                                            { drag = it },
                                            valueRange = 0f..total.toFloat(),
                                            onValueChangeFinished = {
                                                drag?.let {
                                                    play(row, tracks.locate(it.toLong()), false)
                                                }
                                                drag = null
                                            },
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Action("Back 15s") {
                                                play(row, tracks.locate(time - 15000), false)
                                            }
                                            Button(
                                                onClick = { play(row) },
                                                Modifier.heightIn(50.dp),
                                            ) {
                                                Text(if (playing && loaded) "Pause" else "Play")
                                            }
                                            Action("Skip 30s") {
                                                play(row, tracks.locate(time + 30000), false)
                                            }
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val rate =
                                                if (loaded) speed else row.position?.speed ?: 1f
                                            Action("Slower") {
                                                player?.setPlaybackSpeed(
                                                    (rate - .25f).coerceAtLeast(.5f)
                                                )
                                            }
                                            Text("$rate×", Modifier.padding(12.dp))
                                            Action("Faster") {
                                                player?.setPlaybackSpeed(
                                                    (rate + .25f).coerceAtMost(3f)
                                                )
                                            }
                                            Action("Bookmark") {
                                                app.io {
                                                    app.dao.save(
                                                        Bookmark(uuid(), id, track.id, local)
                                                    )
                                                }
                                            }
                                            val timer by sleep.collectAsState()
                                            if (timer != Sleep())
                                                Action("Stop timer") { sleep.value = Sleep() }
                                            else {
                                                Action("Sleep in 15 min") {
                                                    sleep.value =
                                                        Sleep(
                                                            SystemClock.elapsedRealtime() + 900000
                                                        )
                                                }
                                                if (sections.isNotEmpty() || tracks.size > 1)
                                                    Action("Sleep at chapter end") {
                                                        sleep.value =
                                                            Sleep(
                                                                part = "$id/${track.id}",
                                                                end =
                                                                    sections
                                                                        .firstOrNull {
                                                                            it.ms > local
                                                                        }
                                                                        ?.ms ?: track.duration,
                                                            )
                                                    }
                                            }
                                        }
                                    }
                                if (ready) {
                                    items(row.marks) { mark ->
                                        val i = tracks.indexOfFirst { it.id == mark.part }
                                        if (i >= 0)
                                            FlowRow {
                                                Action("Bookmark • ${i+1} • ${clock(mark.ms)}") {
                                                    play(row, Point(i, mark.ms), false)
                                                    page = "Player"
                                                }
                                                Action("Delete") { app.io { app.dao.delete(mark) } }
                                            }
                                    }
                                    items(sections) { c ->
                                        Action("${clock(c.ms)}  ${c.title}") {
                                            play(row, Point(index, c.ms), false)
                                            page = "Player"
                                        }
                                    }
                                    if (tracks.size > 1)
                                        itemsIndexed(tracks) { i, part ->
                                            FlowRow {
                                                Action("${i+1}  ${part.name}") {
                                                    play(row, Point(i, 0), false)
                                                    page = "Player"
                                                }
                                                if (i > 0 && !loaded)
                                                    Action("Move up") {
                                                        app.io {
                                                            app.db.runInTransaction {
                                                                val prev = tracks[i - 1]
                                                                app.dao.save(
                                                                    prev.copy(
                                                                        ordinal = part.ordinal
                                                                    )
                                                                )
                                                                app.dao.save(
                                                                    part.copy(
                                                                        ordinal = prev.ordinal
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    }
                                            }
                                        }
                                    if (page == "Details")
                                        item {
                                            if (loaded)
                                                Action("Close player") {
                                                    player?.stop()
                                                    player?.clearMediaItems()
                                                }
                                            else
                                                Action("Remove audio • keep bookmarks") {
                                                    app.io { app.transfers.stop(id, Removed) }
                                                }
                                        }
                                }
                            }
                    }
                }
            }
        }
        if (files.isNotEmpty())
            AlertDialog(
                onDismissRequest = { files = emptyList() },
                title = { Text("Import as one book?") },
                text = {
                    Text(
                        "${files.size} files in selection order. You can reorder tracks in Details."
                    )
                },
                confirmButton = { TextButton(onClick = { submit(null) }) { Text("Import") } },
                dismissButton = { TextButton(onClick = { files = emptyList() }) { Text("Cancel") } },
            )
    }
}
