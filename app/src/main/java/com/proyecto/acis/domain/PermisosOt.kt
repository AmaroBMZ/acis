package com.proyecto.acis.domain

import com.proyecto.acis.data.*

/** Reglas de visibilidad de la app para la cuenta activa. El backend vuelve a comprobar el acceso en sus endpoints. */
object PermisosOt {
    // Las asignaciones de equipo se comparan por correo. La asignación individual admite el nombre usado en datos locales antiguos.
    fun puedeVer(usuario: Usuario?, orden: OrdenTrabajo): Boolean {
        if (usuario == null || !usuario.activo) return false
        return when (usuario.perfil) {
        Perfil.PLANIFICADOR -> true
        Perfil.TECNICO -> orden.tecnicosEquipo.any { it.equals(usuario.correo, ignoreCase = true) } ||
            orden.tecnico.equals(usuario.correo, ignoreCase = true) ||
            orden.tecnico.equals(usuario.nombre, ignoreCase = true)
        Perfil.CLIENTE -> orden.clienteCorreo == usuario.correo
        Perfil.ADMINISTRADOR -> false
        }
    }

    // Exige simultáneamente el rol solicitado y visibilidad. El estado de la OT se controla aparte.
    fun puedeActuar(usuario: Usuario?, orden: OrdenTrabajo, rol: Perfil): Boolean =
        usuario?.perfil == rol && puedeVer(usuario, orden)
}
