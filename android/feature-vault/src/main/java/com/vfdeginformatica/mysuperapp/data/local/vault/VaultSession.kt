package com.vfdeginformatica.mysuperapp.data.local.vault

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import com.vfdeginformatica.mysuperapp.domain.repository.VaultLockedException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

interface VaultAccount {
    fun observeUserId(): Flow<String?>
    fun currentUserId(): String?
}

class FirebaseVaultAccount(private val auth: FirebaseAuth) : VaultAccount {
    override fun currentUserId(): String? = auth.currentUser?.uid

    override fun observeUserId(): Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()
}

/**
 * Chave mestra do cofre aberto, mantida apenas em memória. [lock] zera a cópia guardada aqui;
 * operações em andamento terminam com a cifra que já tinham e as seguintes falham.
 */
class VaultSession(private val ciphers: VaultCipherFactory) {
    private val guard = Any()
    private var masterKey: ByteArray? = null
    private val lockListeners = CopyOnWriteArrayList<() -> Unit>()
    private val unlocked = MutableStateFlow<String?>(null)

    val unlockedUserId: StateFlow<String?> = unlocked.asStateFlow()

    @Volatile
    var externalFlowActive: Boolean = false

    fun addOnLockListener(listener: () -> Unit) {
        lockListeners += listener
    }

    fun open(userId: String, key: ByteArray) {
        synchronized(guard) {
            masterKey?.fill(0)
            masterKey = key.copyOf()
            unlocked.value = userId
        }
    }

    fun cipher(userId: String): VaultCipher = synchronized(guard) {
        val key = masterKey
        if (key == null || unlocked.value != userId) throw VaultLockedException()
        ciphers.create(key)
    }

    fun lock() {
        synchronized(guard) {
            masterKey?.fill(0)
            masterKey = null
            unlocked.value = null
            externalFlowActive = false
        }
        lockListeners.forEach { runCatching(it) }
    }
}

/**
 * Bloqueia o cofre quando a conta muda e quando o app vai para segundo plano. Com um seletor do
 * sistema aberto pelo cofre, o bloqueio espera [graceMillis] para que o resultado possa voltar.
 */
class VaultAutoLocker(
    private val session: VaultSession,
    private val account: VaultAccount,
    private val store: VaultFileStore,
    private val graceMillis: Long = 2 * 60 * 1000L,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val lockNow = Runnable { session.lock() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    fun start() {
        if (started) return
        started = true
        // Cópias em claro do visualizador de PDF não sobrevivem ao bloqueio nem a uma nova abertura do app.
        session.addOnLockListener { store.clearTemp() }
        scope.launch(Dispatchers.IO) { store.clearTemp() }
        handler.post {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    if (session.externalFlowActive) handler.postDelayed(lockNow, graceMillis) else session.lock()
                }

                override fun onStart(owner: LifecycleOwner) {
                    handler.removeCallbacks(lockNow)
                }
            })
        }
        scope.launch {
            account.observeUserId().collect { userId ->
                if (session.unlockedUserId.value != userId) session.lock()
            }
        }
    }
}
