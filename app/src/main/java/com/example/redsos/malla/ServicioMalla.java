package com.example.redsos.malla;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.example.redsos.MainActivity;
import com.example.redsos.R;

/**
 * Foreground Service que mantiene la red mallada encendida aunque la app
 * quede en segundo plano: en una emergencia el celular tiene que seguir
 * pasando los SOS de otros aunque la persona no tenga la app abierta.
 * Android obliga a mostrar una notificación mientras corre.
 */
public class ServicioMalla extends Service {

    private static final String CANAL = "red_malla";
    private static final int ID_NOTIFICACION = 7;
    private static final String ACCION_DETENER = "com.example.redsos.malla.DETENER";

    private NodoMalla.Oyente oyente;

    /** Enciende la malla si están los permisos. */
    public static void iniciar(Context ctx) {
        if (!RedMalla.tienePermisos(ctx)) return;
        ContextCompat.startForegroundService(ctx, new Intent(ctx, ServicioMalla.class));
    }

    public static void detener(Context ctx) {
        ctx.stopService(new Intent(ctx, ServicioMalla.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CANAL, "Red SOS sin internet",
                NotificationManager.IMPORTANCE_LOW));

        ServiceCompat.startForeground(this, ID_NOTIFICACION, notificacion(0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);

        RedMalla red = RedMalla.get(this);
        oyente = new NodoMalla.Oyente() {
            @Override
            public void alRecibir(MensajeMalla mensaje) {
                nm.notify(ID_NOTIFICACION, notificacion(red.cantidadVecinos()));
            }

            @Override
            public void alCambiarVecinos(int cantidad) {
                nm.notify(ID_NOTIFICACION, notificacion(cantidad));
            }
        };
        red.agregarOyente(oyente);
        red.iniciar();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACCION_DETENER.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        RedMalla red = RedMalla.get(this);
        red.quitarOyente(oyente);
        red.detener();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification notificacion(int vecinos) {
        PendingIntent abrir = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent detener = PendingIntent.getService(this, 1,
                new Intent(this, ServicioMalla.class).setAction(ACCION_DETENER),
                PendingIntent.FLAG_IMMUTABLE);
        String texto = vecinos == 0
                ? "Buscando celulares cercanos con RedSOS…"
                : vecinos + (vecinos == 1 ? " celular conectado" : " celulares conectados")
                        + " · los SOS se reenvían sin internet";
        return new NotificationCompat.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_malla)
                .setContentTitle("Red SOS activa")
                .setContentText(texto)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(abrir)
                .addAction(0, "Detener", detener)
                .build();
    }
}
