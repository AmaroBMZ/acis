package com.proyecto.acis.ui.navigation
// Conecta la navegación con las pantallas y sus ViewModels.

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.ui.LoginScreen
import com.proyecto.acis.ui.OrdenesViewModel
import com.proyecto.acis.ui.SesionViewModel
import com.proyecto.acis.ui.screens.ordenes.*
import com.proyecto.acis.ui.components.OrdenNoDisponible

/**
 * Contenedor principal de la interfaz ACIS adaptado al diseño de referencia.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AcisApp(viewModel: OrdenesViewModel, sesionViewModel: SesionViewModel, usuariosViewModel: com.proyecto.acis.ui.UsuariosViewModel, climaViewModel: com.proyecto.acis.ui.ClimaViewModel, equiposViewModel: com.proyecto.acis.ui.EquipoTrabajoViewModel, modifier: Modifier = Modifier) {
    val usuario by sesionViewModel.usuario.collectAsState()
    val restaurandoSesion by sesionViewModel.restaurando.collectAsState()
    var confirmarSalida by androidx.compose.runtime.saveable.rememberSaveable(usuario?.correo) { androidx.compose.runtime.mutableStateOf(false) }
    // Coordina la salida sin acoplar los ViewModels entre sí. No abandona una escritura en curso.
    val salir: () -> Unit = {
        if (!viewModel.ocupado && !usuariosViewModel.ocupado && !sesionViewModel.estado.value.ocupado) confirmarSalida = true
    }
    if (usuario == null) {
        if (restaurandoSesion) {
            Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                Text("Restaurando sesión…")
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        } else LoginScreen(sesionViewModel, modifier)
    } else if (usuario?.perfil == Perfil.ADMINISTRADOR) {
        // El administrador tiene su propio inicio y no entra al navegador operativo de órdenes.
        key(usuario?.correo) { com.proyecto.acis.ui.screens.usuarios.UsuariosScreen(usuariosViewModel, sesionViewModel, salir, modifier) }
    } else {
        // Cambiar de cuenta descarta el navegador y los estados de la sesión anterior.
        key(usuario?.correo) { AplicacionAutenticada(viewModel, sesionViewModel, climaViewModel, equiposViewModel, salir, modifier) }
    }
    // Cancelar o tocar fuera conserva la sesión y sus borradores; solo confirmar los descarta.
    if (usuario != null && confirmarSalida) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmarSalida = false },
            title = { Text("¿Cerrar sesión?") },
            text = { Text("Volverás a la pantalla de inicio de sesión. Los cambios que no hayas guardado se perderán.") },
            confirmButton = {
                TextButton(onClick = {
                    if (!viewModel.ocupado && !usuariosViewModel.ocupado && !sesionViewModel.estado.value.ocupado) {
                        viewModel.limpiarBorradores()
                        usuariosViewModel.limpiarErrores()
                        confirmarSalida = false
                        sesionViewModel.cerrarSesion()
                    }
                }) { Text("Cerrar sesión") }
            },
            dismissButton = { TextButton(onClick = { confirmarSalida = false }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
// Organiza barra superior, navegación y acciones de la sesión activa.
private fun AplicacionAutenticada(viewModel: OrdenesViewModel, sesionViewModel: SesionViewModel, climaViewModel: com.proyecto.acis.ui.ClimaViewModel, equiposViewModel: com.proyecto.acis.ui.EquipoTrabajoViewModel, onSalir: () -> Unit, modifier: Modifier) {
    val navController = rememberNavController()
    // collectAsState convierte el StateFlow en estado Compose: una nueva lista actualiza la UI.
    val ordenes by viewModel.ordenes.collectAsState()
    val perfil = viewModel.perfil
    var seccion by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val rutaActual = navBackStackEntry?.destination?.route
    // Consume Atrás mientras el ViewModel procesa una operación.
    BackHandler(enabled = viewModel.ocupado) { }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("ACIS · ${perfil.etiqueta}") },
                    // La navegación permanece visible aunque el formulario se desplace.
                    navigationIcon = {
                        // En la lista principal no hay un destino anterior dentro de este navegador.
                        if (rutaActual != null && rutaActual != RutasAcis.ORDENES) {
                            IconButton(
                                onClick = { navController.popBackStack() },
                                enabled = !viewModel.ocupado,
                            ) {
                                Icon(
                                    painter = painterResource(com.proyecto.acis.R.drawable.ic_arrow_back),
                                    contentDescription = "Volver",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    },
                    actions = {
                        if (rutaActual == RutasAcis.ORDENES) {
                            TextButton(onClick = onSalir, enabled = !viewModel.ocupado) { Text("Cerrar sesión") }
                        }
                    },
                )
                viewModel.errorGeneral?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
                if (viewModel.ocupado) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        floatingActionButton = {
            // Botón flotante (+) para crear nueva OT (visible para Planificador en la lista)
            if (rutaActual == RutasAcis.ORDENES && perfil == Perfil.PLANIFICADOR && seccion != 2 && seccion != 3) {
                FloatingActionButton(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    onClick = { if (!viewModel.ocupado) {
                        viewModel.nuevoFormulario()
                        navController.navigate(RutasAcis.CREAR) { launchSingleTop = true }
                    } },
                ) {
                    Text(
                        text = "+",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        bottomBar = {
            if (rutaActual != RutasAcis.CREAR && rutaActual != RutasAcis.EDITAR) {
                val etiquetas = when (perfil) {
                    Perfil.PLANIFICADOR -> listOf("Inicio", "Órdenes", "Equipo", "Perfil")
                    Perfil.TECNICO -> listOf("Jornada", "Historial", "Equipo", "Perfil")
                    Perfil.CLIENTE -> listOf("Inicio", "Servicios", "Perfil")
                    Perfil.ADMINISTRADOR -> emptyList()
                }
                NavigationBar {
                    etiquetas.forEachIndexed { indice, etiqueta ->
                        NavigationBarItem(
                            selected = seccion == indice,
                            onClick = {
                                seccion = indice
                                // Desde el detalle, las pestañas llevan de vuelta a la raíz del perfil.
                                if (rutaActual != RutasAcis.ORDENES) {
                                    navController.navigate(RutasAcis.ORDENES) {
                                        popUpTo(RutasAcis.ORDENES) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = { Text(when (indice) { 0 -> "⌂"; 1 -> "▤"; 2 -> if (perfil == Perfil.PLANIFICADOR || perfil == Perfil.TECNICO) "👥" else "●"; else -> "●" }, fontSize = 20.sp) },
                            label = { Text(etiqueta) },
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
        ) {
            // Navegador entre la lista de OTs, creación, edición y detalle
            NavHost(
                navController = navController,
                startDestination = RutasAcis.ORDENES,
                modifier = Modifier.fillMaxSize(),
                // Las pantallas cambian directamente, sin el efecto de encogimiento al volver.
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
            ) {
                // Pantalla principal adaptada con la distribución del prototipo
                composable(RutasAcis.ORDENES) {
                        val ordenesVisibles = viewModel.ordenesParaPerfil(ordenes, perfil)
                        val tieneEquipo = perfil == Perfil.PLANIFICADOR || perfil == Perfil.TECNICO
                        val seccionPerfil = if (tieneEquipo) 3 else 2
                        val ordenesSeccion = when {
                            tieneEquipo && seccion == 2 -> emptyList()
                            seccion == seccionPerfil -> emptyList()
                            perfil == Perfil.TECNICO && seccion == 1 -> ordenesVisibles.filter { it.estado == com.proyecto.acis.data.EstadoOt.CERRADA }
                            perfil == Perfil.TECNICO -> ordenesVisibles.filter { it.estado != com.proyecto.acis.data.EstadoOt.CERRADA }
                            else -> ordenesVisibles
                        }
                        if (tieneEquipo && seccion == 2) EquipoTrabajoScreen(equiposViewModel, viewModel)
                        else if (seccion == seccionPerfil) PerfilLocal(viewModel.usuario?.nombre.orEmpty(), viewModel.usuario?.correo.orEmpty(), perfil, sesionViewModel)
                        else ListaOrdenesAdaptada(
                            todasOrdenes = ordenesSeccion,
                            perfil = perfil,
                            etiquetaTecnico = viewModel::etiquetaTecnico,
                            onSeleccionar = { id -> navController.navigate(RutasAcis.detalle(id)) { launchSingleTop = true } },
                        )
                }
                // Pantalla de formulario para crear OT (CRUD - Create)
                composable(RutasAcis.CREAR) {
                    CrearOrden(
                        viewModel = viewModel,
                        climaViewModel = climaViewModel,
                        equiposViewModel = equiposViewModel,
                        onCrear = {
                            viewModel.crear { id ->
                                if (id != null) {
                                    // El formulario se cierra solo después de persistir la OT.
                                    navController.popBackStack()
                                }
                            }
                        },
                    )
                }
                // Pantalla de edición de OT (CRUD - Update)
                composable(
                    route = RutasAcis.EDITAR,
                    arguments = listOf(navArgument("ordenId") { type = NavType.StringType }),
                ) { entrada ->
                    val ordenId = entrada.arguments?.getString("ordenId")
                    val orden = ordenes.firstOrNull { it.id == ordenId }
                    if (orden != null && perfil == Perfil.PLANIFICADOR) {
                        EditarOrden(
                            orden = orden,
                            viewModel = viewModel,
                            climaViewModel = climaViewModel,
                            equiposViewModel = equiposViewModel,
                            onVolver = { navController.popBackStack() },
                        )
                    } else OrdenNoDisponible { navController.popBackStack() }
                }
                // Pantalla de detalle e intervención de la OT (CRUD - Read / Actions)
                composable(
                    route = RutasAcis.DETALLE,
                    arguments = listOf(navArgument("ordenId") { type = NavType.StringType }),
                ) { entrada ->
                    val ordenId = entrada.arguments?.getString("ordenId")
                    val orden = ordenes.firstOrNull { it.id == ordenId }
                    if (orden != null && viewModel.puedeVer(orden)) {
                        DetalleOrden(
                            orden = orden,
                            perfil = perfil,
                            viewModel = viewModel,
                            climaViewModel = climaViewModel,
                            onVolver = { navController.popBackStack() },
                            onEditar = { navController.navigate(RutasAcis.editar(orden.id)) },
                        )
                    } else OrdenNoDisponible { navController.popBackStack() }
                }
            }
        }
    }
}

// El perfil muestra la identidad y el tipo de acceso actual, sin ofrecer edición aún.
@Composable
private fun PerfilLocal(nombre: String, correo: String, perfil: Perfil, sesionViewModel: SesionViewModel) {
    var editar by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
        Text("Mi perfil", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(nombre, style = MaterialTheme.typography.titleLarge)
        Text(correo, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.AssistChip(onClick = {}, label = { Text(perfil.etiqueta) }, leadingIcon = { Text("●") })
        TextButton(onClick = { editar = true }) { Text("Editar perfil") }
    }
    if (editar) com.proyecto.acis.ui.PerfilDialog(sesionViewModel) { editar = false }
}
