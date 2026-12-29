package dev.getmoist.unabridged.ui

import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.fixture
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State
import dev.getmoist.unabridged.playback.*
import dev.getmoist.unabridged.transfers.active
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun Browser(dispatch: Dispatch) {
    Text(stringResource(R.string.handoff))
    Link(stringResource(R.string.browse)) { dispatch(Event.Browse) }
}

@Composable
private fun Choice(label: String, checked: Boolean = false, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics { selected = checked }.control(action = action),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = if (checked) Accent else Ink)
        if (checked) Glyph(R.drawable.ua_done, color = Accent)
    }
    Rule(true)
}

@Composable
private fun Add(b: Volume?, wifi: Boolean, dispatch: Dispatch) {
    if (b != null)
        b.shelf.sources
            .count { !it.complete }
            .let { count -> Text(pluralStringResource(R.plurals.replace, count, b.title, count)) }
    if (b?.shelf?.edition?.remote != true) {
        Solid(stringResource(R.string.choose)) { dispatch(Event.Pick) }
        Browser(dispatch)
    }
    if (b == null || b.shelf.edition.remote) {
        var link by remember { mutableStateOf("") }
        var unmetered by rememberSaveable { mutableStateOf(wifi) }
        OutlinedTextField(
            link,
            { link = it.trim() },
            Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.audio_url)) },
        )
        val url = link.toHttpUrlOrNull()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(unmetered, { unmetered = it })
            Text(stringResource(R.string.unmetered))
        }
        fun submit(value: String) = dispatch(Event.Import(emptyList(), value, unmetered, b?.id))
        if (url?.isHttps == true && url.username.isEmpty() && url.password.isEmpty()) {
            Solid(stringResource(R.string.download_from, url.host)) { submit(link) }
        } else Text(stringResource(R.string.link_help))
        if (fixture.isNotEmpty()) Link(stringResource(R.string.test_audio)) { submit(fixture) }
    }
}

@Composable
internal fun Sheet(
    panel: Panel,
    b: Volume?,
    live: Live,
    tick: androidx.compose.runtime.State<Long>,
    mode: Mode,
    wifi: Boolean,
    files: List<Uri>,
    open: Open,
    dismiss: () -> Unit,
    player: (Volume, Boolean) -> Unit,
    dispatch: Dispatch,
) {
    val title = stringResource(panel.label)
    var submitted by remember { mutableStateOf(false) }
    fun send(e: Event) {
        if (submitted) return
        submitted = true
        dismiss()
        dispatch(e)
    }
    Dialog(
        dismiss,
        DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        val dark = Paper == Color(0xff282828)
        SideEffect {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.isNavigationBarContrastEnforced = false
            WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightNavigationBars = !dark
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier.matchParentSize()
                    .clearAndSetSemantics {}
                    .clickable(interactionSource = null, indication = null, onClick = dismiss)
            )
            Column(
                Modifier.widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * .88f)
                    .background(Paper)
                    .semantics { paneTitle = title }
                    .padding(horizontal = gutter, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Display(title, modifier = Modifier.weight(1f), heading = true)
                    Tool(R.drawable.ua_close, stringResource(R.string.close), action = dismiss)
                }
                Rule()
                if (panel == Panel.Contents && b != null) {
                    val index = b.sections.currentSection(b.point(live, tick.value))
                    val state = rememberLazyListState(index.coerceAtLeast(0))
                    val scope = rememberCoroutineScope()
                    ChapterHeading(b.sections.size, index) {
                        scope.launch { state.scrollToItem(index) }
                    }
                    LazyColumn(state = state) {
                        itemsIndexed(b.sections, key = { _, s -> s.key }) { i, s ->
                            ChapterRow(
                                s,
                                i + 1,
                                index == i,
                                b.absolute(b.point(live, tick.value)) - s.start,
                                i < b.sections.lastIndex,
                            ) {
                                send(Event.Load(b, s.point))
                            }
                        }
                    }
                } else
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (panel) {
                            Panel.Settings -> {
                                Mode.entries.forEach { m ->
                                    Choice(stringResource(m.label), mode == m) {
                                        dispatch(Event.Appearance(m))
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(wifi, { dispatch(Event.Policy(it)) })
                                    Text(stringResource(R.string.default_wifi))
                                }
                                LibroSignIn()
                            }
                            Panel.Add -> Add(b, wifi) { send(it) }
                            Panel.Import -> {
                                Text(pluralStringResource(R.plurals.files, files.size, files.size))
                                Solid(stringResource(R.string.import_action)) {
                                    send(Event.Import(files, null, wifi, b?.id))
                                }
                                Link(stringResource(R.string.cancel), dismiss)
                            }
                            else ->
                                if (b != null) {
                                    val a = b.attempt
                                    val point = b.point(live, tick.value)
                                    val section =
                                        b.sections.getOrNull(b.sections.currentSection(point))
                                    when (panel) {
                                        Panel.Details -> {
                                            Display(b.title)
                                            Text(
                                                listOf(b.author, b.shelf.book.narrator)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" · ")
                                            )
                                            if (b.ready) {
                                                Solid(
                                                    stringResource(R.string.play),
                                                    R.drawable.ua_play,
                                                ) {
                                                    player(b, true)
                                                }
                                                if (b.sections.isNotEmpty())
                                                    Choice(stringResource(R.string.chapters)) {
                                                        open(Panel.Contents, b)
                                                    }
                                                Choice(stringResource(R.string.marks)) {
                                                    open(Panel.Marks, b)
                                                }
                                            } else if (
                                                a.state in
                                                    active + setOf(State.Paused, State.Attention)
                                            ) {
                                                Choice(stringResource(R.string.cancel_transfer)) {
                                                    open(Panel.Cancel, b)
                                                }
                                            }
                                            val diagnostic =
                                                stringResource(
                                                    R.string.diagnostic,
                                                    status(b),
                                                    a.bytes,
                                                    a.total?.toString() ?: "?",
                                                    a.retries,
                                                    a.message,
                                                )
                                            Choice(stringResource(R.string.copy)) {
                                                send(Event.Copy(diagnostic))
                                            }
                                            if (b.ready || a.state == State.Canceled)
                                                Choice(stringResource(R.string.remove)) {
                                                    open(Panel.Remove, b)
                                                }
                                            if (b.ready && b.id != live.id && b.tracks.size > 1) {
                                                Text(stringResource(R.string.order))
                                                b.tracks.forEachIndexed { i, track ->
                                                    Text(track.name)
                                                    if (i > 0)
                                                        Link(stringResource(R.string.move)) {
                                                            dispatch(Event.Move(b, i))
                                                        }
                                                }
                                            }
                                        }
                                        Panel.Mobile -> {
                                            if (
                                                a.unmetered &&
                                                    a.state == State.Waiting &&
                                                    a.retryAt == 0L
                                            ) {
                                                Text(
                                                    a.total?.let {
                                                        stringResource(
                                                            R.string.remaining,
                                                            bytes((it - a.bytes).coerceAtLeast(0)),
                                                            b.title,
                                                        )
                                                    }
                                                        ?: stringResource(
                                                            R.string.unknown_remaining,
                                                            b.title,
                                                        )
                                                )
                                                Text(stringResource(R.string.only_book))
                                                Solid(stringResource(R.string.mobile)) {
                                                    send(Event.Resume(a, true))
                                                }
                                            } else Text(stringResource(R.string.changed))
                                            Link(stringResource(R.string.cancel), dismiss)
                                        }
                                        Panel.Remove,
                                        Panel.Cancel -> {
                                            val remove = panel == Panel.Remove
                                            Text(
                                                stringResource(
                                                    if (remove) R.string.remove_scope
                                                    else R.string.cancel_scope,
                                                    b.title,
                                                )
                                            )
                                            Solid(title) {
                                                send(
                                                    Event.Stop(
                                                        b.id,
                                                        if (remove) State.Removed
                                                        else State.Canceled,
                                                    )
                                                )
                                            }
                                            Link(stringResource(R.string.keep), dismiss)
                                        }
                                        Panel.Speed ->
                                            listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
                                                .forEach { speed ->
                                                    Choice(rate(speed), live.speed == speed) {
                                                        send(Event.Rate(b, speed))
                                                    }
                                                }
                                        Panel.Timer -> {
                                            Choice(stringResource(R.string.off)) {
                                                send(Event.Timer(b, Sleep()))
                                            }
                                            listOf(15, 30, 45, 60).forEach { m ->
                                                Choice(
                                                    pluralStringResource(R.plurals.minutes, m, m)
                                                ) {
                                                    send(
                                                        Event.Timer(
                                                            b,
                                                            Sleep(
                                                                SystemClock.elapsedRealtime() +
                                                                    m * 60000L
                                                            ),
                                                        )
                                                    )
                                                }
                                            }
                                            if (section != null)
                                                Choice(stringResource(R.string.end_chapter)) {
                                                    send(
                                                        Event.Timer(
                                                            b,
                                                            Sleep(
                                                                part =
                                                                    "${b.id}/${b.tracks[point.index].id}",
                                                                end =
                                                                    section.point.ms +
                                                                        section.duration,
                                                            ),
                                                        )
                                                    )
                                                }
                                        }
                                        Panel.Marks -> {
                                            if (b.ready) {
                                                Solid(stringResource(R.string.new_mark)) {
                                                    send(
                                                        Event.Mark(
                                                            Bookmark(
                                                                uuid(),
                                                                b.id,
                                                                b.tracks[point.index].id,
                                                                point.ms,
                                                            )
                                                        )
                                                    )
                                                }
                                                b.shelf.marks.forEach { mark ->
                                                    val i =
                                                        b.tracks.indexOfFirst { it.id == mark.part }
                                                    Row(
                                                        verticalAlignment =
                                                            Alignment.CenterVertically
                                                    ) {
                                                        if (i >= 0) {
                                                            val target = Point(i, mark.ms)
                                                            Link(clock(b.absolute(target))) {
                                                                send(Event.Load(b, target))
                                                            }
                                                        }
                                                        Spacer(Modifier.weight(1f))
                                                        Tool(
                                                            R.drawable.ua_close,
                                                            stringResource(R.string.delete_mark),
                                                        ) {
                                                            dispatch(Event.Mark(mark, true))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        else -> Unit
                                    }
                                }
                        }
                    }
            }
        }
    }
}
