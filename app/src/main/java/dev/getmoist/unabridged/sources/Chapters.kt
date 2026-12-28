package dev.getmoist.unabridged.sources

import dev.getmoist.unabridged.library.*
import java.io.File
import java.io.RandomAccessFile

private data class Box(val type: String, val start: Long, val end: Long)

private fun RandomAccessFile.uint() = readInt().toLong() and 0xffffffffL

private fun RandomAccessFile.children(parent: Box): List<Box> = buildList {
    var offset = parent.start
    while (offset <= parent.end - 8) {
        require(size < 4096)
        seek(offset)
        val short = uint()
        val type = String(ByteArray(4).also(::readFully))
        val length =
            when (short) {
                1L -> readLong()
                0L -> parent.end - offset
                else -> short
            }
        require(length in (filePointer - offset)..(parent.end - offset))
        offset += length
        add(Box(type, filePointer, offset))
    }
}

// Read only metadata tables. A missing or unsupported layout leaves the timeline intact.
fun readChapters(file: File, part: Part): List<Chapter> =
    runCatching {
            RandomAccessFile(file, "r")
                .use { f ->
                    fun Box.child(name: String) = f.children(this).first { it.type == name }
                    fun Box.at(skip: Long = 0) =
                        f.apply {
                            require(start + skip <= end)
                            seek(start + skip)
                        }
                    fun chapter(time: Long, text: String): Chapter {
                        require(time in 0 until part.duration && text.isNotBlank())
                        return Chapter(uuid(), part.id, time, text)
                    }
                    val moov = Box("", 0, f.length()).child("moov")
                    val nero =
                        runCatching {
                                val box = moov.child("udta").child("chpl")
                                val version = box.at().readUnsignedByte()
                                box.at(if (version == 1) 8 else 4)
                                List(f.readUnsignedByte()) {
                                    val time = f.readLong() / 10000
                                    val text = ByteArray(f.readUnsignedByte()).also(f::readFully)
                                    require(f.filePointer <= box.end)
                                    chapter(time, String(text))
                                }
                            }
                            .getOrNull()
                    if (!nero.isNullOrEmpty()) return@use nero
                    val tracks = f.children(moov).filter { it.type == "trak" }
                    val ref =
                        tracks.firstNotNullOf {
                            runCatching { it.child("tref").child("chap").at().uint() }.getOrNull()
                        }
                    val media =
                        tracks
                            .first {
                                val hdr = it.child("tkhd")
                                hdr.at(if (hdr.at().readByte().toInt() == 1) 20 else 12).uint() ==
                                    ref
                            }
                            .child("mdia")
                    val header = media.child("mdhd")
                    val scale =
                        header.at(if (header.at().readByte().toInt() == 1) 20 else 12).uint()
                    val table = media.child("minf").child("stbl")
                    fun count() = f.readInt().also { require(it in 1..4096) }
                    val fixed = table.child("stsz").at(4).uint()
                    val sizes = List(count()) { if (fixed == 0L) f.uint() else fixed }
                    table.child("stts").at(4)
                    val delta = mutableListOf<Long>()
                    repeat(count()) {
                        val n = count()
                        require(n + delta.size <= sizes.size)
                        val value = f.uint()
                        repeat(n) { delta.add(value) }
                    }
                    table.child("stsc").at(4)
                    val runs =
                        List(count()) {
                            val start = count()
                            val n = count()
                            f.uint()
                            start to n
                        }
                    val offsets = f.children(table).first { it.type == "stco" || it.type == "co64" }
                    offsets.at(4)
                    val chunks =
                        List(count()) { if (offsets.type == "stco") f.uint() else f.readLong() }
                    var time = 0L
                    buildList {
                        chunks.forEachIndexed { i, base ->
                            var pos = base
                            repeat(runs.last { it.first <= i + 1 }.second) {
                                val index = size
                                f.seek(pos)
                                val length = f.readUnsignedShort()
                                require(length <= 4096 && length + 2 <= sizes[index])
                                val text = String(ByteArray(length).also(f::readFully))
                                add(chapter(time * 1000 / scale, text))
                                pos += sizes[index]
                                time += delta[index]
                            }
                        }
                        require(size == sizes.size)
                    }
                }
                .also { list -> require(list.zipWithNext().all { it.first.ms < it.second.ms }) }
        }
        .getOrDefault(emptyList())
