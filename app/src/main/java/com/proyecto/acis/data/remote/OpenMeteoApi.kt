package com.proyecto.acis.data.remote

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

interface OpenMeteoApi {
    @GET("v1/forecast")
    suspend fun actual(
        @Query("latitude") latitud: Double,
        @Query("longitude") longitud: Double,
        @Query("current") variables: String = "temperature_2m,relative_humidity_2m,weather_code",
        @Query("timezone") zonaHoraria: String = "auto",
    ): OpenMeteoResponseDto
}

object OpenMeteoClient {
    val api: OpenMeteoApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenMeteoApi::class.java)
    }
}
