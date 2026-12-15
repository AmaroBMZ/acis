package com.proyecto.acis

import com.proyecto.acis.data.*
import com.proyecto.acis.data.remote.*
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.session.SesionPersistidaStore
import com.proyecto.acis.ui.EquipoTrabajoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.*
import org.junit.Assert.*
import org.mockito.Mockito.*
import retrofit2.HttpException
import retrofit2.Response

/** Comprueba que el conflicto siga visible y que un 403 solo se reintente con un perfil planificador vigente. */
@OptIn(ExperimentalCoroutinesApi::class)
class EquipoTrabajoViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = mock(EquipoTrabajoRemotoRepository::class.java)
    private val store = mock(SesionPersistidaStore::class.java)
    private val sesion = SesionActual().apply { actualizar(Usuario("p@acis.cl", "Plan", Perfil.PLANIFICADOR), "token") }
    private val equipo = EquipoTrabajoApiDto(1, "01", listOf("t@acis.cl"))
    private fun errorHttp(codigo: Int, mensaje: String) = HttpException(Response.error<Any>(codigo, """{"mensaje":"$mensaje"}""".toResponseBody()))
    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun limpiar() { Dispatchers.resetMain() }

    @Test fun cargaGuardaYElimina() = runTest(dispatcher) {
        `when`(repo.listar("token")).thenReturn(listOf(equipo))
        `when`(repo.guardar("token", 1, "01", equipo.tecnicoCorreos)).thenReturn(equipo)
        val vm = EquipoTrabajoViewModel(repo, sesion, store, dispatcher)
        advanceUntilIdle()
        assertEquals(listOf(equipo), vm.state.value.equipos)
        var ok = false
        vm.guardar(1, "01", equipo.tecnicoCorreos) { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        vm.eliminar(1)
        advanceUntilIdle()
        verify(repo).eliminar("token", 1)
        assertFalse(vm.state.value.cargando)
        vm.mostrarError("Termina la orden")
        assertEquals("Termina la orden", vm.state.value.error)
    }

    @Test fun conflictoSeMuestraYConservaFormulario() = runTest(dispatcher) {
        `when`(repo.listar("token")).thenReturn(listOf(equipo))
        doThrow(errorHttp(409, "Primero termina OT-1020")).`when`(repo).guardar("token", 1, "01", equipo.tecnicoCorreos)
        val vm = EquipoTrabajoViewModel(repo, sesion, store, dispatcher)
        advanceUntilIdle()
        var ok = true
        vm.guardar(1, "01", equipo.tecnicoCorreos) { ok = it }
        advanceUntilIdle()
        assertFalse(ok)
        assertEquals("Primero termina OT-1020", vm.state.value.error)
        assertFalse(vm.state.value.cargando)
    }

    @Test fun renuevaTokenYReintentaUnaVez() = runTest(dispatcher) {
        val perfil = PerfilApiDto(2, "22222222-2", "Plan", "p@acis.cl", "PLANIFICADOR", true, "nuevo")
        `when`(repo.listar("token")).thenReturn(listOf(equipo))
        `when`(repo.listar("nuevo")).thenReturn(listOf(equipo))
        doThrow(errorHttp(403, "Acceso")).`when`(repo).guardar("token", 1, "01", equipo.tecnicoCorreos)
        `when`(repo.refrescarPerfil("token")).thenReturn(perfil)
        `when`(repo.guardar("nuevo", 1, "01", equipo.tecnicoCorreos)).thenReturn(equipo)
        val vm = EquipoTrabajoViewModel(repo, sesion, store, dispatcher)
        advanceUntilIdle()
        var ok = false
        vm.guardar(1, "01", equipo.tecnicoCorreos) { ok = it }
        advanceUntilIdle()
        assertTrue(ok)
        assertEquals("nuevo", sesion.token.value)
        verify(store).guardar(Usuario("p@acis.cl", "Plan", Perfil.PLANIFICADOR, true, 2, "22222222-2"), "nuevo")
    }

    @Test fun sesionConRolDistintoNoReintentaComoPlanificador() = runTest(dispatcher) {
        val perfil = PerfilApiDto(3, "33333333-3", "Técnico", "t@acis.cl", "TECNICO", true, "nuevo")
        `when`(repo.listar("token")).thenReturn(listOf(equipo))
        `when`(repo.listar("nuevo")).thenReturn(emptyList())
        doThrow(errorHttp(403, "Acceso")).`when`(repo).guardar("token", 1, "01", equipo.tecnicoCorreos)
        `when`(repo.refrescarPerfil("token")).thenReturn(perfil)
        val vm = EquipoTrabajoViewModel(repo, sesion, store, dispatcher)
        advanceUntilIdle()
        vm.guardar(1, "01", equipo.tecnicoCorreos)
        advanceUntilIdle()
        assertTrue(vm.state.value.error!!.contains("Técnico"))
        verify(repo, never()).guardar("nuevo", 1, "01", equipo.tecnicoCorreos)
    }
}
