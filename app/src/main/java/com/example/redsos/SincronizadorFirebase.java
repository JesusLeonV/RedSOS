package com.example.redsos;

import android.content.Context;
import android.util.Log;

import com.example.redsos.db.RedSOSDb;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sube a Firebase Realtime Database lo que está pendiente en SQLite
 * (filas con sincronizado = 0). SQLite sigue siendo la fuente principal
 * porque la app tiene que funcionar sin internet; Firebase es el respaldo
 * y lo que permite compartir los reportes con la comunidad.
 *
 * <ul>
 *   <li>Perfil → usuarios/{uid}/perfil (privado)</li>
 *   <li>Contactos → usuarios/{uid}/contactos/{idLocal} (privado)</li>
 *   <li>"Estoy bien" → usuarios/{uid}/checkins/{pushKey} (privado)</li>
 *   <li>Reportes y alertas SOS → reportes/{pushKey} (los ve la comunidad en el mapa)</li>
 * </ul>
 *
 * Todo corre en un hilo secundario. Ahí se puede usar Tasks.await() para
 * esperar a Firebase paso a paso sin congelar la pantalla.
 * Si un paso falla (sin internet) se corta y se reintenta en la próxima llamada.
 */
public final class SincronizadorFirebase {

    private static final String TAG = "SincronizadorFirebase";
    private static final long TIMEOUT_SEGUNDOS = 20;

    /** Evita dos subidas al mismo tiempo. */
    private static final AtomicBoolean EN_CURSO = new AtomicBoolean(false);
    /** Si llegan datos nuevos mientras se sube, se hace otra vuelta al terminar. */
    private static volatile boolean repetir = false;

    private SincronizadorFirebase() {}

    /**
     * Pide subir lo pendiente. Se puede llamar cada vez que se guarda algo:
     * si no hay sesión no hace nada, y si ya hay una subida en curso
     * solo deja anotado que hay que repetir.
     *
     * @param contexto cualquier contexto, se usa el de la aplicación
     */
    public static void subirPendientes(Context contexto) {
        if (FirebaseRefs.usuario() == null) return;
        if (!EN_CURSO.compareAndSet(false, true)) {
            repetir = true;
            return;
        }
        final Context app = contexto.getApplicationContext();
        new Thread(() -> {
            try {
                do {
                    repetir = false;
                    subir(app);
                } while (repetir);
            } finally {
                EN_CURSO.set(false);
            }
        }, "redsos-sync").start();
    }

    /**
     * Borra un contacto en la nube cuando se elimina en el celular.
     * Si no hay internet, Firebase lo deja en cola y lo hace después.
     *
     * @param idLocal el id del contacto en SQLite
     */
    public static void eliminarContacto(int idLocal) {
        FirebaseUser usuario = FirebaseRefs.usuario();
        if (usuario == null) return;
        FirebaseRefs.nodoUsuario(usuario.getUid())
                .child(FirebaseRefs.NODO_CONTACTOS)
                .child(String.valueOf(idLocal))
                .removeValue();
    }

    /** Corre en el hilo secundario. */
    private static void subir(Context ctx) {
        FirebaseUser usuario = FirebaseRefs.usuario();
        if (usuario == null) return;
        String uid = usuario.getUid();
        RedSOSDb db = new RedSOSDb(ctx);
        try {
            subirPerfil(db, uid);
            subirContactos(db, uid);
            subirReportes(db, uid);
        } catch (Exception e) {
            Log.w(TAG, "no se pudo terminar la sincronización, se reintentará: " + e.getMessage());
        }
    }

    /**
     * Sube la ficha médica al nodo privado del usuario.
     * @param db la base local
     * @param uid id del usuario
     * @throws Exception si Firebase no responde a tiempo
     */
    private static void subirPerfil(RedSOSDb db, String uid) throws Exception {
        String[] perfil = db.obtenerPerfilSinSincronizar();
        if (perfil == null) return;

        Map<String, Object> datos = new HashMap<>();
        datos.put("nombre", perfil[0]);
        datos.put("rut", perfil[1]);
        datos.put("celular", perfil[2]);
        datos.put("correo", perfil[3]);
        datos.put("tipo_sangre", perfil[4]);
        datos.put("alergias", perfil[5]);
        datos.put("enfermedades", perfil[6]);
        datos.put("medicamentos", perfil[7]);
        datos.put("contacto_emergencia", perfil[8]);
        datos.put("telefono_emergencia", perfil[9]);
        datos.put("observaciones", perfil[10]);
        datos.put("actualizado", System.currentTimeMillis());

        esperar(FirebaseRefs.nodoUsuario(uid).child(FirebaseRefs.NODO_PERFIL).setValue(datos));

        // Si el usuario editó el perfil mientras se subía, no lo marco:
        // así la versión nueva se sube en la próxima vuelta
        if (Arrays.equals(perfil, db.obtenerPerfilSinSincronizar())) {
            db.marcarPerfilSincronizado();
        }
    }

    /**
     * Sube los contactos nuevos o editados. Se usa el id local como clave
     * para que al editar un contacto se reemplace el mismo nodo.
     * @param db la base local
     * @param uid id del usuario
     * @throws Exception si Firebase no responde a tiempo
     */
    private static void subirContactos(RedSOSDb db, String uid) throws Exception {
        DatabaseReference refContactos = FirebaseRefs.nodoUsuario(uid)
                .child(FirebaseRefs.NODO_CONTACTOS);
        for (String[] c : db.obtenerContactosSinSincronizarCompletos()) {
            Map<String, Object> datos = new HashMap<>();
            datos.put("nombre", c[1]);
            datos.put("parentesco", c[2]);
            datos.put("telefono", c[3]);
            esperar(refContactos.child(c[0]).setValue(datos));
            db.marcarContactoSincronizado(Integer.parseInt(c[0]));
        }
    }

    /**
     * Sube los reportes. Cada uno recibe una clave única con push().getKey()
     * que se guarda en SQLite antes de subir (ver columna firebase_key).
     * @param db la base local
     * @param uid id del usuario
     * @throws Exception si Firebase no responde a tiempo
     */
    private static void subirReportes(RedSOSDb db, String uid) throws Exception {
        List<String[]> reportes = db.obtenerReportesSinSincronizar();
        for (String[] r : reportes) {
            int idLocal = Integer.parseInt(r[0]);
            String tipo = r[1];

            // Los "estoy bien" son datos personales, no van al mapa público
            DatabaseReference destino = esCheckinPrivado(tipo)
                    ? FirebaseRefs.nodoUsuario(uid).child(FirebaseRefs.NODO_CHECKINS)
                    : FirebaseRefs.reportes();

            String clave = r[7];
            if (clave == null) {
                clave = destino.push().getKey();
                db.guardarClaveFirebase(idLocal, clave);
            }

            Map<String, Object> datos = new HashMap<>();
            datos.put("tipo", tipo);
            datos.put("descripcion", r[2]);
            datos.put("lat", Double.parseDouble(r[3]));
            datos.put("lon", Double.parseDouble(r[4]));
            datos.put("fecha", Long.parseLong(r[6]));
            datos.put("uid", uid);

            esperar(destino.child(clave).setValue(datos));
            db.marcarReporteSincronizado(idLocal);
        }
        if (!reportes.isEmpty()) {
            Log.i(TAG, reportes.size() + " reportes subidos a Firebase");
        }
    }

    /**
     * @param tipo el tipo del reporte
     * @return true si es un check-in de "estoy bien" (se guarda privado)
     */
    public static boolean esCheckinPrivado(String tipo) {
        return "Seguro".equals(tipo) || "Estoy bien".equals(tipo);
    }

    /**
     * Espera a que termine una tarea de Firebase. Solo se puede usar
     * fuera del hilo principal.
     * @param tarea la tarea de Firebase
     * @param <T> el tipo del resultado
     * @return el resultado de la tarea
     * @throws Exception si falla o no responde en {@link #TIMEOUT_SEGUNDOS} segundos
     */
    static <T> T esperar(Task<T> tarea) throws Exception {
        return Tasks.await(tarea, TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
    }
}
