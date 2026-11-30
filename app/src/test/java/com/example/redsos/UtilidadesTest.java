package com.example.redsos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Pruebas de métodos que no dependen de Android (corren con JUnit normal).
 */
public class UtilidadesTest {

    // ===== contactos.formatearTelefono =====

    @Test
    public void celular_chileno_sin_codigo_se_le_agrega_56() {
        assertEquals("+56912345678", contactos.formatearTelefono("912345678"));
        assertEquals("+56912345678", contactos.formatearTelefono("9 1234 5678"));
        assertEquals("+56912345678", contactos.formatearTelefono("9-1234-5678"));
    }

    @Test
    public void numero_con_56_sin_mas_no_se_duplica() {
        // Este era el error: quedaba +5656912345678
        assertEquals("+56912345678", contactos.formatearTelefono("56912345678"));
    }

    @Test
    public void numero_con_mas_queda_igual() {
        assertEquals("+56912345678", contactos.formatearTelefono("+56 9 1234 5678"));
        assertEquals("+5491112345678", contactos.formatearTelefono("+54 9 11 1234-5678"));
    }

    @Test
    public void numeros_de_emergencia_quedan_igual() {
        assertEquals("131", contactos.formatearTelefono("131"));
        assertEquals("132", contactos.formatearTelefono("132"));
        assertEquals("133", contactos.formatearTelefono("133"));
    }

    @Test
    public void telefono_null_no_se_cae() {
        assertEquals("", contactos.formatearTelefono(null));
    }

    // ===== MiUbicacion.notaPrecision =====

    @Test
    public void nota_de_ubicacion_aproximada() {
        assertEquals("", MiUbicacion.notaPrecision(true));
        assertTrue(MiUbicacion.notaPrecision(false).contains("aproximada"));
    }

    // ===== SincronizadorFirebase.esCheckinPrivado =====

    @Test
    public void los_estoy_bien_son_privados_y_los_sos_publicos() {
        assertTrue(SincronizadorFirebase.esCheckinPrivado("Seguro"));
        assertTrue(SincronizadorFirebase.esCheckinPrivado("Estoy bien"));
        assertFalse(SincronizadorFirebase.esCheckinPrivado("Atrapado"));
        assertFalse(SincronizadorFirebase.esCheckinPrivado("Peligro"));
        assertFalse(SincronizadorFirebase.esCheckinPrivado("Necesito ayuda"));
    }
}
