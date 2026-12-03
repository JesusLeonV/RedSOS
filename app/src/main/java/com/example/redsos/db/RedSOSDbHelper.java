package com.example.redsos.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.VisibleForTesting;

/**
 * RedSOSDbHelper crea y mantiene la base de datos SQLite de la app.
 * Extiende de SQLiteOpenHelper, que es la clase de Android para esto.
 *
 * onCreate() corre la primera vez que la app usa la base de datos y crea las tablas.
 * onUpgrade() corre cuando subimos VERSION: borra las tablas viejas y las crea de nuevo.
 *
 * Es un singleton: siempre se usa la misma instancia para no abrir la
 * base de datos varias veces.
 */
public class RedSOSDbHelper extends SQLiteOpenHelper {

    private static final String NOMBRE_DB = "redsos.db";

    // Si cambiamos las tablas hay que subir este número para que corra onUpgrade()
    private static final int VERSION = 6;

    private static RedSOSDbHelper instancia;

    /**
     * Devuelve siempre la misma instancia del helper.
     * Es synchronized porque la pantalla y el hilo de sincronización con
     * Firebase pueden pedirla al mismo tiempo y crear dos instancias.
     * @param context el contexto de la app
     * @return la instancia única de RedSOSDbHelper
     */
    public static synchronized RedSOSDbHelper get(Context context) {
        if (instancia == null) {
            instancia = new RedSOSDbHelper(context.getApplicationContext());
        }
        return instancia;
    }

    /**
     * Cierra la base y olvida la instancia. Solo se usa en las pruebas
     * para que cada prueba parta con una base nueva.
     */
    @VisibleForTesting
    static synchronized void reiniciarParaPruebas() {
        if (instancia != null) {
            instancia.close();
            instancia = null;
        }
    }

    private RedSOSDbHelper(Context context) {
        super(context, NOMBRE_DB, null, VERSION);
    }

    /**
     * Se ejecuta la primera vez que se abre la base de datos.
     * Crea las 3 tablas del contrato.
     * @param db la base de datos recién creada
     */
    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(ContratoRedSOS.TablaContactos.CREAR_TABLA);
        db.execSQL(ContratoRedSOS.TablaPerfil.CREAR_TABLA);
        db.execSQL(ContratoRedSOS.TablaReportes.CREAR_TABLA);
    }

    /**
     * Se ejecuta cuando VERSION es más grande que la que tenía el celular.
     * Antes borraba todo, pero en una app de emergencia perder los contactos
     * y la ficha médica por una actualización es grave, así que ahora
     * se migra paso a paso conservando los datos.
     * Solo las versiones muy antiguas (menos de 3), que tenían otras columnas,
     * se recrean desde cero.
     *
     * @param db la base de datos a actualizar
     * @param oldVersion la versión que tenía antes
     * @param newVersion la versión nueva
     */
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 3) {
            recrearTablas(db);
            return;
        }
        if (oldVersion < 4) {
            dejarUnSoloPerfil(db);
        }
        if (oldVersion < 5) {
            // v5: clave de Firebase en reportes (no se pierde ningún dato)
            db.execSQL(ContratoRedSOS.TablaReportes.AGREGAR_COL_FIREBASE_KEY);
        }
        if (oldVersion < 6) {
            // v6: datos para la red mallada (de dónde vino y cuántos saltos le quedan)
            db.execSQL(ContratoRedSOS.TablaReportes.AGREGAR_COL_DE_MALLA);
            db.execSQL(ContratoRedSOS.TablaReportes.AGREGAR_COL_SALTOS);
        }
    }

    /**
     * Borra y vuelve a crear las tablas. Solo se usa para versiones
     * antiguas que ya no son compatibles.
     * @param db la base de datos
     */
    private void recrearTablas(SQLiteDatabase db) {
        db.execSQL("DROP TABLE IF EXISTS " + ContratoRedSOS.TablaContactos.NOMBRE_TABLA);
        db.execSQL("DROP TABLE IF EXISTS " + ContratoRedSOS.TablaPerfil.NOMBRE_TABLA);
        db.execSQL("DROP TABLE IF EXISTS " + ContratoRedSOS.TablaReportes.NOMBRE_TABLA);
        onCreate(db);
    }

    /**
     * Migración a la versión 4: por un error antiguo el perfil se guardaba
     * en varias filas. Se deja solo la más nueva (la última que guardó
     * el usuario) y se le pone el id fijo {@link ContratoRedSOS.TablaPerfil#ID_UNICO}.
     * Se marca sin sincronizar para que el respaldo suba la versión correcta.
     * @param db la base de datos
     */
    private void dejarUnSoloPerfil(SQLiteDatabase db) {
        String tabla = ContratoRedSOS.TablaPerfil.NOMBRE_TABLA;
        String id = ContratoRedSOS.TablaPerfil._ID;
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM " + tabla + " WHERE " + id
                    + " <> (SELECT MAX(" + id + ") FROM " + tabla + ")");
            db.execSQL("UPDATE " + tabla + " SET " + id + " = "
                    + ContratoRedSOS.TablaPerfil.ID_UNICO + ", "
                    + ContratoRedSOS.TablaPerfil.COL_SINCRONIZADO + " = 0");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
