package com.vfdeginformatica.mysuperapp.vault

import androidx.lifecycle.SavedStateHandle
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordOptions
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ConnectVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultPasswordUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DisableVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.EnableVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultPasswordUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultPasswordsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultSyncStatusUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.OpenVaultUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RevealVaultRecoveryKeyUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SaveVaultPasswordUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SyncVaultPasswordsUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.VaultPasswordDetailViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.VaultPasswordListViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultSyncBadge
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.VaultPasswordSyncViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEvent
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
class VaultPasswordViewModelsTest {
    private val dispatcher = StandardTestDispatcher()
    private val vault = VaultFixture(dispatcher)
    private val repository = vault.repository
    private val passwords = vault.passwords
    private val openVault = OpenVaultUseCase(repository, vault.authenticator)

    @Before fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun cleanup() {
        Dispatchers.resetMain()
        vault.close()
    }

    private fun list() = VaultPasswordListViewModel(
        repository, GetVaultPasswordsUseCase(passwords), GetVaultSyncStatusUseCase(passwords, repository, vault.files),
        SyncVaultPasswordsUseCase(passwords),
    )

    private fun detail(id: String? = null) = VaultPasswordDetailViewModel(
        SavedStateHandle(mapOf("entryId" to id)), repository, GetVaultPasswordUseCase(passwords),
        SaveVaultPasswordUseCase(passwords), DeleteVaultPasswordUseCase(passwords), openVault,
    )

    private fun sync() = VaultPasswordSyncViewModel(
        repository, GetVaultSyncStatusUseCase(passwords, repository, vault.files),
        EnableVaultSyncUseCase(passwords, vault.files), ConnectVaultSyncUseCase(passwords),
        SyncVaultPasswordsUseCase(passwords), RevealVaultRecoveryKeyUseCase(passwords, vault.authenticator),
        DisableVaultSyncUseCase(passwords, vault.files),
    )

    private fun <T> TestScope.collect(flow: Flow<T>): List<T> {
        val items = mutableListOf<T>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.toList(items) }
        return items
    }

    @Test
    fun `list groups by letter, syncs when the backup is on and leaves when the vault locks`() = runTest(dispatcher) {
        vault.createUnlocked()
        passwords.save("alice", VaultPassword(title = "Banco", password = "x", isFavorite = true))
        passwords.save("alice", VaultPassword(title = "amazon", password = "x", username = "vitor"))
        val vm = list()
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertEquals(listOf("Favoritas", "A", "B"), vm.uiState.value.sections.map { it.label })
        assertEquals(VaultSyncBadge.OFF, vm.uiState.value.sync)
        vm.onEvent(VaultPasswordListEvent.QueryChanged("VITOR"))
        assertEquals(listOf("A"), vm.uiState.value.sections.map { it.label })
        vm.onEvent(VaultPasswordListEvent.QueryChanged(""))

        passwords.enableSync("alice", ByteArray(32) { 3 })
        passwords.save("alice", VaultPassword(title = "Correio", password = "x"))
        vm.onEvent(VaultPasswordListEvent.Refresh)
        advanceUntilIdle()
        assertEquals(VaultSyncBadge.SYNCED, vm.uiState.value.sync)
        assertEquals(2L, vault.remote.snapshot?.revision)
        assertEquals(3, vm.uiState.value.passwords.size)

        vault.remote.offline = true
        passwords.save("alice", VaultPassword(title = "Dropbox", password = "x"))
        vm.onEvent(VaultPasswordListEvent.Refresh)
        advanceUntilIdle()
        vm.onEvent(VaultPasswordListEvent.Refresh)
        advanceUntilIdle()
        assertEquals(VaultSyncBadge.FAILED, vm.uiState.value.sync)
        assertEquals(4, vm.uiState.value.passwords.size)
        assertEquals("a mesma falha só é avisada uma vez", 1, effects.filterIsInstance<VaultPasswordListEffect.ShowMessage>().size)

        repository.lock()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isClosed)
        assertTrue(vm.uiState.value.passwords.isEmpty())

        // Reaberto antes de a lista voltar à frente (ex.: pelo formulário), ela não fecha mais.
        repository.unlock("alice")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isClosed)
        assertEquals(4, vm.uiState.value.passwords.size)
    }

    @Test
    fun `detail creates with a generated password, copies and keeps an unsaved draft across a lock`() = runTest(dispatcher) {
        vault.createUnlocked()
        val vm = detail()
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isNew)
        assertFalse(vm.uiState.value.canSave)

        vm.onEvent(VaultPasswordDetailEvent.TitleChanged("Banco"))
        assertFalse("sem senha não salva", vm.uiState.value.canSave)
        vm.onEvent(VaultPasswordDetailEvent.GeneratorOpened)
        vm.onEvent(VaultPasswordDetailEvent.GeneratorChanged(VaultPasswordOptions(length = 16, symbols = false)))
        val generated = vm.uiState.value.generated
        assertEquals(16, generated.length)
        vm.onEvent(VaultPasswordDetailEvent.GeneratorChanged(VaultPasswordOptions(lowercase = false, uppercase = false, digits = false, symbols = false)))
        assertEquals("", vm.uiState.value.generated)
        vm.onEvent(VaultPasswordDetailEvent.GeneratorAccepted)
        assertEquals("", vm.uiState.value.form.password)
        vm.onEvent(VaultPasswordDetailEvent.GeneratorChanged(VaultPasswordOptions(length = 16, symbols = false)))
        vm.onEvent(VaultPasswordDetailEvent.GeneratorAccepted)
        assertNull(vm.uiState.value.generator)
        val password = vm.uiState.value.form.password
        assertEquals(16, password.length)

        vm.onEvent(VaultPasswordDetailEvent.CopyUsername)
        vm.onEvent(VaultPasswordDetailEvent.CopyPassword)
        advanceUntilIdle()
        assertEquals(listOf(password), effects.filterIsInstance<VaultPasswordDetailEffect.Copy>().map { it.text })

        vm.onEvent(VaultPasswordDetailEvent.Save)
        advanceUntilIdle()
        val id = vm.uiState.value.form.id
        assertTrue(id.isNotBlank())
        assertFalse(vm.uiState.value.isDirty)
        assertEquals(password, passwords.get("alice", id).password)

        vm.onEvent(VaultPasswordDetailEvent.UsernameChanged("vitor"))
        repository.lock()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isLocked)
        vm.onEvent(VaultPasswordDetailEvent.UsernameChanged("alterado com o cofre fechado"))
        vm.onEvent(VaultPasswordDetailEvent.CopyPassword)
        advanceUntilIdle()
        assertEquals("vitor", vm.uiState.value.form.username)
        assertEquals(1, effects.filterIsInstance<VaultPasswordDetailEffect.Copy>().size)
        assertFalse(effects.contains(VaultPasswordDetailEffect.NavigateUp))

        vm.onEvent(VaultPasswordDetailEvent.Unlock(null))
        advanceUntilIdle()
        vm.onEvent(VaultPasswordDetailEvent.Save)
        advanceUntilIdle()
        assertEquals("vitor", passwords.get("alice", id).username)
        assertEquals(1, passwords.list("alice").size)
    }

    @Test
    fun `detail edits and deletes an existing password and leaves on account change`() = runTest(dispatcher) {
        vault.createUnlocked()
        val saved = passwords.save("alice", VaultPassword(title = "Email", password = "antiga"))
        val vm = detail(saved.id)
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertEquals("antiga", vm.uiState.value.form.password)
        vm.onEvent(VaultPasswordDetailEvent.FavoriteToggled)
        vm.onEvent(VaultPasswordDetailEvent.Back)
        assertTrue(vm.uiState.value.showDiscardConfirmation)
        vm.onEvent(VaultPasswordDetailEvent.DiscardDismissed)
        vm.onEvent(VaultPasswordDetailEvent.Save)
        advanceUntilIdle()
        assertTrue(passwords.get("alice", saved.id).isFavorite)

        vm.onEvent(VaultPasswordDetailEvent.DeleteRequested)
        vm.onEvent(VaultPasswordDetailEvent.DeleteConfirmed)
        advanceUntilIdle()
        assertEquals(VaultPasswordDetailEffect.NavigateUp, effects.last())
        assertTrue(passwords.list("alice").isEmpty())

        val other = detail()
        val otherEffects = collect(other.effect)
        advanceUntilIdle()
        other.onEvent(VaultPasswordDetailEvent.TitleChanged("Rascunho da alice"))
        vault.account.user.value = "bob"
        advanceUntilIdle()
        assertEquals(VaultPasswordDetailEffect.NavigateUp, otherEffects.last())
        assertEquals("", other.uiState.value.form.title)
    }

    @Test
    fun `sync screen enables only after the key is confirmed and reveals it only after authentication`() = runTest(dispatcher) {
        vault.createUnlocked()
        passwords.save("alice", VaultPassword(title = "Banco", password = "x"))
        val vm = sync()
        val effects = collect(vm.effect)
        advanceUntilIdle()
        assertEquals(false, vm.uiState.value.status?.isEnabled)
        assertEquals(false, vm.uiState.value.status?.hasRemoteBackup)

        vm.onEvent(VaultPasswordSyncEvent.EnableRequested)
        val key = checkNotNull(vm.uiState.value.newKey)
        vm.onEvent(VaultPasswordSyncEvent.ConfirmationChanged("XXXXX"))
        assertFalse(vm.uiState.value.canConfirmNewKey)
        vm.onEvent(VaultPasswordSyncEvent.EnableConfirmed)
        advanceUntilIdle()
        assertNull(vault.remote.snapshot)

        vm.onEvent(VaultPasswordSyncEvent.ConfirmationChanged(" " + VaultRecoveryKey.lastGroup(key).lowercase()))
        assertTrue(vm.uiState.value.canConfirmNewKey)
        vm.onEvent(VaultPasswordSyncEvent.EnableConfirmed)
        advanceUntilIdle()
        assertEquals(true, vm.uiState.value.status?.isEnabled)
        assertNull(vm.uiState.value.newKey)
        assertEquals(1L, vault.remote.snapshot?.revision)

        vault.authenticator.result = VaultAuthResult.Cancelled
        vm.onEvent(VaultPasswordSyncEvent.RevealKey(null))
        advanceUntilIdle()
        assertNull(vm.uiState.value.revealedKey)
        vault.authenticator.result = VaultAuthResult.Success
        vm.onEvent(VaultPasswordSyncEvent.RevealKey(null))
        advanceUntilIdle()
        assertEquals(key, vm.uiState.value.revealedKey)

        repository.lock()
        advanceUntilIdle()
        assertNull("a chave não fica na tela de um cofre fechado", vm.uiState.value.revealedKey)
        assertEquals(VaultPasswordSyncEffect.NavigateUp, effects.last())
    }

    @Test
    fun `sync screen connects to an existing backup, rejects a wrong key and can delete the backup`() = runTest(dispatcher) {
        val other = VaultFixture(dispatcher, vault.remote, device = "b", storage = vault.storage)
        try {
            other.createUnlocked()
            other.passwords.save("alice", VaultPassword(title = "Do outro aparelho", password = "x"))
            val key = VaultRecoveryKey.generate()
            other.passwords.enableSync("alice", key)

            vault.createUnlocked()
            val vm = sync()
            val effects = collect(vm.effect)
            advanceUntilIdle()
            assertEquals(true, vm.uiState.value.status?.hasRemoteBackup)

            vm.onEvent(VaultPasswordSyncEvent.ConnectRequested)
            vm.onEvent(VaultPasswordSyncEvent.KeyInputChanged(VaultRecoveryKey.encode(VaultRecoveryKey.generate())))
            vm.onEvent(VaultPasswordSyncEvent.ConnectConfirmed)
            advanceUntilIdle()
            assertEquals(false, vm.uiState.value.status?.isEnabled)
            assertTrue((effects.last() as VaultPasswordSyncEffect.ShowMessage).message.contains("incorreta"))
            assertTrue(passwords.list("alice").isEmpty())

            vm.onEvent(VaultPasswordSyncEvent.KeyInputChanged(VaultRecoveryKey.encode(key).lowercase()))
            vm.onEvent(VaultPasswordSyncEvent.ConnectConfirmed)
            advanceUntilIdle()
            assertEquals(true, vm.uiState.value.status?.isEnabled)
            assertNull(vm.uiState.value.keyInput)
            assertEquals(listOf("Do outro aparelho"), passwords.list("alice").map { it.title })

            vm.onEvent(VaultPasswordSyncEvent.DisableRequested(deleteRemote = true))
            assertEquals(true, vm.uiState.value.disableWithRemote)
            vm.onEvent(VaultPasswordSyncEvent.DisableConfirmed)
            advanceUntilIdle()
            assertEquals(false, vm.uiState.value.status?.isEnabled)
            assertNull(vault.remote.snapshot)
            assertEquals(listOf("Do outro aparelho"), passwords.list("alice").map { it.title })
        } finally {
            other.close()
        }
    }
}
