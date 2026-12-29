package dev.getmoist.unabridged.transfers

import android.app.job.*
import android.content.*
import android.net.*
import android.provider.OpenableColumns
import android.util.Log
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State.*
import dev.getmoist.unabridged.sources.*
import java.io.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.*
import okhttp3.OkHttpClient

fun Attempt.withSavedBytes(lengths: List<Long>) =
    copy(bytes = lengths.sum(), updated = System.currentTimeMillis())

val active = setOf(Queued, Resolving, Transferring, Verifying, Waiting)

// Decisions use the attempt that was actually shown to the listener.
internal fun Attempt.canResume(
    shown: Attempt,
    actual: Long,
    remote: Boolean,
    mobile: Boolean,
    now: Long,
): Boolean {
    if (
        edition != shown.edition ||
            generation != shown.generation ||
            state != shown.state ||
            retryAt > now
    )
        return false
    if (!mobile) return state == State.Paused || state == State.Attention
    return remote &&
        state == Waiting &&
        retryAt == 0L &&
        unmetered &&
        shown.unmetered &&
        total == shown.total &&
        actual == bytes &&
        actual == shown.bytes
}

class Gate {
    private val locks = ConcurrentHashMap<String, Any>()

    fun run(id: String, work: () -> Unit) = synchronized(locks.getOrPut(id) { Any() }) { work() }

    fun valid(a: Attempt, token: String) = a.generation == token && a.state in active
}

class Transfers(private val app: App) {
    private val dao = app.dao
    private val scheduler = app.getSystemService(JobScheduler::class.java)
    private val gate = Gate()
    private val resolver = app.contentResolver

    private fun Source.file(suffix: String = "") = File(app.folder(edition), id + suffix)

    private fun Source.length() = if (complete) bytes else file(".partial").length()

    private fun Source.reference() = file(".ref")

    private fun name(uri: Uri) =
        runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }
            .getOrNull()
            ?.take(256) ?: "Audiobook"

    fun scheduled(a: Attempt) = scheduler.getPendingJob(a.job) != null

    // Bind consent to the observed attempt and disk length, even across repeated UI taps.
    @Synchronized
    fun resumeChecked(shown: Attempt, mobile: Boolean): Boolean {
        val row = dao.get(shown.edition)
        val current = row.attempt
        val actual = row.sources.sumOf { it.length() }
        if (
            !current.canResume(
                shown,
                actual,
                row.edition.remote,
                mobile,
                System.currentTimeMillis(),
            )
        ) {
            if (
                current.state == Waiting &&
                    current.generation == shown.generation &&
                    actual != current.bytes
            )
                dao.save(current.copy(bytes = actual))
            return false
        }
        resume(current.edition, mobile)
        return true
    }

    private fun stamp(uri: Uri): String {
        val metadata =
            runCatching {
                    resolver
                        .query(
                            uri,
                            arrayOf(
                                OpenableColumns.SIZE,
                                android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                            ),
                            null,
                            null,
                            null,
                        )
                        ?.use {
                            if (it.moveToFirst()) it.getLong(0).toString() + ":" + it.getLong(1)
                            else ""
                        }
                }
                .getOrNull()
        return android.util.Base64.encodeToString(
            java.security.MessageDigest.getInstance("SHA-256")
                .digest("$uri|$metadata".toByteArray()),
            android.util.Base64.NO_WRAP,
        )
    }

    @Synchronized
    fun add(uris: List<Uri>, url: String?, wifi: Boolean, replace: String? = null): String {
        val previous = replace?.let(dao::get)
        val id = replace ?: uuid()
        val book =
            previous?.book
                ?: Book(
                    uuid(),
                    uris.firstOrNull()?.let(::name)?.substringBeforeLast('.') ?: "Audio link",
                )
        val edition = previous?.edition ?: Edition(id, book.id, url != null)
        val refs =
            url?.let(::listOf)
                ?: uris.distinct().map {
                    require(it.scheme == "content")
                    runCatching {
                        resolver.takePersistableUriPermission(
                            it,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                    it.toString()
                }
        require(refs.isNotEmpty())
        if (previous == null)
            dao.all()
                .firstOrNull { row ->
                    row.attempt.state in active &&
                        row.sources
                            .sortedBy { it.ordinal }
                            .map { source ->
                                runCatching { source.reference().readText() }.getOrNull()
                            } == refs
                }
                ?.let {
                    return it.edition.id
                }
        val stamps = if (url == null) uris.distinct().map(::stamp) else emptyList()
        if (previous == null && stamps.isNotEmpty()) {
            dao.all()
                .firstOrNull { row ->
                    !row.edition.remote &&
                        row.attempt.state == Ready &&
                        row.parts.isNotEmpty() &&
                        row.parts.all { app.audio(it).length() > 0L } &&
                        row.sources
                            .sortedBy { it.ordinal }
                            .map { runCatching { it.file(".origin").readText() }.getOrNull() } ==
                            stamps
                }
                ?.let {
                    return it.edition.id
                }
        }
        val missing = previous?.sources?.filterNot { it.complete }?.sortedBy { it.ordinal }
        require(missing == null || missing.size == refs.size)
        require(previous == null || previous.attempt.state !in active + Ready)
        val sources =
            refs.mapIndexed { i, ref ->
                val old = missing?.get(i)
                val source =
                    (old ?: Source(uuid(), id, i, "Audio")).copy(
                        name = if (url == null) name(Uri.parse(ref)) else "Audio link"
                    )
                source.reference().writeText(ref)
                if (url == null) source.file(".origin").writeText(stamps[i])
                // A new resource can reuse the same opaque ETag.
                if (old != null) source.file(".partial").delete()
                source.copy(tag = null, size = null, bytes = 0)
            }
        val attempt =
            Attempt(
                id,
                nextJob(),
                bytes = previous?.sources?.filter { it.complete }?.sumOf { it.bytes } ?: 0,
                unmetered = wifi,
            )
        app.db.runInTransaction {
            if (previous == null) {
                dao.save(book)
                dao.insert(edition)
            }
            sources.forEach(dao::save)
            dao.save(attempt)
        }
        schedule(attempt, edition.remote)
        return id
    }

    private fun nextJob() =
        generateSequence { Random.nextInt(1, Int.MAX_VALUE) }.first { dao.byJob(it) == null }

    private fun schedule(a: Attempt, remote: Boolean) {
        if (!remote) {
            app.scope.launch { execute(a, null) {} }
            return
        }
        val ok =
            runCatching {
                    val job =
                        JobInfo.Builder(a.job, ComponentName(app, DownloadJob::class.java))
                            .setRequiredNetworkType(
                                if (a.unmetered) JobInfo.NETWORK_TYPE_UNMETERED
                                else JobInfo.NETWORK_TYPE_ANY
                            )
                            .setUserInitiated(true)
                            .build()
                    scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
                }
                .getOrDefault(false)
        dao.save(
            a.copy(
                state = if (ok) Waiting else Paused,
                message =
                    when {
                        !ok -> "Scheduling failed • resume with app open"
                        a.unmetered -> "Waiting for an unmetered connection"
                        else -> "Waiting for network"
                    },
            )
        )
    }

    @Synchronized
    fun resume(id: String, any: Boolean = false) {
        val row = dao.get(id)
        val a = row.attempt
        if (a.state == Ready || (a.state in active && !(a.state == Waiting && any))) return
        if (a.retryAt > System.currentTimeMillis()) return
        scheduler.cancel(a.job)
        val next =
            a.copy(
                job = nextJob(),
                generation = uuid(),
                state = Queued,
                retries = 0,
                unmetered = a.unmetered && !any,
                message = "",
            )
        dao.save(next)
        schedule(next, row.edition.remote)
    }

    @Synchronized
    fun stop(id: String, state: State) {
        val row = dao.get(id)
        if (row.attempt.state == Ready && state != Removed) return
        val a =
            row.attempt.copy(
                state = state,
                generation = uuid(),
                message = "",
                bytes = row.sources.sumOf { it.length() },
            )
        dao.save(a)
        scheduler.cancel(a.job)
        app.scope.launch {
            gate.run(id) {
                synchronized(this@Transfers) {
                    if (dao.attempt(id).generation == a.generation) {
                        if (state == Canceled || state == Removed)
                            row.sources.forEach { s ->
                                s.file(".partial").delete()
                                s.file(".work").deleteRecursively()
                                if (state == Removed) {
                                    s.file().deleteRecursively()
                                    dao.save(s.copy(complete = false, bytes = 0))
                                }
                                s.reference().delete()
                                s.file(".digest").delete()
                            }
                        dao.save(a.withSavedBytes(dao.get(id).sources.map { it.length() }))
                    }
                }
            }
        }
    }

    @Synchronized
    fun stopped(job: Int, network: Boolean) {
        val a = dao.byJob(job) ?: return
        if (a.state in active)
            dao.save(
                a.copy(
                    state = if (network) Waiting else Paused,
                    bytes = dao.get(a.edition).sources.sumOf { it.length() },
                    generation = uuid(),
                    message = if (network) "Waiting for network" else "Stopped • resume",
                )
            )
    }

    @Synchronized
    fun reconcile() {
        dao.all().forEach { row ->
            val a = row.attempt
            row.sources
                .filter { it.complete }
                .forEach { s ->
                    s.file(".partial").delete()
                    s.reference().delete()
                    s.file(".digest").delete()
                }
            val missing =
                row.sources.filter { s ->
                    s.complete &&
                        row.parts.any { it.source == s.id && app.audio(it).length() == 0L }
                }
            missing.forEach {
                it.file().renameTo(it.file(".damaged"))
                dao.save(it.copy(complete = false, bytes = 0))
            }
            val current = dao.get(a.edition).sources
            val bytes = current.sumOf { it.length() }
            when {
                missing.isNotEmpty() ->
                    dao.save(
                        a.copy(
                            state = Attention,
                            bytes = bytes,
                            message = "Missing media • select again",
                        )
                    )
                a.state in active && current.all { it.complete } ->
                    dao.save(a.copy(state = Ready, bytes = bytes))
                a.state in active && current.any { !it.complete && it.file().isDirectory } ->
                    app.scope.launch { execute(a, null) {} }
                a.state in active && scheduler.getPendingJob(a.job) == null ->
                    dao.save(
                        a.copy(state = Paused, bytes = bytes, message = "Interrupted • resume")
                    )
                a.state in active -> dao.save(a.copy(bytes = bytes, state = Waiting))
                a.state in setOf(Paused, Attention) && a.bytes != bytes ->
                    dao.save(a.withSavedBytes(current.map { it.length() }))
            }
        }
    }

    suspend fun execute(a: Attempt, network: Network?, notify: (Attempt) -> Unit) {
        val context = currentCoroutineContext()
        val id = a.edition
        fun check() {
            context.ensureActive()
            if (!gate.valid(dao.attempt(id), a.generation)) throw CancellationException()
        }
        fun update(state: State, message: String? = null, retry: Long? = null) =
            synchronized(this) {
                check()
                val row = dao.get(id)
                val old = row.attempt
                val bytes = row.sources.sumOf { it.length() }
                val total =
                    if (row.sources.all { it.size != null }) row.sources.sumOf { it.size!! }
                    else null
                val next =
                    old.copy(
                        state = state,
                        bytes = bytes,
                        total = total,
                        updated = System.currentTimeMillis(),
                        retries = old.retries + if (retry == null) 0 else 1,
                        message = message ?: old.message,
                        retryAt = retry ?: 0,
                    )
                dao.save(next)
                notify(next)
            }
        val fetch =
            Fetch(
                OkHttpClient.Builder()
                    .retryOnConnectionFailure(false)
                    .followSslRedirects(false)
                    .apply {
                        if (network != null) {
                            socketFactory(network.socketFactory)
                            dns(
                                object : okhttp3.Dns {
                                    override fun lookup(hostname: String) =
                                        network.getAllByName(hostname).toList()
                                }
                            )
                        }
                    }
                    .build()
            )
        while (context.isActive) {
            var wait = 0L
            gate.run(id) {
                try {
                    check()
                    update(Resolving, "")
                    val row = dao.get(id)
                    for (original in
                        row.sources.sortedBy { it.ordinal }.filterNot { it.complete }) {
                        var s = original
                        val file = s.file(".partial")
                        var tick = 0L
                        var lastCheck = 0L
                        val guard = {
                            val now = System.nanoTime()
                            if (now - lastCheck > 100_000_000) {
                                check()
                                lastCheck = now
                            }
                            context.ensureActive()
                        }
                        val progress = { _: Long ->
                            if (System.nanoTime() - tick > 800_000_000) {
                                update(Transferring)
                                tick = System.nanoTime()
                            }
                        }
                        recoverPublication(s.file(".work"), s.file(), file)
                        if (!s.file().exists()) {
                            val ref = s.reference().readText()
                            update(Transferring)
                            if (row.edition.remote) {
                                fetch.download(
                                    ref,
                                    file,
                                    Representation(
                                        s.tag,
                                        s.size,
                                        s.file(".digest").takeIf { it.exists() }?.readText(),
                                    ),
                                    { rep, reason ->
                                        check()
                                        val digest = s.file(".digest")
                                        if (rep.digest != null) digest.writeText(rep.digest)
                                        else digest.delete()
                                        s = s.copy(tag = rep.tag, size = rep.size)
                                        dao.save(s)
                                        update(Transferring, reason)
                                    },
                                    guard,
                                    progress,
                                )
                            } else {
                                val uri = Uri.parse(ref)
                                resolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
                                    val length = fd.length.takeIf { it >= 0 }
                                    dao.save(s.copy(size = length))
                                    fd.createInputStream().use {
                                        stream(it, file, false, length, guard, progress)
                                    }
                                } ?: throw FileNotFoundException()
                            }
                        }
                        update(Verifying)
                        publish(row, s, ::check)
                    }
                    update(Ready)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val failure =
                        when {
                            e is Failure -> e
                            e is FileNotFoundException || e is SecurityException ->
                                Failure("Permission or file lost • select again")
                            e.message?.contains("ENOSPC") == true ->
                                Failure("Storage full • free space")
                            dao.attempt(id).state == Verifying ->
                                Failure("Invalid audio or archive • select again")
                            e is IOException && dao.get(id).edition.remote ->
                                Failure("Network stalled", true)
                            else -> Failure("Cannot read • check file")
                        }
                    val count = dao.attempt(id).retries
                    wait =
                        maxOf(failure.waitMs, Random.nextLong(1000, 2000) shl count.coerceAtMost(4))
                    val retry = failure.transient && count < 4 && wait <= 60000
                    val until = System.currentTimeMillis() + wait
                    if (retry) update(Waiting, "${failure.reason} • retry in ${wait/1000}s", until)
                    else {
                        update(
                            Attention,
                            failure.reason +
                                if (failure.waitMs > 0) " • retry after ${java.util.Date(until)}"
                                else "",
                            if (failure.waitMs > 0) until else null,
                        )
                        wait = 0
                    }
                    Log.i(
                        "Unabridged",
                        "${failure.reason}, retries=$count, ${e.javaClass.simpleName} ${e.stackTrace.firstOrNull { it.className.startsWith("dev.getmoist") }?.lineNumber}",
                    )
                }
            }
            if (wait == 0L) return
            delay(wait)
        }
    }

    private fun publish(row: Shelf, s: Source, check: () -> Unit) {
        val file = s.file(".partial")
        val dir = s.file()
        val work = s.file(".work")
        if (!dir.exists()) {
            work.deleteRecursively()
            require(work.mkdir())
            val zip = file.inputStream().use { it.read() == 80 && it.read() == 75 }
            val names =
                if (zip) unpack(file, work, check)
                else {
                    // Single files stay in staging until the audio probe succeeds.
                    listOf(s.name)
                }
            File(work, "names").writeText(org.json.JSONArray(names).toString())
        }
        val pending = if (dir.exists()) dir else work
        val names = org.json.JSONArray(File(pending, "names").readText())
        val cover = File(app.folder(s.edition), "cover")
        val parts =
            (0 until names.length()).map { i ->
                check()
                val track =
                    if (pending == work && !File(work, "0").exists()) file
                    else File(pending, i.toString())
                val info = probe(track, cover)
                val part =
                    Part(
                        "${s.id}-$i",
                        s.edition,
                        s.id,
                        s.ordinal * 10000 + i,
                        names.getString(i),
                        info.duration,
                    )
                Triple(part, info, readChapters(track, part))
            }
        synchronized(this) {
            check()
            if (pending == work) publishDirectory(file, work, dir)
            val bytes = if (file.exists()) file.length() else File(dir, "0").length()
            app.db.runInTransaction {
                row.parts.filter { it.source == s.id }.forEach { dao.clear(it.id) }
                dao.clearParts(s.id)
                parts.forEach { (part, _, chapters) ->
                    dao.save(part)
                    chapters.forEach(dao::save)
                }
                val info = parts.first().second
                if (s.ordinal == 0)
                    dao.save(
                        row.book.copy(
                            title = info.title ?: row.book.title,
                            author = info.author.orEmpty(),
                            narrator = info.narrator.orEmpty(),
                        )
                    )
                dao.save(s.copy(complete = true, bytes = bytes, size = bytes))
            }
            file.delete()
            s.reference().delete()
            s.file(".digest").delete()
        }
    }
}
