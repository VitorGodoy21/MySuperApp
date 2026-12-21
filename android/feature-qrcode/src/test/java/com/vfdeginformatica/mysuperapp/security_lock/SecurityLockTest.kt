package com.vfdeginformatica.mysuperapp.security_lock

import com.vfdeginformatica.mysuperapp.data.local.datasource.CachedSecurityLock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockClock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorage
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SecurityLockRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SecurityLockRemoteDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.SecurityLockRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus.CHECKING
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus.LOCKED
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus.UNLOCKED
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus.UNVERIFIED
import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import com.vfdeginformatica.mysuperapp.domain.model.UserSession
import com.vfdeginformatica.mysuperapp.domain.repository.UserRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.login.LogoutUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.security_lock.RefreshSecurityLockUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.security_lock.UnlockSecurityLockUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.user.UnregisterFcmTokenUseCase
import com.vfdeginformatica.mysuperapp.notification.SecurityLockPushHandler
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.SecurityLockViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityLockTest {
    private val dispatcher = StandardTestDispatcher()

    private class FakeLocal : SecurityLockLocalStorage {
        val states = MutableStateFlow<Map<String, CachedSecurityLock>>(emptyMap())
        override fun observe(uid: String): Flow<CachedSecurityLock?> = states.map { it[uid] }
        override suspend fun saveConfirmed(uid: String, locked: Boolean, confirmedElapsed: Long, bootCount: Int) {
            states.value = states.value + (uid to CachedSecurityLock(locked, confirmedElapsed, bootCount))
        }
        override suspend fun markLocked(uid: String) {
            states.value = states.value + (uid to (states.value[uid]?.copy(locked = true) ?: CachedSecurityLock(true)))
        }
    }

    private class FakeRemote : SecurityLockRemoteDao {
        /** O que o servidor avisa, por conta; sem emissão = sem resposta (offline). */
        val server = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 8)

        /** Resposta à consulta direta; `null` = servidor inalcançável. */
        var fetchResult: Boolean? = null
        var fetches = 0
        var verifyResult: SecurityUnlockResult = SecurityUnlockResult.Unlocked
        val passwords = mutableListOf<String>()

        override fun observe(uid: String): Flow<Boolean> = server.filter { it.first == uid }.map { it.second }
        override suspend fun fetch(uid: String): Boolean? {
            fetches++
            return fetchResult
        }
        override suspend fun verify(password: String): SecurityUnlockResult {
            passwords += password
            return verifyResult
        }
    }

    private class FakeSession(session: UserSession) : UserSessionSecureStorage {
        val state = MutableStateFlow(session)
        override val sessionFlow: Flow<UserSession> = state
        override suspend fun getUserSession(): UserSession = state.value
        override suspend fun write(s: UserSession) { state.value = s }
        override suspend fun clear() { state.value = UserSession() }
    }

    private val local = FakeLocal()
    private val remote = FakeRemote()
    private val session = FakeSession(UserSession(id = "alice", isLoggedIn = true))

    /** Tempo decorrido do aparelho: anda junto com o tempo virtual dos testes. */
    private val clock = object : SecurityLockClock {
        var boot = 7
        override fun elapsedRealtime() = START + dispatcher.scheduler.currentTime
        override fun bootCount() = boot
    }
    private val repository = SecurityLockRepositoryImpl(
        remote, local, session, clock,
        startupWaitMs = 4_000, maxUnverifiedMs = DAY, recheckMs = 15 * MINUTE,
    )

    /** Estado confirmado pelo servidor há [age] ms, na inicialização atual do aparelho. */
    private suspend fun confirmed(uid: String, locked: Boolean, age: Long = 0) =
        local.saveConfirmed(uid, locked, clock.elapsedRealtime() - age, clock.boot)

    private fun confirmedNow(locked: Boolean) = CachedSecurityLock(locked, clock.elapsedRealtime(), clock.boot)

    @Before fun setup() = Dispatchers.setMain(dispatcher)

    @After fun cleanup() = Dispatchers.resetMain()

    private fun TestScope.observed(): List<SecurityLockStatus> {
        val values = mutableListOf<SecurityLockStatus>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.observe().toList(values) }
        return values
    }

    @Test
    fun `nothing is shown until the server answers, and a lock requested while the app was closed wins`() = runTest(dispatcher) {
        confirmed("alice", false)
        val values = observed()
        runCurrent()
        assertEquals("mesmo liberado há instantes, abrir o app espera o servidor", listOf(CHECKING), values)

        remote.server.emit("alice" to true)
        runCurrent()
        assertEquals(listOf(CHECKING, LOCKED), values)
        assertEquals(confirmedNow(true), local.states.value["alice"])
    }

    @Test
    fun `an account new to this device opens only after the server confirms there is no lock`() = runTest(dispatcher) {
        val values = observed()
        advanceTimeBy(3_999)
        assertEquals(listOf(CHECKING), values)
        advanceTimeBy(2)
        assertEquals("sem resposta e sem histórico, o app não abre", listOf(CHECKING, UNVERIFIED), values)

        remote.server.emit("alice" to false)
        runCurrent()
        assertEquals(UNLOCKED, values.last())
    }

    @Test
    fun `offline, a recent confirmation opens the app after the wait but an old one does not`() = runTest(dispatcher) {
        confirmed("alice", false, age = DAY - HOUR)
        val values = observed()
        advanceTimeBy(4_001)
        assertEquals(listOf(CHECKING, UNLOCKED), values)

        // Com o app aberto e sem rede, o prazo vence e o conteúdo sai da tela.
        advanceTimeBy(HOUR + 15 * MINUTE)
        assertEquals(UNVERIFIED, values.last())
        assertTrue(remote.fetches > 0)

        remote.fetchResult = false
        assertTrue(repository.refresh())
        runCurrent()
        assertEquals(UNLOCKED, values.last())
    }

    @Test
    fun `while online the periodic check keeps the confirmation fresh for days`() = runTest(dispatcher) {
        remote.fetchResult = false
        val values = observed()
        runCurrent()
        remote.server.emit("alice" to false)
        advanceTimeBy(3 * DAY)
        assertEquals(listOf(CHECKING, UNLOCKED), values)

        remote.fetchResult = true
        advanceTimeBy(15 * MINUTE)
        assertEquals("a consulta periódica também traz um bloqueio que o aviso não entregou", LOCKED, values.last())
    }

    @Test
    fun `after a reboot the device must hear from the server again`() = runTest(dispatcher) {
        confirmed("alice", false)
        clock.boot++
        val values = observed()
        advanceTimeBy(4_001)
        assertEquals("a contagem de tempo recomeçou: a confirmação antiga não vale", listOf(CHECKING, UNVERIFIED), values)

        remote.server.emit("alice" to false)
        runCurrent()
        assertEquals(UNLOCKED, values.last())
        assertEquals(confirmedNow(false), local.states.value["alice"])
    }

    @Test
    fun `a confirmation that cannot be placed in time never opens the app offline`() = runTest(dispatcher) {
        // Tempo decorrido "no futuro" (aparelho reiniciado sem contador de inicializações confiável).
        local.saveConfirmed("alice", false, clock.elapsedRealtime() + 3 * HOUR, clock.boot)
        val values = observed()
        advanceTimeBy(4_001)
        assertEquals(listOf(CHECKING, UNVERIFIED), values)

        local.saveConfirmed("bob", false, clock.elapsedRealtime(), -1)
        clock.boot = -1
        session.write(UserSession(id = "bob", isLoggedIn = true))
        advanceTimeBy(4_001)
        assertEquals("sem contador de inicializações não há como confiar na confirmação", UNVERIFIED, values.last())
    }

    @Test
    fun `a lock known to the device holds while offline and only the server releases it`() = runTest(dispatcher) {
        confirmed("alice", true)
        val values = observed()
        advanceTimeBy(3 * DAY)
        assertEquals("nem a espera nem o prazo liberam um bloqueio conhecido", listOf(LOCKED), values)

        remote.server.emit("bob" to false)
        runCurrent()
        assertEquals(listOf(LOCKED), values)

        remote.server.emit("alice" to false)
        runCurrent()
        assertEquals(listOf(LOCKED, UNLOCKED), values)
    }

    @Test
    fun `only an accepted password unlocks and the password goes to the server untouched`() = runTest(dispatcher) {
        confirmed("alice", true)
        val values = observed()
        runCurrent()

        remote.verifyResult = SecurityUnlockResult.WrongPassword(remainingAttempts = 3)
        assertEquals(SecurityUnlockResult.WrongPassword(3), repository.unlock("errada"))
        remote.verifyResult = SecurityUnlockResult.Failed("sem rede")
        repository.unlock("qualquer")
        remote.verifyResult = SecurityUnlockResult.TooManyAttempts(30)
        repository.unlock("outra")
        runCurrent()
        assertEquals(listOf(LOCKED), values)

        remote.verifyResult = SecurityUnlockResult.Unlocked
        assertEquals(SecurityUnlockResult.Unlocked, repository.unlock(" certa "))
        advanceTimeBy(4_001)
        assertEquals(UNLOCKED, values.last())
        assertEquals(" certa ", remote.passwords.last())
    }

    @Test
    fun `the lock belongs to the account and signing out never exposes another one`() = runTest(dispatcher) {
        confirmed("alice", true)
        val values = observed()
        runCurrent()
        assertEquals(listOf(LOCKED), values)

        session.clear()
        runCurrent()
        assertEquals("sem conta não há o que bloquear", UNLOCKED, values.last())
        assertTrue(repository.unlock("x") is SecurityUnlockResult.Failed)
        assertFalse(repository.refresh())
        assertTrue(remote.passwords.isEmpty())

        session.write(UserSession(id = "bob", isLoggedIn = true))
        runCurrent()
        assertEquals("outra conta espera a resposta dela, sem herdar o estado anterior", CHECKING, values.last())
        remote.server.emit("bob" to false)
        runCurrent()
        assertEquals(UNLOCKED, values.last())

        session.write(UserSession(id = "alice", isLoggedIn = true))
        runCurrent()
        assertEquals("ao entrar de novo o bloqueio continua", LOCKED, values.last())
    }

    @Test
    fun `the lock push locks only the signed in account and is not a server confirmation`() = runTest(dispatcher) {
        local.saveConfirmed("alice", false, 123, 7)
        val handler = SecurityLockPushHandler(local, session)
        handler.onLockRequested()
        assertEquals(mapOf("alice" to CachedSecurityLock(true, 123, 7)), local.states.value)

        session.clear()
        local.states.value = emptyMap()
        handler.onLockRequested()
        assertTrue(local.states.value.isEmpty())
    }

    @Test
    fun `server answers map to results and anything unexpected keeps the app locked`() {
        val parse = SecurityLockRemoteDaoImpl::parseVerifyResponse
        assertEquals(SecurityUnlockResult.Unlocked, parse(mapOf("ok" to true)))
        assertEquals(
            SecurityUnlockResult.WrongPassword(2),
            parse(mapOf("ok" to false, "code" to "WRONG_PASSWORD", "remainingAttempts" to 2L, "retryAfterSeconds" to 0)),
        )
        assertEquals(
            SecurityUnlockResult.TooManyAttempts(300),
            parse(mapOf("ok" to false, "code" to "TOO_MANY_ATTEMPTS", "retryAfterSeconds" to 300.0)),
        )
        assertEquals(SecurityUnlockResult.TooManyAttempts(1), parse(mapOf("ok" to false, "code" to "TOO_MANY_ATTEMPTS")))
        assertEquals(SecurityUnlockResult.NoPassword, parse(mapOf("ok" to false, "code" to "NO_PASSWORD")))
        listOf(null, emptyMap<String, Any>(), mapOf("ok" to "true"), mapOf("ok" to false, "code" to "OUTRO")).forEach {
            assertTrue(parse(it) is SecurityUnlockResult.Failed)
        }
    }

    // ---- Tela de bloqueio ----

    private val users: UserRepository = mock()

    private fun screen() = SecurityLockViewModel(
        UnlockSecurityLockUseCase(repository),
        RefreshSecurityLockUseCase(repository),
        LogoutUseCase(users, UnregisterFcmTokenUseCase(users)),
    )

    @Test
    fun `lock screen reports wrong passwords, never keeps what was typed and waits when told to`() = runTest(dispatcher) {
        confirmed("alice", true)
        val vm = screen()
        assertFalse(vm.uiState.value.canSubmit)

        remote.verifyResult = SecurityUnlockResult.WrongPassword(1)
        vm.onEvent(SecurityLockEvent.PasswordChanged("palpite"))
        assertTrue(vm.uiState.value.canSubmit)
        vm.onEvent(SecurityLockEvent.Submit)
        vm.onEvent(SecurityLockEvent.Submit)
        runCurrent()
        assertEquals(listOf("palpite"), remote.passwords)
        assertEquals("", vm.uiState.value.password)
        assertTrue(vm.uiState.value.message.orEmpty().contains("Resta 1 tentativa"))

        remote.verifyResult = SecurityUnlockResult.TooManyAttempts(90)
        vm.onEvent(SecurityLockEvent.PasswordChanged("outro"))
        vm.onEvent(SecurityLockEvent.Submit)
        runCurrent()
        assertEquals(90, vm.uiState.value.waitSeconds)
        assertEquals("1:30", vm.uiState.value.waitLabel)
        vm.onEvent(SecurityLockEvent.PasswordChanged("mais um"))
        assertFalse("durante a espera nada é enviado", vm.uiState.value.canSubmit)
        vm.onEvent(SecurityLockEvent.Submit)
        advanceTimeBy(89_500)
        assertEquals(2, remote.passwords.size)
        assertEquals(1, vm.uiState.value.waitSeconds)
        advanceTimeBy(1_000)
        assertEquals(0, vm.uiState.value.waitSeconds)
        assertNull(vm.uiState.value.message)
        assertTrue(vm.uiState.value.canSubmit)

        remote.verifyResult = SecurityUnlockResult.Failed("Sem conexão")
        vm.onEvent(SecurityLockEvent.Submit)
        runCurrent()
        assertEquals("Sem conexão", vm.uiState.value.message)
        assertEquals(true, local.states.value["alice"]?.locked)

        remote.verifyResult = SecurityUnlockResult.Unlocked
        vm.onEvent(SecurityLockEvent.PasswordChanged("certa"))
        vm.onEvent(SecurityLockEvent.Submit)
        runCurrent()
        assertNull(vm.uiState.value.message)
        assertEquals(false, local.states.value["alice"]?.locked)
    }

    @Test
    fun `a lock without a password can only be released from the portal`() = runTest(dispatcher) {
        val vm = screen()
        remote.verifyResult = SecurityUnlockResult.NoPassword
        vm.onEvent(SecurityLockEvent.PasswordChanged("123456"))
        vm.onEvent(SecurityLockEvent.Submit)
        runCurrent()
        assertTrue(vm.uiState.value.portalOnly)
        vm.onEvent(SecurityLockEvent.PasswordChanged("123456"))
        assertFalse(vm.uiState.value.canSubmit)
    }

    @Test
    fun `retrying without the server keeps waiting and says so`() = runTest(dispatcher) {
        val vm = screen()
        vm.onEvent(SecurityLockEvent.Retry)
        assertTrue(vm.uiState.value.isChecking)
        runCurrent()
        assertFalse(vm.uiState.value.isChecking)
        assertTrue(vm.uiState.value.message.orEmpty().contains("sem resposta"))
        assertNull(local.states.value["alice"])

        remote.fetchResult = false
        vm.onEvent(SecurityLockEvent.Retry)
        runCurrent()
        assertNull(vm.uiState.value.message)
        assertEquals(confirmedNow(false), local.states.value["alice"])
    }

    @Test
    fun `signing out from the lock screen leaves the account locked`() = runTest(dispatcher) {
        confirmed("alice", true)
        `when`(users.logout()).thenReturn(false, true)
        val vm = screen()
        val effects = mutableListOf<SecurityLockEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effect.toList(effects) }

        vm.onEvent(SecurityLockEvent.SignOut)
        advanceUntilIdle()
        assertTrue(effects.isEmpty())
        assertFalse(vm.uiState.value.isSigningOut)
        assertTrue(vm.uiState.value.message.orEmpty().isNotEmpty())

        vm.onEvent(SecurityLockEvent.SignOut)
        advanceUntilIdle()
        assertEquals(listOf<SecurityLockEffect>(SecurityLockEffect.SignedOut), effects)
        assertEquals(true, local.states.value["alice"]?.locked)
    }

    private companion object {
        const val START = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
