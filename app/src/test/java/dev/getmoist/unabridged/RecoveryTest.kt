package dev.getmoist.unabridged

import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.playback.*
import dev.getmoist.unabridged.sources.*
import dev.getmoist.unabridged.transfers.*
import java.io.*
import java.util.zip.*
import okhttp3.*
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

class RecoveryTest {
    @get:Rule val temp = TemporaryFolder()
    private val server = MockWebServer()
    private val tag = "\"v1\""
    private val data = File(javaClass.getResource("/both.m4b")!!.toURI()).readBytes()
    private val cut = data.size * 37 / 100
    private val file
        get() = File(temp.root, "part")

    private var rep = Representation(tag, data.size.toLong())
    private var reason = ""

    private fun runFetch() {
        Fetch(OkHttpClient.Builder().retryOnConnectionFailure(false).build())
            .download(
                server.url("/audio").toString(),
                file,
                rep,
                { r, s ->
                    rep = r
                    reason = s
                },
            )
    }

    private fun reply(code: Int = 200, start: Int = 0, etag: String = tag) =
        MockResponse()
            .setResponseCode(code)
            .setBody(Buffer().write(data, start, data.size - start))
            .setHeader("ETag", etag)

    private fun partial(offset: Int = cut, etag: String = tag) =
        reply(206, cut, etag)
            .setHeader("Content-Range", "bytes $offset-${data.lastIndex}/${data.size}")

    private fun seed() = file.writeBytes(data.copyOf(cut))

    @After
    fun close() {
        server.shutdown()
    }

    @Test
    fun interrupted37() {
        server.enqueue(
            reply(200)
                .setBody(Buffer().write(data, 0, cut))
                .setHeader("Content-Length", data.size)
                .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END)
        )
        assertThrows(IOException::class.java) { runFetch() }
        assertEquals(cut.toLong(), file.length())
        server.takeRequest()
        server.enqueue(partial())
        runFetch()
        val req = server.takeRequest()
        assertEquals("bytes=$cut-", req.getHeader("Range"))
        assertEquals(tag, req.getHeader("If-Range"))
        assertEquals("identity", req.getHeader("Accept-Encoding"))
        assertArrayEquals(data, file.readBytes())
    }

    @Test
    fun ignored() {
        seed()
        server.enqueue(reply())
        runFetch()
        assertArrayEquals(data, file.readBytes())
    }

    private fun restart(response: MockResponse) {
        seed()
        server.enqueue(response)
        server.enqueue(reply())
        runFetch()
        assertEquals(2, server.requestCount)
        assertTrue(reason.isNotEmpty())
        assertArrayEquals(data, file.readBytes())
    }

    @Test fun wrongOffset() = restart(partial(1))

    @Test fun changedTag() = restart(partial(etag = "\"other\""))

    @Test fun incomplete416() = restart(MockResponse().setResponseCode(416))

    @Test
    fun complete416() {
        file.writeBytes(data)
        server.enqueue(
            MockResponse()
                .setResponseCode(416)
                .setHeader("ETag", tag)
                .setHeader("Content-Range", "bytes */${data.size}")
        )
        runFetch()
        assertArrayEquals(data, file.readBytes())
    }

    @Test
    fun weakTag() {
        seed()
        rep = rep.copy(tag = "W/$tag")
        server.enqueue(reply())
        runFetch()
        assertNull(server.takeRequest().getHeader("Range"))
        assertArrayEquals(data, file.readBytes())
    }

    @Test
    fun expiredAndRepeated() {
        listOf(401, 403, 403).forEach {
            server.enqueue(MockResponse().setResponseCode(it))
            assertTrue(assertThrows(Failure::class.java) { runFetch() }.reason.contains("expired"))
        }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun html() {
        server.enqueue(MockResponse().setBody("  <html>login</html>"))
        assertThrows(Failure::class.java) { runFetch() }
        assertFalse(file.exists())
    }

    @Test
    fun unknownLength() {
        server.enqueue(MockResponse().setChunkedBody(Buffer().write(data), 8192))
        runFetch()
        assertNull(rep.size)
        assertArrayEquals(data, file.readBytes())
    }

    @Test
    fun digest() {
        server.enqueue(reply().setHeader("Content-Digest", "sha-256=:bad:"))
        assertThrows(Failure::class.java) { runFetch() }
        assertFalse(file.exists())
    }

    @Test
    fun truncated() {
        assertThrows(Failure::class.java) {
            stream(data.inputStream(), file, false, data.size + 1L, {}, {})
        }
    }

    @Test
    fun noSpace() {
        assertThrows(Failure::class.java) { space(file, 100, 50) }
    }

    @Test
    fun retryAfter() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", 120))
        assertEquals(120000L, assertThrows(Failure::class.java) { runFetch() }.waitMs)
    }

    @Test
    fun duplicateAndCancel() {
        val gate = Gate()
        val a = Attempt("id", 7)
        var state = a
        var writes = 0
        val threads =
            List(8) {
                Thread {
                    gate.run("id") {
                        if (gate.valid(state, a.generation)) {
                            writes++
                            state = a.copy(state = State.Ready)
                        }
                    }
                }
            }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(1, writes)
        assertFalse(gate.valid(a.copy(state = State.Canceled, generation = uuid()), a.generation))
    }

    private fun zip(vararg names: String): File =
        temp.newFile().also { f ->
            ZipOutputStream(f.outputStream()).use { z ->
                names.forEach {
                    z.putNextEntry(ZipEntry(it))
                    z.write(data)
                    z.closeEntry()
                }
            }
        }

    @Test
    fun unsafe() {
        listOf("../a.mp3", "/a.mp3", "..\\a.mp3", "C:/a.mp3", "A.mp3").forEach {
            assertThrows(IllegalArgumentException::class.java) {
                unpack(zip(it, "a.mp3"), temp.newFolder()) {}
            }
        }
    }

    @Test
    fun volumes() {
        val dir = temp.newFolder()
        assertEquals(listOf("2.mp3", "10.mp3"), unpack(zip("10.mp3", "2.mp3"), dir) {})
        val second = zip("3.mp3")
        RandomAccessFile(second, "rw").use {
            it.seek(70)
            it.write(123)
        }
        assertThrows(Exception::class.java) { unpack(second, temp.newFolder()) {} }
        assertArrayEquals(data, File(dir, "0").readBytes())
    }

    private val part = Part("p", "one", "s", 0, "name", 90000)

    @Test
    fun chapters() {
        listOf("both", "qt").forEach {
            val result = readChapters(File(javaClass.getResource("/$it.m4b")!!.toURI()), part)
            assertEquals(listOf(0L, 30000L), result.map { it.ms })
            assertEquals("The trail", result.last().title)
        }
    }

    @Test
    fun restoreAcrossBooks() {
        val tracks = listOf(part, part.copy(id = "q"))
        assertEquals(Point(1, 0), tracks.locate(90000))
        assertEquals(Point(0, 89999), tracks.locate(89999))
        val position = Position("one", "q", 1000, 1.5f)
        assertEquals(Point(1, 1000), tracks.restore(position))
        assertEquals(Point(0, 0), listOf(part.copy(id = "r", edition = "two")).restore(position))
    }

    @Test
    fun publishWithoutHardLinks() {
        val work = temp.newFolder()
        val dir = File(temp.root, "ready")
        file.writeBytes(data)
        publishDirectory(file, work, dir)
        assertArrayEquals(data, File(dir, "0").readBytes())
        assertFalse(file.exists())
        assertThrows(IllegalArgumentException::class.java) {
            publishDirectory(file, temp.newFolder(), dir)
        }
    }

    @Test
    fun recoverBetweenRenames() {
        val work = temp.newFolder()
        val dir = File(temp.root, "ready")
        File(work, "0").writeBytes(data)
        File(work, "names").writeText("[]")
        repeat(2) { recoverPublication(work, dir, file) }
        assertArrayEquals(data, File(dir, "0").readBytes())
    }

    @Test
    fun resumeChecksOriginalDigest() {
        seed()
        rep = rep.copy(digest = "sha-256=:bad:")
        server.enqueue(partial())
        assertThrows(Failure::class.java) { runFetch() }
        assertFalse(file.exists())
    }

    @Test
    fun binaryRangeCanStartWithAngleBracket() {
        val index = data.indices.first { it > cut && data[it].toInt() == 60 }
        file.writeBytes(data.copyOf(index))
        server.enqueue(
            reply(206, index)
                .setHeader("Content-Range", "bytes $index-${data.lastIndex}/${data.size}")
        )
        runFetch()
        assertArrayEquals(data, file.readBytes())
    }

    @Test
    fun pausedCountUsesFinalDiskLength() {
        val paused = Attempt("edition", 1, state = State.Paused, bytes = 9125888)
        val actual = paused.withSavedBytes(listOf(9437184L))
        assertEquals(9437184L, actual.bytes)
        assertEquals(State.Paused, actual.state)
        assertEquals(paused.generation, actual.generation)
    }
}
