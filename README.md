# ACIS · Gestión de órdenes de trabajo

Aplicación Android para planificar y ejecutar mantenimiento de climatización y refrigeración. La app usa Kotlin, Jetpack Compose y MVVM. El backend usa Java, Spring Boot y PostgreSQL.

## Equipo

- Amaro Barría
- Felipe Hernández

El historial de cada repositorio conserva los commits por autor. Para consultarlos ejecuta `git shortlog -sne --all`. La planificación se realizó en Jira, pero no fue posible recuperar el acceso al tablero porque la cuenta asociada está inactiva. Por ello no se incluye un enlace. Como respaldo quedan el historial de commits y las evidencias disponibles en la carpeta local de documentación.

## Código fuente

- [Aplicación Android](https://github.com/AmaroBMZ/acis)
- [Microservicios](https://github.com/AmaroBMZ/ms-acis)

## Funcionalidades

| Perfil | Operaciones |
|---|---|
| Administrador | Registra usuarios y modifica sus accesos. |
| Planificador | Crea y edita órdenes, programa el plazo y administra equipos de técnicos. |
| Técnico | Consulta su equipo y las órdenes asignadas, acepta, registra check-in, adjunta fotografías y entrega el informe compartido. |
| Cliente | Consulta sus órdenes, observa o da conformidad al trabajo. |

La sesión incluye recuperación de contraseña y edición de perfil. Los avisos de plazo se muestran en la app. El pronóstico de Open-Meteo utiliza la localidad y la fecha programada. La cámara y la ubicación se integran en la visita. Si se pierde la conexión, la cola local conserva operaciones pendientes para reintentar al recuperar acceso.

## Arquitectura y datos

- `ui` contiene pantallas Compose y ViewModels que exponen estado mediante StateFlow.
- `domain` contiene contratos, validaciones y reglas de permisos y plazos.
- `data` implementa repositorios, clientes Retrofit, SQLite y sincronización.
- PostgreSQL guarda los datos del backend en bases separadas. SQLite conserva la caché y las operaciones pendientes del teléfono.
- `gateway` concentra el acceso HTTP. `auth-users`, `ot-gestion` y `terain-photo` gestionan cuentas, órdenes y visitas respectivamente.

## Ejecutar el backend

Instala Docker Desktop y clona el repositorio de microservicios. Desde su carpeta ejecuta

```powershell
docker compose up -d --build
docker compose ps
docker compose logs -f gateway
```

El gateway escucha en `http://localhost:8080/`. Mailpit está en `http://localhost:8025/` para revisar correos de recuperación en desarrollo. Para detener los servicios conservando el volumen ejecuta `docker compose down`. Evita `down -v` si deseas conservar datos.

Para consultar PostgreSQL desde esa carpeta

```powershell
docker compose exec postgres psql -U acis -d acis_ot
```

Las bases son `acis_auth`, `acis_ot` y `acis_intervenciones`. En psql usa `\dt` para listar tablas y `\q` para salir. Si cambiaste las variables del archivo `.env`, utiliza tu usuario configurado.

## Ejecutar Android

Instala Android Studio, el SDK requerido por Gradle y un JDK compatible. Conecta un teléfono con depuración USB o utiliza un emulador. Desde esta carpeta ejecuta

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat installDebug
```

El valor debug predeterminado `http://10.0.2.2:8080/` corresponde al emulador. Para un teléfono en la misma red sustituye la IP de ejemplo por la del computador

```powershell
.\gradlew.bat installDebug -PACIS_DEBUG_API_BASE_URL=http://192.168.1.10:8080/
```

También puedes usar un túnel HTTPS autorizado al puerto 8080. Incluye la barra final de la URL y comprueba que el teléfono pueda alcanzarla. El debug instala el identificador `com.proyecto.acis.pruebas`.

### Cuentas de demostración

| Perfil | Correo | Clave de desarrollo |
|---|---|---|
| Administrador | admin@acis.cl | Admin123! |
| Planificador | planificador@acis.cl | Planif123! |
| Técnico | tecnico@acis.cl | Tecnico123! |
| Cliente | cliente@acis.cl | Cliente123! |

Son cuentas de demostración. Cambia las credenciales y el secreto JWT antes de un despliegue público.

## Endpoints

Las rutas propias se consumen a través del gateway. Las operaciones protegidas requieren `Authorization: Bearer <token>`.

| Servicio | Método y ruta |
|---|---|
| Acceso | POST `/api/auth/login`, `/api/auth/register`, `/api/auth/recuperar-clave`, `/api/auth/restablecer-clave` |
| Acceso | GET `/api/auth/validate` |
| Cuentas | GET `/api/usuarios`, `/api/usuarios/perfil`, `/api/usuarios/{id}`; PUT `/api/usuarios/perfil`, `/api/usuarios/{id}`; PATCH `/api/usuarios/{id}/estado` |
| Órdenes | GET `/api/ordenes`, `/api/ordenes/{codigoOt}`; POST `/api/ordenes`; PUT `/api/ordenes/{codigoOt}`, `/api/ordenes/{codigoOt}/asignacion`, `/api/ordenes/{codigoOt}/intervencion`; PATCH `/api/ordenes/{codigoOt}/estado`; DELETE `/api/ordenes/{codigoOt}` |
| Equipos | GET y POST `/api/equipos`; PUT y DELETE `/api/equipos/{id}` |
| Intervenciones | POST `/api/intervenciones/check-in`, `/api/intervenciones/informe`, `/api/intervenciones/{codigoOt}/foto`; GET `/api/intervenciones/evidencias/{nombreFoto}` |
| Open-Meteo | GET `https://api.open-meteo.com/v1/forecast` y GET `https://geocoding-api.open-meteo.com/v1/search` |

## Pruebas y evidencias

```powershell
.\gradlew.bat jacocoUnitLogicReport
```

El reporte HTML se genera en `app/build/reports/jacoco/jacocoUnitLogicReport/html/index.html`. La tarea utiliza únicamente datos JVM de la ejecución actual. La documentación complementaria y las evidencias están fuera de este repositorio, en [cobertura](file:///C:/Users/amaro/Desktop/acis%20documnetacion/acis/docs/COBERTURA.md) y [evidencias](file:///C:/Users/amaro/Desktop/acis%20documnetacion/acis/docs/EVIDENCIAS.md). Esta ubicación es local a la computadora del equipo.

## APK y firma

La APK firmada para la entrega está en `entrega/ACIS-release.apk`. Gradle también la genera en `app/build/outputs/apk/release/app-release.apk`.

El almacén JKS local está en `app/release-signing/acis-release.jks` y la configuración en `keystore.properties`. Ambos están excluidos de Git. Conserva una copia privada del almacén y sus contraseñas para futuras actualizaciones. El PKCS12 original se conserva localmente.

```powershell
.\gradlew.bat assembleRelease -PACIS_RELEASE_API_BASE_URL=https://TU-GATEWAY/
```

La APK incluida se compiló con la URL predeterminada de release definida en `app/build.gradle.kts`. La URL debe estar activa durante la demostración. Para una URL nueva hay que reconstruir y firmar de nuevo.
