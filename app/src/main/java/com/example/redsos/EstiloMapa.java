package com.example.redsos;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.Log;

import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.model.MapStyleOptions;

/**
 * Aplica el estilo oscuro al mapa de Google cuando el celular está en modo oscuro.
 * Sin esto la app se ponía oscura pero el mapa seguía blanco y encandilaba.
 * Se usa en la pantalla principal y en la pantalla del mapa.
 */
public final class EstiloMapa {

    private static final String TAG = "EstiloMapa";

    private EstiloMapa() {}

    /**
     * @param ctx el contexto de la pantalla
     * @return true si el sistema está en modo oscuro
     */
    public static boolean esModoOscuro(Context ctx) {
        int modo = ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return modo == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Pone el estilo de res/raw/mapa_oscuro.json si corresponde.
     * Si el JSON tuviera un error el mapa sigue funcionando con su estilo normal.
     *
     * @param ctx el contexto de la pantalla
     * @param mapa el mapa ya cargado (después de onMapReady)
     */
    public static void aplicar(Context ctx, GoogleMap mapa) {
        if (!esModoOscuro(ctx)) return;
        try {
            boolean ok = mapa.setMapStyle(
                    MapStyleOptions.loadRawResourceStyle(ctx, R.raw.mapa_oscuro));
            if (!ok) Log.w(TAG, "el estilo oscuro del mapa no se pudo leer");
        } catch (Resources.NotFoundException e) {
            Log.w(TAG, "no se encontró el estilo oscuro del mapa");
        }
    }
}
