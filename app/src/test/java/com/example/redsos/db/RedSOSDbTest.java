package com.example.redsos.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.DatabaseUtils;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * Pruebas del CRUD de SQLite (RedSOSDb) con Robolectric, que corre
 * SQLite de verdad en el computador sin necesitar un celular.
 */
@RunWith(AndroidJUnit4.class)
public class RedSOSDbTest {

    private Context ctx;
    private RedSOSDb db;

    @Before
    public void preparar() {
        ctx = ApplicationProvider.getApplicationContext();
        RedSOSDbHelper.reiniciarParaPruebas();
        ctx.deleteDatabase("redsos.db");
        db = new RedSOSDb(ctx);
    }

    @After
    public void limpiar() {
        RedSOSDbHelper.reiniciarParaPruebas();
    }

    // ==================== CONTACTOS: las 4 operaciones CRUD ====================

    @Test
    public void contacto_crear_y_leer() {
        long id = db.insertarContacto("Ana", "Madre", "912345678", 0, 0);

        assertTrue("el id debe ser positivo", id > 0);
        List<String[]> lista = db.obtenerTodosContactos();
        assertEquals(1, lista.size());
        assertEquals("Ana", lista.get(0)[1]);
        assertEquals("Madre", lista.get(0)[2]);
        assertEquals("912345678", lista.get(0)[3]);
    }

    @Test
    public void contacto_actualizar() {
        int id = (int) db.insertarContacto("Ana", "Madre", "912345678", 0, 0);

        int filas = db.actualizarContacto(id, "Ana María", "Madre", "987654321");

        assertEquals(1, filas);
        String[] c = db.obtenerTodosContactos().get(0);
        assertEquals("Ana María", c[1]);
        assertEquals("987654321", c[3]);
    }

    @Test
    public void contacto_eliminar() {
        int id = (int) db.insertarContacto("Ana", "Madre", "912345678", 0, 0);
        db.insertarContacto("Luis", "Hermano", "911111111", 0, 0);

        assertEquals(1, db.eliminarContacto(id));
        List<String[]> lista = db.obtenerTodosContactos();
        assertEquals(1, lista.size());
        assertEquals("Luis", lista.get(0)[1]);
    }

    @Test
    public void contacto_eliminar_id_inexistente_no_borra_nada() {
        db.insertarContacto("Ana", "Madre", "912345678", 0, 0);
        assertEquals(0, db.eliminarContacto(9999));
        assertEquals(1, db.obtenerTodosContactos().size());
    }

    @Test
    public void contacto_texto_con_comillas_no_rompe_la_consulta() {
        // Si las consultas concatenaran texto, esto sería una inyección SQL
        String raro = "Robert'); DROP TABLE contactos;--";
        db.insertarContacto(raro, "x", "123", 0, 0);
        assertEquals(raro, db.obtenerTodosContactos().get(0)[1]);
    }

    @Test
    public void contacto_editado_vuelve_a_quedar_pendiente_de_sincronizar() {
        int id = (int) db.insertarContacto("Ana", "Madre", "912345678", 0, 0);
        db.marcarContactoSincronizado(id);
        assertTrue(db.obtenerContactosSinSincronizarCompletos().isEmpty());

        db.actualizarContacto(id, "Ana", "Madre", "900000000");

        assertEquals(1, db.obtenerContactosSinSincronizarCompletos().size());
    }

    // ==================== PERFIL ====================

    @Test
    public void perfil_sin_guardar_es_null() {
        assertNull(db.obtenerPerfil());
    }

    @Test
    public void perfil_guardar_dos_veces_deja_una_sola_fila_con_lo_ultimo() {
        guardarPerfil("Jesús", "A+");
        guardarPerfil("Jesús León", "O-");

        String[] perfil = db.obtenerPerfil();
        assertNotNull(perfil);
        assertEquals("Jesús León", perfil[0]);
        assertEquals("O-", perfil[4]);
        assertEquals(1, contarFilas(ContratoRedSOS.TablaPerfil.NOMBRE_TABLA));
    }

    @Test
    public void perfil_se_marca_sincronizado() {
        guardarPerfil("Jesús", "A+");
        assertNotNull(db.obtenerPerfilSinSincronizar());

        db.marcarPerfilSincronizado();
        assertNull(db.obtenerPerfilSinSincronizar());

        guardarPerfil("Jesús", "B+");
        assertNotNull("al editar debe volver a subirse", db.obtenerPerfilSinSincronizar());
    }

    // ==================== REPORTES ====================

    @Test
    public void reporte_crear_leer_y_eliminar() {
        int id = (int) db.insertarReporte("Peligro", "Muro caído", -20.21, -70.15, null);

        List<String[]> lista = db.obtenerTodosReportes();
        assertEquals(1, lista.size());
        assertEquals("Peligro", lista.get(0)[1]);
        assertEquals(-20.21, Double.parseDouble(lista.get(0)[3]), 0.00001);
        assertEquals("la clave se crea al guardar (sirve para la malla y Firebase)",
                20, lista.get(0)[6].length());

        assertEquals(1, db.eliminarReporte(id));
        assertTrue(db.obtenerTodosReportes().isEmpty());
    }

    @Test
    public void reporte_guarda_clave_firebase_y_se_sincroniza() {
        int id = (int) db.insertarReporte("Ayuda", "x", 1, 2, "/fotos/a.jpg");

        db.guardarClaveFirebase(id, "-Nabc123"); // reemplaza la que se generó al guardar
        String[] pendiente = db.obtenerReportesSinSincronizar().get(0);
        assertEquals("-Nabc123", pendiente[7]);
        assertEquals("/fotos/a.jpg", pendiente[5]);

        db.marcarReporteSincronizado(id);
        assertTrue(db.obtenerReportesSinSincronizar().isEmpty());
        assertEquals("-Nabc123", db.obtenerTodosReportes().get(0)[6]);
    }

    // ==================== utilidades ====================

    private void guardarPerfil(String nombre, String sangre) {
        db.guardarPerfil(nombre, "12.345.678-9", "912345678", "a@b.cl", sangre,
                "Ninguna", "", "", "Ana", "911111111", "");
    }

    private long contarFilas(String tabla) {
        return DatabaseUtils.queryNumEntries(RedSOSDbHelper.get(ctx).getReadableDatabase(), tabla);
    }
}
