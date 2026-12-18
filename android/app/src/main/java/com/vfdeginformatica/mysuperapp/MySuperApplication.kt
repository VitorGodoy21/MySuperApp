package com.vfdeginformatica.mysuperapp

import android.app.Application
import com.vfdeginformatica.mysuperapp.common.FirebaseAppCheckInitializer
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAutoLocker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MySuperApplication : Application() {

    @Inject
    lateinit var vaultAutoLocker: VaultAutoLocker

    override fun onCreate() {
        super.onCreate()
        FirebaseAppCheckInitializer.initialize(
            application = this,
            isDebuggable = BuildConfig.IS_DEBUGGABLE
        )
        // O cofre bloqueia sozinho em segundo plano e na troca de conta, mesmo sem a tela aberta.
        vaultAutoLocker.start()
    }
}
