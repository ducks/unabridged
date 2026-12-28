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
