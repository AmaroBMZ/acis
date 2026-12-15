package com.proyecto.acis

import com.proyecto.acis.data.Perfil
import com.proyecto.acis.data.Usuario
import com.proyecto.acis.domain.AutenticacionRepository
import com.proyecto.acis.domain.SesionAutenticada
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.ui.SesionViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

/** Sustituye el almacenamiento por un contrato simulado: no requiere Android ni SQLite. */
@OptIn(ExperimentalCoroutinesApi::class)
class SesionViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val cuenta = Usuario("cliente@acis.cl", "Cliente", Perfil.CLIENTE)
    private val sesion = SesionActual()
    private val fuente = FuenteSimulada()

    private class FuenteSimulada : AutenticacionRepository {
        var fallaCarga = false
        var fallaAcceso = false
        var errorAcceso: Exception? = null
        var resultado: SesionAutenticada? = null
        var llamadas = 0
        var solicitudesRecuperacion = 0
        var clavesRestablecidas = 0
        var perfilResultado: SesionAutenticada? = null
        var espera: CompletableDeferred<Unit>? = null
        override suspend fun preparar() { check(!fallaCarga) }
        override suspend fun autenticar(correo: String, clave: String): SesionAutenticada? {
            llamadas++
            espera?.await()
            errorAcceso?.let { throw it }
            check(!fallaAcceso)
            return resultado
        }
        override suspend fun solicitarRecuperacion(identificador: String) { solicitudesRecuperacion++ }
        override suspend fun restablecerClave(token: String, nuevaClave: String) { clavesRestablecidas++ }
        override suspend fun actualizarPerfil(token: String, nombre: String, email: String, claveActual: String, nuevaClave: String) = perfilResultado
    }

    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun limpiar() { Dispatchers.resetMain() }

    @Test fun cargaFallidaPermiteReintentarSinAutenticar() = runTest(dispatcher) {
        fuente.fallaCarga = true
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        assertFalse(vm.estado.value.cargado)
        assertNotNull(vm.estado.value.error)
        vm.iniciarSesion("cliente", "clave")
        advanceUntilIdle()
        assertEquals(0, fuente.llamadas)
        fuente.fallaCarga = false
        vm.cargar()
        advanceUntilIdle()
        assertTrue(vm.estado.value.cargado)
        assertNull(vm.estado.value.error)
    }

    @Test fun credencialRechazadaPermiteReintentarYComparteIdentidad() = runTest(dispatcher) {
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        vm.iniciarSesion("cliente", "incorrecta")
        advanceUntilIdle()
        assertNull(sesion.usuario.value)
        assertNotNull(vm.estado.value.error)
        fuente.resultado = SesionAutenticada(cuenta)
        vm.iniciarSesion("cliente", "correcta")
        advanceUntilIdle()
        assertEquals(cuenta, sesion.usuario.value)
        assertSame(sesion.usuario, vm.usuario)
        assertNull(vm.estado.value.error)
    }

    @Test fun cuentaInactivaNoAbreSesion() = runTest(dispatcher) {
        fuente.resultado = SesionAutenticada(cuenta.copy(activo = false))
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        vm.iniciarSesion("cliente", "clave")
        advanceUntilIdle()
        assertNull(vm.usuario.value)
        assertNotNull(vm.estado.value.error)
    }

    @Test fun excepcionLiberaAccesoParaReintentar() = runTest(dispatcher) {
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        fuente.fallaAcceso = true
        vm.iniciarSesion("cliente", "clave")
        advanceUntilIdle()
        assertFalse(vm.estado.value.ocupado)
        assertNotNull(vm.estado.value.error)
        assertNull(vm.usuario.value)
        fuente.fallaAcceso = false
        fuente.resultado = SesionAutenticada(cuenta)
        vm.iniciarSesion("cliente", "clave")
        advanceUntilIdle()
        assertEquals(cuenta, vm.usuario.value)
    }

    @Test fun accesoPendienteNoAdmiteDuplicadosNiCerrarAntesDeTerminar() = runTest(dispatcher) {
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        fuente.resultado = SesionAutenticada(cuenta)
        fuente.espera = CompletableDeferred()
        vm.iniciarSesion("cliente", "clave")
        runCurrent()
        vm.iniciarSesion("cliente", "clave")
        vm.cerrarSesion()
        assertTrue(vm.estado.value.ocupado)
        assertEquals(1, fuente.llamadas)
        fuente.espera!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(cuenta, vm.usuario.value)
        vm.cerrarSesion()
        assertNull(sesion.usuario.value)
        assertTrue(vm.estado.value.cargado)
        assertNull(vm.estado.value.error)
    }

    @Test fun recuperacionSolicitaCorreoYRestableceClaveConToken() = runTest(dispatcher) {
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        vm.solicitarRecuperacion("cliente@acis.cl")
        advanceUntilIdle()
        assertEquals(1, fuente.solicitudesRecuperacion)
        assertNotNull(vm.estado.value.mensajeCuenta)
        vm.restablecerClave("token-temporal", "ClaveNueva123")
        advanceUntilIdle()
        assertEquals(1, fuente.clavesRestablecidas)
        assertTrue(vm.estado.value.mensajeCuenta!!.contains("restablecida"))
    }

    @Test fun alGuardarPerfilActualizaIdentidadYJwtRenovado() = runTest(dispatcher) {
        fuente.resultado = SesionAutenticada(cuenta, "jwt-anterior")
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        vm.iniciarSesion("cliente@acis.cl", "clave")
        advanceUntilIdle()
        val actualizado = cuenta.copy(correo = "nuevo@acis.cl", nombre = "Nombre actualizado")
        fuente.perfilResultado = SesionAutenticada(actualizado, "jwt-renovado")

        vm.actualizarPerfil(actualizado.nombre, actualizado.correo, "", "")
        advanceUntilIdle()

        assertEquals(actualizado, sesion.usuario.value)
        assertEquals("jwt-renovado", sesion.token.value)
        assertTrue(vm.estado.value.perfilGuardado)
    }

    @Test fun validaRecuperacionYPerfilAntesDeEnviar() = runTest(dispatcher) {
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        vm.solicitarRecuperacion("  ")
        advanceUntilIdle()
        assertEquals(0, fuente.solicitudesRecuperacion)
        assertNotNull(vm.estado.value.error)
        vm.restablecerClave("", "corta")
        advanceUntilIdle()
        assertEquals(0, fuente.clavesRestablecidas)
        vm.actualizarPerfil("Nombre", "correo", "", "")
        advanceUntilIdle()
        assertFalse(vm.estado.value.perfilGuardado)
        assertNotNull(vm.estado.value.error)
        sesion.actualizar(cuenta, "token")
        vm.actualizarPerfil("Nombre", "correo", "", "")
        advanceUntilIdle()
        assertTrue(vm.estado.value.error!!.contains("actualizar"))
    }

    @Test fun erroresHttpYDeRedPermitenReintentar() = runTest(dispatcher) {
        val vm = SesionViewModel(fuente, sesion)
        advanceUntilIdle()
        for (codigo in listOf(401, 404, 503, 500)) {
            fuente.errorAcceso = retrofit2.HttpException(retrofit2.Response.error<Any>(codigo, okhttp3.ResponseBody.create(null, "error")))
            vm.iniciarSesion("cliente", "clave")
            advanceUntilIdle()
            assertNotNull(vm.estado.value.error)
            assertFalse(vm.estado.value.ocupado)
        }
        fuente.errorAcceso = java.io.IOException("sin red")
        vm.iniciarSesion("cliente", "clave")
        advanceUntilIdle()
        assertTrue(vm.estado.value.error!!.contains("conectar"))
    }
}
