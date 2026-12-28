package dev.getmoist.unabridged.sources

import dev.getmoist.unabridged.transfers.*
import java.io.File
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import net.lingala.zip4j.ZipFile

fun natural(name: String) = Regex("[0-9]+").replace(name.lowercase()) { it.value.padStart(20, '0') }

fun unpack(zip: File, dir: File, check: () -> Unit): List<String> {
    ZipFile(zip).use { archive ->
        val items = archive.fileHeaders
        val seen = mutableSetOf<String>()
        var remaining = 8L * 1024 * 1024 * 1024
        require(items.size in 1..4096)
        items.forEach { entry ->
            val name = entry.fileName.replace('\\', '/')
            require(
                !entry.isEncrypted &&
                    !name.startsWith('/') &&
                    ':' !in name &&
                    name.trimEnd('/').split('/').none { it == ".." || it == "." || it.isEmpty() } &&
                    seen.add(name.trimEnd('/').lowercase()) &&
                    (entry.externalFileAttributes[3].toInt() and 0xf0) in listOf(0, 0x40, 0x80)
            )
            require(entry.uncompressedSize in 0..remaining)
            remaining -= entry.uncompressedSize
        }
        val tracks =
            items
                .filter { !it.isDirectory && it.fileName.endsWith(".mp3", true) }
                .sortedBy { natural(it.fileName) }
        require(tracks.isNotEmpty())
        space(zip, tracks.sumOf { it.uncompressedSize })
        return tracks.mapIndexed { i, entry ->
            val crc = CRC32()
            CheckedInputStream(archive.getInputStream(entry), crc).use { input ->
                stream(input, File(dir, "$i"), false, entry.uncompressedSize, check) {
                    require(it <= entry.uncompressedSize)
                }
            }
            require(crc.value == entry.crc)
            entry.fileName.substringAfterLast('/').take(256)
        }
    }
}
