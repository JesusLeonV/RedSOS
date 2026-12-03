package com.example.redsos.malla;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.example.redsos.SincronizadorFirebase;
import com.example.redsos.db.RedSOSDb;
import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Red mallada con Google Nearby Connections: conecta celulares cercanos
 * por Bluetooth y Wi-Fi directo, sin internet ni antenas.
 *
 * Cada celular anuncia y busca al mismo tiempo (estrategia P2P_CLUSTER,
 * todos con todos). Los reportes saltan de celular en celular con
 * {@link NodoMalla}, y el primero que tenga internet los sube a Firebase.
 *
 * Es un singleton porque la red tiene que seguir viva aunque se cambie
 * de pantalla; la mantiene encendida {@link ServicioMalla}.
 */
public final class RedMalla {

    private static final String TAG = "RedMalla";
    private static final String SERVICIO = "com.example.redsos.malla";
    private static final Strategy ESTRATEGIA = Strategy.P2P_CLUSTER;

    // Guarda el contexto de la aplicación (no de una Activity), así que no hay fuga
    @SuppressLint("StaticFieldLeak")
    private static RedMalla instancia;

    private final Context app;
    private final ConnectionsClient cliente;
    private final NodoMalla nodo;
    // Nombre al azar: no se anuncia el nombre real de la persona a desconocidos
    private final String alias;
    // Todo lo que toca la base va en este hilo, nunca en el principal
    private final ExecutorService hilo = Executors.newSingleThreadExecutor();
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final Set<String> pendientes = ConcurrentHashMap.newKeySet();
    private final Set<String> vecinosConectados = ConcurrentHashMap.newKeySet();
    private final List<NodoMalla.Oyente> oyentes = new CopyOnWriteArrayList<>();
    private volatile boolean activa = false;

    /**
     * @param contexto cualquier contexto, se guarda el de la aplicación
     * @return la red mallada de la app
     */
    public static synchronized RedMalla get(Context contexto) {
        if (instancia == null) {
            instancia = new RedMalla(contexto.getApplicationContext());
        }
        return instancia;
    }

    private RedMalla(Context app) {
        this.app = app;
        this.cliente = Nearby.getConnectionsClient(app);
        this.alias = String.format(Locale.US, "RedSOS-%04X", new SecureRandom().nextInt(0x10000));
        this.nodo = new NodoMalla(
                (vecino, datos) -> cliente.sendPayload(vecino, Payload.fromBytes(datos)),
                new AlmacenSQLite(app));
        nodo.setOyente(new NodoMalla.Oyente() {
            @Override
            public void alRecibir(MensajeMalla mensaje) {
                // Si este celular tiene internet, sube lo que le llegó: hace de puente
                SincronizadorFirebase.subirPendientes(RedMalla.this.app);
                principal.post(() -> {
                    for (NodoMalla.Oyente o : oyentes) o.alRecibir(mensaje);
                });
            }

            @Override
            public void alCambiarVecinos(int cantidad) {
                principal.post(() -> {
                    for (NodoMalla.Oyente o : oyentes) o.alCambiarVecinos(cantidad);
                });
            }
        });
    }

    // ==================== permisos ====================

    /**
     * Los permisos que pide Nearby Connections cambian según la versión de Android.
     * @return los permisos que hay que pedir en este celular
     */
    public static String[] permisosNecesarios() {
        List<String> permisos = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permisos.add(Manifest.permission.BLUETOOTH_SCAN);
            permisos.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permisos.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permisos.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            permisos.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
            // Hasta Android 11 buscar dispositivos Bluetooth pedía ubicación
            permisos.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        return permisos.toArray(new String[0]);
    }

    /**
     * @return true si están todos los permisos para usar la malla
     *         (el de notificaciones no es obligatorio)
     */
    public static boolean tienePermisos(Context ctx) {
        for (String p : permisosNecesarios()) {
            if (Manifest.permission.POST_NOTIFICATIONS.equals(p)) continue;
            if (ContextCompat.checkSelfPermission(ctx, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    // ==================== encender / apagar ====================

    /** Empieza a anunciarse y a buscar otros celulares con RedSOS. */
    public synchronized void iniciar() {
        if (activa || !tienePermisos(app)) return;
        activa = true;
        cliente.startAdvertising(alias, SERVICIO, conexiones,
                        new AdvertisingOptions.Builder().setStrategy(ESTRATEGIA).build())
                .addOnFailureListener(e -> Log.w(TAG, "no se pudo anunciar: " + e.getMessage()));
        cliente.startDiscovery(SERVICIO, descubrimiento,
                        new DiscoveryOptions.Builder().setStrategy(ESTRATEGIA).build())
                .addOnFailureListener(e -> Log.w(TAG, "no se pudo buscar: " + e.getMessage()));
        Log.i(TAG, "malla iniciada como " + alias);
    }

    /** Apaga todo (ahorra batería). */
    public synchronized void detener() {
        if (!activa) return;
        activa = false;
        cliente.stopAdvertising();
        cliente.stopDiscovery();
        cliente.stopAllEndpoints();
        pendientes.clear();
        // stopAllEndpoints no llama a onDisconnected, así que se limpian a mano
        for (String v : new ArrayList<>(vecinosConectados)) {
            vecinosConectados.remove(v);
            hilo.execute(() -> nodo.vecinoDesconectado(v));
        }
    }

    public boolean estaActiva() {
        return activa;
    }

    public int cantidadVecinos() {
        return nodo.cantidadVecinos();
    }

    public void agregarOyente(NodoMalla.Oyente oyente) {
        oyentes.add(oyente);
    }

    public void quitarOyente(NodoMalla.Oyente oyente) {
        oyentes.remove(oyente);
    }

    // ==================== compartir un reporte propio ====================

    /**
     * Manda por la malla un reporte que se acaba de guardar en este celular.
     * Si no hay nadie cerca queda guardado y se manda cuando alguien se conecte.
     * Los "estoy bien" no se mandan porque son privados.
     *
     * @param contexto cualquier contexto
     * @param idLocal el id que devolvió insertarReporte
     */
    public static void compartirReporte(Context contexto, long idLocal) {
        RedMalla red = get(contexto);
        red.hilo.execute(() -> {
            String[] r = new RedSOSDb(red.app).obtenerReporte(idLocal);
            if (r == null || r[5] == null || SincronizadorFirebase.esCheckinPrivado(r[0])) return;
            MensajeMalla m = new MensajeMalla(r[5], r[0], r[1],
                    Double.parseDouble(r[2]), Double.parseDouble(r[3]),
                    Long.parseLong(r[4]), MensajeMalla.MAX_SALTOS);
            if (m.esValido()) red.nodo.difundir(m);
        });
    }

    // ==================== callbacks de Nearby ====================

    private final EndpointDiscoveryCallback descubrimiento = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String id, @NonNull DiscoveredEndpointInfo info) {
            if (!SERVICIO.equals(info.getServiceId())) return;
            if (vecinosConectados.contains(id) || !pendientes.add(id)) return;
            // Si los dos se piden conexión al mismo tiempo chocan; pide solo
            // el que tiene el alias "menor" y el otro espera la solicitud
            if (alias.compareTo(info.getEndpointName()) > 0) {
                pendientes.remove(id);
                return;
            }
            cliente.requestConnection(alias, id, conexiones)
                    .addOnFailureListener(e -> pendientes.remove(id));
        }

        @Override
        public void onEndpointLost(@NonNull String id) {
            pendientes.remove(id);
        }
    };

    private final ConnectionLifecycleCallback conexiones = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String id, @NonNull ConnectionInfo info) {
            // En una emergencia no se le puede pedir a la persona que confirme
            // cada conexión: se acepta sola. Por eso solo viajan reportes
            // públicos y todo lo que llega se valida (MensajeMalla.desdeBytes)
            cliente.acceptConnection(id, datos);
        }

        @Override
        public void onConnectionResult(@NonNull String id, @NonNull ConnectionResolution resultado) {
            pendientes.remove(id);
            if (resultado.getStatus().isSuccess()) {
                vecinosConectados.add(id);
                hilo.execute(() -> nodo.vecinoConectado(id));
                Log.i(TAG, "conectado con " + id);
            }
        }

        @Override
        public void onDisconnected(@NonNull String id) {
            vecinosConectados.remove(id);
            hilo.execute(() -> nodo.vecinoDesconectado(id));
        }
    };

    private final PayloadCallback datos = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String id, @NonNull Payload payload) {
            if (payload.getType() != Payload.Type.BYTES) return; // solo aceptamos texto
            byte[] bytes = payload.asBytes();
            hilo.execute(() -> nodo.recibir(id, bytes));
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String id, @NonNull PayloadTransferUpdate u) {}
    };
}
