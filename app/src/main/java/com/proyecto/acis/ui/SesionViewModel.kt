package com.proyecto.acis.ui
// Gestiona el acceso, la recuperación de clave y la edición del perfil.

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.acis.data.Usuario
import com.proyecto.acis.BuildConfig
import com.proyecto.acis.domain.AutenticacionRepository
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.session.SesionPersistidaStore
import com.proyecto.acis.ui.state.LoginUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import retrofit2.HttpException

class SesionViewModel(
    private val repository: AutenticacionRepository,
    private val sesion: SesionActual,
    private val sesionPersistida: SesionPersistidaStore? = null,
) : ViewModel() {
    private val _estado = MutableStateFlow(LoginUiState())
    val estado = _estado.asStateFlow()
    val usuario = sesion.usuario
    private val _restaurando = MutableStateFlow(sesionPersistida != null)
    val restaurando = _restaurando.asStateFlow()

    init {
        viewModelScope.launch {
            sesion.usuario.collect { cuenta ->
                _estado.value = _estado.value.copy(usuario = cuenta)
            }
        }
        restaurarSesion()
        cargar()
    }

    private fun restaurarSesion() {
        val store = sesionPersistida ?: return
        viewModelScope.launch {
            try {
                val guardada = withContext(Dispatchers.IO) { store.cargar() }
                if (guardada != null) sesion.actualizar(guardada.usuario, guardada.token)
            } finally {
                _restaurando.value = false
            }
        }
    }

    fun cargar() = ejecutar {
        repository.preparar()
        _estado.value = _estado.value.copy(cargado = true)
    }

    fun iniciarSesion(correo: String, clave: String) = ejecutar {
        if (!_estado.value.cargado) {
            _estado.value = _estado.value.copy(error = "Primero carga los datos.")
        } else {
            val resultado = repository.autenticar(correo.trim(), clave)
            val cuenta = resultado?.usuario
            if (cuenta == null || !cuenta.activo) {
                _estado.value = _estado.value.copy(error = "Correo o contraseña incorrectos.")
            } else {
                resultado.token?.takeIf { it.isNotBlank() }?.let { token ->
                    guardarSesion(cuenta, token)
                }
                sesion.actualizar(cuenta, resultado.token)
            }
        }
    }

    fun cerrarSesion() {
        if (_estado.value.ocupado) return
        sesion.actualizar(null)
        sesionPersistida?.let { store -> viewModelScope.launch(Dispatchers.IO) { store.borrar() } }
        _estado.value = _estado.value.copy(error = null)
    }

    fun solicitarRecuperacion(identificador: String) = ejecutar {
        if (identificador.isBlank()) {
            _estado.value = _estado.value.copy(error = "Ingresa tu correo o RUT.")
            return@ejecutar
        }
        repository.solicitarRecuperacion(identificador.trim())
        _estado.value = _estado.value.copy(mensajeCuenta = "Si la cuenta existe, enviaremos instrucciones a su correo. Revisa también el correo de prueba en Mailpit.")
    }

    fun restablecerClave(token: String, nuevaClave: String) = ejecutar {
        if (token.isBlank() || nuevaClave.length < 6) {
            _estado.value = _estado.value.copy(error = "Ingresa el token y una contraseña de al menos 6 caracteres.")
            return@ejecutar
        }
        repository.restablecerClave(token.trim(), nuevaClave)
        _estado.value = _estado.value.copy(mensajeCuenta = "Contraseña restablecida. Ya puedes iniciar sesión.")
    }

    fun actualizarPerfil(nombre: String, email: String, claveActual: String, nuevaClave: String) = ejecutar {
        _estado.value = _estado.value.copy(perfilGuardado = false, mensajeCuenta = null)
        val token = sesion.token.value
        if (token.isNullOrBlank() || nombre.isBlank() || email.isBlank()) {
            _estado.value = _estado.value.copy(error = "Nombre y correo son obligatorios.", perfilGuardado = false)
            return@ejecutar
        }
        val actualizado = repository.actualizarPerfil(token, nombre, email, claveActual, nuevaClave)
        if (actualizado == null || actualizado.token.isNullOrBlank()) {
            _estado.value = _estado.value.copy(error = "No se pudo actualizar el perfil.", perfilGuardado = false)
            return@ejecutar
        }
        guardarSesion(actualizado.usuario, actualizado.token)
        sesion.actualizar(actualizado.usuario, actualizado.token)
        _estado.value = _estado.value.copy(perfilGuardado = true, error = null)
    }

    private suspend fun guardarSesion(usuario: Usuario, token: String) {
        val store = sesionPersistida ?: return
        try {
            withContext(Dispatchers.IO) { store.guardar(usuario, token) }
        } catch (_: Exception) {
            // La sesión en línea sigue siendo válida aunque el dispositivo no permita persistirla.
            _estado.value = _estado.value.copy(mensajeCuenta = "Sesión iniciada. No se pudo guardar para uso sin conexión en este dispositivo.")
        }
    }

    private fun ejecutar(accion: suspend () -> Unit) {
        if (_estado.value.ocupado) return
        _estado.value = _estado.value.copy(ocupado = true, error = null)
        viewModelScope.launch {
            try {
                accion()
            } catch (cancelada: CancellationException) {
                throw cancelada
            } catch (error: HttpException) {
                val mensaje = when (error.code()) {
                    401 -> "Correo o contraseña incorrectos."
                    404 -> "El gateway no encuentra la ruta solicitada (HTTP 404)."
                    502, 503, 504 -> "El backend no está disponible (HTTP ${error.code()})."
                    else -> if (BuildConfig.DEBUG) "El servidor respondió HTTP ${error.code()}."
                    else "No se pudo completar la operación. Inténtalo nuevamente."
                }
                _estado.value = _estado.value.copy(error = mensaje, mensajeCuenta = null, perfilGuardado = false)
            } catch (error: IOException) {
                val mensaje = if (BuildConfig.DEBUG) {
                    "No se pudo conectar al servidor (red: ${error.javaClass.simpleName}). Revisa la URL y el port forwarding."
                } else {
                    "No se pudo conectar con el servidor. Inténtalo nuevamente."
                }
                _estado.value = _estado.value.copy(error = mensaje, mensajeCuenta = null, perfilGuardado = false)
            } catch (error: Exception) {
                val mensaje = if (BuildConfig.DEBUG) {
                    "Respuesta no compatible (${error.javaClass.simpleName}). Revisa la respuesta del backend."
                } else {
                    "No se pudo completar la operación. Inténtalo nuevamente."
                }
                _estado.value = _estado.value.copy(error = mensaje, mensajeCuenta = null, perfilGuardado = false)
            } finally {
                _estado.value = _estado.value.copy(ocupado = false)
            }
        }
    }
}
