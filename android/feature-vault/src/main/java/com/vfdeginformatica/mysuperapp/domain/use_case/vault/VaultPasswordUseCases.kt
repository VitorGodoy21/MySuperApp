package com.vfdeginformatica.mysuperapp.domain.use_case.vault

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthenticator
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState
import com.vfdeginformatica.mysuperapp.domain.repository.VaultFileBackupRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultPasswordRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import javax.inject.Inject

class GetVaultPasswordsUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String) = vaultFlow { repository.list(userId) }
}

class GetVaultPasswordUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String, id: String) = vaultFlow { repository.get(userId, id) }
}

class SaveVaultPasswordUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String, password: VaultPassword) = vaultFlow { repository.save(userId, password) }
}

class DeleteVaultPasswordUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String, id: String) = vaultFlow { repository.delete(userId, id) }
}

data class VaultSyncStatus(
    val isEnabled: Boolean,
    val hasPendingChanges: Boolean,
    /** `null` quando o servidor não pôde ser consultado. */
    val hasRemoteBackup: Boolean?,
    /** Senhas neste aparelho; todas entram no backup. */
    val passwordCount: Int = 0,
    /** Arquivos e notas neste aparelho. */
    val localItemCount: Int = 0,
    /** Arquivos e notas escolhidos que estão na nuvem; `null` quando não foi possível consultar. */
    val cloudItemCount: Int? = null,
)

class GetVaultSyncStatusUseCase @Inject constructor(
    private val repository: VaultPasswordRepository,
    private val vault: VaultRepository,
    private val files: VaultFileBackupRepository,
) {
    /**
     * [checkRemote] consulta o servidor: se a conta já tem backup (para ativar ou conectar) e
     * quantos arquivos e notas estão na nuvem.
     */
    operator fun invoke(userId: String, checkRemote: Boolean) = vaultFlow {
        val info = repository.syncInfo(userId)
        val remote = if (checkRemote && !info.isEnabled) {
            attempt { repository.hasRemoteBackup(userId) }
        } else {
            null
        }
        val cloudItems = if (checkRemote && info.isEnabled) {
            attempt { files.items(userId).items.count { it.state != VaultBackupState.LOCAL_ONLY } }
        } else {
            null
        }
        VaultSyncStatus(
            isEnabled = info.isEnabled,
            hasPendingChanges = info.hasPendingChanges,
            hasRemoteBackup = remote,
            passwordCount = repository.list(userId).size,
            localItemCount = vault.list(userId).size,
            cloudItemCount = cloudItems,
        )
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

class GetVaultBackupItemsUseCase @Inject constructor(private val files: VaultFileBackupRepository) {
    operator fun invoke(userId: String) = vaultFlow { files.items(userId) }
}

sealed interface VaultTransferState {
    data class Running(val bytes: Long, val total: Long) : VaultTransferState
    data object Finished : VaultTransferState
    data class Failed(val message: String) : VaultTransferState
}

/** Envia um item para a nuvem (`restore = false`) ou baixa um item da nuvem (`restore = true`). */
class TransferVaultBackupItemUseCase @Inject constructor(private val files: VaultFileBackupRepository) {
    operator fun invoke(userId: String, id: String, restore: Boolean): Flow<VaultTransferState> = channelFlow {
        send(VaultTransferState.Running(0, 0))
        try {
            val progress: (Long, Long) -> Unit = { bytes, total -> trySend(VaultTransferState.Running(bytes, total)) }
            if (restore) files.restore(userId, id, progress) else files.backUp(userId, id, progress)
            send(VaultTransferState.Finished)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            send(VaultTransferState.Failed(e.message ?: "Não foi possível concluir a operação"))
        }
    }.conflate()
}

data class VaultBatchProgress(val index: Int, val count: Int, val name: String, val bytes: Long = 0, val total: Long = 0)

sealed interface VaultBatchState {
    data class Running(val progress: VaultBatchProgress) : VaultBatchState
    data class Finished(val done: Int, val failed: List<String>, val lastError: String?) : VaultBatchState
}

/**
 * Envia (`restore = false`) ou baixa (`restore = true`) vários itens, um de cada vez. Uma falha não
 * interrompe os demais. É uma ação única: o que entrar na pasta depois não é enviado sozinho.
 */
class TransferVaultFolderUseCase @Inject constructor(private val files: VaultFileBackupRepository) {
    operator fun invoke(userId: String, entries: List<VaultEntry>, restore: Boolean): Flow<VaultBatchState> = channelFlow {
        var done = 0
        val failed = mutableListOf<String>()
        var lastError: String? = null
        entries.forEachIndexed { index, entry ->
            send(VaultBatchState.Running(VaultBatchProgress(index + 1, entries.size, entry.name)))
            val progress: (Long, Long) -> Unit = { bytes, total ->
                trySend(VaultBatchState.Running(VaultBatchProgress(index + 1, entries.size, entry.name, bytes, total)))
            }
            try {
                if (restore) files.restore(userId, entry.id, progress) else files.backUp(userId, entry.id, progress)
                done++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += entry.name
                lastError = e.message
            }
        }
        send(VaultBatchState.Finished(done, failed, lastError))
    }.conflate()
}

class RemoveVaultBackupItemUseCase @Inject constructor(private val files: VaultFileBackupRepository) {
    operator fun invoke(userId: String, id: String) = vaultFlow { files.removeFromBackup(userId, id) }
}

class SyncVaultPasswordsUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String) = vaultFlow { repository.sync(userId) }
}

/** Recebe a chave já exibida ao usuário e confirmada por ele. */
class EnableVaultSyncUseCase @Inject constructor(
    private val repository: VaultPasswordRepository,
    private val files: VaultFileBackupRepository,
) {
    operator fun invoke(userId: String, encodedKey: String) = vaultFlow {
        val key = VaultRecoveryKey.decode(encodedKey)
        check(!repository.hasRemoteBackup(userId)) {
            "Já existe um backup nesta conta. Conecte este aparelho com a chave de recuperação."
        }
        // Sem backup de senhas, uma lista de arquivos que tenha sobrado pertence a uma chave antiga.
        files.deleteAll(userId)
        repository.enableSync(userId, key)
    }
}

class ConnectVaultSyncUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String, encodedKey: String) = vaultFlow {
        repository.connectSync(userId, VaultRecoveryKey.decode(encodedKey))
    }
}

/** Mostrar a chave de recuperação exige confirmar a identidade de novo. `Success(null)` = cancelado. */
class RevealVaultRecoveryKeyUseCase @Inject constructor(
    private val repository: VaultPasswordRepository,
    private val authenticator: VaultAuthenticator,
) {
    operator fun invoke(userId: String, activity: FragmentActivity?): Flow<Resource<String?>> = vaultFlow {
        when (val result = authenticator.authenticate(activity)) {
            VaultAuthResult.Cancelled -> null
            is VaultAuthResult.Failed -> error(result.message)
            VaultAuthResult.Success -> VaultRecoveryKey.encode(repository.recoveryKey(userId))
        }
    }
}

class DisableVaultSyncUseCase @Inject constructor(
    private val repository: VaultPasswordRepository,
    private val files: VaultFileBackupRepository,
) {
    /** [deleteRemote] apaga da nuvem as senhas e também os arquivos e notas enviados. */
    operator fun invoke(userId: String, deleteRemote: Boolean) = vaultFlow {
        if (!deleteRemote) {
            repository.disableSync(userId)
        } else {
            val contentRemoved = files.deleteAll(userId)
            repository.deleteRemoteBackup(userId)
            check(contentRemoved) {
                "O backup foi apagado, mas parte do conteúdo cifrado dos arquivos pode ter ficado no servidor. " +
                    "Ele ocupa espaço, porém não pode ser lido."
            }
        }
    }
}
