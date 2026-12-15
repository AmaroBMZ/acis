package com.proyecto.acis.ui

import com.proyecto.acis.data.*
import com.proyecto.acis.domain.*
import com.proyecto.acis.ui.state.FormularioDetalle
import com.proyecto.acis.ui.state.OrdenesUiState
import kotlinx.coroutines.flow.MutableStateFlow

/** Gestiona los formularios de órdenes y sus validaciones. */
internal class FormulariosOrdenes(
    private val _uiState: MutableStateFlow<OrdenesUiState>,
    private val usuarios: () -> List<Usuario>,
    private val clientes: () -> List<Usuario>,
    private val tecnicos: () -> List<Usuario>,
) {
    private val clientesActivos get() = clientes()
    private val tecnicosActivos get() = tecnicos()
    fun formularioDetalle(orden: OrdenTrabajo): FormularioDetalle {
        val existente = _uiState.value.formulariosDetalle[orden.id]
        if (existente != null) return existente
        val inicial =
            FormularioDetalle(
                diagnostico = orden.diagnostico,
                actividad = orden.actividad,
                materiales = orden.materiales,
            )
        _uiState.value = _uiState.value.copy(
            formulariosDetalle = _uiState.value.formulariosDetalle + (orden.id to inicial),
        )
        return inicial
    }

    fun cambiarDiagnostico(id: String, valor: String) = cambiarDetalle(id) { it.copy(diagnostico = valor) }
    fun cambiarActividad(id: String, valor: String) = cambiarDetalle(id) { it.copy(actividad = valor) }
    fun cambiarMateriales(id: String, valor: String) = cambiarDetalle(id) { it.copy(materiales = valor) }
    fun cambiarObservacion(id: String, valor: String) = cambiarDetalle(id) { it.copy(observacion = valor) }
    fun cambiarRespuesta(id: String, valor: String) = cambiarDetalle(id) { it.copy(respuesta = valor) }

    private fun cambiarDetalle(id: String, cambio: (FormularioDetalle) -> FormularioDetalle) {
        val actual = _uiState.value.formulariosDetalle[id] ?: return
        _uiState.value = _uiState.value.copy(
            formulariosDetalle = _uiState.value.formulariosDetalle + (id to cambio(actual)),
        )
    }

    val erroresCrear: ErroresCrearOt
        get() = if (_uiState.value.mostrarErroresCrear) ValidadorOt.crear(
            _uiState.value.datosCrear,
            clientesActivos.map { it.correo },
            tecnicosActivos.map { it.correo },
            listOfNotNull(_uiState.value.datosCrear.equipoTrabajoId),
        ) else ErroresCrearOt()

    fun erroresInforme(id: String, diagnostico: String, actividad: String): ErroresInforme =
        if (_uiState.value.ordenInformeConErrores == id) ValidadorOt.informe(diagnostico, actividad) else ErroresInforme()

    fun errorObservacion(id: String, texto: String): String? =
        if (_uiState.value.ordenObservacionConError == id) ValidadorOt.observacion(texto) else null

    fun errorRespuesta(id: String, texto: String): String? =
        if (_uiState.value.ordenRespuestaConError == id) ValidadorOt.respuesta(texto) else null

    fun mensaje(ordenId: String): String =
        _uiState.value.mensajeDetalle?.takeIf { it.first == ordenId }?.second.orEmpty()

    fun cambiarCliente(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(clienteCorreo = valor)) }
    fun cambiarTecnico(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(tecnicoCorreo = valor)) }
    fun cambiarEquipoTrabajo(id: Long, nombre: String, tecnicos: List<String>) {
        _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(
            equipoTrabajoId = id, equipoTrabajoNombre = nombre, tecnicosEquipo = tecnicos,
        ))
    }
    fun cambiarLocal(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(local = valor)) }
    fun cambiarUbicacionLocal(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(ubicacionLocal = valor)) }
    fun cambiarEquipo(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(equipo = valor)) }
    fun cambiarDescripcion(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(descripcion = valor)) }
    fun cambiarTipo(valor: TipoOt) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(tipo = valor)) }
    fun cambiarPrioridad(valor: PrioridadOt) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(prioridad = valor)) }
    fun cambiarFecha(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(fecha = valor)) }
    fun cambiarHora(valor: String) { _uiState.value = _uiState.value.copy(datosCrear = _uiState.value.datosCrear.copy(hora = valor)) }

    fun cargarParaEditar(orden: OrdenTrabajo) {
        val partesFecha = orden.fechaProgramada.split(" ")
        _uiState.value = _uiState.value.copy(
            datosCrear = DatosCrearOt(
                local = orden.local,
                ubicacionLocal = orden.ubicacionLocal,
                equipo = orden.equipo,
                descripcion = orden.descripcion,
                tipo = orden.tipo,
                prioridad = orden.prioridad,
                fecha = partesFecha.getOrNull(0).orEmpty(),
                hora = partesFecha.getOrNull(1).orEmpty(),
                clienteCorreo = orden.clienteCorreo,
                tecnicoCorreo = usuarios().firstOrNull {
                    it.perfil == Perfil.TECNICO &&
                        (it.correo.equals(orden.tecnico, ignoreCase = true) || it.nombre.equals(orden.tecnico, ignoreCase = true))
                }?.correo.orEmpty(),
                equipoTrabajoId = orden.equipoTrabajoId,
                equipoTrabajoNombre = orden.equipoTrabajoNombre,
                tecnicosEquipo = orden.tecnicosEquipo,
            ),
            mostrarErroresCrear = false,
        )
    }

}
