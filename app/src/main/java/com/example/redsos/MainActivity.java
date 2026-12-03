package com.example.redsos;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.redsos.db.RedSOSDb;
import com.example.redsos.malla.MensajeMalla;
import com.example.redsos.malla.NodoMalla;
import com.example.redsos.malla.RedMalla;
import com.example.redsos.malla.ServicioMalla;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.material.chip.Chip;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pantalla principal de RedSOS.
 * Aquí está el mapa pequeño, el botón de pedir ayuda, el de "estoy bien"
 * y los botones para ir a las otras pantallas.
 * También escucha el acelerómetro: si detecta una sacudida fuerte
 * abre un check-in para que el usuario confirme si está bien o no.
 */
public class MainActivity extends AppCompatActivity implements OnMapReadyCallback, SensorEventListener {

    private Button btnbn, btnayuda;
    // Las opciones de navegación ahora son tarjetas (MaterialCardView), por eso son View
    private View navInformacion, navMapa, navContactos, navAuxilios;
    private Chip chipGps, chipCuenta, chipMalla;
    private static final int PEDIR_PERMISOS_MALLA = 101;
    private GoogleMap mapaHome;
    private TextView txtCoordenadas;
    private LatLng ubicacionActual = MiUbicacion.IQUIQUE;
    // false mientras estemos usando el respaldo de Iquique y no el GPS de verdad
    private boolean ubicacionEsReal = false;

    private RedSOSDb db;
    private ExecutorService executor = Executors.newSingleThreadExecutor();

    private SensorManager sensorManager;
    private Sensor acelerometro;
    private boolean sensorRegistrado = false;
    private long ultimaDeteccion = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        db = new RedSOSDb(this);

        // Subimos a Firebase lo que quedó pendiente de la última vez (si hay sesión)
        SincronizadorFirebase.subirPendientes(this);

        btnayuda = findViewById(R.id.btnayuda);
        btnbn = findViewById(R.id.btnbn);
        navInformacion = findViewById(R.id.navInformacion);
        navMapa = findViewById(R.id.navMapa);
        navContactos = findViewById(R.id.navContactos);
        navAuxilios = findViewById(R.id.navAuxilios);
        txtCoordenadas = findViewById(R.id.coordenadas);
        chipGps = findViewById(R.id.chipGps);
        chipCuenta = findViewById(R.id.chipCuenta);
        chipMalla = findViewById(R.id.chipMalla);
        mostrarEstadoCuenta();
        // Tocar el chip enciende la red si falta dar permisos
        chipMalla.setOnClickListener(v -> encenderMalla(true));

        SupportMapFragment mapFragment = (SupportMapFragment) getSupportFragmentManager()
                .findFragmentById(R.id.mapViewHome);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }

        // Conseguimos el acelerómetro del celular
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        acelerometro = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        if (MiUbicacion.tienePermiso(this)) {
            pedirUbicacion();
            encenderMalla(true);
        } else {
            MiUbicacion.pedirPermiso(this);
            txtCoordenadas.setText("-20.21480, -70.15240");
            mostrarEstadoGps(false);
        }

        // Botón de ayuda: abre la pantalla SOS y le manda la ubicación en un Bundle
        btnayuda.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(MainActivity.this, dialog_sos_emergency.class);
                Bundle datos = new Bundle();
                datos.putString("origen", "boton_ayuda");
                datos.putDouble("lat", ubicacionActual.latitude);
                datos.putDouble("lon", ubicacionActual.longitude);
                datos.putBoolean("ubicacion_real", ubicacionEsReal);
                intent.putExtras(datos);
                startActivity(intent);
            }
        });

        // Botón "estoy bien": guarda el estado en la base de datos
        btnbn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                double lat = ubicacionActual.latitude;
                double lon = ubicacionActual.longitude;
                String nota = MiUbicacion.notaPrecision(ubicacionEsReal);
                executor.execute(() -> {
                    db.insertarReporte("Seguro", "Estoy bien" + nota, lat, lon, null);
                    SincronizadorFirebase.subirPendientes(MainActivity.this);
                    runOnUiThread(() ->
                            Toast.makeText(MainActivity.this, "✅ Estado enviado: Estoy Bien",
                                    Toast.LENGTH_SHORT).show());
                });
            }
        });

        // Navegación a las otras pantallas
        navInformacion.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, informacion.class)));

        navMapa.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, mapa.class)));

        navContactos.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, contactos.class)));

        navAuxilios.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, auxilios.class)));

        // Si entró sin cuenta el botón le permite volver al login para iniciar sesión
        Button btnCerrarSesion = findViewById(R.id.btnCerrarSesion);
        btnCerrarSesion.setText(FirebaseRefs.usuario() != null ? "Salir" : "Iniciar sesión");
        btnCerrarSesion.setOnClickListener(v -> {
            // Sin cuenta no hay nada que cerrar: va directo al login
            if (FirebaseRefs.usuario() == null) {
                LoginActivity.cerrarSesion(this);
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Cerrar sesión")
                    .setMessage("Tus datos guardados en este celular no se borran.")
                    .setPositiveButton("Salir", (d, w) -> LoginActivity.cerrarSesion(this))
                    .setNegativeButton("Cancelar", null)
                    .show();
        });
    }

    /**
     * Enciende la red mallada (Foreground Service). Si faltan permisos
     * de Bluetooth / dispositivos cercanos los pide primero.
     * @param pedirSiFaltan true para mostrar el diálogo de permisos
     */
    private void encenderMalla(boolean pedirSiFaltan) {
        if (RedMalla.tienePermisos(this)) {
            ServicioMalla.iniciar(this);
            RedMalla.get(this).iniciar(); // no hace nada si el servicio ya la encendió
            mostrarEstadoMalla(RedMalla.get(this).cantidadVecinos());
        } else if (pedirSiFaltan) {
            ActivityCompat.requestPermissions(this, RedMalla.permisosNecesarios(), PEDIR_PERMISOS_MALLA);
        } else {
            chipMalla.setText("📡 Red SOS apagada (toca para activar)");
        }
    }

    /**
     * @param vecinos cuántos celulares con RedSOS hay conectados
     */
    private void mostrarEstadoMalla(int vecinos) {
        if (!RedMalla.get(this).estaActiva()) {
            chipMalla.setText("📡 Red SOS apagada (toca para activar)");
        } else if (vecinos == 0) {
            chipMalla.setText("📡 Red SOS: buscando cercanos…");
        } else {
            chipMalla.setText("📡 Red SOS: " + vecinos + " cerca");
        }
    }

    /** Escucha la malla mientras la pantalla está visible. */
    private final NodoMalla.Oyente oyenteMalla = new NodoMalla.Oyente() {
        @Override
        public void alRecibir(MensajeMalla mensaje) {
            Toast.makeText(MainActivity.this, "📡 Llegó por la red sin internet: " + mensaje.tipo,
                    Toast.LENGTH_LONG).show();
        }

        @Override
        public void alCambiarVecinos(int cantidad) {
            mostrarEstadoMalla(cantidad);
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        RedMalla.get(this).agregarOyente(oyenteMalla);
        mostrarEstadoMalla(RedMalla.get(this).cantidadVecinos());
    }

    @Override
    protected void onStop() {
        RedMalla.get(this).quitarOyente(oyenteMalla);
        super.onStop();
    }

    /**
     * Cambia el chip de GPS: verde si la ubicación viene del GPS,
     * ámbar si es la aproximada de respaldo. Así el usuario sabe antes de
     * pedir ayuda si su ubicación es confiable.
     * @param esReal true si la ubicación viene del GPS
     */
    private void mostrarEstadoGps(boolean esReal) {
        chipGps.setText(esReal ? "📍 GPS activo" : "📍 Ubicación aproximada");
        int fondo = esReal ? R.color.verde_suave : R.color.ambar_suave;
        int texto = esReal ? R.color.verde_texto : R.color.ambar_texto;
        chipGps.setChipBackgroundColor(ColorStateList.valueOf(ContextCompat.getColor(this, fondo)));
        chipGps.setTextColor(ContextCompat.getColor(this, texto));
    }

    /**
     * Muestra si los datos se respaldan en Firebase o quedan solo en el celular.
     */
    private void mostrarEstadoCuenta() {
        chipCuenta.setText(FirebaseRefs.usuario() != null
                ? "☁️ Respaldo en la nube" : "📱 Solo en este celular");
    }

    /**
     * Pide la ubicación al GPS y la muestra en pantalla.
     * Si el GPS responde, también mueve el mapa hacia ahí.
     */
    private void pedirUbicacion() {
        MiUbicacion.obtener(this, (ubicacion, esReal) -> {
            ubicacionActual = ubicacion;
            ubicacionEsReal = esReal;
            txtCoordenadas.setText(String.format(Locale.US, "%.5f, %.5f",
                    ubicacion.latitude, ubicacion.longitude));
            mostrarEstadoGps(esReal);
            if (mapaHome != null) {
                if (esReal) {
                    mapaHome.animateCamera(CameraUpdateFactory.newLatLngZoom(ubicacion, 15));
                } else {
                    mapaHome.moveCamera(CameraUpdateFactory.newLatLngZoom(ubicacion, 14));
                }
            }
        });
    }

    /**
     * Se llama cuando el mapa termina de cargar.
     * Activa el punto azul de "mi ubicación" si hay permiso.
     */
    @Override
    public void onMapReady(GoogleMap googleMap) {
        mapaHome = googleMap;
        EstiloMapa.aplicar(this, mapaHome);
        try {
            if (MiUbicacion.tienePermiso(this)) {
                mapaHome.setMyLocationEnabled(true);
            }
        } catch (SecurityException ignored) {}
        mapaHome.moveCamera(CameraUpdateFactory.newLatLngZoom(ubicacionActual, 15));
    }

    /**
     * Se llama cada vez que el acelerómetro cambia.
     * Calcula qué tan fuerte se movió el celular y si pasa de 15
     * (una sacudida fuerte, en reposo da 9.8) abre el check-in.
     */
    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            float x = event.values[0];
            float y = event.values[1];
            float z = event.values[2];
            double magnitud = Math.sqrt(x * x + y * y + z * z);

            if (magnitud > 15) {
                long ahora = System.currentTimeMillis();
                // Esperamos 5 segundos entre detecciones para que no se abra mil veces
                if (ahora - ultimaDeteccion > 5000) {
                    ultimaDeteccion = ahora;
                    mostrarCheckIn();
                }
            }
        }
    }

    /**
     * Check-in de seguridad: se abre solo cuando el sensor detecta una sacudida.
     * El usuario confirma si está bien o si necesita ayuda y se guarda en la BD.
     */
    private void mostrarCheckIn() {
        new AlertDialog.Builder(this)
                .setTitle("🌍 ¡Sacudida detectada!")
                .setMessage("¿Te encuentras bien?")
                .setPositiveButton("Estoy bien", (d, w) -> guardarCheckIn("Estoy bien"))
                .setNegativeButton("Necesito ayuda", (d, w) -> guardarCheckIn("Necesito ayuda"))
                .show();
    }

    /**
     * Guarda el resultado del check-in en la tabla reportes.
     * @param estado lo que respondió el usuario ("Estoy bien" o "Necesito ayuda")
     */
    private void guardarCheckIn(String estado) {
        double lat = ubicacionActual.latitude;
        double lon = ubicacionActual.longitude;
        String nota = MiUbicacion.notaPrecision(ubicacionEsReal);
        executor.execute(() -> {
            long id = db.insertarReporte(estado, "Check-in automatico por sacudida" + nota, lat, lon, null);
            RedMalla.compartirReporte(this, id); // "Necesito ayuda" sale por la malla, "Estoy bien" no
            SincronizadorFirebase.subirPendientes(this);
            runOnUiThread(() ->
                    Toast.makeText(this, "✅ Estado guardado: " + estado,
                            Toast.LENGTH_SHORT).show());
        });
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    /**
     * Registro el oyente del sensor cuando la pantalla está visible.
     */
    @Override
    protected void onResume() {
        super.onResume();
        if (acelerometro != null) {
            sensorManager.registerListener(this, acelerometro,
                    SensorManager.SENSOR_DELAY_NORMAL);
            sensorRegistrado = true;
        }
    }

    /**
     * Quito el oyente cuando la pantalla ya no está visible para gastar menos batería.
     */
    @Override
    protected void onPause() {
        super.onPause();
        if (sensorRegistrado) {
            sensorManager.unregisterListener(this);
            sensorRegistrado = false;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                pedirUbicacion();
                try {
                    if (mapaHome != null) mapaHome.setMyLocationEnabled(true);
                } catch (SecurityException ignored) {}
            }
            // Después del GPS se piden los de la red mallada (no se pueden pedir los dos juntos)
            encenderMalla(true);
        } else if (requestCode == PEDIR_PERMISOS_MALLA) {
            encenderMalla(false);
        }
    }

    @Override
    protected void onDestroy() {
        MiUbicacion.cancelar();
        super.onDestroy();
    }
}
