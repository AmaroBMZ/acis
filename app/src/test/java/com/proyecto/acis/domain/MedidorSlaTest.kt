package com.proyecto.acis.domain
// Verifica el cálculo del estado del plazo programado.

import com.proyecto.acis.data.OrdenTrabajo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class MedidorSlaTest {
    private fun millis(fecha: String) = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).parse(fecha)!!.time
    private fun isoUtc(millis: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(millis))
    private fun isoConOffset(millis: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("GMT-03:00")
    }.format(Date(millis))
    private fun orden(checkIn: String = "", checkOut: String = "") = OrdenTrabajo(
        id = "OT-1", local = "Local", equipo = "Equipo", descripcion = "Trabajo",
        fechaProgramada = "12/12/2026 10:00", checkIn = checkIn, checkOut = checkOut,
    )

    @Test fun checkInAntesDelPlazoCumple() {
        assertEquals("Plazo cumplido", MedidorSla.medir(orden("12/12/2026 09:55"), millis("12/12/2026 11:00")).estadoPlazo)
    }

    @Test fun checkInDespuesDelPlazoIncumple() {
        assertEquals("Plazo incumplido: llegada tardía", MedidorSla.medir(orden("12/12/2026 10:05"), millis("12/12/2026 11:00")).estadoPlazo)
    }

    @Test fun reportaTiempoRealDeAtencion() {
        assertEquals("1 h 30 min", MedidorSla.medir(orden("12/12/2026 09:00", "12/12/2026 10:30")).tiempoAtencion)
    }

    @Test fun interpretaMarcasIsoUtcDelBackendParaElSla() {
        val plazo = millis("12/12/2026 10:00")
        val medicion = MedidorSla.medir(orden(checkIn = isoUtc(plazo - 5 * 60_000L)), plazo + 60 * 60_000L)
        assertEquals("Plazo cumplido", medicion.estadoPlazo)
    }

    @Test fun interpretaOffsetIsoDelBackendParaElSla() {
        val plazo = millis("12/12/2026 10:00")
        val medicion = MedidorSla.medir(orden(checkIn = isoConOffset(plazo - 5 * 60_000L)), plazo + 60 * 60_000L)
        assertEquals("Plazo cumplido", medicion.estadoPlazo)
    }

    @Test fun calculaDuracionConCheckInYCheckOutIso() {
        val inicio = millis("12/12/2026 09:00")
        val fin = millis("12/12/2026 10:30")
        assertEquals("1 h 30 min", MedidorSla.medir(orden(isoUtc(inicio), isoUtc(fin))).tiempoAtencion)
    }
}
