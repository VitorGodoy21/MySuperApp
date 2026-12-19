package com.vfdeginformatica.mysuperapp.vault

import androidx.lifecycle.SavedStateHandle
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultFilter
import com.vfdeginformatica.mysuperapp.domain.model.VaultPreview
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ExportVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultEntriesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultNoteUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ImportVaultFilesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.LoadVaultPreviewUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.OpenVaultUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RenameVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SaveVaultNoteUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.CreateVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultFoldersUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RenameVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.WipeVaultUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.VaultFileViewViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.VaultListViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.VaultNoteDetailViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModelsTest {
    private val dispatcher = StandardTestDispatcher()
    private val vault = VaultFixture(dispatcher)
    private val repository = vault.repository
    private val openVault = OpenVaultUseCase(repository, vault.authenticator)

    @Before fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun cleanup() {
        Dispatchers.resetMain()
        vault.close()
    }

    private fun list() = VaultListViewModel(
        repository, openVault, WipeVaultUseCase(repository), GetVaultEntriesUseCase(repository),
        ImportVaultFilesUseCase(repository, vault.documents),
        CreateVaultFolderUseCase(repository), RenameVaultFolderUseCase(repository), MoveVaultFolderUseCase(repository),
        DeleteVaultFolderUseCase(repository), MoveVaultEntryUseCase(repository),
    )

    private fun viewer(id: String) = VaultFileViewViewModel(
        SavedStateHandle(mapOf("entryId" to id)), repository, GetVaultEntryUseCase(repository),
        LoadVaultPreviewUseCase(repository), ExportVaultEntryUseCase(repository, vault.documents),
        RenameVaultEntryUseCase(repository), DeleteVaultEntryUseCase(repository),
        GetVaultFoldersUseCase(repository), MoveVaultEntryUseCase(repository),
    )

    private fun editor(id: String? = null, folderId: String? = null) = VaultNoteDetailViewModel(
        SavedStateHandle(mapOf("entryId" to id, "folderId" to folderId)), repository, GetVaultNoteUseCase(repository),
        SaveVaultNoteUseCase(repository), DeleteVaultEntryUseCase(repository), openVault,
        GetVaultFoldersUseCase(repository), MoveVaultEntryUseCase(repository),
    )

    private fun <T> TestScope.collect(flow: Flow<T>): List<T> {
        val items = mutableListOf<T>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.toList(items) }
        return items
    }

    @Test
    fun `list creates, imports, locks and unlocks through device authentication`() = runTest(dispatcher) {
        val vm = list()
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertEquals(VaultStatus.NotCreated, vm.uiState.value.status)

        vault.authenticator.result = VaultAuthResult.Cancelled
        vm.onEvent(VaultListEvent.Create(null))
        advanceUntilIdle()
        assertEquals(VaultStatus.NotCreated, vm.uiState.value.status)
        assertTrue(effects.isEmpty())

        vault.authenticator.result = VaultAuthResult.Success
        vm.onEvent(VaultListEvent.Create(null))
        advanceUntilIdle()
        assertEquals(VaultStatus.Unlocked, vm.uiState.value.status)
        assertFalse(vm.uiState.value.isAuthenticating)

        vault.documents.add("uri:1", "Contrato.pdf", byteArrayOf(1, 2, 3), "application/pdf")
        vm.onEvent(VaultListEvent.PickerOpened)
        assertTrue(vault.session.externalFlowActive)
        vm.onEvent(VaultListEvent.FilesPicked(listOf("uri:1", "uri:inexistente")))
        advanceUntilIdle()
        assertFalse(vault.session.externalFlowActive)
        assertNull(vm.uiState.value.importProgress)
        assertEquals(listOf("Contrato.pdf"), vm.uiState.value.entries.map { it.name })
        val message = (effects.single() as VaultListEffect.ShowMessage).message
        assertTrue(message.contains("1 arquivo guardado"))
        assertTrue(message.contains("Arquivo 2"))

        repository.saveNote("alice", null, "Anotação", "texto")
        vm.onEvent(VaultListEvent.Refresh)
        advanceUntilIdle()
        vm.onEvent(VaultListEvent.FilterChanged(VaultFilter.NOTES))
        assertEquals(listOf("Anotação"), vm.uiState.value.visibleEntries.map { it.name })
        vm.onEvent(VaultListEvent.FilterChanged(VaultFilter.ALL))
        vm.onEvent(VaultListEvent.QueryChanged("anotacao"))
        assertEquals(listOf("Anotação"), vm.uiState.value.visibleEntries.map { it.name })

        vm.onEvent(VaultListEvent.Lock)
        advanceUntilIdle()
        assertEquals(VaultStatus.Locked, vm.uiState.value.status)
        assertTrue(vm.uiState.value.entries.isEmpty())

        vault.authenticator.result = VaultAuthResult.Failed("Muitas tentativas")
        vm.onEvent(VaultListEvent.Unlock(null))
        advanceUntilIdle()
        assertEquals(VaultStatus.Locked, vm.uiState.value.status)
        assertEquals("Muitas tentativas", (effects.last() as VaultListEffect.ShowMessage).message)

        vault.authenticator.result = VaultAuthResult.Success
        vm.onEvent(VaultListEvent.Unlock(null))
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.entries.size)
    }

    @Test
    fun `list never shows one account's vault to another and can wipe`() = runTest(dispatcher) {
        vault.createUnlocked()
        repository.saveNote("alice", null, "Da Alice", "segredo")
        val vm = list()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.entries.size)
        assertTrue(vm.consumeAutoPrompt())
        assertFalse(vm.consumeAutoPrompt())

        vault.account.user.value = "bob"
        advanceUntilIdle()
        assertEquals(VaultStatus.NotCreated, vm.uiState.value.status)
        assertTrue(vm.uiState.value.entries.isEmpty())

        vault.account.user.value = null
        advanceUntilIdle()
        assertEquals(VaultStatus.NoAccount, vm.uiState.value.status)

        vault.account.user.value = "alice"
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.entries.size)
        vm.onEvent(VaultListEvent.WipeRequested)
        assertTrue(vm.uiState.value.showWipeConfirmation)
        vm.onEvent(VaultListEvent.WipeConfirmed)
        advanceUntilIdle()
        assertEquals(VaultStatus.NotCreated, vm.uiState.value.status)
        assertTrue(vm.uiState.value.entries.isEmpty())
    }

    @Test
    fun `viewer previews, renames, exports and leaves when the vault locks`() = runTest(dispatcher) {
        vault.createUnlocked()
        vault.documents.add("uri:1", "leia.txt", "olá cofre".toByteArray(), "text/plain")
        vault.documents.openInput("uri:1").use { repository.importFile("alice", vault.documents.describe("uri:1"), it) }
        val id = repository.list("alice").single().id
        val vm = viewer(id)
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertEquals("olá cofre", (vm.uiState.value.preview as VaultPreview.Text).text)

        vm.onEvent(VaultFileViewEvent.RenameRequested)
        vm.onEvent(VaultFileViewEvent.RenameChanged("novo nome.txt"))
        vm.onEvent(VaultFileViewEvent.RenameConfirmed)
        advanceUntilIdle()
        assertEquals("novo nome.txt", vm.uiState.value.entry?.name)

        vm.onEvent(VaultFileViewEvent.PickerOpened)
        vm.onEvent(VaultFileViewEvent.ExportPicked("uri:saida"))
        advanceUntilIdle()
        assertEquals("olá cofre", String(vault.documents.outputs.getValue("uri:saida").toByteArray()))
        assertTrue(effects.single() is VaultFileViewEffect.ShowMessage)
        assertFalse(vault.session.externalFlowActive)

        repository.lock()
        advanceUntilIdle()
        assertEquals(VaultFileViewEffect.NavigateUp, effects.last())
        assertNull(vm.uiState.value.preview)
        assertNull(vm.uiState.value.entry)
    }

    @Test
    fun `viewer deletes the entry and unsupported types have no preview`() = runTest(dispatcher) {
        vault.createUnlocked()
        val entry = repository.importFile(
            "alice", VaultDocumentInfo("dados.bin", "application/octet-stream", 2),
            byteArrayOf(1, 2).inputStream(),
        )
        val vm = viewer(entry.id)
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertNull((vm.uiState.value.preview as VaultPreview.Unavailable).reason)

        vm.onEvent(VaultFileViewEvent.DeleteRequested)
        vm.onEvent(VaultFileViewEvent.DeleteConfirmed)
        advanceUntilIdle()
        assertEquals(listOf<VaultFileViewEffect>(VaultFileViewEffect.NavigateUp), effects)
        assertTrue(repository.list("alice").isEmpty())
    }

    @Test
    fun `note editor saves, keeps an unsaved draft across a lock and discards on confirmation`() = runTest(dispatcher) {
        vault.createUnlocked()
        val vm = editor()
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canSave)

        vm.onEvent(VaultNoteDetailEvent.TitleChanged("Wi-Fi "))
        vm.onEvent(VaultNoteDetailEvent.TextChanged("senha: abc"))
        assertTrue(vm.uiState.value.canSave)
        vm.onEvent(VaultNoteDetailEvent.Save)
        advanceUntilIdle()
        val id = checkNotNull(vm.uiState.value.id)
        assertFalse(vm.uiState.value.isDirty)
        assertEquals("Wi-Fi", vm.uiState.value.title)

        vm.onEvent(VaultNoteDetailEvent.TextChanged("senha: xyz"))
        repository.lock()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isLocked)
        assertFalse(vm.uiState.value.canSave)
        assertEquals("senha: xyz", vm.uiState.value.text)
        assertFalse(effects.contains(VaultNoteDetailEffect.NavigateUp))

        vm.onEvent(VaultNoteDetailEvent.Unlock(null))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLocked)
        vm.onEvent(VaultNoteDetailEvent.Save)
        advanceUntilIdle()
        assertEquals("senha: xyz", String(repository.readBytes("alice", id, 1024)))
        assertEquals(1, repository.list("alice").size)

        vm.onEvent(VaultNoteDetailEvent.TextChanged("rascunho"))
        vm.onEvent(VaultNoteDetailEvent.Back)
        assertTrue(vm.uiState.value.showDiscardConfirmation)
        vm.onEvent(VaultNoteDetailEvent.DiscardConfirmed)
        advanceUntilIdle()
        assertEquals(VaultNoteDetailEffect.NavigateUp, effects.last())
        assertEquals("senha: xyz", String(repository.readBytes("alice", id, 1024)))
    }

    @Test
    fun `note editor loads an existing note and leaves without a draft when locked or on account change`() =
        runTest(dispatcher) {
            vault.createUnlocked()
            val note = repository.saveNote("alice", null, "Existente", "conteúdo")
            val vm = editor(note.id)
            val effects = collect(vm.effect)
            advanceUntilIdle()
            assertEquals("conteúdo", vm.uiState.value.text)
            assertFalse(vm.uiState.value.isDirty)

            repository.lock()
            advanceUntilIdle()
            assertEquals(listOf<VaultNoteDetailEffect>(VaultNoteDetailEffect.NavigateUp), effects)
            assertEquals("", vm.uiState.value.text)

            vault.keys.authenticated = true
            repository.unlock("alice")
            val dirty = editor(note.id)
            val dirtyEffects = collect(dirty.effect)
            advanceUntilIdle()
            dirty.onEvent(VaultNoteDetailEvent.TextChanged("rascunho da alice"))
            vault.account.user.value = "bob"
            advanceUntilIdle()
            assertEquals(VaultNoteDetailEffect.NavigateUp, dirtyEffects.last())
            assertEquals("", dirty.uiState.value.text)
        }
}
