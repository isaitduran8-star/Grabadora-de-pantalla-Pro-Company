package com.company.grabadorapantalla.pro;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Actualizaciones automáticas desde GitHub.
 * Consulta update.json en el repositorio, compara versionCode y,
 * si hay una versión nueva, ofrece descargar el APK de Releases
 * e instalarlo con confirmación del usuario.
 */
public final class Actualizador {

    private static final String URL_UPDATE =
            "https://raw.githubusercontent.com/isaitduran8-star/"
                    + "Grabadora-de-pantalla-Pro-Company/main/update.json";
    private static final String PREFS = "grabadora_pro";
    private static final String PREF_AUTO = "actualizaciones_automaticas";

    private Actualizador() {
    }

    public static boolean automaticasActivadas(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(PREF_AUTO, true);
    }

    public static void guardarAutomaticas(Context context, boolean activadas) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(PREF_AUTO, activadas).apply();
    }

    /** Busca actualizaciones. Si manual es false, solo avisa si hay una nueva. */
    public static void buscar(Activity activity, boolean manual) {
        new Thread(() -> {
            try {
                JSONObject datos = descargarJson();
                long versionRemota = datos.getLong("versionCode");
                String versionNombre = datos.optString("versionName", "");
                String urlApk = datos.getString("apkUrl");
                String notas = datos.optString("notes", datos.optString("notas", ""));
                long versionLocal = versionLocal(activity);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    if (versionRemota > versionLocal) {
                        mostrarDialogo(activity, versionNombre, urlApk, notas);
                    } else if (manual) {
                        avisar(activity,
                                "Ya tienes la versión más reciente.");
                    }
                });
            } catch (Exception e) {
                if (manual) {
                    activity.runOnUiThread(() -> avisar(activity,
                            "No se pudo buscar actualizaciones. "
                                    + "Revisa tu conexión a internet."));
                }
            }
        }, "actualizador").start();
    }

    private static long versionLocal(Context context) throws Exception {
        PackageInfo info = context.getPackageManager()
                .getPackageInfo(context.getPackageName(), 0);
        return Build.VERSION.SDK_INT >= 28
                ? info.getLongVersionCode() : info.versionCode;
    }

    private static JSONObject descargarJson() throws Exception {
        HttpURLConnection conexion = (HttpURLConnection)
                new URL(URL_UPDATE).openConnection();
        conexion.setConnectTimeout(10000);
        conexion.setReadTimeout(10000);
        conexion.setRequestProperty("Cache-Control", "no-cache");
        try (BufferedReader lector = new BufferedReader(
                new InputStreamReader(conexion.getInputStream(),
                        StandardCharsets.UTF_8))) {
            StringBuilder texto = new StringBuilder();
            String linea;
            while ((linea = lector.readLine()) != null) {
                texto.append(linea);
            }
            return new JSONObject(texto.toString());
        } finally {
            conexion.disconnect();
        }
    }

    private static void mostrarDialogo(Activity activity, String versionNombre,
                                       String urlApk, String notas) {
        String mensaje = "Hay una nueva versión de Grabadora de pantalla "
                + "Pro Company: " + versionNombre + ".";
        if (!notas.isEmpty()) mensaje += "\n\n" + notas;
        mensaje += "\n\n¿Quieres descargarla e instalarla ahora?";
        new AlertDialog.Builder(activity)
                .setTitle("Actualización disponible")
                .setMessage(mensaje)
                .setPositiveButton("Descargar e instalar",
                        (d, w) -> descargarApk(activity, versionNombre, urlApk))
                .setNegativeButton("Ahora no", null)
                .show();
    }

    private static void descargarApk(Activity activity, String versionNombre,
                                     String urlApk) {
        if (Build.VERSION.SDK_INT >= 26
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            avisar(activity, "Android necesita tu permiso para instalar "
                    + "actualizaciones desde esta aplicación.");
            Intent ajustes = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(ajustes);
            return;
        }
        DownloadManager gestor = (DownloadManager)
                activity.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request solicitud =
                new DownloadManager.Request(Uri.parse(urlApk));
        solicitud.setTitle("Grabadora de pantalla Pro Company " + versionNombre);
        solicitud.setDescription("Descargando actualización");
        solicitud.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        solicitud.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "GrabadoraProCompany-" + versionNombre + ".apk");
        solicitud.setMimeType("application/vnd.android.package-archive");
        long idDescarga = gestor.enqueue(solicitud);
        avisar(activity, "Descargando la actualización. "
                + "Te avisaré cuando termine.");

        BroadcastReceiver receptor = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                long id = intent.getLongExtra(
                        DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id != idDescarga) return;
                try {
                    context.unregisterReceiver(this);
                } catch (IllegalArgumentException ignorado) {
                }
                instalarDescargado(activity, gestor, idDescarga);
            }
        };
        IntentFilter filtro =
                new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(receptor, filtro,
                    Context.RECEIVER_EXPORTED);
        } else {
            activity.registerReceiver(receptor, filtro);
        }
    }

    private static void instalarDescargado(Activity activity,
                                           DownloadManager gestor,
                                           long idDescarga) {
        try (Cursor cursor = gestor.query(
                new DownloadManager.Query().setFilterById(idDescarga))) {
            if (cursor != null && cursor.moveToFirst()) {
                int estado = cursor.getInt(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_STATUS));
                if (estado == DownloadManager.STATUS_SUCCESSFUL) {
                    Uri uri = gestor.getUriForDownloadedFile(idDescarga);
                    Intent instalar = new Intent(Intent.ACTION_VIEW);
                    instalar.setDataAndType(uri,
                            "application/vnd.android.package-archive");
                    instalar.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(instalar);
                    return;
                }
            }
        }
        avisar(activity, "La descarga de la actualización no se completó.");
    }

    private static void avisar(Activity activity, String mensaje) {
        Toast.makeText(activity, mensaje, Toast.LENGTH_LONG).show();
    }
}
