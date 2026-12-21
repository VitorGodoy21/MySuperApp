package com.vfdeginformatica.mysuperapp.domain.use_case.qrcode

import com.vfdeginformatica.mysuperapp.domain.model.AccessLog
import com.vfdeginformatica.mysuperapp.domain.model.GeocodedPlace
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocation
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope
import com.vfdeginformatica.mysuperapp.domain.model.locationKey
import com.vfdeginformatica.mysuperapp.domain.model.originalLatitude
import com.vfdeginformatica.mysuperapp.domain.model.originalLongitude
import com.vfdeginformatica.mysuperapp.domain.repository.AddressGeocoder
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationProvider
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationResult
import com.vfdeginformatica.mysuperapp.domain.repository.ScanLocationRepository
import javax.inject.Inject

class GetScanLocationOverridesUseCase @Inject constructor(private val repository: ScanLocationRepository) {
    /** `null` quando não foi possível ler as regras. */
    suspend operator fun invoke(qrCodeId: String): List<ScanLocationOverride>? = repository.getOverrides(qrCodeId)
}

/**
 * Define o local manual a partir de uma leitura, valendo para o que [scope] indicar: só ela, as
 * leituras com a mesma posição aproximada, ou todas as do QR.
 */
class SetScanLocationUseCase @Inject constructor(private val repository: ScanLocationRepository) {
    /** @return a regra gravada, ou `null` quando a gravação falhou. */
    suspend operator fun invoke(log: AccessLog, place: GeocodedPlace, scope: ScanLocationScope): ScanLocationOverride? {
        require(ScanLocation.isValidPosition(place.latitude, place.longitude)) { "Posição inválida" }
        val key = when (scope) {
            ScanLocationScope.LOG -> ScanLocation.logKey(log.id) ?: return null
            ScanLocationScope.APPROX -> log.locationKey
            ScanLocationScope.ALL -> ScanLocation.KEY_ALL
        }
        val override = ScanLocationOverride(
            key = key,
            scope = scope,
            latitude = place.latitude,
            longitude = place.longitude,
            address = place.address.trim().take(ScanLocation.MAX_ADDRESS_LENGTH),
            city = place.city.trim().take(MAX_NAME_LENGTH),
            region = place.region.trim().take(MAX_NAME_LENGTH),
            country = place.country.trim().take(MAX_NAME_LENGTH),
            approxLatitude = log.originalLatitude,
            approxLongitude = log.originalLongitude,
            approxCity = (if (log.manualLocation != null) log.approxCity else log.city).take(MAX_NAME_LENGTH),
        )
        if (!repository.saveOverride(log.qrCodeId, override)) return null
        // A leitura estava sob outra regra (ex.: por posição aproximada, e agora só para ela): quem
        // muda o alcance está desfazendo o anterior, então a regra antiga sai.
        val previous = log.manualLocation?.key
        if (previous != null && previous != override.key) repository.deleteOverride(log.qrCodeId, previous)
        return override
    }

    private companion object {
        const val MAX_NAME_LENGTH = 100
    }
}

class RemoveScanLocationUseCase @Inject constructor(private val repository: ScanLocationRepository) {
    suspend operator fun invoke(qrCodeId: String, key: String): Boolean = repository.deleteOverride(qrCodeId, key)
}

class SearchAddressUseCase @Inject constructor(private val geocoder: AddressGeocoder) {
    suspend operator fun invoke(query: String): GeocodedPlace? = geocoder.search(query)
}

/** Posição atual do aparelho, para quem está no local e não sabe o endereço. */
class GetDeviceLocationUseCase @Inject constructor(private val provider: DeviceLocationProvider) {
    suspend operator fun invoke(): DeviceLocationResult = provider.current()
}

class DescribePositionUseCase @Inject constructor(private val geocoder: AddressGeocoder) {
    suspend operator fun invoke(latitude: Double, longitude: Double): GeocodedPlace? = geocoder.reverse(latitude, longitude)
}
