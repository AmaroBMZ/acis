package com.proyecto.acis

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.proyecto.acis.data.remote.ApiClient
import com.proyecto.acis.data.remote.LoginRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Comprueba el recorrido real del emulador al gateway; requiere backend activo. */
@RunWith(AndroidJUnit4::class)
class BackendConectividadTest {
    @Test fun loginDemoLlegaAlGatewayYDevuelveToken() = runBlocking {
        val respuesta = ApiClient.auth.login(LoginRequest("admin@acis.cl", "Admin123!"))

        assertEquals("admin@acis.cl", respuesta.email)
        assertEquals("ADMINISTRADOR", respuesta.rol)
        assertTrue(respuesta.token.isNotBlank())
    }
}
