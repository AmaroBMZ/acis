package com.proyecto.acis.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.proyecto.acis.data.remote.aDominio
import com.proyecto.acis.session.SesionActual
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import retrofit2.HttpException

/** Vacía, en orden, la cola persistente cuando hay red y sesión autenticada. */
class OfflineSyncCoordinator(
    context: Context,
    private val local: OrdenesRepository,
    private val remoto: OrdenesRemotoRepository,
    private val sesion: SesionActual,
) {
    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val operacionesConConflicto = mutableSetOf<Long>()
    private val _operacionesSincronizadas = MutableSharedFlow<OperacionSincronizada>(extraBufferCapacity = 16)
    val operacionesSincronizadas = _operacionesSincronizadas.asSharedFlow()
    private val _operacionesPendientesAtencion = MutableSharedFlow<OperacionPendienteAtencion>(extraBufferCapacity = 16)
    val operacionesPendientesAtencion = _operacionesPendientesAtencion.asSharedFlow()

    fun iniciar() {
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = sincronizar()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    sincronizar()
                }
            }
        })
        scope.launch { sesion.token.collect { if (!it.isNullOrBlank()) sincronizar() } }
    }

    fun intentarAhora() = sincronizar()

    /** Espera a vaciar la cola antes de reemplazar la caché por la lista del servidor. */
    suspend fun sincronizarAntesDeRefrescar() {
        sincronizarInterno()
    }

    private fun sincronizar() {
        scope.launch { sincronizarInterno() }
    }

    private suspend fun sincronizarInterno() = mutex.withLock {
        val token = sesion.token.value?.takeIf { it.isNotBlank() } ?: return@withLock
        if (!hayInternet()) return@withLock
        for (operacion in local.operacionesPendientes()) {
            if (operacion.id in operacionesConConflicto) continue
            try {
                enviar(token, operacion)
                local.completarOperacion(operacion.id)
                _operacionesSincronizadas.tryEmit(OperacionSincronizada(operacion.codigoOt, operacion.tipo))
            } catch (cancelada: CancellationException) {
                throw cancelada
            } catch (error: HttpException) {
                if (error.code() == 409) {
                    // Conserva la operación local y deja avanzar las operaciones de otras OT.
                    operacionesConConflicto += operacion.id
                    _operacionesPendientesAtencion.tryEmit(
                        OperacionPendienteAtencion(operacion.codigoOt, operacion.tipo),
                    )
                    continue
                }
                break
            } catch (_: Exception) {
                // Conserva la operación para reintentar al recuperar conectividad o sesión.
                break
            }
        }
    }

    private suspend fun enviar(token: String, operacion: OperacionPendiente) {
        val actual = remoto.buscar(token, operacion.codigoOt)
        when (operacion.tipo) {
            TipoOperacionSync.CHECK_IN -> {
                if (actual.estado != EstadoOt.EN_VISITA.name) {
                    if (actual.estado == EstadoOt.ASIGNADA.name) {
                        remoto.cambiarEstado(token, operacion.codigoOt, EstadoOt.ACEPTADA)
                    }
                    val ubicacionTexto = JSONObject(operacion.payload).optString("ubicacion")
                    val ubicacion = ubicacionTexto.takeIf { it.isNotBlank() }
                    remoto.checkIn(token, operacion.codigoOt, ubicacion)
                }
            }
            TipoOperacionSync.INFORME -> if (actual.estado != EstadoOt.PENDIENTE_CONFORMIDAD.name) {
                val body = JSONObject(operacion.payload)
                remoto.enviarInforme(token, operacion.codigoOt, body.getString("diagnostico"),
                    body.getString("actividad"), body.optString("materiales"))
            }
            TipoOperacionSync.FOTO -> {
                val nombre = JSONObject(operacion.payload).getString("nombre")
                val archivo = local.archivoFoto(nombre) ?: error("La foto pendiente ya no está disponible")
                if (actual.fotoEvidencia != nombre) remoto.subirFoto(token, operacion.codigoOt, archivo)
            }
        }
        local.guardarDesdeServidor(remoto.buscar(token, operacion.codigoOt).aDominio())
    }

    fun hayInternetValidado(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun hayInternet() = hayInternetValidado()
}
