package com.proyecto.acis.ui.state
// Representa el estado visible del inicio de sesión.

import com.proyecto.acis.data.Usuario

/** Estado inmutable de la pantalla de autenticación / inicio de sesión. */
data class LoginUiState(
    val cargado: Boolean = false,
    val ocupado: Boolean = false,
    val error: String? = null,
    val usuario: Usuario? = null,
    val mensajeCuenta: String? = null,
    val perfilGuardado: Boolean = false,
)
