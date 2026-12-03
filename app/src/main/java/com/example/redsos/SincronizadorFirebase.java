package com.example.redsos;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Log;

import com.example.redsos.db.RedSOSDb;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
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
    private static final int LADO_MAXIMO_FOTO = 1600;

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
            boolean deMalla = "1".equals(r[8]);
            if (deMalla) {
                // Llegó de otro celular sin internet: este celular hace de puente
                datos.put("malla", true);
            }

            // Si el reporte tiene foto, primero se sube a Storage y en la base
            // queda guardada la URL https de descarga
            String rutaFoto = r[5];
            if (rutaFoto != null && !esCheckinPrivado(tipo) && new File(rutaFoto).exists()) {
                datos.put("fotoUrl", subirFoto(rutaFoto, uid, clave));
            }

            try {
                esperar(destino.child(clave).setValue(datos));
            } catch (Exception e) {
                // Con la malla varios celulares pueden tener el mismo reporte: si otro
                // ya lo subió, las reglas no dejan sobrescribirlo. Eso no es un error,
                // el reporte ya está en la nube, así que se marca como subido
                if (!yaEstaEnLaNube(destino.child(clave))) throw e;
            }
            db.marcarReporteSincronizado(idLocal);
        }
        if (!reportes.isEmpty()) {
            Log.i(TAG, reportes.size() + " reportes subidos a Firebase");
        }
    }

    /**
     * Sube la foto de evidencia a Firebase Storage en reportes/{uid}/{clave}.jpg.
     * Si se reintenta se sobrescribe el mismo archivo, no queda duplicado.
     *
     * @param rutaFoto ruta local de la foto que tomó la cámara
     * @param uid id del usuario (carpeta en Storage)
     * @param clave clave del reporte, se usa como nombre del archivo
     * @return la URL https para descargar la foto
     * @throws Exception si la foto no se puede leer o Storage no responde
     */
    private static String subirFoto(String rutaFoto, String uid, String clave) throws Exception {
        byte[] jpg = comprimirFoto(rutaFoto);
        StorageReference ref = FirebaseRefs.fotoReporte(uid, clave);
        StorageMetadata metadata = new StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .build();
        esperar(ref.putBytes(jpg, metadata));
        Uri url = esperar(ref.getDownloadUrl());
        return url.toString();
    }

    /**
     * Achica la foto antes de subirla. Una foto de cámara pesa varios MB y
     * en una emergencia la señal es mala, así que se deja en máximo
     * {@link #LADO_MAXIMO_FOTO} px y calidad 80.
     * Como se vuelve a codificar, el JPG nuevo no lleva los datos EXIF
     * (entre ellos el GPS de la foto), por eso antes se lee la orientación
     * para que la foto no quede girada.
     *
     * @param ruta ruta de la foto original
     * @return los bytes del JPG comprimido
     * @throws IOException si no se puede leer la foto
     */
    private static byte[] comprimirFoto(String ruta) throws IOException {
        BitmapFactory.Options opciones = new BitmapFactory.Options();
        opciones.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(ruta, opciones);

        int escala = 1;
        while (Math.max(opciones.outWidth, opciones.outHeight) / (escala * 2) >= LADO_MAXIMO_FOTO) {
            escala *= 2;
        }
        opciones.inJustDecodeBounds = false;
        opciones.inSampleSize = escala;
        Bitmap bitmap = BitmapFactory.decodeFile(ruta, opciones);
        if (bitmap == null) {
            throw new IOException("no se pudo leer la foto " + ruta);
        }

        int grados = gradosRotacion(ruta);
        if (grados != 0) {
            Matrix matriz = new Matrix();
            matriz.postRotate(grados);
            Bitmap girado = Bitmap.createBitmap(bitmap, 0, 0,
                    bitmap.getWidth(), bitmap.getHeight(), matriz, true);
            bitmap.recycle();
            bitmap = girado;
        }

        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, salida);
        bitmap.recycle();
        return salida.toByteArray();
    }

    /**
     * @param ruta ruta de la foto
     * @return cuántos grados hay que girarla según su EXIF (0, 90, 180 o 270)
     * @throws IOException si no se puede leer el archivo
     */
    private static int gradosRotacion(String ruta) throws IOException {
        int orientacion = new ExifInterface(ruta).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        switch (orientacion) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                return 90;
            case ExifInterface.ORIENTATION_ROTATE_180:
                return 180;
            case ExifInterface.ORIENTATION_ROTATE_270:
                return 270;
            default:
                return 0;
        }
    }

    /**
     * @param ref el nodo del reporte
     * @return true si alguien ya subió ese reporte (por ejemplo otro celular de la malla)
     */
    private static boolean yaEstaEnLaNube(DatabaseReference ref) {
        try {
            return esperar(ref.get()).exists();
        } catch (Exception e) {
            return false;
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
