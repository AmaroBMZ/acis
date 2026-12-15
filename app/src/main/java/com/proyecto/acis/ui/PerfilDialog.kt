package com.proyecto.acis.ui
// Presenta la edición del perfil y su validación visual.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun PerfilDialog(viewModel: SesionViewModel, onCerrar: () -> Unit) {
    val state by viewModel.estado.collectAsState()
    val usuario = state.usuario ?: return
    var nombre by rememberSaveable(usuario.correo) { mutableStateOf(usuario.nombre) }
    var email by rememberSaveable(usuario.correo) { mutableStateOf(usuario.correo) }
    var claveActual by rememberSaveable(usuario.correo) { mutableStateOf("") }
    var nuevaClave by rememberSaveable(usuario.correo) { mutableStateOf("") }

    LaunchedEffect(state.perfilGuardado) { if (state.perfilGuardado) onCerrar() }
    AlertDialog(
        onDismissRequest = { if (!state.ocupado) onCerrar() },
        title = { Text("Mi perfil") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true, enabled = !state.ocupado)
                OutlinedTextField(email, { email = it }, label = { Text("Correo") }, singleLine = true, enabled = !state.ocupado)
                Text("Deja las claves vacías si no quieres cambiarla.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(claveActual, { claveActual = it }, label = { Text("Contraseña actual") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !state.ocupado)
                OutlinedTextField(nuevaClave, { nuevaClave = it }, label = { Text("Nueva contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !state.ocupado)
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !state.ocupado && nombre.isNotBlank() && email.isNotBlank() && (nuevaClave.isBlank() || (claveActual.isNotBlank() && nuevaClave.length >= 6)),
                onClick = { viewModel.actualizarPerfil(nombre, email, claveActual, nuevaClave) },
            ) { Text(if (state.ocupado) "Guardando…" else "Guardar") }
        },
        dismissButton = { TextButton(onClick = onCerrar, enabled = !state.ocupado) { Text("Cancelar") } },
    )
}
