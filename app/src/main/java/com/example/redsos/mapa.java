package com.example.redsos;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.redsos.db.RedSOSDb;
import com.example.redsos.malla.RedMalla;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.chip.Chip;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.storage.FirebaseStorage;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class mapa extends AppCompatActivity implements OnMapReadyCallback {

    private static final String TAG = "mapa";
    private static final int CODIGO_FOTO = 101;
    // Solo se escuchan los últimos reportes para no descargar toda la base
    private static final int MAX_REPORTES_NUBE = 300;
    // Las fotos se muestran achicadas para no quedarse sin memoria
    private static final int LADO_MAXIMO_FOTO = 1200;
    private static final long MAX_BYTES_FOTO = 5L * 1024 * 1024;

    // Claves para no perder el reporte en curso si Android cierra la app al abrir la cámara
    private static final String ESTADO_TIPO = "tipo_pendiente";
    private static final String ESTADO_FOTO = "ruta_foto_pendiente";

    private GoogleMap mMap;
    private LatLng ubicacion = MiUbicacion.IQUIQUE;
    private boolean ubicacionReal = false;
    private RedSOSDb db;
    private ExecutorService executor = Executors.newSingleThreadExecutor();

    // Datos del reporte que está en curso (esperando posible foto)
    private String tipoPendiente;
    private String rutaFotoPendiente;

    private final List<Marker> marcadoresAlbergues = new ArrayList<>();
    private final List<Marker> marcadoresPeligro = new ArrayList<>();
    private final List<Marker> marcadoresAgua = new ArrayList<>();
    private final List<Marker> marcadoresAyuda = new ArrayList<>();
    // Check-ins de "estoy bien": no son incidentes, van en azul y sin filtro
    private final List<Marker> marcadoresSeguros = new ArrayList<>();
    // Para saber qué chip controla cada lista (IdentityHashMap porque dos listas
    // vacías son "iguales" con equals y se pisarían en un HashMap normal)
    private final Map<List<Marker>, Chip> chipPorLista = new IdentityHashMap<>();

    // Reportes guardados en este celular (SQLite) y reportes de la comunidad (Firebase)
    private final List<String[]> reportesLocales = new ArrayList<>();
    private final List<String[]> reportesNube = new ArrayList<>();

    // Escucha en tiempo real del nodo reportes/ (se activa en onStart y se quita en onStop)
    private Query consultaReportes;
    private ValueEventListener escuchaReportes;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_mapa);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        db = new RedSOSDb(this);

        if (savedInstanceState != null) {
            tipoPendiente = savedInstanceState.getString(ESTADO_TIPO);
            rutaFotoPendiente = savedInstanceState.getString(ESTADO_FOTO);
        }

        SupportMapFragment mapFragment = (SupportMapFragment) getSupportFragmentManager()
                .findFragmentById(R.id.map);
        mapFragment.getMapAsync(this);

        findViewById(R.id.btnVolver).setOnClickListener(v -> finish());

        findViewById(R.id.fabMiUbicacion).setOnClickListener(v -> {
            if (mMap != null) {
                mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(ubicacion, 16));
            }
        });

        ExtendedFloatingActionButton fabReportar = findViewById(R.id.fabReportar);
        fabReportar.setOnClickListener(v -> mostrarDialogoReporte());

        configurarChip(R.id.chipAlbergues, marcadoresAlbergues);
        configurarChip(R.id.chipPeligro, marcadoresPeligro);
        configurarChip(R.id.chipAgua, marcadoresAgua);
        configurarChip(R.id.chipAyuda, marcadoresAyuda);

        if (MiUbicacion.tienePermiso(this)) {
            resolverUbicacion();
        } else {
            MiUbicacion.pedirPermiso(this);
        }
    }

    private void resolverUbicacion() {
        MiUbicacion.obtener(this, (nueva, esReal) -> {
            ubicacion = nueva;
            ubicacionReal = esReal;
            if (mMap == null) return;
            cargarReportesDesdeDB();
            if (esReal) {
                mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(ubicacion, 15));
            } else {
                mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(ubicacion, 14));
            }
        });
    }

    @Override
    public void onMapReady(GoogleMap googleMap) {
        mMap = googleMap;
        EstiloMapa.aplicar(this, mMap);
        try {
            if (MiUbicacion.tienePermiso(this)) {
                mMap.setMyLocationEnabled(true);
            }
        } catch (SecurityException ignored) {}
        cargarReportesDesdeDB();
        mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(ubicacion, 15));

        // Al tocar un marcador con foto, se muestra la evidencia
        mMap.setOnMarkerClickListener(marker -> {
            Object tag = marker.getTag();
            if (tag instanceof String) {
                mostrarFoto((String) tag, marker.getTitle());
            }
            return false; // deja que también aparezca la ventana de info
        });
    }

    /**
     * Muestra la foto de evidencia de un reporte en un diálogo.
     * Si es una URL https la descarga de Firebase Storage; si no, es una
     * ruta local de una foto tomada en este celular.
     * @param foto ruta local o URL de Storage
     * @param titulo título del marcador
     */
    private void mostrarFoto(String foto, String titulo) {
        if (foto == null || foto.isEmpty()) return;

        if (foto.startsWith("https://")) {
            Toast.makeText(this, "Descargando foto...", Toast.LENGTH_SHORT).show();
            FirebaseStorage.getInstance().getReferenceFromUrl(foto)
                    .getBytes(MAX_BYTES_FOTO)
                    .addOnSuccessListener(this, bytes ->
                            mostrarImagen(decodificarBytes(bytes), titulo))
                    .addOnFailureListener(this, e -> Toast.makeText(this,
                            "No se pudo descargar la foto", Toast.LENGTH_SHORT).show());
            return;
        }

        if (!new File(foto).exists()) return;
        executor.execute(() -> {
            Bitmap bitmap = decodificarArchivo(foto);
            runOnUiThread(() -> mostrarImagen(bitmap, titulo));
        });
    }

    /**
     * Muestra una imagen ya cargada en un AlertDialog.
     * @param bitmap la imagen (si es null no hace nada)
     * @param titulo título del diálogo
     */
    private void mostrarImagen(Bitmap bitmap, String titulo) {
        if (bitmap == null || isFinishing()) return;

        ImageView imagen = new ImageView(this);
        imagen.setImageBitmap(bitmap);
        imagen.setAdjustViewBounds(true);
        int padding = (int) (12 * getResources().getDisplayMetrics().density);
        imagen.setPadding(padding, padding, padding, padding);

        new AlertDialog.Builder(this)
                .setTitle("📷 " + titulo)
                .setView(imagen)
                .setPositiveButton("Cerrar", null)
                .show();
    }

    /**
     * Lee una foto del celular achicada con inSampleSize. Antes se cargaba a
     * resolución completa y una foto de 12 MP podía dejar a la app sin memoria.
     * @param ruta ruta de la foto
     * @return la imagen reducida o null si no se pudo leer
     */
    private Bitmap decodificarArchivo(String ruta) {
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(ruta, opciones);
        opciones.inSampleSize = calcularEscala(opciones);
        opciones.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(ruta, opciones);
    }

    /**
     * @param bytes la foto descargada de Storage
     * @return la imagen reducida o null si no se pudo leer
     */
    private Bitmap decodificarBytes(byte[] bytes) {
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opciones);
        opciones.inSampleSize = calcularEscala(opciones);
        opciones.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opciones);
    }

    /**
     * @param opciones opciones con el ancho y alto original ya leídos
     * @return cuánto achicar la imagen (potencia de 2) para que quepa en LADO_MAXIMO_FOTO
     */
    private int calcularEscala(BitmapFactory.Options opciones) {
        int escala = 1;
        while (Math.max(opciones.outWidth, opciones.outHeight) / (escala * 2) >= LADO_MAXIMO_FOTO) {
            escala *= 2;
        }
        return escala;
    }

    /**
     * Lee los reportes guardados en SQLite (en otro hilo) y redibuja el mapa.
     */
    private void cargarReportesDesdeDB() {
        executor.execute(() -> {
            List<String[]> reportes = db.obtenerTodosReportes();
            runOnUiThread(() -> {
                reportesLocales.clear();
                reportesLocales.addAll(reportes);
                redibujarMarcadores();
            });
        });
    }

    /**
     * Empieza a escuchar en tiempo real los reportes de la comunidad.
     * Cada vez que alguien agrega o cambia un reporte en Firebase,
     * onDataChange se vuelve a llamar con la lista completa y el mapa
     * se actualiza solo, sin que el usuario tenga que hacer nada.
     * Sin sesión (modo sin cuenta) no se escucha nada.
     */
    private void escucharReportesNube() {
        if (FirebaseRefs.usuario() == null || escuchaReportes != null) return;

        consultaReportes = FirebaseRefs.reportes()
                .orderByChild("fecha")
                .limitToLast(MAX_REPORTES_NUBE);

        escuchaReportes = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<String[]> nuevos = new ArrayList<>();
                for (DataSnapshot hijo : snapshot.getChildren()) {
                    String tipo = hijo.child("tipo").getValue(String.class);
                    Double lat = hijo.child("lat").getValue(Double.class);
                    Double lon = hijo.child("lon").getValue(Double.class);
                    if (tipo == null || lat == null || lon == null) continue; // dato incompleto
                    nuevos.add(new String[]{
                            hijo.getKey(),
                            tipo,
                            hijo.child("descripcion").getValue(String.class),
                            String.valueOf(lat),
                            String.valueOf(lon),
                            hijo.child("fotoUrl").getValue(String.class)
                    });
                }
                reportesNube.clear();
                reportesNube.addAll(nuevos);
                // Recargo también los locales: si el cambio es un reporte mío recién
                // subido, su firebase_key ya está en SQLite y así no sale repetido
                cargarReportesDesdeDB();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "no se pudieron leer los reportes: " + error.getMessage());
                Toast.makeText(mapa.this, "No se pudieron cargar los reportes de la comunidad",
                        Toast.LENGTH_SHORT).show();
            }
        };
        consultaReportes.addValueEventListener(escuchaReportes);
    }

    /**
     * Quita el listener para no seguir gastando datos y batería
     * cuando la pantalla ya no se ve.
     */
    private void dejarDeEscucharReportesNube() {
        if (consultaReportes != null && escuchaReportes != null) {
            consultaReportes.removeEventListener(escuchaReportes);
        }
        consultaReportes = null;
        escuchaReportes = null;
    }

    @Override
    protected void onStart() {
        super.onStart();
        escucharReportesNube();
    }

    @Override
    protected void onStop() {
        dejarDeEscucharReportesNube();
        super.onStop();
    }

    /**
     * Borra los marcadores y los vuelve a dibujar juntando los reportes
     * locales con los de la comunidad. Un reporte propio que ya se subió
     * viene en las dos listas, así que el de la nube se salta comparando
     * la clave de Firebase.
     */
    private void redibujarMarcadores() {
        if (mMap == null) return;
        for (Marker m : marcadoresAlbergues) m.remove();
        for (Marker m : marcadoresPeligro) m.remove();
        for (Marker m : marcadoresAgua) m.remove();
        for (Marker m : marcadoresAyuda) m.remove();
        for (Marker m : marcadoresSeguros) m.remove();
        marcadoresAlbergues.clear();
        marcadoresPeligro.clear();
        marcadoresAgua.clear();
        marcadoresAyuda.clear();
        marcadoresSeguros.clear();

        Set<String> clavesLocales = new HashSet<>();
        for (String[] r : reportesLocales) {
            if (r[6] != null) clavesLocales.add(r[6]);
            agregarMarcador(r, false);
        }
        for (String[] r : reportesNube) {
            if (!clavesLocales.contains(r[0])) {
                agregarMarcador(r, true);
            }
        }
    }

    /**
     * Agrega un marcador al mapa con el color de su tipo.
     * @param r reporte: [1] tipo, [2] descripción, [3] lat, [4] lon, [5] foto (ruta o URL)
     * @param deLaComunidad true si viene de Firebase y lo reportó otra persona
     */
    private void agregarMarcador(String[] r, boolean deLaComunidad) {
        String tipo = r[1];
        LatLng punto = new LatLng(Double.parseDouble(r[3]), Double.parseDouble(r[4]));

        // Antes todo lo que no era Albergue/Agua/Ayuda caía en "Peligro",
        // entonces un "Estoy bien" salía como zona peligrosa en rojo
        float color;
        List<Marker> lista;
        switch (tipo) {
            case "Peligro":
                color = BitmapDescriptorFactory.HUE_RED;
                lista = marcadoresPeligro;
                break;
            case "Albergue":
                color = BitmapDescriptorFactory.HUE_GREEN;
                lista = marcadoresAlbergues;
                break;
            case "Agua":
                color = BitmapDescriptorFactory.HUE_CYAN;
                lista = marcadoresAgua;
                break;
            case "Seguro":
            case "Estoy bien":
                color = BitmapDescriptorFactory.HUE_AZURE;
                lista = marcadoresSeguros;
                break;
            default:
                // "Ayuda", alertas SOS (Atrapado, Herido, Incendio, SOS general)
                // y "Necesito ayuda" del check-in: son personas pidiendo ayuda
                color = BitmapDescriptorFactory.HUE_ORANGE;
                lista = marcadoresAyuda;
                break;
        }

        String descripcion = r[2] != null ? r[2] : "";
        String origen = deLaComunidad ? "🌐 Comunidad · " : "";
        Marker m = mMap.addMarker(new MarkerOptions()
                .position(punto)
                .title(tipo + ": " + descripcion)
                .snippet(origen + "A " + calcularDistancia(punto) + " de ti")
                .icon(BitmapDescriptorFactory.defaultMarker(color)));
        if (m != null) {
            m.setTag(r[5]); // ruta local o URL de la foto (null si no tiene)
            // Si el chip de ese tipo está apagado, el marcador nuevo también va oculto
            Chip chip = chipPorLista.get(lista);
            m.setVisible(chip == null || chip.isChecked());
            lista.add(m);
        }
    }

    private void mostrarDialogoReporte() {
        final String[] tipos = {"Peligro", "Albergue", "Agua", "Ayuda"};
        new AlertDialog.Builder(this)
                .setTitle("Reportar incidente")
                .setItems(tipos, (dialog, which) -> {
                    tipoPendiente = tipos[which];
                    preguntarFoto();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // Pregunta si el usuario quiere adjuntar una foto como evidencia
    private void preguntarFoto() {
        new AlertDialog.Builder(this)
                .setTitle("Evidencia fotográfica")
                .setMessage("¿Quieres agregar una foto del incidente?")
                .setPositiveButton("📷 Tomar foto", (d, w) -> tomarFoto())
                .setNegativeButton("Guardar sin foto", (d, w) -> guardarReporte(null))
                .show();
    }

    // Abre la cámara con una URI segura del FileProvider (nunca file:// directo)
    private void tomarFoto() {
        Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);

        // Esta ruta debe coincidir con file_paths.xml (external-files-path/Pictures)
        File carpeta = new File(getExternalFilesDir(null), "Pictures");
        if (!carpeta.exists()) carpeta.mkdirs();

        File archivo = new File(carpeta, "reporte_" + System.currentTimeMillis() + ".jpg");
        rutaFotoPendiente = archivo.getAbsolutePath();

        Uri uriFoto = FileProvider.getUriForFile(this,
                "com.example.redsos.fileprovider", archivo);
        intent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uriFoto);

        if (intent.resolveActivity(getPackageManager()) != null) {
            startActivityForResult(intent, CODIGO_FOTO);
        } else {
            Toast.makeText(this, "No hay app de cámara disponible", Toast.LENGTH_SHORT).show();
            preguntarFoto();
        }
    }

    // Resultado de la cámara: si salió bien, guardamos el reporte con la foto
    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CODIGO_FOTO) {
            if (resultCode == RESULT_OK) {
                guardarReporte(rutaFotoPendiente);
            } else {
                Toast.makeText(this, "Foto cancelada", Toast.LENGTH_SHORT).show();
                preguntarFoto();
            }
        }
    }

    // Guarda el reporte pendiente en SQLite (con o sin ruta de foto)
    private void guardarReporte(String rutaFoto) {
        // Copio los valores antes de pasar al otro hilo por si cambian mientras tanto
        final String tipo = tipoPendiente;
        final double lat = ubicacion.latitude;
        final double lon = ubicacion.longitude;
        final boolean esReal = ubicacionReal;
        if (tipo == null) return;

        executor.execute(() -> {
            long id = db.insertarReporte(tipo, "Reportado por usuario" + MiUbicacion.notaPrecision(esReal),
                    lat, lon, rutaFoto);
            RedMalla.compartirReporte(this, id); // la foto no viaja por la malla, solo el aviso
            SincronizadorFirebase.subirPendientes(this);
            runOnUiThread(() -> {
                cargarReportesDesdeDB();
                String detalle = (rutaFoto != null) ? " 📷" : "";
                String aviso = esReal ? "" : "\n⚠️ Sin GPS: se guardó con ubicación aproximada";
                Toast.makeText(this, "📍 Reporte guardado: " + tipo + detalle + aviso,
                        Toast.LENGTH_LONG).show();
            });
        });
        tipoPendiente = null;
        rutaFotoPendiente = null;
    }

    /**
     * Guarda el reporte en curso antes de que Android destruya la pantalla.
     * Pasa seguido al abrir la cámara en celulares con poca memoria:
     * al volver, sin esto, el tipo y la ruta de la foto quedaban en null.
     * @param outState el Bundle donde Android guarda el estado
     */
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(ESTADO_TIPO, tipoPendiente);
        outState.putString(ESTADO_FOTO, rutaFotoPendiente);
    }

    private String calcularDistancia(LatLng destino) {
        float[] resultado = new float[1];
        Location.distanceBetween(
                ubicacion.latitude, ubicacion.longitude,
                destino.latitude, destino.longitude, resultado);
        float metros = resultado[0];
        if (metros < 1000) {
            return Math.round(metros) + " m";
        }
        return String.format(Locale.getDefault(), "%.1f km", metros / 1000);
    }

    private void configurarChip(int chipId, List<Marker> marcadores) {
        Chip chip = findViewById(chipId);
        chipPorLista.put(marcadores, chip);
        chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
            for (Marker m : marcadores) m.setVisible(isChecked);
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100 && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            try {
                if (mMap != null) mMap.setMyLocationEnabled(true);
            } catch (SecurityException ignored) {}
            resolverUbicacion();
        }
    }

    @Override
    protected void onDestroy() {
        MiUbicacion.cancelar();
        super.onDestroy();
    }
}
