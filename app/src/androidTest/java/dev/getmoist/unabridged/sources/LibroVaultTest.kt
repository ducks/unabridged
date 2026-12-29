package dev.getmoist.unabridged.sources

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class LibroVaultTest {
    @Test
    fun encryptedSessionSurvivesReopenAndDetectsTampering() {
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir
        val alias = "synthetic-${UUID.randomUUID()}"
        val file = File(folder, alias)
        val vault = LibroVault(folder, alias)
        try {
            assertNull(vault.read())
            val sample = "synthetic-login-token"
            vault.save(sample)
            val first = file.readBytes()
            assertFalse(first.decodeToString().contains(sample))
            assertEquals(sample, LibroVault(folder, alias).read())
            vault.save(sample)
            val second = file.readBytes()
            assertFalse(first.contentEquals(second))
            second[0] = (second[0].toInt() xor 1).toByte()
            file.writeBytes(second)
            assertTrue(runCatching { vault.read() }.isFailure)
        } finally {
            vault.clear()
        }
        assertNull(vault.read())
        assertFalse(file.exists())
    }
}
