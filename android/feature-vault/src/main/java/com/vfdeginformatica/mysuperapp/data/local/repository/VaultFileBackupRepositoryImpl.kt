package com.vfdeginformatica.mysuperapp.data.local.repository

import com.vfdeginformatica.mysuperapp.data.local.vault.VaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndex
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndexCodec
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultStoredEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.domain.model.normalizeVaultFolders
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupItem
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupListing
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupRemote
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState
import com.vfdeginformatica.mysuperapp.domain.repository.VaultFileBackupRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultPasswordRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRemoteSnapshot
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * O conteúdo de cada item escolhido é decifrado do cofre e cifrado de novo com a chave de
 * recuperação antes de sair do aparelho; a lista do que está na nuvem é um documento cifrado
 * com a mesma chave. Uma operação de nuvem por vez.
 *
 * As pastas vão dentro dessa lista cifrada: no servidor o conteúdo continua sem diretórios, então
 * mover ou renomear nunca reenvia nada e os nomes das pastas não ficam visíveis.
 */
class VaultFileBackupRepositoryImpl(
    private val vault: VaultRepository,
    private val passwords: VaultPasswordRepository,
    private val store: VaultFileStore,
    private val ciphers: VaultCipherFactory,
    private val sync: VaultSyncRemote,
    private val remote: VaultBackupRemote,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : VaultFileBackupRepository {

    private val mutex = Mutex()

    private class Manifest(val snapshot: VaultRemoteSnapshot?, val index: VaultIndex) {
        val entries: List<VaultStoredEntry> get() = index.entries
    }

    override suspend fun items(userId: String): VaultBackupListing = withContext(io) {
        val key = passwords.recoveryKey(userId)
        val manifest = readManifest(userId, key).index
        val cloud = manifest.entries.associateBy { it.entry.id }
        val cloudFolders = manifest.folders.associateBy { it.id }
        val local = vault.list(userId)
        val localFolders = vault.folders(userId)
        val tree = VaultTree(localFolders)
        val contentIds = vault.contentIds(userId)
        val localItems = local.map { entry ->
            val stored = cloud[entry.id]
            // Uma pasta do caminho criada, renomeada ou movida aqui depois do envio ainda não está na nuvem.
            fun pathIsCurrent() = tree.path(entry.folderId).none { folder ->
                cloudFolders[folder.id].let { it == null || folder.updatedAt > it.updatedAt }
            }
            VaultBackupItem(
                entry,
                when {
                    stored == null -> VaultBackupState.LOCAL_ONLY
                    stored.blobId == contentIds[entry.id] && stored.entry.name == entry.name &&
                        stored.entry.folderId == entry.folderId && pathIsCurrent() -> VaultBackupState.BACKED_UP
                    stored.entry.updatedAt > entry.updatedAt -> VaultBackupState.CLOUD_NEWER
                    else -> VaultBackupState.OUTDATED
                },
            )
        }
        val localIds = local.map { it.id }.toSet()
        val localFolderIds = localFolders.mapTo(HashSet()) { it.id }
        VaultBackupListing(
            localItems + cloud.values.filterNot { it.entry.id in localIds }
                .map { VaultBackupItem(it.entry, VaultBackupState.CLOUD_ONLY) },
            normalizeVaultFolders(localFolders + manifest.folders.filterNot { it.id in localFolderIds }),
        )
    }

    override suspend fun backUp(userId: String, id: String, onProgress: (Long, Long) -> Unit) = withContext(io) {
        mutex.withLock {
            val key = passwords.recoveryKey(userId)
            val entry = vault.get(userId, id)
            val contentId = vault.contentIds(userId)[id] ?: error(NOT_FOUND)
            val path = VaultTree(vault.folders(userId)).path(entry.folderId)
            check(entry.size <= MAX_ITEM_BYTES) { "Este item é grande demais para o backup (limite de 500 MB)" }
            // Garante que o backup desta conta existe e ainda abre com a chave deste aparelho antes de
            // qualquer envio; também faz a falta de conexão aparecer logo.
            passwords.sync(userId)
            var uploaded = false
            repeat(MAX_ATTEMPTS) {
                // A decisão de enviar ou não vale só para a revisão da lista em que ela é gravada.
                val manifest = readManifest(userId, key)
                val previous = manifest.entries.firstOrNull { it.entry.id == id }
                check(previous == null || previous.entry.updatedAt <= entry.updatedAt) {
                    "A nuvem tem uma versão mais nova deste item, enviada por outro aparelho. " +
                        "Baixe-a ou remova-a da nuvem antes de enviar a deste aparelho."
                }
                if (previous?.blobId != contentId && !uploaded) {
                    check(entry.size <= store.tempUsableSpace()) { "Espaço insuficiente no aparelho para preparar o envio" }
                    val temp = store.newTempFile("bak")
                    try {
                        temp.outputStream().use { raw ->
                            ciphers.create(key).encrypting(raw, itemData(userId, contentId)).use { vault.export(userId, id, it) }
                        }
                        remote.upload(userId, contentId, temp, onProgress)
                        uploaded = true
                    } finally {
                        temp.delete()
                    }
                }
                // Das pastas do caminho, vale a alterada por último; as demais ficam como estão na nuvem.
                val folders = LinkedHashMap(manifest.index.folders.associateBy { it.id })
                path.forEach { folder ->
                    val stored = folders[folder.id]
                    if (stored == null || folder.updatedAt > stored.updatedAt) folders[folder.id] = folder
                }
                val next = VaultIndex(
                    manifest.entries.filterNot { it.entry.id == id } + VaultStoredEntry(entry, contentId),
                    folders.values.toList(),
                ).withoutUnusedFolders()
                if (writeManifest(userId, key, manifest, next)) {
                    // A versão anterior do conteúdo só sai da nuvem depois que a lista aponta para a nova.
                    val replaced = previous?.blobId
                    if (replaced != null && replaced != contentId) runCatching { remote.delete(userId, replaced) }
                    // Pastas renomeadas ou movidas em outro aparelho passam a valer aqui também. O caminho
                    // do item na nuvem é recriado se preciso: sem isso ele nunca voltaria a "na nuvem".
                    val cloudPath = VaultTree(next.folders).path(entry.folderId).mapTo(HashSet()) { it.id }
                    runCatching { vault.adoptFolders(userId, next.folders, cloudPath) }
                    return@withContext
                }
            }
            error(BUSY)
        }
    }

    override suspend fun removeFromBackup(userId: String, id: String) = withContext(io) {
        mutex.withLock {
            val key = passwords.recoveryKey(userId)
            val stored = readManifest(userId, key).entries.firstOrNull { it.entry.id == id } ?: return@withLock
            // Conteúdo antes da lista: se a segunda etapa falhar, o item continua listado e dá para repetir.
            remote.delete(userId, stored.blobId)
            updateManifest(userId, key) { index ->
                index.copy(entries = index.entries.filterNot { it.entry.id == id }).withoutUnusedFolders()
            }
            Unit
        }
    }

    override suspend fun restore(userId: String, id: String, onProgress: (Long, Long) -> Unit) = withContext(io) {
        mutex.withLock {
            val key = passwords.recoveryKey(userId)
            val manifest = readManifest(userId, key).index
            val stored = manifest.entries.firstOrNull { it.entry.id == id }
                ?: error("Este item não está mais no backup")
            val path = VaultTree(manifest.folders).path(stored.entry.folderId)
            if (vault.contentIds(userId)[id] == stored.blobId) {
                // O conteúdo é o mesmo: só o nome ou a pasta mudaram em outro aparelho.
                vault.adoptEntry(userId, stored.entry, path)
                return@withLock
            }
            check(stored.entry.size <= store.tempUsableSpace()) { "Espaço insuficiente no aparelho" }
            val temp = store.newTempFile("bak")
            try {
                remote.download(userId, stored.blobId, temp, onProgress)
                temp.inputStream().use { raw ->
                    ciphers.create(key).decrypting(raw, itemData(userId, stored.blobId)).use { plain ->
                        try {
                            vault.restoreEntry(userId, stored.entry, stored.blobId, plain, path)
                        } catch (e: IOException) {
                            throw IllegalStateException("O conteúdo deste item no backup está corrompido ou foi alterado", e)
                        }
                    }
                }
            } finally {
                temp.delete()
            }
            Unit
        }
    }

    override suspend fun deleteAll(userId: String): Boolean = withContext(io) {
        mutex.withLock {
            sync.delete(userId, VaultSyncRemote.FILES)
            // Sem a lista, o que sobrar no armazenamento é só conteúdo cifrado que ninguém referencia.
            runCatching { remote.deleteAll(userId) }.isSuccess
        }
    }

    private fun listData(userId: String) = "vaultsync:v1:$userId:files".toByteArray(Charsets.UTF_8)
    private fun itemData(userId: String, contentId: String) = "vaultsync:v1:$userId:file:$contentId".toByteArray(Charsets.UTF_8)

    private suspend fun readManifest(userId: String, key: ByteArray): Manifest {
        val snapshot = sync.read(userId, VaultSyncRemote.FILES) ?: return Manifest(null, VaultIndex())
        val plain = try {
            ciphers.create(key).decrypting(ByteArrayInputStream(snapshot.ciphertext), listData(userId)).use { it.readBytes() }
        } catch (e: IOException) {
            throw IllegalStateException(
                "O backup de arquivos desta conta não abre com a chave deste aparelho. Conecte de novo com a chave atual.",
                e,
            )
        }
        return try {
            Manifest(snapshot, VaultIndexCodec.decode(plain))
        } catch (e: IOException) {
            throw IllegalStateException(INVALID_LIST, e)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException(INVALID_LIST, e)
        }
    }

    /** Aplica [change] sobre a lista mais recente do servidor. @return a lista anterior à alteração. */
    private suspend fun updateManifest(
        userId: String,
        key: ByteArray,
        change: (VaultIndex) -> VaultIndex,
    ): List<VaultStoredEntry> {
        repeat(MAX_ATTEMPTS) {
            val manifest = readManifest(userId, key)
            if (writeManifest(userId, key, manifest, change(manifest.index))) return manifest.entries
        }
        error(BUSY)
    }

    /** Na nuvem só ficam as pastas que levam a algum item enviado. */
    private fun VaultIndex.withoutUnusedFolders(): VaultIndex {
        val clean = normalized()
        val tree = VaultTree(clean.folders)
        val used = clean.entries.flatMapTo(HashSet()) { stored -> tree.path(stored.entry.folderId).map { it.id } }
        return VaultIndex(clean.entries, clean.folders.filter { it.id in used })
    }

    /** Grava [entries] como a revisão seguinte a [base]. @return `false` se outro aparelho gravou antes. */
    private suspend fun writeManifest(userId: String, key: ByteArray, base: Manifest, index: VaultIndex): Boolean {
        val bytes = ByteArrayOutputStream()
        ciphers.create(key).encrypting(bytes, listData(userId)).use {
            it.write(
                VaultIndexCodec.encode(
                    VaultIndex(index.entries.sortedBy { stored -> stored.entry.id }, index.folders.sortedBy { folder -> folder.id }),
                ),
            )
        }
        check(bytes.size() <= MAX_LIST_BYTES) { "Há itens demais no backup. Remova alguns para enviar outros." }
        return sync.write(userId, VaultSyncRemote.FILES, base.snapshot?.revision ?: 0, bytes.toByteArray())
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val MAX_LIST_BYTES = 900_000
        const val MAX_ITEM_BYTES = 500L * 1024 * 1024
        const val NOT_FOUND = "Item não encontrado"
        const val BUSY = "Outro aparelho está alterando o backup. Tente novamente em instantes."
        const val INVALID_LIST = "A lista do backup de arquivos está em um formato inválido"
    }
}
