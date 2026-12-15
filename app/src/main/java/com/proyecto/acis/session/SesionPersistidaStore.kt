package com.proyecto.acis.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.proyecto.acis.data.Perfil
import com.proyecto.acis.data.Usuario
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SesionAlmacenada(val usuario: Usuario, val token: String)

/** Persiste solo la sesión ya validada; cifra sus datos con una clave no exportable de Android Keystore. */
class SesionPersistidaStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("acis_sesion_cifrada", Context.MODE_PRIVATE)

    fun guardar(usuario: Usuario, token: String) {
        require(token.isNotBlank()) { "El token de sesión no puede estar vacío" }
        val datos = JSONObject()
            .put("correo", usuario.correo)
            .put("nombre", usuario.nombre)
            .put("perfil", usuario.perfil.name)
            .put("activo", usuario.activo)
            .put("rut", usuario.rut)
            .put("token", token)
        usuario.idRemoto?.let { datos.put("idRemoto", it) }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, obtenerClave())
        cipher.updateAAD(AAD)
        val cifrado = cipher.doFinal(datos.toString().toByteArray(StandardCharsets.UTF_8))
        // El IV generado y el contenido cifrado deben guardarse juntos para poder recuperar la misma sesión.
        val guardado = preferences.edit()
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_DATA, Base64.encodeToString(cifrado, Base64.NO_WRAP))
            .commit()
        check(guardado) { "No se pudo persistir la sesión cifrada" }
    }

    fun cargar(): SesionAlmacenada? {
        val iv = preferences.getString(KEY_IV, null) ?: return null
        val contenido = preferences.getString(KEY_DATA, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, obtenerClave(), GCMParameterSpec(TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)))
            cipher.updateAAD(AAD)
            val texto = cipher.doFinal(Base64.decode(contenido, Base64.NO_WRAP)).toString(StandardCharsets.UTF_8)
            val datos = JSONObject(texto)
            val token = datos.getString("token").takeIf { it.isNotBlank() } ?: return null
            val idRemoto = if (datos.has("idRemoto") && !datos.isNull("idRemoto")) datos.getLong("idRemoto") else null
            SesionAlmacenada(
                Usuario(
                    correo = datos.getString("correo"),
                    nombre = datos.getString("nombre"),
                    perfil = Perfil.valueOf(datos.getString("perfil")),
                    activo = datos.optBoolean("activo", true),
                    idRemoto = idRemoto,
                    rut = datos.optString("rut", ""),
                ),
                token,
            )
        } catch (_: Exception) {
            // Descarta una sesión ilegible para que el siguiente acceso solicite las credenciales de nuevo.
            borrar()
            null
        }
    }

    fun borrar() {
        preferences.edit().clear().commit()
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS)
        }
    }

    private fun obtenerClave(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "com.proyecto.acis.session.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val KEY_IV = "iv"
        const val KEY_DATA = "datos"
        val AAD = "com.proyecto.acis.session.v1".toByteArray(StandardCharsets.UTF_8)
    }
}
