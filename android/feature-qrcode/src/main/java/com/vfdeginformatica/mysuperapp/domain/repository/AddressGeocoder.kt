package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.domain.model.GeocodedPlace

/** Busca de endereços; depende do serviço do aparelho e de internet. */
interface AddressGeocoder {
    /** Primeiro resultado para o texto digitado, ou `null` quando nada foi encontrado ou a busca falhou. */
    suspend fun search(query: String): GeocodedPlace?

    /** Endereço do ponto, ou `null` quando não foi possível descobrir. */
    suspend fun reverse(latitude: Double, longitude: Double): GeocodedPlace?
}
