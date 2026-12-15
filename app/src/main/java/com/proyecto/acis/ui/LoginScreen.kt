package com.proyecto.acis.ui
// Presenta el acceso y las acciones de recuperación de cuenta.

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.proyecto.acis.ui.state.LoginUiState

/** Contenedor con estado que se conecta al ViewModel de autenticación. */
@Composable
fun LoginScreen(viewModel: SesionViewModel, modifier: Modifier = Modifier) {
    val estado by viewModel.estado.collectAsState()
    LoginContent(
        estado = estado,
        onIniciarSesion = { correo, clave -> viewModel.iniciarSesion(correo, clave) },
        onSolicitarRecuperacion = viewModel::solicitarRecuperacion,
        onRestablecerClave = viewModel::restablecerClave,
        onReintentar = { viewModel.cargar() },
        modifier = modifier,
    )
}

/** Componente sin estado (Stateless UI) para la pantalla de acceso. */
@Composable
fun LoginContent(
    estado: LoginUiState,
    onIniciarSesion: (String, String) -> Unit,
    onSolicitarRecuperacion: (String) -> Unit = {},
    onRestablecerClave: (String, String) -> Unit = { _, _ -> },
    onReintentar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var correo by rememberSaveable { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var mostrarRecuperacion by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "ACIS",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text("Gestión de servicios técnicos", style = MaterialTheme.typography.titleMedium)
            Text("Climatización y refrigeración", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Text("Inicia sesión", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text("Accede a las órdenes de trabajo de tu cuenta.", color = MaterialTheme.colorScheme.onSurfaceVariant)

        OutlinedTextField(
            value = correo,
            onValueChange = { correo = it },
            label = { Text("Correo") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        )
        OutlinedTextField(
            value = clave,
            onValueChange = { clave = it },
            label = { Text("Contraseña") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        )

        estado.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (estado.ocupado) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!estado.cargado) {
            OutlinedButton(
                onClick = onReintentar,
                enabled = !estado.ocupado,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reintentar carga")
            }
        }

        Button(
            onClick = { onIniciarSesion(correo, clave) },
            enabled = estado.cargado && !estado.ocupado && correo.isNotBlank() && clave.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(28.dp),
        ) {
            Text("Ingresar")
        }

        TextButton(onClick = {
            mostrarRecuperacion = true
        }, enabled = !estado.ocupado) { Text("¿Olvidaste tu contraseña?") }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cuentas de prueba", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Administrador · admin@acis.cl · Admin123!", color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Planificador · planificador@acis.cl · Planif123!", color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Técnico · tecnico@acis.cl · Tecnico123!", color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Cliente · cliente@acis.cl · Cliente123!", color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Segundo cliente · cliente2@acis.cl · Cliente2_123!", color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }

        Text(
            "Se requiere conexión con los microservicios.\nEl acceso requiere una cuenta activa.",
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }

    if (mostrarRecuperacion) {
        RecuperacionDialog(
            ocupado = estado.ocupado,
            error = estado.error,
            mensaje = estado.mensajeCuenta,
            onSolicitar = onSolicitarRecuperacion,
            onRestablecer = onRestablecerClave,
            onCerrar = {
                mostrarRecuperacion = false
            },
        )
    }
}

@Composable
private fun RecuperacionDialog(
    ocupado: Boolean,
    error: String?,
    mensaje: String?,
    onSolicitar: (String) -> Unit,
    onRestablecer: (String, String) -> Unit,
    onCerrar: () -> Unit,
) {
    var identificador by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var nuevaClave by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!ocupado) onCerrar() },
        title = { Text("Recuperar contraseña") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(identificador, { identificador = it }, label = { Text("Correo o RUT") }, singleLine = true, enabled = !ocupado)
                Button(onClick = { onSolicitar(identificador) }, enabled = !ocupado && identificador.isNotBlank()) { Text("Enviar instrucciones") }
                OutlinedTextField(token, { token = it }, label = { Text("Token recibido por correo") }, singleLine = true, enabled = !ocupado)
                OutlinedTextField(nuevaClave, { nuevaClave = it }, label = { Text("Nueva contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !ocupado)
                mensaje?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRestablecer(token, nuevaClave) }, enabled = !ocupado && token.isNotBlank() && nuevaClave.length >= 6) { Text("Restablecer") }
        },
        dismissButton = { TextButton(onClick = onCerrar, enabled = !ocupado) { Text("Cerrar") } },
    )
}
