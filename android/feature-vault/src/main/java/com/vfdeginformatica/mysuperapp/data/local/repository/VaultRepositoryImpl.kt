package com.vfdeginformatica.mysuperapp.data.local.repository

import com.vfdeginformatica.mysuperapp.data.local.vault.TinkVaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndexCodec
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultKeyWrapper
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultSession
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultStoredEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.domain.repository.VaultKeyInvalidatedException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSeekableContent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

class VaultRepositoryImpl(
    private val account: VaultAccount,
    private val store: VaultFileStore,
    private val keys: VaultKeyWrapper,
    private val session: VaultSession,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) : VaultRepository {

    /** Serializa criação, desbloqueio e toda alteração do índice. */
    private val indexMutex = Mutex()

    /** Blobs em gravação ainda sem registro no índice; a limpeza de órfãos não pode tocá-los. */
    private val pendingBlobs: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override val unlockedUserId: StateFlow<String?> get() = session.unlockedUserId

    override fun observeUserId(): Flow<String?> = account.observeUserId()
    override fun currentUserId(): String? = account.currentUserId()

    private fun requireAccount(userId: String) {
        check(userId.isNotBlank() && account.currentUserId() == userId) { "Entre na sua conta e abra o cofre novamente" }
    }

    override suspend fun status(userId: String?): VaultStatus = withContext(io) {
        when {
            userId.isNullOrBlank() || account.currentUserId() != userId -> VaultStatus.NoAccount
            !store.keyFile(userId).exists() ->
                if (keys.isDeviceSecure()) VaultStatus.NotCreated else VaultStatus.DeviceNotSecure
            session.unlockedUserId.value == userId -> VaultStatus.Unlocked
            !keys.isDeviceSecure() || !keys.hasKey(userId) -> VaultStatus.Invalidated
            else -> VaultStatus.Locked
        }
    }

    override suspend fun create(userId: String) = withContext(io) {
        indexMutex.withLock {
            requireAccount(userId)
            check(!store.keyFile(userId).exists()) { "O cofre desta conta já existe" }
            check(keys.isDeviceSecure()) { "Configure um bloqueio de tela no aparelho para criar o cofre" }
            val masterKey = ByteArray(TinkVaultCipherFactory.KEY_SIZE_BYTES).also(random::nextBytes)
            try {
                // Sobras de uma criação interrompida não têm chave e não podem ser abertas.
                store.deleteAll(userId)
                keys.createKey(userId)
                val wrapped = keys.wrap(userId, masterKey)
                store.prepare(userId)
                session.open(userId, masterKey)
                writeIndex(userId, emptyList())
                // O arquivo da chave é gravado por último: o cofre só "existe" quando está completo.
                store.writeAtomic(store.keyFile(userId)) { it.write(wrapped) }
            } catch (e: Throwable) {
                session.lock()
                store.deleteAll(userId)
                keys.deleteKey(userId)
                throw e
            } finally {
                masterKey.fill(0)
            }
        }
    }

    override suspend fun unlock(userId: String) = withContext(io) {
        indexMutex.withLock {
            requireAccount(userId)
            val keyFile = store.keyFile(userId)
            check(keyFile.exists()) { "O cofre desta conta ainda não foi criado" }
            val masterKey = try {
                keys.unwrap(userId, keyFile.readBytes())
            } catch (e: VaultKeyInvalidatedException) {
                // Sem a chave do Keystore o cofre passa a ser reportado como irrecuperável.
                keys.deleteKey(userId)
                throw e
            }
            try {
                session.open(userId, masterKey)
            } finally {
                masterKey.fill(0)
            }
            removeOrphanBlobs(userId)
        }
    }

    /** Blobs sem registro no índice vêm de operações interrompidas. Sem índice legível, nada é apagado. */
    private fun removeOrphanBlobs(userId: String) {
        val known = try {
            readIndex(userId).map { it.blobId }.toSet()
        } catch (_: Exception) {
            return
        }
        (store.blobIds(userId) - known - pendingBlobs).forEach { runCatching { store.blobFile(userId, it).delete() } }
    }

    override fun lock() = session.lock()

    override suspend fun wipe(userId: String) = withContext(io) {
        indexMutex.withLock {
            requireAccount(userId)
            if (session.unlockedUserId.value == userId) session.lock()
            store.deleteAll(userId)
            keys.deleteKey(userId)
        }
    }

    override suspend fun list(userId: String): List<VaultEntry> = withContext(io) {
        requireAccount(userId)
        readIndex(userId).map { it.entry }
    }

    override suspend fun get(userId: String, id: String): VaultEntry = withContext(io) {
        requireAccount(userId)
        find(userId, id).entry
    }

    override suspend fun importFile(
        userId: String,
        info: VaultDocumentInfo,
        source: InputStream,
        onProgress: (Long) -> Unit,
    ): VaultEntry = withContext(io) {
        requireAccount(userId)
        info.size?.let { check(it <= store.usableSpace(userId)) { NO_SPACE } }
        val blobId = UUID.randomUUID().toString()
        val size = writeBlob(userId, blobId) { target -> copy(source, target, onProgress) }
        val time = now()
        val entry = VaultEntry(
            id = blobId,
            type = VaultEntryType.FILE,
            name = VaultEntry.cleanName(info.name).ifBlank { "Arquivo" },
            mimeType = info.mimeType.take(MAX_MIME_LENGTH),
            size = size,
            createdAt = time,
            updatedAt = time,
        )
        commit(userId, blobId) { it + VaultStoredEntry(entry, blobId) }
        entry
    }

    override suspend fun saveNote(userId: String, id: String?, title: String, text: String): VaultEntry =
        withContext(io) {
            requireAccount(userId)
            val name = VaultEntry.cleanName(title)
            check(name.isNotBlank()) { "Informe o título da nota" }
            check(text.length <= VaultEntry.MAX_NOTE_LENGTH) { "A nota é longa demais" }
            val bytes = text.toByteArray(Charsets.UTF_8)
            val blobId = UUID.randomUUID().toString()
            writeBlob(userId, blobId) { it.write(bytes); bytes.size.toLong() }
            val time = now()
            var saved: VaultEntry? = null
            var replacedBlob: String? = null
            commit(userId, blobId) { entries ->
                if (id == null) {
                    val entry = VaultEntry(
                        UUID.randomUUID().toString(), VaultEntryType.NOTE, name, "text/plain",
                        bytes.size.toLong(), time, time,
                    )
                    saved = entry
                    entries + VaultStoredEntry(entry, blobId)
                } else {
                    val current = entries.firstOrNull { it.entry.id == id && it.entry.type == VaultEntryType.NOTE }
                        ?: error("Nota não encontrada")
                    val entry = current.entry.copy(name = name, size = bytes.size.toLong(), updatedAt = time)
                    saved = entry
                    replacedBlob = current.blobId
                    entries.map { if (it.entry.id == id) VaultStoredEntry(entry, blobId) else it }
                }
            }
            replacedBlob?.let { old -> runCatching { store.blobFile(userId, old).delete() } }
            checkNotNull(saved)
        }

    override suspend fun contentIds(userId: String): Map<String, String> = withContext(io) {
        requireAccount(userId)
        readIndex(userId).associate { it.entry.id to it.blobId }
    }

    override suspend fun restoreEntry(
        userId: String,
        entry: VaultEntry,
        contentId: String,
        source: InputStream,
    ): VaultEntry = withContext(io) {
        requireAccount(userId)
        // Gravar por cima do conteúdo que o índice já usa o destruiria se a restauração falhasse.
        check(readIndex(userId).none { it.blobId == contentId }) { "Este item já está neste aparelho" }
        val size = writeBlob(userId, contentId) { target -> copy(source, target) {} }
        val restored = entry.copy(name = VaultEntry.cleanName(entry.name).ifBlank { "Arquivo" }, size = size)
        var replacedBlob: String? = null
        commit(userId, contentId) { entries ->
            replacedBlob = entries.firstOrNull { it.entry.id == entry.id }?.blobId?.takeIf { it != contentId }
            entries.filterNot { it.entry.id == entry.id } + VaultStoredEntry(restored, contentId)
        }
        replacedBlob?.let { old -> runCatching { store.blobFile(userId, old).delete() } }
        restored
    }

    override suspend fun readBytes(userId: String, id: String, maxBytes: Long): ByteArray = withContext(io) {
        requireAccount(userId)
        val stored = find(userId, id)
        check(stored.entry.size <= maxBytes) { "Este item é grande demais para abrir no app. Exporte para visualizar." }
        ByteArrayOutputStream(stored.entry.size.toInt()).also { readBlob(userId, stored, it) }.toByteArray()
    }

    override suspend fun export(userId: String, id: String, target: OutputStream) = withContext(io) {
        requireAccount(userId)
        readBlob(userId, find(userId, id), target)
    }

    override suspend fun openContent(userId: String, id: String): VaultSeekableContent = withContext(io) {
        requireAccount(userId)
        val stored = find(userId, id)
        val cipher = session.cipher(userId)
        val file = store.blobFile(userId, stored.blobId)
        if (!file.exists()) error("O conteúdo deste item não foi encontrado")
        val raw = RandomAccessFile(file, "r")
        try {
            val plain = cipher.seekableDecrypting(raw.channel, associatedData(userId, "blob", stored.blobId))
            SeekableBlob(raw, plain, plain.size())
        } catch (e: Throwable) {
            raw.close()
            throw if (e is IOException || e is GeneralSecurityException) {
                IllegalStateException("O conteúdo deste item está corrompido ou foi alterado", e)
            } else {
                e
            }
        }
    }

    private class SeekableBlob(
        private val raw: RandomAccessFile,
        private val plain: SeekableByteChannel,
        override val size: Long,
    ) : VaultSeekableContent {
        @Synchronized
        override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            if (length <= 0) return 0
            if (position >= size) return -1
            plain.position(position)
            val target = ByteBuffer.wrap(buffer, offset, length)
            repeat(MAX_EMPTY_READS) {
                val read = plain.read(target)
                if (read != 0) return read
            }
            throw IOException("Leitura do conteúdo interrompida")
        }

        @Synchronized
        override fun close() {
            runCatching { plain.close() }
            raw.close()
        }
    }

    override suspend fun decryptToTemp(userId: String, id: String): File = withContext(io) {
        requireAccount(userId)
        val stored = find(userId, id)
        check(stored.entry.size <= store.tempUsableSpace()) { NO_SPACE }
        val file = store.newTempFile("pdf")
        try {
            file.outputStream().use { readBlob(userId, stored, it) }
            file
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    override fun clearTemp() = store.clearTemp()

    override suspend fun rename(userId: String, id: String, name: String): VaultEntry = withContext(io) {
        requireAccount(userId)
        val clean = VaultEntry.cleanName(name)
        check(clean.isNotBlank()) { "Informe o nome" }
        var renamed: VaultEntry? = null
        mutateIndex(userId) { entries ->
            val current = entries.firstOrNull { it.entry.id == id } ?: error(NOT_FOUND)
            val entry = current.entry.copy(name = clean, updatedAt = now())
            renamed = entry
            entries.map { if (it.entry.id == id) current.copy(entry = entry) else it }
        }
        checkNotNull(renamed)
    }

    override suspend fun delete(userId: String, id: String) = withContext(io) {
        requireAccount(userId)
        var blobId: String? = null
        mutateIndex(userId) { entries ->
            blobId = entries.firstOrNull { it.entry.id == id }?.blobId
            entries.filterNot { it.entry.id == id }
        }
        blobId?.let { runCatching { store.blobFile(userId, it).delete() } }
        Unit
    }

    override fun setExternalFlowActive(active: Boolean) {
        session.externalFlowActive = active
    }

    private fun find(userId: String, id: String): VaultStoredEntry =
        readIndex(userId).firstOrNull { it.entry.id == id } ?: error(NOT_FOUND)

    private fun associatedData(userId: String, kind: String, id: String = ""): ByteArray =
        "vault:v1:$userId:$kind:$id".toByteArray(Charsets.UTF_8)

    private fun readIndex(userId: String): List<VaultStoredEntry> {
        val cipher = session.cipher(userId)
        val file = store.indexFile(userId)
        // Um cofre criado sempre tem índice; se ele sumiu, não se presume que o cofre está vazio.
        if (!file.exists()) throw IllegalStateException(INDEX_UNREADABLE)
        return try {
            file.inputStream().use { raw ->
                cipher.decrypting(raw, associatedData(userId, "index")).use { VaultIndexCodec.decode(it.readBytes()) }
            }
        } catch (e: IOException) {
            throw IllegalStateException(INDEX_UNREADABLE, e)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException(INDEX_UNREADABLE, e)
        }
    }

    private fun writeIndex(userId: String, entries: List<VaultStoredEntry>) {
        val cipher = session.cipher(userId)
        store.writeAtomic(store.indexFile(userId)) { raw ->
            cipher.encrypting(raw, associatedData(userId, "index")).use { it.write(VaultIndexCodec.encode(entries)) }
        }
    }

    private suspend fun mutateIndex(userId: String, change: (List<VaultStoredEntry>) -> List<VaultStoredEntry>) {
        indexMutex.withLock {
            requireAccount(userId)
            writeIndex(userId, change(readIndex(userId)))
        }
    }

    /** Registra no índice um blob recém-gravado; se o registro falhar, o blob é removido. */
    private suspend fun commit(
        userId: String,
        blobId: String,
        change: (List<VaultStoredEntry>) -> List<VaultStoredEntry>,
    ) {
        try {
            mutateIndex(userId) { entries ->
                check(store.blobFile(userId, blobId).exists()) { "A gravação foi interrompida. Tente novamente." }
                change(entries)
            }
        } catch (e: Throwable) {
            store.blobFile(userId, blobId).delete()
            throw e
        } finally {
            pendingBlobs -= blobId
        }
    }

    private suspend fun writeBlob(userId: String, blobId: String, write: suspend (OutputStream) -> Long): Long {
        val cipher = session.cipher(userId)
        val file = store.blobFile(userId, blobId)
        pendingBlobs += blobId
        return try {
            // Sincronizado antes de entrar no índice: o índice nunca aponta para conteúdo incompleto.
            store.writeSynced(file) { raw ->
                cipher.encrypting(raw, associatedData(userId, "blob", blobId)).use { write(it) }
            }
        } catch (e: Throwable) {
            pendingBlobs -= blobId
            file.delete()
            throw if (e is IOException && e.message.orEmpty().contains("ENOSPC")) IllegalStateException(NO_SPACE, e) else e
        }
    }

    private suspend fun readBlob(userId: String, stored: VaultStoredEntry, target: OutputStream) {
        val cipher = session.cipher(userId)
        val file = store.blobFile(userId, stored.blobId)
        if (!file.exists()) error("O conteúdo deste item não foi encontrado")
        file.inputStream().use { raw ->
            var source: InputStream? = null
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                coroutineContext.ensureActive()
                // Só a leitura cifrada é tratada como adulteração; falhas ao gravar o destino seguem como estão.
                val read = try {
                    val stream = source
                        ?: cipher.decrypting(raw, associatedData(userId, "blob", stored.blobId)).also { source = it }
                    stream.read(buffer)
                } catch (e: IOException) {
                    throw IllegalStateException("O conteúdo deste item está corrompido ou foi alterado", e)
                }
                if (read < 0) break
                target.write(buffer, 0, read)
            }
        }
    }

    private suspend fun copy(source: InputStream, target: OutputStream, onProgress: (Long) -> Unit): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            val read = source.read(buffer)
            if (read < 0) break
            target.write(buffer, 0, read)
            total += read
            onProgress(total)
        }
        return total
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val MAX_EMPTY_READS = 100
        const val MAX_MIME_LENGTH = 255
        const val NOT_FOUND = "Item não encontrado"
        const val NO_SPACE = "Espaço insuficiente no aparelho"
        const val INDEX_UNREADABLE = "Não foi possível ler o índice do cofre"
    }
}
