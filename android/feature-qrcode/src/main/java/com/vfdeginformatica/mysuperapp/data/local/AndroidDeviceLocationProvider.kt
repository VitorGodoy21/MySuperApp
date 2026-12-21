package com.vfdeginformatica.mysuperapp.data.local

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationProvider
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Posição atual pelo `LocationManager` do sistema (sem dependência extra). Tenta o provedor
 * combinado do Android 12+, depois GPS e rede; se nenhum responder a tempo, aceita uma posição
 * conhecida há poucos minutos.
 */
class AndroidDeviceLocationProvider(
    private val context: Context,
    private val timeoutMs: Long = TIMEOUT_MS,
) : DeviceLocationProvider {

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Conferida logo abaixo, antes de qualquer consulta.
    override suspend fun current(): DeviceLocationResult {
        val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (!fine && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) return DeviceLocationResult.PermissionDenied
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return DeviceLocationResult.Unavailable
        if (!LocationManagerCompat.isLocationEnabled(manager)) return DeviceLocationResult.Disabled

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            if (fine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
        if (providers.isEmpty()) return DeviceLocationResult.Disabled

        return try {
            // Um provedor por vez, dividindo o tempo: o primeiro que responder vale.
            val each = timeoutMs / providers.size
            val fresh = providers.firstNotNullOfOrNull { provider -> withTimeoutOrNull(each) { request(manager, provider) } }
            val location = fresh ?: providers.mapNotNull { manager.getLastKnownLocation(it) }
                .filter { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos <= MAX_LAST_KNOWN_AGE_NANOS }
                .maxByOrNull { it.elapsedRealtimeNanos }
            location?.let { DeviceLocationResult.Found(it.latitude, it.longitude) } ?: DeviceLocationResult.Unavailable
        } catch (e: SecurityException) {
            Log.w(TAG, "current: permission revoked")
            DeviceLocationResult.PermissionDenied
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun request(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                if (continuation.isActive) continuation.resume(it)
            }
        }

    private companion object {
        const val TAG = "DeviceLocationProvider"
        const val TIMEOUT_MS = 15_000L
        const val MAX_LAST_KNOWN_AGE_NANOS = 5L * 60 * 1_000_000_000
    }
}
