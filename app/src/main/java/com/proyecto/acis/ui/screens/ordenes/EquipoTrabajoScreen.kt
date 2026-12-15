package com.proyecto.acis.ui.screens.ordenes
// Presenta los equipos y sus integrantes según el perfil.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.data.EstadoOt
import com.proyecto.acis.data.Usuario
import com.proyecto.acis.data.remote.EquipoTrabajoApiDto
import com.proyecto.acis.ui.EquipoTrabajoViewModel
import com.proyecto.acis.ui.OrdenesViewModel

@Composable
internal fun EquipoTrabajoScreen(equiposViewModel: EquipoTrabajoViewModel, ordenesViewModel: OrdenesViewModel) {
    val state by equiposViewModel.state.collectAsState()
    val ordenesState by ordenesViewModel.uiState.collectAsState()
    val perfil = ordenesViewModel.perfil
    val tecnicos = ordenesViewModel.tecnicosActivos
    LaunchedEffect(perfil) {
        if (perfil == Perfil.PLANIFICADOR) ordenesViewModel.refrescarDirectorioTecnicos()
    }
    var editando by remember { mutableStateOf<EquipoTrabajoApiDto?>(null) }
    var mostrarFormulario by remember { mutableStateOf(false) }
    var eliminar by remember { mutableStateOf<EquipoTrabajoApiDto?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Equipo de trabajo", style = MaterialTheme.typography.headlineSmall) }
        if (perfil == Perfil.PLANIFICADOR) item {
            Button(onClick = { editando = null; mostrarFormulario = true }, modifier = Modifier.fillMaxWidth()) { Text("Crear equipo") }
        }
        state.error?.let { mensaje -> item { Text(mensaje, color = MaterialTheme.colorScheme.error) } }
        if (state.cargando) item { Text("Actualizando equipos…") }
        if (state.equipos.isEmpty() && !state.cargando) item {
            Text(if (perfil == Perfil.TECNICO) "Todavía no perteneces a un equipo." else "Aún no hay equipos de trabajo.")
        }
        items(state.equipos, key = { it.id }) { equipo ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(equipo.nombre, style = MaterialTheme.typography.titleLarge)
                    Text("Integrantes", style = MaterialTheme.typography.labelLarge)
                    equipo.tecnicoCorreos.forEach { correo ->
                        val nombre = tecnicos.firstOrNull { it.correo.equals(correo, true) }?.nombre
                        Text(if (nombre.isNullOrBlank()) correo else "$nombre · $correo")
                    }
                    if (perfil == Perfil.PLANIFICADOR) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editando = equipo; mostrarFormulario = true }) { Text("Modificar") }
                        TextButton(onClick = { eliminar = equipo }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    if (mostrarFormulario) {
        EquipoDialog(
            inicial = editando,
            tecnicos = tecnicos,
            equipos = state.equipos,
            error = state.error,
            onGuardar = { nombre, correos ->
                val equipo = editando
                val quitaraIntegrantes = equipo != null &&
                    !correos.toSet().containsAll(equipo.tecnicoCorreos.toSet())
                val ordenesAbiertas = equipo?.let { actual ->
                    ordenesState.ordenes.filter {
                        it.equipoTrabajoId == actual.id && it.estado != EstadoOt.CERRADA
                    }
                }.orEmpty()
                if (quitaraIntegrantes && ordenesAbiertas.isNotEmpty()) {
                    val codigos = ordenesAbiertas.joinToString(", ") { it.id }
                    equiposViewModel.mostrarError(
                        "No puedes quitar integrantes todavía. Primero termina y cierra las órdenes abiertas: $codigos."
                    )
                } else {
                    equiposViewModel.guardar(editando?.id, nombre, correos) {
                        if (it) mostrarFormulario = false
                    }
                }
            },
            onDismiss = { mostrarFormulario = false },
        )
    }
    eliminar?.let { equipo ->
        AlertDialog(
            onDismissRequest = { eliminar = null },
            title = { Text("Eliminar ${equipo.nombre}?") },
            text = { Text("Solo se podrá eliminar si no tiene órdenes abiertas asignadas.") },
            confirmButton = { TextButton(onClick = { equiposViewModel.eliminar(equipo.id); eliminar = null }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { eliminar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun EquipoDialog(
    inicial: EquipoTrabajoApiDto?,
    tecnicos: List<Usuario>,
    equipos: List<EquipoTrabajoApiDto>,
    error: String?,
    onGuardar: (String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var nombre by remember(inicial?.id) { mutableStateOf(inicial?.nombre.orEmpty()) }
    val seleccionados = remember(inicial?.id) { mutableStateListOf<String>().apply { addAll(inicial?.tecnicoCorreos.orEmpty()) } }
    val ocupados = equipos.filter { it.id != inicial?.id }.flatMap { it.tecnicoCorreos }.toSet()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (inicial == null) "Nuevo equipo" else "Modificar equipo") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                error?.let { mensaje ->
                    item { Text(mensaje, color = MaterialTheme.colorScheme.error) }
                }
                item { OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre del equipo") }, singleLine = true) }
                item { Text("Selecciona técnicos disponibles", modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall) }
                items(tecnicos, key = { it.correo }) { tecnico ->
                    val disponible = tecnico.correo in seleccionados || tecnico.correo !in ocupados
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${tecnico.nombre}\n${tecnico.correo}", modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                        Checkbox(checked = tecnico.correo in seleccionados, enabled = disponible, onCheckedChange = { marcado ->
                            if (marcado) seleccionados.add(tecnico.correo) else seleccionados.remove(tecnico.correo)
                        })
                    }
                    if (!disponible) Text("Ya pertenece a otro equipo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onGuardar(nombre.trim(), seleccionados.toList()) }, enabled = nombre.isNotBlank() && seleccionados.isNotEmpty()) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
