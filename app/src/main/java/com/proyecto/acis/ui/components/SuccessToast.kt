package com.proyecto.acis.ui.components
// Muestra confirmaciones breves de operaciones completadas.

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Notificación estilo Toast superior con animación (basada en el patrón de EjemploEv1).
 * Muestra mensajes de confirmación de operaciones CRUD (Creación, Edición, Eliminación).
 */
@Composable
fun SuccessToast(
    show: Boolean,
    message: String,
    modifier: Modifier = Modifier,
) {
    // Superpone el aviso en la parte superior; show controla su visibilidad desde la pantalla.
    Box(modifier = modifier.fillMaxSize()) {
        // Combina desplazamiento vertical y desvanecimiento al aparecer o desaparecer.
        AnimatedVisibility(
            visible = show,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                shape = RectangleShape,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(16.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
