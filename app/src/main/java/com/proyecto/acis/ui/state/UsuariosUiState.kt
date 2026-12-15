package com.proyecto.acis.ui.state
// Agrupa los datos y errores visibles de la administración de cuentas.

import com.proyecto.acis.data.Perfil
import com.proyecto.acis.data.Usuario

/** Estado inmutable para la pantalla de administración de usuarios. */
data class UsuariosUiState(
    val usuarios: List<Usuario> = emptyList(),
    val ocupado: Boolean = false,
    val error: String? = null,
    val mostrandoDialogoRegistro: Boolean = false,
    val nombreNuevo: String = "",
    val correoNuevo: String = "",
    val perfilNuevo: Perfil = Perfil.PLANIFICADOR,
    val claveNuevo: String = "",
    val errorRegistro: String? = null,
    val erroresFormulario: Map<String, String> = emptyMap(),
)
