package com.vfdeginformatica.mysuperapp.vault

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.data.local.repository.VaultRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.local.vault.TinkVaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultKeyWrapper
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultSession
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthRequiredException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthenticator
import com.vfdeginformatica.mysuperapp.domain.repository.VaultDocuments
import com.vfdeginformatica.mysuperapp.domain.repository.VaultKeyInvalidatedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files

class FakeVaultAccount(initial: String? = "alice") : VaultAccount {
    val user = MutableStateFlow(initial)
    override fun observeUserId() = user
    override fun currentUserId() = user.value
}

/** Simula a chave do Keystore: só embrulha/desembrulha depois de uma autenticação. */
class FakeVaultKeyWrapper : VaultKeyWrapper {
    var deviceSecure = true
    var authenticated = false
    val keys = mutableMapOf<String, Byte>()
    val invalidated = mutableSetOf<String>()

    override fun isDeviceSecure() = deviceSecure
    override fun hasKey(userId: String) = userId in keys
    override fun createKey(userId: String) {
        keys[userId] = (keys.size + 7).toByte()
        invalidated -= userId
    }

    private fun mask(userId: String): Byte {
        if (userId in invalidated) throw VaultKeyInvalidatedException()
        val key = keys[userId] ?: throw VaultKeyInvalidatedException()
        if (!authenticated) throw VaultAuthRequiredException()
        return key
    }

    override fun wrap(userId: String, masterKey: ByteArray): ByteArray {
        val mask = mask(userId)
        return ByteArray(masterKey.size) { (masterKey[it].toInt() xor mask.toInt()).toByte() }
    }

    override fun unwrap(userId: String, wrapped: ByteArray) = wrap(userId, wrapped)
    override fun deleteKey(userId: String) {
        keys -= userId
    }
}

class FakeVaultAuthenticator(private val keys: FakeVaultKeyWrapper) : VaultAuthenticator {
    var result: VaultAuthResult = VaultAuthResult.Success
    var prompts = 0

    override suspend fun authenticate(activity: FragmentActivity?): VaultAuthResult {
        prompts++
        keys.authenticated = result == VaultAuthResult.Success
        return result
    }
}

class FakeVaultDocuments : VaultDocuments {
    val inputs = mutableMapOf<String, Pair<VaultDocumentInfo, ByteArray>>()
    val outputs = mutableMapOf<String, ByteArrayOutputStream>()

    fun add(uri: String, name: String, bytes: ByteArray, mimeType: String = "application/octet-stream") {
        inputs[uri] = VaultDocumentInfo(name, mimeType, bytes.size.toLong()) to bytes
    }

    override suspend fun describe(uri: String) = inputs[uri]?.first ?: error("Documento não encontrado")
    override suspend fun openInput(uri: String): InputStream = ByteArrayInputStream(inputs.getValue(uri).second)
    override suspend fun openOutput(uri: String): OutputStream = ByteArrayOutputStream().also { outputs[uri] = it }
}

/** Cofre real (cifra do Tink + arquivos em pasta temporária) com Keystore, conta e relógio simulados. */
class VaultFixture(io: CoroutineDispatcher) {
    val root: File = Files.createTempDirectory("vault-test").toFile()
    val tempRoot = File(root, "tmp")
    val storeRoot = File(root, "store")
    val account = FakeVaultAccount()
    val keys = FakeVaultKeyWrapper()
    val store = VaultFileStore(storeRoot, tempRoot)
    val session = VaultSession(TinkVaultCipherFactory)
    var clock = 1_000L
    val repository = VaultRepositoryImpl(account, store, keys, session, io, now = { clock++ })
    val authenticator = FakeVaultAuthenticator(keys)
    val documents = FakeVaultDocuments()

    fun blobFiles(userId: String = "alice"): List<File> =
        File(storeRoot, "$userId/blobs").listFiles().orEmpty().sortedBy { it.name }

    suspend fun createUnlocked(userId: String = "alice") {
        keys.authenticated = true
        repository.create(userId)
    }

    fun close() {
        root.deleteRecursively()
    }
}

fun ByteArray.containsSequence(needle: ByteArray): Boolean =
    needle.isNotEmpty() && (0..size - needle.size).any { start -> needle.indices.all { this[start + it] == needle[it] } }
