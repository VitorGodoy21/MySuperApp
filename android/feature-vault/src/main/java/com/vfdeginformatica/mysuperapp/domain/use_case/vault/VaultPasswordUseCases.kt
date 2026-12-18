package com.vfdeginformatica.mysuperapp.domain.use_case.vault

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthenticator
import com.vfdeginformatica.mysuperapp.domain.repository.VaultPasswordRepository
import kotlinx.coroutines.flow.Flow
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
)

class GetVaultSyncStatusUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    /** [checkRemote] consulta o servidor para saber se a conta já tem backup (para ativar ou conectar). */
    operator fun invoke(userId: String, checkRemote: Boolean) = vaultFlow {
        val info = repository.syncInfo(userId)
        val remote = if (checkRemote && !info.isEnabled) {
            runCatching { repository.hasRemoteBackup(userId) }.getOrNull()
        } else {
            null
        }
        VaultSyncStatus(info.isEnabled, info.hasPendingChanges, remote)
    }
}

class SyncVaultPasswordsUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String) = vaultFlow { repository.sync(userId) }
}

/** Recebe a chave já exibida ao usuário e confirmada por ele. */
class EnableVaultSyncUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String, encodedKey: String) = vaultFlow {
        repository.enableSync(userId, VaultRecoveryKey.decode(encodedKey))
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

class DisableVaultSyncUseCase @Inject constructor(private val repository: VaultPasswordRepository) {
    operator fun invoke(userId: String, deleteRemote: Boolean) = vaultFlow {
        if (deleteRemote) repository.deleteRemoteBackup(userId) else repository.disableSync(userId)
    }
}
