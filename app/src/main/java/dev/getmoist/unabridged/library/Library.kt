package dev.getmoist.unabridged.library

import android.app.Application
import android.content.Context
import androidx.room.*
import dev.getmoist.unabridged.transfers.Transfers
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow

fun uuid() = UUID.randomUUID().toString()

@Entity
data class Book(
    @PrimaryKey val id: String,
    val title: String,
    val author: String = "",
    val narrator: String = "",
)

@Entity data class Edition(@PrimaryKey val id: String, val book: String, val remote: Boolean)

@Entity
data class Source(
    @PrimaryKey val id: String,
    val edition: String,
    val ordinal: Int,
    val name: String,
    val complete: Boolean = false,
    val bytes: Long = 0,
    val tag: String? = null,
    val size: Long? = null,
)

@Entity
data class Part(
    @PrimaryKey val id: String,
    val edition: String,
    val source: String,
    val ordinal: Int,
    val name: String,
    val duration: Long,
)

@Entity
data class Chapter(@PrimaryKey val id: String, val part: String, val ms: Long, val title: String)

@Entity
data class Position(
    @PrimaryKey val edition: String,
    val part: String,
    val ms: Long,
    val speed: Float = 1f,
    val touched: Long = System.currentTimeMillis(),
)

@Entity
data class Bookmark(
    @PrimaryKey val id: String,
    val edition: String,
    val part: String,
    val ms: Long,
)

enum class State {
    Queued,
    Resolving,
    Transferring,
    Waiting,
    Paused,
    Verifying,
    Ready,
    Attention,
    Canceled,
    Removed,
}

@Entity
data class Attempt(
    @PrimaryKey val edition: String,
    val job: Int,
    val state: State = State.Queued,
    val bytes: Long = 0,
    val total: Long? = null,
    val updated: Long = System.currentTimeMillis(),
    val retries: Int = 0,
    val message: String = "",
    val unmetered: Boolean = true,
    val generation: String = uuid(),
    val retryAt: Long = 0,
)

data class Shelf(
    @Embedded val edition: Edition,
    @Relation(parentColumn = "book", entityColumn = "id") val book: Book,
    @Relation(parentColumn = "id", entityColumn = "edition") val attempt: Attempt,
    @Relation(parentColumn = "id", entityColumn = "edition") val parts: List<Part>,
    @Relation(parentColumn = "id", entityColumn = "edition") val position: Position?,
    @Relation(parentColumn = "id", entityColumn = "edition") val marks: List<Bookmark>,
    @Relation(parentColumn = "id", entityColumn = "edition") val sources: List<Source>,
) {
    val tracks
        get() = parts.sortedBy { it.ordinal }
}

@Dao
interface Library {
    @Transaction @Query("SELECT * FROM Edition") fun observe(): Flow<List<Shelf>>

    @Transaction @Query("SELECT * FROM Edition") fun all(): List<Shelf>

    @Transaction @Query("SELECT * FROM Edition WHERE id=:id") fun get(id: String): Shelf

    @Query("SELECT * FROM Chapter ORDER BY ms") fun chapters(): Flow<List<Chapter>>

    @Query("SELECT * FROM Attempt WHERE edition=:id") fun attempt(id: String): Attempt

    @Query("SELECT * FROM Attempt WHERE job=:job") fun byJob(job: Int): Attempt?

    @Query("SELECT * FROM Position WHERE edition=:id") fun position(id: String): Position?

    @Upsert fun save(value: Position)

    @Upsert fun save(value: Bookmark)

    @Delete fun delete(value: Bookmark)

    @Upsert fun save(value: Book)

    @Insert fun insert(value: Edition)

    @Upsert fun save(value: Source)

    @Upsert fun save(value: Attempt)

    @Upsert fun save(value: Part)

    @Upsert fun save(value: Chapter)

    @Query("DELETE FROM Chapter WHERE part=:part") fun clear(part: String)

    @Query("DELETE FROM Part WHERE source=:source") fun clearParts(source: String)
}

@Database(
    entities =
        [
            Book::class,
            Edition::class,
            Source::class,
            Part::class,
            Chapter::class,
            Position::class,
            Bookmark::class,
            Attempt::class,
        ],
    version = 1,
    exportSchema = false,
)
abstract class DatabaseFile : RoomDatabase() {
    abstract fun library(): Library
}

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db by lazy { Room.databaseBuilder(this, DatabaseFile::class.java, "library.db").build() }
    val dao
        get() = db.library()

    fun folder(id: String) = File(noBackupFilesDir, id).apply { mkdirs() }

    fun audio(part: Part) =
        File(
            File(noBackupFilesDir, part.edition),
            part.source + "/" + part.id.substringAfterLast("-"),
        )

    internal val libro by lazy {
        dev.getmoist.unabridged.sources.LibroAccount(
            scope,
            dev.getmoist.unabridged.sources.LibroVault(noBackupFilesDir),
        )
    }
    val transfers by lazy { Transfers(this) }

    override fun onCreate() {
        super.onCreate()
        scope.launch { transfers.reconcile() }
    }
}

val Context.app
    get() = applicationContext as App
