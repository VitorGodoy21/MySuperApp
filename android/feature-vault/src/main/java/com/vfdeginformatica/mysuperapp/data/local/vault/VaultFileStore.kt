package com.vfdeginformatica.mysuperapp.data.local.vault

import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.normalizeVaultFolders
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Item do índice com o blob que guarda seu conteúdo (notas trocam de blob a cada edição). */
data class VaultStoredEntry(val entry: VaultEntry, val blobId: String)

/** Conteúdo do índice do cofre (e do manifesto do backup): itens e as pastas que os organizam. */
data class VaultIndex(val entries: List<VaultStoredEntry> = emptyList(), val folders: List<VaultFolder> = emptyList()) {
    /** Pastas sem ciclos nem pais inexistentes; itens de pasta desconhecida vão para a raiz. */
    fun normalized(): VaultIndex {
        val clean = normalizeVaultFolders(folders)
        val ids = clean.mapTo(HashSet()) { it.id }
        return VaultIndex(
            entries.map { stored ->
                val folderId = stored.entry.folderId
                if (folderId != null && folderId !in ids) stored.copy(entry = stored.entry.copy(folderId = null)) else stored
            },
            clean,
        )
    }
}

/**
 * Arquivos do cofre de cada conta em `<root>/<uid>/`: `key.bin` (chave mestra embrulhada),
 * `index.enc` (índice cifrado) e `blobs/<id>.bin` (conteúdo cifrado). [root] deve ficar fora do
 * backup do sistema e [tempRoot] na área privada de cache.
 */
class VaultFileStore(private val root: File, private val tempRoot: File) {

    private fun dir(userId: String): File {
        require(SAFE_ID.matches(userId)) { "Conta inválida" }
        return File(root, userId)
    }

    fun keyFile(userId: String) = File(dir(userId), "key.bin")
    fun indexFile(userId: String) = File(dir(userId), "index.enc")
    fun passwordsFile(userId: String) = File(dir(userId), "passwords.enc")
    fun syncFile(userId: String) = File(dir(userId), "sync.enc")
    private fun blobsDir(userId: String) = File(dir(userId), "blobs")

    fun blobFile(userId: String, blobId: String): File {
        require(SAFE_ID.matches(blobId)) { "Item inválido" }
        return File(blobsDir(userId), "$blobId.bin")
    }

    fun prepare(userId: String) {
        check(blobsDir(userId).let { it.isDirectory || it.mkdirs() }) { "Não foi possível criar a pasta do cofre" }
    }

    fun usableSpace(userId: String): Long = dir(userId).usableSpace

    fun blobIds(userId: String): Set<String> =
        blobsDir(userId).listFiles().orEmpty().map { it.name.removeSuffix(".bin") }.toSet()

    fun deleteAll(userId: String) {
        dir(userId).deleteRecursively()
    }

    /** Grava [target] e só retorna depois de o conteúdo estar sincronizado no armazenamento. */
    inline fun <T> writeSynced(target: File, write: (OutputStream) -> T): T =
        FileOutputStream(target).use { file ->
            val result = write(KeepOpenOutputStream(file))
            file.fd.sync()
            result
        }

    /** Grava em arquivo temporário e substitui o destino só depois de concluir. */
    fun writeAtomic(target: File, write: (OutputStream) -> Unit) {
        val temp = File(target.parentFile, target.name + ".tmp")
        try {
            writeSynced(temp, write)
            try {
                Files.move(
                    temp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temp.delete()
        }
    }

    fun newTempFile(extension: String): File {
        check(tempRoot.isDirectory || tempRoot.mkdirs()) { "Não foi possível preparar a visualização" }
        return File(tempRoot, java.util.UUID.randomUUID().toString() + "." + extension)
    }

    fun tempUsableSpace(): Long = (tempRoot.takeIf { it.isDirectory } ?: tempRoot.parentFile ?: tempRoot).usableSpace

    fun clearTemp() {
        tempRoot.deleteRecursively()
    }

    /** Fechar a cifra finaliza o conteúdo sem fechar o arquivo, que ainda precisa ser sincronizado. */
    @PublishedApi
    internal class KeepOpenOutputStream(target: OutputStream) : FilterOutputStream(target) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = flush()
    }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9_-]{1,128}")
    }
}

/**
 * Serialização binária do índice do cofre (o resultado é sempre cifrado antes de ir para o disco).
 * Formato fixo, sem reflexão, para que a ofuscação do build não mude o que foi gravado.
 * O formato 2 acrescenta as pastas; sem pastas grava-se o formato 1, que versões anteriores leem.
 */
object VaultIndexCodec {
    private const val VERSION_FLAT = 1
    private const val VERSION_FOLDERS = 2
    private const val MAX_ENTRIES = 100_000
    private const val MAX_FOLDERS = 10_000

    fun encode(index: VaultIndex): ByteArray {
        val withFolders = index.folders.isNotEmpty() || index.entries.any { it.entry.folderId != null }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(if (withFolders) VERSION_FOLDERS else VERSION_FLAT)
            out.writeInt(index.entries.size)
            index.entries.forEach { stored ->
                val entry = stored.entry
                out.writeUTF(entry.id)
                out.writeUTF(stored.blobId)
                out.writeUTF(entry.type.name)
                out.writeUTF(entry.name)
                out.writeUTF(entry.mimeType)
                out.writeLong(entry.size)
                out.writeLong(entry.createdAt)
                out.writeLong(entry.updatedAt)
                if (withFolders) out.writeUTF(entry.folderId.orEmpty())
            }
            if (withFolders) {
                out.writeInt(index.folders.size)
                index.folders.forEach { folder ->
                    out.writeUTF(folder.id)
                    out.writeUTF(folder.name)
                    out.writeUTF(folder.parentId.orEmpty())
                    out.writeLong(folder.createdAt)
                    out.writeLong(folder.updatedAt)
                }
            }
        }
        return bytes.toByteArray()
    }

    /** Qualquer registro inválido invalida a leitura inteira: nunca devolve um índice parcial. */
    fun decode(bytes: ByteArray): VaultIndex = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        val version = input.readInt()
        check(version == VERSION_FLAT || version == VERSION_FOLDERS) { "Este cofre foi criado por uma versão mais nova do app" }
        val withFolders = version == VERSION_FOLDERS
        val count = input.readInt()
        check(count in 0..MAX_ENTRIES) { "Índice do cofre inválido" }
        val entries = List(count) {
            val id = input.readUTF()
            val blobId = input.readUTF()
            val type = VaultEntryType.valueOf(input.readUTF())
            VaultStoredEntry(
                VaultEntry(
                    id = id,
                    type = type,
                    name = input.readUTF(),
                    mimeType = input.readUTF(),
                    size = input.readLong(),
                    createdAt = input.readLong(),
                    updatedAt = input.readLong(),
                    folderId = if (withFolders) input.readUTF().ifEmpty { null } else null,
                ),
                blobId,
            )
        }
        if (!withFolders) return@use VaultIndex(entries)
        val folderCount = input.readInt()
        check(folderCount in 0..MAX_FOLDERS) { "Índice do cofre inválido" }
        val folders = List(folderCount) {
            VaultFolder(
                id = input.readUTF(),
                name = input.readUTF(),
                parentId = input.readUTF().ifEmpty { null },
                createdAt = input.readLong(),
                updatedAt = input.readLong(),
            )
        }
        VaultIndex(entries, folders).normalized()
    }
}
