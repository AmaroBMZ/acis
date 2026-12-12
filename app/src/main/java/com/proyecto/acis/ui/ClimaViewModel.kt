package com.proyecto.acis.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.acis.domain.ClimaRepository
import com.proyecto.acis.ui.state.ClimaUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ClimaViewModel(private val repository: ClimaRepository) : ViewModel() {
    private val _estado = MutableStateFlow(ClimaUiState())
    val estado = _estado.asStateFlow()
    private var consulta: Job? = null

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
}
