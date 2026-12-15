package com.proyecto.acis.ui
// Coordina el registro y los permisos de administración de cuentas.

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.domain.*
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.ui.state.UsuariosUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Coordina cuentas sin depender del ViewModel de órdenes. No conserva contraseñas como estado. */
class UsuariosViewModel(private val repository: UsuariosRepository, private val sesion: SesionActual) : ViewModel() {
    private val _uiState = MutableStateFlow(UsuariosUiState())
    val uiState = _uiState.asStateFlow()
    val usuarios = repository.usuarios

    val ocupado: Boolean get() = _uiState.value.ocupado
    val errorGeneral: String? get() = _uiState.value.error
    val errores: Map<String, String> get() = _uiState.value.erroresFormulario

    init {
        viewModelScope.launch {
            repository.usuarios.collect { lista ->
                _uiState.value = _uiState.value.copy(usuarios = lista)
            }
        }
    }

    fun refrescar() = cargarUsuarios()

    private fun cargarUsuarios() {
        val token = sesion.token.value ?: return
        ejecutar({}) {
            if (!repository.cargar(token)) {
                _uiState.value = _uiState.value.copy(error = "No se pudo cargar el listado de usuarios del servidor.")
                false
            } else true
        }
    }

    fun limpiarErrores() {
        if (!_uiState.value.ocupado) {
            _uiState.value = _uiState.value.copy(erroresFormulario = emptyMap(), error = null)
        }
    }

    fun registrar(nombre: String, correo: String, rut: String, perfil: Perfil, clave: String, confirmacion: String, onResultado: (Boolean) -> Unit) {
        if (_uiState.value.ocupado) return
        limpiarErrores()
        val nuevosErrores = ValidadorUsuario.validar(nombre, correo, clave, confirmacion, rut)
        if (nuevosErrores.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(erroresFormulario = nuevosErrores)
            onResultado(false)
            return
        }
        ejecutar(onResultado) {
            val actor = sesion.usuario.value
            val token = sesion.token.value
            if (!PermisosUsuarios.puedeGestionar(actor) || token.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(error = "Solo un administrador activo puede registrar cuentas.")
                false
            } else {
                when (repository.registrar(actor!!.correo, token, rut.trim().replace(".", "").replace(" ", "").uppercase(), nombre.trim(), ValidadorUsuario.correoNormalizado(correo), perfil, clave)) {
                    ResultadoRegistro.CREADO -> true
                    ResultadoRegistro.CORREO_DUPLICADO -> {
                        _uiState.value = _uiState.value.copy(erroresFormulario = mapOf("correo" to "Ya existe una cuenta con ese correo o RUT."))
                        false
                    }
                    ResultadoRegistro.NOMBRE_TECNICO_DUPLICADO -> {
                        _uiState.value = _uiState.value.copy(erroresFormulario = mapOf("nombre" to "Este nombre identifica a un técnico. Usa un nombre distinto."))
                        false
                    }
                    ResultadoRegistro.NO_AUTORIZADO -> {
                        _uiState.value = _uiState.value.copy(error = "No tienes permiso para registrar cuentas.")
                        false
                    }
                    ResultadoRegistro.DATOS_INVALIDOS -> {
                        _uiState.value = _uiState.value.copy(error = "Revisa los datos de la cuenta.")
                        false
                    }
                }
            }
        }
    }

    fun actualizarAcceso(correo: String, perfil: Perfil, activo: Boolean, onResultado: (Boolean) -> Unit) = ejecutar(onResultado) {
        val actor = sesion.usuario.value
        val token = sesion.token.value
        val destino = repository.usuarios.value.firstOrNull { it.correo == correo }
        val permitido = PermisosUsuarios.puedeModificar(actor, destino, perfil, activo)
        val guardado = permitido && !token.isNullOrBlank() && repository.actualizarAcceso(actor!!.correo, token, correo, perfil, activo)
        if (!guardado) {
            _uiState.value = _uiState.value.copy(error = "No se pudo modificar el acceso. Conserva tu propia cuenta de administrador activa.")
        }
        guardado
    }

    private fun ejecutar(onResultado: (Boolean) -> Unit, accion: suspend () -> Boolean) {
        if (_uiState.value.ocupado) return
        _uiState.value = _uiState.value.copy(ocupado = true, error = null)
        viewModelScope.launch {
            val resultado = try { accion() }
            catch (cancelada: CancellationException) { throw cancelada }
            catch (_: Exception) {
                _uiState.value = _uiState.value.copy(error = "No se pudo guardar. Inténtalo nuevamente."); false
            }
            finally {
                _uiState.value = _uiState.value.copy(ocupado = false)
            }
            onResultado(resultado)
        }
    }
}
