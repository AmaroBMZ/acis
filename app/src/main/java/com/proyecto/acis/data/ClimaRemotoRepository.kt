package com.proyecto.acis.data

import com.proyecto.acis.data.remote.OpenMeteoApi
import com.proyecto.acis.data.remote.OpenMeteoClient
import com.proyecto.acis.data.remote.OpenMeteoGeocodingApi
import com.proyecto.acis.domain.ClimaActual
import com.proyecto.acis.domain.ClimaRepository
import com.proyecto.acis.domain.PronosticoClima
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/** Obtiene las condiciones actuales por coordenadas y el pronóstico de una orden por comuna y día programado. */
class ClimaRemotoRepository(
    private val api: OpenMeteoApi = OpenMeteoClient.api,
    private val geocoding: OpenMeteoGeocodingApi = OpenMeteoClient.geocodingApi,
) : ClimaRepository {
    override suspend fun consultar(latitud: Double, longitud: Double): ClimaActual {
        val actual = api.actual(latitud, longitud).current
        return ClimaActual(actual.time, actual.temperature_2m, actual.relative_humidity_2m, actual.weather_code)
    }

    override suspend fun consultarPronostico(ubicacionLocal: String, fechaProgramada: String): PronosticoClima {
        require(ubicacionLocal.isNotBlank()) { "Ingresa una comuna o localidad para consultar el pronóstico." }
        val localidad = geocoding.buscarLocalidad(ubicacionLocal.trim()).results
            ?.firstOrNull() ?: throw IllegalArgumentException("No encontramos esa comuna. Revisa el nombre e inténtalo otra vez.")
        // El pronóstico es diario. La hora se conserva en la OT para la planificación, pero queda fuera de esta consulta.
        val fechaLocal = fechaProgramada.substringBefore(' ')
        val entrada = SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).apply { isLenient = false }
        val posicion = ParsePosition(0)
        val fecha = entrada.parse(fechaLocal, posicion)?.takeIf { posicion.index == fechaLocal.length }
            ?: throw IllegalArgumentException("Selecciona la fecha programada para consultar el pronóstico.")
        val fechaApi = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(fecha)
        val diario = api.pronosticoDiario(localidad.latitude, localidad.longitude).daily
        val indice = diario.time.indexOf(fechaApi)
        if (indice < 0) throw IllegalArgumentException("No hay pronóstico disponible para esa fecha (máximo 16 días).")
        val nombreLocalidad = listOfNotNull(localidad.name, localidad.admin1, localidad.country)
            .distinct().joinToString(", ")
        return PronosticoClima(
            localidad = nombreLocalidad,
            fecha = fechaLocal,
            probabilidadLluviaMaxima = diario.precipitation_probability_max?.getOrNull(indice),
            vientoMaximoKmh = diario.wind_speed_10m_max?.getOrNull(indice),
        )
    }
}
