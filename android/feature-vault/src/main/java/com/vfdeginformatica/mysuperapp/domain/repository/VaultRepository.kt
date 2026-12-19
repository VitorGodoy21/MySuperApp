package com.vfdeginformatica.mysuperapp.domain.repository

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** O cofre está bloqueado (ou pertence a outra conta); a tela deve voltar ao desbloqueio. */
class VaultLockedException : IllegalStateException("O cofre está bloqueado")

/** A chave do Keystore ainda não foi liberada pela autenticação do aparelho. */
class VaultAuthRequiredException(cause: Throwable? = null) :
    IllegalStateException("Confirme o PIN, padrão ou senha do aparelho para abrir o cofre", cause)

/** A chave do Keystore não existe mais; o conteúdo do cofre é irrecuperável. */
class VaultKeyInvalidatedException(cause: Throwable? = null) :
    IllegalStateException("A chave do cofre foi invalidada pelo aparelho", cause)

interface VaultRepository {
    fun observeUserId(): Flow<String?>
    fun currentUserId(): String?

    /** uid do cofre aberto nesta sessão, ou `null` quando bloqueado. */
    val unlockedUserId: StateFlow<String?>

    suspend fun status(userId: String?): VaultStatus

    /** Exigem autenticação recente do aparelho ([VaultAuthenticator]). */
    suspend fun create(userId: String)
    suspend fun unlock(userId: String)

    fun lock()
    suspend fun wipe(userId: String)

    suspend fun list(userId: String): List<VaultEntry>
    suspend fun get(userId: String, id: String): VaultEntry
    suspend fun importFile(
        userId: String,
        info: VaultDocumentInfo,
        source: InputStream,
        folderId: String? = null,
        onProgress: (Long) -> Unit = {},
    ): VaultEntry

    /** [folderId] só vale para uma nota nova; a edição mantém a nota onde ela está. */
    suspend fun saveNote(userId: String, id: String?, title: String, text: String, folderId: String? = null): VaultEntry
    suspend fun readBytes(userId: String, id: String, maxBytes: Long): ByteArray
    suspend fun export(userId: String, id: String, target: OutputStream)

    /**
     * Abre o conteúdo decifrado para leitura em qualquer posição (player de vídeo), sem cópia em
     * claro. Quem chama deve fechar; a leitura continua possível até lá, mesmo se o cofre bloquear.
     */
    suspend fun openContent(userId: String, id: String): VaultSeekableContent

    /** Cópia em claro na área privada de cache, só para o visualizador de PDF. */
    suspend fun decryptToTemp(userId: String, id: String): File
    fun clearTemp()

    /** id do item → identificador do conteúdo atual (muda a cada edição de uma nota). */
    suspend fun contentIds(userId: String): Map<String, String>

    /**
     * Recria no cofre um item vindo do backup, com o mesmo id e identificador de conteúdo.
     * [folders] é o caminho do item na nuvem (da raiz até a pasta dele), recriado se faltar.
     */
    suspend fun restoreEntry(
        userId: String,
        entry: VaultEntry,
        contentId: String,
        source: InputStream,
        folders: List<VaultFolder> = emptyList(),
    ): VaultEntry

    /** Aplica nome, pasta e data de um item do backup cujo conteúdo este aparelho já tem. */
    suspend fun adoptEntry(userId: String, entry: VaultEntry, folders: List<VaultFolder>): VaultEntry

    /**
     * Atualiza as pastas que já existem aqui com a versão mais recente vinda do backup e cria as
     * de [create] que faltarem.
     */
    suspend fun adoptFolders(userId: String, folders: List<VaultFolder>, create: Set<String> = emptySet())

    suspend fun rename(userId: String, id: String, name: String): VaultEntry
    suspend fun delete(userId: String, id: String)

    suspend fun folders(userId: String): List<VaultFolder>
    suspend fun createFolder(userId: String, parentId: String?, name: String): VaultFolder
    suspend fun renameFolder(userId: String, id: String, name: String): VaultFolder
    suspend fun moveFolder(userId: String, id: String, parentId: String?)

    /**
     * Sem [deleteItems], itens e subpastas sobem para a pasta de cima. Com [deleteItems], tudo o que
     * está dentro é apagado deste aparelho (o que foi para o backup continua na nuvem).
     */
    suspend fun deleteFolder(userId: String, id: String, deleteItems: Boolean)
    suspend fun moveEntry(userId: String, id: String, folderId: String?): VaultEntry

    /** Mantém o cofre aberto enquanto um seletor do sistema aberto por ele está em uso. */
    fun setExternalFlowActive(active: Boolean)
}

/** Conteúdo decifrado sob demanda. As leituras são bloqueantes e podem vir de qualquer thread. */
interface VaultSeekableContent : Closeable {
    val size: Long

    /** @return bytes lidos, ou -1 no fim do conteúdo. Falha com [java.io.IOException] se o conteúdo foi alterado. */
    fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
}

interface VaultAuthenticator {
    suspend fun authenticate(activity: FragmentActivity?): VaultAuthResult
}

/** Acesso aos documentos escolhidos nos seletores do sistema (SAF). */
interface VaultDocuments {
    suspend fun describe(uri: String): VaultDocumentInfo
    suspend fun openInput(uri: String): InputStream
    suspend fun openOutput(uri: String): OutputStream
}
