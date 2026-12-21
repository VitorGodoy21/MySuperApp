package com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.data.mapper.groupByCityStatistics
import com.vfdeginformatica.mysuperapp.domain.model.AccessLog
import com.vfdeginformatica.mysuperapp.domain.model.GeocodedPlace
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocation
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope
import com.vfdeginformatica.mysuperapp.domain.model.withManualLocations
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.DeleteAccessLogUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.DescribePositionUseCase
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationResult
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.GetAccessLogsWithLocationsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.GetDeviceLocationUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.GetScanLocationOverridesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.RemoveScanLocationUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.SearchAddressUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.SetScanLocationUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.LocationPickerState
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.MapViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccessLogMapViewModel @Inject constructor(
    private val getAccessLogsWithLocationsUseCase: GetAccessLogsWithLocationsUseCase,
    private val deleteAccessLogUseCase: DeleteAccessLogUseCase,
    private val getScanLocationOverridesUseCase: GetScanLocationOverridesUseCase,
    private val setScanLocationUseCase: SetScanLocationUseCase,
    private val removeScanLocationUseCase: RemoveScanLocationUseCase,
    private val searchAddressUseCase: SearchAddressUseCase,
    private val describePositionUseCase: DescribePositionUseCase,
    private val getDeviceLocationUseCase: GetDeviceLocationUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccessLogMapUiState())
    val uiState: StateFlow<AccessLogMapUiState> = _uiState.asStateFlow()

    private val _effect = MutableSharedFlow<AccessLogMapEffect>()
    val effect: SharedFlow<AccessLogMapEffect> = _effect.asSharedFlow()

    // stored to reload after delete
    private var currentQrCodeId: String = ""

    /** Acessos como vieram do servidor; a tela mostra a versão com os locais manuais aplicados. */
    private var rawLogs: List<AccessLog> = emptyList()
    private var describeJob: Job? = null

    fun onEvent(event: AccessLogMapEvent) {
        when (event) {
            is AccessLogMapEvent.OnLoadAccessLogs -> {
                currentQrCodeId = event.qrCodeId
                loadAccessLogs(event.qrCodeId)
            }

            is AccessLogMapEvent.OnSelectCity -> {
                _uiState.value = _uiState.value.copy(selectedCity = event.city)
            }

            is AccessLogMapEvent.OnClearCityFilter -> {
                _uiState.value = _uiState.value.copy(selectedCity = null)
            }

            is AccessLogMapEvent.OnToggleViewMode -> {
                val newMode = if (_uiState.value.viewMode == MapViewMode.MAP) {
                    MapViewMode.CITY_LIST
                } else {
                    MapViewMode.MAP
                }
                _uiState.value = _uiState.value.copy(viewMode = newMode)
            }

            is AccessLogMapEvent.OnShowLogList -> {
                _uiState.value = _uiState.value.copy(viewMode = MapViewMode.LOG_LIST)
            }

            is AccessLogMapEvent.OnSelectLog -> {
                _uiState.value = _uiState.value.copy(selectedLog = event.log)
            }

            is AccessLogMapEvent.OnClearSelectedLog -> {
                _uiState.value = _uiState.value.copy(selectedLog = null)
            }

            is AccessLogMapEvent.OnDeleteLog -> {
                deleteLog(event.qrCodeId, event.logId)
            }

            is AccessLogMapEvent.OnEditLocation -> openLocationPicker(event.log)

            is AccessLogMapEvent.OnLocationQueryChanged -> updatePicker {
                it.copy(query = event.query.take(ScanLocation.MAX_ADDRESS_LENGTH), message = null)
            }

            AccessLogMapEvent.OnSearchLocation -> searchLocation()

            AccessLogMapEvent.OnUseDeviceLocation -> useDeviceLocation()

            AccessLogMapEvent.OnLocationPermissionDenied -> updatePicker { it.copy(message = LOCATION_PERMISSION_MESSAGE) }

            is AccessLogMapEvent.OnLocationPinMoved -> movePin(event.latitude, event.longitude)

            is AccessLogMapEvent.OnLocationScopeChanged -> updatePicker { it.copy(scope = event.scope) }

            AccessLogMapEvent.OnSaveLocation -> saveLocation()

            AccessLogMapEvent.OnDismissLocationPicker -> {
                describeJob?.cancel()
                _uiState.update { it.copy(locationPicker = null) }
            }

            is AccessLogMapEvent.OnRemoveManualLocation -> removeLocation(event.log)
        }
    }

    // ---- Local manual das leituras ----

    private fun updatePicker(change: (LocationPickerState) -> LocationPickerState) {
        _uiState.update { state -> state.copy(locationPicker = state.locationPicker?.let(change)) }
    }

    /** Recalcula o que a tela mostra a partir dos acessos originais e das regras de local. */
    private fun AccessLogMapUiState.withLocations(overrides: List<ScanLocationOverride>): AccessLogMapUiState {
        val resolved = rawLogs.withManualLocations(overrides)
        return copy(
            accessLogs = resolved,
            cityStatistics = resolved.groupByCityStatistics(),
            locationOverrides = overrides,
            selectedLog = selectedLog?.let { selected -> resolved.firstOrNull { it.id == selected.id } }
        )
    }

    private fun openLocationPicker(log: AccessLog) {
        val manual = log.manualLocation
        _uiState.update {
            it.copy(
                selectedLog = null,
                locationPicker = LocationPickerState(
                    log = log,
                    query = manual?.address.orEmpty(),
                    // Sem local manual, o pino começa na posição aproximada para ser ajustado.
                    latitude = log.latitude,
                    longitude = log.longitude,
                    address = manual?.address.orEmpty(),
                    city = manual?.city.orEmpty(),
                    region = manual?.region.orEmpty(),
                    country = manual?.country.orEmpty(),
                    scope = manual?.scope ?: ScanLocationScope.LOG
                )
            )
        }
    }

    private fun searchLocation() {
        val picker = _uiState.value.locationPicker ?: return
        if (picker.isBusy) return
        if (picker.query.isBlank()) {
            updatePicker { it.copy(message = "Digite um endereço para buscar.") }
            return
        }
        describeJob?.cancel()
        updatePicker { it.copy(isSearching = true, message = null) }
        viewModelScope.launch {
            val place = searchAddressUseCase(picker.query)
            updatePicker {
                if (place == null) {
                    it.copy(
                        isSearching = false,
                        message = "Endereço não encontrado. Tente com rua, número e cidade, ou marque o ponto no mapa."
                    )
                } else {
                    it.copy(
                        isSearching = false,
                        latitude = place.latitude,
                        longitude = place.longitude,
                        address = place.address,
                        city = place.city,
                        region = place.region,
                        country = place.country,
                        cameraMoves = it.cameraMoves + 1
                    )
                }
            }
        }
    }

    private fun useDeviceLocation() {
        val picker = _uiState.value.locationPicker ?: return
        if (picker.isBusy) return
        describeJob?.cancel()
        updatePicker { it.copy(isLocating = true, message = null) }
        viewModelScope.launch {
            val result = getDeviceLocationUseCase()
            updatePicker { it.copy(isLocating = false) }
            when (result) {
                is DeviceLocationResult.Found -> movePin(result.latitude, result.longitude, centerCamera = true)
                DeviceLocationResult.Disabled ->
                    updatePicker { it.copy(message = "A localização do aparelho está desligada. Ative-a e tente de novo.") }
                DeviceLocationResult.PermissionDenied -> updatePicker { it.copy(message = LOCATION_PERMISSION_MESSAGE) }
                DeviceLocationResult.Unavailable -> updatePicker {
                    it.copy(message = "Não foi possível obter sua localização agora. Tente em local aberto ou marque o ponto no mapa.")
                }
            }
        }
    }

    private fun movePin(latitude: Double, longitude: Double, centerCamera: Boolean = false) {
        val picker = _uiState.value.locationPicker ?: return
        if (picker.isSaving || !ScanLocation.isValidPosition(latitude, longitude)) return
        // O endereço antigo não vale para o novo ponto; o novo chega em seguida, se houver.
        updatePicker {
            it.copy(
                latitude = latitude, longitude = longitude, address = "", city = "", region = "", country = "", message = null,
                cameraMoves = if (centerCamera) it.cameraMoves + 1 else it.cameraMoves
            )
        }
        describeJob?.cancel()
        describeJob = viewModelScope.launch {
            val place = describePositionUseCase(latitude, longitude) ?: return@launch
            updatePicker {
                if (it.latitude != latitude || it.longitude != longitude) it
                else it.copy(address = place.address, city = place.city, region = place.region, country = place.country)
            }
        }
    }

    private fun saveLocation() {
        val picker = _uiState.value.locationPicker ?: return
        val latitude = picker.latitude
        val longitude = picker.longitude
        if (!picker.canSave || latitude == null || longitude == null) return
        describeJob?.cancel()
        updatePicker { it.copy(isSaving = true, message = null) }
        viewModelScope.launch {
            val place = GeocodedPlace(latitude, longitude, picker.address, picker.city, picker.region, picker.country)
            val saved = setScanLocationUseCase(picker.log, place, picker.scope)
            if (saved == null) {
                updatePicker { it.copy(isSaving = false, message = "Não foi possível salvar o local. Verifique a internet e tente de novo.") }
                return@launch
            }
            val replaced = picker.log.manualLocation?.key
            val overrides = _uiState.value.locationOverrides.filterNot { it.key == saved.key || it.key == replaced } + saved
            _uiState.update { it.withLocations(overrides).copy(locationPicker = null) }
            val affected = _uiState.value.accessLogs.count { it.manualLocation?.key == saved.key }
            sendEffect(
                AccessLogMapEffect.ShowToast(
                    if (affected == 1) "Local definido. 1 leitura aparece nele." else "Local definido. $affected leituras aparecem nele."
                )
            )
        }
    }

    private fun removeLocation(log: AccessLog) {
        val key = log.manualLocation?.key ?: return
        if (_uiState.value.isRemovingLocation) return
        _uiState.update { it.copy(isRemovingLocation = true) }
        viewModelScope.launch {
            if (removeScanLocationUseCase(log.qrCodeId, key)) {
                val overrides = _uiState.value.locationOverrides.filterNot { it.key == key }
                _uiState.update { it.withLocations(overrides).copy(isRemovingLocation = false) }
                sendEffect(AccessLogMapEffect.ShowToast("Local manual removido. As leituras voltaram para a posição aproximada."))
            } else {
                _uiState.update { it.copy(isRemovingLocation = false) }
                sendEffect(AccessLogMapEffect.ShowError("Não foi possível remover o local manual"))
            }
        }
    }

    private fun deleteLog(qrCodeId: String, logId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isDeleting = true)
            val success = deleteAccessLogUseCase(qrCodeId, logId)
            if (success) {
                // remove locally and reload stats
                rawLogs = rawLogs.filter { it.id != logId }
                // O local definido só para esta leitura não tem mais a que se aplicar.
                val ownKey = ScanLocation.logKey(logId)
                val overrides = _uiState.value.locationOverrides
                if (ownKey != null && overrides.any { it.key == ownKey }) removeScanLocationUseCase(qrCodeId, ownKey)
                _uiState.value = _uiState.value.withLocations(overrides.filterNot { it.key == ownKey }).copy(
                    isDeleting = false,
                    selectedLog = null
                )
                sendEffect(AccessLogMapEffect.ShowToast("Log excluído com sucesso"))
            } else {
                _uiState.value = _uiState.value.copy(isDeleting = false)
                sendEffect(AccessLogMapEffect.ShowError("Erro ao excluir log"))
            }
        }
    }

    private fun loadAccessLogs(qrCodeId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = "")
            try {
                val accessLogs = getAccessLogsWithLocationsUseCase.invoke(qrCodeId)
                // Sem as regras de local os acessos aparecem na posição aproximada, como antes.
                val overrides = getScanLocationOverridesUseCase(qrCodeId).orEmpty()

                if (accessLogs != null) {
                    rawLogs = accessLogs
                    _uiState.value = _uiState.value.withLocations(overrides).copy(isLoading = false)
                    sendEffect(AccessLogMapEffect.ShowToast("Acessos carregados: ${accessLogs.size} registros"))
                } else {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = "Nenhum acesso encontrado"
                    )
                    sendEffect(AccessLogMapEffect.ShowError("Nenhum acesso encontrado"))
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.message ?: "Erro desconhecido"
                )
                sendEffect(AccessLogMapEffect.ShowError(e.message ?: "Erro ao carregar acessos"))
            }
        }
    }

    private companion object {
        const val LOCATION_PERMISSION_MESSAGE =
            "Sem permissão de localização. Autorize nas configurações do app ou marque o ponto no mapa."
    }

    private fun sendEffect(effect: AccessLogMapEffect) {
        viewModelScope.launch {
            _effect.emit(effect)
        }
    }
}
