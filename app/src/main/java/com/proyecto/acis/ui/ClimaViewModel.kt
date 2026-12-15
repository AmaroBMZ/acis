package com.proyecto.acis.ui
// Consulta el clima y cancela pronósticos que dejaron de ser necesarios.

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.acis.domain.ClimaRepository
import com.proyecto.acis.ui.state.ClimaUiState
import com.proyecto.acis.ui.state.PronosticoUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

class ClimaViewModel(private val repository: ClimaRepository) : ViewModel() {
    private val _estado = MutableStateFlow(ClimaUiState())
    val estado = _estado.asStateFlow()
    private var consulta: Job? = null
    private val _estadoPronostico = MutableStateFlow(PronosticoUiState())
    val estadoPronostico = _estadoPronostico.asStateFlow()
    private var consultaPronostico: Job? = null

    fun cargar(latitud: Double, longitud: Double) {
        if (latitud !in -90.0..90.0 || longitud !in -180.0..180.0) {
            _estado.value = ClimaUiState(error = "Las coordenadas guardadas no son válidas.")
            return
        }
        consulta?.cancel()
        _estado.value = ClimaUiState(cargando = true)
        consulta = viewModelScope.launch {
            try {
                _estado.value = ClimaUiState(clima = repository.consultar(latitud, longitud))
            } catch (cancelada: CancellationException) {
                throw cancelada
            } catch (_: Exception) {
                _estado.value = ClimaUiState(error = "No se pudo consultar el clima. Comprueba la conexión e inténtalo de nuevo.")
            }
        }
    }

    fun cargarPronostico(ubicacionLocal: String, fechaProgramada: String) {
        consultaPronostico?.cancel()
        if (ubicacionLocal.isBlank() || fechaProgramada.isBlank()) {
            _estadoPronostico.value = PronosticoUiState()
            return
        }
        _estadoPronostico.value = PronosticoUiState(cargando = true)
        consultaPronostico = viewModelScope.launch {
            try {
                // Evita una consulta por cada tecla al escribir la comuna.
                delay(350)
                _estadoPronostico.value = PronosticoUiState(
                    pronostico = repository.consultarPronostico(ubicacionLocal, fechaProgramada),
                )
            } catch (cancelada: CancellationException) {
                throw cancelada
            } catch (error: IllegalArgumentException) {
                _estadoPronostico.value = PronosticoUiState(error = error.message ?: "No hay pronóstico disponible.")
            } catch (_: Exception) {
                _estadoPronostico.value = PronosticoUiState(error = "No se pudo consultar el pronóstico. Revisa tu conexión e inténtalo otra vez.")
            }
        }
    }
}
