package com.proyecto.acis.data.remote
// Declara las consultas Retrofit al servicio meteorológico público.

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

data class ClimaActualDto(
    val time: String,
    val temperature_2m: Double,
    val relative_humidity_2m: Int,
    val weather_code: Int,
)
data class OpenMeteoResponseDto(val current: ClimaActualDto)
data class OpenMeteoGeocodingResponseDto(val results: List<OpenMeteoLocalidadDto>? = null)
data class OpenMeteoLocalidadDto(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val admin1: String? = null,
    val country: String? = null,
)
data class OpenMeteoPronosticoResponseDto(val daily: OpenMeteoPronosticoDiarioDto)
data class OpenMeteoPronosticoDiarioDto(
    val time: List<String>,
    val precipitation_probability_max: List<Int?>? = null,
    val wind_speed_10m_max: List<Double?>? = null,
)

interface OpenMeteoApi {
    @GET("v1/forecast")
    suspend fun actual(
        @Query("latitude") latitud: Double,
        @Query("longitude") longitud: Double,
        @Query("current") variables: String = "temperature_2m,relative_humidity_2m,weather_code",
        @Query("timezone") zonaHoraria: String = "auto",
    ): OpenMeteoResponseDto

    @GET("v1/forecast")
    suspend fun pronosticoDiario(
        @Query("latitude") latitud: Double,
        @Query("longitude") longitud: Double,
        @Query("daily") variables: String = "precipitation_probability_max,wind_speed_10m_max",
        @Query("forecast_days") dias: Int = 16,
        @Query("wind_speed_unit") unidadViento: String = "kmh",
        @Query("timezone") zonaHoraria: String = "auto",
    ): OpenMeteoPronosticoResponseDto
}

interface OpenMeteoGeocodingApi {
    @GET("v1/search")
    suspend fun buscarLocalidad(
        @Query("name") nombre: String,
        @Query("count") cantidad: Int = 5,
        @Query("language") idioma: String = "es",
        @Query("countryCode") codigoPais: String = "CL",
    ): OpenMeteoGeocodingResponseDto
}

object OpenMeteoClient {
    val api: OpenMeteoApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenMeteoApi::class.java)
    }

    val geocodingApi: OpenMeteoGeocodingApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://geocoding-api.open-meteo.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenMeteoGeocodingApi::class.java)
    }
}
