package com.proyecto.acis.data
// Verifica las reglas de persistencia de órdenes con una base simulada.

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.`when`
import org.mockito.Mockito.*

class OrdenesRepositoryTest {
    @get:Rule val archivos = TemporaryFolder()

    @Test fun cicloLocalRespetaEstadosYConservaInforme() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        val repo = f.repository
        repo.cargar()
        assertEquals(listOf(f.orden), repo.ordenes.value)
        assertFalse(repo.aprobar(f.orden.id))
        assertTrue(repo.aceptar(f.orden.id))
        assertFalse(repo.aceptar(f.orden.id))
        assertTrue(repo.iniciarVisita(f.orden.id, "-36.8, -73.0", f.tecnico.correo))
        assertTrue(repo.guardarBorrador(f.orden.id, "Motor", "Limpieza", "Filtro"))
        assertFalse(repo.enviarInforme(f.orden.id, " ", "Limpieza", ""))
        assertTrue(repo.enviarInforme(f.orden.id, "Motor", "Limpieza", "Filtro", f.tecnico.correo))
        assertFalse(repo.observar(f.orden.id, " "))
        assertTrue(repo.observar(f.orden.id, "Medir consumo"))
        assertFalse(repo.responderObservacion(f.orden.id, ""))
        assertTrue(repo.responderObservacion(f.orden.id, "Medido"))
        assertTrue(repo.aprobar(f.orden.id))
        val cerrada = repo.ordenes.value.single()
        assertEquals(EstadoOt.CERRADA, cerrada.estado)
        assertEquals(f.tecnico.correo, cerrada.checkInPor)
        assertEquals(f.tecnico.correo, cerrada.finalizadaPor)
        assertEquals("Medido", cerrada.respuestaTecnico)
    }

    @Test fun crudValidaDatosYNoPublicaEscriturasFallidas() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        val repo = f.repository
        repo.cargar()
        assertNull(repo.crear("", "", "", "", "", TipoOt.CORRECTIVA, PrioridadOt.ALTA, "", ""))
        assertNull(repo.crear("L", "C", "E", "D", "F", TipoOt.SIN_ESPECIFICAR, PrioridadOt.ALTA, "", ""))
        val id = repo.crear(" Local ", " Comuna ", " Equipo ", " Trabajo ", "20/12/2026 10:00",
            TipoOt.PREVENTIVA, PrioridadOt.MEDIA, f.cliente.correo, "", 2, "Equipo 02", listOf(f.tecnico.correo))!!
        assertEquals("OT-1002", id)
        assertEquals(EstadoOt.ASIGNADA, repo.ordenes.value.last().estado)
        assertFalse(repo.actualizarDatos("ausente", "L", "C", "E", "D", "F", TipoOt.CORRECTIVA, PrioridadOt.ALTA, "", ""))
        assertTrue(repo.actualizarDatos(id, " Nuevo ", " C ", " E ", " D ", "F", TipoOt.CORRECTIVA, PrioridadOt.ALTA, f.cliente.correo, f.tecnico.correo))
        assertEquals("Nuevo", repo.ordenes.value.last().local)
        `when`(f.db.borrar(id)).thenReturn(false)
        assertFalse(repo.borrar(id))
        assertEquals(2, repo.ordenes.value.size)
        `when`(f.db.borrar(id)).thenReturn(true)
        assertTrue(repo.borrar(id))
        assertFalse(repo.borrar(id))
        `when`(f.db.insertar(cualquierValor(OrdenTrabajo::class.java))).thenReturn(false)
        assertNull(repo.crear("L", "C", "E", "D", "F", TipoOt.CORRECTIVA, PrioridadOt.ALTA, "", ""))
        assertEquals(1, repo.ordenes.value.size)
    }

    @Test fun sincronizacionConservaReferenciaLocalYReemplazaCache() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        val repo = f.repository
        repo.cargar()
        val local = f.orden.copy(fotoEvidencia = "foto.jpg")
        assertTrue(repo.guardarDesdeServidor(local))
        assertTrue(repo.guardarDesdeServidor(local.copy(fotoEvidencia = "remota.jpg")))
        assertEquals("foto.jpg", repo.ordenes.value.single().fotoEvidencia)
        assertTrue(repo.reemplazarDesdeServidor(listOf(f.orden.copy(descripcion = "Actualizada"))))
        assertEquals("foto.jpg", repo.ordenes.value.single().fotoEvidencia)
        assertTrue(repo.reemplazarDesdeServidor(emptyList()))
        assertTrue(repo.ordenes.value.isEmpty())
        assertNull(repo.archivoFoto("../foto.jpg"))
        assertNull(repo.archivoFoto("ausente.jpg"))
    }

    @Test fun evidenciaRequiereArchivoYVisitaActiva() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        val repo = f.repository
        repo.cargar()
        val fotos = java.io.File(archivos.root, "evidencias").apply { mkdirs() }
        java.io.File(fotos, "foto.jpg").writeText("imagen")
        assertNotNull(repo.archivoFoto("foto.jpg"))
        assertFalse(repo.guardarFoto(f.orden.id, "foto.jpg"))
        assertTrue(repo.aceptar(f.orden.id))
        assertTrue(repo.iniciarVisita(f.orden.id, null))
        assertFalse(repo.guardarFoto(f.orden.id, "../foto.jpg"))
        assertTrue(repo.guardarFoto(f.orden.id, "foto.jpg"))
        java.io.File(fotos, "otra.jpg").writeText("otra imagen")
        assertTrue(repo.guardarFoto(f.orden.id, "otra.jpg"))
        assertFalse(java.io.File(fotos, "foto.jpg").exists())
        assertTrue(repo.borrar(f.orden.id))
        assertFalse(java.io.File(fotos, "otra.jpg").exists())
    }

    @Test fun falloDeTransicionNoModificaEstado() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        val repo = f.repository
        repo.cargar()
        `when`(f.db.actualizar(cualquierValor(OrdenTrabajo::class.java), cualquierValor(EstadoOt::class.java))).thenReturn(false)
        assertFalse(repo.aceptar(f.orden.id))
        assertEquals(EstadoOt.ASIGNADA, repo.ordenes.value.single().estado)
        assertFalse(repo.aceptar("OT-inexistente"))
    }

    @Test fun primeraCargaInicializaEjemplosYAdaptadoresLocales() = runTest {
        val f = OrdenesFixture(archivos.root, StandardTestDispatcher(testScheduler))
        `when`(f.db.estaInicializada()).thenReturn(false)
        `when`(f.db.leer()).thenReturn(emptyList())
        `when`(f.db.guardarTodas(anyList())).thenReturn(true)
        f.repository.cargar()
        assertEquals(7, f.repository.ordenes.value.size)
        assertEquals(EstadoOt.CERRADA, f.repository.ordenes.value.last().estado)
        val cuentas = UsuariosLocalRepository(f.repository)
        assertTrue(cuentas.cargar("token"))
        `when`(f.db.registrarUsuario(f.admin.correo, "Ana", "ana@acis.cl", Perfil.CLIENTE, "Clave1234"))
            .thenReturn(com.proyecto.acis.domain.ResultadoRegistro.CREADO)
        assertEquals(com.proyecto.acis.domain.ResultadoRegistro.CREADO,
            cuentas.registrar(f.admin.correo, "token", "12345678-9", "Ana", "ana@acis.cl", Perfil.CLIENTE, "Clave1234"))
        `when`(f.db.actualizarAcceso(f.admin.correo, f.cliente.correo, Perfil.TECNICO, true)).thenReturn(true)
        assertTrue(cuentas.actualizarAcceso(f.admin.correo, "token", f.cliente.correo, Perfil.TECNICO, true))
    }
}
