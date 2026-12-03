package com.example.redsos.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import com.example.redsos.db.ContratoRedSOS.TablaContactos;
import com.example.redsos.db.ContratoRedSOS.TablaPerfil;
import com.example.redsos.db.ContratoRedSOS.TablaReportes;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * RedSOSDb tiene todas las operaciones de la base de datos:
 * guardar, leer, actualizar y borrar (CRUD).
 * Es la única clase que habla directo con SQLite, las pantallas no tocan la BD.
 *
 * Para escribir usa ContentValues y para leer usa Cursor.
 * Todas las consultas con condiciones usan selectionArgs (los "?") para
 * evitar inyección SQL.
 */
public class RedSOSDb {

    private final RedSOSDbHelper helper;

    public RedSOSDb(Context context) {
        this.helper = RedSOSDbHelper.get(context);
    }

    // ==================== CONTACTOS CRUD ====================

    /**
     * Guarda un contacto nuevo en la tabla contactos.
     *
     * @param nombre     nombre de la persona
     * @param parentesco relación con el usuario (madre, hermano, etc)
     * @param telefono   número de teléfono
     * @param lat        latitud de la ubicación del contacto (puede ser 0)
     * @param lon        longitud de la ubicación del contacto (puede ser 0)
     * @return el id que la base de datos le asignó al contacto nuevo
     */
    public long insertarContacto(String nombre, String parentesco, String telefono,
                                 double lat, double lon) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaContactos.COL_NOMBRE, nombre);
        valores.put(TablaContactos.COL_PARENTESCO, parentesco);
        valores.put(TablaContactos.COL_TELEFONO, telefono);
        valores.put(TablaContactos.COL_LATITUD, lat);
        valores.put(TablaContactos.COL_LONGITUD, lon);
        valores.put(TablaContactos.COL_SINCRONIZADO, 0);
        return db.insert(TablaContactos.NOMBRE_TABLA, null, valores);
    }

    /**
     * Lee todos los contactos guardados, del más nuevo al más viejo.
     *
     * @return lista de contactos. Cada contacto es un String[] con:
     *         [0] id, [1] nombre, [2] parentesco, [3] teléfono
     */
    public List<String[]> obtenerTodosContactos() {
        List<String[]> lista = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        String[] columnas = {
                TablaContactos._ID,
                TablaContactos.COL_NOMBRE,
                TablaContactos.COL_PARENTESCO,
                TablaContactos.COL_TELEFONO
        };
        Cursor cursor = db.query(
                TablaContactos.NOMBRE_TABLA,
                columnas,
                null, null, null, null,
                TablaContactos._ID + " DESC"
        );
        while (cursor.moveToNext()) {
            String[] fila = new String[]{
                    cursor.getString(0),
                    cursor.getString(1),
                    cursor.getString(2),
                    cursor.getString(3)
            };
            lista.add(fila);
        }
        cursor.close();
        return lista;
    }

    /**
     * Actualiza los datos de un contacto que ya existe.
     *
     * @param id         el id del contacto a cambiar
     * @param nombre     el nombre nuevo
     * @param parentesco el parentesco nuevo
     * @param telefono   el teléfono nuevo
     * @return cuántas filas se cambiaron (0 si no existía ese id)
     */
    public int actualizarContacto(int id, String nombre, String parentesco, String telefono) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaContactos.COL_NOMBRE, nombre);
        valores.put(TablaContactos.COL_PARENTESCO, parentesco);
        valores.put(TablaContactos.COL_TELEFONO, telefono);
        valores.put(TablaContactos.COL_SINCRONIZADO, 0);
        return db.update(
                TablaContactos.NOMBRE_TABLA,
                valores,
                TablaContactos._ID + " = ?",
                new String[]{String.valueOf(id)}
        );
    }

    /**
     * Borra un contacto de la tabla.
     *
     * @param id el id del contacto a borrar
     * @return cuántas filas se borraron (0 si no existía ese id)
     */
    public int eliminarContacto(int id) {
        SQLiteDatabase db = helper.getWritableDatabase();
        return db.delete(
                TablaContactos.NOMBRE_TABLA,
                TablaContactos._ID + " = ?",
                new String[]{String.valueOf(id)}
        );
    }

    /**
     * Busca los contactos que todavía no se mandaron al servidor.
     *
     * @return lista de contactos con sincronizado = 0.
     *         Cada uno es: [0] id, [1] nombre, [2] parentesco, [3] teléfono
     */
    public List<String[]> obtenerContactosSinSincronizar() {
        List<String[]> lista = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaContactos.NOMBRE_TABLA,
                null,
                TablaContactos.COL_SINCRONIZADO + " = ?",
                new String[]{"0"},
                null, null, null
        );
        while (cursor.moveToNext()) {
            String[] fila = new String[]{
                    String.valueOf(cursor.getInt(cursor.getColumnIndexOrThrow(TablaContactos._ID))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaContactos.COL_NOMBRE)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaContactos.COL_PARENTESCO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaContactos.COL_TELEFONO))
            };
            lista.add(fila);
        }
        cursor.close();
        return lista;
    }

    /**
     * Marca un contacto como ya sincronizado para no mandarlo de nuevo.
     *
     * @param id el id del contacto que ya llegó al servidor
     */
    public void marcarContactoSincronizado(int id) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaContactos.COL_SINCRONIZADO, 1);
        db.update(
                TablaContactos.NOMBRE_TABLA,
                valores,
                TablaContactos._ID + " = ?",
                new String[]{String.valueOf(id)}
        );
    }

    // ==================== PERFIL CRUD ====================

    /**
     * Guarda el perfil del usuario con sus datos personales y médicos.
     * Si ya había un perfil lo reemplaza (solo hay uno).
     *
     * @param nombre            nombre completo
     * @param rut               RUT chileno
     * @param celular           número de celular
     * @param correo            correo electrónico
     * @param tipoSangre        tipo de sangre (A+, O-, etc)
     * @param alergias          alergias que tiene
     * @param enfermedades      enfermedades crónicas
     * @param medicamentos      medicamentos que toma seguido
     * @param contactoEmergencia nombre de su contacto de emergencia
     * @param telefonoEmergencia teléfono de su contacto de emergencia
     * @param observaciones     cualquier dato extra útil en una emergencia
     */
    public void guardarPerfil(String nombre, String rut, String celular, String correo,
                              String tipoSangre, String alergias, String enfermedades,
                              String medicamentos, String contactoEmergencia,
                              String telefonoEmergencia, String observaciones) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        // Sin el id fijo cada guardado creaba una fila nueva y al leer
        // salía el perfil viejo, por eso se manda siempre el mismo id
        valores.put(TablaPerfil._ID, TablaPerfil.ID_UNICO);
        valores.put(TablaPerfil.COL_NOMBRE, nombre);
        valores.put(TablaPerfil.COL_RUT, rut);
        valores.put(TablaPerfil.COL_CELULAR, celular);
        valores.put(TablaPerfil.COL_CORREO, correo);
        valores.put(TablaPerfil.COL_TIPO_SANGRE, tipoSangre);
        valores.put(TablaPerfil.COL_ALERGIAS, alergias);
        valores.put(TablaPerfil.COL_ENFERMEDADES, enfermedades);
        valores.put(TablaPerfil.COL_MEDICAMENTOS, medicamentos);
        valores.put(TablaPerfil.COL_CONTACTO_EMERGENCIA, contactoEmergencia);
        valores.put(TablaPerfil.COL_TELEFONO_EMERGENCIA, telefonoEmergencia);
        valores.put(TablaPerfil.COL_OBSERVACIONES, observaciones);
        valores.put(TablaPerfil.COL_SINCRONIZADO, 0);
        db.insertWithOnConflict(TablaPerfil.NOMBRE_TABLA, null, valores,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    /**
     * Lee el perfil guardado.
     *
     * @return un String[] con: [0] nombre, [1] rut, [2] celular, [3] correo,
     *         [4] tipo de sangre, [5] alergias, [6] enfermedades, [7] medicamentos,
     *         [8] contacto de emergencia, [9] teléfono de emergencia, [10] observaciones.
     *         Devuelve null si todavía no hay perfil guardado.
     */
    public String[] obtenerPerfil() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaPerfil.NOMBRE_TABLA,
                null,
                TablaPerfil._ID + " = ?",
                new String[]{String.valueOf(TablaPerfil.ID_UNICO)},
                null, null, null
        );
        String[] resultado = null;
        if (cursor.moveToFirst()) {
            resultado = new String[]{
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_NOMBRE)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_RUT)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_CELULAR)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_CORREO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_TIPO_SANGRE)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_ALERGIAS)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_ENFERMEDADES)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_MEDICAMENTOS)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_CONTACTO_EMERGENCIA)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_TELEFONO_EMERGENCIA)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_OBSERVACIONES))
            };
        }
        cursor.close();
        return resultado;
    }

    /**
     * Marca el perfil como ya sincronizado con el servidor.
     */
    public void marcarPerfilSincronizado() {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaPerfil.COL_SINCRONIZADO, 1);
        db.update(TablaPerfil.NOMBRE_TABLA, valores, null, null);
    }

    // ==================== REPORTES CRUD ====================

    /**
     * Guarda un reporte de incidente (o check-in de seguridad).
     * Se usa desde el mapa, el botón SOS y el sensor de sacudidas.
     *
     * @param tipo        tipo de reporte (Peligro, Albergue, Agua, Ayuda, Seguro, etc)
     * @param descripcion texto que explica el reporte
     * @param lat         latitud donde pasó
     * @param lon         longitud donde pasó
     * @param rutaFoto    ruta de la foto de evidencia, o null si no tiene
     * @return el id que la base de datos le asignó al reporte
     */
    public long insertarReporte(String tipo, String descripcion, double lat, double lon,
                                String rutaFoto) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaReportes.COL_TIPO, tipo);
        valores.put(TablaReportes.COL_DESCRIPCION, descripcion);
        valores.put(TablaReportes.COL_LATITUD, lat);
        valores.put(TablaReportes.COL_LONGITUD, lon);
        valores.put(TablaReportes.COL_FECHA, System.currentTimeMillis());
        valores.put(TablaReportes.COL_RUTA_FOTO, rutaFoto);
        valores.put(TablaReportes.COL_SINCRONIZADO, 0);
        // La clave se crea acá y no al subir: así el reporte tiene la misma
        // clave en este celular, en los que lo reciben por la malla y en Firebase
        valores.put(TablaReportes.COL_FIREBASE_KEY, generarClave());
        return db.insert(TablaReportes.NOMBRE_TABLA, null, valores);
    }

    private static final String CARACTERES_CLAVE =
            "-0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ_abcdefghijklmnopqrstuvwxyz";
    private static final SecureRandom AZAR = new SecureRandom();

    /**
     * Genera una clave única de 20 caracteres parecida a las de push() de Firebase:
     * 8 caracteres con la hora (así quedan ordenadas) y 12 al azar.
     * Se genera sin internet y sin Firebase.
     * @return la clave nueva
     */
    public static String generarClave() {
        char[] clave = new char[20];
        long hora = System.currentTimeMillis();
        for (int i = 7; i >= 0; i--) {
            clave[i] = CARACTERES_CLAVE.charAt((int) (hora % 64));
            hora /= 64;
        }
        for (int i = 8; i < 20; i++) {
            clave[i] = CARACTERES_CLAVE.charAt(AZAR.nextInt(64));
        }
        return new String(clave);
    }

    /**
     * Lee todos los reportes, del más reciente al más viejo.
     *
     * @return lista de reportes. Cada uno es un String[] con:
     *         [0] id, [1] tipo, [2] descripción, [3] latitud, [4] longitud, [5] ruta de foto,
     *         [6] clave de Firebase (null si todavía no se sube)
     */
    public List<String[]> obtenerTodosReportes() {
        List<String[]> lista = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaReportes.NOMBRE_TABLA,
                null, null, null, null, null,
                TablaReportes.COL_FECHA + " DESC"
        );
        while (cursor.moveToNext()) {
            String[] fila = new String[]{
                    String.valueOf(cursor.getInt(cursor.getColumnIndexOrThrow(TablaReportes._ID))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_TIPO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_DESCRIPCION)),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LATITUD))),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LONGITUD))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_RUTA_FOTO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_FIREBASE_KEY))
            };
            lista.add(fila);
        }
        cursor.close();
        return lista;
    }

    /**
     * Borra un reporte de la tabla.
     *
     * @param id el id del reporte a borrar
     * @return cuántas filas se borraron (0 si no existía ese id)
     */
    public int eliminarReporte(int id) {
        SQLiteDatabase db = helper.getWritableDatabase();
        return db.delete(
                TablaReportes.NOMBRE_TABLA,
                TablaReportes._ID + " = ?",
                new String[]{String.valueOf(id)}
        );
    }

    /**
     * Marca un reporte como ya sincronizado con el servidor.
     *
     * @param id el id del reporte que ya se mandó
     */
    public void marcarReporteSincronizado(int id) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaReportes.COL_SINCRONIZADO, 1);
        db.update(
                TablaReportes.NOMBRE_TABLA,
                valores,
                TablaReportes._ID + " = ?",
                new String[]{String.valueOf(id)}
        );
    }

    // ==================== RESPALDO AL SERVIDOR ====================

    /**
     * Lee el perfil solo si todavía no se ha mandado al servidor
     * (sincronizado = 0). Es lo que sube la clase SincronizadorFirebase.
     *
     * @return el perfil en el mismo formato que {@link #obtenerPerfil()},
     *         o null si no hay perfil o ya está sincronizado.
     */
    public String[] obtenerPerfilSinSincronizar() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaPerfil.NOMBRE_TABLA,
                null,
                TablaPerfil.COL_SINCRONIZADO + " = ?",
                new String[]{"0"},
                null, null, null
        );
        String[] resultado = null;
        if (cursor.moveToFirst()) {
            resultado = new String[]{
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_NOMBRE)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_RUT)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_CELULAR)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_CORREO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_TIPO_SANGRE)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_ALERGIAS)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_ENFERMEDADES)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_MEDICAMENTOS)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_CONTACTO_EMERGENCIA)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_TELEFONO_EMERGENCIA)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaPerfil.COL_OBSERVACIONES))
            };
        }
        cursor.close();
        return resultado;
    }

    /**
     * Busca los contactos que todavía no se mandaron al servidor,
     * con todas sus columnas (para el respaldo completo).
     *
     * @return lista de contactos pendientes. Cada uno es:
     *         [0] id, [1] nombre, [2] parentesco, [3] teléfono,
     *         [4] latitud, [5] longitud
     */
    public List<String[]> obtenerContactosSinSincronizarCompletos() {
        List<String[]> lista = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaContactos.NOMBRE_TABLA,
                null,
                TablaContactos.COL_SINCRONIZADO + " = ?",
                new String[]{"0"},
                null, null, null
        );
        while (cursor.moveToNext()) {
            String[] fila = new String[]{
                    String.valueOf(cursor.getInt(cursor.getColumnIndexOrThrow(TablaContactos._ID))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaContactos.COL_NOMBRE)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaContactos.COL_PARENTESCO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaContactos.COL_TELEFONO)),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaContactos.COL_LATITUD))),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaContactos.COL_LONGITUD)))
            };
            lista.add(fila);
        }
        cursor.close();
        return lista;
    }

    /**
     * Busca los reportes que todavía no se mandaron al servidor,
     * con todas sus columnas (para el respaldo completo).
     *
     * @return lista de reportes pendientes. Cada uno es:
     *         [0] id, [1] tipo, [2] descripción, [3] latitud, [4] longitud,
     *         [5] ruta de foto, [6] fecha (milisegundos),
     *         [7] clave de Firebase (null si todavía no tiene),
     *         [8] "1" si llegó por la red mallada
     */
    public List<String[]> obtenerReportesSinSincronizar() {
        List<String[]> lista = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaReportes.NOMBRE_TABLA,
                null,
                TablaReportes.COL_SINCRONIZADO + " = ?",
                new String[]{"0"},
                null, null, null
        );
        while (cursor.moveToNext()) {
            String[] fila = new String[]{
                    String.valueOf(cursor.getInt(cursor.getColumnIndexOrThrow(TablaReportes._ID))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_TIPO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_DESCRIPCION)),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LATITUD))),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LONGITUD))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_RUTA_FOTO)),
                    String.valueOf(cursor.getLong(cursor.getColumnIndexOrThrow(TablaReportes.COL_FECHA))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_FIREBASE_KEY)),
                    String.valueOf(cursor.getInt(cursor.getColumnIndexOrThrow(TablaReportes.COL_DE_MALLA)))
            };
            lista.add(fila);
        }
        cursor.close();
        return lista;
    }

    /**
     * Guarda la clave que generó Firebase con push().getKey() para un reporte.
     * Se guarda antes de subirlo: si la subida falla, el próximo intento
     * reutiliza la misma clave y no se crea un reporte duplicado.
     *
     * @param id    el id local del reporte
     * @param clave la clave de Firebase
     */
    public void guardarClaveFirebase(int id, String clave) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaReportes.COL_FIREBASE_KEY, clave);
        db.update(
                TablaReportes.NOMBRE_TABLA,
                valores,
                TablaReportes._ID + " = ?",
                new String[]{String.valueOf(id)}
        );
    }

    // ==================== RED MALLADA ====================

    /**
     * Revisa si ya tenemos un reporte con esa clave. La red mallada lo usa
     * para no guardar ni reenviar dos veces el mismo mensaje.
     *
     * @param clave la clave única del reporte (la misma que se usa en Firebase)
     * @return true si ya existe en este celular
     */
    public boolean existeReporteConClave(String clave) {
        SQLiteDatabase db = helper.getReadableDatabase();
        return DatabaseUtils.queryNumEntries(db, TablaReportes.NOMBRE_TABLA,
                TablaReportes.COL_FIREBASE_KEY + " = ?", new String[]{clave}) > 0;
    }

    /**
     * Guarda un reporte que llegó desde otro celular por la red mallada.
     * Queda con sincronizado = 0: si este celular tiene internet lo sube
     * a Firebase (así funciona de "puente" para el que no tiene señal).
     *
     * @return el id local, o -1 si ya existía esa clave
     */
    public long insertarReporteDeMalla(String clave, String tipo, String descripcion,
                                       double lat, double lon, long fecha, int saltos) {
        if (existeReporteConClave(clave)) return -1;
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues valores = new ContentValues();
        valores.put(TablaReportes.COL_TIPO, tipo);
        valores.put(TablaReportes.COL_DESCRIPCION, descripcion);
        valores.put(TablaReportes.COL_LATITUD, lat);
        valores.put(TablaReportes.COL_LONGITUD, lon);
        valores.put(TablaReportes.COL_FECHA, fecha);
        valores.put(TablaReportes.COL_SINCRONIZADO, 0);
        valores.put(TablaReportes.COL_FIREBASE_KEY, clave);
        valores.put(TablaReportes.COL_DE_MALLA, 1);
        valores.put(TablaReportes.COL_SALTOS, saltos);
        return db.insert(TablaReportes.NOMBRE_TABLA, null, valores);
    }

    /**
     * Reportes públicos recientes que se comparten con un celular que se
     * acaba de conectar a la malla (así le llegan aunque no estuviera cerca
     * cuando se crearon). Solo los que ya tienen clave.
     *
     * @param desde fecha mínima en milisegundos
     * @param maximo cuántos como máximo
     * @return cada uno es [0] clave, [1] tipo, [2] descripción, [3] lat, [4] lon,
     *         [5] fecha, [6] saltos que le quedan
     */
    public List<String[]> obtenerReportesParaMalla(long desde, int maximo) {
        List<String[]> lista = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor cursor = db.query(
                TablaReportes.NOMBRE_TABLA,
                null,
                TablaReportes.COL_FIREBASE_KEY + " IS NOT NULL AND " + TablaReportes.COL_FECHA + " >= ?",
                new String[]{String.valueOf(desde)},
                null, null,
                TablaReportes.COL_FECHA + " DESC",
                String.valueOf(maximo)
        );
        while (cursor.moveToNext()) {
            lista.add(new String[]{
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_FIREBASE_KEY)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_TIPO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_DESCRIPCION)),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LATITUD))),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LONGITUD))),
                    String.valueOf(cursor.getLong(cursor.getColumnIndexOrThrow(TablaReportes.COL_FECHA))),
                    String.valueOf(cursor.getInt(cursor.getColumnIndexOrThrow(TablaReportes.COL_SALTOS)))
            });
        }
        cursor.close();
        return lista;
    }

    /**
     * Lee un reporte por su id local.
     * @return [0] tipo, [1] descripción, [2] lat, [3] lon, [4] fecha, [5] clave, o null
     */
    public String[] obtenerReporte(long id) {
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor cursor = db.query(TablaReportes.NOMBRE_TABLA, null,
                TablaReportes._ID + " = ?", new String[]{String.valueOf(id)},
                null, null, null)) {
            if (!cursor.moveToFirst()) return null;
            return new String[]{
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_TIPO)),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_DESCRIPCION)),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LATITUD))),
                    String.valueOf(cursor.getDouble(cursor.getColumnIndexOrThrow(TablaReportes.COL_LONGITUD))),
                    String.valueOf(cursor.getLong(cursor.getColumnIndexOrThrow(TablaReportes.COL_FECHA))),
                    cursor.getString(cursor.getColumnIndexOrThrow(TablaReportes.COL_FIREBASE_KEY))
            };
        }
    }
}
