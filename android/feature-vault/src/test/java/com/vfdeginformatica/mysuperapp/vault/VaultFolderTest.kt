package com.vfdeginformatica.mysuperapp.vault

import androidx.lifecycle.SavedStateHandle
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndex
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndexCodec
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultStoredEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupItem
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.CreateVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultBackupItemsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultEntriesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultFoldersUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultNoteUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ImportVaultFilesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.OpenVaultUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RemoveVaultBackupItemUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RenameVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SaveVaultNoteUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.TransferVaultBackupItemUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.TransferVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.WipeVaultUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.VaultBackupFilesViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultFolderBackup
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.VaultListViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultFolderDialog
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.VaultNoteDetailViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer

@OptIn(ExperimentalCoroutinesApi::class)
class VaultFolderTest {
    private val dispatcher = StandardTestDispatcher()
    private val deviceA = VaultFixture(dispatcher)
    private val deviceB = VaultFixture(dispatcher, deviceA.remote, device = "b", storage = deviceA.storage)
        .also { it.clock = 500_000L }
    private val server = deviceA.remote
    private val storage = deviceA.storage
    private val key = ByteArray(32) { (it + 9).toByte() }

    @Before fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun cleanup() {
        Dispatchers.resetMain()
        deviceA.close()
        deviceB.close()
    }

    private suspend fun VaultFixture.importText(name: String, content: String, folderId: String? = null) =
        repository.importFile("alice", VaultDocumentInfo(name, "text/plain", null), content.byteInputStream(), folderId)

    private suspend fun VaultFixture.states() = files.items("alice").items.associate { it.entry.name to it.state }

    /** Nome do item → caminho da pasta em que ele está ("" = raiz). */
    private suspend fun VaultFixture.paths(): Map<String, String> {
        val tree = VaultTree(repository.folders("alice"))
        return repository.list("alice").associate { it.name to tree.pathLabel(it.folderId) }
    }

    private suspend fun connected() {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        deviceA.passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)
    }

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

    private fun backupScreen(device: VaultFixture) = VaultBackupFilesViewModel(
        device.repository, GetVaultBackupItemsUseCase(device.files), TransferVaultBackupItemUseCase(device.files),
        TransferVaultFolderUseCase(device.files), RemoveVaultBackupItemUseCase(device.files),
    )

    private fun TestScope.messages(vm: VaultBackupFilesViewModel): List<VaultBackupFilesEffect> {
        val effects = mutableListOf<VaultBackupFilesEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effect.toList(effects) }
        return effects
    }

    @Test
    fun `a damaged tree loses no folder and an index without folders stays readable by older versions`() {
        val tree = VaultTree(
            listOf(
                VaultFolder("a", "A", "b"), VaultFolder("b", "B", "a"), VaultFolder("c", "C", "sumiu"),
                VaultFolder("c", "Repetida"), VaultFolder("d", "D", "b"),
            ),
        )
        assertEquals(listOf("a", "b", "c", "d"), tree.folders.map { it.id })
        assertNull("o ciclo é desfeito sempre na mesma pasta", tree["a"]?.parentId)
        assertEquals("a", tree["b"]?.parentId)
        assertNull(tree["c"]?.parentId)
        assertEquals("C", tree["c"]?.name)
        assertEquals("A / B / D", tree.pathLabel("d"))
        assertEquals(setOf("a", "b", "d"), tree.subtree("a"))
        assertEquals(3, tree.height("a"))
        assertEquals("á (2)", tree.uniqueName(null, "á"))

        val entry = VaultStoredEntry(VaultEntry("1", VaultEntryType.FILE, "x.txt", "text/plain", 1, 1, 1), "b1")
        assertEquals(1, ByteBuffer.wrap(VaultIndexCodec.encode(VaultIndex(listOf(entry)))).int)
        val organized = VaultIndex(
            listOf(entry.copy(entry = entry.entry.copy(folderId = "f"))),
            listOf(VaultFolder("f", "Docs", null, 5, 6)),
        )
        val encoded = VaultIndexCodec.encode(organized)
        assertEquals(2, ByteBuffer.wrap(encoded).int)
        assertEquals(organized, VaultIndexCodec.decode(encoded))
        val orphan = organized.copy(entries = listOf(entry.copy(entry = entry.entry.copy(folderId = "sumiu"))))
        assertNull(VaultIndexCodec.decode(VaultIndexCodec.encode(orphan)).entries.single().entry.folderId)
    }

    @Test
    fun `folders nest, reject invalid changes, receive new items and survive a lock`() = runTest(dispatcher) {
        deviceA.createUnlocked()
        val repo = deviceA.repository
        val docs = repo.createFolder("alice", null, "  Documentos ")
        assertEquals("Documentos", docs.name)
        val bank = repo.createFolder("alice", docs.id, "Banco")
        failsWith<IllegalStateException> { repo.createFolder("alice", null, "documentós") }
        failsWith<IllegalStateException> { repo.createFolder("alice", null, "   ") }
        failsWith<IllegalStateException> { repo.createFolder("alice", "inexistente", "X") }
        failsWith<IllegalStateException> { repo.moveFolder("alice", docs.id, bank.id) }
        failsWith<IllegalStateException> { repo.renameFolder("alice", bank.id, " ") }

        val file = deviceA.importText("extrato.txt", "saldo", bank.id)
        assertEquals(bank.id, file.folderId)
        val note = repo.saveNote("alice", null, "Senha", "1234", docs.id)
        assertEquals("editar a nota não a tira da pasta", docs.id, repo.saveNote("alice", note.id, "Senha", "5678").folderId)
        val loose = deviceA.importText("solto.txt", "x", "pasta-que-nao-existe")
        assertNull(loose.folderId)

        val moved = repo.moveEntry("alice", loose.id, bank.id)
        assertTrue(moved.updatedAt > loose.updatedAt)
        assertEquals("mover para onde já está não muda nada", moved, repo.moveEntry("alice", loose.id, bank.id))
        failsWith<IllegalStateException> { repo.moveEntry("alice", loose.id, "inexistente") }

        var deepest: String? = null
        repeat(VaultFolder.MAX_DEPTH) { deepest = repo.createFolder("alice", deepest, "Nível $it").id }
        failsWith<IllegalStateException> { repo.createFolder("alice", deepest, "Fundo demais") }
        failsWith<IllegalStateException> { repo.moveFolder("alice", docs.id, deepest) }

        repo.lock()
        deviceA.keys.authenticated = true
        repo.unlock("alice")
        assertEquals(
            mapOf("extrato.txt" to "Documentos / Banco", "Senha" to "Documentos", "solto.txt" to "Documentos / Banco"),
            deviceA.paths(),
        )
    }

    @Test
    fun `deleting a folder either lifts its content one level or removes it from the device`() = runTest(dispatcher) {
        deviceA.createUnlocked()
        val repo = deviceA.repository
        val docs = repo.createFolder("alice", null, "Documentos")
        val bank = repo.createFolder("alice", docs.id, "Banco")
        val otherBank = repo.createFolder("alice", null, "Banco")
        val file = deviceA.importText("extrato.txt", "saldo", bank.id)
        val note = repo.saveNote("alice", null, "Senha", "1234", docs.id)

        repo.deleteFolder("alice", docs.id, deleteItems = false)
        assertEquals(mapOf("extrato.txt" to "Banco (2)", "Senha" to ""), deviceA.paths())
        assertTrue("o item que subiu de nível fica marcado como alterado", repo.get("alice", note.id).updatedAt > note.updatedAt)
        assertEquals(file.updatedAt, repo.get("alice", file.id).updatedAt)
        assertEquals(2, deviceA.blobFiles().size)

        repo.deleteFolder("alice", bank.id, deleteItems = true)
        assertEquals(listOf("Senha"), repo.list("alice").map { it.name })
        assertEquals(listOf(otherBank.id), repo.folders("alice").map { it.id })
        assertEquals(1, deviceA.blobFiles().size)
        repo.deleteFolder("alice", bank.id, deleteItems = true)
    }

    @Test
    fun `folders travel inside the encrypted list, moving never re-uploads and the last change wins`() = runTest(dispatcher) {
        connected()
        val docs = deviceA.repository.createFolder("alice", null, "Documentos sigilosos")
        val bank = deviceA.repository.createFolder("alice", docs.id, "Banco")
        val file = deviceA.importText("extrato.txt", "saldo", bank.id)
        val loose = deviceA.importText("solto.txt", "x")
        deviceA.files.backUp("alice", file.id)

        assertEquals(1, storage.objects.size)
        assertFalse("o servidor guarda o conteúdo sem diretórios", storage.objects.keys.single().contains("/"))
        val list = checkNotNull(server.documents[VaultSyncRemote.FILES]).ciphertext
        (storage.objects.values + list).forEach { bytes ->
            listOf("sigilosos", "Banco", "extrato").forEach { assertFalse(bytes.containsSequence(it.toByteArray())) }
        }

        val listing = deviceB.files.items("alice")
        assertEquals(listOf("Banco", "Documentos sigilosos"), listing.folders.map { it.name }.sorted())
        assertEquals(bank.id, listing.items.single().entry.folderId)
        deviceB.files.restore("alice", file.id)
        assertEquals(mapOf("extrato.txt" to "Documentos sigilosos / Banco"), deviceB.paths())
        assertEquals(setOf(docs.id, bank.id), deviceB.repository.folders("alice").map { it.id }.toSet())
        assertEquals(VaultBackupState.BACKED_UP, deviceB.states()["extrato.txt"])

        deviceA.repository.moveEntry("alice", file.id, docs.id)
        assertEquals(VaultBackupState.OUTDATED, deviceA.states()["extrato.txt"])
        deviceA.files.backUp("alice", file.id)
        assertEquals("mover só regrava a lista", 1, storage.uploads)
        assertEquals(VaultBackupState.BACKED_UP, deviceA.states()["extrato.txt"])

        // O outro aparelho recebe a nova pasta sem baixar o conteúdo de novo.
        assertEquals(VaultBackupState.CLOUD_NEWER, deviceB.states()["extrato.txt"])
        deviceB.files.restore("alice", file.id)
        assertEquals(mapOf("extrato.txt" to "Documentos sigilosos"), deviceB.paths())
        assertEquals(VaultBackupState.BACKED_UP, deviceB.states()["extrato.txt"])
        assertEquals(1, deviceB.blobFiles().size)

        deviceB.repository.renameFolder("alice", docs.id, "Docs")
        assertEquals(VaultBackupState.OUTDATED, deviceB.states()["extrato.txt"])
        deviceB.files.backUp("alice", file.id)
        assertEquals(1, storage.uploads)
        assertEquals(VaultBackupState.BACKED_UP, deviceA.states()["extrato.txt"])
        deviceA.files.backUp("alice", loose.id)
        assertEquals("o nome mais recente passa a valer aqui", "Docs", deviceA.repository.folders("alice").first { it.id == docs.id }.name)
        assertEquals(2, storage.uploads)

        // Apagar a pasta com os itens neste aparelho não apaga a cópia da nuvem.
        deviceA.repository.deleteFolder("alice", docs.id, deleteItems = true)
        val afterDelete = deviceA.files.items("alice")
        assertEquals(
            mapOf("extrato.txt" to VaultBackupState.CLOUD_ONLY, "solto.txt" to VaultBackupState.BACKED_UP),
            afterDelete.items.associate { it.entry.name to it.state },
        )
        val cloudCopy = afterDelete.items.first { it.state == VaultBackupState.CLOUD_ONLY }
        assertEquals("Docs", VaultTree(afterDelete.folders).pathLabel(cloudCopy.entry.folderId))

        deviceA.files.removeFromBackup("alice", file.id)
        assertTrue("pasta sem itens enviados sai da nuvem", deviceA.files.items("alice").folders.isEmpty())
    }

    @Test
    fun `a folder moved elsewhere into a folder this device lacks converges after one update`() = runTest(dispatcher) {
        connected()
        val parent = deviceA.repository.createFolder("alice", null, "P")
        val folder = deviceA.repository.createFolder("alice", parent.id, "F")
        val file = deviceA.importText("x.txt", "1", folder.id)
        deviceA.files.backUp("alice", file.id)
        deviceB.files.restore("alice", file.id)

        val target = deviceB.repository.createFolder("alice", null, "Q")
        deviceB.repository.moveFolder("alice", folder.id, target.id)
        assertEquals(VaultBackupState.OUTDATED, deviceB.states()["x.txt"])
        deviceB.files.backUp("alice", file.id)

        assertEquals(VaultBackupState.OUTDATED, deviceA.states()["x.txt"])
        deviceA.files.backUp("alice", file.id)
        assertEquals(mapOf("x.txt" to "Q / F"), deviceA.paths())
        assertEquals(VaultBackupState.BACKED_UP, deviceA.states()["x.txt"])
        assertEquals(VaultBackupState.BACKED_UP, deviceB.states()["x.txt"])
        assertEquals(1, storage.uploads)
    }

    @Test
    fun `changes made on a device whose clock is behind still count as the newest`() = runTest(dispatcher) {
        connected()
        // O aparelho B tem o relógio muito à frente do A.
        val photos = deviceB.repository.createFolder("alice", null, "Fotos")
        val file = deviceB.importText("x.txt", "1", photos.id)
        deviceB.files.backUp("alice", file.id)
        deviceA.files.restore("alice", file.id)

        deviceA.repository.renameFolder("alice", photos.id, "Imagens")
        assertEquals(VaultBackupState.OUTDATED, deviceA.states()["x.txt"])
        deviceA.files.backUp("alice", file.id)
        assertEquals("Imagens", deviceA.repository.folders("alice").single().name)
        deviceB.files.restore("alice", file.id)
        assertEquals("Imagens", deviceB.repository.folders("alice").single().name)

        val other = deviceA.repository.createFolder("alice", null, "Outra")
        deviceA.repository.moveEntry("alice", file.id, other.id)
        assertEquals("mover não vira \"versão mais nova na nuvem\"", VaultBackupState.OUTDATED, deviceA.states()["x.txt"])
        deviceA.files.backUp("alice", file.id)
        assertEquals(VaultBackupState.BACKED_UP, deviceA.states()["x.txt"])
        assertEquals(mapOf("x.txt" to "Outra"), deviceA.paths())

        deviceA.repository.rename("alice", file.id, "y.txt")
        assertEquals(VaultBackupState.OUTDATED, deviceA.states()["y.txt"])
        assertEquals(1, storage.uploads)
    }

    @Test
    fun `folder totals count everything inside and never queue a newer cloud version for sending`() {
        fun item(id: String, folderId: String?, state: VaultBackupState) =
            VaultBackupItem(VaultEntry(id, VaultEntryType.FILE, id, folderId = folderId), state)

        val state = VaultBackupFilesUiState(
            items = listOf(
                item("local", "f", VaultBackupState.LOCAL_ONLY), item("old", "f", VaultBackupState.OUTDATED),
                item("newer", "f", VaultBackupState.CLOUD_NEWER), item("cloud", "g", VaultBackupState.CLOUD_ONLY),
                item("ok", null, VaultBackupState.BACKED_UP),
            ),
            folders = listOf(VaultFolder("f", "F"), VaultFolder("g", "G", "f")),
        )
        assertEquals(listOf("local", "old"), state.toSend("f").map { it.id })
        assertEquals(listOf("cloud"), state.toDownload("f").map { it.id })
        assertEquals(VaultFolderBackup(total = 4, inCloud = 3, toSend = 2, toDownload = 1), state.summary("f"))
        assertEquals(5, state.itemsUnder(null).size)
        assertEquals(listOf("ok"), state.onDevice.map { it.entry.id })
    }

    @Test
    fun `backup screen sends a whole folder once and another device downloads it despite one failure`() = runTest(dispatcher) {
        connected()
        val trip = deviceA.repository.createFolder("alice", null, "Viagem")
        val photos = deviceA.repository.createFolder("alice", trip.id, "Fotos")
        deviceA.importText("roteiro.txt", "r", trip.id)
        deviceA.importText("foto1.txt", "f1", photos.id)
        deviceA.importText("foto2.txt", "f2", photos.id)
        deviceA.importText("fora.txt", "x")

        val vm = backupScreen(deviceA)
        val effects = messages(vm)
        advanceUntilIdle()
        assertEquals(listOf("Viagem"), vm.uiState.value.visibleFolders.map { it.name })
        assertEquals(listOf("fora.txt"), vm.uiState.value.onDevice.map { it.entry.name })
        assertEquals(VaultFolderBackup(3, 0, 3, 0), vm.uiState.value.summary(trip.id))

        vm.onEvent(VaultBackupFilesEvent.SendFolderRequested(trip.id))
        assertEquals("Viagem", vm.uiState.value.pendingBatch?.folderName)
        assertEquals(3, vm.uiState.value.pendingBatch?.entries?.size)
        assertEquals("nada sai antes da confirmação", 0, storage.uploads)
        vm.onEvent(VaultBackupFilesEvent.BatchConfirmed)
        advanceUntilIdle()
        assertEquals(3, storage.uploads)
        assertNull(vm.uiState.value.transfer)
        assertEquals(VaultFolderBackup(3, 3, 0, 0), vm.uiState.value.summary(trip.id))
        assertEquals(VaultBackupState.LOCAL_ONLY, deviceA.states()["fora.txt"])
        assertTrue((effects.last() as VaultBackupFilesEffect.ShowMessage).message.contains("3 itens enviados"))

        vm.onEvent(VaultBackupFilesEvent.SendFolderRequested(trip.id))
        assertNull("sem pendências não há o que confirmar", vm.uiState.value.pendingBatch)

        vm.onEvent(VaultBackupFilesEvent.OpenFolder(photos.id))
        assertEquals(listOf("foto1.txt", "foto2.txt"), vm.uiState.value.onDevice.map { it.entry.name })
        assertEquals(listOf("Viagem", "Fotos"), vm.uiState.value.path.map { it.name })
        vm.onEvent(VaultBackupFilesEvent.CloseFolder)
        assertEquals(trip.id, vm.uiState.value.currentFolderId)

        val other = backupScreen(deviceB)
        val otherEffects = messages(other)
        advanceUntilIdle()
        assertEquals(VaultFolderBackup(3, 3, 0, 3), other.uiState.value.summary(trip.id))
        val lostId = storage.objects.keys.first()
        val lost = storage.objects.remove(lostId)
        other.onEvent(VaultBackupFilesEvent.DownloadFolderRequested(null))
        assertTrue(other.uiState.value.pendingBatch?.isDownload == true)
        other.onEvent(VaultBackupFilesEvent.BatchConfirmed)
        advanceUntilIdle()
        assertEquals("uma falha não interrompe os demais", 2, deviceB.repository.list("alice").size)
        val summary = (otherEffects.last() as VaultBackupFilesEffect.ShowMessage).message
        assertTrue(summary, summary.contains("2 itens baixados") && summary.contains("Não foi possível baixar"))

        storage.objects[lostId] = checkNotNull(lost)
        other.onEvent(VaultBackupFilesEvent.DownloadFolderRequested(trip.id))
        other.onEvent(VaultBackupFilesEvent.BatchConfirmed)
        advanceUntilIdle()
        assertEquals(deviceA.paths() - "fora.txt", deviceB.paths())
        assertEquals(VaultFolderBackup(3, 3, 0, 0), other.uiState.value.summary(trip.id))
    }

    @Test
    fun `vault list browses folders, stores new items in the open one and returns to the root on lock`() = runTest(dispatcher) {
        deviceA.createUnlocked()
        val repo = deviceA.repository
        val openVault = OpenVaultUseCase(repo, deviceA.authenticator)
        val vm = VaultListViewModel(
            repo, openVault, WipeVaultUseCase(repo), GetVaultEntriesUseCase(repo),
            ImportVaultFilesUseCase(repo, deviceA.documents), CreateVaultFolderUseCase(repo), RenameVaultFolderUseCase(repo),
            MoveVaultFolderUseCase(repo), DeleteVaultFolderUseCase(repo), MoveVaultEntryUseCase(repo),
        )
        val effects = mutableListOf<VaultListEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effect.toList(effects) }
        advanceUntilIdle()

        fun createFolder(name: String) {
            vm.onEvent(VaultListEvent.NewFolderRequested)
            vm.onEvent(VaultListEvent.FolderNameChanged(name))
            vm.onEvent(VaultListEvent.FolderNameConfirmed)
        }
        createFolder("Contratos")
        advanceUntilIdle()
        assertNull(vm.uiState.value.dialog)
        val folder = vm.uiState.value.visibleFolders.single()
        assertEquals("Contratos", folder.name)
        createFolder("contratos")
        advanceUntilIdle()
        assertTrue((effects.last() as VaultListEffect.ShowMessage).message.contains("Já existe"))
        assertEquals(1, vm.uiState.value.folders.size)

        vm.onEvent(VaultListEvent.OpenFolder(folder.id))
        deviceA.documents.add("uri:1", "aluguel.pdf", byteArrayOf(1, 2, 3), "application/pdf")
        vm.onEvent(VaultListEvent.PickerOpened)
        vm.onEvent(VaultListEvent.FilesPicked(listOf("uri:1")))
        advanceUntilIdle()
        assertEquals(listOf("aluguel.pdf"), vm.uiState.value.visibleEntries.map { it.name })
        val entry = vm.uiState.value.entries.single()
        assertEquals(folder.id, entry.folderId)

        val editor = VaultNoteDetailViewModel(
            SavedStateHandle(mapOf("entryId" to null, "folderId" to folder.id)), repo, GetVaultNoteUseCase(repo),
            SaveVaultNoteUseCase(repo), DeleteVaultEntryUseCase(repo), openVault,
            GetVaultFoldersUseCase(repo), MoveVaultEntryUseCase(repo),
        )
        editor.onEvent(VaultNoteDetailEvent.TitleChanged("Observações"))
        editor.onEvent(VaultNoteDetailEvent.TextChanged("vence dia 5"))
        editor.onEvent(VaultNoteDetailEvent.Save)
        advanceUntilIdle()
        assertEquals(folder.id, repo.list("alice").first { it.name == "Observações" }.folderId)
        editor.onEvent(VaultNoteDetailEvent.MoveRequested)
        advanceUntilIdle()
        assertEquals(listOf(folder.id), editor.uiState.value.moveFolders?.map { it.id })
        editor.onEvent(VaultNoteDetailEvent.MoveTargetPicked(null))
        advanceUntilIdle()
        assertNull(repo.list("alice").first { it.name == "Observações" }.folderId)
        assertNull(editor.uiState.value.moveFolders)

        vm.onEvent(VaultListEvent.CloseFolder)
        vm.onEvent(VaultListEvent.Refresh)
        advanceUntilIdle()
        assertEquals(listOf("Observações"), vm.uiState.value.visibleEntries.map { it.name })
        assertEquals(1, vm.uiState.value.childCount(folder.id))
        vm.onEvent(VaultListEvent.QueryChanged("alug"))
        assertEquals("a busca olha todas as pastas", listOf("aluguel.pdf"), vm.uiState.value.visibleEntries.map { it.name })
        vm.onEvent(VaultListEvent.QueryChanged(""))

        vm.onEvent(VaultListEvent.DeleteFolderRequested(folder.id))
        assertEquals(VaultFolderDialog.Delete(folder, itemCount = 1, folderCount = 0), vm.uiState.value.dialog)
        vm.onEvent(VaultListEvent.DialogDismissed)
        vm.onEvent(VaultListEvent.MoveEntryRequested(entry.id))
        assertEquals(folder.id, (vm.uiState.value.dialog as VaultFolderDialog.Move).currentId)
        vm.onEvent(VaultListEvent.MoveTargetPicked(null))
        advanceUntilIdle()
        assertEquals(setOf("aluguel.pdf", "Observações"), vm.uiState.value.visibleEntries.map { it.name }.toSet())

        vm.onEvent(VaultListEvent.OpenFolder(folder.id))
        assertEquals(folder.id, vm.uiState.value.currentFolderId)
        vm.onEvent(VaultListEvent.Lock)
        advanceUntilIdle()
        assertNull(vm.uiState.value.folderId)
        assertTrue(vm.uiState.value.folders.isEmpty())
    }
}
