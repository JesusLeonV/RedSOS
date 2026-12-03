# RedSOS — Alerta y Conexión Comunitaria ante Catástrofes

Aplicación Android de emergencia pensada para funcionar cuando la comunicación normal falla (terremotos, catástrofes). Permite reportar incidentes en un mapa, avisar a contactos de emergencia y confirmar tu estado de seguridad, guardando todo localmente en el celular.

## Ficha del Proyecto

- **Nombre de la app:** RedSOS
- **Estudiante:** Jesus Armando León Vásquez
- **Sede:** Instituto Profesional Santo Tomás
- **Asignatura:** Programación Android (IEI-093)

### Objetivos de la app

- Establecer canales de comunicación resilientes durante catástrofes, cuando los servicios móviles tradicionales colapsan.
- Proporcionar un mapa colaborativo para identificar zonas de peligro y puntos críticos de ayuda (albergues, centros de acopio).
- Facilitar el rastreo de seguridad familiar mediante avisos de ubicación y estado vital.

### Descripción

RedSOS es una aplicación Android de emergencia. Permite reportar incidentes con foto de evidencia en un mapa interactivo, llevar un perfil con datos médicos importantes (tipo de sangre, alergias, enfermedades, medicamentos), gestionar contactos de emergencia con opción de llamada, y detectar sacudidas sísmicas con el acelerómetro para activar un check-in de seguridad. Todos los datos se guardan en una base de datos SQLite local, con executor en segundo plano para evitar que la app se congele.

## Funcionalidades

- **Red mallada sin internet (Nearby Connections)**: los SOS y reportes saltan de celular en celular por Bluetooth / Wi-Fi directo hasta 5 saltos; el primero que tenga internet los sube a Firebase
- **Mapa colaborativo** con marcadores de albergues, zonas de peligro, puntos de agua y ayuda
- **Reporte de incidentes con foto de evidencia** (cámara del sistema + FileProvider) que se guarda en SQLite y aparece en el mapa
- **Check-in de seguridad automático**: si el acelerómetro detecta una sacudida fuerte, se abre un diálogo para confirmar si estás bien
- **Contactos de emergencia** con CRUD completo (crear, leer, actualizar, eliminar) y llamada directa
- **Perfil del usuario** con datos personales y médicos (tipo de sangre, alergias, enfermedades, medicamentos, contacto de emergencia)
- **GPS con FusedLocationProviderClient** para geolocalización precisa
- **Consulta de números de emergencia** (Carabineros 133, SAMU 131, Bomberos 132)

## Stack técnico

- **Lenguaje:** Java
- **Base de datos:** SQLite con `SQLiteOpenHelper` + Clase Contrato (`BaseColumns`)
- **Mapas:** Google Maps SDK (`SupportMapFragment` + `OnMapReadyCallback`)
- **GPS:** `FusedLocationProviderClient` (Play Services Location)
- **UI:** ConstraintLayout, RecyclerView (Adapter + ViewHolder), CardView, Material Design, Chips
- **Sensores:** Acelerómetro con `SensorEventListener`
- **Multihilo:** `ExecutorService` (hilos secundarios para BD y cámara, sin ANR)
- **Cámara:** `ACTION_IMAGE_CAPTURE` con URI segura de `FileProvider`
- **Seguridad:** consultas parametrizadas (`selectionArgs`), `exported="false"`, `FLAG_SECURE` en pantallas sensibles
- **Red mallada:** Google Nearby Connections (`P2P_CLUSTER`) + Foreground Service (`connectedDevice`)
- **Nube:** Firebase Auth (correo/contraseña), Realtime Database (`push()`, `ValueEventListener`, persistencia offline) y Firebase Storage

## Documentación técnica

### Diagrama de flujo de pantallas (UI Flow)

![Diagrama de flujo de pantallas](docs/diagrama-flujo.png)

### Modelo Entidad-Relación de la base de datos (ERD)

![Modelo Entidad-Relación](docs/modelo-er.png)

### Diagrama de clases UML

![Diagrama de clases](docs/diagrama-uml.png)

### Diagrama de casos de uso

![Casos de uso](docs/casos-de-uso.png)

### Diagrama de procesos

Parte 1 — procesos 1 a 4 (Alerta SOS, Estoy bien, Check-in, Guardar perfil):

![Procesos 1 a 4](docs/procesos-1-4.png)

Parte 2 — procesos 5 a 8 (Reportar en mapa, Agregar contacto, Llamar, Ver foto):

![Procesos 5 a 8](docs/procesos-5-8.png)

## Estructura del Proyecto

```
com.example.redsos/
├── MainActivity.java          ← Pantalla principal: mapa, botones SOS y sensor
├── mapa.java                  ← Mapa con marcadores desde SQLite + cámara
├── contactos.java             ← Lista de contactos con RecyclerView
├── agregarcontacto.java       ← Formulario para agregar contactos
├── LoginActivity.java         ← Login y registro con Firebase Auth (pantalla de inicio)
├── FirebaseRefs.java          ← Rutas de Realtime Database y Storage
├── SincronizadorFirebase.java ← Sube SQLite → Firebase (push, Storage) en segundo plano
├── informacion.java           ← Perfil del usuario (datos médicos)
├── auxilios.java              ← Información de auxilios
├── dialog_sos_emergency.java  ← Alerta SOS
├── MiUbicacion.java           ← GPS con FusedLocationProviderClient
├── malla/
│   ├── MensajeMalla.java      ← Mensaje que viaja entre celulares (JSON validado)
│   ├── NodoMalla.java         ← Lógica: reenviar, no repetir, saltos (sin Android, se prueba en el PC)
│   ├── AlmacenSQLite.java     ← Guarda lo recibido en SQLite
│   ├── RedMalla.java          ← Conexión con Nearby Connections (Bluetooth / Wi-Fi directo)
│   └── ServicioMalla.java     ← Foreground Service que la mantiene encendida
├── adapters/
│   └── ContactoAdapter.java   ← Adapter del RecyclerView de contactos
└── db/
    ├── ContratoRedSOS.java    ← Clase Contrato (tablas y columnas)
    ├── RedSOSDbHelper.java    ← SQLiteOpenHelper (onCreate/onUpgrade)
    └── RedSOSDb.java          ← Operaciones CRUD (ContentValues + Cursor)
```

## Guía de instalación

1. Clonar este repositorio:
   ```
   git clone https://github.com/JesusLeonV/RedSOS.git
   ```
2. Abrir la carpeta en **Android Studio**
3. Pedir una **API Key de Google Maps** en [Google Cloud Console](https://console.cloud.google.com/) y agregarla en `local.properties`:
   ```
   MAPS_API_KEY=TU_API_KEY_AQUI
   ```
4. Configurar Firebase en la [consola](https://console.firebase.google.com/project/redsos-a093d) (el `google-services.json` ya está en `app/`). **Sin esto no se pueden crear cuentas**: Firebase responde `CONFIGURATION_NOT_FOUND`.
   - **Authentication** → **Comenzar** → pestaña *Sign-in method* → **Correo electrónico/contraseña** → Habilitar → Guardar
   - **Realtime Database** → **Crear base de datos** → ubicación **Estados Unidos (us-central1)** → *modo bloqueado*. Si se elige otra región, cambiar `URL_DB` en `FirebaseRefs.java`
   - **Storage** → **Comenzar**. Los buckets nuevos (`*.firebasestorage.app`) piden el plan **Blaze**; el uso de la app cabe en la capa gratuita, pero hay que asociar una cuenta de facturación. Sin Storage la app funciona igual, solo no se suben las fotos
   - Publicar las reglas: `npm i -g firebase-tools`, `firebase login` y `firebase deploy --only database,storage` (o copiar el contenido de `database.rules.json` y `storage.rules` en la pestaña *Reglas* de cada servicio)
5. Sincronizar Gradle (**Sync Now**)
6. Ejecutar en un dispositivo real o emulador (mínimo Android 10 / API 29)

## Pruebas

Pruebas unitarias en `app/src/test` con JUnit y [Robolectric](https://robolectric.org/) (corre SQLite y clases de Android en el computador, sin emulador):

```
gradlew testDebugUnitTest
```

| Clase | Qué prueba |
|---|---|
| `RedSOSDbTest` | CRUD completo de contactos, perfil sin duplicados, reportes con clave de Firebase, banderas de sincronización e inyección SQL |
| `MigracionTest` | Actualizar desde la base v3 a la v5 sin perder datos |
| `LoginActivityTest` | Validación de correo/contraseña y mensajes de error de Firebase |
| `NodoMallaTest` | Simula hasta 8 celulares sin internet: el SOS llega a uno fuera de alcance pasando por otros, no da vueltas en ciclos, se corta a los 5 saltos, le llega a un celular que se conecta después y se descartan datos maliciosos |
| `AlmacenSQLiteTest` | Lo recibido por la malla se guarda y queda pendiente para subirlo a Firebase; los "estoy bien" privados no salen por la malla |
| `UtilidadesTest` | Formato de teléfonos chilenos, ubicación aproximada, check-ins privados |

## Permisos usados

- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — geolocalización del usuario
- `INTERNET` / `ACCESS_NETWORK_STATE` — tiles del mapa de Google y sincronización con Firebase
- `BLUETOOTH_SCAN` / `BLUETOOTH_ADVERTISE` / `BLUETOOTH_CONNECT` / `NEARBY_WIFI_DEVICES` / `ACCESS_WIFI_STATE` / `CHANGE_WIFI_STATE` (y `BLUETOOTH` / `BLUETOOTH_ADMIN` hasta Android 11) — red mallada con Nearby Connections
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_CONNECTED_DEVICE` / `POST_NOTIFICATIONS` — mantener la malla encendida en segundo plano con su notificación

> Aplicamos el principio de mínimo privilegio: solo se declaran los permisos que el código usa hoy.

## Seguridad implementada

- Consultas SQL con argumentos parametrizados (`selectionArgs`) para evitar inyección SQL
- `android:exported="false"` en todas las activities privadas
- `FileProvider` con URIs `content://` seguras para la cámara
- `FLAG_SECURE` en la pantalla de datos médicos y en la alerta SOS (bloquea capturas)
- Auditoría de permisos: se removieron los que no se usaban
- Solo `LoginActivity` es `exported="true"` (la abre el launcher); el servicio de la malla es `exported="false"`
- La red mallada valida todo lo que recibe y no comparte datos personales (ver sección Red mallada)
- La base de datos y las fotos se excluyen del respaldo automático de Android (`data_extraction_rules.xml` / `backup_rules.xml`) porque tienen datos médicos
- Migraciones de SQLite por versión (`onUpgrade`) sin borrar los datos del usuario
- Reglas de seguridad de Firebase (ver sección Firebase): ningún nodo queda abierto
- Sin llaves secretas en el APK: la nube se protege con la sesión de Firebase Auth y las reglas

## Red mallada sin internet

Cuando caen las antenas, RedSOS conecta los celulares cercanos entre sí con **Google Nearby Connections** (Bluetooth y Wi-Fi directo, estrategia `P2P_CLUSTER`: todos con todos, ~100 m entre cada uno).

```
 [A] sin señal ──Bluetooth──▶ [B] sin señal ──Wi-Fi directo──▶ [C] con 4G ──▶ Firebase
  SOS                         lo guarda y reenvía             lo guarda y lo sube
```

- Cada reporte tiene una **clave única** creada en el celular al guardarlo (igual que `push()` de Firebase): con ella cada celular sabe si ya lo tiene y no lo repite, y en la nube no queda duplicado aunque lo suban varios.
- **Saltos:** sale con 5 y cada celular le resta 1 al reenviarlo; en 0 deja de reenviarse.
- **Guardar y reenviar:** cuando se conecta un celular nuevo se le pasan los reportes de las últimas 24 h, así le llegan aunque no estuviera cerca al principio.
- **Puente a internet:** lo que llega por la malla queda en SQLite como pendiente; si ese celular tiene internet lo sube a Firebase (con `malla: true`).
- Un **Foreground Service** mantiene la red encendida con la app en segundo plano (notificación con botón *Detener*). El chip "📡 Red SOS" del inicio muestra cuántos celulares hay conectados.
- **Seguridad:** solo viajan reportes públicos (tipo, descripción corta y ubicación): nunca la ficha médica, contactos, fotos ni los "estoy bien". Se anuncia con un alias al azar (`RedSOS-XXXX`), no con el nombre de la persona. Todo lo que llega se valida (tamaño ≤ 2 KB, clave, tipo, lat/lon, saltos) con las mismas reglas que Firebase y lo inválido se descarta.

## Backend en la nube con Google Firebase

Los datos se guardan **siempre primero en SQLite** porque la app tiene que funcionar sin internet. Firebase se usa como respaldo y para compartir los reportes con la comunidad.

### Autenticación (Firebase Auth)

- `LoginActivity` es la pantalla de inicio: registro e inicio de sesión con correo y contraseña.
- **Persistencia de sesión:** si ya hay un usuario (`getCurrentUser() != null`) pasa directo al inicio, incluso sin internet.
- Botón **Salir** en el inicio (`signOut()`), que limpia el historial de pantallas.
- Opción **usar sin cuenta**: en una emergencia no se puede obligar a tener internet para entrar; en ese modo todo queda solo en SQLite.

### Realtime Database (NoSQL jerárquica)

```
reportes/{pushKey}              ← reportes y alertas SOS (los ve la comunidad)
    tipo, descripcion, lat, lon, fecha, uid, fotoUrl
usuarios/{uid}/
    perfil                      ← ficha médica (solo la lee su dueño)
    contactos/{idLocal}         ← contactos de emergencia
    checkins/{pushKey}          ← "estoy bien" (privado, no sale en el mapa público)
```

- `SincronizadorFirebase` sube en un hilo secundario las filas con `sincronizado = 0` usando `Tasks.await()`.
- Cada reporte recibe una clave única con el mismo formato que **`push().getKey()`** (20 caracteres: hora + azar), creada sin internet al guardarlo en SQLite (columna `firebase_key`) y usada también por la red mallada. Como existe **antes** de subirlo, si se corta internet y se reintenta, se usa la misma clave y no queda duplicado.
- Persistencia offline de Firebase activada (`setPersistenceEnabled(true)`): lo que se escribe sin señal queda en cola.
- **Tiempo real:** el mapa escucha `reportes/` con un **`ValueEventListener`** (últimos 300 por fecha). Se registra en `onStart()` y se quita en `onStop()`. Cuando otra persona reporta algo, el marcador aparece solo.

### Storage (fotos de evidencia)

- Antes de guardar el reporte en la base, la foto se sube a `reportes/{uid}/{clave}.jpg` y en la base queda la **URL https** (`getDownloadUrl()`).
- La foto se achica a 1600 px / calidad 80 antes de subir (en una emergencia la señal es mala) y al recodificarla se eliminan los datos EXIF, incluido el GPS de la foto.
- En el mapa, las fotos de otros usuarios se descargan desde Storage con su URL.

### Reglas de seguridad

Están en el repositorio y se publican con Firebase CLI (`firebase deploy --only database,storage`):

- [`database.rules.json`](database.rules.json): solo usuarios con sesión leen `reportes/`; cada uno solo puede crear, editar o borrar **sus propios** reportes (`uid === auth.uid`); se validan tipos y largos (lat entre -90 y 90, descripción ≤ 200, etc.) y se rechazan campos extra. `usuarios/{uid}` solo lo lee y escribe su dueño.
- [`storage.rules`](storage.rules): solo el dueño sube a `reportes/{suUid}/`, solo imágenes y de máximo 5 MB; leer requiere sesión; todo lo demás está cerrado.

## Autor

**Jesús Armando León Vásquez**
Instituto Profesional Santo Tomás
Programación Android (IEI-093)
