package com.example.redsos.malla;

import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Un reporte que viaja de celular en celular por la red mallada.
 *
 * Se manda como JSON (pocos bytes, funciona bien por Bluetooth).
 * No lleva fotos ni datos personales: solo el tipo de emergencia,
 * una descripción corta y la ubicación.
 *
 * Como llega desde cualquier celular cercano, todo lo que se recibe
 * se valida antes de guardarlo (ver {@link #desdeBytes(byte[])}).
 */
public final class MensajeMalla {

    /** Máximo de saltos: con 5 un SOS puede cruzar unos 5 celulares en cadena. */
    public static final int MAX_SALTOS = 5;
    /** Un mensaje válido pesa unos 250 bytes; más que esto se descarta. */
    static final int TAMANO_MAXIMO = 2048;
    static final int LARGO_MAX_TIPO = 40;
    static final int LARGO_MAX_DESCRIPCION = 200;

    // Las claves de push() de Firebase son de 20 caracteres con - y _
    private static final Pattern CLAVE_VALIDA = Pattern.compile("^[-_A-Za-z0-9]{8,40}$");

    public final String clave;
    public final String tipo;
    public final String descripcion;
    public final double lat;
    public final double lon;
    public final long fecha;
    /** Cuántos saltos más puede dar. Cuando llega a 0 ya no se reenvía. */
    public final int saltos;

    public MensajeMalla(String clave, String tipo, String descripcion,
                        double lat, double lon, long fecha, int saltos) {
        this.clave = clave;
        this.tipo = tipo;
        this.descripcion = descripcion == null ? "" : descripcion;
        this.lat = lat;
        this.lon = lon;
        this.fecha = fecha;
        this.saltos = saltos;
    }

    /** @return true si este mensaje todavía se puede pasar a otro celular */
    public boolean sePuedeReenviar() {
        return saltos > 0;
    }

    /** @return el mismo mensaje con un salto menos, para reenviarlo */
    public MensajeMalla siguienteSalto() {
        return new MensajeMalla(clave, tipo, descripcion, lat, lon, fecha, saltos - 1);
    }

    /**
     * @return el mensaje en bytes para mandarlo por Nearby Connections
     */
    public byte[] aBytes() {
        try {
            JSONObject json = new JSONObject();
            json.put("v", 1);
            json.put("k", clave);
            json.put("t", tipo);
            json.put("d", descripcion);
            json.put("la", lat);
            json.put("lo", lon);
            json.put("f", fecha);
            json.put("s", saltos);
            return json.toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            // Solo pasa con lat/lon NaN, que nunca deberían llegar acá
            throw new IllegalStateException(e);
        }
    }

    /**
     * Lee un mensaje recibido. Si viene mal formado o con datos raros
     * devuelve null y se ignora (otro celular podría mandar cualquier cosa).
     *
     * @param bytes lo que llegó por Nearby
     * @return el mensaje, o null si no es válido
     */
    @Nullable
    public static MensajeMalla desdeBytes(@Nullable byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > TAMANO_MAXIMO) return null;
        try {
            JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            if (json.optInt("v") != 1) return null;
            MensajeMalla m = new MensajeMalla(
                    json.getString("k"),
                    json.getString("t"),
                    json.optString("d", ""),
                    json.getDouble("la"),
                    json.getDouble("lo"),
                    json.getLong("f"),
                    json.getInt("s"));
            return m.esValido() ? m : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * Las mismas reglas que database.rules.json, así un mensaje que pasa por
     * la malla también se puede subir después a Firebase.
     */
    boolean esValido() {
        return clave != null && CLAVE_VALIDA.matcher(clave).matches()
                && tipo != null && !tipo.trim().isEmpty() && tipo.length() <= LARGO_MAX_TIPO
                && descripcion.length() <= LARGO_MAX_DESCRIPCION
                && lat >= -90 && lat <= 90
                && lon >= -180 && lon <= 180
                && fecha > 0
                && saltos >= 0 && saltos <= MAX_SALTOS;
    }
}
