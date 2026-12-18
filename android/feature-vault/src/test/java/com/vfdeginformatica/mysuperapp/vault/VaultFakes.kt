package com.vfdeginformatica.mysuperapp.vault

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.data.local.repository.VaultFileBackupRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.local.repository.VaultPasswordRepositoryImpl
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
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupRemote
import com.vfdeginformatica.mysuperapp.domain.repository.VaultDocuments
import com.vfdeginformatica.mysuperapp.domain.repository.VaultKeyInvalidatedException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRemoteSnapshot
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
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

/** Servidor do backup em memória; guarda exatamente os bytes cifrados que recebeu. */
class FakeVaultSyncRemote : VaultSyncRemote {
    val documents = mutableMapOf<String, VaultRemoteSnapshot>()
    var offline = false

    /** A conexão cai depois da leitura, na hora de gravar. */
    var failNextWrite = false

    /** Gravações do documento das senhas. */
    var writes = 0

    /** Documento das senhas. */
    var snapshot: VaultRemoteSnapshot?
        get() = documents[VaultSyncRemote.PASSWORDS]
        set(value) {
            if (value == null) documents.remove(VaultSyncRemote.PASSWORDS) else documents[VaultSyncRemote.PASSWORDS] = value
        }

    /** Executado uma única vez antes da próxima gravação, para simular outro aparelho. */
    var beforeNextWrite: (() -> Unit)? = null

    private fun requireOnline() = check(!offline) { "Sem conexão com o servidor" }

    override suspend fun read(userId: String, document: String): VaultRemoteSnapshot? {
        requireOnline()
        return documents[document]
    }

    override suspend fun write(userId: String, document: String, expectedRevision: Long, ciphertext: ByteArray): Boolean {
        requireOnline()
        if (failNextWrite) {
            failNextWrite = false
            error("Sem conexão com o servidor")
        }
        beforeNextWrite?.also { beforeNextWrite = null }?.invoke()
        if ((documents[document]?.revision ?: 0L) != expectedRevision) return false
        documents[document] = VaultRemoteSnapshot(expectedRevision + 1, ciphertext.copyOf())
        if (document == VaultSyncRemote.PASSWORDS) writes++
        return true
    }

    override suspend fun delete(userId: String, document: String) {
        requireOnline()
        documents.remove(document)
    }
}

/** Armazenamento de arquivos do servidor em memória; guarda os bytes cifrados recebidos. */
class FakeVaultBackupRemote(private val server: FakeVaultSyncRemote) : VaultBackupRemote {
    val objects = mutableMapOf<String, ByteArray>()
    var uploads = 0
    var failPurge = false

    private fun requireOnline() = check(!server.offline) { "Sem conexão com o servidor" }

    override suspend fun upload(userId: String, contentId: String, source: File, onProgress: (Long, Long) -> Unit) {
        requireOnline()
        val bytes = source.readBytes()
        onProgress(bytes.size.toLong(), bytes.size.toLong())
        objects[contentId] = bytes
        uploads++
    }

    override suspend fun download(userId: String, contentId: String, target: File, onProgress: (Long, Long) -> Unit) {
        requireOnline()
        val bytes = objects[contentId] ?: error("O conteúdo deste item não foi encontrado no backup")
        target.writeBytes(bytes)
        onProgress(bytes.size.toLong(), bytes.size.toLong())
    }

    override suspend fun delete(userId: String, contentId: String) {
        requireOnline()
        objects.remove(contentId)
    }

    override suspend fun deleteAll(userId: String) {
        requireOnline()
        check(!failPurge) { "armazenamento indisponível" }
        objects.clear()
    }
}

/** Cofre real (cifra do Tink + arquivos em pasta temporária) com Keystore, conta e relógio simulados. */
class VaultFixture(
    io: CoroutineDispatcher,
    val remote: FakeVaultSyncRemote = FakeVaultSyncRemote(),
    private val device: String = "a",
    val storage: FakeVaultBackupRemote = FakeVaultBackupRemote(remote),
) {
    val root: File = Files.createTempDirectory("vault-test").toFile()
    val tempRoot = File(root, "tmp")
    val storeRoot = File(root, "store")
    val account = FakeVaultAccount()
    val keys = FakeVaultKeyWrapper()
    val store = VaultFileStore(storeRoot, tempRoot)
    val session = VaultSession(TinkVaultCipherFactory)
    var clock = 1_000L
    val repository = VaultRepositoryImpl(account, store, keys, session, io, now = { clock++ })
    private var nextId = 1
    val passwords = VaultPasswordRepositoryImpl(
        account, store, session, TinkVaultCipherFactory, remote, io,
        now = { clock++ }, newId = { "$device${nextId++}" },
    )
    val files = VaultFileBackupRepositoryImpl(repository, passwords, store, TinkVaultCipherFactory, remote, storage, io)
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
