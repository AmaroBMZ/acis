package com.proyecto.acis.domain

import com.proyecto.acis.data.OrdenTrabajo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class MedidorSlaTest {
    private fun millis(fecha: String) = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).parse(fecha)!!.time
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
}
