package com.proyecto.acis.ui.state

import com.proyecto.acis.domain.ClimaActual

data class ClimaUiState(val cargando: Boolean = false, val clima: ClimaActual? = null, val error: String? = null)
