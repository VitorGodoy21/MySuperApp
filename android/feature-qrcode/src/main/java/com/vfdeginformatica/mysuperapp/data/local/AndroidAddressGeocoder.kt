package com.vfdeginformatica.mysuperapp.data.local

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.util.Log
import com.vfdeginformatica.mysuperapp.domain.model.GeocodedPlace
import com.vfdeginformatica.mysuperapp.domain.repository.AddressGeocoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** [AddressGeocoder] sobre o `Geocoder` do Android: sem chave nem custo, mas depende do aparelho. */
class AndroidAddressGeocoder(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AddressGeocoder {

    private fun geocoder() = Geocoder(context, Locale("pt", "BR"))

    @Suppress("DEPRECATION") // A versão assíncrona só existe a partir da API 33; aqui roda fora da thread principal.
    override suspend fun search(query: String): GeocodedPlace? = withContext(io) {
        if (query.isBlank() || !Geocoder.isPresent()) return@withContext null
        try {
            geocoder().getFromLocationName(query.trim(), 1)?.firstOrNull()?.toPlace()
        } catch (e: Exception) {
            Log.w(TAG, "search failed: ${e.javaClass.simpleName}")
            null
        }
    }

    @Suppress("DEPRECATION")
    override suspend fun reverse(latitude: Double, longitude: Double): GeocodedPlace? = withContext(io) {
        if (!Geocoder.isPresent()) return@withContext null
        try {
            geocoder().getFromLocation(latitude, longitude, 1)?.firstOrNull()?.toPlace()
                // O ponto pedido é o que vale; o resultado só empresta o endereço.
                ?.copy(latitude = latitude, longitude = longitude)
        } catch (e: Exception) {
            Log.w(TAG, "reverse failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun Address.toPlace(): GeocodedPlace? {
        if (!hasLatitude() || !hasLongitude()) return null
        return GeocodedPlace(
            latitude = latitude,
            longitude = longitude,
            address = getAddressLine(0).orEmpty(),
            city = (locality ?: subAdminArea).orEmpty(),
            region = adminArea.orEmpty(),
            country = countryName.orEmpty(),
        )
    }

    private companion object {
        const val TAG = "AndroidAddressGeocoder"
    }
}
