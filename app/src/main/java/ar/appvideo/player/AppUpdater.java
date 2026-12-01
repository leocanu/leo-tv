package ar.appvideo.player;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

public class AppUpdater {

    public static final String GITHUB_VERSION_URL = "https://raw.githubusercontent.com/leocanu/Chain-Reaction-Music-Updates/main/leotv/latest.json";

    public static class UpdateInfo {
        public final int versionCode;
        public final String versionName;
        public final String apkUrl;
        public final String changelog;
        public final boolean mandatory;

        public UpdateInfo(int versionCode, String versionName, String apkUrl, String changelog, boolean mandatory) {
            this.versionCode = versionCode;
            this.versionName = versionName != null ? versionName : "";
            this.apkUrl = apkUrl != null ? apkUrl : "";
            this.changelog = changelog != null ? changelog : "";
            this.mandatory = mandatory;
        }
    }

    public interface CheckCallback {
        void onUpdateAvailable(UpdateInfo info);

        void onNoUpdate();

        void onError(String message);
    }

    public static int getCurrentVersionCode(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 15;
        }
    }

    public static String getCurrentVersionName(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0.15.0";
        }
    }

    public static void check(final Context ctx, final CheckCallback callback) {
        new Thread(() -> {
            try {
                String fullUrl = GITHUB_VERSION_URL + (GITHUB_VERSION_URL.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis();
                URL url = new URL(fullUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("User-Agent", "LeoTV-Android/" + getCurrentVersionName(ctx));

                if (conn.getResponseCode() != 200) {
                    if (callback != null) {
                        if (conn.getResponseCode() == 404) {
                            // Si aún no se publicó release en GitHub, la versión instalada es la más reciente
                            callback.onNoUpdate();
                        } else {
                            callback.onError("Servidor de actualización no disponible (Código " + conn.getResponseCode() + ")");
                        }
                    }
                    return;
                }

                InputStream in = conn.getInputStream();
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int read;
                while ((read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                }
                in.close();

                String jsonStr = new String(out.toByteArray(), "UTF-8");
                JSONObject obj = new JSONObject(jsonStr);

                int remoteCode = obj.optInt("versionCode", 0);
                String remoteName = obj.optString("versionName", "");
                String apkUrl = obj.optString("apkUrl", obj.optString("url", ""));
                String changelog = obj.optString("changelog", obj.optString("notes", "Mejoras de rendimiento y estabilidad."));
                boolean mandatory = obj.optBoolean("mandatory", false);

                int currentCode = getCurrentVersionCode(ctx);

                if (remoteCode > currentCode && !apkUrl.isEmpty()) {
                    UpdateInfo info = new UpdateInfo(remoteCode, remoteName, apkUrl, changelog, mandatory);
                    if (callback != null)
                        callback.onUpdateAvailable(info);
                } else {
                    if (callback != null)
                        callback.onNoUpdate();
                }
            } catch (Exception e) {
                if (callback != null)
                    callback.onError(e.getMessage());
            }
        }, "LeoTV-UpdateCheck").start();
    }

    public static void showUpdateDialog(final Activity act, final UpdateInfo info) {
        act.runOnUiThread(() -> {
            if (act.isFinishing() || act.isDestroyed())
                return;

            final android.app.Dialog dialog = new android.app.Dialog(act,
                    android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
            dialog.setCancelable(!info.mandatory);

            LinearLayout root = new LinearLayout(act);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setBackgroundColor(Color.argb(200, 10, 12, 18));

            LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            float d = act.getResources().getDisplayMetrics().density;
            int p24 = Math.round(24 * d);
            int p16 = Math.round(16 * d);
            box.setPadding(p24, p24, p24, p24);

            GradientDrawable boxBg = new GradientDrawable();
            boxBg.setColor(Color.rgb(24, 28, 40));
            boxBg.setCornerRadius(Math.round(16 * d));
            boxBg.setStroke(Math.round(2 * d), Color.rgb(129, 107, 245));
            box.setBackground(boxBg);
            box.setLayoutParams(new LinearLayout.LayoutParams(Math.round(520 * d), -2));

            // Título
            TextView title = new TextView(act);
            title.setText("🚀  Nueva actualización: Leo TV " + info.versionName);
            title.setTextSize(20);
            title.setTextColor(Color.WHITE);
            title.setTypeface(null, Typeface.BOLD);
            box.addView(title);

            // Subtítulo
            TextView sub = new TextView(act);
            sub.setText("Hay una nueva versión disponible en GitHub (" + info.versionName + ").");
            sub.setTextSize(13);
            sub.setTextColor(Color.rgb(180, 190, 212));
            sub.setPadding(0, Math.round(4 * d), 0, Math.round(12 * d));
            box.addView(sub);

            // Novedades (Changelog)
            TextView clTitle = new TextView(act);
            clTitle.setText("Novedades:");
            clTitle.setTextSize(14);
            clTitle.setTextColor(Color.rgb(245, 197, 66));
            clTitle.setTypeface(null, Typeface.BOLD);
            box.addView(clTitle);

            TextView clText = new TextView(act);
            clText.setText(info.changelog);
            clText.setTextSize(13);
            clText.setTextColor(Color.WHITE);
            clText.setPadding(0, Math.round(4 * d), 0, Math.round(16 * d));
            box.addView(clText);

            // Barra de progreso de descarga (inicialmente oculta)
            final ProgressBar bar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(false);
            bar.setMax(100);
            bar.setProgress(0);
            bar.setVisibility(View.GONE);
            box.addView(bar, new LinearLayout.LayoutParams(-1, Math.round(18 * d)));

            final TextView progressText = new TextView(act);
            progressText.setTextSize(12);
            progressText.setTextColor(Color.LTGRAY);
            progressText.setVisibility(View.GONE);
            progressText.setPadding(0, Math.round(4 * d), 0, Math.round(12 * d));
            box.addView(progressText);

            // Botones de acción
            final LinearLayout btnRow = new LinearLayout(act);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.END);
            box.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));

            final Button btnUpdate = new Button(act);
            btnUpdate.setText("▶  Actualizar ahora");
            btnUpdate.setTextColor(Color.WHITE);
            btnUpdate.setTextSize(14);
            btnUpdate.setTypeface(null, Typeface.BOLD);
            btnUpdate.setAllCaps(false);
            btnUpdate.setFocusable(true);
            btnUpdate.setPadding(p16, Math.round(8 * d), p16, Math.round(8 * d));
            GradientDrawable ub = new GradientDrawable();
            ub.setColor(Color.rgb(129, 107, 245));
            ub.setCornerRadius(Math.round(10 * d));
            btnUpdate.setBackground(ub);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-2, Math.round(44 * d));
            ulp.setMargins(0, 0, Math.round(10 * d), 0);
            btnRow.addView(btnUpdate, ulp);

            final Button btnLater = new Button(act);
            btnLater.setText("Más tarde");
            btnLater.setTextColor(Color.LTGRAY);
            btnLater.setTextSize(14);
            btnLater.setAllCaps(false);
            btnLater.setFocusable(true);
            btnLater.setPadding(p16, Math.round(8 * d), p16, Math.round(8 * d));
            GradientDrawable lb = new GradientDrawable();
            lb.setColor(Color.rgb(44, 50, 68));
            lb.setCornerRadius(Math.round(10 * d));
            btnLater.setBackground(lb);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, Math.round(44 * d));
            if (!info.mandatory) {
                btnRow.addView(btnLater, llp);
            }

            btnUpdate.setOnFocusChangeListener((v, f) -> {
                GradientDrawable g = new GradientDrawable();
                g.setColor(f ? Color.rgb(150, 130, 255) : Color.rgb(129, 107, 245));
                g.setCornerRadius(Math.round(10 * d));
                if (f)
                    g.setStroke(Math.round(2 * d), Color.WHITE);
                btnUpdate.setBackground(g);
            });

            btnLater.setOnFocusChangeListener((v, f) -> {
                GradientDrawable g = new GradientDrawable();
                g.setColor(f ? Color.rgb(64, 72, 96) : Color.rgb(44, 50, 68));
                g.setCornerRadius(Math.round(10 * d));
                if (f)
                    g.setStroke(Math.round(2 * d), Color.WHITE);
                btnLater.setBackground(g);
            });

            btnLater.setOnClickListener(v -> dialog.dismiss());

            btnUpdate.setOnClickListener(v -> {
                btnUpdate.setEnabled(false);
                btnLater.setEnabled(false);
                bar.setVisibility(View.VISIBLE);
                progressText.setVisibility(View.VISIBLE);
                progressText.setText("Descargando actualización desde GitHub...");

                new Thread(() -> {
                    try {
                        String currentTarget = info.apkUrl;
                        HttpURLConnection dConn = null;
                        int redirects = 0;
                        while (redirects < 6) {
                            URL dUrl = new URL(currentTarget);
                            dConn = (HttpURLConnection) dUrl.openConnection();
                            dConn.setInstanceFollowRedirects(true);
                            dConn.setConnectTimeout(15000);
                            dConn.setReadTimeout(45000);
                            dConn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
                            int responseCode = dConn.getResponseCode();
                            if (responseCode == HttpURLConnection.HTTP_MOVED_PERM || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                                    || responseCode == 307 || responseCode == 308) {
                                String redirectUrl = dConn.getHeaderField("Location");
                                if (redirectUrl != null && !redirectUrl.isEmpty()) {
                                    currentTarget = redirectUrl;
                                    redirects++;
                                    continue;
                                }
                            }
                            if (responseCode >= 400 && !currentTarget.contains("Chain-Reaction-Music-Updates")) {
                                currentTarget = "https://raw.githubusercontent.com/leocanu/Chain-Reaction-Music-Updates/main/leotv/LeoTV.apk";
                                redirects++;
                                continue;
                            }
                            break;
                        }

                        final int length = dConn.getContentLength();
                        if (length <= 0) {
                            act.runOnUiThread(() -> bar.setIndeterminate(true));
                        }
                        InputStream in = dConn.getInputStream();

                        File cacheDir = act.getExternalCacheDir();
                        if (cacheDir == null)
                            cacheDir = act.getCacheDir();
                        File apkFile = new File(cacheDir, "leotv-update.apk");
                        if (apkFile.exists())
                            apkFile.delete();

                        FileOutputStream fos = new FileOutputStream(apkFile);
                        byte[] buffer = new byte[16384];
                        long total = 0;
                        long lastUiUpdate = 0;
                        int count;
                        while ((count = in.read(buffer)) != -1) {
                            total += count;
                            fos.write(buffer, 0, count);
                            long now = System.currentTimeMillis();
                            if (now - lastUiUpdate >= 120 || (length > 0 && total >= length)) {
                                lastUiUpdate = now;
                                final long currentTotal = total;
                                final double curMb = currentTotal / (1024.0 * 1024.0);
                                if (length > 0) {
                                    final int pct = (int) Math.min(100, (currentTotal * 100L) / length);
                                    final double totMb = length / (1024.0 * 1024.0);
                                    act.runOnUiThread(() -> {
                                        bar.setIndeterminate(false);
                                        bar.setProgress(pct);
                                        progressText.setText(String.format(Locale.US,
                                                "Descargando: %d%% (%.1f MB / %.1f MB)", pct, curMb, totMb));
                                    });
                                } else {
                                    act.runOnUiThread(() -> progressText.setText(String.format(Locale.US,
                                            "Descargando: %.1f MB...", curMb)));
                                }
                            }
                        }
                        fos.flush();
                        fos.close();
                        in.close();

                        // Validar integridad y versión del APK antes de iniciar la instalación
                        String validationError = validateDownloadedApk(act, apkFile);
                        if (validationError != null) {
                            act.runOnUiThread(() -> {
                                bar.setIndeterminate(false);
                                progressText.setText("⚠️ " + validationError);
                                btnUpdate.setEnabled(true);
                                btnLater.setEnabled(true);
                            });
                            return;
                        }

                        act.runOnUiThread(() -> {
                            bar.setIndeterminate(false);
                            bar.setProgress(100);
                            progressText.setText("¡Descarga completa! Preparando instalador...");

                            if (!ensureInstallPermission(act)) {
                                progressText.setText("Habilitá 'Instalar apps desconocidas' para Leo TV y volvé a tocar Actualizar.");
                                btnUpdate.setEnabled(true);
                                btnLater.setEnabled(true);
                                return;
                            }

                            dialog.dismiss();
                            installApkModern(act, apkFile);
                        });
                    } catch (Exception ex) {
                        act.runOnUiThread(() -> {
                            bar.setIndeterminate(false);
                            progressText.setText("Error en la descarga: " + ex.getMessage());
                            btnUpdate.setEnabled(true);
                            btnLater.setEnabled(true);
                        });
                    }
                }, "LeoTV-ApkDownload").start();
            });

            root.addView(box);
            dialog.setContentView(root);
            dialog.show();
            btnUpdate.requestFocus();
        });
    }

    private static String validateDownloadedApk(Context ctx, File apkFile) {
        if (apkFile == null || !apkFile.exists() || apkFile.length() < 100_000) {
            return "El archivo descargado está incompleto o dañado.";
        }
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pkgInfo = pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), 0);
            if (pkgInfo == null) {
                return "No se pudo leer el paquete APK descargado.";
            }
            if (!ctx.getPackageName().equals(pkgInfo.packageName)) {
                return "El paquete descargado no corresponde a Leo TV (" + pkgInfo.packageName + ").";
            }
            int installedCode = getCurrentVersionCode(ctx);
            if (pkgInfo.versionCode <= installedCode) {
                return "La APK no es más reciente que la versión instalada (v" + pkgInfo.versionName + ").";
            }
            return null;
        } catch (Exception e) {
            return null; // Permitir continuar si algún TV Box restringe getPackageArchiveInfo
        }
    }

    private static boolean ensureInstallPermission(Activity act) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                if (!act.getPackageManager().canRequestPackageInstalls()) {
                    Toast.makeText(act,
                            "Permití instalar actualizaciones para Leo TV y volvé atrás.",
                            Toast.LENGTH_LONG).show();
                    try {
                        Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + act.getPackageName()));
                        permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        act.startActivity(permIntent);
                    } catch (Exception fallbackEx) {
                        try {
                            Intent secIntent = new Intent(Settings.ACTION_SECURITY_SETTINGS);
                            secIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            act.startActivity(secIntent);
                        } catch (Exception ignored) {
                        }
                    }
                    return false;
                }
            } catch (Exception ignored) {
            }
        }
        return true;
    }

    private static void installApkModern(final Activity act, final File apkFile) {
        new Thread(() -> {
            PackageInstaller.Session session = null;
            int sessionId = -1;
            PackageInstaller installer = act.getPackageManager().getPackageInstaller();
            try {
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(act.getPackageName());
                params.setSize(apkFile.length());

                sessionId = installer.createSession(params);
                session = installer.openSession(sessionId);

                try (InputStream in = new FileInputStream(apkFile);
                     OutputStream out = session.openWrite("base.apk", 0, apkFile.length())) {
                    byte[] buf = new byte[65536];
                    int r;
                    while ((r = in.read(buf)) != -1) {
                        out.write(buf, 0, r);
                    }
                    session.fsync(out);
                }

                Intent callbackIntent = new Intent(act, UpdateInstallReceiver.class);
                callbackIntent.setAction(UpdateInstallReceiver.ACTION_INSTALL_RESULT);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) {
                    flags |= PendingIntent.FLAG_MUTABLE;
                }
                PendingIntent pi = PendingIntent.getBroadcast(act, sessionId, callbackIntent, flags);
                session.commit(pi.getIntentSender());
                session.close();
                session = null;
            } catch (Exception e) {
                if (session != null) {
                    try {
                        session.abandon();
                    } catch (Exception ignored) {
                    }
                    try {
                        session.close();
                    } catch (Exception ignored) {
                    }
                } else if (sessionId >= 0) {
                    try {
                        installer.abandonSession(sessionId);
                    } catch (Exception ignored) {
                    }
                }
                // Fallback clásico con FileProvider si PackageInstaller falla en algún TV Box
                act.runOnUiThread(() -> installApkLegacyFileProvider(act, apkFile));
            }
        }, "LeoTV-PackageInstaller").start();
    }

    private static void installApkLegacyFileProvider(Activity act, File apkFile) {
        try {
            Uri apkUri = FileProvider.getUriForFile(
                    act,
                    act.getPackageName() + ".fileprovider",
                    apkFile);
            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            installIntent.setFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(installIntent);
        } catch (Exception ex) {
            Toast.makeText(act, "Error al iniciar instalador: " + ex.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }
}
