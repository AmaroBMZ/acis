package com.proyecto.acis.data
// Describe las operaciones que esperan sincronización.

/** Acción de terreno persistida para enviarla al backend cuando vuelva la conexión. */
data class OperacionPendiente(
    val id: Long,
    val codigoOt: String,
    val tipo: TipoOperacionSync,
    val payload: String,
)

data class OperacionSincronizada(
    val codigoOt: String,
    val tipo: TipoOperacionSync,
)

data class OperacionPendienteAtencion(
    val codigoOt: String,
    val tipo: TipoOperacionSync,
)

enum class TipoOperacionSync { ACEPTACION, CHECK_IN, INFORME, FOTO }
