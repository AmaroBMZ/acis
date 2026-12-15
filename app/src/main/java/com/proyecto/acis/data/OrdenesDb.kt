package com.proyecto.acis.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Gestor de la base de datos SQLite local para el almacenamiento persistente de OTs sin conexión.
 */
class OrdenesDb(context: Context, nombre: String = "acis_ordenes.db") : SQLiteOpenHelper(context, nombre, null, 11) {
    // La primera apertura crea órdenes, usuarios y configuración; las OTs demo las carga el repositorio.
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE ordenes (
                id TEXT PRIMARY KEY,
                local TEXT NOT NULL,
                ubicacionLocal TEXT NOT NULL DEFAULT '',
                equipo TEXT NOT NULL,
                descripcion TEXT NOT NULL,
                fechaProgramada TEXT NOT NULL,
                tipo TEXT NOT NULL,
                prioridad TEXT NOT NULL,
                estado TEXT NOT NULL,
                tecnico TEXT NOT NULL,
                checkIn TEXT NOT NULL,
                ubicacionCheckIn TEXT NOT NULL DEFAULT '',
                checkOut TEXT NOT NULL,
                diagnostico TEXT NOT NULL,
                actividad TEXT NOT NULL,
                materiales TEXT NOT NULL,
                observacionCliente TEXT NOT NULL,
                respuestaTecnico TEXT NOT NULL,
                fechaConformidad TEXT NOT NULL,
                fotoEvidencia TEXT NOT NULL DEFAULT '',
                ultimaActualizacion INTEGER NOT NULL DEFAULT 0,
                clienteCorreo TEXT NOT NULL DEFAULT '',
                equipoTrabajoId INTEGER,
                equipoTrabajoNombre TEXT NOT NULL DEFAULT '',
                tecnicosEquipo TEXT NOT NULL DEFAULT '',
                checkInPor TEXT NOT NULL DEFAULT '',
                finalizadaPor TEXT NOT NULL DEFAULT ''
            )
        """.trimIndent())
        crearUsuarios(db)
        crearColaSync(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Son if independientes: una instalación antigua necesita aplicar todos los pasos que le faltan.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE ordenes ADD COLUMN fotoEvidencia TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE ordenes ADD COLUMN ultimaActualizacion INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE ordenes ADD COLUMN ubicacionCheckIn TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE ordenes ADD COLUMN clienteCorreo TEXT NOT NULL DEFAULT ''")
            crearUsuarios(db)
            // Una instalación existente no debe recuperar datos demo al quedar vacía.
            db.execSQL("INSERT OR IGNORE INTO configuracion (clave) VALUES ('inicializada')")
        }
        // v5 ya tiene usuarios. Agrega activación y administrador sin borrar órdenes ni claves.
        if (oldVersion == 5) {
            // DEFAULT 1 mantiene activas las cuentas existentes. Versiones anteriores crean ya la tabla nueva.
            db.execSQL("ALTER TABLE usuarios ADD COLUMN activo INTEGER NOT NULL DEFAULT 1")
            val admin = CuentasPrueba.usuarios.first { it.perfil == Perfil.ADMINISTRADOR }
            val sal = Claves.nuevaSal()
            db.insertWithOnConflict("usuarios", null, ContentValues().apply {
                // La cuenta demo recibe su propia sal; CONFLICT_IGNORE conserva un correo ya existente.
                put("correo", admin.correo); put("nombre", admin.nombre); put("perfil", admin.perfil.name)
                put("sal", sal); put("hash", Claves.derivar(CuentasPrueba.CLAVE, sal))
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        if (oldVersion < 7) crearColaSync(db)
        if (oldVersion < 9) db.execSQL("ALTER TABLE ordenes ADD COLUMN ubicacionLocal TEXT NOT NULL DEFAULT ''")
        if (oldVersion < 11) {
            db.execSQL("ALTER TABLE ordenes ADD COLUMN equipoTrabajoId INTEGER")
            db.execSQL("ALTER TABLE ordenes ADD COLUMN equipoTrabajoNombre TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE ordenes ADD COLUMN tecnicosEquipo TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE ordenes ADD COLUMN checkInPor TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE ordenes ADD COLUMN finalizadaPor TEXT NOT NULL DEFAULT ''")
        }
    }

    private fun crearColaSync(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS operaciones_pendientes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                codigoOt TEXT NOT NULL,
                tipo TEXT NOT NULL,
                payload TEXT NOT NULL,
                creadoEn INTEGER NOT NULL
            )
        """.trimIndent())
    }

    fun encolarOperacion(codigoOt: String, tipo: TipoOperacionSync, payload: String): Long =
        writableDatabase.insertOrThrow("operaciones_pendientes", null, ContentValues().apply {
            put("codigoOt", codigoOt); put("tipo", tipo.name); put("payload", payload)
            put("creadoEn", System.currentTimeMillis())
        })

    // El ID de inserción mantiene el orden de registro de la cola incluso si cambia el reloj del teléfono.
    fun leerOperacionesPendientes(): List<OperacionPendiente> = readableDatabase.query(
        "operaciones_pendientes", null, null, null, null, null, "id ASC",
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(OperacionPendiente(
            cursor.getLong(cursor.getColumnIndexOrThrow("id")), cursor.valor("codigoOt"),
            TipoOperacionSync.valueOf(cursor.valor("tipo")), cursor.valor("payload"),
        ))
    } }

    fun completarOperacion(id: Long): Boolean =
        writableDatabase.delete("operaciones_pendientes", "id = ?", arrayOf(id.toString())) == 1

    // Crea cuentas demo y una tabla de marcas para recordar la inicialización de los datos.
    private fun crearUsuarios(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE usuarios (correo TEXT PRIMARY KEY, nombre TEXT NOT NULL, perfil TEXT NOT NULL, sal TEXT NOT NULL, hash TEXT NOT NULL, activo INTEGER NOT NULL DEFAULT 1)")
        db.execSQL("CREATE TABLE configuracion (clave TEXT PRIMARY KEY)")
        // Cada cuenta obtiene una sal distinta; SQLite guarda sal y hash, no la clave ingresada.
        CuentasPrueba.usuarios.forEach { usuario ->
            val sal = Claves.nuevaSal()
            db.insertOrThrow("usuarios", null, ContentValues().apply {
                put("correo", usuario.correo); put("nombre", usuario.nombre); put("perfil", usuario.perfil.name)
                put("sal", sal); put("hash", Claves.derivar(CuentasPrueba.CLAVE, sal))
            })
        }
    }

    // Normaliza el correo. El parámetro ? separa el valor del usuario de la consulta SQL.
    fun autenticar(correo: String, clave: String): Usuario? = readableDatabase.query(
        "usuarios", null, "correo = ? AND activo = 1", arrayOf(correo.trim().lowercase(java.util.Locale.ROOT)), null, null, null,
    // use cierra el cursor al terminar; moveToFirst comprueba si existe una cuenta.
    ).use { cursor ->
        if (!cursor.moveToFirst() || !Claves.verificar(clave, cursor.valor("sal"), cursor.valor("hash"))) null
        else Usuario(cursor.valor("correo"), cursor.valor("nombre"), Perfil.valueOf(cursor.valor("perfil")))
    }

    // Solo devuelve identidad y permisos; nunca expone las sales ni hashes a la interfaz.
    fun leerUsuarios(): List<Usuario> = readableDatabase.query(
        "usuarios", arrayOf("correo", "nombre", "perfil", "activo"), null, null, null, null, "nombre ASC",
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(Usuario(cursor.valor("correo"), cursor.valor("nombre"),
            Perfil.valueOf(cursor.valor("perfil")), cursor.getInt(cursor.getColumnIndexOrThrow("activo")) == 1))
    } }

    // Autoriza y crea dentro de una transacción; un correo duplicado nunca reemplaza otra cuenta.
    fun registrarUsuario(actorCorreo: String, nombre: String, correo: String, perfil: Perfil, clave: String): com.proyecto.acis.domain.ResultadoRegistro {
        val db = writableDatabase
        val email = com.proyecto.acis.domain.ValidadorUsuario.correoNormalizado(correo)
        db.beginTransaction()
        return try {
            val cuentas = leerUsuarios()
            val actor = cuentas.firstOrNull { it.correo == actorCorreo }
            val resultado = when {
                !com.proyecto.acis.domain.PermisosUsuarios.puedeGestionar(actor) -> com.proyecto.acis.domain.ResultadoRegistro.NO_AUTORIZADO
                com.proyecto.acis.domain.ValidadorUsuario.validar(nombre, email, clave, clave).isNotEmpty() -> com.proyecto.acis.domain.ResultadoRegistro.DATOS_INVALIDOS
                cuentas.any { it.correo.equals(email, ignoreCase = true) } -> com.proyecto.acis.domain.ResultadoRegistro.CORREO_DUPLICADO
                // Las órdenes locales antiguas pueden identificar al técnico por nombre. La unicidad evita que dos cuentas coincidan con la misma asignación.
                cuentas.any { it.nombre.equals(nombre.trim(), ignoreCase = true) && (perfil == Perfil.TECNICO || it.perfil == Perfil.TECNICO) } -> com.proyecto.acis.domain.ResultadoRegistro.NOMBRE_TECNICO_DUPLICADO
                else -> {
                    val sal = Claves.nuevaSal()
                    db.insertOrThrow("usuarios", null, ContentValues().apply {
                        put("correo", email); put("nombre", nombre.trim()); put("perfil", perfil.name)
                        put("sal", sal); put("hash", Claves.derivar(clave, sal)); put("activo", 1)
                    })
                    db.setTransactionSuccessful()
                    com.proyecto.acis.domain.ResultadoRegistro.CREADO
                }
            }
            resultado
        } finally { db.endTransaction() }
    }

    // Relee los permisos en SQLite dentro de la transacción: ocultar botones no autoriza escrituras.
    fun actualizarAcceso(actorCorreo: String, correo: String, perfil: Perfil, activo: Boolean): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        // Autorización y escritura ven una operación consistente; no se confía solo en el estado de la UI.
        return try {
            val usuarios = leerUsuarios()
            val actor = usuarios.firstOrNull { it.correo == actorCorreo }
            val destino = usuarios.firstOrNull { it.correo == correo }
            if (!com.proyecto.acis.domain.PermisosUsuarios.puedeModificar(actor, destino, perfil, activo)) false
            else if (perfil == Perfil.TECNICO && usuarios.any { it.correo != correo && it.nombre.equals(destino!!.nombre, ignoreCase = true) }) false
            else {
                // Cambia solo rol y activación. Conserva correo, nombre, sal, hash y las órdenes asociadas.
                val ok = db.update("usuarios", ContentValues().apply {
                    put("perfil", perfil.name); put("activo", if (activo) 1 else 0)
                }, "correo = ?", arrayOf(correo)) == 1
                if (ok) db.setTransactionSuccessful()
                ok
            }
        // Sin setTransactionSuccessful se revierte; finally libera la transacción incluso ante una excepción.
        } finally { db.endTransaction() }
    }

    // Consulta una marca persistente: una lista vacía no significa que deban recrearse las demos.
    fun estaInicializada(): Boolean = readableDatabase.rawQuery(
        "SELECT clave FROM configuracion WHERE clave = 'inicializada'", null,
    ).use { it.moveToFirst() }

    // Lee la lista completa de órdenes almacenadas en SQLite
    fun leer(): List<OrdenTrabajo> = readableDatabase.query(
        "ordenes", null, null, null, null, null, "id ASC",
    ).use { cursor ->
        // Convierte cada fila del cursor en un objeto Kotlin; los enums desconocidos tienen respaldo.
        buildList {
            while (cursor.moveToNext()) {
                add(OrdenTrabajo(
                    id = cursor.valor("id"),
                    local = cursor.valor("local"),
                    ubicacionLocal = cursor.valor("ubicacionLocal"),
                    equipo = cursor.valor("equipo"),
                    descripcion = cursor.valor("descripcion"),
                    fechaProgramada = cursor.valor("fechaProgramada"),
                    tipo = TipoOt.entries.firstOrNull { it.name == cursor.valor("tipo") }
                        ?: TipoOt.SIN_ESPECIFICAR,
                    prioridad = PrioridadOt.entries.firstOrNull { it.name == cursor.valor("prioridad") }
                        ?: PrioridadOt.SIN_ESPECIFICAR,
                    estado = EstadoOt.entries.firstOrNull { it.name == cursor.valor("estado") }
                        ?: EstadoOt.CREADA,
                    tecnico = cursor.valor("tecnico"),
                    checkIn = cursor.valor("checkIn"),
                    ubicacionCheckIn = cursor.valor("ubicacionCheckIn"),
                    checkOut = cursor.valor("checkOut"),
                    diagnostico = cursor.valor("diagnostico"),
                    actividad = cursor.valor("actividad"),
                    materiales = cursor.valor("materiales"),
                    observacionCliente = cursor.valor("observacionCliente"),
                    respuestaTecnico = cursor.valor("respuestaTecnico"),
                    fechaConformidad = cursor.valor("fechaConformidad"),
                    fotoEvidencia = cursor.valor("fotoEvidencia"),
                    ultimaActualizacion = cursor.getLong(cursor.getColumnIndexOrThrow("ultimaActualizacion")),
                    clienteCorreo = cursor.valor("clienteCorreo"),
                    equipoTrabajoId = cursor.nullableLong("equipoTrabajoId"),
                    equipoTrabajoNombre = cursor.valor("equipoTrabajoNombre"),
                    tecnicosEquipo = cursor.valor("tecnicosEquipo").split('|').filter { it.isNotBlank() },
                    checkInPor = cursor.valor("checkInPor"),
                    finalizadaPor = cursor.valor("finalizadaPor"),
                ))
            }
        }
    }

    // insert devuelve el ID de fila o -1 ante un fallo; una excepción también se traduce a false.
    fun insertar(orden: OrdenTrabajo): Boolean = try {
        writableDatabase.insert("ordenes", null, valores(orden)) != -1L
    } catch (_: Exception) {
        false
    }

    // Actualiza los datos de una orden existente validando el estado anterior
    fun actualizar(orden: OrdenTrabajo, estadoAnterior: EstadoOt): Boolean = try {
        writableDatabase.update(
            "ordenes", valores(orden), "id = ? AND estado = ?",
            // Solo actualiza si la fila aún mantiene el estado esperado, evitando una transición obsoleta.
            arrayOf(orden.id, estadoAnterior.name),
        ) == 1
    } catch (_: Exception) {
        false
    }

    // Elimina una orden de trabajo de la base de datos local por su identificador
    fun borrar(id: String): Boolean = try {
        writableDatabase.delete("ordenes", "id = ?", arrayOf(id)) == 1
    } catch (_: Exception) {
        false
    }

    // Guarda una lista de órdenes dentro de una transacción atómica
    fun guardarTodas(ordenes: List<OrdenTrabajo>): Boolean {
        val db = writableDatabase
        return try {
            // Agrupa inserciones y marca de inicialización: se confirman juntas o se revierten.
            db.beginTransaction()
            ordenes.forEach { orden ->
                if (db.insert("ordenes", null, valores(orden)) == -1L) error("No se pudo guardar la OT")
            }
            db.execSQL("INSERT OR IGNORE INTO configuracion (clave) VALUES ('inicializada')")
            db.setTransactionSuccessful()
            true
        } catch (_: Exception) {
            false
        } finally {
            // Sin setTransactionSuccessful, endTransaction revierte la transacción.
            if (db.inTransaction()) db.endTransaction()
        }
    }

    // Mapea propiedades Kotlin a columnas. apply permite llamar put sobre el mismo ContentValues.
    // Los enums guardan name (identificador estable), no la etiqueta que ve el usuario.
    private fun valores(orden: OrdenTrabajo) = ContentValues().apply {
        put("id", orden.id)
        put("local", orden.local)
        put("ubicacionLocal", orden.ubicacionLocal)
        put("equipo", orden.equipo)
        put("descripcion", orden.descripcion)
        put("fechaProgramada", orden.fechaProgramada)
        put("tipo", orden.tipo.name)
        put("prioridad", orden.prioridad.name)
        put("estado", orden.estado.name)
        put("tecnico", orden.tecnico)
        put("checkIn", orden.checkIn)
        put("ubicacionCheckIn", orden.ubicacionCheckIn)
        put("checkOut", orden.checkOut)
        put("diagnostico", orden.diagnostico)
        put("actividad", orden.actividad)
        put("materiales", orden.materiales)
        put("observacionCliente", orden.observacionCliente)
        put("respuestaTecnico", orden.respuestaTecnico)
        put("fechaConformidad", orden.fechaConformidad)
        put("fotoEvidencia", orden.fotoEvidencia)
        put("ultimaActualizacion", orden.ultimaActualizacion)
        put("clienteCorreo", orden.clienteCorreo)
        if (orden.equipoTrabajoId == null) putNull("equipoTrabajoId") else put("equipoTrabajoId", orden.equipoTrabajoId)
        put("equipoTrabajoNombre", orden.equipoTrabajoNombre)
        put("tecnicosEquipo", orden.tecnicosEquipo.joinToString("|"))
        put("checkInPor", orden.checkInPor)
        put("finalizadaPor", orden.finalizadaPor)
    }

    private fun Cursor.valor(campo: String): String = getString(getColumnIndexOrThrow(campo)).orEmpty()
    private fun Cursor.nullableLong(campo: String): Long? = getColumnIndexOrThrow(campo).let { indice ->
        if (isNull(indice)) null else getLong(indice)
    }
}
