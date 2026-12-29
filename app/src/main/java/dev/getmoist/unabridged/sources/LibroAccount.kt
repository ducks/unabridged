package dev.getmoist.unabridged.sources

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal interface TokenStore {
    fun read(): String?

    fun save(token: String)

    fun clear()
}

internal class LibroVault(folder: File, private val alias: String = "libro-session") : TokenStore {
    private val file = AtomicFile(File(folder, alias))

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key() = store().getKey(alias, null) as SecretKey?

    private fun generate(): SecretKey {
        val spec =
            KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    override fun save(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key() ?: generate())
        require(cipher.iv.size == 12)
        val encrypted = cipher.doFinal(token.toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    override fun read(): String? {
        if (!file.baseFile.exists()) return null
        val bytes = file.readFully()
        require(bytes.size in 29..16412)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, requireNotNull(key()), GCMParameterSpec(128, bytes, 0, 12))
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    override fun clear() {
        store().deleteEntry(alias)
        file.delete()
        check(!file.baseFile.exists())
    }
}

internal data class AccountState(
    val saved: Boolean = false,
    val busy: Boolean = false,
    val message: String = "",
    val needsReset: Boolean = false,
)

// Only status reaches Compose. The IO scope survives screen rotation.
internal class LibroAccount(
    private val scope: CoroutineScope,
    private val vault: TokenStore,
    private val api: LibroApi = LibroApi(),
) {
    private val status = MutableStateFlow(AccountState())
    val state = status.asStateFlow()

    init {
        run { AccountState(saved = vault.read() != null) }
    }

    fun login(email: String, password: String) = run {
        val token = api.login(email, password)
        vault.save(token)
        AccountState(saved = true, message = "Signed in to Libro.fm.")
    }

    fun checkAccess() = run {
        val token = vault.read() ?: return@run AccountState(message = "Sign in again.")
        val count = api.checkLibrary(token)
        AccountState(saved = true, message = "Library accessible. Books on the first page: $count.")
    }

    fun disconnect() = run {
        vault.clear()
        AccountState(message = "Signed out on this device.")
    }

    private fun run(action: () -> AccountState) {
        val previous = status.value
        if (
            previous.busy ||
                !status.compareAndSet(previous, previous.copy(busy = true, message = ""))
        )
            return
        scope.launch {
            status.value =
                try {
                    try {
                        action()
                    } catch (e: LibroFailure) {
                        if (e.expired) {
                            vault.clear()
                            AccountState(message = e.detail)
                        } else previous.copy(message = e.detail)
                    }
                } catch (_: Exception) {
                    AccountState(
                        needsReset = true,
                        message =
                            "Couldn’t access secure storage. Reset the local session and try again.",
                    )
                }
        }
    }
}
