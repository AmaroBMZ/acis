package com.proyecto.acis.data
// Implementa la autenticación mediante el servicio de usuarios.

import com.proyecto.acis.data.remote.ApiClient
import com.proyecto.acis.data.remote.AuthApi
import com.proyecto.acis.data.remote.LoginRequest
import com.proyecto.acis.data.remote.RecuperarClaveRequest
import com.proyecto.acis.data.remote.RestablecerClaveRequest
import com.proyecto.acis.data.remote.ModificarPerfilRequest
import com.proyecto.acis.domain.AutenticacionRepository
import com.proyecto.acis.domain.SesionAutenticada

/** Adaptador de autenticación contra auth-users a partir del contrato de dominio. */
class AutenticacionRemotaRepository(
    private val authApi: AuthApi = ApiClient.auth,
) : AutenticacionRepository {
    // El acceso remoto no requiere precargar usuarios ni contraseñas en el dispositivo.
    override suspend fun preparar() = Unit

    override suspend fun autenticar(correo: String, clave: String): SesionAutenticada {
        val respuesta = authApi.login(
            LoginRequest(identificador = correo.trim(), clave = clave),
        )
        return SesionAutenticada(
            usuario = Usuario(
                correo = respuesta.email,
                nombre = respuesta.nombre,
                perfil = Perfil.valueOf(respuesta.rol),
            ),
            token = respuesta.token,
        )
    }

    override suspend fun solicitarRecuperacion(identificador: String) {
        authApi.solicitarRecuperacion(RecuperarClaveRequest(identificador.trim()))
    }

    override suspend fun restablecerClave(token: String, nuevaClave: String) {
        authApi.restablecerClave(RestablecerClaveRequest(token.trim(), nuevaClave))
    }

    override suspend fun actualizarPerfil(
        token: String, nombre: String, email: String, claveActual: String, nuevaClave: String,
    ): SesionAutenticada {
        val actualizado = authApi.actualizarPerfil(
            "Bearer $token",
            ModificarPerfilRequest(nombre.trim(), email.trim(), claveActual.ifBlank { null }, nuevaClave.ifBlank { null }),
        )
        return SesionAutenticada(
            usuario = Usuario(actualizado.email, actualizado.nombre, Perfil.valueOf(actualizado.rol), actualizado.activo, actualizado.id, actualizado.rut),
            token = actualizado.token,
        )
    }
}
