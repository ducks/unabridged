package dev.getmoist.unabridged.sources

import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMetadataRetriever.*
import java.io.File

data class Info(val duration: Long, val title: String?, val author: String?, val narrator: String?)

fun probe(file: File, cover: File): Info {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        val format =
            (0 until extractor.trackCount).map(extractor::getTrackFormat).first {
                it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        require(MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format) != null)
    } finally {
        extractor.release()
    }
    MediaMetadataRetriever().use { meta ->
        meta.setDataSource(file.path)
        fun field(key: Int) = meta.extractMetadata(key)?.take(256)
        val duration = field(METADATA_KEY_DURATION)!!.toLong()
        require(duration > 0)
        if (!cover.exists())
            meta.embeddedPicture?.takeIf { it.size <= 4_000_000 }?.let(cover::writeBytes)
        return Info(
            duration,
            field(METADATA_KEY_ALBUM) ?: field(METADATA_KEY_TITLE),
            field(METADATA_KEY_AUTHOR) ?: field(METADATA_KEY_ALBUMARTIST),
            field(METADATA_KEY_ARTIST),
        )
    }
}
