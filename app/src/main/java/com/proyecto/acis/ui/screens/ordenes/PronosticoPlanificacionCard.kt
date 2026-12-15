package com.proyecto.acis.ui.screens.ordenes
// Resume el pronóstico y sus alertas durante la planificación.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Pronóstico para la programación",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                when {
                    ubicacionLocal.isBlank() || fecha.isBlank() || hora.isBlank() ->
                        Text(
                            "Completa la localidad y la fecha y hora para consultar Open-Meteo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    state.pronostico != null -> {
                        val pronostico = state.pronostico!!
                        Text(
                            "${pronostico.localidad} · ${pronostico.fecha}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.cargando -> Text(
                        "Consultando el pronóstico para $ubicacionLocal…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when {
                ubicacionLocal.isBlank() || fecha.isBlank() || hora.isBlank() -> Unit
                state.cargando -> Text(
                    "Conectando con Open-Meteo…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                state.pronostico != null -> {
                    val pronostico = state.pronostico!!
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            icono = "☂",
                            etiqueta = "Prob. de lluvia",
                            valor = pronostico.probabilidadLluviaMaxima?.let { "$it%" } ?: "Sin dato",
                            container = MaterialTheme.colorScheme.primaryContainer,
                            contenido = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            icono = "≋",
                            etiqueta = "Viento máximo",
                            valor = pronostico.vientoMaximoKmh?.let { "${it.toInt()} km/h" } ?: "Sin dato",
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            contenido = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }

                    if (pronostico.alertas.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                "✓  Sin alertas con los umbrales configurados",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            pronostico.alertas.forEach { alerta ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("!", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                                        Text(
                                            "$alerta · Revisa si conviene mantener la visita.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        "Pronóstico diario referencial · disponible hasta 16 días.",
                        style = MaterialTheme.typography.labelSmall,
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

@Composable
private fun MetricCard(
    modifier: Modifier,
    icono: String,
    etiqueta: String,
    valor: String,
    container: androidx.compose.ui.graphics.Color,
    contenido: androidx.compose.ui.graphics.Color,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = container,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)) {
                    Box(
                        modifier = Modifier.size(28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = icono,
                            color = contenido,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Text(
                    text = etiqueta,
                    style = MaterialTheme.typography.labelMedium,
                    color = contenido,
                )
            }
            Text(
                text = valor,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = contenido,
            )
        }
    }
}
