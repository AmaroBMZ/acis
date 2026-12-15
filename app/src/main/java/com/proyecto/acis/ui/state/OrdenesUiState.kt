package com.proyecto.acis.ui.state
// Agrupa los formularios y mensajes de la pantalla de órdenes.

import com.proyecto.acis.data.OrdenTrabajo
import com.proyecto.acis.data.Usuario
import com.proyecto.acis.domain.DatosCrearOt
import com.proyecto.acis.domain.ErroresCrearOt

/** Estado inmutable de la gestión de órdenes de trabajo. */
data class OrdenesUiState(
    val ordenes: List<OrdenTrabajo> = emptyList(),
    val usuarios: List<Usuario> = emptyList(),
    val ordenesRemotasCargadas: Boolean = false,
    val ocupado: Boolean = false,
    val errorGeneral: String? = null,
    val datosCrear: DatosCrearOt = DatosCrearOt(),
    val erroresCrear: ErroresCrearOt = ErroresCrearOt(),
    val formulariosDetalle: Map<String, FormularioDetalle> = emptyMap(),
    val mostrarErroresCrear: Boolean = false,
    val errorGuardarCrear: Boolean = false,
    val mensajeDetalle: Pair<String, String>? = null,
    val ordenInformeConErrores: String? = null,
    val ordenObservacionConError: String? = null,
    val ordenRespuestaConError: String? = null,
)
