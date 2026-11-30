package com.example.redsos;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.tasks.Task;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;

/**
 * Pantalla de inicio de sesión y registro con Firebase Auth (correo y contraseña).
 *
 * Es la primera pantalla de la app. Si ya hay una sesión guardada
 * (Firebase la recuerda aunque se cierre la app o no haya internet)
 * pasa directo a MainActivity.
 *
 * Como es una app de emergencia, también se puede entrar sin cuenta:
 * todo funciona con SQLite pero no se respalda ni se ven los reportes de otros.
 */
public class LoginActivity extends AppCompatActivity {

    private static final String PREFS = "redsos_prefs";
    private static final String PREF_MODO_LOCAL = "modo_local";
    private static final int LARGO_MINIMO_CLAVE = 6;

    private FirebaseAuth auth;
    private TextInputLayout layoutCorreo, layoutClave;
    private TextInputEditText inputCorreo, inputClave;
    private Button btnIngresar, btnRegistrar, btnSinCuenta;
    private ProgressBar progreso;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();

        // Persistencia de sesión: si ya entró antes no se le pide de nuevo
        if (auth.getCurrentUser() != null || esModoLocal(this)) {
            irAlInicio();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_login);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), systemBars.top, v.getPaddingRight(), systemBars.bottom);
            return insets;
        });

        layoutCorreo = findViewById(R.id.layoutCorreo);
        layoutClave = findViewById(R.id.layoutClave);
        inputCorreo = findViewById(R.id.inputCorreo);
        inputClave = findViewById(R.id.inputClave);
        btnIngresar = findViewById(R.id.btnIngresar);
        btnRegistrar = findViewById(R.id.btnRegistrar);
        btnSinCuenta = findViewById(R.id.btnSinCuenta);
        progreso = findViewById(R.id.progresoLogin);

        btnIngresar.setOnClickListener(v -> {
            if (!validarCampos()) return;
            setCargando(true);
            auth.signInWithEmailAndPassword(correo(), clave())
                    .addOnCompleteListener(this, this::alTerminar);
        });

        btnRegistrar.setOnClickListener(v -> {
            if (!validarCampos()) return;
            setCargando(true);
            auth.createUserWithEmailAndPassword(correo(), clave())
                    .addOnCompleteListener(this, this::alTerminar);
        });

        btnSinCuenta.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Usar sin cuenta")
                .setMessage("Tus datos quedarán solo en este celular: no se respaldarán "
                        + "y no verás los reportes de otras personas en el mapa. "
                        + "Puedes iniciar sesión más tarde cerrando sesión desde el inicio.")
                .setPositiveButton("Continuar", (d, w) -> {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putBoolean(PREF_MODO_LOCAL, true).apply();
                    irAlInicio();
                })
                .setNegativeButton("Cancelar", null)
                .show());
    }

    /**
     * Respuesta de Firebase al login o al registro.
     * @param tarea la tarea de Firebase Auth que terminó
     */
    private void alTerminar(Task<AuthResult> tarea) {
        setCargando(false);
        if (tarea.isSuccessful()) {
            Toast.makeText(this, "✅ Sesión iniciada", Toast.LENGTH_SHORT).show();
            irAlInicio();
        } else {
            Toast.makeText(this, mensajeError(tarea.getException()), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Revisa el formato del correo y el largo de la contraseña antes de llamar
     * a Firebase, y marca el error en el campo que corresponde.
     * @return true si los dos campos están bien
     */
    private boolean validarCampos() {
        boolean ok = true;
        if (!Patterns.EMAIL_ADDRESS.matcher(correo()).matches()) {
            layoutCorreo.setError("Ingresa un correo válido");
            ok = false;
        } else {
            layoutCorreo.setError(null);
        }
        if (clave().length() < LARGO_MINIMO_CLAVE) {
            layoutClave.setError("Mínimo " + LARGO_MINIMO_CLAVE + " caracteres");
            ok = false;
        } else {
            layoutClave.setError(null);
        }
        return ok;
    }

    /**
     * Traduce el error de Firebase a un mensaje entendible.
     * No se muestra el mensaje original para no dar detalles internos.
     * @param e la excepción que devolvió Firebase (puede ser null)
     * @return el texto para mostrar al usuario
     */
    private String mensajeError(Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return "Sin conexión a internet. Intenta de nuevo o usa la app sin cuenta.";
        } else if (e instanceof FirebaseAuthUserCollisionException) {
            return "Ese correo ya tiene una cuenta, usa INGRESAR.";
        } else if (e instanceof FirebaseAuthWeakPasswordException) {
            return "La contraseña es muy débil.";
        } else if (e instanceof FirebaseAuthInvalidUserException
                || e instanceof FirebaseAuthInvalidCredentialsException) {
            return "Correo o contraseña incorrectos.";
        }
        return "No se pudo completar, intenta de nuevo.";
    }

    private void setCargando(boolean cargando) {
        progreso.setVisibility(cargando ? View.VISIBLE : View.GONE);
        btnIngresar.setEnabled(!cargando);
        btnRegistrar.setEnabled(!cargando);
        btnSinCuenta.setEnabled(!cargando);
    }

    private String correo() {
        return inputCorreo.getText() == null ? "" : inputCorreo.getText().toString().trim();
    }

    private String clave() {
        return inputClave.getText() == null ? "" : inputClave.getText().toString();
    }

    private void irAlInicio() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    /**
     * @param ctx el contexto
     * @return true si el usuario eligió usar la app sin cuenta
     */
    public static boolean esModoLocal(Context ctx) {
        return ctx.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_MODO_LOCAL, false);
    }

    /**
     * Cierra la sesión de Firebase (o sale del modo sin cuenta) y vuelve al login
     * borrando el historial de pantallas para que no se pueda volver con "atrás".
     * Los datos de SQLite se mantienen en el celular.
     * @param activity la pantalla desde donde se cierra sesión
     */
    public static void cerrarSesion(Activity activity) {
        FirebaseAuth.getInstance().signOut();
        activity.getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .remove(PREF_MODO_LOCAL).apply();
        Intent intent = new Intent(activity, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
        activity.finish();
    }
}
