package com.proyecto.acis.data
// Prepara cuentas, órdenes y persistencia simulada para las pruebas.

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.*

// Mockito devuelve null para registrar el matcher. El valor solo llega al método simulado.
@Suppress("UNCHECKED_CAST")
internal fun <T> cualquierValor(tipo: Class<T>): T {
    any(tipo)
    return null as T
}

/** Prepara una caché controlada sin abrir SQLite ni acceder a la red. */
internal class OrdenesFixture(directorio: File, dispatcher: CoroutineDispatcher) {
    val planificador = Usuario("planificador@acis.cl", "Planificador", Perfil.PLANIFICADOR)
    val tecnico = Usuario("tecnico@acis.cl", "Técnico", Perfil.TECNICO)
    val cliente = Usuario("cliente@acis.cl", "Cliente", Perfil.CLIENTE)
    val admin = Usuario("admin@acis.cl", "Admin", Perfil.ADMINISTRADOR)
    val orden = OrdenTrabajo(
        id = "OT-1001", local = "Local", ubicacionLocal = "Concepción, Chile", equipo = "Chiller",
        descripcion = "Revisión", fechaProgramada = "20/12/2026 10:00", tipo = TipoOt.CORRECTIVA,
        prioridad = PrioridadOt.ALTA, estado = EstadoOt.ASIGNADA, tecnico = tecnico.correo,
        clienteCorreo = cliente.correo, equipoTrabajoId = 1, equipoTrabajoNombre = "Equipo 01",
        tecnicosEquipo = listOf(tecnico.correo),
    )
    val db: OrdenesDb = mock(OrdenesDb::class.java)
    private val context: Context = mock(Context::class.java)
    val repository: OrdenesRepository

    init {
        `when`(context.filesDir).thenReturn(directorio)
        `when`(context.getSharedPreferences(cualquierValor(String::class.java), anyInt())).thenReturn(mock(SharedPreferences::class.java))
        `when`(db.estaInicializada()).thenReturn(true)
        `when`(db.leer()).thenReturn(listOf(orden))
        `when`(db.leerUsuarios()).thenReturn(listOf(planificador, tecnico, cliente, admin))
        `when`(db.insertar(cualquierValor(OrdenTrabajo::class.java))).thenReturn(true)
        `when`(db.actualizar(cualquierValor(OrdenTrabajo::class.java), cualquierValor(EstadoOt::class.java))).thenReturn(true)
        `when`(db.borrar(cualquierValor(String::class.java))).thenReturn(true)
        repository = OrdenesRepository(context, db, dispatcher)
    }
}
