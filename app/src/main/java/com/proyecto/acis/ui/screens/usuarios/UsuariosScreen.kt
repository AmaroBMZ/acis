package com.proyecto.acis.ui.screens.usuarios
// Presenta la administración de cuentas según el perfil.

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.ui.UsuariosViewModel
import com.proyecto.acis.ui.SesionViewModel
import com.proyecto.acis.ui.state.UsuariosUiState

/** Administración de cuentas del servidor (Stateful Screen Wrapper). */
@Composable
fun UsuariosScreen(viewModel: UsuariosViewModel, sesionViewModel: SesionViewModel, onSalir: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(viewModel) { viewModel.refrescar() }
    val state by viewModel.uiState.collectAsState()

    UsuariosContent(
        state = state,
        onSalir = onSalir,
        sesionViewModel = sesionViewModel,
        onLimpiarErrores = { viewModel.limpiarErrores() },
        onActualizarAcceso = { correo, perfil, activo, callback ->
            viewModel.actualizarAcceso(correo, perfil, activo, callback)
        },
        viewModel = viewModel,
        modifier = modifier,
    )
}

/** Componente sin estado (Stateless UI) para la administración de usuarios. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsuariosContent(
    state: UsuariosUiState,
    onSalir: () -> Unit,
    sesionViewModel: SesionViewModel,
    onLimpiarErrores: () -> Unit,
    onActualizarAcceso: (String, Perfil, Boolean, (Boolean) -> Unit) -> Unit,
    viewModel: UsuariosViewModel,
    modifier: Modifier = Modifier,
) {
    var registrar by rememberSaveable { mutableStateOf(false) }
    var seleccionado by rememberSaveable { mutableStateOf<String?>(null) }
    var rol by rememberSaveable { mutableStateOf(Perfil.CLIENTE.name) }
    var activo by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf(false) }
    var editarPerfil by rememberSaveable { mutableStateOf(false) }

    val destino = state.usuarios.firstOrNull { it.correo == seleccionado }
    BackHandler(enabled = state.ocupado) { }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Administrar cuentas") },
                actions = {
                    TextButton(onClick = { editarPerfil = true }, enabled = !state.ocupado) { Text("Mi perfil") }
                    TextButton(onClick = onSalir, enabled = !state.ocupado) { Text("Salir") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Perfil activo: Administrador", style = MaterialTheme.typography.titleMedium) }
            item { Text("Las cuentas se guardan en el servidor. Las órdenes las administra el planificador.") }
            state.error?.let { mensaje -> item { Text(mensaje, color = MaterialTheme.colorScheme.error) } }
            item {
                Button(
                    onClick = {
                        onLimpiarErrores()
                        registrar = true
                    },
                    enabled = !state.ocupado,
                ) {
                    Text("Registrar usuario")
                }
            }
            if (state.ocupado) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

            items(state.usuarios, key = { it.correo }) { cuenta ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(cuenta.nombre, style = MaterialTheme.typography.titleMedium)
                        Text(cuenta.correo)
                        if (cuenta.rut.isNotBlank()) Text("RUT: ${cuenta.rut}")
                        Text("${cuenta.perfil.etiqueta} · ${if (cuenta.activo) "Activa" else "Desactivada"}")
                        OutlinedButton(
                            onClick = {
                                seleccionado = cuenta.correo
                                rol = cuenta.perfil.name
                                activo = cuenta.activo
                                error = false
                                onLimpiarErrores()
                            },
                            enabled = !state.ocupado,
                        ) { Text("Modificar acceso") }
                    }
                }
            }
        }
    }

    if (destino != null) {
        AlertDialog(
            onDismissRequest = { if (!state.ocupado) seleccionado = null },
            title = { Text("Modificar acceso") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(destino.correo)
                    Text("Rol de la cuenta")
                    Perfil.entries.forEach { perfil ->
                        FilterChip(
                            selected = rol == perfil.name,
                            onClick = { rol = perfil.name },
                            enabled = !state.ocupado,
                            label = { Text(perfil.etiqueta) },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Cuenta activa")
                        Switch(checked = activo, onCheckedChange = { activo = it }, enabled = !state.ocupado)
                    }
                    Text("Los cambios de rol o activación se aplican al siguiente inicio de sesión de esa cuenta.")
                    if (error) Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.ocupado,
                    onClick = {
                        error = false
                        onActualizarAcceso(destino.correo, Perfil.valueOf(rol), activo) { guardado ->
                            if (guardado) seleccionado = null else error = true
                        }
                    },
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { seleccionado = null }, enabled = !state.ocupado) { Text("Cancelar") }
            },
        )
    }

    if (registrar) RegistroUsuarioDialog(viewModel, onCerrar = { registrar = false })
    if (editarPerfil) com.proyecto.acis.ui.PerfilDialog(sesionViewModel) { editarPerfil = false }
}
