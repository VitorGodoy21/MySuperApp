package com.vfdeginformatica.mysuperapp.domain.repository

/** Posição atual do aparelho, pedida uma única vez. A permissão é tratada por quem chama. */
interface DeviceLocationProvider {
    suspend fun current(): DeviceLocationResult
}

sealed interface DeviceLocationResult {
    data class Found(val latitude: Double, val longitude: Double) : DeviceLocationResult

    /** A localização do aparelho está desligada nas configurações. */
    data object Disabled : DeviceLocationResult

    /** O app não tem permissão de localização. */
    data object PermissionDenied : DeviceLocationResult

    /** Ligada, mas o aparelho não conseguiu uma posição a tempo (sem sinal de GPS ou de rede). */
    data object Unavailable : DeviceLocationResult
}
