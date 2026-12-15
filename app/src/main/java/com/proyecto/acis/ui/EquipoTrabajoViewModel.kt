package com.proyecto.acis.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.acis.data.EquipoTrabajoRemotoRepository
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.data.Usuario
import com.proyecto.acis.data.remote.EquipoTrabajoApiDto
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.session.SesionPersistidaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import org.json.JSONObject

data class EquipoTrabajoUiState(
    val equipos: List<EquipoTrabajoApiDto> = emptyList(),
    val cargando: Boolean = false,
    val error: String? = null,
    val revision: Int = 0,
)

class EquipoTrabajoViewModel(
    private val repository: EquipoTrabajoRemotoRepository,
    private val sesion: SesionActual,
    private val sesionPersistida: SesionPersistidaStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(EquipoTrabajoUiState())
    val state = _state.asStateFlow()
    private var token: String? = null

    init {
        viewModelScope.launch {
            sesion.token.collectLatest { actual ->
                val anterior = token
                token = actual
                val aviso = if (anterior != null && actual != null && sesion.usuario.value?.perfil != Perfil.PLANIFICADOR) {
                    "El servidor reconoce esta sesión como ${sesion.usuario.value?.perfil?.etiqueta ?: "otro rol"}."
                } else null
                _state.value = EquipoTrabajoUiState(error = aviso)
                if (!actual.isNullOrBlank()) {
                    _state.value = EquipoTrabajoUiState(cargando = true, error = aviso)
                    try {
                        val equipos = repository.listar(actual)
                        if (sesion.token.value == actual) _state.value = _state.value.copy(equipos = equipos, cargando = false)
                    } catch (cancelada: CancellationException) {
                        throw cancelada
                    } catch (_: Exception) {
                        if (sesion.token.value == actual) _state.value = EquipoTrabajoUiState(error = "No se pudieron cargar los equipos. Revisa la conexión.")
                    }
                }
            }
        }
    }
    fun cargar(limpiarError: Boolean = true) {
        val actual = token ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(cargando = true, error = if (limpiarError) null else _state.value.error)
            runCatching { repository.listar(actual) }
                .onSuccess { if (sesion.token.value == actual) _state.value = _state.value.copy(equipos = it, cargando = false) }
                .onFailure { if (sesion.token.value == actual) _state.value = _state.value.copy(cargando = false, error = "No se pudieron cargar los equipos. Revisa la conexión.") }
        }
    }

    fun guardar(id: Long?, nombre: String, tecnicos: List<String>, resultado: (Boolean) -> Unit = {}) {
        val actual = token ?: return resultado(false)
        viewModelScope.launch {
            _state.value = _state.value.copy(cargando = true, error = null)
            runCatching { guardarConSesionActualizada(actual, id, nombre, tecnicos) }
                .onSuccess { cargar(); resultado(true) }
                .onFailure { _state.value = _state.value.copy(cargando = false, error = explicarError(it)); resultado(false) }
        }
    }

    fun eliminar(id: Long) {
        val actual = token ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(cargando = true, error = null)
            runCatching { repository.eliminar(actual, id) }
                .onSuccess { cargar() }
                .onFailure { _state.value = _state.value.copy(cargando = false, error = explicarError(it)) }
        }
    }

    fun mostrarError(mensaje: String) {
        _state.value = _state.value.copy(error = mensaje)
    }

    private fun explicarError(error: Throwable): String {
        val http = error as? HttpException ?: return error.message?.takeIf { it.isNotBlank() }
            ?: "No se pudo completar la operación. Revisa la conexión."
        val body = runCatching { http.response()?.errorBody()?.string().orEmpty() }.getOrDefault("")
        val detalle = runCatching {
            val json = JSONObject(body)
            listOf("mensaje", "message", "detail", "error").firstNotNullOfOrNull { clave ->
                json.optString(clave).takeIf { it.isNotBlank() && it != "null" }
            }
        }.getOrNull()
        return when (http.code()) {
            403 -> detalle ?: "Acceso denegado (HTTP 403). El token recibido no tiene permiso de planificador."
            409 -> detalle ?: "No se puede modificar el equipo porque uno de sus técnicos ya está asignado en otro equipo o tiene órdenes abiertas."
            else -> detalle ?: "El servidor rechazó la operación (HTTP ${http.code()})."
        }
    }

    /** Ante un 403 consulta el perfil vigente. Repite el guardado una sola vez si la cuenta sigue siendo planificadora. */
    private suspend fun guardarConSesionActualizada(
        tokenActual: String,
        id: Long?,
        nombre: String,
        tecnicos: List<String>,
    ): EquipoTrabajoApiDto {
        try {
            return repository.guardar(tokenActual, id, nombre, tecnicos)
        } catch (error: HttpException) {
            if (error.code() != 403) throw error
            val perfil = repository.refrescarPerfil(tokenActual)
            val nuevoToken = perfil.token.takeIf { it.isNotBlank() } ?: throw error
            val usuario = Usuario(
                correo = perfil.email,
                nombre = perfil.nombre,
                perfil = Perfil.valueOf(perfil.rol),
                activo = perfil.activo,
                idRemoto = perfil.id,
                rut = perfil.rut,
            )
            withContext(ioDispatcher) { sesionPersistida.guardar(usuario, nuevoToken) }
            token = nuevoToken
            sesion.actualizar(usuario, nuevoToken)
            if (usuario.perfil != Perfil.PLANIFICADOR) {
                throw IllegalStateException("El servidor reconoce esta sesión como ${usuario.perfil.etiqueta}; la pantalla anterior mostraba Planificador.")
            }
            return repository.guardar(nuevoToken, id, nombre, tecnicos)
        }
    }
}
