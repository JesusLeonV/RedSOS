package com.example.redsos;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

/**
 * Junta en un solo lugar las rutas que usa la app en Firebase,
 * igual que ContratoRedSOS lo hace con las tablas de SQLite.
 *
 * <pre>
 * Realtime Database
 * ├── reportes/{pushKey}            reportes públicos del mapa (los ve toda la comunidad)
 * └── usuarios/{uid}/
 *     ├── perfil                     ficha médica (solo la ve su dueño)
 *     ├── contactos/{idLocal}        contactos de emergencia
 *     └── checkins/{pushKey}         "estoy bien" del usuario
 *
 * Storage
 * └── reportes/{uid}/{pushKey}.jpg  fotos de evidencia
 * </pre>
 */
public final class FirebaseRefs {

    /**
     * URL de la Realtime Database (consola de Firebase → Realtime Database).
     * Va escrita acá porque el google-services.json se descargó antes de crear
     * la base y no trae el campo firebase_url. Si la base se creó en otra
     * región (Bélgica o Singapur) la URL termina en firebasedatabase.app
     * y hay que cambiarla.
     */
    public static final String URL_DB = "https://redsos-a093d-default-rtdb.firebaseio.com";

    public static final String NODO_REPORTES = "reportes";
    public static final String NODO_USUARIOS = "usuarios";
    public static final String NODO_PERFIL = "perfil";
    public static final String NODO_CONTACTOS = "contactos";
    public static final String NODO_CHECKINS = "checkins";

    private static FirebaseDatabase database;

    private FirebaseRefs() {}

    /**
     * Devuelve la instancia de la base con la persistencia offline activada:
     * así los reportes que ya se descargaron se siguen viendo sin internet
     * y lo que se escribe sin señal queda en cola hasta que vuelva la conexión.
     * setPersistenceEnabled solo se puede llamar una vez y antes de usar la base,
     * por eso se hace aquí y con synchronized.
     *
     * @return la instancia de FirebaseDatabase de la app
     */
    public static synchronized FirebaseDatabase db() {
        if (database == null) {
            database = FirebaseDatabase.getInstance(URL_DB);
            database.setPersistenceEnabled(true);
        }
        return database;
    }

    /**
     * @return el usuario con sesión iniciada, o null si entró sin cuenta
     */
    public static FirebaseUser usuario() {
        return FirebaseAuth.getInstance().getCurrentUser();
    }

    /**
     * @return referencia al nodo de reportes públicos
     */
    public static DatabaseReference reportes() {
        return db().getReference(NODO_REPORTES);
    }

    /**
     * @param uid id del usuario de Firebase Auth
     * @return referencia al nodo privado del usuario (usuarios/{uid})
     */
    public static DatabaseReference nodoUsuario(String uid) {
        return db().getReference(NODO_USUARIOS).child(uid);
    }

    /**
     * @param uid id del usuario que sube la foto
     * @param clave la clave push del reporte, se usa como nombre del archivo
     * @return referencia en Storage donde va la foto (reportes/{uid}/{clave}.jpg)
     */
    public static StorageReference fotoReporte(String uid, String clave) {
        return FirebaseStorage.getInstance().getReference(NODO_REPORTES)
                .child(uid).child(clave + ".jpg");
    }
}
