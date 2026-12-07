package ar.appvideo.player;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Motor de reproducción avanzada para Leo TV:
 * - Persistencia de posición exacta para 'Continuar viendo'.
 * - Gestión de pistas de audio (Español Latino, Original, etc.).
 * - Gestión de pistas de subtítulos (Activación, desactivación y selección de idioma).
 * - Control de saltos (+10s, -10s) y formateo de tiempo.
 */
public final class PlaybackEngine {
    private static final String PREF_NAME = "leo_playback_history";
    private static final String KEY_ITEMS = "continue_watching_items";
    private static final String KEY_WATCHED_SET = "watched_episodes_set";
    private static final String KEY_RECENT_PLAYS = "recent_plays_history_v1";
    private static final String KEY_DETAILED_HISTORY = "detailed_watch_history_v1";
    private static final long MIN_RESUME_TIME_MS = 10000; // Al menos 10 segundos para reanudar

    public static class PlaybackProgress {
        public final String id;
        public final String title;
        public final String poster;
        public final long positionMs;
        public final long durationMs;
        public final String provider;
        public final String kind;
        public final long updatedAt;

        public PlaybackProgress(String id, String title, String poster, long positionMs, long durationMs,
                                String provider, String kind, long updatedAt) {
            this.id = id;
            this.title = title != null ? title : "";
            this.poster = poster != null ? poster : "";
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.provider = provider != null ? provider : "CineHax";
            this.kind = kind != null ? kind : "movie";
            this.updatedAt = updatedAt;
        }

        public int getPercentage() {
            if (durationMs <= 0) return 0;
            return (int) Math.min(100, Math.max(0, (positionMs * 100) / durationMs));
        }

        public String getFormattedPosition() {
            return formatTime(positionMs);
        }

        public String getFormattedDuration() {
            return formatTime(durationMs);
        }
    }

    public static class TrackInfo {
        public final int groupIndex;
        public final int trackIndex;
        public final String label;
        public final String language;
        public final boolean isSelected;
        public final Tracks.Group group;

        public TrackInfo(int groupIndex, int trackIndex, String label, String language, boolean isSelected, Tracks.Group group) {
            this.groupIndex = groupIndex;
            this.trackIndex = trackIndex;
            this.label = label;
            this.language = language;
            this.isSelected = isSelected;
            this.group = group;
        }
    }

    private PlaybackEngine() {}

    /** Guarda el progreso actual de visualización */
    public static void saveProgress(Context ctx, String id, String title, String poster,
                                    long positionMs, long durationMs, String provider, String kind) {
        if (ctx == null || id == null || id.trim().isEmpty()) return;

        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        // Si ya vio más del 95% o faltan menos de 60 segundos, se considera terminado y se remueve
        if (durationMs > 0 && (positionMs > (durationMs * 0.95) || (durationMs - positionMs) < 60000)) {
            markWatched(ctx, id);
            removeProgress(ctx, id);
            return;
        }

        // Solo guardar si vio más de 10 segundos
        if (positionMs < MIN_RESUME_TIME_MS) return;

        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            JSONArray updated = new JSONArray();

            // Nuevo objeto
            JSONObject cur = new JSONObject();
            cur.put("id", id);
            cur.put("title", title);
            cur.put("poster", poster);
            cur.put("positionMs", positionMs);
            cur.put("durationMs", durationMs);
            cur.put("provider", provider);
            cur.put("kind", kind);
            cur.put("updatedAt", System.currentTimeMillis());

            updated.put(cur);

            // Mantener hasta 30 elementos sin duplicar
            for (int i = 0; i < arr.length() && updated.length() < 30; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (!id.equals(o.optString("id"))) {
                    updated.put(o);
                }
            }

            sp.edit().putString(KEY_ITEMS, updated.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Actualiza la portada de un contenido existente si estaba vacía */
    public static void updatePoster(Context ctx, String title, String poster) {
        if (ctx == null || title == null || poster == null || poster.isEmpty()) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            boolean changed = false;
            String cleanT = title.replaceAll("\\s*\\(\\d+%.*?\\)", "").trim();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String t = o.optString("title", "");
                String p = o.optString("poster", "");
                if (p.isEmpty() && (t.equalsIgnoreCase(title) || t.equalsIgnoreCase(cleanT) || title.toLowerCase(java.util.Locale.ROOT).contains(t.toLowerCase(java.util.Locale.ROOT)))) {
                    o.put("poster", poster);
                    changed = true;
                }
            }
            if (changed) {
                sp.edit().putString(KEY_ITEMS, arr.toString()).apply();
            }
        } catch (Throwable ignored) {}
    }

    /** Obtiene la posición guardada previa en ms */
    public static long getSavedPosition(Context ctx, String id) {
        if (ctx == null || id == null || id.trim().isEmpty()) return 0;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && id.equals(o.optString("id"))) {
                    return o.optLong("positionMs", 0);
                }
            }
        } catch (Exception ignored) {}
        return 0;
    }

    /** Obtiene el objeto de progreso completo para un contenido o capítulo */
    public static PlaybackProgress getProgress(Context ctx, String id) {
        if (ctx == null || id == null || id.trim().isEmpty()) return null;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && id.equals(o.optString("id"))) {
                    return new PlaybackProgress(
                            o.optString("id"),
                            o.optString("title"),
                            o.optString("poster"),
                            o.optLong("positionMs", 0),
                            o.optLong("durationMs", 0),
                            o.optString("provider", ""),
                            o.optString("kind", "movie"),
                            o.optLong("updatedAt", 0)
                    );
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** Remueve un elemento del historial de continuar viendo */
    public static void removeProgress(Context ctx, String id) {
        if (ctx == null || id == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            JSONArray updated = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && !id.equals(o.optString("id"))) {
                    updated.put(o);
                }
            }
            sp.edit().putString(KEY_ITEMS, updated.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Marca un contenido o capítulo como completado/visto */
    public static void markWatched(Context ctx, String id) {
        if (ctx == null || id == null || id.trim().isEmpty()) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            Set<String> set = new HashSet<>(sp.getStringSet(KEY_WATCHED_SET, new HashSet<>()));
            set.add(id.trim());
            sp.edit().putStringSet(KEY_WATCHED_SET, set).apply();
        } catch (Exception ignored) {}
    }

    /** Comprueba si un contenido o capítulo ya fue visto */
    public static boolean isWatched(Context ctx, String id) {
        if (ctx == null || id == null || id.trim().isEmpty()) return false;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            Set<String> set = sp.getStringSet(KEY_WATCHED_SET, null);
            if (set != null && set.contains(id.trim())) {
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /** Elemento persistente del historial completo de reproducidos recientemente (sobrevive a actualizaciones OTA) */
    public static class RecentPlay {
        public final String title;
        public final String baseTitle;
        public final String originalTitle;
        public final String poster;
        public final String provider;
        public final String kind;
        public final int season;
        public final int episode;
        public final long tmdb;
        public final int year;
        public final String pageUrl;
        public final String streamUrl;
        public final long playedAt;

        public RecentPlay(String title, String baseTitle, String originalTitle, String poster, String provider,
                          String kind, int season, int episode, long tmdb, int year,
                          String pageUrl, String streamUrl, long playedAt) {
            this.title = title != null ? title : "";
            this.baseTitle = baseTitle != null ? baseTitle : "";
            this.originalTitle = originalTitle != null ? originalTitle : "";
            this.poster = poster != null ? poster : "";
            this.provider = (provider != null && !provider.trim().isEmpty()) ? provider.trim() : "CineHax";
            this.kind = (kind != null && !kind.trim().isEmpty()) ? kind.trim() : "movie";
            this.season = season;
            this.episode = episode;
            this.tmdb = tmdb;
            this.year = year;
            this.pageUrl = pageUrl != null ? pageUrl : "";
            this.streamUrl = streamUrl != null ? streamUrl : "";
            this.playedAt = playedAt;
        }
    }

    /** Registra un título reproducido con su servidor exacto y datos de capítulo */
    public static void recordRecentPlay(Context ctx, String title, String baseTitle, String originalTitle,
                                        String poster, String provider, String kind, int season, int episode,
                                        long tmdb, int year, String pageUrl, String streamUrl) {
        if (ctx == null || title == null || title.trim().isEmpty()) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            String cleanTitle = title.trim();
            String cleanBase = (baseTitle != null && !baseTitle.trim().isEmpty())
                    ? baseTitle.trim()
                    : cleanTitle.replaceAll("\\s*·\\s*T\\d+\\s*E\\d+.*$", "").trim();
            String cleanProv = (provider != null && !provider.trim().isEmpty()) ? provider.trim() : "CineHax";
            String dedupKey = (cleanBase + "|" + season + "|" + episode + "|" + cleanProv).toLowerCase(Locale.ROOT);

            JSONArray arr = new JSONArray(sp.getString(KEY_RECENT_PLAYS, "[]"));
            JSONArray updated = new JSONArray();

            JSONObject obj = new JSONObject();
            obj.put("title", cleanTitle);
            obj.put("baseTitle", cleanBase);
            obj.put("originalTitle", originalTitle != null ? originalTitle : "");
            obj.put("poster", poster != null ? poster : "");
            obj.put("provider", cleanProv);
            obj.put("kind", kind != null ? kind : "movie");
            obj.put("season", season);
            obj.put("episode", episode);
            obj.put("tmdb", tmdb);
            obj.put("year", year);
            obj.put("pageUrl", pageUrl != null ? pageUrl : "");
            obj.put("streamUrl", streamUrl != null ? streamUrl : "");
            obj.put("playedAt", System.currentTimeMillis());
            updated.put(obj);

            for (int i = 0; i < arr.length() && updated.length() < 50; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = (o.optString("baseTitle", o.optString("title", "")) + "|"
                        + o.optInt("season", 0) + "|" + o.optInt("episode", 0) + "|"
                        + o.optString("provider", "")).toLowerCase(Locale.ROOT);
                if (!k.equals(dedupKey)) {
                    updated.put(o);
                }
            }
            sp.edit().putString(KEY_RECENT_PLAYS, updated.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Devuelve la lista de reproducidos recientemente ordenados del más nuevo al más antiguo */
    public static List<RecentPlay> getRecentPlays(Context ctx) {
        List<RecentPlay> list = new ArrayList<>();
        if (ctx == null) return list;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_RECENT_PLAYS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                list.add(new RecentPlay(
                        o.optString("title"),
                        o.optString("baseTitle"),
                        o.optString("originalTitle"),
                        o.optString("poster"),
                        o.optString("provider"),
                        o.optString("kind"),
                        o.optInt("season", 0),
                        o.optInt("episode", 0),
                        o.optLong("tmdb", 0),
                        o.optInt("year", 0),
                        o.optString("pageUrl"),
                        o.optString("streamUrl"),
                        o.optLong("playedAt", 0)
                ));
            }
        } catch (Exception ignored) {}
        return list;
    }

    /** Borra el historial de reproducidos recientemente */
    public static void clearRecentPlays(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_RECENT_PLAYS, "[]").apply();
    }

    /** Registro individual de un capítulo o película en el Histórico detallado */
    public static class HistoryEpisodeRecord {
        public final String seriesKey;
        public final String baseTitle;
        public final String originalTitle;
        public final String episodeTitle;
        public final String poster;
        public final String provider;
        public final String kind;
        public final int season;
        public final int episode;
        public final long tmdb;
        public final int year;
        public final String pageUrl;
        public final String streamUrl;
        public final long positionMs;
        public final long durationMs;
        public final boolean completed;
        public final long watchedAt;

        public HistoryEpisodeRecord(String seriesKey, String baseTitle, String originalTitle, String episodeTitle,
                                    String poster, String provider, String kind, int season, int episode,
                                    long tmdb, int year, String pageUrl, String streamUrl,
                                    long positionMs, long durationMs, boolean completed, long watchedAt) {
            this.seriesKey = seriesKey != null ? seriesKey : "";
            this.baseTitle = baseTitle != null ? baseTitle : "";
            this.originalTitle = originalTitle != null ? originalTitle : "";
            this.episodeTitle = episodeTitle != null ? episodeTitle : "";
            this.poster = poster != null ? poster : "";
            this.provider = (provider != null && !provider.trim().isEmpty()) ? provider.trim() : "CineHax";
            this.kind = (kind != null && !kind.trim().isEmpty()) ? kind.trim() : "movie";
            this.season = season;
            this.episode = episode;
            this.tmdb = tmdb;
            this.year = year;
            this.pageUrl = pageUrl != null ? pageUrl : "";
            this.streamUrl = streamUrl != null ? streamUrl : "";
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.completed = completed;
            this.watchedAt = watchedAt;
        }
    }

    /** Ficha agrupada por serie/película para el Histórico */
    public static class SeriesHistoryGroup {
        public final String seriesKey;
        public final String baseTitle;
        public final String originalTitle;
        public final String poster;
        public final String kind;
        public final long tmdb;
        public final int year;
        public final String lastProvider;
        public final long lastWatchedAt;
        public final List<HistoryEpisodeRecord> episodes = new ArrayList<>();

        public SeriesHistoryGroup(HistoryEpisodeRecord first) {
            this.seriesKey = first.seriesKey;
            this.baseTitle = first.baseTitle;
            this.originalTitle = first.originalTitle;
            this.poster = first.poster;
            this.kind = first.kind;
            this.tmdb = first.tmdb;
            this.year = first.year;
            this.lastProvider = first.provider;
            this.lastWatchedAt = first.watchedAt;
        }
    }

    /** Guarda o actualiza un registro en el Histórico detallado (capítulo por capítulo) */
    public static void recordDetailedHistory(Context ctx, String title, String baseTitle, String originalTitle,
                                             String poster, String provider, String kind, int season, int episode,
                                             long tmdb, int year, String pageUrl, String streamUrl,
                                             long positionMs, long durationMs, boolean completed) {
        if (ctx == null || title == null || title.trim().isEmpty()) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            String cleanBase = (baseTitle != null && !baseTitle.trim().isEmpty())
                    ? baseTitle.trim()
                    : title.replaceAll("\\s*·\\s*T\\d+\\s*E\\d+.*$", "").trim();
            String sKey = (tmdb > 0 ? ("tmdb_" + tmdb) : cleanBase.toLowerCase(Locale.ROOT).trim());
            String cleanProv = (provider != null && !provider.trim().isEmpty()) ? provider.trim() : "CineHax";
            String epKey = (sKey + "|s" + season + "e" + episode).toLowerCase(Locale.ROOT);

            JSONArray arr = new JSONArray(sp.getString(KEY_DETAILED_HISTORY, "[]"));
            JSONArray updated = new JSONArray();

            long prevPos = positionMs;
            long prevDur = durationMs;
            boolean prevDone = completed;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = (o.optString("seriesKey", "") + "|s" + o.optInt("season", 0) + "e" + o.optInt("episode", 0)).toLowerCase(Locale.ROOT);
                if (k.equals(epKey)) {
                    if (prevPos <= 0) prevPos = o.optLong("positionMs", 0);
                    if (prevDur <= 0) prevDur = o.optLong("durationMs", 0);
                    prevDone = prevDone || o.optBoolean("completed", false);
                } else if (updated.length() < 499) {
                    updated.put(o);
                }
            }

            JSONObject obj = new JSONObject();
            obj.put("seriesKey", sKey);
            obj.put("baseTitle", cleanBase);
            obj.put("originalTitle", originalTitle != null ? originalTitle : "");
            obj.put("episodeTitle", title.trim());
            obj.put("poster", poster != null ? poster : "");
            obj.put("provider", cleanProv);
            obj.put("kind", kind != null ? kind : "movie");
            obj.put("season", season);
            obj.put("episode", episode);
            obj.put("tmdb", tmdb);
            obj.put("year", year);
            obj.put("pageUrl", pageUrl != null ? pageUrl : "");
            obj.put("streamUrl", streamUrl != null ? streamUrl : "");
            obj.put("positionMs", prevPos);
            obj.put("durationMs", prevDur);
            obj.put("completed", prevDone);
            obj.put("watchedAt", System.currentTimeMillis());

            JSONArray finalArr = new JSONArray();
            finalArr.put(obj);
            for (int i = 0; i < updated.length(); i++) {
                finalArr.put(updated.get(i));
            }
            sp.edit().putString(KEY_DETAILED_HISTORY, finalArr.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Devuelve las fichas agrupadas por serie/película con el detalle de todos sus capítulos vistos */
    public static List<SeriesHistoryGroup> getDetailedHistoryGroups(Context ctx) {
        List<SeriesHistoryGroup> groups = new ArrayList<>();
        if (ctx == null) return groups;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_DETAILED_HISTORY, "[]"));
            java.util.LinkedHashMap<String, SeriesHistoryGroup> map = new java.util.LinkedHashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                HistoryEpisodeRecord rec = new HistoryEpisodeRecord(
                        o.optString("seriesKey"),
                        o.optString("baseTitle"),
                        o.optString("originalTitle"),
                        o.optString("episodeTitle"),
                        o.optString("poster"),
                        o.optString("provider"),
                        o.optString("kind"),
                        o.optInt("season", 0),
                        o.optInt("episode", 0),
                        o.optLong("tmdb", 0),
                        o.optInt("year", 0),
                        o.optString("pageUrl"),
                        o.optString("streamUrl"),
                        o.optLong("positionMs", 0),
                        o.optLong("durationMs", 0),
                        o.optBoolean("completed", false),
                        o.optLong("watchedAt", 0)
                );
                SeriesHistoryGroup g = map.get(rec.seriesKey);
                if (g == null) {
                    g = new SeriesHistoryGroup(rec);
                    map.put(rec.seriesKey, g);
                }
                g.episodes.add(rec);
            }
            groups.addAll(map.values());
        } catch (Exception ignored) {}
        return groups;
    }

    /** Limpia todo el histórico detallado */
    public static void clearDetailedHistory(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_DETAILED_HISTORY, "[]").apply();
    }

    /** Devuelve etiqueta de estado ('▶ Viendo' o '✓ Visto') si el título ya está en progreso o en el histórico */
    public static String getTitleStatusBadge(Context ctx, String title) {
        if (ctx == null || title == null || title.trim().isEmpty()) return null;
        String norm = title.replaceAll("\\s*\\(\\d{4}\\)\\s*$", "")
                .replaceAll("\\s*(?:[·|\\-|–—]\\s*)?(?i)(?:T\\d+\\s*E\\d+|T\\d+).*$", "")
                .toLowerCase(Locale.ROOT).trim();
        if (norm.isEmpty()) return null;

        for (PlaybackProgress p : getContinueWatchingList(ctx)) {
            if (p.title == null) continue;
            String pt = p.title.replaceAll("\\s*\\(\\d{4}\\)\\s*$", "")
                    .replaceAll("\\s*(?:[·|\\-|–—]\\s*)?(?i)(?:T\\d+\\s*E\\d+|T\\d+).*$", "")
                    .toLowerCase(Locale.ROOT).trim();
            if (pt.equals(norm)) {
                return "▶ Viendo";
            }
        }
        for (SeriesHistoryGroup g : getDetailedHistoryGroups(ctx)) {
            if (g.baseTitle == null) continue;
            String gt = g.baseTitle.replaceAll("\\s*\\(\\d{4}\\)\\s*$", "").toLowerCase(Locale.ROOT).trim();
            if (gt.equals(norm)) {
                int n = g.episodes.size();
                if (n > 0 && g.episodes.get(0).season > 0) {
                    return "▶ Viendo · " + n + (n == 1 ? " cap" : " caps");
                }
                return "✓ Visto";
            }
        }
        return null;
    }

    /** Formatea la fecha/hora de reproducción de forma legible */
    public static String formatPlayedAt(long timestampMs) {
        if (timestampMs <= 0) return "";
        long diff = System.currentTimeMillis() - timestampMs;
        if (diff < 60_000L) return "Recién";
        if (diff < 3_600_000L) return "Hace " + (diff / 60_000L) + " min";
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
        return sdf.format(new java.util.Date(timestampMs));
    }

    /** Lista completa de elementos en 'Continuar viendo' */
    public static List<PlaybackProgress> getContinueWatchingList(Context ctx) {
        List<PlaybackProgress> list = new ArrayList<>();
        if (ctx == null) return list;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                list.add(new PlaybackProgress(
                        o.optString("id"),
                        o.optString("title"),
                        o.optString("poster"),
                        o.optLong("positionMs"),
                        o.optLong("durationMs"),
                        o.optString("provider"),
                        o.optString("kind"),
                        o.optLong("updatedAt")
                ));
            }
        } catch (Exception ignored) {}
        return list;
    }

    /** Obtiene pistas de video (calidades y resoluciones) disponibles en el ExoPlayer */
    public static List<TrackInfo> getVideoTracks(ExoPlayer player) {
        List<TrackInfo> tracks = new ArrayList<>();
        if (player == null) return tracks;
        Tracks currentTracks = player.getCurrentTracks();

        int groupIndex = 0;
        for (Tracks.Group group : currentTracks.getGroups()) {
            if (group.getType() == C.TRACK_TYPE_VIDEO) {
                for (int trackIndex = 0; trackIndex < group.length; trackIndex++) {
                    Format format = group.getTrackFormat(trackIndex);
                    boolean isSelected = group.isTrackSelected(trackIndex);

                    int h = format.height;
                    int w = format.width;
                    int bitrate = format.bitrate;

                    String resLabel;
                    if (h >= 2160 || w >= 3840) resLabel = "4K Ultra HD (2160p)";
                    else if (h >= 1440 || w >= 2560) resLabel = "2K Quad HD (1440p)";
                    else if (h >= 1080 || w >= 1920) resLabel = "Full HD (1080p)";
                    else if (h >= 720 || w >= 1280) resLabel = "HD (720p)";
                    else if (h >= 480 || w >= 840) resLabel = "SD (480p)";
                    else if (h >= 360) resLabel = "Baja (360p)";
                    else if (h > 0) resLabel = h + "p";
                    else resLabel = "Resolución estándar";

                    if (bitrate > 0) {
                        double mbps = (double) bitrate / 1_000_000.0;
                        if (mbps >= 1.0) {
                            resLabel += String.format(Locale.ROOT, " · %.1f Mbps", mbps);
                        } else {
                            resLabel += String.format(Locale.ROOT, " · %d Kbps", bitrate / 1000);
                        }
                    }
                    if (format.frameRate > 0) {
                        resLabel += " (" + Math.round(format.frameRate) + "fps)";
                    }

                    tracks.add(new TrackInfo(groupIndex, trackIndex, resLabel, "", isSelected, group));
                }
            }
            groupIndex++;
        }
        return tracks;
    }

    /** Selecciona una resolución/calidad de video específica o modo automático (null) */
    public static void selectVideoTrack(ExoPlayer player, TrackInfo track) {
        if (player == null) return;
        TrackSelectionParameters.Builder builder = player.getTrackSelectionParameters().buildUpon();
        builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO);
        if (track != null && track.group != null) {
            builder.setOverrideForType(new TrackSelectionOverride(track.group.getMediaTrackGroup(), track.trackIndex));
        }
        player.setTrackSelectionParameters(builder.build());
    }

    /** Obtiene pistas de audio disponibles en el ExoPlayer */
    public static List<TrackInfo> getAudioTracks(ExoPlayer player) {
        List<TrackInfo> tracks = new ArrayList<>();
        if (player == null) return tracks;
        Tracks currentTracks = player.getCurrentTracks();

        int groupIndex = 0;
        for (Tracks.Group group : currentTracks.getGroups()) {
            if (group.getType() == C.TRACK_TYPE_AUDIO) {
                for (int trackIndex = 0; trackIndex < group.length; trackIndex++) {
                    Format format = group.getTrackFormat(trackIndex);
                    boolean isSelected = group.isTrackSelected(trackIndex);

                    String lang = format.language != null ? format.language : "";
                    String displayName = format.label != null && !format.label.isEmpty()
                            ? format.label
                            : formatLanguageName(lang);

                    if (format.channelCount > 0) {
                        displayName += " (" + (format.channelCount == 6 ? "5.1" : (format.channelCount == 2 ? "Stereo" : format.channelCount + "ch")) + ")";
                    }

                    tracks.add(new TrackInfo(groupIndex, trackIndex, displayName, lang, isSelected, group));
                }
            }
            groupIndex++;
        }
        return tracks;
    }

    /** Selecciona una pista de audio específica */
    public static void selectAudioTrack(ExoPlayer player, TrackInfo track) {
        if (player == null || track == null || track.group == null) return;
        TrackSelectionParameters params = player.getTrackSelectionParameters()
                .buildUpon()
                .setOverrideForType(new TrackSelectionOverride(track.group.getMediaTrackGroup(), track.trackIndex))
                .build();
        player.setTrackSelectionParameters(params);
    }

    /** Obtiene pistas de subtítulos disponibles */
    public static List<TrackInfo> getSubtitleTracks(ExoPlayer player) {
        List<TrackInfo> tracks = new ArrayList<>();
        if (player == null) return tracks;
        Tracks currentTracks = player.getCurrentTracks();

        int groupIndex = 0;
        for (Tracks.Group group : currentTracks.getGroups()) {
            if (group.getType() == C.TRACK_TYPE_TEXT) {
                for (int trackIndex = 0; trackIndex < group.length; trackIndex++) {
                    Format format = group.getTrackFormat(trackIndex);
                    boolean isSelected = group.isTrackSelected(trackIndex);

                    String lang = format.language != null ? format.language : "";
                    String displayName = format.label != null && !format.label.isEmpty()
                            ? format.label
                            : formatLanguageName(lang);

                    tracks.add(new TrackInfo(groupIndex, trackIndex, displayName, lang, isSelected, group));
                }
            }
            groupIndex++;
        }
        return tracks;
    }

    /** Selecciona una pista de subtítulos */
    public static void selectSubtitleTrack(ExoPlayer player, TrackInfo track) {
        if (player == null || track == null || track.group == null) return;
        TrackSelectionParameters params = player.getTrackSelectionParameters()
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(new TrackSelectionOverride(track.group.getMediaTrackGroup(), track.trackIndex))
                .build();
        player.setTrackSelectionParameters(params);
    }

    /** Desactiva los subtítulos */
    public static void disableSubtitles(ExoPlayer player) {
        if (player == null) return;
        TrackSelectionParameters params = player.getTrackSelectionParameters()
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build();
        player.setTrackSelectionParameters(params);
    }

    /** Formatea un código de idioma ISO a un nombre legible en español */
    public static String formatLanguageName(String code) {
        if (code == null || code.trim().isEmpty()) return "Audio principal";
        String low = code.toLowerCase(Locale.ROOT).trim();
        if (low.startsWith("es") || low.contains("spa")) return "Español (Latino / Castellano)";
        if (low.startsWith("en") || low.contains("eng")) return "Inglés (Original)";
        if (low.startsWith("tr") || low.contains("tur")) return "Turco (Original)";
        if (low.startsWith("ja") || low.contains("jpn")) return "Japonés (Original)";
        if (low.startsWith("ko") || low.contains("kor")) return "Coreano (Original)";
        if (low.startsWith("pt") || low.contains("por")) return "Portugués";
        if (low.startsWith("fr") || low.contains("fra")) return "Francés";
        if (low.startsWith("it") || low.contains("ita")) return "Italiano";
        if (low.startsWith("de") || low.contains("deu")) return "Alemán";
        return "Idioma: " + code.toUpperCase(Locale.ROOT);
    }

    /** Formatea milisegundos en HH:MM:SS o MM:SS */
    public static String formatTime(long ms) {
        if (ms <= 0) return "00:00";
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s);
        } else {
            return String.format(Locale.ROOT, "%02d:%02d", m, s);
        }
    }
}

