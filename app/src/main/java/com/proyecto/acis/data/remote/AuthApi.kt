package com.proyecto.acis.data.remote
// Declara los endpoints Retrofit de autenticación y cuentas.


import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

data class LoginRequest(
    val identificador: String,
    val clave: String,
)

data class LoginResponse(
    val token: String,
    val email: String,
    val nombre: String,
    val rol: String,
)

data class UsuarioApiDto(
    val id: Long,
    val rut: String,
    val nombre: String,
    val email: String,
    val rol: String,
    val activo: Boolean,
)

data class RegistroUsuarioRequest(
    val rut: String,
    val nombre: String,
    val email: String,
    val clave: String,
    val rol: String,
)

data class ActualizarUsuarioRequest(
    val rut: String,
    val nombre: String,
    val email: String,
    val rol: String,
    val activo: Boolean,
)

data class RecuperarClaveRequest(val identificador: String)
data class RestablecerClaveRequest(val token: String, val nuevaClave: String)
data class ModificarPerfilRequest(
    val nombre: String,
    val email: String,
    val claveActual: String? = null,
    val nuevaClave: String? = null,
)
data class PerfilApiDto(
    val id: Long,
    val rut: String,
    val nombre: String,
    val email: String,
    val rol: String,
    val activo: Boolean,
    val token: String,
)
data class MensajeApiDto(val status: Int, val mensaje: String)

interface AuthApi {
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    @POST("api/auth/recuperar-clave")
    suspend fun solicitarRecuperacion(@Body request: RecuperarClaveRequest): MensajeApiDto

    @POST("api/auth/restablecer-clave")
    suspend fun restablecerClave(@Body request: RestablecerClaveRequest): MensajeApiDto

    @GET("api/usuarios/perfil")
    suspend fun perfil(@Header("Authorization") authorization: String): PerfilApiDto

    @PUT("api/usuarios/perfil")
    suspend fun actualizarPerfil(
        @Header("Authorization") authorization: String,
        @Body request: ModificarPerfilRequest,
    ): PerfilApiDto

    @POST("api/auth/register")
    suspend fun registrar(
        @Header("Authorization") authorization: String,
        @Body request: RegistroUsuarioRequest,
    ): UsuarioApiDto

    @GET("api/usuarios")
    suspend fun usuarios(@Header("Authorization") authorization: String): List<UsuarioApiDto>

    @PUT("api/usuarios/{id}")
    suspend fun actualizarUsuario(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body request: ActualizarUsuarioRequest,
    ): UsuarioApiDto
}
