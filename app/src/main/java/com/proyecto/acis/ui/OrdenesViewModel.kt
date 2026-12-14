package com.proyecto.acis.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.acis.data.EstadoOt
import com.proyecto.acis.data.OrdenTrabajo
import com.proyecto.acis.data.OrdenesRemotoRepository
import com.proyecto.acis.data.OrdenesRepository
import com.proyecto.acis.data.OfflineSyncCoordinator
import com.proyecto.acis.data.OperacionSincronizada
import com.proyecto.acis.data.TipoOperacionSync
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.data.PrioridadOt
import com.proyecto.acis.data.TipoOt
import com.proyecto.acis.data.Usuario
import com.proyecto.acis.data.remote.aDominio
import com.proyecto.acis.domain.DatosCrearOt
import com.proyecto.acis.domain.ErroresCrearOt
import com.proyecto.acis.domain.ErroresInforme
import com.proyecto.acis.domain.PermisosOt
import com.proyecto.acis.domain.UsuariosRepository
import com.proyecto.acis.domain.ValidadorOt
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.ui.state.OrdenesUiState
import com.proyecto.acis.ui.state.FormularioDetalle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import org.json.JSONObject
import java.io.IOException

/**
 * ViewModel que gestiona el estado de la UI y coordina las acciones del usuario
 * con la capa de repositorio y validación de dominio.
 */
class OrdenesViewModel(
    private val repository: OrdenesRepository,
    private val sesion: SesionActual,
    private val usuariosRemotos: UsuariosRepository? = null,
    private val ordenesRemotas: OrdenesRemotoRepository? = null,
    private val sincronizadorOffline: OfflineSyncCoordinator? = null,
) : ViewModel() {
    private val _uiState = MutableStateFlow(OrdenesUiState())
    val uiState: StateFlow<OrdenesUiState> = _uiState.asStateFlow()

    val usuario: Usuario? get() = sesion.usuario.value
    val ordenes = repository.ordenes
    private val _usuarios = MutableStateFlow<List<Usuario>>(repository.usuarios.value)
    val usuarios = _usuarios.asStateFlow()

    val ocupado: Boolean get() = _uiState.value.ocupado
    val errorGeneral: String? get() = _uiState.value.errorGeneral
    val datosCrear: DatosCrearOt get() = _uiState.value.datosCrear
    val errorGuardarCrear: Boolean get() = _uiState.value.errorGuardarCrear
    private var mostrarErroresCrear: Boolean
        get() = _uiState.value.mostrarErroresCrear
        set(value) { _uiState.value = _uiState.value.copy(mostrarErroresCrear = value) }

    init {
        viewModelScope.launch {
            repository.ordenes.collect { lista ->
                _uiState.value = _uiState.value.copy(ordenes = lista)
            }
        }
        sincronizadorOffline?.let { sincronizador ->
            viewModelScope.launch {
                sincronizador.operacionesSincronizadas.collect { operacion ->
                    val aviso = _uiState.value.mensajeDetalle
                    if (aviso?.first == operacion.codigoOt && aviso.second.contains("se sincronizará")) {
                        val mensaje = when (operacion.tipo) {
                            TipoOperacionSync.CHECK_IN -> "Check-in sincronizado."
                            TipoOperacionSync.INFORME -> "Informe sincronizado."
                            TipoOperacionSync.FOTO -> "Foto sincronizada."
                        }
                        _uiState.value = _uiState.value.copy(mensajeDetalle = operacion.codigoOt to mensaje)
                    }
                }
            }
            viewModelScope.launch {
                sincronizador.operacionesPendientesAtencion.collect { operacion ->
                    val mensaje = when (operacion.tipo) {
                        TipoOperacionSync.FOTO -> "Foto pendiente: la OT está cerrada en el servidor. La evidencia sigue guardada en este teléfono."
                        TipoOperacionSync.INFORME -> "Informe pendiente: el servidor rechazó la operación por el estado actual de la OT. Los datos siguen guardados en este teléfono."
                        TipoOperacionSync.CHECK_IN -> "Check-in pendiente: el servidor rechazó la operación por el estado actual de la OT. Los datos siguen guardados en este teléfono."
                    }
                    _uiState.value = _uiState.value.copy(mensajeDetalle = operacion.codigoOt to mensaje)
                }
            }
        }
        viewModelScope.launch {
            repository.cargar()
            repository.usuarios.collect { locales ->
                if (_usuarios.value.isEmpty()) _usuarios.value = locales
                _uiState.value = _uiState.value.copy(usuarios = _usuarios.value)
            }
        }
        usuariosRemotos?.let { remoto ->
            viewModelScope.launch {
                remoto.usuarios.collect { cuentas ->
                    if (cuentas.isNotEmpty()) {
                        _usuarios.value = cuentas
                        _uiState.value = _uiState.value.copy(usuarios = cuentas)
                    }
                }
            }
            viewModelScope.launch {
                sesion.token.collect { token ->
                    if (!token.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(ordenesRemotasCargadas = false)
                        try {
                            repository.cargar()
                            sincronizadorOffline?.sincronizarAntesDeRefrescar()
                            remoto.cargar(token)
                            val lista = ordenesRemotas?.listar(token)?.map { it.aDominio() }
                        if (lista != null) {
                            repository.reemplazarDesdeServidor(lista)
                            _uiState.value = _uiState.value.copy(ordenesRemotasCargadas = true)
                        }
                        } catch (cancelada: CancellationException) {
                            throw cancelada
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    val clientesActivos get() = usuarios.value.filter { it.activo && it.perfil == Perfil.CLIENTE }
    val tecnicosActivos get() = usuarios.value.filter { it.activo && it.perfil == Perfil.TECNICO }

    /** Refresca el catálogo remoto al entrar a Equipo, para no depender de una carga anterior de sesión. */
    fun refrescarDirectorioTecnicos() {
        val token = sesion.token.value ?: return
        val remoto = usuariosRemotos ?: return
        viewModelScope.launch {
            try {
                remoto.cargar(token)
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorGeneral = "No se pudo actualizar la lista de técnicos. Revisa la conexión y tu sesión de planificador.",
                )
            }
        }
    }
    fun etiquetaTecnico(identificador: String): String =
        usuarios.value.firstOrNull {
            it.perfil == Perfil.TECNICO &&
                (it.correo.equals(identificador, ignoreCase = true) || it.nombre.equals(identificador, ignoreCase = true))
        }?.nombre ?: identificador

    val perfil: Perfil get() = usuario?.perfil ?: Perfil.PLANIFICADOR

    fun formularioDetalle(orden: OrdenTrabajo): FormularioDetalle {
        val existente = _uiState.value.formulariosDetalle[orden.id]
        if (existente != null) return existente
        val inicial =
            FormularioDetalle(
                diagnostico = orden.diagnostico,
                actividad = orden.actividad,
                materiales = orden.materiales,
            )
        _uiState.value = _uiState.value.copy(
            formulariosDetalle = _uiState.value.formulariosDetalle + (orden.id to inicial),
        )
        return inicial
    }

    fun cambiarDiagnostico(id: String, valor: String) = cambiarDetalle(id) { it.copy(diagnostico = valor) }
    fun cambiarActividad(id: String, valor: String) = cambiarDetalle(id) { it.copy(actividad = valor) }
    fun cambiarMateriales(id: String, valor: String) = cambiarDetalle(id) { it.copy(materiales = valor) }
    fun cambiarObservacion(id: String, valor: String) = cambiarDetalle(id) { it.copy(observacion = valor) }
    fun cambiarRespuesta(id: String, valor: String) = cambiarDetalle(id) { it.copy(respuesta = valor) }

    private fun cambiarDetalle(id: String, cambio: (FormularioDetalle) -> FormularioDetalle) {
        val actual = _uiState.value.formulariosDetalle[id] ?: return
        _uiState.value = _uiState.value.copy(
            formulariosDetalle = _uiState.value.formulariosDetalle + (id to cambio(actual)),
        )
    }

    val erroresCrear: ErroresCrearOt
        get() = if (_uiState.value.mostrarErroresCrear) ValidadorOt.crear(
            _uiState.value.datosCrear,
            clientesActivos.map { it.correo },
            tecnicosActivos.map { it.correo },
            listOfNotNull(_uiState.value.datosCrear.equipoTrabajoId),
        ) else ErroresCrearOt()

    fun erroresInforme(id: String, diagnostico: String, actividad: String): ErroresInforme =
        if (_uiState.value.ordenInformeConErrores == id) ValidadorOt.informe(diagnostico, actividad) else ErroresInforme()

    fun errorObservacion(id: String, texto: String): String? =
        if (_uiState.value.ordenObservacionConError == id) ValidadorOt.observacion(texto) else null

    fun errorRespuesta(id: String, texto: String): String? =
        if (_uiState.value.ordenRespuestaConError == id) ValidadorOt.respuesta(texto) else null

    fun mensaje(ordenId: String): String =
        _uiState.value.mensajeDetalle?.takeIf { it.first == ordenId }?.second.orEmpty()

    fun cambiarCliente(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(clienteCorreo = valor)) }
    fun cambiarTecnico(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(tecnicoCorreo = valor)) }
    fun cambiarEquipoTrabajo(id: Long, nombre: String, tecnicos: List<String>) {
        _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(
            equipoTrabajoId = id, equipoTrabajoNombre = nombre, tecnicosEquipo = tecnicos,
        ))
    }
    fun cambiarLocal(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(local = valor)) }
    fun cambiarUbicacionLocal(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(ubicacionLocal = valor)) }
    fun cambiarEquipo(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(equipo = valor)) }
    fun cambiarDescripcion(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(descripcion = valor)) }
    fun cambiarTipo(valor: TipoOt) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(tipo = valor)) }
    fun cambiarPrioridad(valor: PrioridadOt) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(prioridad = valor)) }
    fun cambiarFecha(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(fecha = valor)) }
    fun cambiarHora(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(hora = valor)) }

    fun cargarParaEditar(orden: OrdenTrabajo) {
        val partesFecha = orden.fechaProgramada.split(" ")
        _uiState.value = _uiState.value.copy(
            datosCrear = DatosCrearOt(
                local = orden.local,
                ubicacionLocal = orden.ubicacionLocal,
                equipo = orden.equipo,
                descripcion = orden.descripcion,
                tipo = orden.tipo,
                prioridad = orden.prioridad,
                fecha = partesFecha.getOrNull(0).orEmpty(),
                hora = partesFecha.getOrNull(1).orEmpty(),
                clienteCorreo = orden.clienteCorreo,
                tecnicoCorreo = usuarios.value.firstOrNull {
                    it.perfil == Perfil.TECNICO &&
                        (it.correo.equals(orden.tecnico, ignoreCase = true) || it.nombre.equals(orden.tecnico, ignoreCase = true))
                }?.correo.orEmpty(),
                equipoTrabajoId = orden.equipoTrabajoId,
                equipoTrabajoNombre = orden.equipoTrabajoNombre,
                tecnicosEquipo = orden.tecnicosEquipo,
            ),
            mostrarErroresCrear = false,
        )
    }

    private suspend fun actualizarOtInterno(id: String): Boolean {
        _uiState.value = _uiState.value.copy(mostrarErroresCrear = true)
        val datos = _uiState.value.datosCrear
        if (ValidadorOt.crear(datos, clientesActivos.map { it.correo }, tecnicosActivos.map { it.correo }, listOfNotNull(datos.equipoTrabajoId)).hayErrores) return false
        val tipo = datos.tipo ?: return false
        val prioridad = datos.prioridad ?: return false
        val actual = ordenes.value.firstOrNull { it.id == id } ?: return false
        val token = sesion.token.value
        val actualizado = if (ordenesRemotas != null && !token.isNullOrBlank()) {
            val respuesta = ordenesRemotas.actualizar(
                token,
                actual.copy(
                    local = datos.local,
                    ubicacionLocal = datos.ubicacionLocal,
                    equipo = datos.equipo,
                    descripcion = datos.descripcion,
                    fechaProgramada = "${datos.fecha} ${datos.hora}",
                    tipo = tipo,
                    prioridad = prioridad,
                    clienteCorreo = datos.clienteCorreo,
                    tecnico = datos.equipoTrabajoNombre,
                    equipoTrabajoId = datos.equipoTrabajoId,
                    equipoTrabajoNombre = datos.equipoTrabajoNombre,
                    tecnicosEquipo = datos.tecnicosEquipo,
                ),
                null,
                datos.equipoTrabajoId,
            )
            repository.guardarDesdeServidor(respuesta.aDominio())
        } else {
            repository.actualizarDatos(
                id, datos.local, datos.ubicacionLocal, datos.equipo, datos.descripcion,
                "${datos.fecha} ${datos.hora}", tipo, prioridad, datos.clienteCorreo, datos.equipoTrabajoNombre,
                datos.equipoTrabajoId, datos.equipoTrabajoNombre, datos.tecnicosEquipo,
            )
        }
        if (actualizado) {
            _uiState.value = _uiState.value.copy(datosCrear = DatosCrearOt(), mostrarErroresCrear = false)
        }
        return actualizado
    }

    private suspend fun crearInterno(): String? {
        _uiState.value = _uiState.value.copy(mostrarErroresCrear = true, errorGuardarCrear = false)
        val datos = _uiState.value.datosCrear
        if (ValidadorOt.crear(datos, clientesActivos.map { it.correo }, tecnicosActivos.map { it.correo }, listOfNotNull(datos.equipoTrabajoId)).hayErrores) return null
        val tipo = datos.tipo ?: return null
        val prioridad = datos.prioridad ?: return null
        val token = sesion.token.value
        val id = if (ordenesRemotas != null) {
            if (token.isNullOrBlank()) return null
            val creada = ordenesRemotas.crear(
                token, datos.clienteCorreo, datos.local, datos.equipo, datos.descripcion,
                "${datos.fecha} ${datos.hora}", datos.ubicacionLocal, tipo, prioridad, null, datos.equipoTrabajoId,
            )
            if (!repository.guardarDesdeServidor(creada.aDominio())) return null
            creada.codigoOt
        } else {
            repository.crear(
                datos.local, datos.ubicacionLocal, datos.equipo, datos.descripcion,
                "${datos.fecha} ${datos.hora}", tipo, prioridad, datos.clienteCorreo, datos.equipoTrabajoNombre,
                datos.equipoTrabajoId, datos.equipoTrabajoNombre, datos.tecnicosEquipo,
            )
        }
        if (id != null) {
            _uiState.value = _uiState.value.copy(datosCrear = DatosCrearOt(), mostrarErroresCrear = false)
        } else {
            _uiState.value = _uiState.value.copy(errorGuardarCrear = true)
        }
        return id
    }

    fun ordenesParaPerfil(lista: List<OrdenTrabajo>, perfilVisible: Perfil): List<OrdenTrabajo> =
        lista.filter { orden ->
            perfilVisible == usuario?.perfil && PermisosOt.puedeVer(usuario, orden)
        }.sortedWith(
            compareByDescending<OrdenTrabajo> { it.ultimaActualizacion }
                .thenByDescending { it.id.removePrefix("OT-").toIntOrNull() ?: 0 },
        )

    private suspend fun refrescarDesdeServidor(id: String) {
        val token = sesion.token.value ?: return
        val remote = ordenesRemotas ?: return
        repository.guardarDesdeServidor(remote.buscar(token, id).aDominio())
    }

    private suspend fun aceptarInterno(id: String): Boolean {
        val token = sesion.token.value ?: return false
        val remote = ordenesRemotas ?: return repository.aceptar(id)
        return repository.guardarDesdeServidor(remote.cambiarEstado(token, id, EstadoOt.ACEPTADA).aDominio())
    }

    private suspend fun iniciarVisitaInterno(id: String, ubicacion: String?) {
        val token = sesion.token.value ?: throw IllegalStateException("Sesión vencida")
        val orden = ordenes.value.firstOrNull { it.id == id } ?: throw IllegalStateException("OT no disponible")
        if (orden.estado == EstadoOt.ASIGNADA) {
            if (!repository.aceptar(id)) {
                throw IllegalStateException("No se pudo aceptar la OT")
            }
        } else if (orden.estado != EstadoOt.ACEPTADA) {
            throw IllegalStateException("La OT no está asignada para iniciar")
        }
        val autor = usuario?.correo.orEmpty()
        if (!repository.iniciarVisita(id, ubicacion, autor)) throw IllegalStateException("No se pudo guardar el check-in local")
        var pendienteSync = false
        if (ordenesRemotas != null) {
            if (sincronizadorOffline?.hayInternetValidado() == false) {
                repository.encolarOperacion(id, TipoOperacionSync.CHECK_IN,
                    JSONObject().put("ubicacion", ubicacion ?: "").toString())
                pendienteSync = true
            } else try {
                if (orden.estado == EstadoOt.ASIGNADA) ordenesRemotas.cambiarEstado(token, id, EstadoOt.ACEPTADA)
                ordenesRemotas.checkIn(token, id, ubicacion)
                refrescarDesdeServidor(id)
            } catch (error: IOException) {
                repository.encolarOperacion(id, TipoOperacionSync.CHECK_IN,
                    JSONObject().put("ubicacion", ubicacion ?: "").toString())
                pendienteSync = true
                sincronizadorOffline?.intentarAhora()
            }
        }

        val guardado = ordenes.value.firstOrNull { it.id == id }?.estado == EstadoOt.EN_VISITA
        val msg = id to when {
            !guardado -> "No se pudo iniciar la visita."
            pendienteSync -> "Check-in guardado; se sincronizará al recuperar conexión."
            ubicacion == null -> "Check-in registrado sin ubicación."
            else -> "Check-in registrado con ubicación."
        }
        _uiState.value = _uiState.value.copy(mensajeDetalle = msg)
    }

    private suspend fun aprobarInterno(id: String): Boolean {
        val token = sesion.token.value ?: return false
        val remote = ordenesRemotas ?: return repository.aprobar(id)
        return repository.guardarDesdeServidor(remote.cambiarEstado(token, id, EstadoOt.CERRADA).aDominio())
    }

    private suspend fun borrarInterno(id: String): Boolean {
        val token = sesion.token.value ?: return false
        ordenesRemotas?.borrar(token, id)
        val borrado = repository.borrar(id)
        val msg = id to if (borrado) "Orden eliminada." else "No se pudo eliminar la orden."
        _uiState.value = _uiState.value.copy(mensajeDetalle = msg)
        return borrado
    }

    private suspend fun guardarBorradorInterno(id: String, diagnostico: String, actividad: String, materiales: String) {
        val guardado = repository.guardarBorrador(id, diagnostico, actividad, materiales)
        val msg = id to if (guardado) "Borrador guardado en este dispositivo." else "No se pudo guardar el borrador."
        _uiState.value = _uiState.value.copy(mensajeDetalle = msg)
    }

    private suspend fun guardarFotoInterno(id: String, nombre: String): Boolean {
        val token = sesion.token.value ?: throw IllegalStateException("Sesión vencida")
        val archivo = repository.archivoFoto(nombre) ?: return false
        val guardado = repository.guardarFoto(id, nombre)
        var pendienteSync = false
        if (guardado && ordenesRemotas != null) try {
            ordenesRemotas.subirFoto(token, id, archivo)
            refrescarDesdeServidor(id)
        } catch (error: IOException) {
            repository.encolarOperacion(id, TipoOperacionSync.FOTO, JSONObject().put("nombre", nombre).toString())
            pendienteSync = true
            sincronizadorOffline?.intentarAhora()
        }
        val msg = id to when {
            !guardado -> "No se pudo guardar la foto."
            pendienteSync -> "Foto guardada localmente; se sincronizará al recuperar conexión."
            ordenesRemotas != null -> "Foto guardada y enviada al servidor."
            else -> "Foto guardada en este dispositivo."
        }
        _uiState.value = _uiState.value.copy(mensajeDetalle = msg)
        return guardado
    }

    private suspend fun finalizarVisitaInterno(id: String, diagnostico: String, actividad: String, materiales: String): Boolean {
        _uiState.value = _uiState.value.copy(ordenInformeConErrores = id)
        if (ValidadorOt.informe(diagnostico, actividad).hayErrores) {
            _uiState.value = _uiState.value.copy(mensajeDetalle = null)
            return false
        }
        val token = sesion.token.value ?: throw IllegalStateException("Sesión vencida")
        val guardadoLocal = repository.enviarInforme(id, diagnostico, actividad, materiales, usuario?.correo.orEmpty())
        if (!guardadoLocal) return false
        var pendienteSync = false
        if (ordenesRemotas != null) try {
            ordenesRemotas.enviarInforme(token, id, diagnostico, actividad, materiales)
            refrescarDesdeServidor(id)
        } catch (error: IOException) {
            repository.encolarOperacion(id, TipoOperacionSync.INFORME, JSONObject()
                .put("diagnostico", diagnostico.trim()).put("actividad", actividad.trim())
                .put("materiales", materiales.trim()).toString())
            pendienteSync = true
            sincronizadorOffline?.intentarAhora()
        }
        val guardado = ordenes.value.firstOrNull { it.id == id }?.estado == EstadoOt.PENDIENTE_CONFORMIDAD
        val msg = id to when {
            !guardado -> "No se pudo finalizar la visita."
            pendienteSync -> "Informe guardado localmente; se sincronizará al recuperar conexión."
            ordenesRemotas != null -> "Informe enviado al servidor para revisión."
            else -> "Informe guardado en este dispositivo."
        }
        _uiState.value = _uiState.value.copy(
            mensajeDetalle = msg,
            ordenInformeConErrores = if (guardado) null else _uiState.value.ordenInformeConErrores,
        )
        return guardado
    }

    private suspend fun observarInterno(id: String, observacion: String): Boolean {
        _uiState.value = _uiState.value.copy(ordenObservacionConError = id)
        if (ValidadorOt.observacion(observacion) != null) {
            _uiState.value = _uiState.value.copy(mensajeDetalle = null)
            return false
        }
        val token = sesion.token.value ?: return false
        val guardado = if (ordenesRemotas != null) {
            repository.guardarDesdeServidor(
                ordenesRemotas.cambiarEstado(token, id, EstadoOt.OBSERVADA, observacionCliente = observacion.trim()).aDominio(),
            )
        } else repository.observar(id, observacion)
        val msg = id to if (guardado) "Observación registrada." else "No se pudo registrar la observación."
        _uiState.value = _uiState.value.copy(
            mensajeDetalle = msg,
            ordenObservacionConError = if (guardado) null else _uiState.value.ordenObservacionConError,
        )
        return guardado
    }

    private suspend fun responderObservacionInterno(id: String, respuesta: String): Boolean {
        _uiState.value = _uiState.value.copy(ordenRespuestaConError = id)
        if (ValidadorOt.respuesta(respuesta) != null) {
            _uiState.value = _uiState.value.copy(mensajeDetalle = null)
            return false
        }
        val token = sesion.token.value ?: return false
        val guardado = if (ordenesRemotas != null) {
            repository.guardarDesdeServidor(
                ordenesRemotas.cambiarEstado(token, id, EstadoOt.PENDIENTE_CONFORMIDAD, respuestaTecnico = respuesta.trim()).aDominio(),
            )
        } else repository.responderObservacion(id, respuesta)
        val msg = id to if (guardado) "Respuesta registrada; el cliente puede revisar nuevamente." else "No se pudo enviar la respuesta."
        _uiState.value = _uiState.value.copy(
            mensajeDetalle = msg,
            ordenRespuestaConError = if (guardado) null else _uiState.value.ordenRespuestaConError,
        )
        return guardado
    }

    fun limpiarBorradores() {
        if (_uiState.value.ocupado) return
        nuevoFormulario()
        _uiState.value = _uiState.value.copy(
            formulariosDetalle = emptyMap(),
            mensajeDetalle = null,
            ordenInformeConErrores = null,
            ordenObservacionConError = null,
            ordenRespuestaConError = null,
            errorGeneral = null,
        )
    }

    fun nuevoFormulario() {
        _uiState.value = _uiState.value.copy(
            datosCrear = DatosCrearOt(),
            mostrarErroresCrear = false,
            errorGuardarCrear = false,
        )
    }

    fun puedeVer(orden: OrdenTrabajo) = PermisosOt.puedeVer(usuario, orden)

    private fun ejecutar(accion: suspend () -> Unit) {
        if (_uiState.value.ocupado) return
        _uiState.value = _uiState.value.copy(ocupado = true, errorGeneral = null)
        viewModelScope.launch {
            try { accion() }
            catch (cancelada: CancellationException) { throw cancelada }
            catch (_: Exception) { _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo completar la operación. Inténtalo nuevamente.") }
            finally { _uiState.value = _uiState.value.copy(ocupado = false) }
        }
    }

    private fun autorizado(id: String, rol: Perfil): Boolean {
        val orden = ordenes.value.firstOrNull { it.id == id }
        val permitido = orden != null && PermisosOt.puedeActuar(usuario, orden, rol)
        if (!permitido) _uiState.value = _uiState.value.copy(errorGeneral = "No tienes permiso para modificar esta orden.")
        return permitido
    }

    fun crear(onResultado: (String?) -> Unit) = ejecutar {
        if (usuario?.perfil != Perfil.PLANIFICADOR) {
            _uiState.value = _uiState.value.copy(errorGeneral = "Solo el planificador puede crear órdenes.")
            onResultado(null)
        } else onResultado(crearInterno())
    }

    fun actualizarOt(id: String, onResultado: (Boolean) -> Unit) = ejecutar {
        val ok = autorizado(id, Perfil.PLANIFICADOR) && actualizarOtInterno(id)
        if (!ok && !erroresCrear.hayErrores) _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo actualizar la orden.")
        onResultado(ok)
    }

    fun borrar(id: String, onResultado: (Boolean) -> Unit) = ejecutar {
        onResultado(autorizado(id, Perfil.PLANIFICADOR) && borrarInterno(id))
    }

    fun aceptar(id: String) = ejecutar {
        if (!autorizado(id, Perfil.TECNICO)) return@ejecutar
        try {
            if (!aceptarInterno(id)) _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo aceptar la orden.")
        } catch (cancelada: CancellationException) {
            throw cancelada
        } catch (error: HttpException) {
            _uiState.value = _uiState.value.copy(errorGeneral = when (error.code()) {
                401 -> "La sesión venció. Cierra sesión e inicia nuevamente."
                403 -> "El servidor no reconoce esta OT asignada a tu cuenta. Revisa el correo del técnico asignado."
                409 -> "El servicio rechazó aceptar esta OT (HTTP 409). Reinicia ot-gestion para cargar la transición actualizada."
                else -> "El servidor rechazó aceptar la orden (HTTP ${error.code()})."
            })
        } catch (_: IOException) {
            _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo conectar con ot-gestion. Revisa que el servicio y el gateway estén activos.")
        }
    }

    fun iniciarVisita(id: String, ubicacion: String?) = ejecutar {
        if (autorizado(id, Perfil.TECNICO)) iniciarVisitaInterno(id, ubicacion)
    }

    fun aprobar(id: String, onResultado: (Boolean) -> Unit = {}) = ejecutar {
        val ok = autorizado(id, Perfil.CLIENTE) && aprobarInterno(id)
        if (!ok) _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo aprobar la orden.")
        onResultado(ok)
    }

    fun guardarBorrador(id: String, diagnostico: String, actividad: String, materiales: String) = ejecutar {
        if (autorizado(id, Perfil.TECNICO)) guardarBorradorInterno(id, diagnostico, actividad, materiales)
    }

    fun guardarFoto(id: String, nombre: String, onResultado: (Boolean) -> Unit) = ejecutar {
        val ok = if (!autorizado(id, Perfil.TECNICO)) false else try {
            guardarFotoInterno(id, nombre)
        } catch (cancelada: CancellationException) {
            throw cancelada
        } catch (error: HttpException) {
            _uiState.value = _uiState.value.copy(errorGeneral = "El servidor rechazó la foto (HTTP ${error.code()}). Comprueba que la OT esté asignada y en visita.")
            false
        } catch (_: IOException) {
            _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo conectar con el servicio para guardar la foto.")
            false
        } catch (_: Exception) {
            _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo guardar la foto. Inténtalo nuevamente.")
            false
        }
        onResultado(ok)
    }

    fun finalizarVisita(id: String, diagnostico: String, actividad: String, materiales: String, onResultado: (Boolean) -> Unit = {}) = ejecutar {
        val ok = if (!autorizado(id, Perfil.TECNICO)) false else try {
            finalizarVisitaInterno(id, diagnostico, actividad, materiales)
        } catch (cancelada: CancellationException) {
            throw cancelada
        } catch (error: HttpException) {
            _uiState.value = _uiState.value.copy(errorGeneral = "El servidor rechazó el informe (HTTP ${error.code()}).")
            false
        } catch (_: IOException) {
            _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo conectar con el servicio para guardar el informe.")
            false
        } catch (_: Exception) {
            _uiState.value = _uiState.value.copy(errorGeneral = "No se pudo guardar el informe. Inténtalo nuevamente.")
            false
        }
        onResultado(ok)
    }

    fun observar(id: String, observacion: String, onResultado: (Boolean) -> Unit = {}) = ejecutar {
        onResultado(autorizado(id, Perfil.CLIENTE) && observarInterno(id, observacion))
    }

    fun responderObservacion(id: String, respuesta: String, onResultado: (Boolean) -> Unit = {}) = ejecutar {
        onResultado(autorizado(id, Perfil.TECNICO) && responderObservacionInterno(id, respuesta))
    }
}
