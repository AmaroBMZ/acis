package com.proyecto.acis.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.proyecto.acis.data.remote.*
import com.proyecto.acis.session.SesionActual
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.*
import retrofit2.HttpException
import retrofit2.Response

/** Simula la red y el backend para verificar el orden de envío y qué entradas de SQLite quedan pendientes. */
class OfflineSyncCoordinatorTest {
    @get:Rule val archivos = TemporaryFolder()

    @Test fun sincronizaEnOrdenYConservaConflictos() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        f.repository.cargar()
        val contexto = mock(Context::class.java)
        val red = mock(ConnectivityManager::class.java)
        val network = mock(Network::class.java)
        val capacidades = mock(NetworkCapabilities::class.java)
        `when`(contexto.applicationContext).thenReturn(contexto)
        `when`(contexto.getSystemService(Context.CONNECTIVITY_SERVICE)).thenReturn(red)
        `when`(red.activeNetwork).thenReturn(network)
        `when`(red.getNetworkCapabilities(network)).thenReturn(capacidades)
        `when`(capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)).thenReturn(true)
        `when`(capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)).thenReturn(true)
        val remoto = mock(OrdenesRemotoRepository::class.java)
        val sesion = SesionActual().apply { actualizar(f.tecnico, "token") }
        val sync = OfflineSyncCoordinator(contexto, f.repository, remoto, sesion)
        assertTrue(sync.hayInternetValidado())
        val asignada = OrdenApiDto("OT-1001", f.cliente.correo, "Local", "Equipo", "Trabajo", "20/12/2026 10:00", "CORRECTIVA", "ALTA", "ASIGNADA")
        val visita = asignada.copy(estado = "EN_VISITA")
        val pendiente = asignada.copy(estado = "PENDIENTE_CONFORMIDAD")
        val operaciones = listOf(
            OperacionPendiente(4, "OT-1004", TipoOperacionSync.ACEPTACION, """{"autor":"${f.tecnico.correo}"}"""),
            OperacionPendiente(5, "OT-1005", TipoOperacionSync.ACEPTACION, """{"autor":"${f.tecnico.correo}"}"""),
            OperacionPendiente(1, "OT-1001", TipoOperacionSync.CHECK_IN, """{"autor":"${f.tecnico.correo}","ubicacion":"-36.8, -73"}"""),
            OperacionPendiente(2, "OT-1002", TipoOperacionSync.FOTO, """{"autor":"${f.tecnico.correo}","nombre":"foto.jpg"}"""),
            OperacionPendiente(3, "OT-1003", TipoOperacionSync.INFORME, """{"autor":"${f.tecnico.correo}","diagnostico":"Motor","actividad":"Limpieza","materiales":"Filtro"}"""),
        )
        `when`(f.db.leerOperacionesPendientes()).thenReturn(operaciones)
        `when`(remoto.buscar("token", "OT-1004")).thenReturn(asignada, asignada.copy(estado = "ACEPTADA"))
        `when`(remoto.buscar("token", "OT-1005")).thenReturn(asignada.copy(estado = "ACEPTADA"))
        `when`(remoto.cambiarEstado("token", "OT-1004", EstadoOt.ACEPTADA)).thenReturn(asignada.copy(estado = "ACEPTADA"))
        `when`(remoto.buscar("token", "OT-1001")).thenReturn(asignada, visita)
        `when`(remoto.buscar("token", "OT-1002")).thenReturn(asignada)
        `when`(remoto.buscar("token", "OT-1003")).thenReturn(visita, pendiente)
        `when`(remoto.cambiarEstado("token", "OT-1001", EstadoOt.ACEPTADA)).thenReturn(visita)
        `when`(remoto.checkIn("token", "OT-1001", "-36.8, -73")).thenReturn(IntervencionApiResponse("OT-1001"))
        val fotos = java.io.File(archivos.root, "evidencias").apply { mkdirs() }
        java.io.File(fotos, "foto.jpg").writeText("imagen")
        doThrow(HttpException(Response.error<Any>(409, "conflicto".toResponseBody()))).`when`(remoto)
            .subirFoto("token", "OT-1002", java.io.File(fotos, "foto.jpg"))
        `when`(remoto.enviarInforme("token", "OT-1003", "Motor", "Limpieza", "Filtro")).thenReturn(IntervencionApiResponse("OT-1003"))
        sync.sincronizarAntesDeRefrescar()
        verify(remoto, times(1)).cambiarEstado("token", "OT-1004", EstadoOt.ACEPTADA)
        verify(remoto, never()).cambiarEstado("token", "OT-1005", EstadoOt.ACEPTADA)
        verify(f.db).completarOperacion(4)
        verify(f.db).completarOperacion(5)
        verify(f.db).completarOperacion(1)
        verify(f.db, never()).completarOperacion(2)
        verify(f.db).completarOperacion(3)
        sync.sincronizarAntesDeRefrescar()
        verify(remoto, times(1)).subirFoto("token", "OT-1002", java.io.File(fotos, "foto.jpg"))
    }

    @Test fun sinRedOSinSesionConservaLaCola() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        val contexto = mock(Context::class.java)
        val red = mock(ConnectivityManager::class.java)
        `when`(contexto.applicationContext).thenReturn(contexto)
        `when`(contexto.getSystemService(Context.CONNECTIVITY_SERVICE)).thenReturn(red)
        val sesion = SesionActual()
        val sync = OfflineSyncCoordinator(contexto, f.repository, mock(OrdenesRemotoRepository::class.java), sesion)
        assertFalse(sync.hayInternetValidado())
        sync.sincronizarAntesDeRefrescar()
        sesion.actualizar(f.tecnico, "token")
        sync.sincronizarAntesDeRefrescar()
        verify(f.db, never()).leerOperacionesPendientes()
    }
}
