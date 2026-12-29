package dev.getmoist.unabridged.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.test.platform.app.InstrumentationRegistry
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State
import dev.getmoist.unabridged.playback.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReaderTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val folder = File(instrumentation.targetContext.cacheDir, "review").apply { mkdirs() }
    private val events = mutableListOf<Event>()
    private val pos = 183 * 60000L + 12000
    private val tick = mutableLongStateOf(pos)
    private val chapters =
        List(16) { i ->
            val start = if (i <= 5) i * 33 else 210 + (i - 6) * 22
            Chapter(
                "c$i",
                "pacific_drift",
                start * 60000L,
                if (i == 5) "The crossing" else "Section ${i+1}",
            )
        }

    private fun volume(
        id: String,
        title: String,
        author: String,
        minutes: Int,
        ready: Boolean = true,
    ): Volume {
        val art = File(folder, "ua_$id.png")
        instrumentation.context.assets.open(art.name).use { input ->
            art.outputStream().use { input.copyTo(it) }
        }
        val position = if (id == "pacific_drift") Position(id, id, pos, 1.25f, 1L) else null
        val row =
            Shelf(
                Edition(id, id, !ready),
                Book(id, title, author, "Voice $id"),
                Attempt(
                    id,
                    1,
                    if (ready) State.Ready else State.Waiting,
                    296000000,
                    800000000,
                    updated = 1,
                    generation = id,
                ),
                listOf(Part(id, id, id, 0, title, minutes * 60000L)),
                position,
                emptyList(),
                emptyList(),
            )
        return Volume(row, chapters, art, ready, true)
    }

    private fun preview() =
        listOf(
            volume("pacific_drift", "Pacific Drift", "Mara Ellis", 435),
            volume("field_guide_to_fog", "A Field Guide to Fog", "Eli Mercer", 408),
            volume("signal_hill", "Signal Hill", "Ada Park", 554),
            volume("long_winter", "The Long Winter", "June Bell", 332),
            volume("wildwood", "Wildwood", "Nora Finch", 500, false),
        )

    private var night by mutableStateOf(false)

    private fun show(initial: List<Volume> = preview(), width: Int = 390, font: Float = 1f) {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, font)) {
                Box(Modifier.requiredSize(width.dp, 844.dp)) {
                    var books by remember { mutableStateOf(initial) }
                    var live by remember {
                        mutableStateOf(Live("pacific_drift", "pacific_drift", speed = 1.25f))
                    }
                    var timer by remember { mutableStateOf(Sleep()) }
                    StockTheme(night) {
                        ReaderScreen(
                            books,
                            live,
                            tick,
                            timer,
                            Mode.System,
                            true,
                            false,
                            emptyList(),
                            {},
                        ) {
                            events += it
                            when (it) {
                                is Event.Load -> {
                                    live = live.copy(playing = it.play ?: live.playing)
                                    it.point?.let { point -> tick.longValue = point.ms }
                                }
                                is Event.Mark ->
                                    books =
                                        books.map { b ->
                                            if (b.id == it.mark.edition)
                                                Volume(
                                                    b.shelf.copy(marks = listOf(it.mark)),
                                                    chapters,
                                                    b.path,
                                                    true,
                                                )
                                            else b
                                        }
                                is Event.Timer -> timer = it.value
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    }

    private fun tap(text: String) = ui.onNodeWithText(text).performClick()

    private fun icon(text: String) = ui.onNodeWithContentDescription(text).performClick()

    private fun capture(name: String) {
        ui.waitForIdle()
        Thread.sleep(500)
        ui.mainClock.advanceTimeBy(800)
        val image = ui.onNodeWithTag("screen").captureToImage().asAndroidBitmap()
        assertEquals(780, image.width)
        assertEquals(1688, image.height)
        File(folder, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun review() {
        // Navigate without touch ripples. Behavior tests below still inject actual taps.
        show()
        for (theme in listOf("day", "night")) {
            ui.runOnIdle { night = theme == "night" }
            capture("library-$theme")
            ui.onNodeWithText("Player").performSemanticsAction(SemanticsActions.OnClick)
            capture("player-$theme")
            ui.onNodeWithContentDescription("Collapse player")
                .performSemanticsAction(SemanticsActions.OnClick)
            ui.onNodeWithText("Downloads").performSemanticsAction(SemanticsActions.OnClick)
            capture("downloads-$theme")
            ui.onNodeWithText("Library").performSemanticsAction(SemanticsActions.OnClick)
        }
    }

    @Test
    fun handoffAndImport() {
        show(emptyList())
        tap("Open Libro.fm library")
        ui.onNodeWithText("Resume").assertDoesNotExist()
        tap("Choose files")
        assertEquals(listOf(Event.Browse, Event.Pick), events)
        tap("Player")
        tap("Library")
        icon("Add book")
        ui.onNode(hasText("Choose files") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(Event.Pick, events.last())
    }

    @Test
    fun recoverOnce() {
        show()
        tap("Downloads")
        ui.onNodeWithText("296 MB saved").assertIsDisplayed()
        ui.onNodeWithText("37%").assertIsDisplayed()
        tap("Use mobile data")
        ui.onNodeWithText("504 MB remains", substring = true).assertIsDisplayed()
        tap("Cancel")
        assertTrue(events.isEmpty())
        tap("Use mobile data")
        ui.onNode(hasText("Use mobile data") and hasAnyAncestor(isDialog())).performTouchInput {
            doubleClick()
        }
        ui.waitForIdle()
        val event = events.single() as Event.Resume
        assertTrue(event.mobile && event.attempt.unmetered)
        assertEquals(296000000L, event.attempt.bytes)
    }

    @Test
    fun searchAndChapters() {
        show()
        icon("Search")
        ui.onNode(hasSetTextAction()).performTextInput("Voice signal")
        ui.onNodeWithText("SIGNAL HILL").assertIsDisplayed()
        ui.onNodeWithText("WILDWOOD").assertDoesNotExist()
        icon("Close")
        tap("Player")
        icon("Chapters")
        ui.onNodeWithContentDescription("Chapter 7,", substring = true).performClick()
        ui.waitForIdle()
        assertEquals(210 * 60000L, (events.last() as Event.Load).point!!.ms)
        ui.onNodeWithText("00:00").assertIsDisplayed()
    }

    @Test
    fun listen() {
        show()
        tap("Finished")
        ui.onNodeWithText("No matching books").assertIsDisplayed()
        tap("All books")
        tap("Resume")
        ui.onNodeWithContentDescription("Seek").performSemanticsAction(
            SemanticsActions.SetProgress
        ) {
            it(.5f)
        }
        ui.waitForIdle()
        val ms = 165 * 60000L + 1350000
        assertEquals(ms, (events.last() as Event.Load).point!!.ms)
        icon("Bookmarks")
        tap("Add bookmark")
        icon("Forward 30 seconds")
        icon("Bookmarks")
        tap(clock(ms))
        ui.waitForIdle()
        assertEquals(ms, (events.last() as Event.Load).point!!.ms)
        tap("Sleep")
        tap("15 minutes")
        ui.onNodeWithText("Sleep timer on").assertIsDisplayed()
        icon("Collapse player")
        tap("Downloads")
        icon("Pause")
        ui.waitForIdle()
        assertEquals(false, (events.last() as Event.Load).play)
    }

    @Test
    fun narrow() {
        val b = preview().last()
        val row =
            b.shelf.copy(
                book = b.shelf.book.copy(title = "A long title with many words ".repeat(4)),
                attempt = b.attempt.copy(total = null, state = State.Paused),
            )
        show(listOf(Volume(row, emptyList(), File(folder, "missing"), false)), 360, 2f)
        tap("Downloads")
        ui.onNodeWithText("296 MB saved").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Resume").performScrollTo().performClick()
        ui.waitForIdle()
        assertFalse((events.single() as Event.Resume).mobile)
    }

    @Test
    fun launcher() {
        val icon =
            instrumentation.targetContext.getDrawable(R.mipmap.ua_launcher) as AdaptiveIconDrawable
        for (layer in listOf(icon.foreground, requireNotNull(icon.monochrome))) {
            val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
            layer.setBounds(0, 0, 108, 108)
            layer.draw(Canvas(bitmap))
            var count = 0
            for (x in 0..107) for (y in 0..107) if (bitmap.getPixel(x, y) ushr 24 > 0) {
                count++
                // Circle is contained in the rounded square with the same outer bounds.
                assertTrue(Math.hypot(x - 53.5, y - 53.5) < 36)
            }
            assertTrue(count > 500)
        }
    }
}
