package com.vfdeginformatica.mysuperapp.data.local.repository

import com.vfdeginformatica.mysuperapp.data.local.vault.TinkVaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndex
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndexCodec
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultKeyWrapper
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultSession
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultStoredEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.domain.model.adoptVaultFolders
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

    /**
     * Data de uma alteração feita aqui: sempre posterior à anterior, mesmo quando o item veio de
     * um aparelho com o relógio adiantado. Sem isso a alteração mais recente perderia para a antiga.
     */
    private fun after(previous: Long): Long = maxOf(now(), previous + 1)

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
                writeTree(userId, VaultIndex())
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
        folderId: String?,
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
        var saved = entry
        commit(userId, blobId) { index ->
            // A pasta pode ter sido apagada enquanto o arquivo era copiado.
            saved = entry.copy(folderId = folderId?.takeIf { target -> index.folders.any { it.id == target } })
            index.copy(entries = index.entries + VaultStoredEntry(saved, blobId))
        }
        saved
    }

    override suspend fun saveNote(userId: String, id: String?, title: String, text: String, folderId: String?): VaultEntry =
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
            commit(userId, blobId) { index ->
                val entries = index.entries
                val next = if (id == null) {
                    val entry = VaultEntry(
                        UUID.randomUUID().toString(), VaultEntryType.NOTE, name, "text/plain",
                        bytes.size.toLong(), time, time,
                        folderId?.takeIf { target -> index.folders.any { it.id == target } },
                    )
                    saved = entry
                    entries + VaultStoredEntry(entry, blobId)
                } else {
                    val current = entries.firstOrNull { it.entry.id == id && it.entry.type == VaultEntryType.NOTE }
                        ?: error("Nota não encontrada")
                    val entry = current.entry.copy(name = name, size = bytes.size.toLong(), updatedAt = after(current.entry.updatedAt))
                    saved = entry
                    replacedBlob = current.blobId
                    entries.map { if (it.entry.id == id) VaultStoredEntry(entry, blobId) else it }
                }
                index.copy(entries = next)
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
        folders: List<VaultFolder>,
    ): VaultEntry = withContext(io) {
        requireAccount(userId)
        // Gravar por cima do conteúdo que o índice já usa o destruiria se a restauração falhasse.
        check(readIndex(userId).none { it.blobId == contentId }) { "Este item já está neste aparelho" }
        val size = writeBlob(userId, contentId) { target -> copy(source, target) {} }
        var restored = entry.copy(name = VaultEntry.cleanName(entry.name).ifBlank { "Arquivo" }, size = size)
        var replacedBlob: String? = null
        commit(userId, contentId) { index ->
            val tree = adoptVaultFolders(index.folders, folders, folders.mapTo(HashSet()) { it.id })
            restored = restored.copy(folderId = entry.folderId?.takeIf { target -> tree.any { it.id == target } })
            replacedBlob = index.entries.firstOrNull { it.entry.id == entry.id }?.blobId?.takeIf { it != contentId }
            VaultIndex(index.entries.filterNot { it.entry.id == entry.id } + VaultStoredEntry(restored, contentId), tree)
        }
        replacedBlob?.let { old -> runCatching { store.blobFile(userId, old).delete() } }
        restored
    }

    override suspend fun adoptEntry(userId: String, entry: VaultEntry, folders: List<VaultFolder>): VaultEntry =
        withContext(io) {
            requireAccount(userId)
            var adopted: VaultEntry? = null
            mutateTree(userId) { index ->
                val current = index.entries.firstOrNull { it.entry.id == entry.id } ?: error(NOT_FOUND)
                val tree = adoptVaultFolders(index.folders, folders, folders.mapTo(HashSet()) { it.id })
                val next = current.entry.copy(
                    name = VaultEntry.cleanName(entry.name).ifBlank { current.entry.name },
                    updatedAt = entry.updatedAt,
                    folderId = entry.folderId?.takeIf { target -> tree.any { it.id == target } },
                )
                adopted = next
                VaultIndex(index.entries.map { if (it.entry.id == entry.id) current.copy(entry = next) else it }, tree)
            }
            checkNotNull(adopted)
        }

    override suspend fun adoptFolders(userId: String, folders: List<VaultFolder>, create: Set<String>) = withContext(io) {
        requireAccount(userId)
        mutateTree(userId) { index ->
            val next = adoptVaultFolders(index.folders, folders, create)
            if (next == index.folders) index else index.copy(folders = next)
        }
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
            val entry = current.entry.copy(name = clean, updatedAt = after(current.entry.updatedAt))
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

    override suspend fun folders(userId: String): List<VaultFolder> = withContext(io) {
        requireAccount(userId)
        readTree(userId).folders
    }

    override suspend fun createFolder(userId: String, parentId: String?, name: String): VaultFolder = withContext(io) {
        requireAccount(userId)
        val clean = folderName(name)
        var created: VaultFolder? = null
        mutateTree(userId) { index ->
            val tree = VaultTree(index.folders)
            check(parentId == null || tree[parentId] != null) { FOLDER_NOT_FOUND }
            check(index.folders.size < VaultFolder.MAX_FOLDERS) { "Limite de ${VaultFolder.MAX_FOLDERS} pastas atingido" }
            check(tree.depth(parentId) < VaultFolder.MAX_DEPTH) { TOO_DEEP }
            check(!tree.hasSibling(parentId, clean)) { DUPLICATE_FOLDER }
            val time = now()
            val folder = VaultFolder(UUID.randomUUID().toString(), clean, parentId, time, time)
            created = folder
            index.copy(folders = index.folders + folder)
        }
        checkNotNull(created)
    }

    override suspend fun renameFolder(userId: String, id: String, name: String): VaultFolder = withContext(io) {
        requireAccount(userId)
        val clean = folderName(name)
        var renamed: VaultFolder? = null
        mutateTree(userId) { index ->
            val tree = VaultTree(index.folders)
            val current = tree[id] ?: error(FOLDER_NOT_FOUND)
            check(!tree.hasSibling(current.parentId, clean, id)) { DUPLICATE_FOLDER }
            val folder = current.copy(name = clean, updatedAt = after(current.updatedAt))
            renamed = folder
            index.copy(folders = index.folders.map { if (it.id == id) folder else it })
        }
        checkNotNull(renamed)
    }

    override suspend fun moveFolder(userId: String, id: String, parentId: String?) = withContext(io) {
        requireAccount(userId)
        mutateTree(userId) { index ->
            val tree = VaultTree(index.folders)
            val current = tree[id] ?: error(FOLDER_NOT_FOUND)
            if (current.parentId == parentId) return@mutateTree index
            check(parentId == null || tree[parentId] != null) { FOLDER_NOT_FOUND }
            check(parentId == null || parentId !in tree.subtree(id)) { "Uma pasta não pode ir para dentro dela mesma" }
            check(tree.depth(parentId) + tree.height(id) <= VaultFolder.MAX_DEPTH) { TOO_DEEP }
            check(!tree.hasSibling(parentId, current.name, id)) { DUPLICATE_FOLDER }
            val folder = current.copy(parentId = parentId, updatedAt = after(current.updatedAt))
            index.copy(folders = index.folders.map { if (it.id == id) folder else it })
        }
    }

    override suspend fun deleteFolder(userId: String, id: String, deleteItems: Boolean) = withContext(io) {
        requireAccount(userId)
        var removedBlobs = emptyList<String>()
        mutateTree(userId) { index ->
            val tree = VaultTree(index.folders)
            val folder = tree[id] ?: return@mutateTree index
            if (deleteItems) {
                val removed = tree.subtree(id)
                val (gone, kept) = index.entries.partition { it.entry.folderId in removed }
                removedBlobs = gone.map { it.blobId }
                VaultIndex(kept, index.folders.filterNot { it.id in removed })
            } else {
                var folders = index.folders.filterNot { it.id == id }
                tree.children(id).forEach { child ->
                    val name = VaultTree(folders).uniqueName(folder.parentId, child.name, child.id)
                    folders = folders.map {
                        if (it.id == child.id) it.copy(name = name, parentId = folder.parentId, updatedAt = after(it.updatedAt)) else it
                    }
                }
                VaultIndex(
                    index.entries.map { stored ->
                        if (stored.entry.folderId != id) stored
                        else stored.copy(
                            entry = stored.entry.copy(folderId = folder.parentId, updatedAt = after(stored.entry.updatedAt)),
                        )
                    },
                    folders,
                )
            }
        }
        removedBlobs.forEach { blob -> runCatching { store.blobFile(userId, blob).delete() } }
    }

    override suspend fun moveEntry(userId: String, id: String, folderId: String?): VaultEntry = withContext(io) {
        requireAccount(userId)
        var moved: VaultEntry? = null
        mutateTree(userId) { index ->
            val current = index.entries.firstOrNull { it.entry.id == id } ?: error(NOT_FOUND)
            check(folderId == null || index.folders.any { it.id == folderId }) { FOLDER_NOT_FOUND }
            if (current.entry.folderId == folderId) {
                moved = current.entry
                return@mutateTree index
            }
            // A data muda para o backup saber que a organização deste aparelho é a mais recente.
            val entry = current.entry.copy(folderId = folderId, updatedAt = after(current.entry.updatedAt))
            moved = entry
            index.copy(entries = index.entries.map { if (it.entry.id == id) current.copy(entry = entry) else it })
        }
        checkNotNull(moved)
    }

    private fun folderName(raw: String): String =
        VaultFolder.cleanName(raw).also { check(it.isNotBlank()) { "Informe o nome da pasta" } }

    override fun setExternalFlowActive(active: Boolean) {
        session.externalFlowActive = active
    }

    private fun find(userId: String, id: String): VaultStoredEntry =
        readIndex(userId).firstOrNull { it.entry.id == id } ?: error(NOT_FOUND)

    private fun associatedData(userId: String, kind: String, id: String = ""): ByteArray =
        "vault:v1:$userId:$kind:$id".toByteArray(Charsets.UTF_8)

    private fun readIndex(userId: String): List<VaultStoredEntry> = readTree(userId).entries

    private fun readTree(userId: String): VaultIndex {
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

    private fun writeTree(userId: String, index: VaultIndex) {
        val cipher = session.cipher(userId)
        store.writeAtomic(store.indexFile(userId)) { raw ->
            cipher.encrypting(raw, associatedData(userId, "index")).use { it.write(VaultIndexCodec.encode(index)) }
        }
    }

    private suspend fun mutateIndex(userId: String, change: (List<VaultStoredEntry>) -> List<VaultStoredEntry>) =
        mutateTree(userId) { it.copy(entries = change(it.entries)) }

    /** Devolver o mesmo índice recebido significa "nada a gravar". */
    private suspend fun mutateTree(userId: String, change: (VaultIndex) -> VaultIndex) {
        indexMutex.withLock {
            requireAccount(userId)
            val current = readTree(userId)
            val next = change(current)
            if (next !== current) writeTree(userId, next)
        }
    }

    /** Registra no índice um blob recém-gravado; se o registro falhar, o blob é removido. */
    private suspend fun commit(
        userId: String,
        blobId: String,
        change: (VaultIndex) -> VaultIndex,
    ) {
        try {
            mutateTree(userId) { index ->
                check(store.blobFile(userId, blobId).exists()) { "A gravação foi interrompida. Tente novamente." }
                change(index)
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
        const val FOLDER_NOT_FOUND = "Pasta não encontrada"
        const val DUPLICATE_FOLDER = "Já existe uma pasta com este nome aqui"
        const val TOO_DEEP = "As pastas podem ter no máximo ${VaultFolder.MAX_DEPTH} níveis"
        const val NO_SPACE = "Espaço insuficiente no aparelho"
        const val INDEX_UNREADABLE = "Não foi possível ler o índice do cofre"
    }
}
