package com.proyecto.acis.data

import com.proyecto.acis.data.remote.*
import com.proyecto.acis.domain.ResultadoRegistro
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*
import retrofit2.HttpException
import retrofit2.Response

/** Verifica contratos y decisiones de los adaptadores sin depender de servicios externos. */
class RepositoriosRemotosTest {
    private fun errorHttp(codigo: Int) = HttpException(Response.error<Any>(codigo, "error".toResponseBody()))
    private val usuario = UsuarioApiDto(7, "12345678-9", "Ana", "ana@acis.cl", "TECNICO", true)

    @Test fun autenticacionNormalizaYConviertePerfil() = runTest {
        val api = mock(AuthApi::class.java)
        val repo = AutenticacionRemotaRepository(api)
        val perfil = PerfilApiDto(7, usuario.rut, usuario.nombre, usuario.email, usuario.rol, true, "nuevo")
        `when`(api.login(LoginRequest("ana@acis.cl", "clave")))
            .thenReturn(LoginResponse("token", usuario.email, usuario.nombre, usuario.rol))
        `when`(api.actualizarPerfil("Bearer token", ModificarPerfilRequest("Ana", usuario.email, null, null))).thenReturn(perfil)
        repo.preparar()
        val sesion = repo.autenticar(" ana@acis.cl ", "clave")
        assertEquals(Perfil.TECNICO, sesion.usuario.perfil)
        assertEquals("token", sesion.token)
        repo.solicitarRecuperacion(" ana@acis.cl ")
        repo.restablecerClave(" token ", "Clave1234")
        verify(api).solicitarRecuperacion(RecuperarClaveRequest(usuario.email))
        verify(api).restablecerClave(RestablecerClaveRequest("token", "Clave1234"))
        assertEquals("nuevo", repo.actualizarPerfil("token", " Ana ", " ${usuario.email} ", "", "").token)
    }

    @Test fun cuentasRemotasActualizanFlujoYTraducenErrores() = runTest {
        val api = mock(AuthApi::class.java)
        val repo = UsuariosRemotoRepository(api)
        `when`(api.usuarios("Bearer token")).thenReturn(listOf(usuario))
        assertTrue(repo.cargar("token"))
        assertEquals(usuario.email, repo.usuarios.value.single().correo)
        val solicitud = RegistroUsuarioRequest(usuario.rut, "Ana", usuario.email, "Clave1234", "TECNICO")
        `when`(api.registrar("Bearer token", solicitud)).thenReturn(usuario)
        assertEquals(ResultadoRegistro.CREADO, repo.registrar("admin", "token", usuario.rut, " Ana ", usuario.email, Perfil.TECNICO, "Clave1234"))
        assertEquals(1, repo.usuarios.value.size)
        for ((codigo, esperado) in listOf(400 to ResultadoRegistro.DATOS_INVALIDOS, 403 to ResultadoRegistro.NO_AUTORIZADO, 409 to ResultadoRegistro.CORREO_DUPLICADO)) {
            doThrow(errorHttp(codigo)).`when`(api).registrar("Bearer token", solicitud)
            assertEquals(esperado, repo.registrar("admin", "token", usuario.rut, "Ana", usuario.email, Perfil.TECNICO, "Clave1234"))
        }
        assertFalse(repo.actualizarAcceso("admin", "token", "ausente", Perfil.CLIENTE, false))
        val actualizado = usuario.copy(rol = "CLIENTE", activo = false)
        `when`(api.actualizarUsuario("Bearer token", 7, ActualizarUsuarioRequest(usuario.rut, "Ana", usuario.email, "CLIENTE", false))).thenReturn(actualizado)
        assertTrue(repo.actualizarAcceso("admin", "token", "ANA@ACIS.CL", Perfil.CLIENTE, false))
        assertFalse(repo.usuarios.value.single().activo)
    }

    @Test fun pronosticoSeleccionaFechaYControlaEntradas() = runTest {
        val api = mock(OpenMeteoApi::class.java)
        val geo = mock(OpenMeteoGeocodingApi::class.java)
        val repo = ClimaRemotoRepository(api, geo)
        `when`(api.actual(-36.8, -73.0)).thenReturn(OpenMeteoResponseDto(ClimaActualDto("10:00", 18.5, 70, 3)))
        assertEquals(18.5, repo.consultar(-36.8, -73.0).temperaturaCelsius, 0.01)
        `when`(geo.buscarLocalidad("Concepción")).thenReturn(OpenMeteoGeocodingResponseDto(listOf(OpenMeteoLocalidadDto("Concepción", -36.8, -73.0, "Biobío", "Chile"))))
        `when`(geo.buscarLocalidad("Desconocido")).thenReturn(OpenMeteoGeocodingResponseDto())
        `when`(api.pronosticoDiario(-36.8, -73.0)).thenReturn(OpenMeteoPronosticoResponseDto(OpenMeteoPronosticoDiarioDto(
            listOf("2026-12-19", "2026-12-20"), listOf(10, 80), listOf(12.0, 45.0),
        )))
        val pronostico = repo.consultarPronostico(" Concepción ", "20/12/2026 10:00")
        assertEquals(80, pronostico.probabilidadLluviaMaxima)
        assertEquals(2, pronostico.alertas.size)
        for ((lugar, fecha) in listOf("" to "20/12/2026", "Concepción" to "31/02/2026", "Concepción" to "25/12/2026", "Desconocido" to "20/12/2026")) {
            try { repo.consultarPronostico(lugar, fecha); fail("Se esperaba una entrada inválida") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun equiposYOrdenesConstruyenSolicitudesConBearer() = runTest {
        val equipos = mock(EquiposTrabajoApi::class.java)
        val auth = mock(AuthApi::class.java)
        val repoEquipo = EquipoTrabajoRemotoRepository(equipos, auth)
        val equipo = EquipoTrabajoApiDto(1, "01", listOf(usuario.email))
        `when`(equipos.listar("Bearer token")).thenReturn(listOf(equipo))
        `when`(equipos.crear("Bearer token", EquipoTrabajoRequestApi("01", listOf(usuario.email)))).thenReturn(equipo)
        `when`(equipos.actualizar("Bearer token", 1, EquipoTrabajoRequestApi("01", listOf(usuario.email)))).thenReturn(equipo)
        assertEquals(listOf(equipo), repoEquipo.listar("token"))
        assertEquals(equipo, repoEquipo.guardar("token", null, " 01 ", listOf(usuario.email)))
        assertEquals(equipo, repoEquipo.guardar("token", 1, "01", listOf(usuario.email)))
        repoEquipo.eliminar("token", 1)
        verify(equipos).eliminar("Bearer token", 1)

        val ordenes = mock(OrdenesApi::class.java)
        val intervenciones = mock(IntervencionesApi::class.java)
        val repoOrden = OrdenesRemotoRepository(ordenes, intervenciones)
        val dto = OrdenApiDto("OT-1", usuario.email, "Local", "Equipo", "Trabajo", "20/12/2026 10:00", "CORRECTIVA", "ALTA", "ASIGNADA")
        `when`(ordenes.listar("Bearer token")).thenReturn(listOf(dto))
        `when`(ordenes.buscar("Bearer token", "OT-1")).thenReturn(dto)
        `when`(ordenes.crear("Bearer token", OrdenRequestApi(usuario.email, "Local", "Equipo", "Trabajo", dto.fechaProgramada, "Chile", "CORRECTIVA", "ALTA", null, 1))).thenReturn(dto)
        `when`(ordenes.actualizar("Bearer token", "OT-1", OrdenRequestApi(usuario.email, "Local", "Equipo", "Trabajo", dto.fechaProgramada, "", "CORRECTIVA", "ALTA", null, 1))).thenReturn(dto)
        `when`(ordenes.cambiarEstado("Bearer token", "OT-1", EstadoOrdenRequest("ACEPTADA"))).thenReturn(dto)
        `when`(intervenciones.checkIn("Bearer token", CheckInApiRequest("OT-1", null))).thenReturn(IntervencionApiResponse("OT-1"))
        `when`(intervenciones.informe("Bearer token", InformeApiRequest("OT-1", "Motor", "Limpieza", "Filtro"))).thenReturn(IntervencionApiResponse("OT-1"))
        assertEquals(dto, repoOrden.listar("token").single())
        assertEquals("OT-1", repoOrden.buscar("token", "OT-1").aDominio().id)
        assertEquals(dto, repoOrden.crear("token", usuario.email, "Local", "Equipo", "Trabajo", dto.fechaProgramada, "Chile", TipoOt.CORRECTIVA, PrioridadOt.ALTA, equipoTrabajoId = 1))
        repoOrden.actualizar("token", dto.aDominio(), null, 1)
        repoOrden.cambiarEstado("token", "OT-1", EstadoOt.ACEPTADA)
        repoOrden.checkIn("token", "OT-1", null)
        repoOrden.enviarInforme("token", "OT-1", "Motor", "Limpieza", "Filtro")
        repoOrden.borrar("token", "OT-1")
        verify(ordenes).cambiarEstado("Bearer token", "OT-1", EstadoOrdenRequest("ACEPTADA"))
        verify(intervenciones).checkIn("Bearer token", CheckInApiRequest("OT-1", null))
    }
}
