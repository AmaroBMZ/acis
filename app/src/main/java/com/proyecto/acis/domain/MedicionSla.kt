package com.proyecto.acis.domain

import com.proyecto.acis.data.OrdenTrabajo
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/** Resultados calculados a partir del plazo programado y las marcas de la visita. */
data class MedicionSla(
    val estadoPlazo: String,
    val tiempoAtencion: String?,
)

/** El plazo de la OT es la fecha/hora programada; cumplimiento se mide contra el check-in. */
object MedidorSla {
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
        val formato = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).apply { isLenient = false }
        val posicion = ParsePosition(0)
        val fecha = formato.parse(valor, posicion)
        return fecha?.time?.takeIf { posicion.index == valor.length }
    }
}
