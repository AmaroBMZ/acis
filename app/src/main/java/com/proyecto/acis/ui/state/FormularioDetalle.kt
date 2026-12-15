package com.proyecto.acis.ui.state
// Conserva los campos editables del detalle de una orden.

/** Borrador reactivo de los campos editables del detalle de una orden. */
data class FormularioDetalle(
    val diagnostico: String = "",
    val actividad: String = "",
    val materiales: String = "",
    val observacion: String = "",
    val respuesta: String = "",
)
