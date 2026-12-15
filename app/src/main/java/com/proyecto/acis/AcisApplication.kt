package com.proyecto.acis

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.proyecto.acis.data.AutenticacionRemotaRepository
import com.proyecto.acis.data.ClimaRemotoRepository
import com.proyecto.acis.data.OrdenesRepository
import com.proyecto.acis.data.OrdenesRemotoRepository
import com.proyecto.acis.data.OfflineSyncCoordinator
import com.proyecto.acis.data.UsuariosRemotoRepository
import com.proyecto.acis.data.EquipoTrabajoRemotoRepository
import com.proyecto.acis.session.SesionActual
import com.proyecto.acis.session.SesionPersistidaStore
import com.proyecto.acis.ui.OrdenesViewModel
import com.proyecto.acis.ui.ClimaViewModel
import com.proyecto.acis.ui.SesionViewModel

/** Comparte la sesión, SQLite y la cola de sincronización entre los ViewModels del proceso. */
class AcisApplication : Application() {
    private val repository by lazy { OrdenesRepository(this) }
    private val usuariosRepository by lazy { UsuariosRemotoRepository() }
    private val ordenesRemotoRepository by lazy { OrdenesRemotoRepository() }
    private val sesion = SesionActual()
    private val sesionStore by lazy { SesionPersistidaStore(this) }
    private val sincronizador by lazy { OfflineSyncCoordinator(this, repository, ordenesRemotoRepository, sesion) }

    override fun onCreate() {
        super.onCreate()
        // La cola escucha cambios de red y de sesión aunque el usuario salga de la pantalla de órdenes.
        sincronizador.iniciar()
    }

    val viewModelFactory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val instancia = when (modelClass) {
                SesionViewModel::class.java -> SesionViewModel(AutenticacionRemotaRepository(), sesion, sesionStore)
                OrdenesViewModel::class.java -> OrdenesViewModel(repository, sesion, usuariosRepository, ordenesRemotoRepository, sincronizador)
                com.proyecto.acis.ui.UsuariosViewModel::class.java -> com.proyecto.acis.ui.UsuariosViewModel(usuariosRepository, sesion)
                ClimaViewModel::class.java -> ClimaViewModel(ClimaRemotoRepository())
                com.proyecto.acis.ui.EquipoTrabajoViewModel::class.java -> com.proyecto.acis.ui.EquipoTrabajoViewModel(EquipoTrabajoRemotoRepository(), sesion, sesionStore)
                else -> throw IllegalArgumentException("ViewModel desconocido: ${modelClass.name}")
            }
            return modelClass.cast(instancia)!!
        }
    }
}
