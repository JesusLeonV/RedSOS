package com.example.redsos.malla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Simula varios celulares SIN internet conectados entre ellos para probar
 * que un SOS salta de uno en uno hasta llegar lejos.
 * En vez de Bluetooth se usa un "aire" falso que entrega los bytes
 * directo al celular de destino. Usa Robolectric solo por org.json.
 */
@RunWith(AndroidJUnit4.class)
public class NodoMallaTest {

    /** Simula el aire: entrega los bytes al nodo vecino y cuenta los envíos. */
    private Map<String, NodoMalla> celulares;
    private Map<String, AlmacenMemoria> almacenes;
    private int enviosTotales;

    @Before
    public void preparar() {
        celulares = new HashMap<>();
        almacenes = new HashMap<>();
        enviosTotales = 0;
    }

    private NodoMalla crearCelular(String nombre) {
        AlmacenMemoria almacen = new AlmacenMemoria();
        NodoMalla nodo = new NodoMalla((vecino, datos) -> {
            enviosTotales++;
            celulares.get(vecino).recibir(nombre, datos);
        }, almacen);
        celulares.put(nombre, nodo);
        almacenes.put(nombre, almacen);
        return nodo;
    }

    /** Conecta dos celulares que están cerca (como onConnectionResult en los dos lados). */
    private void conectar(String a, String b) {
        celulares.get(a).vecinoConectado(b);
        celulares.get(b).vecinoConectado(a);
    }

    private MensajeMalla sos(String clave) {
        return new MensajeMalla(clave, "SOS general", "Emergencia reportada",
                -20.2148, -70.1524, 1_700_000_000_000L, MensajeMalla.MAX_SALTOS);
    }

    /** El celular crea un reporte propio y lo manda (como RedMalla.compartirReporte). */
    private void reportar(String celular, MensajeMalla m) {
        almacenes.get(celular).guardarPropio(m);
        celulares.get(celular).difundir(m);
    }

    // ===================================================================

    @Test
    public void sos_llega_a_un_celular_que_no_esta_al_alcance_pasando_por_otros() {
        // A — B — C — D : A y D están lejos, solo se conectan los de al lado
        for (String c : new String[]{"A", "B", "C", "D"}) crearCelular(c);
        conectar("A", "B");
        conectar("B", "C");
        conectar("C", "D");

        reportar("A", sos("clave-sos-0001"));

        assertTrue("B lo recibe directo", almacenes.get("B").tiene("clave-sos-0001"));
        assertTrue("C lo recibe por B", almacenes.get("C").tiene("clave-sos-0001"));
        assertTrue("D lo recibe por B y C", almacenes.get("D").tiene("clave-sos-0001"));
        assertEquals("Emergencia reportada", almacenes.get("D").obtener("clave-sos-0001").descripcion);
    }

    @Test
    public void en_un_triangulo_el_mensaje_no_da_vueltas_para_siempre() {
        // A, B y C se ven todos con todos: hay un ciclo
        for (String c : new String[]{"A", "B", "C"}) crearCelular(c);
        conectar("A", "B");
        conectar("B", "C");
        conectar("A", "C");

        reportar("A", sos("clave-sos-0002"));

        assertEquals(1, almacenes.get("B").cantidad());
        assertEquals(1, almacenes.get("C").cantidad());
        // A lo manda a B y C (2), B y C se lo reenvían al otro (2) y ahí para
        assertEquals(4, enviosTotales);
    }

    @Test
    public void el_mensaje_deja_de_saltar_cuando_se_le_acaban_los_saltos() {
        // Cadena de 8 celulares: con 5 saltos llega hasta el 7º (G) y no al 8º (H)
        String[] cadena = {"A", "B", "C", "D", "E", "F", "G", "H"};
        for (String c : cadena) crearCelular(c);
        for (int i = 0; i < cadena.length - 1; i++) conectar(cadena[i], cadena[i + 1]);

        reportar("A", sos("clave-sos-0003"));

        assertTrue(almacenes.get("G").tiene("clave-sos-0003"));
        assertFalse(almacenes.get("H").tiene("clave-sos-0003"));
    }

    @Test
    public void un_celular_que_llega_despues_recibe_los_reportes_recientes() {
        crearCelular("A");
        crearCelular("B");
        crearCelular("C");
        conectar("A", "B");
        // A manda el SOS cuando C todavía no estaba cerca
        reportar("A", sos("clave-sos-0004"));
        assertFalse(almacenes.get("C").tiene("clave-sos-0004"));

        // C llega (por ejemplo un rescatista caminando) y se conecta con B
        conectar("B", "C");

        assertTrue("B le pasa lo que tenía guardado", almacenes.get("C").tiene("clave-sos-0004"));
    }

    @Test
    public void sin_vecinos_no_se_pierde_y_sale_cuando_alguien_se_conecta() {
        crearCelular("A");
        crearCelular("B");
        reportar("A", sos("clave-sos-0005")); // nadie cerca

        conectar("A", "B");

        assertTrue(almacenes.get("B").tiene("clave-sos-0005"));
    }

    @Test
    public void datos_basura_o_maliciosos_se_ignoran() {
        NodoMalla a = crearCelular("A");
        crearCelular("B");
        conectar("A", "B");

        assertFalse(a.recibir("B", "hola".getBytes(StandardCharsets.UTF_8)));
        assertFalse(a.recibir("B", null));
        assertFalse(a.recibir("B", new byte[5000]));
        // latitud imposible
        MensajeMalla malo = new MensajeMalla("clave-sos-0006", "SOS", "", 500, 0, 1, 3);
        assertFalse(a.recibir("B", malo.aBytes()));
        assertEquals(0, almacenes.get("A").cantidad());
    }

    @Test
    public void mensaje_se_puede_leer_de_vuelta_igual() {
        MensajeMalla m = sos("clave-sos-0007");
        MensajeMalla leido = MensajeMalla.desdeBytes(m.aBytes());
        assertEquals(m.clave, leido.clave);
        assertEquals(m.tipo, leido.tipo);
        assertEquals(m.lat, leido.lat, 0);
        assertEquals(m.lon, leido.lon, 0);
        assertEquals(m.fecha, leido.fecha);
        assertEquals(m.saltos, leido.saltos);
        assertTrue("un SOS pesa poco, cabe sin problema por Bluetooth", m.aBytes().length < 300);
    }

    @Test
    public void mensaje_con_demasiados_saltos_o_tipo_largo_es_invalido() {
        assertNull(MensajeMalla.desdeBytes(new MensajeMalla("clave-sos-0008", "SOS", "", 0, 0, 1, 99).aBytes()));
        String largo = new String(new char[41]).replace('\0', 'x');
        assertNull(MensajeMalla.desdeBytes(new MensajeMalla("clave-sos-0008", largo, "", 0, 0, 1, 2).aBytes()));
        assertNull(MensajeMalla.desdeBytes(new MensajeMalla("../../hack", "SOS", "", 0, 0, 1, 2).aBytes()));
    }

    // ===================================================================

    /** Almacén en memoria con la misma regla que AlmacenSQLite (guarda saltos - 1). */
    static class AlmacenMemoria implements NodoMalla.Almacen {
        private final Map<String, MensajeMalla> datos = new LinkedHashMap<>();

        void guardarPropio(MensajeMalla m) {
            datos.put(m.clave, m);
        }

        boolean tiene(String clave) {
            return datos.containsKey(clave);
        }

        MensajeMalla obtener(String clave) {
            return datos.get(clave);
        }

        int cantidad() {
            return datos.size();
        }

        @Override
        public boolean yaExiste(String clave) {
            return datos.containsKey(clave);
        }

        @Override
        public boolean guardarRecibido(MensajeMalla m) {
            if (datos.containsKey(m.clave)) return false;
            datos.put(m.clave, m.siguienteSalto());
            return true;
        }

        @Override
        public List<MensajeMalla> recientes() {
            List<MensajeMalla> lista = new ArrayList<>();
            for (MensajeMalla m : datos.values()) if (m.saltos >= 0) lista.add(m);
            return lista;
        }
    }
}
