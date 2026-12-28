package dev.getmoist.unabridged.transfers

import java.io.*
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import okhttp3.*

class Failure(val reason: String, val transient: Boolean = false, val waitMs: Long = 0) :
    IOException(reason)

data class Representation(val tag: String?, val size: Long?, val digest: String? = null)

fun space(file: File, needed: Long, free: Long = file.parentFile!!.usableSpace) {
    if (needed < 0 || needed > free - 16 * 1024 * 1024)
        throw Failure("Storage full • free space and retry")
}

fun stream(
    input: InputStream,
    file: File,
    append: Boolean,
    expected: Long?,
    check: () -> Unit,
    progress: (Long) -> Unit,
) {
    var count = if (append) file.length() else 0
    space(file, expected?.minus(count) ?: 0)
    FileOutputStream(file, append).use { out ->
        val buffer = ByteArray(65536)
        var next = 0L
        while (true) {
            check()
            val n = input.read(buffer)
            if (n < 0) break
            if (count >= next) {
                space(file, n.toLong())
                next = count + 1024 * 1024
            }
            out.write(buffer, 0, n)
            count += n
            progress(count)
        }
        out.fd.sync()
    }
    if (expected != null && count != expected) throw Failure("Incomplete • retry", true)
}

private fun retryAfter(value: String?): Long {
    if (value == null) return 0
    value.toLongOrNull()?.let {
        return it.coerceIn(0, Long.MAX_VALUE / 2000) * 1000
    }
    return runCatching {
            ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toEpochMilli() - System.currentTimeMillis()
        }
        .getOrDefault(0)
        .coerceAtLeast(0)
}

private val strong = Regex("\"[^\"]*\"")
private val range = Regex("bytes (\\d+)-(\\d+)/(\\d+)")

class Fetch(private val client: OkHttpClient) {
    fun download(
        url: String,
        file: File,
        prior: Representation,
        record: (Representation, String) -> Unit,
        check: () -> Unit = {},
        progress: (Long) -> Unit = {},
    ) {
        val offset = file.length()
        val validator = prior.tag?.takeIf { strong.matches(it) && offset > 0 }
        var reason = if (offset > 0 && validator == null) "Restarted • no strong validator" else ""
        repeat(2) { pass ->
            check()
            val resume = pass == 0 && validator != null
            val request =
                Request.Builder()
                    .url(url)
                    .header("Accept-Encoding", "identity")
                    .apply {
                        if (resume)
                            header("Range", "bytes=$offset-").header("If-Range", validator!!)
                    }
                    .build()
            client.newCall(request).execute().use { response ->
                val tag = response.header("ETag")?.takeIf(strong::matches)
                val body = response.body!!
                val length = body.contentLength().takeIf { it >= 0 }
                var total = length
                when (response.code) {
                    401,
                    403 -> throw Failure("Access expired • supply a new link")
                    404,
                    410 -> throw Failure("Missing media • supply a new link")
                    408,
                    429,
                    in 500..599 ->
                        throw Failure(
                            "Server busy • retry",
                            true,
                            retryAfter(response.header("Retry-After")),
                        )
                    416 -> {
                        if (
                            resume &&
                                tag == validator &&
                                prior.size == offset &&
                                response.header("Content-Range") == "bytes */$offset"
                        )
                            return verify(file, prior.digest, check)
                        reason = "Restarted • range refused"
                        return@use
                    }
                    206 -> {
                        val fields =
                            range
                                .matchEntire(response.header("Content-Range").orEmpty())
                                ?.groupValues
                                ?.drop(1)
                                ?.map { it.toLongOrNull() }
                        total = fields?.get(2)
                        if (
                            !resume ||
                                tag != validator ||
                                fields?.first() != offset ||
                                total == null ||
                                total <= offset ||
                                fields[1] != total - 1 ||
                                (prior.size != null && total != prior.size) ||
                                (length != null && length != total - offset)
                        ) {
                            reason = "Restarted • file or range changed"
                            return@use
                        }
                    }
                    200 -> if (resume) reason = "Restarted • server returned full file"
                    else -> throw Failure("HTTP ${response.code} • check link")
                }
                if (
                    response.header("Content-Encoding", "identity") != "identity" ||
                        body.contentType()?.type == "text"
                )
                    throw Failure("Expected audio • check link")
                val input = BufferedInputStream(body.byteStream())
                input.mark(512)
                val prefix = ByteArray(512)
                val n = input.read(prefix)
                input.reset()
                if (
                    n < 1 ||
                        (response.code == 200 && String(prefix, 0, n).trimStart().startsWith("<"))
                )
                    throw Failure("Expected audio • check link")
                check()
                // Truncate before committing a new validator, even across a process crash.
                if (response.code == 200) FileOutputStream(file).use { it.fd.sync() }
                val digest =
                    response.header("Repr-Digest")
                        ?: if (response.code == 200)
                            response.header("Content-Digest") ?: response.header("Digest")
                        else null
                val sha =
                    digest
                        ?.split(',')
                        ?.map { it.trim() }
                        ?.firstOrNull { it.startsWith("sha-256=", true) }
                        ?: if (response.code == 206) prior.digest else null
                record(Representation(tag, total, sha), reason)
                stream(input, file, true, total, check, progress)
                verify(file, sha, check)
                return
            }
        }
        throw Failure("Invalid byte range • replace link")
    }
}

private fun verify(file: File, sha: String?, check: () -> Unit) {
    if (sha != null) {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { data ->
            val buf = ByteArray(65536)
            while (true) {
                check()
                val size = data.read(buf)
                if (size < 0) break
                hash.update(buf, 0, size)
            }
        }
        if (
            Base64.getEncoder().encodeToString(hash.digest()) != sha.substringAfter('=').trim(':')
        ) {
            file.delete()
            throw Failure("Digest mismatch • retry")
        }
    }
}
