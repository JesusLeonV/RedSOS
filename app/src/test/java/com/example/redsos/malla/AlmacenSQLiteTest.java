package com.example.redsos.malla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.redsos.db.RedSOSDb;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * Prueba que lo que llega por la malla se guarde en SQLite, quede
 * pendiente para subirlo a Firebase (este celular hace de puente)
 * y que los "estoy bien" privados nunca salgan por la malla.
 */
@RunWith(AndroidJUnit4.class)
public class AlmacenSQLiteTest {

    private Context ctx;
    private RedSOSDb db;
    private AlmacenSQLite almacen;

    @Before
    public void preparar() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        // misma limpieza que RedSOSDbTest (el método es package-private en db)
        java.lang.reflect.Method m = Class.forName("com.example.redsos.db.RedSOSDbHelper")
                .getDeclaredMethod("reiniciarParaPruebas");
        m.setAccessible(true);
        m.invoke(null);
        ctx.deleteDatabase("redsos.db");
        db = new RedSOSDb(ctx);
        almacen = new AlmacenSQLite(ctx);
    }

    @Test
    public void reporte_recibido_queda_guardado_y_pendiente_de_subir() {
        long ahora = System.currentTimeMillis();
        MensajeMalla m = new MensajeMalla("-NclaveRecibida01", "Atrapado", "Emergencia reportada",
                -20.2, -70.1, ahora, 5);

        assertTrue(almacen.guardarRecibido(m));
        assertTrue(almacen.yaExiste("-NclaveRecibida01"));
        assertFalse("la segunda vez se ignora", almacen.guardarRecibido(m));

        List<String[]> pendientes = db.obtenerReportesSinSincronizar();
        assertEquals(1, pendientes.size());
        assertEquals("Atrapado", pendientes.get(0)[1]);
        assertTrue(pendientes.get(0)[2].endsWith(AlmacenSQLite.TEXTO_MALLA));
        assertEquals("-NclaveRecibida01", pendientes.get(0)[7]);
        assertEquals("marcado como llegado por la malla", "1", pendientes.get(0)[8]);
    }

    @Test
    public void reporte_propio_tiene_clave_y_se_comparte_con_todos_los_saltos() {
        db.insertarReporte("Peligro", "Muro caído", -20.2, -70.1, null);

        List<MensajeMalla> recientes = almacen.recientes();
        assertEquals(1, recientes.size());
        assertEquals(MensajeMalla.MAX_SALTOS, recientes.get(0).saltos);
        assertEquals(20, recientes.get(0).clave.length());
    }

    @Test
    public void estoy_bien_no_sale_por_la_malla() {
        db.insertarReporte("Seguro", "Estoy bien", -20.2, -70.1, null);
        assertTrue(almacen.recientes().isEmpty());
    }

    @Test
    public void recibido_se_reenvia_con_un_salto_menos() {
        almacen.guardarRecibido(new MensajeMalla("-NclaveRecibida02", "Herido", "",
                1, 2, System.currentTimeMillis(), 3));
        assertEquals(2, almacen.recientes().get(0).saltos);
    }

    @Test
    public void claves_generadas_no_se_repiten() {
        java.util.Set<String> claves = new java.util.HashSet<>();
        for (int i = 0; i < 1000; i++) claves.add(RedSOSDb.generarClave());
        assertEquals(1000, claves.size());
    }
}
