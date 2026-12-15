package com.proyecto.acis.domain

import com.proyecto.acis.data.OrdenTrabajo
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Resultados calculados a partir del plazo programado y las marcas de la visita. */
data class MedicionSla(
    val estadoPlazo: String,
    val tiempoAtencion: String?,
)

/** Mide el cumplimiento contra la llegada. El tiempo de atención se calcula aparte entre check-in y check-out. */
object MedidorSla {
    fun plazoMillis(fechaProgramada: String): Long? = parsear(fechaProgramada)

    fun medir(orden: OrdenTrabajo, ahoraMillis: Long = System.currentTimeMillis()): MedicionSla {
        val plazo = parsear(orden.fechaProgramada)
            ?: return MedicionSla("Plazo no disponible", tiempoAtencion(orden))
        val llegada = parsear(orden.checkIn)
        val estado = when {
            llegada != null && llegada <= plazo -> "Plazo cumplido"
            llegada != null -> "Plazo incumplido: llegada tardía"
            ahoraMillis <= plazo -> "Dentro del plazo"
            else -> "Plazo vencido: check-in pendiente"
        }
        return MedicionSla(estado, tiempoAtencion(orden))
    }

    private fun tiempoAtencion(orden: OrdenTrabajo): String? {
        val inicio = parsear(orden.checkIn) ?: return null
        val fin = parsear(orden.checkOut) ?: return null
        val minutos = ((fin - inicio) / 60_000L).coerceAtLeast(0)
        val horas = minutos / 60
        val resto = minutos % 60
        return if (horas == 0L) "$resto min" else "$horas h $resto min"
    }

    private fun parsear(valor: String): Long? {
        if (valor.isBlank()) return null
        // La fecha programada del formulario carece de offset y se interpreta con la zona horaria del dispositivo.
        val formato = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).apply { isLenient = false }
        parsearConFormato(formato, valor)?.let { return it }

        // El backend guarda check-in/check-out como OffsetDateTime ISO-8601.
        // Se convierte el instante a epoch sin java.time para mantener compatibilidad con minSdk 24.
        val partes = ISO_OFFSET_DATE_TIME.matchEntire(valor) ?: return null
        val base = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val baseMillis = parsearConFormato(base, partes.groupValues[1]) ?: return null
        val fraccion = partes.groupValues[2]
        val milisegundos = if (fraccion.isEmpty()) 0L else
            fraccion.padEnd(3, '0').take(3).toLongOrNull() ?: return null
        val offset = partes.groupValues[3]
        val offsetMillis = if (offset == "Z") 0L else {
            val horas = offset.substring(1, 3).toIntOrNull() ?: return null
            val minutos = offset.substring(4, 6).toIntOrNull() ?: return null
            if (horas > 18 || minutos > 59 || (horas == 18 && minutos != 0)) return null
            val signo = if (offset[0] == '-') -1L else 1L
            signo * (horas * 60L + minutos) * 60_000L
        }
        return baseMillis + milisegundos - offsetMillis
    }

    private fun parsearConFormato(formato: SimpleDateFormat, valor: String): Long? {
        val posicion = ParsePosition(0)
        val fecha: Date = formato.parse(valor, posicion) ?: return null
        return fecha.time.takeIf { posicion.index == valor.length }
    }

    private val ISO_OFFSET_DATE_TIME = Regex(
        """(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:\d{2})""",
    )
}
