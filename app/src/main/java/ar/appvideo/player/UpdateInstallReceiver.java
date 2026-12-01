package ar.appvideo.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Receptor de resultados de sesión de PackageInstaller para actualizaciones de Leo TV.
 */
public class UpdateInstallReceiver extends BroadcastReceiver {

    private static final String TAG = "UpdateInstallReceiver";
    public static final String ACTION_INSTALL_RESULT = "ar.appvideo.player.ACTION_UPDATE_INSTALL_RESULT";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Log.i(TAG, "PackageInstaller status=" + status + " msg=" + msg);

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmIntent = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmIntent != null) {
                try {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(confirmIntent);
                } catch (Exception e) {
                    Log.e(TAG, "No se pudo abrir confirmación de instalación: " + e.getMessage());
                    showToast(context, "No se pudo abrir el instalador del sistema.");
                }
            }
            return;
        }

        if (status == PackageInstaller.STATUS_SUCCESS) {
            showToast(context, "✅ Leo TV actualizada correctamente.");
            return;
        }

        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            showToast(context, "Actualización cancelada por el usuario.");
            return;
        }

        String reason;
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                reason = "Conflicto de firma con la versión instalada.";
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                reason = "Espacio insuficiente en el dispositivo para actualizar.";
                break;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                reason = "El paquete APK descargado no es válido.";
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                reason = "El paquete no es compatible con este dispositivo.";
                break;
            default:
                reason = (msg != null && !msg.isEmpty()) ? msg : "Error desconocido (" + status + ")";
                break;
        }
        showToast(context, "No se pudo completar la instalación: " + reason);
    }

    private static void showToast(final Context context, final String text) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_LONG).show());
    }
}
