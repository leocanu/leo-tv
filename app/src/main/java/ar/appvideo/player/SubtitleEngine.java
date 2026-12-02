package ar.appvideo.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;

import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Motor de subtítulos automáticos en español usando la API de OpenSubtitles v3 y SubtitleCat.
 */
public final class SubtitleEngine {

    public static final class SubtitleTrack {
        public final String id;
        public final String lang;
        public final String label;
        public final String url;

        public SubtitleTrack(String id, String lang, String label, String url) {
            this.id = id;
            this.lang = lang;
            this.label = label;
            this.url = url;
        }
    }

    public interface SubtitleCallback {
        void onSubtitlesLoaded(List<SubtitleTrack> tracks);
    }

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "subtitle-resolver");
        t.setDaemon(true);
        return t;
    });

    private SubtitleEngine() {}

    // --- Preferencias visuales de subtítulos (estilo Vyse TV) ---
    private static final String PREF_SUB_STYLE = "leotv_subtitle_style";
    public static final int BG_SEMITRANSPARENT = 0;
    public static final int BG_SOLID = 1;
    public static final int BG_NONE = 2;

    public static final class SubtitleStyle {
        public String defaultLang; // "es", "en", "pt", "off"
        public int textSizeSp;     // 18, 22, 26, 32, 40
        public boolean bold;
        public boolean italic;
        public int textColor;      // Color.WHITE, amarillo, cian, verde
        public int bgMode;         // BG_SEMITRANSPARENT, BG_SOLID, BG_NONE

        public SubtitleStyle(String defaultLang, int textSizeSp, boolean bold, boolean italic, int textColor, int bgMode) {
            this.defaultLang = defaultLang;
            this.textSizeSp = textSizeSp;
            this.bold = bold;
            this.italic = italic;
            this.textColor = textColor;
            this.bgMode = bgMode;
        }

        public int resolvedBackgroundColor() {
            if (bgMode == BG_SOLID) return Color.argb(245, 0, 0, 0);
            if (bgMode == BG_NONE) return Color.TRANSPARENT;
            return Color.argb(175, 0, 0, 0);
        }

        public Typeface resolvedTypeface() {
            int style = Typeface.NORMAL;
            if (bold && italic) style = Typeface.BOLD_ITALIC;
            else if (bold) style = Typeface.BOLD;
            else if (italic) style = Typeface.ITALIC;
            return Typeface.create(Typeface.SANS_SERIF, style);
        }
    }

    public static SubtitleStyle loadStyle(Context ctx) {
        if (ctx == null) {
            return new SubtitleStyle("es", 24, true, false, Color.WHITE, BG_SEMITRANSPARENT);
        }
        SharedPreferences sp = ctx.getSharedPreferences(PREF_SUB_STYLE, Context.MODE_PRIVATE);
        return new SubtitleStyle(
                sp.getString("lang", "es"),
                sp.getInt("size_sp", 24),
                sp.getBoolean("bold", true),
                sp.getBoolean("italic", false),
                sp.getInt("color", Color.WHITE),
                sp.getInt("bg_mode", BG_SEMITRANSPARENT));
    }

    public static void saveStyle(Context ctx, SubtitleStyle s) {
        if (ctx == null || s == null) return;
        ctx.getSharedPreferences(PREF_SUB_STYLE, Context.MODE_PRIVATE).edit()
                .putString("lang", s.defaultLang != null ? s.defaultLang : "es")
                .putInt("size_sp", s.textSizeSp)
                .putBoolean("bold", s.bold)
                .putBoolean("italic", s.italic)
                .putInt("color", s.textColor)
                .putInt("bg_mode", s.bgMode)
                .apply();
    }

    public static void applyStyleToPlayerView(Context ctx, PlayerView playerView) {
        if (ctx == null || playerView == null) return;
        SubtitleView subView = playerView.getSubtitleView();
        if (subView == null) return;
        SubtitleStyle s = loadStyle(ctx);
        int edgeType = (s.bgMode == BG_NONE)
                ? CaptionStyleCompat.EDGE_TYPE_OUTLINE
                : CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW;
        CaptionStyleCompat styleCompat = new CaptionStyleCompat(
                s.textColor,
                s.resolvedBackgroundColor(),
                Color.TRANSPARENT,
                edgeType,
                Color.BLACK,
                s.resolvedTypeface());
        subView.setApplyEmbeddedStyles(false);
        subView.setApplyEmbeddedFontSizes(false);
        subView.setStyle(styleCompat);
        subView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, s.textSizeSp);
    }

    /**
     * Busca subtítulos en español en OpenSubtitles v3.
     */
    public static void findSpanishSubtitlesAsync(String title, int year, boolean isSeries, String imdbId,
            SubtitleCallback callback) {
        EXECUTOR.execute(() -> {
            List<SubtitleTrack> results = new ArrayList<>();
            try {
                String targetId = imdbId;
                if (targetId == null || !targetId.startsWith("tt")) {
                    targetId = resolveImdbId(title, year, isSeries);
                }

                if (targetId != null && targetId.startsWith("tt")) {
                    String type = isSeries ? "series" : "movie";
                    String queryUrl = "https://opensubtitles-v3.strem.io/subtitles/" + type + "/" + targetId + ".json";
                    HttpURLConnection conn = (HttpURLConnection) new URL(queryUrl).openConnection();
                    conn.setRequestProperty("User-Agent", HttpSupport.USER_AGENT);
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(6000);
                    if (conn.getResponseCode() == 200) {
                        String body = readStreamToString(conn.getInputStream());
                        JSONObject json = new JSONObject(body);
                        JSONArray subs = json.optJSONArray("subtitles");
                        if (subs != null) {
                            for (int i = 0; i < subs.length(); i++) {
                                JSONObject s = subs.getJSONObject(i);
                                String lang = s.optString("lang", "").toLowerCase();
                                String subUrl = s.optString("url", "");
                                if (!subUrl.isEmpty() && (lang.equals("spa") || lang.equals("es") || lang.contains("spanish") || lang.equals("es-419") || lang.equals("es-es"))) {
                                    String id = s.optString("id", "sub_" + i);
                                    String label = "Español " + (lang.contains("419") ? "Latino" : "") + " (OpenSubtitles #" + (results.size() + 1) + ")";
                                    results.add(new SubtitleTrack(id, "es", label, subUrl));
                                    if (results.size() >= 5) break; // Máximo 5 mejores opciones
                                }
                            }
                        }
                    }
                    conn.disconnect();
                }
            } catch (Throwable ignored) {
            }

            if (callback != null) {
                callback.onSubtitlesLoaded(results);
            }
        });
    }

    /**
     * Resuelve el ID de IMDb buscando en TMDB o Sugerencias.
     */
    private static String resolveImdbId(String title, int year, boolean isSeries) {
        if (title == null || title.trim().isEmpty()) return null;
        try {
            String q = title.replaceAll("\\s*(?:[·|\\-|–—]\\s*)?(?i)(?:Temporada|Capítulo|Cap\\.?|Ep\\.?|Season|T\\d+).*", "").trim();
            String searchUrl = "https://v3-cinemeta.strem.io/catalog/" + (isSeries ? "series" : "movie") + "/top/search="
                    + java.net.URLEncoder.encode(q, "UTF-8") + ".json";
            HttpURLConnection conn = (HttpURLConnection) new URL(searchUrl).openConnection();
            conn.setRequestProperty("User-Agent", HttpSupport.USER_AGENT);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            if (conn.getResponseCode() == 200) {
                String body = readStreamToString(conn.getInputStream());
                JSONObject json = new JSONObject(body);
                JSONArray metas = json.optJSONArray("metas");
                if (metas != null && metas.length() > 0) {
                    JSONObject first = metas.getJSONObject(0);
                    return first.optString("imdb_id", first.optString("id", null));
                }
            }
            conn.disconnect();
        } catch (Throwable ignored) {}
        return null;
    }

    private static String readStreamToString(InputStream in) {
        if (in == null) return "";
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            in.close();
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
