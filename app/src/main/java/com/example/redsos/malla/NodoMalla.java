package com.example.redsos.malla;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * La lógica de un celular dentro de la red mallada, sin depender de
 * Bluetooth ni de Android. Así se puede probar en el computador
 * simulando varios celulares (ver NodoMallaTest).
 *
 * Funciona por "inundación controlada":
 * <ol>
 *   <li>Cuando llega un mensaje nuevo se guarda en la base.</li>
 *   <li>Si le quedan saltos se reenvía a todos los vecinos menos al que lo mandó.</li>
 *   <li>Si la clave ya se había visto se ignora: así no da vueltas para siempre.</li>
 *   <li>Cuando se conecta un vecino nuevo se le pasan los reportes recientes
 *       (guardar y reenviar), para que le lleguen aunque no estuviera cerca antes.</li>
 * </ol>
 */
public class NodoMalla {

    /** Por dónde se mandan los bytes (Nearby Connections en el celular). */
    public interface Transporte {
        void enviar(String vecino, byte[] datos);
    }

    /** Dónde se guardan los reportes (SQLite en el celular). */
    public interface Almacen {
        boolean yaExiste(String clave);
        /** @return true si se guardó (false si ya existía) */
        boolean guardarRecibido(MensajeMalla mensaje);
        List<MensajeMalla> recientes();
    }

    /** Avisa a la pantalla cuando llega algo o cambian los vecinos. */
    public interface Oyente {
        void alRecibir(MensajeMalla mensaje);
        void alCambiarVecinos(int cantidad);
    }

    private final Transporte transporte;
    private final Almacen almacen;
    private final Set<String> vecinos = new CopyOnWriteArraySet<>();
    private volatile Oyente oyente;

    public NodoMalla(Transporte transporte, Almacen almacen) {
        this.transporte = transporte;
        this.almacen = almacen;
    }

    public void setOyente(Oyente oyente) {
        this.oyente = oyente;
    }

    public int cantidadVecinos() {
        return vecinos.size();
    }

    /**
     * Se conectó un celular cercano: se agrega y se le mandan los reportes recientes.
     */
    public void vecinoConectado(String vecino) {
        vecinos.add(vecino);
        avisarVecinos();
        for (MensajeMalla m : almacen.recientes()) {
            transporte.enviar(vecino, m.aBytes());
        }
    }

    public void vecinoDesconectado(String vecino) {
        vecinos.remove(vecino);
        avisarVecinos();
    }

    /**
     * Manda un reporte creado en este celular a todos los vecinos.
     * Si no hay ninguno no pasa nada: queda en la base y se envía
     * cuando alguien se conecte (ver {@link #vecinoConectado}).
     */
    public void difundir(MensajeMalla mensaje) {
        byte[] datos = mensaje.aBytes();
        for (String v : vecinos) {
            transporte.enviar(v, datos);
        }
    }

    /**
     * Llegaron bytes de un vecino.
     *
     * @param desde el vecino que lo mandó
     * @param datos los bytes recibidos
     * @return true si era un mensaje nuevo y válido
     */
    public boolean recibir(String desde, byte[] datos) {
        MensajeMalla mensaje = MensajeMalla.desdeBytes(datos);
        if (mensaje == null) return false;               // basura o malicioso
        if (almacen.yaExiste(mensaje.clave)) return false; // ya lo teníamos
        if (!almacen.guardarRecibido(mensaje)) return false;

        Oyente o = oyente;
        if (o != null) o.alRecibir(mensaje);

        if (mensaje.sePuedeReenviar()) {
            byte[] siguiente = mensaje.siguienteSalto().aBytes();
            for (String v : new ArrayList<>(vecinos)) {
                if (!v.equals(desde)) transporte.enviar(v, siguiente);
            }
        }
        return true;
    }

    private void avisarVecinos() {
        Oyente o = oyente;
        if (o != null) o.alCambiarVecinos(vecinos.size());
    }
}
