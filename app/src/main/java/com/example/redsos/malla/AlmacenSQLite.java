package com.example.redsos.malla;

import android.content.Context;

import com.example.redsos.db.RedSOSDb;

import java.util.ArrayList;
import java.util.List;

/**
 * Guarda en SQLite los reportes que llegan por la red mallada.
 * En la columna saltos queda cuántos saltos le quedan al reenviarlo
 * desde este celular.
 */
public class AlmacenSQLite implements NodoMalla.Almacen {

    /** A un vecino nuevo se le pasan los reportes de las últimas 24 horas. */
    static final long VENTANA_MS = 24L * 60 * 60 * 1000;
    static final int MAXIMO_A_COMPARTIR = 50;
    static final String TEXTO_MALLA = " · vía red SOS sin internet";

    private final RedSOSDb db;

    public AlmacenSQLite(Context contexto) {
        this.db = new RedSOSDb(contexto);
    }

    @Override
    public boolean yaExiste(String clave) {
        return db.existeReporteConClave(clave);
    }

    @Override
    public boolean guardarRecibido(MensajeMalla m) {
        // Se marca en la descripción para que en el mapa se vea que llegó por la malla
        String descripcion = m.descripcion.endsWith(TEXTO_MALLA) ? m.descripcion
                : recortar(m.descripcion + TEXTO_MALLA, MensajeMalla.LARGO_MAX_DESCRIPCION);
        return db.insertarReporteDeMalla(m.clave, m.tipo, descripcion,
                m.lat, m.lon, m.fecha, m.saltos - 1) > 0;
    }

    @Override
    public List<MensajeMalla> recientes() {
        List<MensajeMalla> lista = new ArrayList<>();
        long desde = System.currentTimeMillis() - VENTANA_MS;
        for (String[] r : db.obtenerReportesParaMalla(desde, MAXIMO_A_COMPARTIR)) {
            int saltos = Integer.parseInt(r[6]);
            if (saltos < 0) continue; // ya dio todos sus saltos
            // Los "estoy bien" son privados: no salen del celular
            if (com.example.redsos.SincronizadorFirebase.esCheckinPrivado(r[1])) continue;
            MensajeMalla m = new MensajeMalla(r[0], r[1], r[2],
                    Double.parseDouble(r[3]), Double.parseDouble(r[4]),
                    Long.parseLong(r[5]), Math.min(saltos, MensajeMalla.MAX_SALTOS));
            if (m.esValido()) lista.add(m);
        }
        return lista;
    }

    static String recortar(String texto, int largo) {
        return texto.length() <= largo ? texto : texto.substring(0, largo);
    }
}
