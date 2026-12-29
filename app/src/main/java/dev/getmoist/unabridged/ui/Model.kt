package dev.getmoist.unabridged.ui

import android.net.Uri
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.playback.*
import java.io.File

internal class Volume(
    val shelf: Shelf,
    chapters: List<Chapter>,
    val path: File,
    val ready: Boolean,
    val scheduled: Boolean = false,
) {
    val id = shelf.edition.id
    val title = shelf.book.title
    val author = shelf.book.author
    val tracks = shelf.tracks
    val sections = tracks.contents(chapters)
    private val offsets = tracks.runningFold(0L) { total, part -> total + part.duration }
    val duration = offsets.last()
    val saved = tracks.restore(shelf.position)
    val elapsed = absolute(saved)
    val finished = ready && duration > 0 && elapsed >= duration - 500
    val resumable = ready && elapsed > 0 && !finished
    val attempt = shelf.attempt

    fun absolute(point: Point) = offsets[point.index] + point.ms
}

internal data class Live(
    val id: String? = null,
    val part: String? = null,
    val playing: Boolean = false,
    val speed: Float = 1f,
    val failed: Boolean = false,
)

internal fun Volume.point(live: Live, ms: Long): Point {
    if (id != live.id) return saved
    val index = tracks.indexOfFirst { it.id == live.part }
    return if (index < 0) saved else Point(index, ms.coerceIn(0, tracks[index].duration))
}

internal sealed interface Event {
    data class Load(val book: Volume, val point: Point? = null, val play: Boolean? = null) : Event

    data class Rate(val book: Volume, val speed: Float) : Event

    data class Timer(val book: Volume, val value: Sleep) : Event

    data class Mark(val mark: Bookmark, val remove: Boolean = false) : Event

    data class Move(val book: Volume, val index: Int) : Event

    data class Stop(val id: String, val state: State) : Event

    data class Resume(val attempt: Attempt, val mobile: Boolean = false) : Event

    data class Appearance(val mode: Mode) : Event

    data class Policy(val unmetered: Boolean) : Event

    data class Import(
        val files: List<Uri>,
        val link: String?,
        val unmetered: Boolean,
        val replace: String?,
    ) : Event

    data object Browse : Event

    data object Pick : Event

    data class Copy(val summary: String) : Event
}

internal typealias Dispatch = (Event) -> Unit
