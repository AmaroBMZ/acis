package com.proyecto.acis.ui.screens.ordenes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.proyecto.acis.ui.ClimaViewModel

@Composable
internal fun PronosticoPlanificacionCard(
    viewModel: ClimaViewModel,
    ubicacionLocal: String,
    fecha: String,
    hora: String,
) {
    val state by viewModel.estadoPronostico.collectAsState()
    val fechaProgramada = "$fecha $hora".trim()
    LaunchedEffect(ubicacionLocal, fecha, hora) {
        viewModel.cargarPronostico(ubicacionLocal, fechaProgramada)
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Pronóstico para la programación", style = MaterialTheme.typography.titleMedium)
            when {
                ubicacionLocal.isBlank() || fecha.isBlank() || hora.isBlank() ->
                    Text("Completa la comuna/localidad y la fecha y hora para consultar Open-Meteo.")
                state.cargando -> Text("Consultando pronóstico para $ubicacionLocal…")
                state.pronostico != null -> {
                    val pronostico = state.pronostico!!
                    Text("${pronostico.localidad} · ${pronostico.fecha}")
                    Text("Probabilidad máxima de lluvia: ${pronostico.probabilidadLluviaMaxima?.let { "$it%" } ?: "sin dato"}")
                    Text("Viento máximo: ${pronostico.vientoMaximoKmh?.let { "${it.toInt()} km/h" } ?: "sin dato"}")
                    if (pronostico.alertas.isEmpty()) {
                        Text("Sin alertas con los umbrales configurados.", color = MaterialTheme.colorScheme.primary)
                    } else {
                        pronostico.alertas.forEach { alerta ->
                            Text("⚠ $alerta · Revisa si conviene mantener la visita.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Text(
                        "Aviso referencial: lluvia ≥50% o viento ≥40 km/h. Pronóstico diario hasta 16 días.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.error != null -> {
                    Text(state.error!!, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { viewModel.cargarPronostico(ubicacionLocal, fechaProgramada) }) {
                        Text("Reintentar pronóstico")
                    }
                }
            }
        }
    }
}
