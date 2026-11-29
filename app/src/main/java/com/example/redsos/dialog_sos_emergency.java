package com.example.redsos;

import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.redsos.db.RedSOSDb;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class dialog_sos_emergency extends AppCompatActivity {

    private Button btnCancelar, btnAsalto, btnAccidente, btnMecanica;
    private RedSOSDb db;
    private ExecutorService executor = Executors.newSingleThreadExecutor();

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
        final double latSOS;
        final double lonSOS;
        if (datos != null && datos.containsKey("lat") && datos.containsKey("lon")) {
            latSOS = datos.getDouble("lat");
            lonSOS = datos.getDouble("lon");
        } else {
            latSOS = MiUbicacion.IQUIQUE.latitude;
            lonSOS = MiUbicacion.IQUIQUE.longitude;
        }

        btnCancelar = findViewById(R.id.btn_cancelar_sos);
        btnAsalto = findViewById(R.id.btn_sos_asalto);
        btnAccidente = findViewById(R.id.btn_sos_accidente);
        btnMecanica = findViewById(R.id.btn_sos_mecanica);

        btnCancelar.setOnClickListener(v -> {
            Toast.makeText(this, "Alerta cancelada", Toast.LENGTH_SHORT).show();
            finish();
        });

        View.OnClickListener enviarAlerta = v -> {
            String tipo = ((Button) v).getText().toString();

            executor.execute(() -> {
                db.insertarReporte(tipo, "Emergencia reportada", latSOS, lonSOS, null);
                runOnUiThread(() -> {
                    Toast.makeText(this, "🚨 Alerta: " + tipo + " guardada",
                            Toast.LENGTH_LONG).show();
                    finish();
                });
            });
        };

        btnAsalto.setOnClickListener(enviarAlerta);
        btnAccidente.setOnClickListener(enviarAlerta);
        btnMecanica.setOnClickListener(enviarAlerta);
    }
}
