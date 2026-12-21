package com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract

import com.vfdeginformatica.mysuperapp.domain.model.AccessLog
import com.vfdeginformatica.mysuperapp.domain.model.CityAccessStatistics
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope

data class AccessLogMapUiState(
    val isLoading: Boolean = false,
    val accessLogs: List<AccessLog> = emptyList(),
    val cityStatistics: List<CityAccessStatistics> = emptyList(),
    val selectedCity: String? = null,
    val errorMessage: String = "",
    val viewMode: MapViewMode = MapViewMode.MAP,
    val selectedLog: AccessLog? = null,
    val isDeleting: Boolean = false,
    /** Locais manuais deste QR; `accessLogs` já vem com eles aplicados. */
    val locationOverrides: List<ScanLocationOverride> = emptyList(),
    /** Escolha do local manual em andamento; `null` = fechada. */
    val locationPicker: LocationPickerState? = null,
    val isRemovingLocation: Boolean = false
) {
    /**
     * Number of accesses originated from an NFC tap.
     */
    val nfcAccessCount: Int
        get() = accessLogs.count { it.source.equals("nfc", ignoreCase = true) }

    /**
     * Number of accesses originated from a QR code scan.
     * Logs without a recorded source (created before NFC support existed) are treated as QR accesses.
     */
    val qrAccessCount: Int
        get() = accessLogs.size - nfcAccessCount
}

/** Escolha do local manual a partir de uma leitura ([log]). */
data class LocationPickerState(
    val log: AccessLog,
    val query: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = "",
    /** A quais leituras o local vai valer; por padrão, só a esta. */
    val scope: ScanLocationScope = ScanLocationScope.LOG,
    val isSearching: Boolean = false,
    /** Esperando a posição atual do aparelho ("Usar minha localização"). */
    val isLocating: Boolean = false,
    val isSaving: Boolean = false,
    val message: String? = null,
    /** Muda quando o mapa deve ir até o pino (resultado de busca), não a cada toque no mapa. */
    val cameraMoves: Int = 0,
) {
    val hasPosition: Boolean get() = latitude != null && longitude != null
    val isBusy: Boolean get() = isSearching || isLocating || isSaving
    val canSave: Boolean get() = hasPosition && !isBusy
}

enum class MapViewMode {
    MAP,
    CITY_LIST,
    LOG_LIST
}

sealed interface AccessLogMapEvent {
    data class OnLoadAccessLogs(val qrCodeId: String) : AccessLogMapEvent
    data class OnSelectCity(val city: String) : AccessLogMapEvent
    data object OnClearCityFilter : AccessLogMapEvent
    data object OnToggleViewMode : AccessLogMapEvent
    data object OnShowLogList : AccessLogMapEvent
    data class OnSelectLog(val log: AccessLog) : AccessLogMapEvent
    data object OnClearSelectedLog : AccessLogMapEvent
    data class OnDeleteLog(val qrCodeId: String, val logId: String) : AccessLogMapEvent

    // Local manual das leituras
    data class OnEditLocation(val log: AccessLog) : AccessLogMapEvent
    data class OnLocationQueryChanged(val query: String) : AccessLogMapEvent
    data object OnSearchLocation : AccessLogMapEvent

    /** Põe o pino onde o aparelho está agora (a permissão já foi concedida). */
    data object OnUseDeviceLocation : AccessLogMapEvent
    data object OnLocationPermissionDenied : AccessLogMapEvent
    data class OnLocationPinMoved(val latitude: Double, val longitude: Double) : AccessLogMapEvent
    data class OnLocationScopeChanged(val scope: ScanLocationScope) : AccessLogMapEvent
    data object OnSaveLocation : AccessLogMapEvent
    data object OnDismissLocationPicker : AccessLogMapEvent
    data class OnRemoveManualLocation(val log: AccessLog) : AccessLogMapEvent
}

sealed interface AccessLogMapEffect {
    data class ShowToast(val message: String) : AccessLogMapEffect
    data class ShowError(val error: String) : AccessLogMapEffect
}
