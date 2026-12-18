package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultSyncInfo

/** A chave de recuperação informada não abre o backup desta conta. */
class VaultWrongRecoveryKeyException : IllegalStateException("Chave de recuperação incorreta para o backup desta conta")

/** Senhas do cofre aberto e seu backup cifrado opcional. Tudo exige o cofre desbloqueado. */
interface VaultPasswordRepository {
    suspend fun list(userId: String): List<VaultPassword>
    suspend fun get(userId: String, id: String): VaultPassword

    /** `id` em branco cria uma senha nova. */
    suspend fun save(userId: String, password: VaultPassword): VaultPassword
    suspend fun delete(userId: String, id: String)

    suspend fun syncInfo(userId: String): VaultSyncInfo

    /** Consulta o servidor; falha sem conexão. */
    suspend fun hasRemoteBackup(userId: String): Boolean

    /** Cria o backup desta conta com uma chave nova. Falha se já existir um backup. */
    suspend fun enableSync(userId: String, recoveryKey: ByteArray)

    /** Liga este aparelho a um backup existente e mescla as senhas. */
    suspend fun connectSync(userId: String, recoveryKey: ByteArray)

    /** Baixa, mescla e envia. Não faz nada quando o backup está desativado. */
    suspend fun sync(userId: String)

    suspend fun recoveryKey(userId: String): ByteArray
    suspend fun disableSync(userId: String)
    suspend fun deleteRemoteBackup(userId: String)
}

class VaultRemoteSnapshot(val revision: Long, val ciphertext: ByteArray)

/**
 * Documentos do backup no servidor ([PASSWORDS] = todas as senhas, [FILES] = lista dos arquivos e
 * notas escolhidos); só trafega conteúdo já cifrado.
 */
interface VaultSyncRemote {
    suspend fun read(userId: String, document: String): VaultRemoteSnapshot?

    /**
     * Grava a revisão `expectedRevision + 1` (0 = o documento ainda não existe).
     * @return `false` quando outro aparelho já gravou uma revisão diferente.
     */
    suspend fun write(userId: String, document: String, expectedRevision: Long, ciphertext: ByteArray): Boolean
    suspend fun delete(userId: String, document: String)

    companion object {
        const val PASSWORDS = "passwords"
        const val FILES = "files"
    }
}
