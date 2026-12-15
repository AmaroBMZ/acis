package com.proyecto.acis.data

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Adjunta una ubicación aproximada al check-in si está disponible. Reutiliza una lectura
 * de hasta dos minutos y permite registrar la visita sin coordenadas si falla la consulta.
 */
suspend fun obtenerUbicacionCheckIn(context: Context, esperarUbicacionNueva: Boolean = true): String? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val ubicacionGuardada = runCatching {
        manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
    }.getOrNull()?.takeIf {
        val antiguedadMs = System.currentTimeMillis() - it.time
        antiguedadMs in 0..120_000L
    }
    // En modo sin red no espera al proveedor de ubicación; el check-in continúa con o sin coordenadas.
    if (ubicacionGuardada == null && !esperarUbicacionNueva) return null
    val ubicacion = ubicacionGuardada ?: withTimeoutOrNull(8_000) {
        // Adapta el callback de Android a una función suspendida, sin bloquear el hilo.
        suspendCancellableCoroutine<Location?> { espera ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { manager.removeUpdates(this) }
                    if (espera.isActive) espera.resume(location)
                }
            }
            // Si se cancela la espera, deja de escuchar actualizaciones para no mantener recursos activos.
            espera.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
            try {
                // Solicita una sola lectura aproximada. Si vence la espera, la cancelación retira el listener.
                if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    manager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, listener, Looper.getMainLooper())
                } else {
                    espera.resume(null)
                }
            // Contempla que el permiso se retire mientras se está solicitando la ubicación.
            } catch (_: SecurityException) {
                if (espera.isActive) espera.resume(null)
            // Un proveedor no disponible también se trata como ausencia de ubicación.
            } catch (_: IllegalArgumentException) {
                if (espera.isActive) espera.resume(null)
            }
        }
    }
    // El punto decimal mantiene estable el formato de las coordenadas con cualquier idioma del teléfono.
    return ubicacion?.let { String.format(Locale.US, "%.5f, %.5f", it.latitude, it.longitude) }
}

/** Solo solicita una lectura nueva si Android confirma que hay acceso a Internet. */
fun hayInternetValidado(context: Context): Boolean {
    val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = connectivity.activeNetwork ?: return false
    val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
