package com.proyecto.acis.data

import com.proyecto.acis.data.remote.*
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.ui.OrdenesViewModel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.*

/** Comprueba el envío al backend y la conservación local cuando se pierde la red. */
@OptIn(ExperimentalCoroutinesApi::class)
class OrdenesRemotasViewModelTest {
    @get:Rule val archivos = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun limpiar() { Dispatchers.resetMain() }

    private fun dto(f: OrdenesFixture, estado: EstadoOt) = OrdenApiDto(
        f.orden.id, f.cliente.correo, f.orden.local, f.orden.equipo, f.orden.descripcion,
        f.orden.fechaProgramada, f.orden.tipo.name, f.orden.prioridad.name, estado.name,
        ubicacionLocal = f.orden.ubicacionLocal, tecnicoAsignado = f.tecnico.correo,
        equipoTrabajoId = 1, equipoTrabajoNombre = "Equipo 01", tecnicosEquipo = listOf(f.tecnico.correo),
    )

    @Test fun cicloRemotoActualizaLaCacheYRoles() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val remoto = mock(OrdenesRemotoRepository::class.java)
        val aceptada = dto(f, EstadoOt.ACEPTADA)
        val visita = dto(f, EstadoOt.EN_VISITA)
        val pendiente = dto(f, EstadoOt.PENDIENTE_CONFORMIDAD)
        val observada = dto(f, EstadoOt.OBSERVADA)
        val cerrada = dto(f, EstadoOt.CERRADA)
        `when`(remoto.cambiarEstado("token", f.orden.id, EstadoOt.ACEPTADA)).thenReturn(aceptada)
        `when`(remoto.buscar("token", f.orden.id)).thenReturn(visita, pendiente)
        `when`(remoto.checkIn("token", f.orden.id, "-36.8")).thenReturn(IntervencionApiResponse(f.orden.id))
        `when`(remoto.enviarInforme("token", f.orden.id, "Motor", "Limpieza", "Filtro")).thenReturn(IntervencionApiResponse(f.orden.id))
        `when`(remoto.cambiarEstado("token", f.orden.id, EstadoOt.OBSERVADA, "Medir", null)).thenReturn(observada)
        `when`(remoto.cambiarEstado("token", f.orden.id, EstadoOt.PENDIENTE_CONFORMIDAD, null, "Medido")).thenReturn(pendiente)
        `when`(remoto.cambiarEstado("token", f.orden.id, EstadoOt.CERRADA)).thenReturn(cerrada)
        val sesion = SesionActual().apply { actualizar(f.tecnico, "token") }
        val vm = OrdenesViewModel(f.repository, sesion, ordenesRemotas = remoto)
        advanceUntilIdle()
        vm.aceptar(f.orden.id)
        advanceUntilIdle()
        vm.iniciarVisita(f.orden.id, "-36.8")
        advanceUntilIdle()
        assertEquals(EstadoOt.EN_VISITA, vm.ordenes.value.single().estado)
        var ok = false
        vm.finalizarVisita(f.orden.id, "Motor", "Limpieza", "Filtro") { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertTrue(vm.mensaje(f.orden.id).contains("servidor"))
        sesion.actualizar(f.cliente, "token")
        vm.observar(f.orden.id, " Medir ") { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        sesion.actualizar(f.tecnico, "token")
        vm.responderObservacion(f.orden.id, " Medido ") { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        sesion.actualizar(f.cliente, "token")
        vm.aprobar(f.orden.id) { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertEquals(EstadoOt.CERRADA, vm.ordenes.value.single().estado)
    }

    @Test fun aceptarSinRedConservaLaOrdenYEncolaLaAceptacion() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val remoto = mock(OrdenesRemotoRepository::class.java)
        doAnswer { throw IOException("sin red") }.`when`(remoto).cambiarEstado("token", f.orden.id, EstadoOt.ACEPTADA)
        val sesion = SesionActual().apply { actualizar(f.tecnico, "token") }
        val vm = OrdenesViewModel(f.repository, sesion, ordenesRemotas = remoto)
        advanceUntilIdle()
        vm.aceptar(f.orden.id)
        advanceUntilIdle()
        assertEquals(EstadoOt.ACEPTADA, vm.ordenes.value.single().estado)
        assertTrue(vm.mensaje(f.orden.id).contains("se sincronizará"))
        val entrada = mockingDetails(f.db).invocations.single { it.method.name == "encolarOperacion" }
        assertEquals(f.orden.id, entrada.arguments[0])
        assertEquals(TipoOperacionSync.ACEPTACION, entrada.arguments[1])
        assertTrue((entrada.arguments[2] as String).contains(f.tecnico.correo))
    }

    @Test fun perdidaDeRedEncolaCheckInInformeYFoto() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val remoto = mock(OrdenesRemotoRepository::class.java)
        val sinRed = org.mockito.stubbing.Answer<Any> { throw IOException("sin red") }
        doAnswer(sinRed).`when`(remoto).cambiarEstado("token", f.orden.id, EstadoOt.ACEPTADA)
        doAnswer(sinRed).`when`(remoto).enviarInforme("token", f.orden.id, "Motor", "Limpieza", "")
        doAnswer(sinRed).`when`(remoto).subirFoto(cualquierValor(String::class.java), cualquierValor(String::class.java), cualquierValor(java.io.File::class.java))
        val sesion = SesionActual().apply { actualizar(f.tecnico, "token") }
        val vm = OrdenesViewModel(f.repository, sesion, ordenesRemotas = remoto)
        advanceUntilIdle()
        vm.iniciarVisita(f.orden.id, null)
        advanceUntilIdle()
        assertTrue(vm.mensaje(f.orden.id).contains("sincronizará"))
        val fotos = java.io.File(archivos.root, "evidencias").apply { mkdirs() }
        java.io.File(fotos, "foto.jpg").writeText("imagen")
        vm.guardarFoto(f.orden.id, "foto.jpg") { assertTrue(it) }
        advanceUntilIdle()
        assertTrue(vm.mensaje(f.orden.id).contains("sincronizará"))
        vm.finalizarVisita(f.orden.id, "Motor", "Limpieza", "") { assertTrue(it) }
        advanceUntilIdle()
        assertTrue(vm.mensaje(f.orden.id).contains("sincronizará"))
        val operaciones = mockingDetails(f.db).invocations
            .filter { it.method.name == "encolarOperacion" && it.arguments[0] == f.orden.id }
            .map { it.arguments[1] }
        assertEquals(listOf(TipoOperacionSync.CHECK_IN, TipoOperacionSync.FOTO, TipoOperacionSync.INFORME), operaciones)
    }

    @Test fun planificadorCreaYEditaEnServidor() = runTest(dispatcher) {
        val f = OrdenesFixture(archivos.root, dispatcher)
        val remoto = mock(OrdenesRemotoRepository::class.java)
        val creada = dto(f, EstadoOt.ASIGNADA).copy(
            codigoOt = "OT-1002", local = "Local", ubicacionLocal = "Concepción, Chile",
            equipo = "Chiller", descripcion = "Revisión", fechaProgramada = "20/12/2026 10:00",
            tipo = TipoOt.CORRECTIVA.name, prioridad = PrioridadOt.ALTA.name,
        )
        `when`(remoto.crear("token", f.cliente.correo, "Local", "Chiller", "Revisión", "20/12/2026 10:00",
            "Concepción, Chile", TipoOt.CORRECTIVA, PrioridadOt.ALTA, null, 1L)).thenReturn(creada)
        doAnswer { creada.copy(descripcion = "Revisión actualizada") }.`when`(remoto)
            .actualizar(cualquierValor(String::class.java), cualquierValor(OrdenTrabajo::class.java),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq(1L))
        val sesion = SesionActual().apply { actualizar(f.planificador, "token") }
        val vm = OrdenesViewModel(f.repository, sesion, ordenesRemotas = remoto)
        advanceUntilIdle()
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
        var id: String? = null
        vm.crear { id = it }
        advanceUntilIdle()
        assertEquals("OT-1002", id)
        vm.cargarParaEditar(vm.ordenes.value.first { it.id == id })
        vm.cambiarDescripcion("Revisión actualizada")
        var ok = false
        vm.actualizarOt(id!!) { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertEquals("Revisión actualizada", vm.ordenes.value.first { it.id == id }.descripcion)
    }
}
