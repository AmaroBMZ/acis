package com.proyecto.acis.data

import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.ui.OrdenesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Comprueba el flujo de roles y formularios con la caché y el reloj de corutinas controlados. */
@OptIn(ExperimentalCoroutinesApi::class)
class OrdenesViewModelTest {
    @get:Rule val archivos = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun limpiar() { Dispatchers.resetMain() }

    @Test fun cicloDeVisitaPermiteSoloAlRolCorrespondiente() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val sesion = SesionActual().apply { actualizar(f.cliente, "token") }
        val vm = OrdenesViewModel(f.repository, sesion)
        advanceUntilIdle()
        vm.aceptar(f.orden.id)
        advanceUntilIdle()
        assertNotNull(vm.errorGeneral)
        assertEquals(EstadoOt.ASIGNADA, vm.ordenes.value.single().estado)
        sesion.actualizar(f.tecnico, "token")
        vm.aceptar(f.orden.id)
        advanceUntilIdle()
        assertEquals(EstadoOt.ACEPTADA, vm.ordenes.value.single().estado)
        vm.iniciarVisita(f.orden.id, "-36.8, -73.0")
        advanceUntilIdle()
        assertEquals(EstadoOt.EN_VISITA, vm.ordenes.value.single().estado)
        assertTrue(vm.mensaje(f.orden.id).contains("Check-in"))
        vm.guardarBorrador(f.orden.id, "Motor", "Limpieza", "Filtro")
        advanceUntilIdle()
        assertEquals("Motor", vm.ordenes.value.single().diagnostico)
        var resultado: Boolean? = null
        vm.finalizarVisita(f.orden.id, "", "", "") { resultado = it }
        advanceUntilIdle()
        assertEquals(false, resultado)
        assertTrue(vm.erroresInforme(f.orden.id, "", "").hayErrores)
        vm.finalizarVisita(f.orden.id, "Motor", "Limpieza", "Filtro") { resultado = it }
        advanceUntilIdle()
        assertEquals(true, resultado)
        assertEquals(EstadoOt.PENDIENTE_CONFORMIDAD, vm.ordenes.value.single().estado)
        sesion.actualizar(f.cliente, "token")
        vm.observar(f.orden.id, " ") { resultado = it }
        advanceUntilIdle()
        assertEquals(false, resultado)
        assertNotNull(vm.errorObservacion(f.orden.id, ""))
        vm.observar(f.orden.id, "Medir consumo") { resultado = it }
        advanceUntilIdle()
        assertEquals(true, resultado)
        sesion.actualizar(f.tecnico, "token")
        vm.responderObservacion(f.orden.id, "Medido") { resultado = it }
        advanceUntilIdle()
        assertEquals(true, resultado)
        sesion.actualizar(f.cliente, "token")
        vm.aprobar(f.orden.id) { resultado = it }
        advanceUntilIdle()
        assertEquals(true, resultado)
        assertEquals(EstadoOt.CERRADA, vm.ordenes.value.single().estado)
    }

    @Test fun planificadorValidaCreaEditaYElimina() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val sesion = SesionActual().apply { actualizar(f.planificador, "token") }
        val vm = OrdenesViewModel(f.repository, sesion)
        advanceUntilIdle()
        var id: String? = null
        vm.crear { id = it }
        advanceUntilIdle()
        assertNull(id)
        assertTrue(vm.erroresCrear.hayErrores)
        vm.cambiarLocal("Local")
        vm.cambiarUbicacionLocal("Concepción, Chile")
        vm.cambiarEquipo("Chiller")
        vm.cambiarDescripcion("Revisión")
        vm.cambiarTipo(TipoOt.CORRECTIVA)
        vm.cambiarPrioridad(PrioridadOt.ALTA)
        vm.cambiarFecha("20/12/2026")
        vm.cambiarHora("10:00")
        vm.cambiarCliente(f.cliente.correo)
        vm.cambiarEquipoTrabajo(1, "Equipo 01", listOf(f.tecnico.correo))
        vm.crear { id = it }
        advanceUntilIdle()
        assertEquals("OT-1002", id)
        val creada = vm.ordenes.value.first { it.id == id }
        vm.cargarParaEditar(creada)
        vm.cambiarDescripcion("Revisión actualizada")
        var ok = false
        vm.actualizarOt(creada.id) { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertEquals("Revisión actualizada", vm.ordenes.value.first { it.id == id }.descripcion)
        vm.borrar(creada.id) { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertEquals(1, vm.ordenes.value.size)
    }

    @Test fun visibilidadOrdenYFormulariosRespetanIdentidad() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val sesion = SesionActual().apply { actualizar(f.tecnico, "token") }
        val vm = OrdenesViewModel(f.repository, sesion)
        advanceUntilIdle()
        assertTrue(vm.puedeVer(f.orden))
        assertFalse(vm.puedeVer(f.orden.copy(tecnicosEquipo = emptyList(), tecnico = "otro")))
        assertEquals(listOf(f.orden), vm.ordenesParaPerfil(listOf(f.orden), Perfil.TECNICO))
        assertTrue(vm.ordenesParaPerfil(listOf(f.orden), Perfil.CLIENTE).isEmpty())
        vm.formularioDetalle(f.orden)
        vm.cambiarDiagnostico(f.orden.id, "Motor")
        vm.cambiarActividad(f.orden.id, "Limpieza")
        vm.cambiarMateriales(f.orden.id, "Filtro")
        vm.cambiarObservacion(f.orden.id, "Revisar")
        vm.cambiarRespuesta(f.orden.id, "Listo")
        assertEquals("Motor", vm.formularioDetalle(f.orden).diagnostico)
        vm.limpiarBorradores()
        assertTrue(vm.uiState.value.formulariosDetalle.isEmpty())
        vm.crear { assertNull(it) }
        advanceUntilIdle()
        assertNotNull(vm.errorGeneral)
    }

    @Test fun visitaYFotoLocalesRechazanArchivosAusentes() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val sesion = SesionActual().apply { actualizar(f.tecnico, "token") }
        val vm = OrdenesViewModel(f.repository, sesion)
        advanceUntilIdle()
        vm.iniciarVisita(f.orden.id, null)
        advanceUntilIdle()
        var ok = true
        vm.guardarFoto(f.orden.id, "ausente.jpg") { ok = it }
        advanceUntilIdle()
        assertFalse(ok)
        val fotos = java.io.File(archivos.root, "evidencias").apply { mkdirs() }
        java.io.File(fotos, "foto.jpg").writeText("imagen")
        vm.guardarFoto(f.orden.id, "foto.jpg") { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertTrue(vm.mensaje(f.orden.id).contains("Foto guardada"))
    }
}
