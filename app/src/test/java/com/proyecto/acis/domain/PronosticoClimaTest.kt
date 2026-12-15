package com.proyecto.acis.domain
// Comprueba los umbrales de alerta meteorológica.

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PronosticoClimaTest {
    @Test fun alertaPorLluviaYVientoSobreLosUmbrales() {
        val pronostico = PronosticoClima("Concepción", "13/12/2026", 60, 45.0)
        assertEquals(2, pronostico.alertas.size)
        assertTrue(pronostico.alertas[0].contains("lluvia"))
        assertTrue(pronostico.alertas[1].contains("viento", ignoreCase = true))
    }

    @Test fun noAlertaSiValoresEstanBajoLosUmbrales() {
        assertTrue(PronosticoClima("Concepción", "13/12/2026", 49, 39.9).alertas.isEmpty())
    }
}
