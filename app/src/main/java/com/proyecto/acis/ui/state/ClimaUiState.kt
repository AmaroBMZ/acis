package com.proyecto.acis.ui.state
// Representa la carga, los datos y los errores del clima.

import com.proyecto.acis.domain.ClimaActual
import com.proyecto.acis.domain.PronosticoClima

data class ClimaUiState(val cargando: Boolean = false, val clima: ClimaActual? = null, val error: String? = null)

data class PronosticoUiState(
    val cargando: Boolean = false,
    val pronostico: PronosticoClima? = null,
    val error: String? = null,
)
