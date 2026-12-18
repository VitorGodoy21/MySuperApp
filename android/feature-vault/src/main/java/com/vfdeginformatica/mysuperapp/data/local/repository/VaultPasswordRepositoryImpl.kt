package com.vfdeginformatica.mysuperapp.data.local.repository

import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultCipher
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultSession
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordCodec
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordSet
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordTombstone
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.model.VaultSyncInfo
import com.vfdeginformatica.mysuperapp.domain.repository.VaultPasswordRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import com.vfdeginformatica.mysuperapp.domain.repository.VaultWrongRecoveryKeyException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

class VaultPasswordRepositoryImpl(
    private val account: VaultAccount,
    private val store: VaultFileStore,
    private val session: VaultSession,
    private val ciphers: VaultCipherFactory,
    private val remote: VaultSyncRemote,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : VaultPasswordRepository {

    /** Protege os arquivos locais de senhas e do estado da sincronização. */
    private val fileMutex = Mutex()

    /** Uma sincronização por vez. */
    private val syncMutex = Mutex()

    /**
     * [synced] = id → `updatedAt` de cada senha na última sincronização concluída. Uma senha que
     * continua igual a esse registro e sumiu do backup foi excluída em outro aparelho, mesmo que a
     * marca de exclusão já tenha expirado.
     */
    private class SyncState(
        val key: ByteArray,
        val revision: Long,
        val dirty: Boolean,
        val synced: Map<String, Long> = emptyMap(),
    )

    private fun requireAccount(userId: String) {
        check(userId.isNotBlank() && account.currentUserId() == userId) { "Entre na sua conta e abra o cofre novamente" }
    }

    override suspend fun list(userId: String): List<VaultPassword> = withContext(io) {
        requireAccount(userId)
        fileMutex.withLock { readSet(userId).passwords }
    }

    override suspend fun get(userId: String, id: String): VaultPassword = withContext(io) {
        requireAccount(userId)
        fileMutex.withLock { readSet(userId).passwords.firstOrNull { it.id == id } } ?: error(NOT_FOUND)
    }

    override suspend fun save(userId: String, password: VaultPassword): VaultPassword = withContext(io) {
        requireAccount(userId)
        val clean = password.normalized()
        clean.validationError()?.let { error(it) }
        fileMutex.withLock {
            requireAccount(userId)
            val set = readSet(userId)
            val time = now()
            val saved = if (clean.id.isBlank()) {
                clean.copy(id = newId(), createdAt = time, updatedAt = time)
            } else {
                val current = set.passwords.firstOrNull { it.id == clean.id } ?: error(NOT_FOUND)
                // O formulário foi aberto antes de uma sincronização trazer uma versão mais nova.
                check(clean.updatedAt == current.updatedAt) {
                    "Esta senha foi alterada em outro aparelho. Volte e abra de novo para ver a versão atual."
                }
                // Sempre posterior à versão anterior, mesmo com o relógio atrasado.
                clean.copy(createdAt = current.createdAt, updatedAt = maxOf(time, current.updatedAt + 1))
            }
            writeSet(
                userId,
                VaultPasswordSet(set.passwords.filterNot { it.id == saved.id } + saved, set.tombstones).normalized(time),
            )
            markDirty(userId)
            saved
        }
    }

    override suspend fun delete(userId: String, id: String) = withContext(io) {
        requireAccount(userId)
        fileMutex.withLock {
            requireAccount(userId)
            val set = readSet(userId)
            val current = set.passwords.firstOrNull { it.id == id } ?: return@withLock
            val time = now()
            val tombstone = VaultPasswordTombstone(id, maxOf(time, current.updatedAt + 1))
            writeSet(
                userId,
                VaultPasswordSet(set.passwords - current, set.tombstones.filterNot { it.id == id } + tombstone)
                    .normalized(time),
            )
            markDirty(userId)
        }
    }

    override suspend fun syncInfo(userId: String): VaultSyncInfo = withContext(io) {
        requireAccount(userId)
        val state = fileMutex.withLock { readState(userId) }
        VaultSyncInfo(isEnabled = state != null, hasPendingChanges = state?.dirty == true)
    }

    override suspend fun hasRemoteBackup(userId: String): Boolean = withContext(io) {
        requireAccount(userId)
        remote.read(userId, VaultSyncRemote.PASSWORDS) != null
    }

    override suspend fun enableSync(userId: String, recoveryKey: ByteArray) = withContext(io) {
        requireAccount(userId)
        require(recoveryKey.size == VaultRecoveryKey.KEY_SIZE_BYTES) { "Chave de recuperação inválida" }
        syncMutex.withLock {
            check(remote.read(userId, VaultSyncRemote.PASSWORDS) == null) { BACKUP_EXISTS }
            fileMutex.withLock { writeState(userId, SyncState(recoveryKey.copyOf(), 0, dirty = true)) }
        }
        try {
            sync(userId)
        } catch (e: VaultWrongRecoveryKeyException) {
            // Outro aparelho criou o backup no mesmo instante, com outra chave.
            fileMutex.withLock { store.syncFile(userId).delete() }
            throw IllegalStateException(BACKUP_EXISTS, e)
        }
    }

    override suspend fun connectSync(userId: String, recoveryKey: ByteArray) = withContext(io) {
        requireAccount(userId)
        require(recoveryKey.size == VaultRecoveryKey.KEY_SIZE_BYTES) { "Chave de recuperação inválida" }
        syncMutex.withLock {
            val snapshot = remote.read(userId, VaultSyncRemote.PASSWORDS) ?: error("Não há backup na nuvem para esta conta")
            // Só uma chave que abre o backup é aceita; nada local muda antes disso.
            decryptSnapshot(userId, recoveryKey, snapshot.ciphertext)
            fileMutex.withLock { writeState(userId, SyncState(recoveryKey.copyOf(), snapshot.revision, dirty = true)) }
        }
        sync(userId)
    }

    override suspend fun sync(userId: String) = withContext(io) {
        requireAccount(userId)
        syncMutex.withLock {
            repeat(MAX_ATTEMPTS) {
                val state = fileMutex.withLock { readState(userId) } ?: return@withContext
                val snapshot = remote.read(userId, VaultSyncRemote.PASSWORDS)
                if (snapshot == null && state.revision > 0) {
                    fileMutex.withLock { store.syncFile(userId).delete() }
                    error("O backup foi apagado da nuvem por outro aparelho. Ative o backup de novo se quiser mantê-lo.")
                }
                val remoteSet = try {
                    snapshot?.let { decryptSnapshot(userId, state.key, it.ciphertext) }
                } catch (e: VaultWrongRecoveryKeyException) {
                    // Primeira sincronização: a chave informada está errada e quem chamou decide.
                    if (state.revision == 0L) throw e
                    // Este aparelho já sincronizava: o backup foi recriado com outra chave (ou alterado).
                    fileMutex.withLock { store.syncFile(userId).delete() }
                    throw IllegalStateException(
                        "O backup desta conta foi substituído e não abre mais com a chave deste aparelho. " +
                            "As senhas daqui foram mantidas; conecte de novo com a chave atual.",
                        e,
                    )
                }
                val merged = fileMutex.withLock {
                    requireAccount(userId)
                    val local = readSet(userId)
                    val result = if (remoteSet == null) {
                        local.normalized(now())
                    } else {
                        val remoteIds = remoteSet.passwords.map { it.id }.toSet()
                        val known = local.copy(
                            passwords = local.passwords.filterNot {
                                it.id !in remoteIds && state.synced[it.id] == it.updatedAt
                            },
                        )
                        known.mergeWith(remoteSet, now())
                    }
                    if (result != local) writeSet(userId, result)
                    result
                }
                if (snapshot != null && remoteSet == merged) {
                    finishSync(userId, snapshot.revision, merged)
                    return@withContext
                }
                val expected = snapshot?.revision ?: 0
                if (remote.write(userId, VaultSyncRemote.PASSWORDS, expected, encryptSnapshot(userId, state.key, merged))) {
                    finishSync(userId, expected + 1, merged)
                    return@withContext
                }
            }
            error("Outro aparelho está sincronizando. Tente novamente em instantes.")
        }
    }

    /** Uma alteração feita durante o envio mantém a marca de pendente. */
    private suspend fun finishSync(userId: String, revision: Long, uploaded: VaultPasswordSet) {
        fileMutex.withLock {
            val state = readState(userId) ?: return
            writeState(
                userId,
                SyncState(
                    state.key, revision, dirty = readSet(userId) != uploaded,
                    synced = uploaded.passwords.associate { it.id to it.updatedAt },
                ),
            )
        }
    }

    override suspend fun recoveryKey(userId: String): ByteArray = withContext(io) {
        requireAccount(userId)
        fileMutex.withLock { readState(userId) }?.key?.copyOf() ?: error("O backup na nuvem não está ativado")
    }

    override suspend fun disableSync(userId: String) = withContext(io) {
        requireAccount(userId)
        syncMutex.withLock { fileMutex.withLock { store.syncFile(userId).delete() } }
        Unit
    }

    override suspend fun deleteRemoteBackup(userId: String) = withContext(io) {
        requireAccount(userId)
        syncMutex.withLock {
            remote.delete(userId, VaultSyncRemote.PASSWORDS)
            fileMutex.withLock { store.syncFile(userId).delete() }
        }
        Unit
    }

    private fun markDirty(userId: String) {
        val state = readState(userId) ?: return
        if (!state.dirty) writeState(userId, SyncState(state.key, state.revision, dirty = true, synced = state.synced))
    }

    private fun localData(userId: String, kind: String) = "vault:v1:$userId:$kind:".toByteArray(Charsets.UTF_8)

    private fun readEncrypted(file: File, cipher: VaultCipher, associatedData: ByteArray): ByteArray =
        file.inputStream().use { raw -> cipher.decrypting(raw, associatedData).use { it.readBytes() } }

    private fun readSet(userId: String): VaultPasswordSet {
        val cipher = session.cipher(userId)
        val file = store.passwordsFile(userId)
        // Cofres criados antes das senhas existirem não têm este arquivo.
        if (!file.exists()) return VaultPasswordSet()
        return try {
            VaultPasswordCodec.decode(readEncrypted(file, cipher, localData(userId, "passwords")))
        } catch (e: IOException) {
            throw IllegalStateException(UNREADABLE, e)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException(UNREADABLE, e)
        }
    }

    private fun writeSet(userId: String, set: VaultPasswordSet) {
        val cipher = session.cipher(userId)
        store.writeAtomic(store.passwordsFile(userId)) { raw ->
            cipher.encrypting(raw, localData(userId, "passwords")).use { it.write(VaultPasswordCodec.encode(set)) }
        }
    }

    private fun readState(userId: String): SyncState? {
        val cipher = session.cipher(userId)
        val file = store.syncFile(userId)
        if (!file.exists()) return null
        return try {
            DataInputStream(ByteArrayInputStream(readEncrypted(file, cipher, localData(userId, "sync")))).use { input ->
                check(input.readInt() == STATE_VERSION) { "Configuração do backup gravada por uma versão mais nova do app" }
                val key = ByteArray(VaultRecoveryKey.KEY_SIZE_BYTES).also(input::readFully)
                val revision = input.readLong()
                val dirty = input.readBoolean()
                val count = input.readInt()
                check(count in 0..MAX_SYNCED_IDS) { "Configuração do backup inválida" }
                SyncState(key, revision, dirty, buildMap { repeat(count) { put(input.readUTF(), input.readLong()) } })
            }
        } catch (e: IOException) {
            throw IllegalStateException("Não foi possível ler a configuração do backup", e)
        }
    }

    private fun writeState(userId: String, state: SyncState) {
        val cipher = session.cipher(userId)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(STATE_VERSION)
            out.write(state.key)
            out.writeLong(state.revision)
            out.writeBoolean(state.dirty)
            out.writeInt(state.synced.size)
            state.synced.forEach { (id, updatedAt) ->
                out.writeUTF(id)
                out.writeLong(updatedAt)
            }
        }
        store.writeAtomic(store.syncFile(userId)) { raw ->
            cipher.encrypting(raw, localData(userId, "sync")).use { it.write(bytes.toByteArray()) }
        }
    }

    private fun remoteData(userId: String) = "vaultsync:v1:$userId:passwords".toByteArray(Charsets.UTF_8)

    private fun encryptSnapshot(userId: String, key: ByteArray, set: VaultPasswordSet): ByteArray {
        val bytes = ByteArrayOutputStream()
        ciphers.create(key).encrypting(bytes, remoteData(userId)).use { it.write(VaultPasswordCodec.encode(set)) }
        check(bytes.size() <= MAX_SNAPSHOT_BYTES) { "Há senhas demais para o backup na nuvem. Remova algumas para voltar a sincronizar." }
        return bytes.toByteArray()
    }

    /** Falha de autenticação da cifra = chave errada ou conteúdo adulterado; nunca vira dados locais. */
    private fun decryptSnapshot(userId: String, key: ByteArray, ciphertext: ByteArray): VaultPasswordSet {
        val plain = try {
            ciphers.create(key).decrypting(ByteArrayInputStream(ciphertext), remoteData(userId)).use { it.readBytes() }
        } catch (e: IOException) {
            throw VaultWrongRecoveryKeyException()
        }
        return try {
            VaultPasswordCodec.decode(plain)
        } catch (e: IOException) {
            throw IllegalStateException("O backup na nuvem está em um formato inválido", e)
        }
    }

    private companion object {
        const val STATE_VERSION = 1
        const val MAX_ATTEMPTS = 3
        const val MAX_SYNCED_IDS = 100_000
        const val MAX_SNAPSHOT_BYTES = 900_000
        const val NOT_FOUND = "Senha não encontrada"
        const val UNREADABLE = "Não foi possível ler as senhas do cofre"
        const val BACKUP_EXISTS = "Já existe um backup nesta conta. Conecte este aparelho com a chave de recuperação."
    }
}
