package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import java.io.File

enum class VaultBackupState {
    /** Só neste aparelho. */
    LOCAL_ONLY,

    /** Neste aparelho e na nuvem, iguais. */
    BACKED_UP,

    /** Na nuvem há uma versão anterior (nota editada, item renomeado ou movido de pasta depois do envio). */
    OUTDATED,

    /** Outro aparelho enviou uma versão mais nova; este aparelho pode baixá-la. */
    CLOUD_NEWER,

    /** Só na nuvem; pode ser baixado para este aparelho. */
    CLOUD_ONLY,
}

data class VaultBackupItem(val entry: VaultEntry, val state: VaultBackupState)

/**
 * [folders] reúne as pastas deste aparelho e as que só existem na nuvem; os itens só da nuvem
 * apontam para a pasta em que estão lá.
 */
data class VaultBackupListing(val items: List<VaultBackupItem>, val folders: List<VaultFolder>)

/**
 * Backup sob demanda de arquivos e notas: só o que o usuário escolhe vai para a nuvem, cifrado com
 * a mesma chave de recuperação das senhas. Exige o cofre aberto, o backup ativado e conexão.
 */
interface VaultFileBackupRepository {
    /** Itens deste aparelho e da nuvem, com o estado de cada um. Consulta o servidor. */
    suspend fun items(userId: String): VaultBackupListing

    /** Envia o item (ou atualiza a versão da nuvem). */
    suspend fun backUp(userId: String, id: String, onProgress: (Long, Long) -> Unit = { _, _ -> })

    /** Tira o item da nuvem; a cópia deste aparelho, se existir, é mantida. */
    suspend fun removeFromBackup(userId: String, id: String)

    /** Baixa um item da nuvem para este aparelho. */
    suspend fun restore(userId: String, id: String, onProgress: (Long, Long) -> Unit = { _, _ -> })

    /**
     * Apaga da nuvem a lista e o conteúdo de todos os itens. Não precisa da chave de recuperação.
     * @return `false` quando a lista foi apagada mas sobrou conteúdo cifrado no armazenamento.
     */
    suspend fun deleteAll(userId: String): Boolean
}

/** Conteúdo cifrado dos itens no armazenamento de arquivos do servidor. */
interface VaultBackupRemote {
    suspend fun upload(userId: String, contentId: String, source: File, onProgress: (Long, Long) -> Unit)
    suspend fun download(userId: String, contentId: String, target: File, onProgress: (Long, Long) -> Unit)

    /** Não falha quando o objeto já não existe. */
    suspend fun delete(userId: String, contentId: String)
    suspend fun deleteAll(userId: String)
}
