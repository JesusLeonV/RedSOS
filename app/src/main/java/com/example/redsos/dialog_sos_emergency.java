package com.example.redsos;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.redsos.db.RedSOSDb;
import com.example.redsos.malla.RedMalla;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pantalla de alerta SOS.
 *
 * Muestra los datos reales que se van a mandar (ubicación del GPS y la ficha
 * médica del perfil) y un contador de 10 segundos. Si la persona no alcanza a
 * elegir un tipo de emergencia (por ejemplo porque está herida) se guarda
 * igual un "SOS general" cuando el contador llega a cero.
 * Si fue una falsa alarma se puede cancelar antes.
 */
public class dialog_sos_emergency extends AppCompatActivity {

    private static final long DURACION_CONTADOR_MS = 10000;
    private static final String TIPO_SOS_GENERAL = "SOS general";

    private Button btnCancelar, btnAtrapado, btnHerido, btnIncendio;
    private TextView txtContador, txtAvisoContador, txtDatos;
    private RedSOSDb db;
    private ExecutorService executor = Executors.newSingleThreadExecutor();
    private CountDownTimer contador;

    private double latSOS;
    private double lonSOS;
    private boolean ubicacionReal;

    // Evita guardar dos veces la misma alerta (ej: toca un botón justo cuando termina el contador)
    private boolean alertaEnviada = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);

        // Seguridad: bloquea capturas de pantalla durante una alerta SOS.
        // Evita que terceros vean la ubicación de la emergencia en apps recientes.
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE);

        setContentView(R.layout.activity_dialog_sos_emergency);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        db = new RedSOSDb(this);

        // Leer la ubicación que MainActivity envía en el Bundle (si la hay)
        Bundle datos = getIntent().getExtras();
        if (datos != null && datos.containsKey("lat") && datos.containsKey("lon")) {
            latSOS = datos.getDouble("lat");
            lonSOS = datos.getDouble("lon");
            ubicacionReal = datos.getBoolean("ubicacion_real", false);
        } else {
            latSOS = MiUbicacion.IQUIQUE.latitude;
            lonSOS = MiUbicacion.IQUIQUE.longitude;
            ubicacionReal = false;
        }

        btnCancelar = findViewById(R.id.btn_cancelar_sos);
        btnAtrapado = findViewById(R.id.btn_sos_asalto);
        btnHerido = findViewById(R.id.btn_sos_accidente);
        btnIncendio = findViewById(R.id.btn_sos_mecanica);
        txtContador = findViewById(R.id.txt_contador_sos);
        txtAvisoContador = findViewById(R.id.txt_aviso_contador);
        txtDatos = findViewById(R.id.txt_datos_sos);

        cargarDatosAEnviar();

        btnCancelar.setOnClickListener(v -> {
            detenerContador();
            Toast.makeText(this, "Alerta cancelada", Toast.LENGTH_SHORT).show();
            finish();
        });

        // Guardo un tipo "limpio" (sin emoji) para que el mapa lo pueda clasificar
        btnAtrapado.setOnClickListener(v -> enviarAlerta("Atrapado"));
        btnHerido.setOnClickListener(v -> enviarAlerta("Herido"));
        btnIncendio.setOnClickListener(v -> enviarAlerta("Incendio"));

        iniciarContador();
    }

    /**
     * Arma el texto de "datos que se enviarán" con la ubicación y lo más
     * importante de la ficha médica. La lectura de la BD va en otro hilo.
     */
    private void cargarDatosAEnviar() {
        String gps = String.format(Locale.US, "📍 GPS: %.5f, %.5f", latSOS, lonSOS)
                + (ubicacionReal ? "" : "\n⚠️ Ubicación aproximada: el GPS no respondió");
        txtDatos.setText(gps);

        executor.execute(() -> {
            String[] perfil = db.obtenerPerfil();
            StringBuilder texto = new StringBuilder(gps);
            if (perfil == null) {
                texto.append("\n👤 Sin perfil guardado (complétalo en \"Mi perfil\")");
            } else {
                agregarLinea(texto, "👤 ", perfil[0]);
                agregarLinea(texto, "🩸 Sangre: ", perfil[4]);
                agregarLinea(texto, "⚠️ Alergias: ", perfil[5]);
                agregarLinea(texto, "💊 Medicamentos: ", perfil[7]);
            }
            runOnUiThread(() -> txtDatos.setText(texto.toString()));
        });
    }

    /**
     * Agrega una línea al texto solo si el valor tiene algo.
     * @param texto el texto que se está armando
     * @param etiqueta lo que va antes del valor (ej: "🩸 Sangre: ")
     * @param valor el dato del perfil, puede ser null o vacío
     */
    private void agregarLinea(StringBuilder texto, String etiqueta, String valor) {
        if (valor != null && !valor.trim().isEmpty() && !valor.equals("Seleccionar...")) {
            texto.append('\n').append(etiqueta).append(valor);
        }
    }

    /**
     * Cuenta regresiva de 10 s. Si llega a cero sin que se elija un tipo,
     * guarda un SOS general para que la alerta no se pierda.
     */
    private void iniciarContador() {
        contador = new CountDownTimer(DURACION_CONTADOR_MS, 1000) {
            @Override
            public void onTick(long msRestantes) {
                long segundos = (msRestantes + 999) / 1000;
                txtContador.setText(String.valueOf(segundos));
                txtAvisoContador.setText("Se enviará un SOS general en " + segundos
                        + " s si no eliges un tipo");
            }

            @Override
            public void onFinish() {
                txtContador.setText("0");
                enviarAlerta(TIPO_SOS_GENERAL);
            }
        }.start();
    }

    private void detenerContador() {
        if (contador != null) {
            contador.cancel();
            contador = null;
        }
    }

    /**
     * Guarda la alerta en la tabla reportes (en un hilo aparte) y cierra la pantalla.
     * @param tipo tipo de emergencia: Atrapado, Herido, Incendio o SOS general
     */
    private void enviarAlerta(String tipo) {
        if (alertaEnviada) return;
        alertaEnviada = true;
        detenerContador();

        String descripcion = "Emergencia reportada" + MiUbicacion.notaPrecision(ubicacionReal);
        executor.execute(() -> {
            long id = db.insertarReporte(tipo, descripcion, latSOS, lonSOS, null);
            // Sin internet el SOS sale igual a los celulares cercanos por la malla
            RedMalla.compartirReporte(this, id);
            SincronizadorFirebase.subirPendientes(this);
            int vecinos = RedMalla.get(this).cantidadVecinos();
            runOnUiThread(() -> {
                Toast.makeText(this, "🚨 Alerta: " + tipo + " guardada"
                                + (vecinos > 0 ? " y enviada a " + vecinos + " celular(es) cercano(s)" : ""),
                        Toast.LENGTH_LONG).show();
                finish();
            });
        });
    }

    @Override
    protected void onDestroy() {
        // Si la pantalla se cierra (ej: botón atrás) el contador no debe seguir corriendo
        detenerContador();
        executor.shutdown();
        super.onDestroy();
    }
}
