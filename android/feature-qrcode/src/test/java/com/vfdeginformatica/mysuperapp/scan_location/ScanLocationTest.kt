package com.vfdeginformatica.mysuperapp.scan_location

import com.vfdeginformatica.mysuperapp.data.remote.dto.QrCodeAccessLogDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.toDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.toModel
import com.vfdeginformatica.mysuperapp.domain.model.AccessLog
import com.vfdeginformatica.mysuperapp.domain.model.CityAccessStatistics
import com.vfdeginformatica.mysuperapp.domain.model.GeocodedPlace
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocation
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope
import com.vfdeginformatica.mysuperapp.domain.model.locationKey
import com.vfdeginformatica.mysuperapp.domain.model.withManualLocation
import com.vfdeginformatica.mysuperapp.domain.model.withManualLocations
import com.vfdeginformatica.mysuperapp.domain.model.withoutManualLocation
import com.vfdeginformatica.mysuperapp.domain.repository.AddressGeocoder
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationProvider
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationResult
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeAccessLogRepository
import com.vfdeginformatica.mysuperapp.domain.repository.ScanLocationRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.DeleteAccessLogUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.DescribePositionUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.GetAccessLogsWithLocationsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.GetDeviceLocationUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.GetScanLocationOverridesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.RemoveScanLocationUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.SearchAddressUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.qrcode.SetScanLocationUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.AccessLogMapViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class ScanLocationTest {
    private val dispatcher = StandardTestDispatcher()

    private fun log(id: String, latitude: Double?, longitude: Double?, city: String = "São Paulo") = AccessLog(
        id = id, qrCodeId = "qr1", timestamp = Date(id.hashCode().toLong()), latitude = latitude, longitude = longitude,
        city = if (latitude == null) "" else city, country = if (latitude == null) "" else "Brazil", userAgent = "",
        region = if (latitude == null) "" else "SP",
    )

    // Dois acessos no mesmo ponto aproximado, um em outra cidade e um sem posição.
    private val sameA = log("a", -23.5475, -46.6361)
    private val sameB = log("b", -23.5489, -46.6388)
    private val other = log("c", -22.9068, -43.1729, city = "Rio de Janeiro")
    private val unknown = log("d", null, null)
    private val logs = listOf(sameA, sameB, other, unknown)

    private val shop = GeocodedPlace(-23.56168, -46.65598, "Av. Paulista, 1000 - Bela Vista, São Paulo", "São Paulo", "São Paulo", "Brasil")

    private fun rule(key: String, scope: ScanLocationScope = ScanLocationScope.APPROX, address: String = shop.address) =
        ScanLocationOverride(key, scope, shop.latitude, shop.longitude, address, shop.city, shop.region, shop.country)

    @Before fun setup() = Dispatchers.setMain(dispatcher)

    @After fun cleanup() = Dispatchers.resetMain()

    // ---- Chave e resolução ----

    @Test
    fun `scans around the same approximate point share a key and others do not`() {
        assertEquals("p_-2355_-4664", sameA.locationKey)
        assertEquals(sameA.locationKey, sameB.locationKey)
        assertEquals("p_-2291_-4317", other.locationKey)
        assertEquals(ScanLocation.KEY_NONE, unknown.locationKey)
        assertEquals("p_0_0", ScanLocation.approxKey(0.001, -0.004))
        assertEquals("p_1_-1", ScanLocation.approxKey(0.005, -0.006))
        assertEquals(ScanLocation.KEY_NONE, ScanLocation.approxKey(Double.NaN, 1.0))
        assertEquals(ScanLocation.KEY_NONE, ScanLocation.approxKey(1.0, null))
    }

    @Test
    fun `a rule for one approximate point moves only the scans from that point, old and new`() {
        val resolved = logs.withManualLocations(listOf(rule(sameA.locationKey)))
        val byId = resolved.associateBy { it.id }
        listOf("a", "b").forEach { id ->
            val moved = byId.getValue(id)
            assertEquals(shop.latitude, moved.latitude)
            assertEquals(shop.longitude, moved.longitude)
            assertEquals(shop.address, moved.manualLocation?.address)
        }
        assertEquals("a posição aproximada continua disponível", -23.5475, byId.getValue("a").approxLatitude)
        assertEquals("São Paulo", byId.getValue("a").approxCity)
        assertEquals("a chave não muda depois de aplicada a regra", sameA.locationKey, byId.getValue("a").locationKey)
        assertEquals(other, byId.getValue("c"))
        assertEquals(unknown, byId.getValue("d"))
    }

    @Test
    fun `a fixed place moves every scan and a point rule still wins for its own scans`() {
        val everywhere = rule(ScanLocation.KEY_ALL, ScanLocationScope.ALL, address = "Loja fixa")
        val allMoved = logs.withManualLocations(listOf(everywhere))
        assertTrue(allMoved.all { it.manualLocation?.key == ScanLocation.KEY_ALL })
        assertEquals("leitura sem posição ganha a cidade do local manual", "São Paulo", allMoved.last().city)

        val mixed = logs.withManualLocations(listOf(everywhere, rule(other.locationKey, address = "Quiosque")))
        assertEquals(listOf("Loja fixa", "Loja fixa", "Quiosque", "Loja fixa"), mixed.map { it.manualLocation?.address })
    }

    @Test
    fun `scans without any position can get their own place and removing a rule restores everything`() {
        val resolved = logs.withManualLocations(listOf(rule(ScanLocation.KEY_NONE)))
        assertEquals(listOf(null, null, null, ScanLocation.KEY_NONE), resolved.map { it.manualLocation?.key })
        assertEquals(shop.latitude, resolved.last().latitude)

        assertEquals(logs, resolved.withManualLocations(emptyList()))
        assertEquals(unknown, resolved.last().withoutManualLocation())
        // Reaplicar sobre uma leitura já resolvida não acumula nem perde a posição original.
        val twice = resolved.last().withManualLocation(listOf(rule(ScanLocation.KEY_NONE, address = "Outro")))
        assertEquals("Outro", twice.manualLocation?.address)
        assertNull(twice.approxLatitude)
    }

    @Test
    fun `stickers of the same QR in the same city stay apart when each scan gets its own place`() {
        // Mesmo ponto aproximado (a cidade), adesivos em lugares diferentes.
        val here = ScanLocationOverride("log_a", ScanLocationScope.LOG, -23.60, -46.70, "Padaria")
        val there = ScanLocationOverride("log_b", ScanLocationScope.LOG, -23.50, -46.60, "Academia")
        val resolved = logs.withManualLocations(listOf(here, there))
        assertEquals(listOf("Padaria", "Academia", null, null), resolved.map { it.manualLocation?.address })
        assertEquals(listOf(-23.60, -23.50, -22.9068, null), resolved.map { it.latitude })

        // A regra da própria leitura vence a da posição aproximada e a do QR inteiro.
        val all = logs.withManualLocations(
            listOf(here, rule(sameA.locationKey, address = "Cidade"), rule(ScanLocation.KEY_ALL, ScanLocationScope.ALL, "Fixo")),
        )
        assertEquals(listOf("Padaria", "Cidade", "Fixo", "Fixo"), all.map { it.manualLocation?.address })
        assertEquals("log_scan_1766000000000_ab12cd34", ScanLocation.logKey("scan_1766000000000_ab12cd34"))
        assertNull("um id que não serve de chave não vira regra", ScanLocation.logKey("a/b"))
        assertNull(ScanLocation.logKey(""))
    }

    @Test
    fun `a manual point without address keeps the approximate city for the lists`() {
        val bare = ScanLocationOverride(sameA.locationKey, ScanLocationScope.APPROX, -23.6, -46.7)
        val moved = sameA.withManualLocation(listOf(bare))
        assertEquals(-23.6, moved.latitude)
        assertEquals("São Paulo", moved.city)
        assertEquals("Brazil", moved.country)
    }

    @Test
    fun `stored rule round trips and an unknown scope falls back to the point rule`() {
        val original = rule("p_-2355_-4664").copy(approxLatitude = -23.55, approxLongitude = -46.64, approxCity = "São Paulo")
        assertEquals(original, original.toDto().toModel())
        assertEquals(ScanLocationScope.APPROX, original.toDto().copy(scope = "FUTURO").toModel().scope)
    }

    // ---- Gravação ----

    private class FakeRules : ScanLocationRepository {
        val stored = linkedMapOf<String, ScanLocationOverride>()
        var failSave = false
        var failRead = false
        override suspend fun getOverrides(qrCodeId: String) = if (failRead) null else stored.values.toList()
        override suspend fun saveOverride(qrCodeId: String, override: ScanLocationOverride): Boolean {
            if (failSave) return false
            stored[override.key] = override
            return true
        }
        override suspend fun deleteOverride(qrCodeId: String, key: String): Boolean {
            stored.remove(key)
            return true
        }
    }

    private class FakeGeocoder : AddressGeocoder {
        var searchResult: GeocodedPlace? = null
        var reverseAddress: String? = "Rua das Flores, 10"
        val searches = mutableListOf<String>()
        override suspend fun search(query: String): GeocodedPlace? {
            searches += query
            return searchResult
        }
        override suspend fun reverse(latitude: Double, longitude: Double): GeocodedPlace? =
            reverseAddress?.let { GeocodedPlace(latitude, longitude, it, "Campinas", "São Paulo", "Brasil") }
    }

    private class FakeLogs(var logs: List<AccessLog>?) : QrCodeAccessLogRepository {
        override suspend fun saveAccessLog(accessLog: QrCodeAccessLogDto) = true
        override suspend fun getAccessLogsByQrCode(qrCodeId: String): List<QrCodeAccessLogDto>? = null
        override suspend fun getAccessLogStatistics(qrCodeId: String): Map<String, Any>? = null
        override suspend fun getAccessLogsWithLocations(qrCodeId: String) = logs
        override suspend fun getAccessLogsByCity(qrCodeId: String, city: String): List<AccessLog>? = null
        override suspend fun getCityAccessStatistics(qrCodeId: String): List<CityAccessStatistics>? = null
        override suspend fun deleteAccessLog(qrCodeId: String, logId: String): Boolean {
            logs = logs?.filterNot { it.id == logId }
            return true
        }
    }

    private class FakeDevice : DeviceLocationProvider {
        var result: DeviceLocationResult = DeviceLocationResult.Unavailable
        var requests = 0
        override suspend fun current(): DeviceLocationResult {
            requests++
            return result
        }
    }

    private val rules = FakeRules()
    private val geocoder = FakeGeocoder()
    private val device = FakeDevice()

    @Test
    fun `setting a place stores the rule under the scan's point and switching to fixed replaces it`() = runTest(dispatcher) {
        val set = SetScanLocationUseCase(rules)
        val saved = checkNotNull(set(sameA, shop.copy(address = " ${shop.address} "), ScanLocationScope.APPROX))
        assertEquals(sameA.locationKey, saved.key)
        assertEquals(ScanLocationScope.APPROX, saved.scope)
        assertEquals(shop.address, saved.address)
        assertEquals(-23.5475, saved.approxLatitude)
        assertEquals("São Paulo", saved.approxCity)

        // A leitura já resolvida pela regra do ponto passa a valer para o QR inteiro.
        val resolved = sameA.withManualLocation(rules.stored.values)
        val fixed = checkNotNull(set(resolved, shop, ScanLocationScope.ALL))
        assertEquals(ScanLocation.KEY_ALL, fixed.key)
        assertEquals(setOf(ScanLocation.KEY_ALL), rules.stored.keys)
        assertEquals("a origem continua sendo a posição aproximada, não o local manual", -23.5475, fixed.approxLatitude)

        rules.failSave = true
        assertNull(set(other, shop, ScanLocationScope.APPROX))
        assertEquals(setOf(ScanLocation.KEY_ALL), rules.stored.keys)
    }

    @Test
    fun `by default the place is stored for that scan only and narrowing a wide rule removes it`() = runTest(dispatcher) {
        val set = SetScanLocationUseCase(rules)
        // Situação relatada: uma regra por posição aproximada pegou a cidade inteira.
        rules.stored[sameA.locationKey] = rule(sameA.locationKey)
        val caught = sameB.withManualLocation(rules.stored.values)
        assertEquals(shop.address, caught.manualLocation?.address)

        val own = checkNotNull(set(sameA.withManualLocation(rules.stored.values), shop, ScanLocationScope.LOG))
        assertEquals("log_a", own.key)
        assertEquals(ScanLocationScope.LOG, own.scope)
        assertEquals(setOf("log_a"), rules.stored.keys)
        assertNull("a outra leitura volta para a posição aproximada", sameB.withManualLocation(rules.stored.values).manualLocation)

        assertNull(set(sameA.copy(id = "id inválido"), shop, ScanLocationScope.LOG))
    }

    @Test
    fun `an impossible position is refused before anything is stored`() = runTest(dispatcher) {
        val set = SetScanLocationUseCase(rules)
        try {
            set(sameA, shop.copy(latitude = 91.0), ScanLocationScope.LOG)
            throw AssertionError("Posição inválida deveria ser recusada")
        } catch (_: IllegalArgumentException) {
        }
        assertTrue(rules.stored.isEmpty())
    }

    // ---- Tela de acessos ----

    private fun screen(source: FakeLogs = FakeLogs(logs)) = AccessLogMapViewModel(
        GetAccessLogsWithLocationsUseCase(source), DeleteAccessLogUseCase(source),
        GetScanLocationOverridesUseCase(rules), SetScanLocationUseCase(rules), RemoveScanLocationUseCase(rules),
        SearchAddressUseCase(geocoder), DescribePositionUseCase(geocoder), GetDeviceLocationUseCase(device),
    )

    @Test
    fun `owner standing at the place uses the phone position, gets the address and saves it`() = runTest(dispatcher) {
        val vm = screen()
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        vm.onEvent(AccessLogMapEvent.OnEditLocation(unknown))

        device.result = DeviceLocationResult.Found(-23.5614, -46.6558)
        vm.onEvent(AccessLogMapEvent.OnUseDeviceLocation)
        assertTrue(vm.uiState.value.locationPicker?.isLocating == true)
        assertFalse("nada é salvo nem buscado enquanto a posição não chega", vm.uiState.value.locationPicker?.canSave == true)
        vm.onEvent(AccessLogMapEvent.OnUseDeviceLocation)
        advanceUntilIdle()
        val located = checkNotNull(vm.uiState.value.locationPicker)
        assertEquals(1, device.requests)
        assertFalse(located.isLocating)
        assertEquals(-23.5614, located.latitude)
        assertEquals(-46.6558, located.longitude)
        assertEquals("o mapa vai até onde o aparelho está", 1, located.cameraMoves)
        assertEquals("Rua das Flores, 10", located.address)

        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        val saved = rules.stored.getValue("log_d")
        assertEquals(-23.5614, saved.latitude, 0.0)
        assertEquals(-46.6558, saved.longitude, 0.0)
        assertEquals("Rua das Flores, 10", saved.address)
    }

    @Test
    fun `when the phone position is not available the pin stays and the owner is told why`() = runTest(dispatcher) {
        val vm = screen()
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        vm.onEvent(AccessLogMapEvent.OnEditLocation(sameA))

        val expected = listOf(
            DeviceLocationResult.Disabled to "desligada",
            DeviceLocationResult.Unavailable to "Não foi possível obter",
            DeviceLocationResult.PermissionDenied to "Sem permissão",
        )
        expected.forEach { (result, text) ->
            device.result = result
            vm.onEvent(AccessLogMapEvent.OnUseDeviceLocation)
            advanceUntilIdle()
            val picker = checkNotNull(vm.uiState.value.locationPicker)
            assertTrue("$result -> ${picker.message}", picker.message.orEmpty().contains(text))
            assertFalse(picker.isLocating)
            assertEquals(-23.5475, picker.latitude)
            assertEquals(0, picker.cameraMoves)
        }

        vm.onEvent(AccessLogMapEvent.OnLocationPermissionDenied)
        assertTrue(vm.uiState.value.locationPicker?.message.orEmpty().contains("Sem permissão"))
        assertEquals("negar a permissão não consulta o aparelho", 3, device.requests)
    }

    @Test
    fun `owner searches an address, saves it and the matching scans move on the map and in the city list`() = runTest(dispatcher) {
        val vm = screen()
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        assertEquals(listOf("São Paulo" to 2, "Rio de Janeiro" to 1), vm.uiState.value.cityStatistics.map { it.city to it.accessCount })

        vm.onEvent(AccessLogMapEvent.OnSelectLog(sameA))
        vm.onEvent(AccessLogMapEvent.OnEditLocation(sameA))
        val opened = checkNotNull(vm.uiState.value.locationPicker)
        assertNull("o detalhe fecha para dar lugar à escolha do local", vm.uiState.value.selectedLog)
        assertEquals("o pino começa na posição aproximada", -23.5475, opened.latitude)
        assertEquals("o padrão é valer só para esta leitura", ScanLocationScope.LOG, opened.scope)

        vm.onEvent(AccessLogMapEvent.OnSearchLocation)
        assertTrue(vm.uiState.value.locationPicker?.message.orEmpty().contains("Digite"))
        assertTrue(geocoder.searches.isEmpty())

        vm.onEvent(AccessLogMapEvent.OnLocationQueryChanged("lugar que não existe"))
        vm.onEvent(AccessLogMapEvent.OnSearchLocation)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.locationPicker?.message.orEmpty().contains("não encontrado"))
        assertEquals("a busca sem resultado não mexe no pino", -23.5475, vm.uiState.value.locationPicker?.latitude)

        geocoder.searchResult = shop
        vm.onEvent(AccessLogMapEvent.OnLocationQueryChanged("av paulista 1000"))
        vm.onEvent(AccessLogMapEvent.OnSearchLocation)
        advanceUntilIdle()
        val found = checkNotNull(vm.uiState.value.locationPicker)
        assertEquals(shop.latitude, found.latitude)
        assertEquals(shop.address, found.address)
        assertEquals(1, found.cameraMoves)

        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertNull(state.locationPicker)
        assertEquals(setOf("log_a"), rules.stored.keys)
        assertEquals(
            "a outra leitura da mesma cidade (outro adesivo) continua na posição aproximada",
            listOf(shop.latitude, -23.5489, -22.9068, null), state.accessLogs.map { it.latitude },
        )
        assertEquals(1, state.locationOverrides.size)

        // Escolhendo de propósito, o local passa a valer para a mesma posição aproximada.
        val own = state.accessLogs.first { it.id == "a" }
        vm.onEvent(AccessLogMapEvent.OnEditLocation(own))
        assertEquals(ScanLocationScope.LOG, vm.uiState.value.locationPicker?.scope)
        vm.onEvent(AccessLogMapEvent.OnLocationScopeChanged(ScanLocationScope.APPROX))
        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        assertEquals(setOf(sameA.locationKey), rules.stored.keys)
        assertEquals(listOf(shop.latitude, shop.latitude, -22.9068, null), vm.uiState.value.accessLogs.map { it.latitude })
    }

    @Test
    fun `moving the pin replaces the address and a fixed place can be removed again`() = runTest(dispatcher) {
        rules.stored[sameA.locationKey] = rule(sameA.locationKey)
        val vm = screen()
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        val moved = vm.uiState.value.accessLogs.first { it.id == "a" }
        assertEquals(shop.address, moved.manualLocation?.address)

        vm.onEvent(AccessLogMapEvent.OnEditLocation(moved))
        assertEquals("ao alterar, o pino começa no local manual", shop.latitude, vm.uiState.value.locationPicker?.latitude)
        assertEquals(shop.address, vm.uiState.value.locationPicker?.query)

        vm.onEvent(AccessLogMapEvent.OnLocationPinMoved(-22.90, -47.06))
        assertEquals("o endereço antigo sai assim que o pino muda", "", vm.uiState.value.locationPicker?.address)
        advanceUntilIdle()
        assertEquals("Rua das Flores, 10", vm.uiState.value.locationPicker?.address)
        assertEquals(0, vm.uiState.value.locationPicker?.cameraMoves)

        vm.onEvent(AccessLogMapEvent.OnLocationPinMoved(200.0, 0.0))
        assertEquals(-22.90, vm.uiState.value.locationPicker?.latitude)

        vm.onEvent(AccessLogMapEvent.OnLocationScopeChanged(ScanLocationScope.ALL))
        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        assertEquals("a regra do ponto dá lugar à regra do QR inteiro", setOf(ScanLocation.KEY_ALL), rules.stored.keys)
        assertTrue(vm.uiState.value.accessLogs.all { it.latitude == -22.90 && it.manualLocation?.scope == ScanLocationScope.ALL })
        assertEquals(listOf("Campinas" to 4), vm.uiState.value.cityStatistics.map { it.city to it.accessCount })

        val fixed = vm.uiState.value.accessLogs.first()
        vm.onEvent(AccessLogMapEvent.OnSelectLog(fixed))
        vm.onEvent(AccessLogMapEvent.OnRemoveManualLocation(fixed))
        advanceUntilIdle()
        assertTrue(rules.stored.isEmpty())
        assertEquals(logs, vm.uiState.value.accessLogs)
        assertNull("o detalhe aberto passa a mostrar a posição original", vm.uiState.value.selectedLog?.manualLocation)
    }

    @Test
    fun `a failed save keeps the picker open and unreadable rules still show the scans`() = runTest(dispatcher) {
        rules.failRead = true
        val vm = screen()
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        assertEquals(logs, vm.uiState.value.accessLogs)

        vm.onEvent(AccessLogMapEvent.OnEditLocation(unknown))
        assertFalse("leitura sem posição começa sem pino", vm.uiState.value.locationPicker?.canSave == true)
        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        assertTrue(rules.stored.isEmpty())

        geocoder.reverseAddress = null
        vm.onEvent(AccessLogMapEvent.OnLocationPinMoved(-23.0, -46.0))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.locationPicker?.canSave == true)
        rules.failSave = true
        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.locationPicker?.message.orEmpty().contains("Não foi possível salvar"))
        assertFalse(vm.uiState.value.locationPicker?.isSaving == true)

        rules.failSave = false
        vm.onEvent(AccessLogMapEvent.OnSaveLocation)
        advanceUntilIdle()
        assertEquals("ponto sem endereço também vale", setOf("log_d"), rules.stored.keys)
        assertEquals("", rules.stored.getValue("log_d").address)
        assertEquals(listOf(null, null, null, "log_d"), vm.uiState.value.accessLogs.map { it.manualLocation?.key })
    }

    @Test
    fun `deleting a scan keeps the manual places of the others`() = runTest(dispatcher) {
        rules.stored[sameA.locationKey] = rule(sameA.locationKey)
        val vm = screen()
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        vm.onEvent(AccessLogMapEvent.OnDeleteLog("qr1", "a"))
        advanceUntilIdle()
        assertEquals(listOf("b", "c", "d"), vm.uiState.value.accessLogs.map { it.id })
        assertEquals(shop.address, vm.uiState.value.accessLogs.first().manualLocation?.address)

        // O local definido só para uma leitura sai junto com ela.
        rules.stored["log_b"] = ScanLocationOverride("log_b", ScanLocationScope.LOG, -23.6, -46.7, "Só da b")
        vm.onEvent(AccessLogMapEvent.OnLoadAccessLogs("qr1"))
        advanceUntilIdle()
        vm.onEvent(AccessLogMapEvent.OnDeleteLog("qr1", "b"))
        advanceUntilIdle()
        assertEquals(setOf(sameA.locationKey), rules.stored.keys)
        assertEquals(1, vm.uiState.value.locationOverrides.size)
    }
}
