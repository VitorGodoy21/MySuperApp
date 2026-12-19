package com.vfdeginformatica.mysuperapp.vault

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DisableVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.EnableVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultBackupItemsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultSyncStatusUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RemoveVaultBackupItemUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.TransferVaultBackupItemUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.TransferVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.VaultBackupFilesViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VaultFileBackupTest {
    private val dispatcher = StandardTestDispatcher()
    private val deviceA = VaultFixture(dispatcher)
    private val deviceB = VaultFixture(dispatcher, deviceA.remote, device = "b", storage = deviceA.storage)
        .also { it.clock = 500_000L }
    private val server = deviceA.remote
    private val storage = deviceA.storage
    private val key = ByteArray(32) { (it + 5).toByte() }

    @Before fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun cleanup() {
        Dispatchers.resetMain()
        deviceA.close()
        deviceB.close()
    }

    private suspend fun VaultFixture.importText(name: String, content: String) =
        repository.importFile("alice", VaultDocumentInfo(name, "text/plain", null), content.byteInputStream())

    private suspend fun VaultFixture.states() = files.items("alice").items.associate { it.entry.name to it.state }

    private suspend inline fun <reified T : Throwable> failsWith(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        fail("Esperava ${T::class.simpleName}")
        error("unreachable")
    }

    /** Dois aparelhos com cofre aberto e o backup ativado com a mesma chave. */
    private suspend fun connected() {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        deviceA.passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)
    }

    @Test
    fun `only chosen items go to the cloud, encrypted, and another device downloads them`() = runTest(dispatcher) {
        deviceA.createUnlocked()
        deviceA.importText("contrato-secreto.txt", "cláusula confidencial ".repeat(40))
        deviceA.repository.saveNote("alice", null, "Nota que fica", "não deve subir")
        failsWith<IllegalStateException> { deviceA.files.items("alice") }

        deviceB.createUnlocked()
        deviceA.passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)
        assertEquals(
            mapOf("contrato-secreto.txt" to VaultBackupState.LOCAL_ONLY, "Nota que fica" to VaultBackupState.LOCAL_ONLY),
            deviceA.states(),
        )
        assertTrue("nada sobe sem ser escolhido", storage.objects.isEmpty())

        val file = deviceA.repository.list("alice").first { it.name == "contrato-secreto.txt" }
        deviceA.files.backUp("alice", file.id)
        assertEquals(1, storage.objects.size)
        val list = checkNotNull(server.documents[VaultSyncRemote.FILES])
        (storage.objects.values + list.ciphertext).forEach { bytes ->
            listOf("confidencial", "contrato-secreto", "Nota que fica").forEach {
                assertFalse(bytes.containsSequence(it.toByteArray()))
            }
        }
        assertEquals(VaultBackupState.BACKED_UP, deviceA.states()["contrato-secreto.txt"])
        assertEquals(VaultBackupState.LOCAL_ONLY, deviceA.states()["Nota que fica"])

        assertEquals(mapOf("contrato-secreto.txt" to VaultBackupState.CLOUD_ONLY), deviceB.states())
        deviceB.files.restore("alice", file.id)
        assertEquals(mapOf("contrato-secreto.txt" to VaultBackupState.BACKED_UP), deviceB.states())
        assertArrayEquals(
            deviceA.repository.readBytes("alice", file.id, 1 shl 20),
            deviceB.repository.readBytes("alice", file.id, 1 shl 20),
        )
        // Baixar de novo o que já está aqui não duplica conteúdo.
        deviceB.files.restore("alice", file.id)
        assertEquals(1, deviceB.blobFiles().size)
        assertEquals(1, deviceB.repository.list("alice").size)
    }

    @Test
    fun `edited note and renamed file are outdated until updated, without leaving old content behind`() = runTest(dispatcher) {
        connected()
        val note = deviceA.repository.saveNote("alice", null, "Diário", "versão 1")
        val file = deviceA.importText("foto.txt", "pixels")
        deviceA.files.backUp("alice", note.id)
        deviceA.files.backUp("alice", file.id)
        assertEquals(2, storage.uploads)

        deviceA.repository.saveNote("alice", note.id, "Diário", "versão 2")
        deviceA.repository.rename("alice", file.id, "foto renomeada.txt")
        assertEquals(
            mapOf("Diário" to VaultBackupState.OUTDATED, "foto renomeada.txt" to VaultBackupState.OUTDATED),
            deviceA.states(),
        )

        deviceA.files.backUp("alice", note.id)
        deviceA.files.backUp("alice", file.id)
        assertEquals("renomear não reenvia o conteúdo", 3, storage.uploads)
        assertEquals("a versão antiga da nota sai da nuvem", 2, storage.objects.size)
        assertTrue(deviceA.states().values.all { it == VaultBackupState.BACKED_UP })

        deviceB.files.restore("alice", note.id)
        assertEquals("versão 2", String(deviceB.repository.readBytes("alice", note.id, 1024)))
        assertEquals("foto renomeada.txt", deviceB.files.items("alice").items.first { it.entry.id == file.id }.entry.name)
    }

    @Test
    fun `a newer version sent by another device is offered for download and never overwritten`() = runTest(dispatcher) {
        connected()
        val note = deviceA.repository.saveNote("alice", null, "Diário", "versão do A")
        deviceA.files.backUp("alice", note.id)
        deviceB.files.restore("alice", note.id)
        deviceB.repository.saveNote("alice", note.id, "Diário", "versão mais nova do B")
        deviceB.files.backUp("alice", note.id)

        assertEquals(mapOf("Diário" to VaultBackupState.CLOUD_NEWER), deviceA.states())
        failsWith<IllegalStateException> { deviceA.files.backUp("alice", note.id) }
        assertEquals("o envio recusado não toca na nuvem", 2, storage.uploads)

        deviceA.files.restore("alice", note.id)
        assertEquals("versão mais nova do B", String(deviceA.repository.readBytes("alice", note.id, 1024)))
        assertEquals(mapOf("Diário" to VaultBackupState.BACKED_UP), deviceA.states())
        assertEquals(1, storage.objects.size)
        assertEquals(1, deviceA.blobFiles().size)
    }

    @Test
    fun `files are only sent once the account backup exists, so enabling elsewhere cannot purge them`() = runTest(dispatcher) {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        val file = deviceA.importText("apolice.txt", "seguro")
        // A ativação grava a chave no aparelho, mas o primeiro envio das senhas falha.
        server.failNextWrite = true
        failsWith<IllegalStateException> { deviceA.passwords.enableSync("alice", key) }
        assertTrue(deviceA.passwords.syncInfo("alice").isEnabled)
        assertNull(server.snapshot)

        deviceA.files.backUp("alice", file.id)
        assertTrue("o envio de um arquivo cria antes o backup da conta", server.snapshot != null)

        val refused = EnableVaultSyncUseCase(deviceB.passwords, deviceB.files)("alice", VaultRecoveryKey.encode(ByteArray(32) { 1 })).toList().last()
        assertTrue(refused is Resource.Error)
        assertEquals(1, storage.objects.size)
        assertEquals(mapOf("apolice.txt" to VaultBackupState.BACKED_UP), deviceA.states())
    }

    @Test
    fun `removing from the cloud keeps the device copy and deleting a cloud-only item removes it for good`() = runTest(dispatcher) {
        connected()
        val file = deviceA.importText("recibo.txt", "valor")
        deviceA.files.backUp("alice", file.id)

        deviceB.files.removeFromBackup("alice", file.id)
        assertTrue(storage.objects.isEmpty())
        assertTrue(deviceB.states().isEmpty())
        assertEquals(mapOf("recibo.txt" to VaultBackupState.LOCAL_ONLY), deviceA.states())
        assertEquals("valor", String(deviceA.repository.readBytes("alice", file.id, 1024)))
        deviceB.files.removeFromBackup("alice", file.id)
        failsWith<IllegalStateException> { deviceB.files.restore("alice", file.id) }
    }

    @Test
    fun `offline and tampered content never leave partial data`() = runTest(dispatcher) {
        connected()
        val file = deviceA.importText("laudo.txt", "resultado")
        server.offline = true
        failsWith<IllegalStateException> { deviceA.files.backUp("alice", file.id) }
        assertEquals(0, storage.uploads)
        server.offline = false
        deviceA.files.backUp("alice", file.id)

        val contentId = storage.objects.keys.single()
        val good = storage.objects.getValue(contentId)
        storage.objects[contentId] = good.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        failsWith<IllegalStateException> { deviceB.files.restore("alice", file.id) }
        assertTrue(deviceB.repository.list("alice").isEmpty())
        assertTrue(deviceB.blobFiles().isEmpty())
        assertTrue("arquivos temporários não ficam para trás", deviceB.tempRoot.listFiles().orEmpty().isEmpty())

        storage.objects[contentId] = good
        deviceB.files.restore("alice", file.id)
        assertEquals("resultado", String(deviceB.repository.readBytes("alice", file.id, 1024)))
    }

    @Test
    fun `deleting the backup clears passwords, list and content, and enabling again starts clean`() = runTest(dispatcher) {
        connected()
        deviceA.passwords.save("alice", VaultPassword(title = "Banco", password = "x"))
        deviceA.passwords.sync("alice")
        val file = deviceA.importText("extrato.txt", "saldo")
        deviceA.files.backUp("alice", file.id)

        // Um aparelho sem a chave não consegue ativar por cima nem apaga o que está na nuvem.
        deviceB.passwords.disableSync("alice")
        val refused = EnableVaultSyncUseCase(deviceB.passwords, deviceB.files)("alice", VaultRecoveryKey.encode(ByteArray(32) { 1 })).toList().last()
        assertTrue(refused is Resource.Error)
        assertEquals(1, storage.objects.size)

        storage.failPurge = true
        val partial = DisableVaultSyncUseCase(deviceA.passwords, deviceA.files)("alice", deleteRemote = true).toList().last()
        assertTrue("sobra de conteúdo cifrado é avisada", partial is Resource.Error)
        assertTrue(server.documents.isEmpty())
        assertFalse(deviceA.passwords.syncInfo("alice").isEnabled)
        assertEquals(listOf("Banco"), deviceA.passwords.list("alice").map { it.title })
        assertEquals(1, storage.objects.size)

        storage.failPurge = false
        val enabled = EnableVaultSyncUseCase(deviceA.passwords, deviceA.files)("alice", VaultRecoveryKey.encode(ByteArray(32) { 2 })).toList().last()
        assertTrue(enabled is Resource.Success)
        assertTrue("o conteúdo da chave antiga é removido ao ativar de novo", storage.objects.isEmpty())
        assertEquals(mapOf("extrato.txt" to VaultBackupState.LOCAL_ONLY), deviceA.states())
    }

    @Test
    fun `files screen sends, updates the counts, removes and leaves when the vault locks`() = runTest(dispatcher) {
        connected()
        val file = deviceA.importText("escritura.txt", "imóvel")
        deviceA.repository.saveNote("alice", null, "Nota local", "fica aqui")
        val vm = VaultBackupFilesViewModel(
            deviceA.repository, GetVaultBackupItemsUseCase(deviceA.files),
            TransferVaultBackupItemUseCase(deviceA.files), TransferVaultFolderUseCase(deviceA.files),
            RemoveVaultBackupItemUseCase(deviceA.files),
        )
        val effects = mutableListOf<VaultBackupFilesEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effect.toList(effects) }
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.onDevice.size)
        assertEquals(0, vm.uiState.value.inCloudCount)

        vm.onEvent(VaultBackupFilesEvent.Send(file.id))
        assertEquals("escritura.txt", vm.uiState.value.transfer?.name)
        vm.onEvent(VaultBackupFilesEvent.Send(file.id))
        advanceUntilIdle()
        assertNull(vm.uiState.value.transfer)
        assertEquals(1, storage.uploads)
        assertEquals(1, vm.uiState.value.inCloudCount)
        assertTrue((effects.last() as VaultBackupFilesEffect.ShowMessage).message.contains("enviado"))

        val status = GetVaultSyncStatusUseCase(deviceA.passwords, deviceA.repository, deviceA.files)("alice", checkRemote = true)
            .toList().last().data
        assertEquals(1, status?.cloudItemCount)
        assertEquals(2, status?.localItemCount)

        vm.onEvent(VaultBackupFilesEvent.RemoveRequested(file.id))
        assertEquals(file.id, vm.uiState.value.pendingRemoval?.entry?.id)
        vm.onEvent(VaultBackupFilesEvent.RemoveConfirmed)
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.inCloudCount)
        assertTrue(storage.objects.isEmpty())

        server.offline = true
        vm.onEvent(VaultBackupFilesEvent.Send(file.id))
        advanceUntilIdle()
        assertNull(vm.uiState.value.transfer)
        assertTrue((effects.last() as VaultBackupFilesEffect.ShowMessage).message.contains("conexão"))

        deviceA.repository.lock()
        advanceUntilIdle()
        assertEquals(VaultBackupFilesEffect.NavigateUp, effects.last())
        assertTrue(vm.uiState.value.items.isEmpty())
    }
}
