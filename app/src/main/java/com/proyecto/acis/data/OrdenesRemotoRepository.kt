package com.proyecto.acis.data
// Envía órdenes, intervenciones y evidencias al backend.

import com.proyecto.acis.data.remote.ApiClient
import com.proyecto.acis.data.remote.CheckInApiRequest
import com.proyecto.acis.data.remote.EstadoOrdenRequest
import com.proyecto.acis.data.remote.InformeApiRequest
import com.proyecto.acis.data.remote.IntervencionesApi
import com.proyecto.acis.data.remote.OrdenApiDto
import com.proyecto.acis.data.remote.OrdenRequestApi
import com.proyecto.acis.data.remote.OrdenesApi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File

/** Acceso REST a ot-gestion; SQLite queda como caché local para la interfaz y el modo sin conexión. */
class OrdenesRemotoRepository(
    private val api: OrdenesApi = ApiClient.ordenes,
    private val intervencionesApi: IntervencionesApi = ApiClient.intervenciones,
) {
    suspend fun listar(token: String): List<OrdenApiDto> = api.listar(bearer(token))

    suspend fun buscar(token: String, codigoOt: String): OrdenApiDto =
        api.buscar(bearer(token), codigoOt)

    suspend fun crear(
        token: String,
        clienteCorreo: String,
        local: String,
        equipo: String,
        descripcion: String,
        fechaProgramada: String,
        ubicacionLocal: String,
        tipo: TipoOt,
        prioridad: PrioridadOt,
        tecnicoCorreo: String? = null,
        equipoTrabajoId: Long? = null,
    ): OrdenApiDto = api.crear(
        bearer(token),
        OrdenRequestApi(clienteCorreo, local, equipo, descripcion, fechaProgramada, ubicacionLocal,
            tipo.name, prioridad.name, tecnicoCorreo, equipoTrabajoId),
    )

    suspend fun actualizar(token: String, orden: OrdenTrabajo, tecnicoCorreo: String?, equipoTrabajoId: Long? = null): OrdenApiDto =
        api.actualizar(
            bearer(token),
            orden.id,
            OrdenRequestApi(
                clienteCorreo = orden.clienteCorreo,
                local = orden.local,
                equipo = orden.equipo,
                descripcion = orden.descripcion,
                fechaProgramada = orden.fechaProgramada,
                ubicacionLocal = orden.ubicacionLocal,
                tipo = orden.tipo.name,
                prioridad = orden.prioridad.name,
                tecnicoAsignado = tecnicoCorreo,
                equipoTrabajoId = equipoTrabajoId,
            ),
        )

    suspend fun cambiarEstado(
        token: String,
        codigoOt: String,
        estado: EstadoOt,
        observacionCliente: String? = null,
        respuestaTecnico: String? = null,
    ): OrdenApiDto = api.cambiarEstado(
        bearer(token), codigoOt,
        EstadoOrdenRequest(estado.name, observacionCliente, respuestaTecnico),
    )

    suspend fun checkIn(token: String, codigoOt: String, ubicacionCheckIn: String?) =
        intervencionesApi.checkIn(bearer(token), CheckInApiRequest(codigoOt, ubicacionCheckIn))

    suspend fun enviarInforme(token: String, codigoOt: String, diagnostico: String, actividad: String, materiales: String) =
        intervencionesApi.informe(bearer(token), InformeApiRequest(codigoOt, diagnostico, actividad, materiales))

    suspend fun subirFoto(token: String, codigoOt: String, archivo: File) {
        val parte = MultipartBody.Part.createFormData(
            "file", archivo.name, archivo.asRequestBody("image/jpeg".toMediaType()),
        )
        intervencionesApi.subirFoto(bearer(token), codigoOt, parte)
    }

    suspend fun borrar(token: String, codigoOt: String) = api.borrar(bearer(token), codigoOt)

    suspend fun checkInEnFecha(token: String, codigoOt: String, ubicacion: String?, fecha: String) =
        intervencionesApi.checkIn(bearer(token), CheckInApiRequest(codigoOt, ubicacion, fecha))

    suspend fun informeEnFecha(token: String, codigoOt: String, diagnostico: String, actividad: String, materiales: String, fecha: String) =
        intervencionesApi.informe(bearer(token), InformeApiRequest(codigoOt, diagnostico, actividad, materiales, fecha))

    private fun bearer(token: String) = "Bearer $token"
}
