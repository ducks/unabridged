package dev.getmoist.unabridged.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State
import dev.getmoist.unabridged.playback.*

internal enum class Tab(val label: Int, val icon: Int) {
    Library(R.string.library, R.drawable.ua_books),
    Player(R.string.player, R.drawable.ua_play),
    Downloads(R.string.downloads, R.drawable.ua_down),
}

internal enum class Panel(val label: Int) {
    Add(R.string.add),
    Import(R.string.confirm_import),
    Settings(R.string.settings),
    Details(R.string.details),
    Mobile(R.string.mobile),
    Cancel(R.string.cancel_transfer),
    Remove(R.string.remove),
    Speed(R.string.speed),
    Timer(R.string.sleep),
    Contents(R.string.chapters),
    Marks(R.string.marks),
}

internal typealias Open = (Panel, Volume?) -> Unit

@Composable
internal fun ReaderScreen(
    books: List<Volume>,
    live: Live,
    tick: androidx.compose.runtime.State<Long>,
    timer: Sleep,
    mode: Mode,
    wifi: Boolean,
    downloads: Boolean,
    files: List<Uri>,
    clearFiles: () -> Unit,
    dispatch: Dispatch,
) {
    var tab by rememberSaveable { mutableStateOf(if (downloads) Tab.Downloads else Tab.Library) }
    var origin by rememberSaveable { mutableStateOf(Tab.Library) }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var last by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val library = rememberLazyListState()
    val heroScrolledAway by remember { derivedStateOf { library.firstVisibleItemIndex > 1 } }
    val transfers = rememberLazyListState()
    val offline = books.filter { it.ready }.sortedByDescending { it.shelf.position?.touched }
    val current =
        offline.find { it.id == live.id }
            ?: offline.find { it.id == last }
            ?: offline.firstOrNull { it.resumable }
    val chosen = books.find { it.id == selected }
    val open: Open = { which, b ->
        selected = b?.id
        panel = which
    }
    fun dismiss() {
        panel = null
        clearFiles()
    }
    fun navigate(next: Tab) {
        if (next == Tab.Player && tab != Tab.Player) origin = tab
        tab = next
    }
    fun player(b: Volume?, start: Boolean) {
        dismiss()
        if (b != null) {
            last = b.id
            if (start || live.id != b.id) dispatch(Event.Load(b, play = if (start) true else null))
        }
        navigate(Tab.Player)
    }
    fun closeSearch() {
        query = ""
        search = false
    }
    val visible =
        books.filter {
            val info = it.shelf.book
            query.isBlank() ||
                listOf(info.title, info.author, info.narrator).any { field ->
                    field.contains(query.trim(), true)
                }
        }
    val sheet = if (files.isNotEmpty()) Panel.Import else panel
    BackHandler(enabled = tab != Tab.Library || search) {
        when {
            tab == Tab.Player -> navigate(origin)
            search -> closeSearch()
            else -> navigate(Tab.Library)
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().stock().testTag("screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxHeight < 450.dp || LocalDensity.current.fontScale > 1.55f
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            if (tab == Tab.Player) {
                if (current != null)
                    key(current.id) {
                        NowPlaying(current, live, tick, timer, open, dispatch) { navigate(origin) }
                    }
                else
                    Column(Modifier.padding(gutter).verticalScroll(rememberScrollState())) {
                        Display(stringResource(R.string.player), heading = true)
                        Text(stringResource(R.string.no_player))
                        Link(stringResource(R.string.library)) { navigate(Tab.Library) }
                    }
            } else {
                val isLibrary = tab == Tab.Library
                val list = if (isLibrary) library else transfers
                val hero = if (!search) current?.takeIf { it.resumable } else null
                val byName = visible.sortedBy { it.title.lowercase() }.sortedBy { it == hero }
                val filtered =
                    byName.filter {
                        when (filter) {
                            1 -> it.ready
                            2 -> it.finished
                            else -> true
                        }
                    }
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = gutter),
                    list,
                    contentPadding = PaddingValues(bottom = 18.dp),
                ) {
                    item("mast") {
                        Row(
                            Modifier.heightIn(min = 69.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (search) {
                                OutlinedTextField(
                                    query,
                                    { query = it },
                                    Modifier.weight(1f),
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.search)) },
                                )
                                Tool(R.drawable.ua_close, stringResource(R.string.close)) {
                                    closeSearch()
                                }
                            } else {
                                Glyph(R.drawable.ua_mark, size = 32, color = Signal)
                                Spacer(Modifier.width(8.dp))
                                Display(
                                    "Unabridged",
                                    Modifier.weight(1f),
                                    if (LocalDensity.current.fontScale > 1.55f) 15 else 26,
                                    true,
                                )
                                Tool(R.drawable.ua_search, stringResource(R.string.search)) {
                                    search = true
                                }
                            }
                            Tool(
                                R.drawable.ua_settings,
                                stringResource(R.string.settings),
                                align = Alignment.CenterEnd,
                            ) {
                                open(Panel.Settings, null)
                            }
                        }
                        Rule()
                    }
                    if (isLibrary) {
                        if (hero != null)
                            item("hero") {
                                val playing = live.id == hero.id && live.playing
                                Spacer(Modifier.height(16.dp))
                                Kicker(stringResource(R.string.continue_book))
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val heroTitle = hero.title
                                    Box(
                                        Modifier.semantics { contentDescription = heroTitle }
                                            .control(stringResource(R.string.player)) {
                                                player(hero, false)
                                            }
                                    ) {
                                        Art(hero, if (compact) 80.dp else 137.dp)
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Display(hero.title)
                                        Text(hero.author)
                                        ChapterTime(hero, live, tick, false)
                                        Solid(
                                            stringResource(
                                                if (playing) R.string.pause else R.string.resume
                                            ),
                                            if (playing) R.drawable.ua_pause else R.drawable.ua_play,
                                        ) {
                                            if (playing) dispatch(Event.Load(hero, play = false))
                                            else player(hero, true)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(15.dp))
                                Rule()
                            }
                        item("filters") {
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Display(
                                    stringResource(R.string.library),
                                    modifier = Modifier.weight(1f),
                                    heading = true,
                                )
                                Tool(R.drawable.ua_plus, stringResource(R.string.add)) {
                                    open(Panel.Add, null)
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                listOf(R.string.all_books, R.string.offline, R.string.finished)
                                    .forEachIndexed { i, label ->
                                        val chosenFilter = filter == i
                                        Column(
                                            Modifier.width(IntrinsicSize.Max)
                                                .semantics { this.selected = chosenFilter }
                                                .control { filter = i }
                                        ) {
                                            Box(
                                                Modifier.heightIn(min = 45.dp),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                Text(
                                                    stringResource(label),
                                                    color = if (chosenFilter) Accent else Ink,
                                                    fontWeight =
                                                        if (chosenFilter) FontWeight.Bold
                                                        else FontWeight.Normal,
                                                )
                                            }
                                            if (chosenFilter)
                                                Spacer(
                                                    Modifier.fillMaxWidth()
                                                        .height(3.dp)
                                                        .background(Signal)
                                                )
                                        }
                                    }
                            }
                            Rule(true)
                        }
                        if (books.isEmpty())
                            item("empty") {
                                Column(
                                    Modifier.padding(vertical = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(stringResource(R.string.first))
                                    Solid(stringResource(R.string.choose)) {
                                        selected = null
                                        dispatch(Event.Pick)
                                    }
                                    Browser(dispatch)
                                }
                            }
                        else if (filtered.isEmpty())
                            item {
                                Text(
                                    stringResource(R.string.no_match),
                                    Modifier.padding(vertical = 20.dp),
                                )
                            }
                        items(filtered, key = { it.id }) { b ->
                            BookRow(b) {
                                if (b.ready) open(Panel.Details, b) else navigate(Tab.Downloads)
                            }
                        }
                    } else {
                        downloads(visible, offline.filter { it in visible }, open, dispatch)
                    }
                }
                if (current != null && (!isLibrary || (live.playing && heroScrolledAway)))
                    Mini(current, live, tick, dispatch) { player(current, false) }
                Rule()
                Row(Modifier.heightIn(min = 75.dp)) {
                    Tab.entries.forEach { dest ->
                        val here = tab == dest
                        val tint = if (here) Accent else Ink
                        Column(
                            Modifier.weight(if (compact && dest == Tab.Downloads) 1.35f else 1f)
                                .semantics { this.selected = here }
                                .control {
                                    if (dest == Tab.Player) player(current, false)
                                    else navigate(dest)
                                }
                                .heightIn(min = if (compact) 54.dp else 75.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Spacer(Modifier.height(if (compact) 4.dp else 15.dp))
                            Glyph(dest.icon, size = 22, color = tint)
                            Text(
                                stringResource(dest.label),
                                fontSize = if (compact) 12.sp else 14.sp,
                                color = tint,
                                fontWeight = if (here) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(if (compact) 4.dp else 15.dp))
                            Spacer(
                                Modifier.fillMaxWidth(.85f)
                                    .height(3.dp)
                                    .background(if (here) Signal else Color.Transparent)
                            )
                        }
                    }
                }
            }
        }
    }
    if (sheet != null)
        key(sheet) {
            Sheet(sheet, chosen, live, tick, mode, wifi, files, open, ::dismiss, ::player) { event
                ->
                if (event is Event.Import) {
                    dismiss()
                    closeSearch()
                    navigate(Tab.Downloads)
                }
                dispatch(event)
            }
        }
}

@Composable
private fun ChapterTime(
    b: Volume,
    live: Live,
    tick: androidx.compose.runtime.State<Long>,
    mini: Boolean,
) {
    val point = b.point(live, tick.value)
    val index = b.sections.currentSection(point)
    val elapsed = b.absolute(point)
    Mono(
        when {
            index < 0 -> clock(elapsed)
            mini ->
                stringResource(
                    R.string.mini_chapter,
                    index + 1,
                    clock(elapsed - b.sections[index].start),
                )
            else -> stringResource(R.string.chapter_count, index + 1, b.sections.size)
        }
    )
}

@Composable
internal fun BookRow(b: Volume, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().control(action = action).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Art(b, 62.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Display(b.title, size = 21)
            if (b.author.isNotBlank()) Text(b.author)
            val ms = if (b.resumable) b.duration - b.elapsed + 59999L else b.duration
            val duration = stringResource(R.string.duration, ms / 3600000, ms / 60000 % 60)
            Mono(
                when {
                    b.finished -> stringResource(R.string.finished)
                    b.resumable ->
                        stringResource(R.string.left, b.elapsed * 100 / b.duration, duration)
                    ms > 0 -> duration
                    else -> status(b)
                }
            )
        }
        Glyph(if (b.ready) R.drawable.ua_done else R.drawable.ua_down, status(b), 22)
    }
    Rule(true)
}

@Composable
private fun Mini(
    b: Volume,
    live: Live,
    tick: androidx.compose.runtime.State<Long>,
    dispatch: Dispatch,
    open: () -> Unit,
) {
    val playing = b.id == live.id && live.playing
    Column(Modifier.background(Ink)) {
        Spacer(
            Modifier.fillMaxWidth(
                    (b.absolute(b.point(live, tick.value)).toFloat() / b.duration.coerceAtLeast(1))
                        .coerceIn(0f, 1f)
                )
                .height(3.dp)
                .background(Signal)
        )
        CompositionLocalProvider(LocalContentColor provides Paper) {
            Row(
                Modifier.heightIn(min = 66.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).control(action = open),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(b, 43.dp)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(
                            b.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                        )
                        ChapterTime(b, live, tick, true)
                    }
                }
                Tool(
                    if (playing) R.drawable.ua_pause else R.drawable.ua_play,
                    stringResource(if (playing) R.string.pause else R.string.play),
                ) {
                    dispatch(Event.Load(b, play = !playing))
                }
            }
        }
    }
}
