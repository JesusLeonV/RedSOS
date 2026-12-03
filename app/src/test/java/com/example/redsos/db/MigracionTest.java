package com.example.redsos.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Prueba que actualizar la app desde la base versión 3 no borre los datos
 * (antes onUpgrade hacía DROP TABLE) y que las migraciones 4, 5 y 6 funcionen.
 */
@RunWith(AndroidJUnit4.class)
public class MigracionTest {

    private Context ctx;

    @Before
    public void preparar() {
        ctx = ApplicationProvider.getApplicationContext();
        RedSOSDbHelper.reiniciarParaPruebas();
        ctx.deleteDatabase("redsos.db");
    }

    @After
    public void limpiar() {
        RedSOSDbHelper.reiniciarParaPruebas();
    }

    @Test
    public void migrar_de_v3_a_v6_conserva_los_datos() {
        crearBaseVersion3();

        RedSOSDb db = new RedSOSDb(ctx); // al abrirla corre onUpgrade 3 -> 6

        // Los contactos y reportes siguen ahí
        assertEquals(1, db.obtenerTodosContactos().size());
        assertEquals("Ana", db.obtenerTodosContactos().get(0)[1]);
        assertEquals(1, db.obtenerTodosReportes().size());
        assertEquals("Peligro", db.obtenerTodosReportes().get(0)[1]);

        // v4: de los dos perfiles duplicados queda solo el más nuevo, con id 1
        SQLiteDatabase sql = RedSOSDbHelper.get(ctx).getReadableDatabase();
        assertEquals(1, DatabaseUtils.queryNumEntries(sql, ContratoRedSOS.TablaPerfil.NOMBRE_TABLA));
        String[] perfil = db.obtenerPerfil();
        assertNotNull(perfil);
        assertEquals("Perfil nuevo", perfil[0]);

        // v5: existe la columna firebase_key
        assertTrue(tieneColumna(sql, "reportes", "firebase_key"));
        // v6: columnas de la red mallada
        assertTrue(tieneColumna(sql, "reportes", "de_malla"));
        assertTrue(tieneColumna(sql, "reportes", "saltos"));
        assertEquals(6, sql.getVersion());
    }

    /** Arma a mano una base como la que tenían los celulares con la versión 3. */
    private void crearBaseVersion3() {
        SQLiteDatabase sql = SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath("redsos.db"), null);
        sql.execSQL(ContratoRedSOS.TablaContactos.CREAR_TABLA);
        sql.execSQL(ContratoRedSOS.TablaPerfil.CREAR_TABLA);
        sql.execSQL("CREATE TABLE reportes (_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "tipo TEXT NOT NULL, descripcion TEXT, latitud REAL NOT NULL, "
                + "longitud REAL NOT NULL, fecha INTEGER, ruta_foto TEXT, "
                + "sincronizado INTEGER DEFAULT 0)");

        sql.execSQL("INSERT INTO contactos (nombre, parentesco, telefono) VALUES ('Ana', 'Madre', '912345678')");
        sql.execSQL("INSERT INTO reportes (tipo, descripcion, latitud, longitud, fecha) "
                + "VALUES ('Peligro', 'x', -20.2, -70.1, 1)");
        // el error antiguo: cada guardado creaba otra fila de perfil
        sql.execSQL("INSERT INTO perfil (_id, nombre) VALUES (1, 'Perfil viejo')");
        sql.execSQL("INSERT INTO perfil (_id, nombre) VALUES (2, 'Perfil nuevo')");

        sql.setVersion(3);
        sql.close();
    }

    private boolean tieneColumna(SQLiteDatabase sql, String tabla, String columna) {
        try (Cursor c = sql.rawQuery("PRAGMA table_info(" + tabla + ")", null)) {
            while (c.moveToNext()) {
                if (columna.equals(c.getString(c.getColumnIndexOrThrow("name")))) return true;
            }
        }
        return false;
    }
}
