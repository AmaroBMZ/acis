package com.proyecto.acis.session
// Expone la identidad y el token de la sesión activa.

import com.proyecto.acis.data.Usuario
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Una única identidad en memoria, compartida por acceso y permisos de las órdenes. */
class SesionActual {
    private val _usuario = MutableStateFlow<Usuario?>(null)
    val usuario = _usuario.asStateFlow()
    private val _token = MutableStateFlow<String?>(null)
    val token = _token.asStateFlow()

    @Synchronized
    internal fun instantanea(): Pair<Usuario?, String?> = _usuario.value to _token.value

    // Solo la coordinación de sesión cambia la identidad; los consumidores observan el flujo.
    @Synchronized
    internal fun actualizar(usuario: Usuario?, token: String? = null) {
        _usuario.value = usuario
        _token.value = token
    }
}
