package com.proyecto.acis.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mantiene la caché de órdenes en SQLite y publica las escrituras confirmadas mediante StateFlow.
 * Las fotos se guardan aparte en el directorio privado de la aplicación.
 */
class OrdenesRepository(
    context: Context,
    private val database: OrdenesDb = OrdenesDb(context),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    // Almacén antiguo: se consulta únicamente para importar órdenes de versiones previas.
    private val preferences = context.getSharedPreferences("acis_ordenes_locales", Context.MODE_PRIVATE)
    private val fotos = File(context.filesDir, "evidencias")
    // Estado observable privado; asStateFlow expone lectura sin permitir modificaciones externas.
    private val _ordenes = MutableStateFlow<List<OrdenTrabajo>>(emptyList())
    val ordenes = _ordenes.asStateFlow()
    private val _usuarios = MutableStateFlow<List<Usuario>>(emptyList())
    // Publica identidades y accesos de solo lectura; la UI no modifica directamente esta lista.
    val usuarios = _usuarios.asStateFlow()

    // Las entradas suspendidas al final de esta clase ejecutan estas operaciones en Dispatchers.IO.
    private fun cargarInterno() {
        // Primero abre/inicializa la base; después publica las cuentas, incluida la migración del administrador.
        _ordenes.value = cargarOrdenes()
        _usuarios.value = database.leerUsuarios()
    }
    private fun autenticarInterno(correo: String, clave: String): Usuario? = database.autenticar(correo, clave)
    // La conexión es compartida por la aplicación y solo se debe cerrar cuando ningún consumidor la utilice.
    fun cerrar() = database.close()

    private fun crearInterno(
        local: String,
        ubicacionLocal: String,
        equipo: String,
        descripcion: String,
        fecha: String,
        tipo: TipoOt,
        prioridad: PrioridadOt,
        clienteCorreo: String,
        tecnico: String,
        equipoTrabajoId: Long? = null,
        equipoTrabajoNombre: String = "",
        tecnicosEquipo: List<String> = emptyList(),
    ): String? {
        if (listOf(local, equipo, descripcion, fecha).any { it.isBlank() }) return null
        if (tipo == TipoOt.SIN_ESPECIFICAR || prioridad == PrioridadOt.SIN_ESPECIFICAR) return null
        // Calcula el próximo identificador a partir del mayor número presente en la lista actual.
        val siguiente = (_ordenes.value.mapNotNull { it.id.removePrefix("OT-").toIntOrNull() }.maxOrNull() ?: 1000) + 1
        val id = "OT-$siguiente"
        val nueva = OrdenTrabajo(
            id = id,
            local = local.trim(),
            ubicacionLocal = ubicacionLocal.trim(),
            equipo = equipo.trim(),
            descripcion = descripcion.trim(),
            fechaProgramada = fecha.trim(),
            tipo = tipo,
            prioridad = prioridad,
            estado = if (equipoTrabajoId != null) EstadoOt.ASIGNADA else EstadoOt.CREADA,
            tecnico = tecnico,
            ultimaActualizacion = siguienteMarca(),
            clienteCorreo = clienteCorreo,
            equipoTrabajoId = equipoTrabajoId,
            equipoTrabajoNombre = equipoTrabajoNombre,
            tecnicosEquipo = tecnicosEquipo,
        )
        // Primero persiste; solo publica la nueva lista si SQLite confirma la inserción.
        if (!database.insertar(nueva)) return null
        _ordenes.value = _ordenes.value + nueva
        return id
    }

    private fun actualizarDatosInterno(
        id: String,
        local: String,
        ubicacionLocal: String,
        equipo: String,
        descripcion: String,
        fecha: String,
        tipo: TipoOt,
        prioridad: PrioridadOt,
        clienteCorreo: String,
        tecnico: String,
        equipoTrabajoId: Long? = null,
        equipoTrabajoNombre: String = "",
        tecnicosEquipo: List<String> = emptyList(),
    ): Boolean {
        val actual = _ordenes.value.firstOrNull { it.id == id } ?: return false
        // copy crea otra instancia inmutable con los campos modificados.
        val nueva = actual.copy(
            local = local.trim(),
            ubicacionLocal = ubicacionLocal.trim(),
            equipo = equipo.trim(),
            descripcion = descripcion.trim(),
            fechaProgramada = fecha.trim(),
            tipo = tipo,
            prioridad = prioridad,
            ultimaActualizacion = siguienteMarca(),
            clienteCorreo = clienteCorreo,
            tecnico = tecnico,
            equipoTrabajoId = equipoTrabajoId,
            equipoTrabajoNombre = equipoTrabajoNombre,
            tecnicosEquipo = tecnicosEquipo,
        )
        if (!database.actualizar(nueva, actual.estado)) return false
        _ordenes.value = _ordenes.value.map { if (it.id == id) nueva else it }
        return true
    }

    // Asigna la OT al técnico seleccionado por el planificador.
    private fun asignarInterno(id: String, tecnico: String): Boolean = cambiar(id, EstadoOt.CREADA) {
        it.copy(estado = EstadoOt.ASIGNADA, tecnico = tecnico)
    }

    // El técnico acepta la OT asignada
    private fun aceptarInterno(id: String): Boolean =
        cambiar(id, EstadoOt.CREADA) { it.copy(estado = EstadoOt.ACEPTADA) } ||
            cambiar(id, EstadoOt.ASIGNADA) { it.copy(estado = EstadoOt.ACEPTADA) }

    // Inicia la visita técnica, registra la fecha/hora de check-in y guarda la ubicación
    private fun iniciarVisitaInterno(id: String, ubicacion: String?, actor: String): Boolean = cambiar(id, EstadoOt.ACEPTADA) {
        it.copy(estado = EstadoOt.EN_VISITA, checkIn = ahora(), ubicacionCheckIn = ubicacion.orEmpty(), checkInPor = actor)
    }

    // Guarda borrador local del trabajo realizado durante la visita
    private fun guardarBorradorInterno(id: String, diagnostico: String, actividad: String, materiales: String): Boolean =
        cambiar(id, EstadoOt.EN_VISITA) {
            it.copy(diagnostico = diagnostico.trim(), actividad = actividad.trim(), materiales = materiales.trim())
        }

    // Asocia a la OT un archivo ya creado por la cámara; aquí se guarda su nombre en SQLite.
    private fun guardarFotoInterno(id: String, nombre: String): Boolean {
        val archivo = File(fotos, nombre)
        // Acepta un nombre simple y exige un archivo existente con contenido.
        if (nombre != File(nombre).name || !archivo.isFile || archivo.length() == 0L) return false

        val anterior = _ordenes.value.firstOrNull { it.id == id }?.fotoEvidencia.orEmpty()
        val guardado = cambiar(id, EstadoOt.EN_VISITA) { it.copy(fotoEvidencia = nombre) }
        if (guardado && anterior != nombre) eliminarFotoSinReferencia(anterior)
        // Las evidencias anteriores se conservan mientras puedan estar pendientes.
        // Las fotos anteriores pueden seguir referenciadas por la cola sin conexión.
        return guardado
    }

    // Finaliza la visita técnica y registra la fecha/hora de check-out
    private fun enviarInformeInterno(id: String, diagnostico: String, actividad: String, materiales: String, actor: String): Boolean {
        if (diagnostico.isBlank() || actividad.isBlank()) return false
        return cambiar(id, EstadoOt.EN_VISITA) {
            it.copy(
                estado = EstadoOt.PENDIENTE_CONFORMIDAD,
                diagnostico = diagnostico.trim(),
                actividad = actividad.trim(),
                materiales = materiales.trim(),
                checkOut = ahora(),
                finalizadaPor = actor,
            )
        }
    }

    // Registra una observación formulada por el cliente
    private fun observarInterno(id: String, observacion: String): Boolean {
        if (observacion.isBlank()) return false
        return cambiar(id, EstadoOt.PENDIENTE_CONFORMIDAD) {
            it.copy(estado = EstadoOt.OBSERVADA, observacionCliente = observacion.trim())
        }
    }

    // Registra la respuesta del técnico a una observación del cliente
    private fun responderObservacionInterno(id: String, respuesta: String): Boolean {
        if (respuesta.isBlank()) return false
        return cambiar(id, EstadoOt.OBSERVADA) {
            it.copy(estado = EstadoOt.PENDIENTE_CONFORMIDAD, respuestaTecnico = respuesta.trim())
        }
    }

    // Aprueba la conformidad de la OT y la marca como CERRADA
    private fun aprobarInterno(id: String): Boolean = cambiar(id, EstadoOt.PENDIENTE_CONFORMIDAD) {
        it.copy(estado = EstadoOt.CERRADA, fechaConformidad = ahora())
    }

    // Elimina una Orden de Trabajo, borrando su archivo de foto y su registro en SQLite (CRUD - Delete)
    private fun borrarInterno(id: String): Boolean {
        val actual = _ordenes.value.firstOrNull { it.id == id } ?: return false
        if (!database.borrar(id)) return false
        _ordenes.value = _ordenes.value.filterNot { it.id == id }
        eliminarFotoSinReferencia(actual.fotoEvidencia)
        return true
    }
    // Centraliza las transiciones: exige el estado de origen antes de aplicar la función cambio.
    private fun cambiar(id: String, estadoRequerido: EstadoOt, cambio: (OrdenTrabajo) -> OrdenTrabajo): Boolean {
        val actual = _ordenes.value.firstOrNull { it.id == id && it.estado == estadoRequerido } ?: return false
        // cambio recibe la OT actual y devuelve otra instancia; la marca permite ordenar la lista.
        val nueva = cambio(actual).copy(ultimaActualizacion = siguienteMarca())
        if (!database.actualizar(nueva, estadoRequerido)) return false
        // Publica solo después de persistir. SQLite y StateFlow no forman una única transacción.
        _ordenes.value = _ordenes.value.map { if (it.id == id) nueva else it }
        return true
    }

    // Carga las órdenes almacenadas en SQLite o las inicializa con datos de demostración
    private fun cargarOrdenes(): List<OrdenTrabajo> {
        val actuales = database.leer()
        // Si ya se inicializó, respeta incluso una base vacía tras eliminar todas las órdenes.
        if (database.estaInicializada()) return actuales
        if (actuales.isNotEmpty()) return actuales
        // Antes de crear ejemplos, intenta recuperar los registros del almacenamiento anterior.
        val anteriores = leerOrdenesAnteriores()
        if (anteriores.isNotEmpty()) {
            check(database.guardarTodas(anteriores)) { "No se pudieron importar las órdenes anteriores" }
            return anteriores
        }
        // Inicializar datos semilla para demostración interactiva
        val semillas = OrdenesSemilla.obtenerOrdenesSemilla()
        check(database.guardarTodas(semillas)) { "No se pudieron guardar las órdenes iniciales" }
        return semillas
    }

    // Genera una marca de tiempo secuencial para ordenamiento
    private fun siguienteMarca(): Long = maxOf(
        System.currentTimeMillis(),
        (_ordenes.value.maxOfOrNull { it.ultimaActualizacion } ?: 0L) + 1,
    )

    // Importación de una versión anterior: no es una copia de seguridad de los cambios actuales.
    private fun leerOrdenesAnteriores(): List<OrdenTrabajo> = try {
        val json = JSONArray(preferences.getString("ordenes", "[]"))
        (0 until json.length()).map { index ->
            val item = json.getJSONObject(index)
            OrdenTrabajo(
                id = item.getString("id"),
                local = item.optString("local"),
                ubicacionLocal = item.optString("ubicacionLocal"),
                equipo = item.optString("equipo"),
                descripcion = item.optString("descripcion"),
                fechaProgramada = item.optString("fechaProgramada"),
                tipo = TipoOt.entries.firstOrNull { it.name == item.optString("tipo") }
                    ?: TipoOt.SIN_ESPECIFICAR,
                prioridad = PrioridadOt.entries.firstOrNull { it.name == item.optString("prioridad") }
                    ?: PrioridadOt.SIN_ESPECIFICAR,
                estado = EstadoOt.valueOf(item.getString("estado")),
                tecnico = item.optString("tecnico"),
                checkIn = item.optString("checkIn"),
                checkOut = item.optString("checkOut"),
                diagnostico = item.optString("diagnostico"),
                actividad = item.optString("actividad"),
                materiales = item.optString("materiales"),
                observacionCliente = item.optString("observacionCliente"),
                respuestaTecnico = item.optString("respuestaTecnico"),
                fechaConformidad = item.optString("fechaConformidad"),
            )
        }
    } catch (_: Exception) {
        // Si el JSON no se puede interpretar, la carga inicial continúa con una lista vacía.
        emptyList()
    }

    companion object {
        const val TECNICO_DEMO = "Técnico demo"

        // Formatea la fecha y hora actual en zona horaria local
        private fun ahora(): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-CL"))
            .format(Date())
    }
    // IO evita bloquear Compose; Mutex serializa lecturas/modificaciones de la lista y SQLite.
    private val mutex = Mutex()
    // Función genérica: devuelve el resultado de la acción, ejecutada en IO y protegida por Mutex.
    private suspend fun <T> enIo(accion: () -> T): T = withContext(ioDispatcher) {
        mutex.withLock { accion() }
    }
    // API suspendida del repositorio: todas estas entradas pasan por enIo para serializar el acceso.
    suspend fun cargar() = enIo { cargarInterno() }
    /** Aplica el listado de la sesión actual. Retira las órdenes ausentes y conserva las referencias locales de las fotos de las órdenes que siguen visibles. */
    suspend fun reemplazarDesdeServidor(ordenesServidor: List<OrdenTrabajo>): Boolean = enIo {
        val porId = ordenesServidor.associateBy { it.id }
        _ordenes.value.filter { it.id !in porId }.forEach { obsoleta ->
            database.borrar(obsoleta.id)
            // Las evidencias pueden estar pendientes en la cola de otra sesión.
        }
        val pendientes = database.leerOperacionesPendientes()
            .filter { it.tipo in setOf(TipoOperacionSync.ACEPTACION, TipoOperacionSync.CHECK_IN, TipoOperacionSync.INFORME) }
            .map { it.codigoOt }.toSet()
        val sincronizadas = ordenesServidor.map { remota ->
            val local = _ordenes.value.firstOrNull { it.id == remota.id }
            // Conserva el avance local hasta enviar las operaciones pendientes de esta OT.
            val etapas = listOf(EstadoOt.CREADA, EstadoOt.ASIGNADA, EstadoOt.ACEPTADA, EstadoOt.EN_VISITA, EstadoOt.PENDIENTE_CONFORMIDAD)
            val base = local?.takeIf {
                val etapaRemota = etapas.indexOf(remota.estado)
                remota.id in pendientes && etapaRemota >= 0 && etapas.indexOf(it.estado) > etapaRemota
            } ?: remota
            base.copy(fotoEvidencia = local?.fotoEvidencia?.takeIf { it.isNotBlank() } ?: base.fotoEvidencia)
        }
        val guardadas = sincronizadas.all { guardarEnBase(it) }
        if (guardadas) _ordenes.value = sincronizadas
        guardadas
    }

    /** Actualiza una fila de la caché tras una operación confirmada por ot-gestion. */
    suspend fun guardarDesdeServidor(orden: OrdenTrabajo): Boolean = enIo {
        val actual = _ordenes.value.firstOrNull { it.id == orden.id }
        val guardada = guardarEnBase(orden.copy(
            fotoEvidencia = actual?.fotoEvidencia?.takeIf { it.isNotBlank() } ?: orden.fotoEvidencia,
        ))
        if (guardada) _ordenes.value = if (actual == null) {
            _ordenes.value + orden
        } else {
            _ordenes.value.map { if (it.id == orden.id) orden.copy(fotoEvidencia = actual.fotoEvidencia.ifBlank { orden.fotoEvidencia }) else it }
        }
        guardada
    }

    private fun guardarEnBase(orden: OrdenTrabajo): Boolean {
        val actual = _ordenes.value.firstOrNull { it.id == orden.id }
        if (actual == null) return database.insertar(orden)
        return database.actualizar(orden, actual.estado) ||
            (database.borrar(orden.id) && database.insertar(orden))
    }
    suspend fun registrarUsuario(actor: String, nombre: String, correo: String, perfil: Perfil, clave: String) = enIo {
        val resultado = database.registrarUsuario(actor, nombre, correo, perfil, clave)
        if (resultado == com.proyecto.acis.domain.ResultadoRegistro.CREADO) _usuarios.value = database.leerUsuarios()
        resultado
    }
    suspend fun actualizarAcceso(actorCorreo: String, correo: String, perfil: Perfil, activo: Boolean): Boolean = enIo {
        // enIo ejecuta fuera del hilo de la interfaz y serializa el acceso mediante Mutex.
        val guardado = database.actualizarAcceso(actorCorreo, correo, perfil, activo)
        // Recarga solo tras confirmar la escritura para no mostrar permisos que no llegaron a guardarse.
        if (guardado) _usuarios.value = database.leerUsuarios()
        guardado
    }
    suspend fun autenticar(correo: String, clave: String) = enIo { autenticarInterno(correo, clave) }
    suspend fun crear(local: String, ubicacionLocal: String, equipo: String, descripcion: String, fecha: String, tipo: TipoOt, prioridad: PrioridadOt, clienteCorreo: String, tecnico: String, equipoTrabajoId: Long? = null, equipoTrabajoNombre: String = "", tecnicosEquipo: List<String> = emptyList()) =
        enIo { crearInterno(local, ubicacionLocal, equipo, descripcion, fecha, tipo, prioridad, clienteCorreo, tecnico, equipoTrabajoId, equipoTrabajoNombre, tecnicosEquipo) }
    suspend fun actualizarDatos(id: String, local: String, ubicacionLocal: String, equipo: String, descripcion: String, fecha: String, tipo: TipoOt, prioridad: PrioridadOt, clienteCorreo: String, tecnico: String, equipoTrabajoId: Long? = null, equipoTrabajoNombre: String = "", tecnicosEquipo: List<String> = emptyList()) =
        enIo { actualizarDatosInterno(id, local, ubicacionLocal, equipo, descripcion, fecha, tipo, prioridad, clienteCorreo, tecnico, equipoTrabajoId, equipoTrabajoNombre, tecnicosEquipo) }
    suspend fun asignar(id: String, tecnico: String) = enIo { asignarInterno(id, tecnico) }
    suspend fun aceptar(id: String) = enIo { aceptarInterno(id) }
    suspend fun iniciarVisita(id: String, ubicacion: String?, actor: String = "") = enIo { iniciarVisitaInterno(id, ubicacion, actor) }
    suspend fun guardarBorrador(id: String, diagnostico: String, actividad: String, materiales: String) =
        enIo { guardarBorradorInterno(id, diagnostico, actividad, materiales) }
    suspend fun guardarFoto(id: String, nombre: String) = enIo { guardarFotoInterno(id, nombre) }

    // Entrega el archivo existente para que se envíe también al servicio de evidencias.
    suspend fun archivoFoto(nombre: String): File? = enIo {
        if (nombre != File(nombre).name) null else File(fotos, nombre).takeIf { it.isFile && it.length() > 0L }
    }
    suspend fun enviarInforme(id: String, diagnostico: String, actividad: String, materiales: String, actor: String = "") =
        enIo { enviarInformeInterno(id, diagnostico, actividad, materiales, actor) }
    suspend fun observar(id: String, observacion: String) = enIo { observarInterno(id, observacion) }
    suspend fun responderObservacion(id: String, respuesta: String) = enIo { responderObservacionInterno(id, respuesta) }
    suspend fun aprobar(id: String) = enIo { aprobarInterno(id) }
    suspend fun borrar(id: String) = enIo { borrarInterno(id) }

    /** Persiste el envío pendiente para que pueda reintentarse después de cerrar y volver a abrir la app. */
    suspend fun encolarOperacion(codigoOt: String, tipo: TipoOperacionSync, payload: String) = enIo {
        database.encolarOperacion(codigoOt, tipo, payload)
    }
    suspend fun operacionesPendientes() = enIo { database.leerOperacionesPendientes() }
    suspend fun completarOperacion(id: Long) = enIo {
        val operacion = database.leerOperacionesPendientes().firstOrNull { it.id == id }
        val completada = database.completarOperacion(id)
        if (completada && operacion?.tipo == TipoOperacionSync.FOTO) {
            val nombre = runCatching { org.json.JSONObject(operacion.payload).optString("nombre") }.getOrDefault("")
            eliminarFotoSinReferencia(nombre)
        }
        completada
    }

    private fun eliminarFotoSinReferencia(nombre: String) {
        if (nombre.isBlank() || nombre != File(nombre).name) return
        if (_ordenes.value.any { it.fotoEvidencia == nombre }) return
        val pendiente = database.leerOperacionesPendientes().any {
            it.tipo == TipoOperacionSync.FOTO &&
                runCatching { org.json.JSONObject(it.payload).optString("nombre") == nombre }.getOrDefault(true)
        }
        if (!pendiente) File(fotos, nombre).delete()
    }
}
