package com.proyecto.acis
// Comprueba estados de carga, errores y cancelación del pronóstico.

import com.proyecto.acis.domain.ClimaActual
import com.proyecto.acis.domain.ClimaRepository
import com.proyecto.acis.domain.PronosticoClima
import com.proyecto.acis.ui.ClimaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClimaViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class ClimaSimulado : ClimaRepository {
        var falla = false
        var errorPronostico: Exception? = null
        var consultas = 0
        override suspend fun consultar(latitud: Double, longitud: Double): ClimaActual {
            check(!falla)
            return ClimaActual("2026-12-11T12:00", 18.5, 65, 2)
        }
        override suspend fun consultarPronostico(ubicacionLocal: String, fechaProgramada: String): PronosticoClima {
            consultas++
            errorPronostico?.let { throw it }
            return PronosticoClima("Concepción", "13/12/2026", 60, 45.0)
        }
    }

    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun limpiar() { Dispatchers.resetMain() }

    @Test fun cargaYExponeCondicionesActuales() = runTest(dispatcher) {
        val vm = ClimaViewModel(ClimaSimulado())
        vm.cargar(-33.4372, -70.6506)
        advanceUntilIdle()
        assertEquals(18.5, vm.estado.value.clima!!.temperaturaCelsius, 0.0)
        assertNull(vm.estado.value.error)
    }

    @Test fun errorDeRedSeMuestraYCoordenadasInvalidasSeRechazan() = runTest(dispatcher) {
        val fuente = ClimaSimulado().apply { falla = true }
        val vm = ClimaViewModel(fuente)
        vm.cargar(-33.4, -70.6)
        advanceUntilIdle()
        assertNotNull(vm.estado.value.error)
        vm.cargar(200.0, -70.6)
        assertTrue(vm.estado.value.error!!.contains("coordenadas"))
    }

    @Test fun pronosticoCancelaConsultasAnterioresYSeLimpiaSinDatos() = runTest(dispatcher) {
        val fuente = ClimaSimulado()
        val vm = ClimaViewModel(fuente)
        vm.cargarPronostico("Santiago", "13/12/2026")
        vm.cargarPronostico("Concepción", "13/12/2026")
        advanceUntilIdle()
        assertEquals(1, fuente.consultas)
        assertEquals(2, vm.estadoPronostico.value.pronostico!!.alertas.size)
        vm.cargarPronostico("", "13/12/2026")
        assertNull(vm.estadoPronostico.value.pronostico)
        assertFalse(vm.estadoPronostico.value.cargando)
    }

    @Test fun erroresDePronosticoDistinguenDatosYConexion() = runTest(dispatcher) {
        val fuente = ClimaSimulado().apply { errorPronostico = IllegalArgumentException("Localidad inválida") }
        val vm = ClimaViewModel(fuente)
        vm.cargarPronostico("Local", "13/12/2026")
        advanceUntilIdle()
        assertEquals("Localidad inválida", vm.estadoPronostico.value.error)
        fuente.errorPronostico = java.io.IOException("sin red")
        vm.cargarPronostico("Local", "13/12/2026")
        advanceUntilIdle()
        assertTrue(vm.estadoPronostico.value.error!!.contains("conexión"))
    }
}
