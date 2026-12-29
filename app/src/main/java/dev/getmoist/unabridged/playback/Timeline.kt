package dev.getmoist.unabridged.playback

import dev.getmoist.unabridged.library.*

data class Point(val index: Int, val ms: Long)

fun List<Part>.restore(position: Position?): Point {
    val index = indexOfFirst { it.id == position?.part }
    return if (index < 0) Point(0, 0)
    else Point(index, position!!.ms.coerceIn(0, this[index].duration))
}

fun List<Part>.locate(time: Long): Point {
    var left = time.coerceAtLeast(0)
    forEachIndexed { i, p ->
        if (left < p.duration || i == lastIndex) return Point(i, left.coerceAtMost(p.duration))
        left -= p.duration
    }
    return Point(0, 0)
}

// Keep track-local seek targets separate from the book-wide times shown to the listener.
internal data class Section(
    val key: String,
    val title: String,
    val point: Point,
    val start: Long,
    val duration: Long,
)

internal fun List<Part>.contents(chapters: List<Chapter>): List<Section> {
    val byPart = chapters.groupBy { it.part }
    val result = mutableListOf<Section>()
    var offset = 0L
    forEachIndexed { index, part ->
        val embedded = byPart[part.id].orEmpty().sortedBy { it.ms }
        val first = embedded.firstOrNull()?.ms ?: part.duration
        if (size > 1 && first > 0) {
            result += Section("track-${part.id}", part.name, Point(index, 0), offset, first)
        }
        embedded.forEachIndexed { n, chapter ->
            val end = embedded.getOrNull(n + 1)?.ms ?: part.duration
            result +=
                Section(
                    "chapter-${chapter.id}",
                    chapter.title,
                    Point(index, chapter.ms),
                    offset + chapter.ms,
                    end - chapter.ms,
                )
        }
        offset += part.duration
    }
    return result
}

internal fun List<Section>.currentSection(point: Point) = indexOfLast {
    it.point.index == point.index && it.point.ms <= point.ms
}
