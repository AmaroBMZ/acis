package com.proyecto.acis.data
// Comunica la administración de equipos con el gateway.

import com.proyecto.acis.data.remote.ApiClient
import com.proyecto.acis.data.remote.AuthApi
import com.proyecto.acis.data.remote.EquiposTrabajoApi
import com.proyecto.acis.data.remote.EquipoTrabajoApiDto
import com.proyecto.acis.data.remote.EquipoTrabajoRequestApi
import com.proyecto.acis.data.remote.PerfilApiDto

class EquipoTrabajoRemotoRepository(
    private val api: EquiposTrabajoApi = ApiClient.equipos,
    private val auth: AuthApi = ApiClient.auth,
) {
    suspend fun listar(token: String) = api.listar(bearer(token))
    suspend fun refrescarPerfil(token: String): PerfilApiDto = auth.perfil(bearer(token))
    suspend fun guardar(token: String, id: Long?, nombre: String, tecnicos: List<String>): EquipoTrabajoApiDto {
        val request = EquipoTrabajoRequestApi(nombre.trim(), tecnicos)
        return if (id == null) api.crear(bearer(token), request) else api.actualizar(bearer(token), id, request)
    }
    suspend fun eliminar(token: String, id: Long) = api.eliminar(bearer(token), id)
    private fun bearer(token: String) = "Bearer $token"
}
