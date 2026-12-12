package com.proyecto.acis.domain

data class ClimaActual(val hora: String, val temperaturaCelsius: Double, val humedadRelativa: Int, val codigoWmo: Int)

interface ClimaRepository {
    suspend fun consultar(latitud: Double, longitud: Double): ClimaActual
}
