package com.vfdeginformatica.mysuperapp.data.local.datasource

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Tempo decorrido que não depende da data e hora ajustáveis nas configurações do aparelho.
 * É por ele que se mede há quanto tempo o servidor confirmou o estado do bloqueio.
 */
interface SecurityLockClock {
    /** Milissegundos desde a última inicialização do aparelho. */
    fun elapsedRealtime(): Long

    /** Quantas vezes o aparelho já foi iniciado; -1 quando o sistema não informa. */
    fun bootCount(): Int
}

class AndroidSecurityLockClock(private val context: Context) : SecurityLockClock {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
}
