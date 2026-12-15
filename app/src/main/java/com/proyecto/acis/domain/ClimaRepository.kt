package com.proyecto.acis.domain
// Define la consulta del clima y las alertas del pronóstico.

data class ClimaActual(val hora: String, val temperaturaCelsius: Double, val humedadRelativa: Int, val codigoWmo: Int)

data class PronosticoClima(
    val localidad: String,
    val fecha: String,
    val probabilidadLluviaMaxima: Int?,
    val vientoMaximoKmh: Double?,
) {
    val alertas: List<String> get() = buildList {
        if ((probabilidadLluviaMaxima ?: 0) >= UMBRAL_LLUVIA_PORCENTAJE) {
            add("Probabilidad de lluvia alta: ${probabilidadLluviaMaxima}%")
        }
        if ((vientoMaximoKmh ?: 0.0) >= UMBRAL_VIENTO_KMH) {
            add("Viento fuerte previsto: ${vientoMaximoKmh?.toInt()} km/h")
        }
    }

    companion object {
        const val UMBRAL_LLUVIA_PORCENTAJE = 50
        const val UMBRAL_VIENTO_KMH = 40
    }
}

interface ClimaRepository {
    suspend fun consultar(latitud: Double, longitud: Double): ClimaActual
    suspend fun consultarPronostico(ubicacionLocal: String, fechaProgramada: String): PronosticoClima
}
