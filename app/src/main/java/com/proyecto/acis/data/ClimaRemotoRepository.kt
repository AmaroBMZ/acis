package com.proyecto.acis.data

import com.proyecto.acis.data.remote.OpenMeteoApi
import com.proyecto.acis.data.remote.OpenMeteoClient
import com.proyecto.acis.domain.ClimaActual
import com.proyecto.acis.domain.ClimaRepository

class ClimaRemotoRepository(private val api: OpenMeteoApi = OpenMeteoClient.api) : ClimaRepository {
    override suspend fun consultar(latitud: Double, longitud: Double): ClimaActual {
        val actual = api.actual(latitud, longitud).current
        return ClimaActual(actual.time, actual.temperature_2m, actual.relative_humidity_2m, actual.weather_code)
    }
}
