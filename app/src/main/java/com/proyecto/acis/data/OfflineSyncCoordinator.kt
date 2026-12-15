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

/** Reenvía las operaciones de terreno guardadas en SQLite cuando hay Internet validado y una sesión activa. */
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

    /** Intenta enviar la cola antes de refrescar la caché para que el listado incluya los cambios enviados. */
    suspend fun sincronizarAntesDeRefrescar() {
        sincronizarInterno()
    }

    private fun sincronizar() {
        scope.launch { sincronizarInterno() }
    }

    // La red, la sesión y el refresco pueden disparar el envío casi a la vez. El mutex evita procesar dos veces la misma entrada.
    private suspend fun sincronizarInterno() = mutex.withLock {
        if (sesion.token.value.isNullOrBlank()) return@withLock
        if (!hayInternet()) return@withLock
        for (operacion in local.operacionesPendientes()) {
            if (operacion.id in operacionesConConflicto) continue
            val autor = runCatching { JSONObject(operacion.payload).optString("autor") }.getOrDefault("")
            if (autor.isBlank()) {
                if (operacionesConConflicto.add(operacion.id)) {
                    _operacionesPendientesAtencion.tryEmit(OperacionPendienteAtencion(operacion.codigoOt, operacion.tipo))
                }
                continue
            }
            val (usuario, token) = sesion.instantanea()
            if (token.isNullOrBlank()) break
            if (!autor.equals(usuario?.correo, ignoreCase = true)) continue
            try {
                enviar(token, operacion)
                local.completarOperacion(operacion.id)
                _operacionesSincronizadas.tryEmit(OperacionSincronizada(operacion.codigoOt, operacion.tipo))
            } catch (cancelada: CancellationException) {
                throw cancelada
            } catch (error: ArchivoPendienteNoDisponible) {
                operacionesConConflicto += operacion.id
                _operacionesPendientesAtencion.tryEmit(OperacionPendienteAtencion(operacion.codigoOt, operacion.tipo))
                continue
            } catch (error: HttpException) {
                if (error.code() == 409) {
                    // El 409 queda pendiente en SQLite y se omite durante este proceso para que la cola siga avanzando.
                    operacionesConConflicto += operacion.id
                    _operacionesPendientesAtencion.tryEmit(
                        OperacionPendienteAtencion(operacion.codigoOt, operacion.tipo),
                    )
                    continue
                }
                break
            } catch (_: Exception) {
                // Se detiene el lote conservando esta entrada y las siguientes para el próximo intento.
                break
            }
        }
    }

    private suspend fun enviar(token: String, operacion: OperacionPendiente) {
        // Consulta el estado remoto porque una petición anterior pudo aplicarse antes de perderse la respuesta.
        val actual = remoto.buscar(token, operacion.codigoOt)
        when (operacion.tipo) {
            TipoOperacionSync.ACEPTACION -> {
                // Una respuesta perdida puede haber dejado la orden aceptada en el servidor.
                if (actual.estado == EstadoOt.ASIGNADA.name) {
                    remoto.cambiarEstado(token, operacion.codigoOt, EstadoOt.ACEPTADA)
                } else if (actual.estado == EstadoOt.CREADA.name) {
                    remoto.cambiarEstado(token, operacion.codigoOt, EstadoOt.ACEPTADA)
                } else if (actual.estado !in setOf(EstadoOt.ACEPTADA.name, EstadoOt.EN_VISITA.name,
                        EstadoOt.PENDIENTE_CONFORMIDAD.name, EstadoOt.OBSERVADA.name, EstadoOt.CERRADA.name)) {
                    throw IllegalStateException("Estado de aceptación desconocido")
                }
            }
            TipoOperacionSync.CHECK_IN -> {
                if (actual.estado != EstadoOt.EN_VISITA.name || actual.checkIn.isNullOrBlank()) {
                    if (actual.estado == EstadoOt.ASIGNADA.name) {
                        remoto.cambiarEstado(token, operacion.codigoOt, EstadoOt.ACEPTADA)
                    }
                    val ubicacionTexto = JSONObject(operacion.payload).optString("ubicacion")
                    val ubicacion = ubicacionTexto.takeIf { it.isNotBlank() }
                    val fecha = JSONObject(operacion.payload).optString("fechaEvento")
                    if (fecha.isBlank()) remoto.checkIn(token, operacion.codigoOt, ubicacion)
                    else remoto.checkInEnFecha(token, operacion.codigoOt, ubicacion, fecha)
                }
            }
            TipoOperacionSync.INFORME -> if (actual.estado != EstadoOt.PENDIENTE_CONFORMIDAD.name || actual.diagnostico.isNullOrBlank()) {
                val body = JSONObject(operacion.payload)
                val fecha = body.optString("fechaEvento")
                if (fecha.isBlank()) remoto.enviarInforme(token, operacion.codigoOt, body.getString("diagnostico"),
                    body.getString("actividad"), body.optString("materiales"))
                else remoto.informeEnFecha(token, operacion.codigoOt, body.getString("diagnostico"),
                    body.getString("actividad"), body.optString("materiales"), fecha)
            }
            TipoOperacionSync.FOTO -> {
                val nombre = JSONObject(operacion.payload).getString("nombre")
                val archivo = local.archivoFoto(nombre) ?: throw ArchivoPendienteNoDisponible()
                if (actual.fotoEvidencia != nombre) remoto.subirFoto(token, operacion.codigoOt, archivo)
            }
        }
        // Conserva los cambios locales posteriores hasta enviar las siguientes operaciones.
        val posteriores = local.operacionesPendientes().any { it.codigoOt == operacion.codigoOt && it.id > operacion.id }
        if (!posteriores) local.guardarDesdeServidor(remoto.buscar(token, operacion.codigoOt).aDominio())
    }

    fun hayInternetValidado(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun hayInternet() = hayInternetValidado()
}

private class ArchivoPendienteNoDisponible : Exception()
