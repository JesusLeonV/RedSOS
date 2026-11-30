package com.example.redsos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.firebase.FirebaseNetworkException;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Pruebas de la validación del login y de los mensajes de error de Firebase.
 * Usa Robolectric porque Patterns.EMAIL_ADDRESS es una clase de Android.
 */
@RunWith(AndroidJUnit4.class)
public class LoginActivityTest {

    @Test
    public void correos_validos() {
        assertTrue(LoginActivity.esCorreoValido("jesus@gmail.com"));
        assertTrue(LoginActivity.esCorreoValido("  alumno.santotomas@ust.cl  "));
    }

    @Test
    public void correos_invalidos() {
        assertFalse(LoginActivity.esCorreoValido(""));
        assertFalse(LoginActivity.esCorreoValido("jesus"));
        assertFalse(LoginActivity.esCorreoValido("jesus@"));
        assertFalse(LoginActivity.esCorreoValido(null));
    }

    @Test
    public void clave_necesita_6_caracteres() {
        assertFalse(LoginActivity.esClaveValida("12345"));
        assertTrue(LoginActivity.esClaveValida("123456"));
        assertFalse(LoginActivity.esClaveValida(null));
    }

    @Test
    public void error_de_configuracion_dice_que_falta_activar_authentication() {
        // Es el error que devolvía Firebase al crear una cuenta en este proyecto
        String msg = LoginActivity.mensajeError(
                new Exception("An internal error has occurred. [ CONFIGURATION_NOT_FOUND ]"));
        assertTrue(msg, msg.contains("no está activado en Firebase"));
    }

    @Test
    public void error_de_proveedor_desactivado() {
        String msg = LoginActivity.mensajeError(new Exception("[ OPERATION_NOT_ALLOWED ]"));
        assertTrue(msg, msg.contains("desactivado"));
    }

    @Test
    public void error_sin_internet() {
        String msg = LoginActivity.mensajeError(new FirebaseNetworkException("timeout"));
        assertTrue(msg, msg.startsWith("Sin conexión"));
    }

    @Test
    public void error_desconocido_o_null_no_se_cae() {
        assertEquals("No se pudo completar, intenta de nuevo.", LoginActivity.mensajeError(null));
        assertEquals("No se pudo completar, intenta de nuevo.",
                LoginActivity.mensajeError(new Exception("otra cosa")));
    }
}
