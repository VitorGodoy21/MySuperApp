package com.vfdeginformatica.mysuperapp.domain.model

import kotlin.math.roundToLong

/**
 * A quais leituras do QR uma correção de local se aplica.
 * [LOG] = só a leitura corrigida. É o padrão: o mesmo QR costuma estar em vários adesivos, colados
 * em lugares diferentes, e a posição por IP não distingue um adesivo do outro;
 * [APPROX] = as que o serviço de IP colocou no mesmo ponto aproximado, que em geral é a cidade inteira;
 * [ALL] = todas as leituras do QR (existe um único adesivo, fixo em um endereço).
 */
enum class ScanLocationScope { LOG, APPROX, ALL }

/**
 * Local informado pelo dono para as leituras de um QR. É uma regra aplicada na hora de mostrar:
 * os acessos gravados não mudam, então ela vale para leituras antigas e futuras e pode ser desfeita.
 */
data class ScanLocationOverride(
    /** Identifica as leituras atingidas: ver [ScanLocation.approxKey] e [ScanLocation.KEY_ALL]. */
    val key: String,
    val scope: ScanLocationScope,
    val latitude: Double,
    val longitude: Double,
    val address: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = "",
    /** Posição aproximada da leitura que originou a regra (só informativa). */
    val approxLatitude: Double? = null,
    val approxLongitude: Double? = null,
    val approxCity: String = "",
)

/** Endereço encontrado para um texto ou para um ponto do mapa. */
data class GeocodedPlace(
    val latitude: Double,
    val longitude: Double,
    val address: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = "",
)

object ScanLocation {
    const val KEY_ALL = "all"

    /** Leituras sem posição nenhuma (o serviço de IP falhou). */
    const val KEY_NONE = "none"

    const val MAX_ADDRESS_LENGTH = 200

    private val LOG_ID = Regex("[A-Za-z0-9_-]{1,80}")

    /** Chave da regra que vale só para a leitura [logId]; `null` quando o id não serve de chave. */
    fun logKey(logId: String): String? = if (LOG_ID.matches(logId)) "log_$logId" else null

    /**
     * Chave do ponto aproximado: latitude e longitude arredondadas a 2 casas (cerca de 1 km).
     * O serviço de IP devolve o mesmo ponto para quem está na mesma região e operadora, então é
     * isso que agrupa "a mesma posição imprecisa". A mesma conta existe em `web/functions`.
     */
    fun approxKey(latitude: Double?, longitude: Double?): String {
        if (latitude == null || longitude == null || latitude.isNaN() || longitude.isNaN()) return KEY_NONE
        return "p_${(latitude * 100).roundToLong()}_${(longitude * 100).roundToLong()}"
    }

    fun isValidPosition(latitude: Double, longitude: Double): Boolean =
        latitude in -90.0..90.0 && longitude in -180.0..180.0
}

/** Posição aproximada original da leitura, mesmo quando ela está sendo mostrada no local manual. */
val AccessLog.originalLatitude: Double? get() = if (manualLocation != null) approxLatitude else latitude
val AccessLog.originalLongitude: Double? get() = if (manualLocation != null) approxLongitude else longitude

/** Chave da regra por posição que atinge esta leitura. */
val AccessLog.locationKey: String get() = ScanLocation.approxKey(originalLatitude, originalLongitude)

/** Desfaz [withManualLocation]: a leitura volta a ter a posição gravada pelo servidor. */
fun AccessLog.withoutManualLocation(): AccessLog =
    if (manualLocation == null) {
        this
    } else {
        copy(
            latitude = approxLatitude,
            longitude = approxLongitude,
            city = approxCity,
            region = approxRegion,
            country = approxCountry,
            manualLocation = null,
            approxLatitude = null,
            approxLongitude = null,
            approxCity = "",
            approxRegion = "",
            approxCountry = "",
        )
    }

/**
 * Leitura como deve ser mostrada: no local manual quando alguma regra a atinge. A regra da própria
 * leitura vence a do ponto aproximado, que vence a de "todas as leituras".
 */
fun AccessLog.withManualLocation(overrides: Collection<ScanLocationOverride>): AccessLog {
    val base = withoutManualLocation()
    if (overrides.isEmpty()) return base
    val byKey = overrides.associateBy { it.key }
    val match = ScanLocation.logKey(base.id)?.let(byKey::get)
        ?: byKey[base.locationKey]
        ?: byKey[ScanLocation.KEY_ALL]
        ?: return base
    return base.copy(
        latitude = match.latitude,
        longitude = match.longitude,
        // O endereço manual pode não ter cidade (ponto marcado só no mapa): mantém a aproximada.
        city = match.city.ifBlank { base.city },
        region = match.region.ifBlank { base.region },
        country = match.country.ifBlank { base.country },
        manualLocation = match,
        approxLatitude = base.latitude,
        approxLongitude = base.longitude,
        approxCity = base.city,
        approxRegion = base.region,
        approxCountry = base.country,
    )
}

fun List<AccessLog>.withManualLocations(overrides: Collection<ScanLocationOverride>): List<AccessLog> =
    map { it.withManualLocation(overrides) }
