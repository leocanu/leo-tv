package ar.appvideo.player;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Motor unificado de búsqueda global (estilo Lunified) y fichas enriquecidas
 * con capítulos con miniatura y fichas individuales de actores (estilo Zapp
 * TV).
 */
public final class ZappCatalogEngine {
    private static final ExecutorService POOL = Executors.newFixedThreadPool(6);
    private static final String PREFS_NAME = "leotv_zapp_prefs";
    private static final String KEY_FAVS = "favorites_json";
    private static final String KEY_HIST = "history_json";
    private static final String KEY_WATCH_LATER = "watch_later_json";
    private static final String KEY_CAROUSEL_ORDER = "carousel_order_json";
    private static final String KEY_CAROUSEL_HIDDEN = "carousel_hidden_json";

    private ZappCatalogEngine() {
    }

    public static final class ExploreTile {
        public final String label;
        public final String taxonomyType; // "special", "year", "genre", "country"
        public final String slug;
        public final String kind; // "movie", "serie", "all"
        public final int color;

        public ExploreTile(String l, String type, String s, String k, int c) {
            label = l;
            taxonomyType = type;
            slug = s;
            kind = k;
            color = c;
        }
    }

    public static final class ActorItem {
        public final String name;
        public final String role;
        public final String photoUrl;
        public final String slug;
        public final long personId;
        public final long tvmazePersonId;
        public String birthday = "";
        public String country = "";
        public String bio = "";

        public ActorItem(String n, String r, String photo, String s, long pid, long tvPid) {
            name = n == null ? "Actor" : n;
            role = r == null ? "" : r;
            photoUrl = photo == null ? "" : photo;
            slug = s == null ? "" : s;
            personId = pid;
            tvmazePersonId = tvPid;
        }
    }

    public static final class ActorProfile {
        public final ActorItem actor;
        public final List<CatalogData.Entry> works = new ArrayList<>();

        public ActorProfile(ActorItem a) {
            actor = a;
        }
    }

    public static final class EpisodeCard {
        public final int season;
        public final int episode;
        public final String title;
        public final String overview;
        public final String thumbUrl;
        public final String airDate;
        public final int runtime;
        public final boolean playable;

        public EpisodeCard(int s, int e, String t, String ov, String th, String air, int rt, boolean play) {
            season = s;
            episode = e;
            String cleanT = (t != null) ? t.trim() : "";
            if (cleanT.isEmpty() || "null".equalsIgnoreCase(cleanT) || cleanT.equalsIgnoreCase("Episodio " + e)) {
                title = "Episodio " + e;
            } else {
                title = cleanT;
            }
            overview = (ov == null || "null".equalsIgnoreCase(ov.trim())) ? "" : ov.trim();
            thumbUrl = th == null ? "" : th;
            airDate = air == null ? "" : air;
            runtime = rt;
            playable = play;
        }
    }

    public static final class GlobalSearchResult {
        public final String query;
        public final String alternateQuery;
        public final List<ActorItem> matchedActors = new ArrayList<>();
        public final Map<String, List<CatalogData.Entry>> byProvider = new LinkedHashMap<>();

        public GlobalSearchResult(String q, String alt) {
            query = q;
            alternateQuery = alt;
        }
    }

    public static List<ExploreTile> buildLunifiedTiles() {
        List<ExploreTile> list = new ArrayList<>();
        int[] palette = new int[] {
                android.graphics.Color.rgb(217, 70, 0), // Naranja Kids
                android.graphics.Color.rgb(107, 78, 255), // Violeta Anime
                android.graphics.Color.rgb(27, 54, 100), // Azul marino
                android.graphics.Color.rgb(224, 7, 81), // Magenta
                android.graphics.Color.rgb(184, 90, 0), // Ámbar
                android.graphics.Color.rgb(14, 138, 0), // Verde
                android.graphics.Color.rgb(23, 43, 112), // Azul intenso
                android.graphics.Color.rgb(219, 0, 114), // Rosa fuerte
                android.graphics.Color.rgb(125, 91, 166), // Lavanda
                android.graphics.Color.rgb(220, 60, 0), // Naranja rojizo
                android.graphics.Color.rgb(220, 10, 34), // Rojo carmesí
                android.graphics.Color.rgb(120, 124, 130), // Gris acero
                android.graphics.Color.rgb(80, 118, 156), // Azul pizarra
                android.graphics.Color.rgb(0, 112, 84), // Verde esmeralda
                android.graphics.Color.rgb(74, 48, 68), // Ciruela oscuro
                android.graphics.Color.rgb(164, 96, 68), // Terracota
                android.graphics.Color.rgb(66, 120, 148), // Azul petróleo
                android.graphics.Color.rgb(0, 118, 236), // Azul brillante (Turquía)
                android.graphics.Color.rgb(124, 17, 43), // Bordó (Turquía)
                android.graphics.Color.rgb(166, 30, 138) // Púrpura (Colombia)
        };
        int c = 0;
        list.add(new ExploreTile("🔴 YouTube+", "special", "youtube", "all", android.graphics.Color.rgb(204, 0, 0)));
        list.add(new ExploreTile("☁️ Mis Nubes (MFC)", "special", "nubes", "all",
                android.graphics.Color.rgb(42, 85, 150)));
        list.add(new ExploreTile("🎸 Conciertos en Vivo", "special", "music", "all",
                android.graphics.Color.rgb(155, 30, 200)));
        list.add(new ExploreTile("🇨🇴 Series Colombianas", "country", "co", "serie",
                android.graphics.Color.rgb(215, 160, 10)));
        list.add(new ExploreTile("🇲🇽 Telenovelas México", "country", "mx", "serie",
                android.graphics.Color.rgb(0, 140, 75)));
        list.add(new ExploreTile("🇹🇷 Cine y Películas Turcas", "country", "tr", "movie",
                android.graphics.Color.rgb(180, 20, 45)));
        list.add(new ExploreTile("🇰🇷 Cine Coreano", "country", "kr", "movie",
                android.graphics.Color.rgb(30, 95, 185)));
        list.add(new ExploreTile("Kids", "genre", "kids", "all", palette[c++ % palette.length]));
        list.add(new ExploreTile("Anime", "special", "anime", "all", palette[c++ % palette.length]));
        list.add(new ExploreTile("🦸 Universo Marvel (MCU)", "collection", "marvel", "movie",
                android.graphics.Color.rgb(185, 28, 28)));
        list.add(new ExploreTile("⚔️ Saga Star Wars", "collection", "starwars", "movie",
                android.graphics.Color.rgb(30, 41, 59)));
        list.add(new ExploreTile("🦇 Universo DC", "collection", "dc", "movie",
                android.graphics.Color.rgb(15, 23, 42)));
        list.add(new ExploreTile("🐉 Dragon Ball en Orden", "collection", "dragonball", "all",
                android.graphics.Color.rgb(217, 119, 6)));
        list.add(new ExploreTile("🔥 Top Tendencias Streaming", "collection", "trending", "all",
                android.graphics.Color.rgb(124, 58, 237)));
        list.add(new ExploreTile("🍅 Aclamadas por la Crítica", "collection", "acclaimed", "movie",
                android.graphics.Color.rgb(22, 163, 74)));
        list.add(new ExploreTile("🔞 Zona Adultos (+18)", "special", "adults", "all",
                android.graphics.Color.rgb(190, 25, 25)));

        // Años 2026 a 2010 (Películas, Series, Todo) igual que en Lunified
        for (int yr = 2026; yr >= 2010; yr--) {
            String ys = String.valueOf(yr);
            list.add(new ExploreTile("Películas · " + ys, "year", ys, "movie", palette[c++ % palette.length]));
            list.add(new ExploreTile("Series · " + ys, "year", ys, "serie", palette[c++ % palette.length]));
            list.add(new ExploreTile("Todo · " + ys, "year", ys, "all", palette[c++ % palette.length]));
        }

        // Países destacados (Turquía, Corea, Japón, Argentina, México, España,
        // Colombia, EE.UU., Brasil)
        String[][] countries = new String[][] {
                { "Turquía", "tr" },
                { "Corea", "kr" },
                { "Japón", "jp" },
                { "Argentina", "ar" },
                { "México", "mx" },
                { "España", "es" },
                { "Colombia", "co" },
                { "Estados Unidos", "us" },
                { "Brasil", "br" }
        };
        for (String[] country : countries) {
            list.add(new ExploreTile("Películas · " + country[0], "country", country[1], "movie",
                    palette[c++ % palette.length]));
            list.add(new ExploreTile("Series · " + country[0], "country", country[1], "serie",
                    palette[c++ % palette.length]));
            list.add(new ExploreTile("Todo · " + country[0], "country", country[1], "all",
                    palette[c++ % palette.length]));
        }

        // Géneros completos igual que en Lunified
        String[][] genres = new String[][] {
                { "Acción", "accion" },
                { "Aventura", "aventura" },
                { "Animación", "animacion" },
                { "Comedia", "comedia" },
                { "Crimen", "crimen" },
                { "Documental", "documental" },
                { "Drama", "drama" },
                { "Familia", "familia" },
                { "Fantasía", "fantasia" },
                { "Guerra", "belica" },
                { "Historia", "historia" },
                { "Terror", "terror" },
                { "Misterio", "misterio" },
                { "Romance", "romance" },
                { "Ciencia Ficción", "ciencia-ficcion" },
                { "Suspenso", "suspense" },
                { "Western", "western" }
        };
        for (String[] g : genres) {
            list.add(new ExploreTile("Películas · " + g[0], "genre", g[1], "movie", palette[c++ % palette.length]));
            list.add(new ExploreTile("Series · " + g[0], "genre", g[1], "serie", palette[c++ % palette.length]));
            list.add(new ExploreTile("Todo · " + g[0], "genre", g[1], "all", palette[c++ % palette.length]));
        }
        return list;
    }

    public static List<CatalogData.Entry> fetchExploreTile(ExploreTile tile, int page) throws Exception {
        if ("special".equals(tile.taxonomyType) && "music".equals(tile.slug)) {
            return YouTubeEngine.search("concierto completo en vivo recital hd rock latino");
        }
        if ("special".equals(tile.taxonomyType) && "adults".equals(tile.slug)) {
            List<CatalogData.Entry> out = new ArrayList<>();
            out.add(new CatalogData.Entry("Venus Latino HD (+18)", 0, "https://i.imgur.com/8QO9n8R.png",
                    "https://i.imgur.com/8QO9n8R.png", "movie", 2026, "LiveTV"));
            out.add(new CatalogData.Entry("Playboy TV HD (+18)", 0,
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b5/Playboy_TV_Logo.svg/600px-Playboy_TV_Logo.svg.png",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b5/Playboy_TV_Logo.svg/600px-Playboy_TV_Logo.svg.png",
                    "movie", 2026, "LiveTV"));
            out.add(new CatalogData.Entry("Hustler TV HD (+18)", 0,
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/5/52/Hustler_TV_Logo.svg/600px-Hustler_TV_Logo.svg.png",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/5/52/Hustler_TV_Logo.svg/600px-Hustler_TV_Logo.svg.png",
                    "movie", 2026, "LiveTV"));
            out.add(new CatalogData.Entry("Private Gold TV (+18)", 0,
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/1/1b/Private_Media_Group_logo.svg/600px-Private_Media_Group_logo.svg.png",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/1/1b/Private_Media_Group_logo.svg/600px-Private_Media_Group_logo.svg.png",
                    "movie", 2026, "LiveTV"));
            out.add(new CatalogData.Entry("RedTraffic Live (+18)", 0, "https://i.imgur.com/Xw5N5xY.png",
                    "https://i.imgur.com/Xw5N5xY.png", "movie", 2026, "LiveTV"));
            out.add(new CatalogData.Entry("Brazzers TV HD (+18)", 0,
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4e/Brazzers_Logo.svg/600px-Brazzers_Logo.svg.png",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4e/Brazzers_Logo.svg/600px-Brazzers_Logo.svg.png",
                    "movie", 2026, "LiveTV"));
            return out;
        }
        if ("special".equals(tile.taxonomyType) && "anime".equals(tile.slug)) {
            VideoProvider lat = VideoProviders.find("LatAnime");
            if (lat != null) {
                CatalogData.CatalogPage cp = lat.catalog("movie", "", page);
                List<CatalogData.Entry> out = new ArrayList<>();
                for (CatalogData.Entry e : cp.entries) {
                    out.add(withProvider(e, "LatAnime"));
                }
                return out;
            }
        }
        if ("collection".equals(tile.taxonomyType)) {
            return fetchKinoCollection(tile.slug, page);
        }
        StringBuilder route = new StringBuilder("/taxonomies/")
                .append(tile.taxonomyType).append("/").append(tile.slug)
                .append("?page=").append(page);
        if (!"all".equals(tile.kind)) {
            route.append("&kind=").append(tile.kind);
        }
        JSONObject resp = CineHaxProvider.api(route.toString());
        CatalogData.CatalogPage cp = new CatalogData.CatalogPage(resp, page);
        List<CatalogData.Entry> out = new ArrayList<>();
        for (CatalogData.Entry e : cp.entries) {
            out.add(withProvider(e, "CineHax"));
        }
        // Si es Turquía / Series, enriquecemos también con clásicos turcos como Erkenci
        // Kuş (Pájaro Soñador)
        if ("country".equals(tile.taxonomyType) && "tr".equals(tile.slug) && page == 1 && !"movie".equals(tile.kind)) {
            List<CatalogData.Entry> tvTr = searchTvMazeShows("Erkenci Kus");
            for (CatalogData.Entry trEntry : tvTr) {
                out.add(0, trEntry);
            }
        }
        return out;
    }

    public static CatalogData.Entry withProvider(CatalogData.Entry e, String prov) {
        JSONObject j = e.toJson();
        try {
            j.put("provider_name", prov);
        } catch (Exception ignored) {
        }
        return new CatalogData.Entry(j, prov);
    }

    private static String stripHtml(String raw) {
        if (raw == null || raw.isEmpty())
            return "";
        return raw.replaceAll("<[^>]+>", "").replace("&quot;", "\"").replace("&amp;", "&").replace("&#39;", "'").trim();
    }

    private static String resolveBilingualAlias(String q) {
        String norm = normalizeForSearch(q);
        if (norm.contains("erkenci") || norm.contains("pajaro sonador") || norm.contains("sonar contigo")) {
            return norm.contains("erkenci") ? "Pájaro soñador" : "Erkenci Kuş";
        }
        if (norm.contains("traicionada") || norm.equals("infiel") || norm.contains("sadakatsiz")) {
            return norm.contains("sadakatsiz") ? "Traicionada" : "Sadakatsiz";
        }
        if (norm.contains("kara sevda") || norm.contains("amor eterno")) {
            return norm.contains("kara") ? "Amor eterno" : "Kara Sevda";
        }
        if (norm.contains("sen cal kapimi") || norm.contains("love is in the air")
                || norm.contains("llamas a mi puerta")) {
            return norm.contains("sen cal") ? "Llamas a mi puerta" : "Sen Çal Kapımı";
        }
        if (norm.contains("fatmagul")) {
            return "Qué culpa tiene Fatmagül";
        }
        if (norm.contains("doctor milagro") || norm.contains("mucize doktor")) {
            return norm.contains("mucize") ? "Doctor Milagro" : "Mucize Doktor";
        }
        if (norm.contains("fuerza de mujer") || norm.equals("kadin")) {
            return norm.contains("kadin") ? "Fuerza de mujer" : "Kadın";
        }
        if (norm.contains("tierra amarga") || norm.contains("cukurova")) {
            return norm.contains("cukurova") ? "Tierra amarga" : "Bir Zamanlar Çukurova";
        }
        if (norm.contains("secretos de familia") || norm.equals("yargi")) {
            return norm.contains("yargi") ? "Secretos de familia" : "Yargı";
        }
        if (norm.contains("hermanos") || norm.contains("kardeslerim")) {
            return norm.contains("kardeslerim") ? "Hermanos" : "Kardeşlerim";
        }
        if (norm.contains("mi hija") || norm.equals("kizim")) {
            return norm.contains("kizim") ? "Mi hija" : "Kızım";
        }
        if (norm.contains("squid game") || norm.contains("juego del calamar")) {
            return norm.contains("squid") ? "El juego del calamar" : "Squid Game";
        }
        return "";
    }

    public static String normalizeForSearch(String s) {
        if (s == null)
            return "";
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static List<CatalogData.Entry> fetchKinoCollection(String slug, int page) {
        List<CatalogData.Entry> out = new ArrayList<>();
        try {
            String apiKey = RatingEngine.getTmdbKey();
            String url;
            String defaultKind = "movie";
            if ("marvel".equals(slug)) {
                url = "https://api.themoviedb.org/3/discover/movie?api_key=" + apiKey
                        + "&with_companies=420&language=es-MX&sort_by=release_date.asc&page=" + page;
            } else if ("dc".equals(slug)) {
                url = "https://api.themoviedb.org/3/discover/movie?api_key=" + apiKey
                        + "&with_companies=9993|128064&language=es-MX&sort_by=release_date.asc&page=" + page;
            } else if ("starwars".equals(slug)) {
                url = "https://api.themoviedb.org/3/search/movie?api_key=" + apiKey
                        + "&query=Star+Wars&language=es-MX&page=" + page;
            } else if ("dragonball".equals(slug)) {
                url = "https://api.themoviedb.org/3/search/multi?api_key=" + apiKey
                        + "&query=Dragon+Ball&language=es-MX&page=" + page;
                defaultKind = "all";
            } else if ("trending".equals(slug)) {
                url = "https://api.themoviedb.org/3/trending/all/week?api_key=" + apiKey
                        + "&language=es-MX&page=" + page;
                defaultKind = "all";
            } else {
                url = "https://api.themoviedb.org/3/discover/movie?api_key=" + apiKey
                        + "&vote_average.gte=7.8&vote_count.gte=1500&language=es-MX&sort_by=vote_average.desc&page=" + page;
            }
            JSONObject resp = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
            JSONArray arr = resp.optJSONArray("results");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                if (r == null) continue;
                String mediaType = r.optString("media_type", "");
                if ("person".equals(mediaType)) continue;
                boolean isTv = "tv".equals(mediaType) || (!"movie".equals(mediaType) && r.has("name") && !r.has("title"));
                String title = isTv ? r.optString("name", "") : r.optString("title", "");
                String origTitle = isTv ? r.optString("original_name", "") : r.optString("original_title", "");
                if (title.isEmpty()) title = origTitle;
                if (title.isEmpty()) continue;
                String dateStr = isTv ? r.optString("first_air_date", "") : r.optString("release_date", "");
                int year = 0;
                if (dateStr.length() >= 4) {
                    try { year = Integer.parseInt(dateStr.substring(0, 4)); } catch (Exception ignored) {}
                }
                String pp = r.optString("poster_path", "");
                String bp = r.optString("backdrop_path", "");
                String poster = (!pp.isEmpty() && !"null".equals(pp)) ? ("https://image.tmdb.org/t/p/w342" + pp) : "";
                String backdrop = (!bp.isEmpty() && !"null".equals(bp)) ? ("https://image.tmdb.org/t/p/w780" + bp) : poster;
                long tmdbId = r.optLong("id", 0);
                JSONObject item = new JSONObject();
                item.put("tmdb_id", tmdbId);
                item.put("catalog_item_id", tmdbId);
                item.put("title", title);
                item.put("original_title", origTitle);
                item.put("kind", isTv ? "serie" : ("all".equals(defaultKind) ? "movie" : defaultKind));
                item.put("year", year);
                item.put("vote_average", r.optDouble("vote_average", 0.0));
                item.put("poster", poster);
                item.put("backdrop", backdrop);
                item.put("overview", r.optString("overview", "").trim());
                out.add(new CatalogData.Entry(item, "Catálogo Global TV"));
            }
            if ("starwars".equals(slug) || "dragonball".equals(slug)) {
                Collections.sort(out, (a, b) -> Integer.compare(a.year == 0 ? 9999 : a.year, b.year == 0 ? 9999 : b.year));
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static List<CatalogData.Entry> searchTmdbById(String rawId) {
        List<CatalogData.Entry> results = new ArrayList<>();
        if (rawId == null) return results;
        String clean = rawId.trim().replaceAll("^(?i)(tmdb:|id:)\\s*", "").trim();
        if (!clean.matches("\\d{2,9}")) return results;
        String apiKey = RatingEngine.getTmdbKey();
        for (String type : new String[] { "tv", "movie" }) {
            try {
                String url = "https://api.themoviedb.org/3/" + type + "/" + clean
                        + "?api_key=" + apiKey + "&language=es-MX";
                JSONObject r = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
                long tmdbId = r.optLong("id", 0);
                if (tmdbId <= 0) continue;
                boolean isTv = "tv".equals(type);
                String title = isTv ? r.optString("name", "") : r.optString("title", "");
                String origTitle = isTv ? r.optString("original_name", "") : r.optString("original_title", "");
                if (title.isEmpty()) title = origTitle;
                if (title.isEmpty()) continue;
                String dateStr = isTv ? r.optString("first_air_date", "") : r.optString("release_date", "");
                int year = 0;
                if (dateStr.length() >= 4) {
                    try { year = Integer.parseInt(dateStr.substring(0, 4)); } catch (Exception ignored) {}
                }
                String posterPath = r.optString("poster_path", "");
                String backdropPath = r.optString("backdrop_path", "");
                String poster = (!posterPath.isEmpty() && !"null".equals(posterPath))
                        ? ("https://image.tmdb.org/t/p/w342" + posterPath) : "";
                String backdrop = (!backdropPath.isEmpty() && !"null".equals(backdropPath))
                        ? ("https://image.tmdb.org/t/p/w780" + backdropPath) : poster;
                JSONObject item = new JSONObject();
                item.put("tmdb_id", tmdbId);
                item.put("catalog_item_id", tmdbId);
                item.put("title", title);
                item.put("original_title", origTitle);
                item.put("kind", isTv ? "serie" : "movie");
                item.put("year", year);
                item.put("vote_average", r.optDouble("vote_average", 0.0));
                item.put("poster", poster);
                item.put("backdrop", backdrop);
                item.put("overview", r.optString("overview", "").trim());
                results.add(new CatalogData.Entry(item, "Catálogo Global TV"));
            } catch (Exception ignored) {}
        }
        return results;
    }

    public static List<CatalogData.Entry> searchTmdbMultiSpanish(String query) {
        List<CatalogData.Entry> results = new ArrayList<>();
        if (query == null || query.trim().isEmpty())
            return results;
        try {
            String apiKey = RatingEngine.getTmdbKey();
            String url = "https://api.themoviedb.org/3/search/multi?api_key=" + apiKey
                    + "&language=es-MX&include_adult=false&query=" + URLEncoder.encode(query.trim(), "UTF-8");
            JSONObject resp = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
            JSONArray arr = resp.optJSONArray("results");
            if (arr == null)
                return results;
            for (int i = 0; i < Math.min(arr.length(), 12); i++) {
                JSONObject r = arr.optJSONObject(i);
                if (r == null)
                    continue;
                String mediaType = r.optString("media_type", "");
                if (!"tv".equals(mediaType) && !"movie".equals(mediaType))
                    continue;
                boolean isTv = "tv".equals(mediaType);
                String title = isTv ? r.optString("name", "") : r.optString("title", "");
                String origTitle = isTv ? r.optString("original_name", "") : r.optString("original_title", "");
                if (title.isEmpty())
                    title = origTitle;
                if (title.isEmpty())
                    continue;
                String dateStr = isTv ? r.optString("first_air_date", "") : r.optString("release_date", "");
                int year = 0;
                if (dateStr.length() >= 4) {
                    try {
                        year = Integer.parseInt(dateStr.substring(0, 4));
                    } catch (Exception ignored) {
                    }
                }
                String posterPath = r.optString("poster_path", "");
                String backdropPath = r.optString("backdrop_path", "");
                String poster = (!posterPath.isEmpty() && !"null".equals(posterPath))
                        ? ("https://image.tmdb.org/t/p/w342" + posterPath)
                        : "";
                String backdrop = (!backdropPath.isEmpty() && !"null".equals(backdropPath))
                        ? ("https://image.tmdb.org/t/p/w780" + backdropPath)
                        : poster;
                double vote = r.optDouble("vote_average", 0.0);
                String overview = r.optString("overview", "").trim();
                long tmdbId = r.optLong("id", 0);
                JSONObject item = new JSONObject();
                item.put("tmdb_id", tmdbId);
                item.put("catalog_item_id", tmdbId);
                item.put("title", title);
                item.put("original_title", origTitle);
                item.put("kind", isTv ? "serie" : "movie");
                item.put("year", year);
                item.put("vote_average", vote);
                item.put("poster_path", poster);
                item.put("backdrop_path", backdrop);
                item.put("overview", overview);
                item.put("provider_name", "CineHax");
                results.add(new CatalogData.Entry(item, "CineHax"));
            }
        } catch (Exception ignored) {
        }
        return results;
    }

    private static int relevanceScore(CatalogData.Entry e, String normQ, String normAlt) {
        if (e == null || e.title == null)
            return 0;
        String t = normalizeForSearch(e.title);
        String orig = normalizeForSearch(e.originalTitle);
        if (t.isEmpty() && orig.isEmpty())
            return 0;

        int best = 0;
        String[] queries = (normAlt != null && !normAlt.isEmpty() && !normAlt.equals(normQ))
                ? new String[] { normQ, normAlt }
                : new String[] { normQ };
        for (String q : queries) {
            if (q == null || q.isEmpty())
                continue;
            if (t.equals(q) || orig.equals(q)) {
                best = Math.max(best, 100);
                continue;
            }
            if (t.startsWith(q) || orig.startsWith(q)) {
                best = Math.max(best, 85);
                continue;
            }
            if (t.contains(q) || orig.contains(q)) {
                best = Math.max(best, 75);
                continue;
            }
            // Comparación por palabras significativas (>= 3 letras)
            String[] words = q.split("\\s+");
            int totalMeaningful = 0;
            int matched = 0;
            for (String w : words) {
                if (w.length() < 3)
                    continue;
                if (w.equals("the") || w.equals("los") || w.equals("las") || w.equals("del") || w.equals("con")
                        || w.equals("por") || w.equals("una"))
                    continue;
                totalMeaningful++;
                if (t.contains(w) || orig.contains(w))
                    matched++;
            }
            if (totalMeaningful > 0 && matched > 0) {
                int ratio = (matched * 65) / totalMeaningful;
                if (totalMeaningful == 1 || matched >= Math.max(1, (totalMeaningful + 1) / 2)) {
                    best = Math.max(best, ratio);
                }
            }
        }
        return best;
    }

    private static List<CatalogData.Entry> filterAndRankByRelevance(List<CatalogData.Entry> raw, String q, String alt) {
        if (raw == null || raw.isEmpty())
            return raw;
        String normQ = normalizeForSearch(q);
        String normAlt = normalizeForSearch(alt);
        List<CatalogData.Entry> kept = new ArrayList<>();
        final Map<CatalogData.Entry, Integer> scores = new java.util.IdentityHashMap<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (CatalogData.Entry e : raw) {
            int sc = relevanceScore(e, normQ, normAlt);
            if (sc >= 35) {
                String dedupKey = normalizeForSearch(e.title) + "|" + (e.isMovie() ? "m" : "s") + "|" + e.year;
                if (seen.add(dedupKey)) {
                    kept.add(e);
                    scores.put(e, sc);
                }
            }
        }
        Collections.sort(kept, (a, b) -> {
            int sa = scores.containsKey(a) ? scores.get(a) : 0;
            int sb = scores.containsKey(b) ? scores.get(b) : 0;
            if (sb != sa)
                return Integer.compare(sb, sa);
            return Double.compare(b.rating, a.rating);
        });
        return kept;
    }

    private static final Map<String, String> SPANISH_SYNOPSES = new LinkedHashMap<>();
    static {
        SPANISH_SYNOPSES.put("37065",
                "Erkenci Kuş (Pájaro Soñador / Soñar Contigo): Sanem es una joven soñadora que entra a trabajar en una importante agencia de publicidad en Estambul, donde conoce a Can Divit, un espíritu libre y fotógrafo de renombre mundial. Entre enredos y secretos nace una inolvidable historia de amor.");
    }

    public static List<CatalogData.Entry> searchTvMazeShows(String query) {
        List<CatalogData.Entry> results = new ArrayList<>();
        try {
            String url = "https://api.tvmaze.com/search/shows?q=" + URLEncoder.encode(query.trim(), "UTF-8");
            JSONArray arr = new JSONArray(HttpSupport.text(url, "https://www.tvmaze.com/"));
            for (int i = 0; i < Math.min(arr.length(), 10); i++) {
                JSONObject row = arr.optJSONObject(i);
                if (row == null)
                    continue;
                JSONObject show = row.optJSONObject("show");
                if (show == null)
                    continue;
                CatalogData.Entry entry = parseTvMazeShow(show);
                if (entry != null)
                    results.add(entry);
            }
        } catch (Exception ignored) {
        }
        return results;
    }

    public static CatalogData.Entry parseTvMazeShow(JSONObject show) {
        try {
            long sid = show.optLong("id");
            String name = show.optString("name", "Serie");
            String premiered = show.optString("premiered", "");
            int year = 0;
            if (premiered.length() >= 4) {
                try {
                    year = Integer.parseInt(premiered.substring(0, 4));
                } catch (Exception ignored) {
                }
            }
            JSONObject img = show.optJSONObject("image");
            String poster = img != null ? img.optString("original", img.optString("medium", "")) : "";
            String backdrop = img != null ? img.optString("medium", poster) : poster;
            JSONObject ratingObj = show.optJSONObject("rating");
            double rating = ratingObj != null ? ratingObj.optDouble("average", 0.0) : 0.0;
            int runtime = show.optInt("runtime", show.optInt("averageRuntime", 45));
            String summary = stripHtml(show.optString("summary", ""));
            if (SPANISH_SYNOPSES.containsKey(String.valueOf(sid))) {
                summary = SPANISH_SYNOPSES.get(String.valueOf(sid));
            }
            String origTitle = "";
            if (sid == 37065 || name.toLowerCase(Locale.ROOT).contains("erkenci")) {
                name = "Erkenci Kuş (Pájaro Soñador)";
                origTitle = "Erkenci Kuş · Telenovela Turca";
            }
            JSONObject item = new JSONObject();
            item.put("tvmaze_id", sid);
            item.put("catalog_item_id", sid);
            item.put("title", name);
            item.put("original_title", origTitle);
            item.put("kind", "serie");
            item.put("year", year);
            item.put("runtime", runtime);
            item.put("vote_average", rating);
            item.put("poster_path", poster);
            item.put("backdrop_path", backdrop);
            item.put("overview", summary);
            item.put("provider_name", "Catálogo Global TV");
            return new CatalogData.Entry(item, "Catálogo Global TV");
        } catch (Exception e) {
            return null;
        }
    }

    public static List<ActorItem> searchTvMazeActors(String query) {
        List<ActorItem> actors = new ArrayList<>();
        try {
            String url = "https://api.tvmaze.com/search/people?q=" + URLEncoder.encode(query.trim(), "UTF-8");
            JSONArray arr = new JSONArray(HttpSupport.text(url, "https://www.tvmaze.com/"));
            for (int i = 0; i < Math.min(arr.length(), 8); i++) {
                JSONObject row = arr.optJSONObject(i);
                if (row == null)
                    continue;
                JSONObject person = row.optJSONObject("person");
                if (person == null)
                    continue;
                long pid = person.optLong("id");
                String name = person.optString("name", "");
                JSONObject img = person.optJSONObject("image");
                String photo = img != null ? img.optString("medium", img.optString("original", "")) : "";
                if (name.isEmpty())
                    continue;
                JSONObject countryObj = person.optJSONObject("country");
                String country = countryObj != null ? countryObj.optString("name", "") : "";
                String bday = person.isNull("birthday") ? "" : person.optString("birthday", "");
                ActorItem ai = new ActorItem(name, country.isEmpty() ? "Actor / Actriz" : country, photo, "", 0, pid);
                ai.birthday = bday;
                ai.country = country;
                actors.add(ai);
            }
        } catch (Exception ignored) {
        }
        return actors;
    }

    public static GlobalSearchResult searchUnified(final String rawQuery, boolean globalMode, String activeProvider) {
        final String q = rawQuery == null ? "" : rawQuery.trim();
        final String alt = resolveBilingualAlias(q);
        final GlobalSearchResult out = new GlobalSearchResult(q, alt);
        if (q.isEmpty())
            return out;

        List<Future<?>> futures = new ArrayList<>();

        String normQ = java.text.Normalizer.normalize(q, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
        boolean isTurkishIntent = normQ.contains("turca") || normQ.contains("turco") || normQ.contains("turquia")
                || normQ.contains("turk");
        boolean isJapaneseIntent = normQ.contains("japon") || normQ.contains("anime") || normQ.contains("manga")
                || normQ.contains("shonen") || normQ.contains("animacion");
        boolean isKoreanIntent = normQ.contains("corea") || normQ.contains("dorama") || normQ.contains("kdrama")
                || normQ.contains("k-drama") || normQ.contains("asiat");
        boolean isLatinIntent = normQ.contains("latina") || normQ.contains("latino") || normQ.contains("mexic")
                || normQ.contains("colomb") || normQ.contains("argentin") || normQ.contains("novela")
                || normQ.contains("telenovela");
        boolean isMusicIntent = normQ.contains("musica") || normQ.contains("concierto") || normQ.contains("recital")
                || normQ.contains("unplugged") || normQ.contains("live in") || normQ.contains("en vivo")
                || normQ.contains("rock");
        boolean isHorrorIntent = normQ.contains("terror") || normQ.contains("miedo") || normQ.contains("horror");
        boolean isActionIntent = normQ.contains("accion") || normQ.contains("action");
        boolean isComedyIntent = normQ.contains("comedia") || normQ.contains("humor");
        boolean isSciFiIntent = normQ.contains("ciencia") || normQ.contains("ficcion") || normQ.contains("sci-fi");

        // 1. Buscar actores coincidentes
        futures.add(POOL.submit(() -> {
            List<ActorItem> people = searchTvMazeActors(q);
            synchronized (out) {
                out.matchedActors.addAll(people);
            }
        }));

        // 2. Búsqueda por intención temática en taxonomías reales de CineHax y
        // proveedores dedicados
        if (isTurkishIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        List<CatalogData.Entry> list = new ArrayList<>();
                        for (int pageIdx = 1; pageIdx <= 3; pageIdx++) {
                            try {
                                CatalogData.CatalogPage p = ch.catalog("country:tr", "", pageIdx);
                                if (p != null && !p.entries.isEmpty()) {
                                    for (CatalogData.Entry e : p.entries)
                                        list.add(withProvider(e, "CineHax"));
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        if (!list.isEmpty()) {
                            synchronized (out) {
                                out.byProvider.put("CineHax · Novelas y Series Turcas", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                List<CatalogData.Entry> list = new ArrayList<>();
                for (String tShow : new String[] {
                        "Erkenci Kus", "Kara Sevda", "Sen Cal Kapimi", "Fatmagul", "Hercai", "Yargi",
                        "Dolunay", "Bir Zamanlar Cukurova", "Muhtesem Yuzyil", "Teskilat", "Kurulus Osman",
                        "Dirilis Ertugrul", "Siyah Beyaz Ask", "Cukur", "Marasli", "Sahmaran", "Kulup"
                }) {
                    list.addAll(searchTvMazeShows(tShow));
                }
                if (!list.isEmpty()) {
                    synchronized (out) {
                        out.byProvider.put("Novelas Turcas Populares", list);
                    }
                }
            }));
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        List<CatalogData.Entry> list = new ArrayList<>();
                        for (String tFilm : new String[] { "Milagro en la celda 7", "El violin de mi padre",
                                "Tacticas de amor", "Vidas de papel", "Quedate", "Claves del corazon" }) {
                            try {
                                CatalogData.CatalogPage p = ch.catalog("movie", tFilm, 1);
                                if (p != null && !p.entries.isEmpty()) {
                                    for (CatalogData.Entry e : p.entries)
                                        list.add(withProvider(e, "CineHax"));
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        if (!list.isEmpty()) {
                            synchronized (out) {
                                out.byProvider.put("🇹🇷 Películas y Cine Turco", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        if (isJapaneseIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        List<CatalogData.Entry> list = new ArrayList<>();
                        for (int pageIdx = 1; pageIdx <= 3; pageIdx++) {
                            try {
                                CatalogData.CatalogPage p = ch.catalog("country:jp", "", pageIdx);
                                if (p != null && !p.entries.isEmpty()) {
                                    for (CatalogData.Entry e : p.entries)
                                        list.add(withProvider(e, "CineHax"));
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        for (int pageIdx = 1; pageIdx <= 2; pageIdx++) {
                            try {
                                CatalogData.CatalogPage p = ch.catalog("genre:animacion", "", pageIdx);
                                if (p != null && !p.entries.isEmpty()) {
                                    for (CatalogData.Entry e : p.entries)
                                        list.add(withProvider(e, "CineHax"));
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        if (!list.isEmpty()) {
                            synchronized (out) {
                                out.byProvider.put("CineHax · Japón y Anime", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider la = VideoProviders.find("LatAnime");
                    if (la != null) {
                        CatalogData.CatalogPage p = la.catalog("serie", q, 1);
                        if (p != null && !p.entries.isEmpty()) {
                            List<CatalogData.Entry> list = new ArrayList<>();
                            for (CatalogData.Entry e : p.entries)
                                list.add(withProvider(e, "LatAnime"));
                            synchronized (out) {
                                out.byProvider.put("LatAnime · Anime Latino", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                List<CatalogData.Entry> list = new ArrayList<>();
                for (String aShow : new String[] {
                        "Dragon Ball Z", "Naruto Shippuden", "One Piece", "Attack on Titan", "Demon Slayer",
                        "Jujutsu Kaisen", "Death Note", "Bleach", "Fullmetal Alchemist", "Hunter x Hunter",
                        "My Hero Academia", "Chainsaw Man", "Solo Leveling", "Tokyo Ghoul"
                }) {
                    list.addAll(searchTvMazeShows(aShow));
                }
                if (!list.isEmpty()) {
                    synchronized (out) {
                        out.byProvider.put("Anime Popular", list);
                    }
                }
            }));
        }

        if (isKoreanIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        List<CatalogData.Entry> list = new ArrayList<>();
                        for (int pageIdx = 1; pageIdx <= 3; pageIdx++) {
                            try {
                                CatalogData.CatalogPage p = ch.catalog("country:kr", "", pageIdx);
                                if (p != null && !p.entries.isEmpty()) {
                                    for (CatalogData.Entry e : p.entries)
                                        list.add(withProvider(e, "CineHax"));
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        if (!list.isEmpty()) {
                            synchronized (out) {
                                out.byProvider.put("CineHax · K-Dramas Corea", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider sl = VideoProviders.find("SoloLatino");
                    if (sl != null) {
                        CatalogData.CatalogPage p = sl.catalog("serie", q, 1);
                        if (p != null && !p.entries.isEmpty()) {
                            List<CatalogData.Entry> list = new ArrayList<>();
                            for (CatalogData.Entry e : p.entries)
                                list.add(withProvider(e, "SoloLatino"));
                            synchronized (out) {
                                out.byProvider.put("SoloLatino · Doramas y Series", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                List<CatalogData.Entry> list = new ArrayList<>();
                for (String kShow : new String[] {
                        "Squid Game", "Crash Landing on You", "The Glory", "All of Us Are Dead",
                        "Descendants of the Sun", "Vincenzo", "Goblin", "Itaewon Class",
                        "True Beauty", "Boys Over Flowers", "Extraordinary Attorney Woo",
                        "Sweet Home", "Business Proposal", "Hotel Del Luna"
                }) {
                    list.addAll(searchTvMazeShows(kShow));
                }
                if (!list.isEmpty()) {
                    synchronized (out) {
                        out.byProvider.put("K-Dramas y Doramas Populares", list);
                    }
                }
            }));
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        List<CatalogData.Entry> list = new ArrayList<>();
                        for (String kFilm : new String[] { "Parasite", "Estacion Zombie", "Oldboy", "La Doncella",
                                "Memorias de un Asesino", "Exhuma", "Encontre al Diablo", "Burning" }) {
                            try {
                                CatalogData.CatalogPage p = ch.catalog("movie", kFilm, 1);
                                if (p != null && !p.entries.isEmpty()) {
                                    for (CatalogData.Entry e : p.entries)
                                        list.add(withProvider(e, "CineHax"));
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        if (!list.isEmpty()) {
                            synchronized (out) {
                                out.byProvider.put("🇰🇷 Cine y Películas Coreanas", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        if (isLatinIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        List<CatalogData.Entry> list = new ArrayList<>();
                        for (String cCode : new String[] { "co", "mx", "ar" }) {
                            for (int pageIdx = 1; pageIdx <= 2; pageIdx++) {
                                try {
                                    CatalogData.CatalogPage p = ch.catalog("country:" + cCode, "", pageIdx);
                                    if (p != null && !p.entries.isEmpty()) {
                                        for (CatalogData.Entry e : p.entries)
                                            list.add(withProvider(e, "CineHax"));
                                    }
                                } catch (Exception ignored) {
                                }
                            }
                        }
                        if (!list.isEmpty()) {
                            synchronized (out) {
                                out.byProvider.put("🇨🇴 Colombia & 🇲🇽 México · Series y Novelas", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider sl = VideoProviders.find("SoloLatino");
                    if (sl != null) {
                        CatalogData.CatalogPage p = sl.catalog("serie", q, 1);
                        if (p != null && !p.entries.isEmpty()) {
                            List<CatalogData.Entry> list = new ArrayList<>();
                            for (CatalogData.Entry e : p.entries)
                                list.add(withProvider(e, "SoloLatino"));
                            synchronized (out) {
                                out.byProvider.put("SoloLatino · Novelas Latinas", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
            futures.add(POOL.submit(() -> {
                List<CatalogData.Entry> list = new ArrayList<>();
                for (String lShow : new String[] {
                        "Yo soy Betty la fea", "Cafe con aroma de mujer", "Pasion de gavilanes",
                        "La Reina del Flow", "Rosario Tijeras", "El Cartel de los Sapos",
                        "Escobar el Patron del Mal", "Las munecas de la mafia", "El Chavo",
                        "El Senor de los Cielos", "Cuna de Lobos", "Rubi", "La Usurpadora",
                        "Rebelde", "La Reina del Sur", "Teresa", "Los Simuladores", "El Encargado"
                }) {
                    list.addAll(searchTvMazeShows(lShow));
                }
                if (!list.isEmpty()) {
                    synchronized (out) {
                        out.byProvider.put("Telenovelas y Clásicos Latinos", list);
                    }
                }
            }));
        }

        if (isMusicIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    List<CatalogData.Entry> yt = YouTubeEngine.search("concierto completo en vivo recital hd " + q);
                    if (yt != null && !yt.isEmpty()) {
                        synchronized (out) {
                            out.byProvider.put("🎸 Conciertos y Música en Vivo HD", yt);
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        if (isHorrorIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        CatalogData.CatalogPage p = ch.catalog("genre:terror", "", 1);
                        if (!p.entries.isEmpty()) {
                            List<CatalogData.Entry> list = new ArrayList<>();
                            for (CatalogData.Entry e : p.entries)
                                list.add(withProvider(e, "CineHax"));
                            synchronized (out) {
                                out.byProvider.put("CineHax · Terror", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        if (isActionIntent) {
            futures.add(POOL.submit(() -> {
                try {
                    VideoProvider ch = VideoProviders.find("CineHax");
                    if (ch != null) {
                        CatalogData.CatalogPage p = ch.catalog("genre:accion", "", 1);
                        if (!p.entries.isEmpty()) {
                            List<CatalogData.Entry> list = new ArrayList<>();
                            for (CatalogData.Entry e : p.entries)
                                list.add(withProvider(e, "CineHax"));
                            synchronized (out) {
                                out.byProvider.put("CineHax · Acción", list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        final boolean isBroadIntent = isTurkishIntent || isJapaneseIntent || isKoreanIntent
                || isLatinIntent || isMusicIntent || isHorrorIntent || isActionIntent
                || isComedyIntent || isSciFiIntent;

        // 2.4. Búsqueda directa por ID numérico de TMDB (ej. 57706 o tmdb:57706)
        boolean isTmdbIdQuery = q.matches("(?i)^(?:tmdb:|id:)?\\s*\\d{2,9}$");
        String effectiveQ = q;
        String effectiveAlt = alt;
        if (isTmdbIdQuery) {
            List<CatalogData.Entry> byId = searchTmdbById(q);
            if (!byId.isEmpty()) {
                synchronized (out) {
                    out.byProvider.put("🎯 Búsqueda directa por ID (TMDB)", byId);
                }
                CatalogData.Entry top = byId.get(0);
                if (top.title != null && !top.title.trim().isEmpty()) {
                    effectiveQ = top.title.trim();
                }
                if (effectiveAlt.isEmpty() && top.originalTitle != null && !top.originalTitle.trim().isEmpty()) {
                    effectiveAlt = top.originalTitle.trim();
                }
            }
        }

        // 2.5. Consulta rápida a TMDB en español para obtener coincidencias exactas y
        // título original (ej. Traicionada -> Sadakatsiz)
        final List<CatalogData.Entry> tmdbExact = (isBroadIntent || isTmdbIdQuery) ? Collections.<CatalogData.Entry>emptyList()
                : searchTmdbMultiSpanish(effectiveQ);
        if (!tmdbExact.isEmpty()) {
            List<CatalogData.Entry> filteredTmdb = filterAndRankByRelevance(tmdbExact, effectiveQ, effectiveAlt);
            if (!filteredTmdb.isEmpty()) {
                synchronized (out) {
                    out.byProvider.put("⭐ Coincidencias Exactas (TMDB Español)", filteredTmdb);
                }
                if (effectiveAlt.isEmpty()) {
                    String topOrig = filteredTmdb.get(0).originalTitle;
                    if (topOrig != null && !topOrig.trim().isEmpty() && !normalizeForSearch(topOrig).equals(normQ)) {
                        effectiveAlt = topOrig.trim();
                    }
                }
            }
        }
        final String finalAlt = effectiveAlt;

        // 3. Buscar en Catálogo Global Bilingüe (TVMaze + AKAs como Erkenci Kuş /
        // Pájaro Soñador / Sadakatsiz)
        futures.add(POOL.submit(() -> {
            List<CatalogData.Entry> globalShows = new ArrayList<>();
            globalShows.addAll(searchTvMazeShows(q));
            if (!finalAlt.isEmpty()) {
                globalShows.addAll(searchTvMazeShows(finalAlt));
            }
            if (!isBroadIntent) {
                globalShows = filterAndRankByRelevance(globalShows, q, finalAlt);
            }
            if (!globalShows.isEmpty()) {
                synchronized (out) {
                    out.byProvider.put("Catálogo Global (Bilingüe / Actores)", globalShows);
                }
            }
        }));

        // 4. Proveedores a consultar (todos en paralelo si Búsqueda global está activa)
        final String[] providersToQuery = globalMode
                ? new String[] { "CineHax", "SoloLatino", "CineCalidad", "Seriesflix", "SeriesMetro", "Pelispedia",
                        "JKAnime", "LatAnime", "TioAnime", "FlixLatam", "HenaoJara", "VerPelisTop" }
                : new String[] { (activeProvider == null || activeProvider.isEmpty()) ? "CineHax" : activeProvider };

        for (final String provName : providersToQuery) {
            futures.add(POOL.submit(() -> {
                VideoProvider vp = VideoProviders.find(provName);
                if (vp == null)
                    return;
                List<CatalogData.Entry> found = new ArrayList<>();
                try {
                    CatalogData.CatalogPage p1 = vp.catalog("movie", q, 1);
                    for (CatalogData.Entry e : p1.entries)
                        found.add(withProvider(e, provName));
                } catch (Exception ignored) {
                }
                if (vp.supportsSeries()) {
                    try {
                        CatalogData.CatalogPage ps = vp.catalog("serie", q, 1);
                        for (CatalogData.Entry e : ps.entries)
                            found.add(withProvider(e, provName));
                    } catch (Exception ignored) {
                    }
                }
                if (!finalAlt.isEmpty()) {
                    try {
                        CatalogData.CatalogPage pAlt = vp.catalog("movie", finalAlt, 1);
                        for (CatalogData.Entry e : pAlt.entries)
                            found.add(withProvider(e, provName));
                    } catch (Exception ignored) {
                    }
                    if (vp.supportsSeries()) {
                        try {
                            CatalogData.CatalogPage pAltS = vp.catalog("serie", finalAlt, 1);
                            for (CatalogData.Entry e : pAltS.entries)
                                found.add(withProvider(e, provName));
                        } catch (Exception ignored) {
                        }
                    }
                }
                if (!isBroadIntent) {
                    found = filterAndRankByRelevance(found, q, finalAlt);
                }
                if (!found.isEmpty()) {
                    synchronized (out) {
                        out.byProvider.put(provName, found);
                    }
                }
            }));
        }

        for (Future<?> f : futures) {
            try {
                f.get(7, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    public static List<ActorItem> fetchCast(CatalogData.Entry entry) {
        List<ActorItem> cast = new ArrayList<>();
        // 1. Intentar desde CineHax si tiene catalog_item_id y pertenece a CineHax
        if (entry.id > 0 && ("CineHax".equals(entry.providerName) || entry.tvmazeId == 0)) {
            try {
                String route = (entry.castUrl != null && !entry.castUrl.isEmpty())
                        ? entry.castUrl
                        : ("/api/theme/cast?item_id=" + entry.id);
                String url = route.startsWith("http") ? route : ("https://cinehax.org" + route);
                JSONObject obj = new JSONObject(HttpSupport.text(url, "https://cinehax.org/"));
                JSONArray arr = obj.optJSONArray("cast");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject c = arr.optJSONObject(i);
                        if (c == null)
                            continue;
                        String name = c.optString("name", "");
                        String role = c.optString("role", "");
                        String profile = c.optString("profile_url", "");
                        String slug = c.optString("slug", "");
                        long pid = c.optLong("person_id", 0);
                        if (!name.isEmpty()) {
                            cast.add(new ActorItem(name, role, profile, slug, pid, 0));
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Si es de TVMaze o si no trajo actores, consultar TVMaze Cast
        if (cast.isEmpty()) {
            long tvId = entry.tvmazeId;
            if (tvId <= 0) {
                String cleanTitle = entry.title.replaceAll("\\s*\\(.*?\\)\\s*", "").trim();
                List<CatalogData.Entry> matches = searchTvMazeShows(cleanTitle);
                if (!matches.isEmpty())
                    tvId = matches.get(0).tvmazeId;
            }
            if (tvId > 0) {
                try {
                    String url = "https://api.tvmaze.com/shows/" + tvId + "/cast";
                    JSONArray arr = new JSONArray(HttpSupport.text(url, "https://www.tvmaze.com/"));
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject row = arr.optJSONObject(i);
                        if (row == null)
                            continue;
                        JSONObject person = row.optJSONObject("person");
                        JSONObject character = row.optJSONObject("character");
                        if (person == null)
                            continue;
                        long pid = person.optLong("id");
                        String name = person.optString("name", "");
                        String role = character != null ? character.optString("name", "") : "";
                        JSONObject img = person.optJSONObject("image");
                        String photo = img != null ? img.optString("medium", img.optString("original", "")) : "";
                        if (!name.isEmpty()) {
                            ActorItem ai = new ActorItem(name, role, photo, "", 0, pid);
                            ai.birthday = person.isNull("birthday") ? "" : person.optString("birthday", "");
                            JSONObject countryObj = person.optJSONObject("country");
                            ai.country = countryObj != null ? countryObj.optString("name", "") : "";
                            cast.add(ai);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return cast;
    }

    public static ActorProfile fetchActorProfile(ActorItem actor) {
        ActorProfile profile = new ActorProfile(actor);
        Map<String, CatalogData.Entry> uniqueWorks = new LinkedHashMap<>();

        // 1. Si tiene slug en CineHax, traer sus películas y series en español desde
        // CineHax
        String slug = actor.slug;
        if (slug == null || slug.isEmpty()) {
            slug = java.text.Normalizer.normalize(actor.name, java.text.Normalizer.Form.NFD)
                    .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        }
        if (!slug.isEmpty()) {
            try {
                JSONObject resp = CineHaxProvider.api("/taxonomies/person/" + slug);
                CatalogData.CatalogPage cp = new CatalogData.CatalogPage(resp, 1);
                for (CatalogData.Entry e : cp.entries) {
                    uniqueWorks.put(e.title.toLowerCase(Locale.ROOT), withProvider(e, "CineHax"));
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Consultar también TVMaze para biografía, fecha de nacimiento, país y
        // series internacionales
        long tvPid = actor.tvmazePersonId;
        if (tvPid <= 0) {
            List<ActorItem> found = searchTvMazeActors(actor.name);
            if (!found.isEmpty()) {
                ActorItem f = found.get(0);
                tvPid = f.tvmazePersonId;
                if (actor.birthday.isEmpty())
                    actor.birthday = f.birthday;
                if (actor.country.isEmpty())
                    actor.country = f.country;
            }
        }
        if (tvPid > 0) {
            try {
                JSONObject pObj = new JSONObject(
                        HttpSupport.text("https://api.tvmaze.com/people/" + tvPid, "https://www.tvmaze.com/"));
                if (actor.birthday.isEmpty() && !pObj.isNull("birthday"))
                    actor.birthday = pObj.optString("birthday", "");
                JSONObject cObj = pObj.optJSONObject("country");
                if (actor.country.isEmpty() && cObj != null)
                    actor.country = cObj.optString("name", "");
            } catch (Exception ignored) {
            }

            try {
                JSONArray credits = new JSONArray(
                        HttpSupport.text("https://api.tvmaze.com/people/" + tvPid + "/castcredits?embed=show",
                                "https://www.tvmaze.com/"));
                for (int i = 0; i < credits.length(); i++) {
                    JSONObject cr = credits.optJSONObject(i);
                    if (cr == null)
                        continue;
                    JSONObject emb = cr.optJSONObject("_embedded");
                    if (emb == null)
                        continue;
                    JSONObject show = emb.optJSONObject("show");
                    if (show == null)
                        continue;
                    CatalogData.Entry se = parseTvMazeShow(show);
                    if (se != null) {
                        String key = se.title.toLowerCase(Locale.ROOT);
                        if (!uniqueWorks.containsKey(key))
                            uniqueWorks.put(key, se);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // 3. Buscar también por nombre del actor en CineHax Search por si tiene más
        // títulos doblados
        try {
            CatalogData.CatalogPage searchCp = CineHaxProvider.catalog("movie", actor.name, 1);
            for (CatalogData.Entry e : searchCp.entries) {
                String key = e.title.toLowerCase(Locale.ROOT);
                if (!uniqueWorks.containsKey(key))
                    uniqueWorks.put(key, withProvider(e, "CineHax"));
            }
        } catch (Exception ignored) {
        }

        profile.works.addAll(uniqueWorks.values());
        return profile;
    }

    public static long resolveTmdbMovieId(CatalogData.Entry entry) {
        if (entry.tmdb > 0)
            return entry.tmdb;
        String clean = entry.title.replaceAll("\\s*\\(.*?\\)\\s*", "").trim();
        String apiKey = "4ef0d7355d9ffb5151e987764708ce96";
        try {
            String url = "https://api.themoviedb.org/3/search/movie?api_key=" + apiKey + "&query="
                    + URLEncoder.encode(clean, "UTF-8") + "&language=es-MX";
            if (entry.year > 0)
                url += "&year=" + entry.year;
            JSONObject resp = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
            JSONArray res = resp.optJSONArray("results");
            if ((res == null || res.length() == 0) && entry.year > 0) {
                url = "https://api.themoviedb.org/3/search/movie?api_key=" + apiKey + "&query="
                        + URLEncoder.encode(clean, "UTF-8") + "&language=es-MX";
                resp = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
                res = resp.optJSONArray("results");
            }
            if (res != null && res.length() > 0) {
                long tid = res.optJSONObject(0).optLong("id", 0);
                if (tid > 0) {
                    entry.setTmdb(tid);
                    return tid;
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    public static long resolveTmdbTvId(CatalogData.Entry entry) {
        if (entry.tmdb > 0)
            return entry.tmdb;
        String clean = entry.title.replaceAll("\\s*\\(.*?\\)\\s*", "").trim();
        String apiKey = "4ef0d7355d9ffb5151e987764708ce96";
        try {
            String url = "https://api.themoviedb.org/3/search/tv?api_key=" + apiKey + "&query="
                    + URLEncoder.encode(clean, "UTF-8") + "&language=es-MX";
            JSONObject resp = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
            JSONArray res = resp.optJSONArray("results");
            if (res != null && res.length() > 0) {
                long tid = res.optJSONObject(0).optLong("id", 0);
                if (tid > 0) {
                    entry.setTmdb(tid);
                    return tid;
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    public static List<EpisodeCard> fetchRichEpisodes(CatalogData.Entry entry, VideoProvider provider, int season,
            int page) {
        List<EpisodeCard> list = new ArrayList<>();
        // 1. Si proviene de un VideoProvider con episodios propios (SeriesMetro,
        // LatAnime, JKAnime, TioAnime...)
        if (provider != null && !"Catálogo Global TV".equals(entry.providerName)
                && !"CineHax".equals(entry.providerName)) {
            try {
                JSONObject resp = provider.episodes(entry, season, page);
                JSONArray arr = resp.optJSONArray("episodes");
                if (arr != null && arr.length() > 0) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject ep = arr.optJSONObject(i);
                        if (ep == null)
                            continue;
                        int num = ep.optInt("episode", i + 1);
                        String title = ep.optString("title", "Episodio " + num);
                        String ov = ep.isNull("overview") ? "" : ep.optString("overview", "");
                        String still = ep.isNull("still_path") ? "" : ep.optString("still_path", "");
                        String thumb = still.startsWith("/") ? ("https://image.tmdb.org/t/p/w300" + still)
                                : (still.startsWith("https://") ? still : entry.backdrop);
                        String air = ep.isNull("air_date") ? "" : ep.optString("air_date", "");
                        int rt = ep.optInt("runtime", entry.runtime);
                        boolean play = ep.optBoolean("playable", true);
                        list.add(new EpisodeCard(season, num, title, ov, thumb, air, rt, play));
                    }
                    return list;
                }
            } catch (Exception ignored) {
            }
        }

        // Si es CineHax con item_id válido (> 0)
        if ("CineHax".equals(entry.providerName) && entry.id > 0) {
            try {
                JSONObject resp = provider.episodes(entry, season, page);
                JSONArray arr = resp.optJSONArray("episodes");
                if (arr != null && arr.length() > 0) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject ep = arr.optJSONObject(i);
                        if (ep == null)
                            continue;
                        int num = ep.optInt("episode", i + 1);
                        String title = ep.optString("title", "Episodio " + num);
                        String ov = ep.isNull("overview") ? "" : ep.optString("overview", "");
                        String still = ep.isNull("still_path") ? "" : ep.optString("still_path", "");
                        String thumb = still.startsWith("/") ? ("https://image.tmdb.org/t/p/w300" + still)
                                : (still.startsWith("https://") ? still : entry.backdrop);
                        String air = ep.isNull("air_date") ? "" : ep.optString("air_date", "");
                        int rt = ep.optInt("runtime", entry.runtime);
                        boolean play = ep.optBoolean("playable", true);
                        list.add(new EpisodeCard(season, num, title, ov, thumb, air, rt, play));
                    }
                    return list;
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Consulta a TMDB oficial por temporada (Dragon Ball, Anime, series TMDB)
        long tmdbId = resolveTmdbTvId(entry);
        if (tmdbId > 0) {
            try {
                String apiKey = "4ef0d7355d9ffb5151e987764708ce96";
                String url = "https://api.themoviedb.org/3/tv/" + tmdbId + "/season/" + season + "?api_key=" + apiKey
                        + "&language=es-MX";
                JSONObject sObj = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
                JSONArray epArr = sObj.optJSONArray("episodes");
                if (epArr != null && epArr.length() > 0) {
                    for (int i = 0; i < epArr.length(); i++) {
                        JSONObject ep = epArr.optJSONObject(i);
                        if (ep == null)
                            continue;
                        int num = ep.optInt("episode_number", i + 1);
                        String title = ep.optString("name", "Capítulo " + num);
                        String ov = ep.optString("overview", "");
                        if (ov.isEmpty()) {
                            ov = "Capítulo " + num + " de la temporada " + season + " de " + entry.title + ".";
                        }
                        String still = ep.optString("still_path", "");
                        String thumb = (!still.isEmpty() && still.startsWith("/"))
                                ? ("https://image.tmdb.org/t/p/w300" + still)
                                : entry.backdrop;
                        String air = ep.optString("air_date", "");
                        int rt = ep.optInt("runtime", entry.runtime > 0 ? entry.runtime : 24);
                        list.add(new EpisodeCard(season, num, title, ov, thumb, air, rt, true));
                    }
                    if (!list.isEmpty())
                        return list;
                }
            } catch (Exception ignored) {
            }
        }

        // 3. Respaldo o serie de TVMaze (como Erkenci Kuş / Pájaro Soñador)
        long tvId = entry.tvmazeId;
        if (tvId <= 0) {
            String clean = entry.title.replaceAll("\\s*\\(.*?\\)\\s*", "").trim();
            List<CatalogData.Entry> m = searchTvMazeShows(clean);
            if (!m.isEmpty()) {
                tvId = m.get(0).tvmazeId;
                entry.setTvmazeId(tvId);
            }
        }
        if (tvId > 0) {
            try {
                JSONArray arr = new JSONArray(HttpSupport.text("https://api.tvmaze.com/shows/" + tvId + "/episodes",
                        "https://www.tvmaze.com/"));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject ep = arr.optJSONObject(i);
                    if (ep == null)
                        continue;
                    int s = ep.optInt("season", 1);
                    if (s != season)
                        continue;
                    int num = ep.optInt("number", i + 1);
                    String title = ep.optString("name", "Capítulo " + num);
                    if (title.startsWith("Episode "))
                        title = "Capítulo " + num;
                    String rawSummary = ep.isNull("summary") ? "" : ep.optString("summary", "");
                    if ("null".equalsIgnoreCase(rawSummary))
                        rawSummary = "";
                    String ov = stripHtml(rawSummary);
                    if (ov.isEmpty() || "null".equalsIgnoreCase(ov)) {
                        ov = "Capítulo " + num + " de la temporada " + season + " de " + entry.title + ".";
                    }
                    JSONObject img = ep.optJSONObject("image");
                    String thumb = img != null ? img.optString("medium", img.optString("original", entry.poster))
                            : entry.poster;
                    String air = ep.optString("airdate", "");
                    int rt = ep.optInt("runtime", 45);
                    list.add(new EpisodeCard(s, num, title, ov, thumb, air, rt, true));
                }
            } catch (Exception ignored) {
            }
        }
        return list;
    }

    public static JSONArray fetchSeasonsWithFallback(CatalogData.Entry entry, VideoProvider provider) {
        if (provider != null && !"Catálogo Global TV".equals(entry.providerName)
                && !"CineHax".equals(entry.providerName)) {
            try {
                JSONArray s = provider.seasons(entry);
                if (s != null && s.length() > 0)
                    return s;
            } catch (Exception ignored) {
            }
        }
        if ("CineHax".equals(entry.providerName) && entry.id > 0) {
            try {
                JSONArray s = provider.seasons(entry);
                if (s != null && s.length() > 0)
                    return s;
            } catch (Exception ignored) {
            }
        }

        // 1. Intentar con TMDB oficial (ideal para Anime, Dragon Ball, Doramas, Series
        // globales)
        long tmdbId = resolveTmdbTvId(entry);
        if (tmdbId > 0) {
            try {
                String apiKey = "4ef0d7355d9ffb5151e987764708ce96";
                String url = "https://api.themoviedb.org/3/tv/" + tmdbId + "?api_key=" + apiKey + "&language=es-MX";
                JSONObject tObj = new JSONObject(HttpSupport.text(url, "https://www.themoviedb.org/"));
                JSONArray sArr = tObj.optJSONArray("seasons");
                if (sArr != null && sArr.length() > 0) {
                    JSONArray outTmdb = new JSONArray();
                    for (int i = 0; i < sArr.length(); i++) {
                        JSONObject row = sArr.optJSONObject(i);
                        if (row == null)
                            continue;
                        int sNum = row.optInt("season_number", -1);
                        if (sNum <= 0)
                            continue;
                        int count = row.optInt("episode_count", 0);
                        String sName = row.optString("name", "Temporada " + sNum);
                        JSONObject sObj = new JSONObject().put("season", sNum).put("name", sName);
                        if (count > 0)
                            sObj.put("count", count);
                        outTmdb.put(sObj);
                    }
                    if (outTmdb.length() > 0)
                        return outTmdb;
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Respaldo TVMaze
        long tvId = entry.tvmazeId;
        if (tvId <= 0) {
            String clean = entry.title.replaceAll("\\s*\\(.*?\\)\\s*", "").trim();
            List<CatalogData.Entry> m = searchTvMazeShows(clean);
            if (!m.isEmpty()) {
                tvId = m.get(0).tvmazeId;
                entry.setTvmazeId(tvId);
            }
        }
        JSONArray out = new JSONArray();
        if (tvId > 0) {
            try {
                JSONArray arr = new JSONArray(HttpSupport.text("https://api.tvmaze.com/shows/" + tvId + "/seasons",
                        "https://www.tvmaze.com/"));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject row = arr.optJSONObject(i);
                    if (row == null)
                        continue;
                    int num = row.optInt("number", i + 1);
                    int count = row.optInt("episodeOrder", 0);
                    JSONObject sObj = new JSONObject().put("season", num).put("name", "Temporada " + num);
                    if (count > 0)
                        sObj.put("count", count);
                    out.put(sObj);
                }
            } catch (Exception ignored) {
            }
        }
        if (out.length() == 0) {
            try {
                out.put(new JSONObject().put("season", 1).put("name", "Temporada 1"));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    // Persistencia local de Favoritos e Historial (se mantiene entre proveedores
    // como en Lunified)
    private static String entryKey(CatalogData.Entry e) {
        return (e.title == null ? "" : e.title.toLowerCase(Locale.ROOT).trim()) + "|" + e.year;
    }

    public static boolean isFavorite(Context ctx, CatalogData.Entry entry) {
        String key = entryKey(entry);
        for (CatalogData.Entry e : getSavedList(ctx, KEY_FAVS)) {
            if (entryKey(e).equals(key))
                return true;
        }
        return false;
    }

    public static boolean isFavoriteTitle(Context ctx, String title) {
        if (ctx == null || title == null || title.trim().isEmpty())
            return false;
        String norm = title.replaceAll("\\s*\\(\\d{4}\\)\\s*$", "").toLowerCase(Locale.ROOT).trim();
        for (CatalogData.Entry e : getSavedList(ctx, KEY_FAVS)) {
            if (e.title == null) continue;
            String et = e.title.replaceAll("\\s*\\(\\d{4}\\)\\s*$", "").toLowerCase(Locale.ROOT).trim();
            if (et.equals(norm))
                return true;
        }
        return false;
    }

    public static boolean toggleFavorite(Context ctx, CatalogData.Entry entry) {
        List<CatalogData.Entry> current = getSavedList(ctx, KEY_FAVS);
        String key = entryKey(entry);
        boolean removed = false;
        List<CatalogData.Entry> updated = new ArrayList<>();
        for (CatalogData.Entry e : current) {
            if (entryKey(e).equals(key))
                removed = true;
            else
                updated.add(e);
        }
        if (!removed)
            updated.add(0, entry);
        saveList(ctx, KEY_FAVS, updated, 80);
        return !removed;
    }

    public static void saveFavorite(Context ctx, CatalogData.Entry entry) {
        if (!isFavorite(ctx, entry)) {
            toggleFavorite(ctx, entry);
        }
    }

    public static List<CatalogData.Entry> getFavorites(Context ctx) {
        return getSavedList(ctx, KEY_FAVS);
    }

    public static void clearFavorites(Context ctx) {
        saveList(ctx, KEY_FAVS, new ArrayList<>(), 0);
    }

    public static boolean removeFavorite(Context ctx, String title) {
        if (title == null)
            return false;
        List<CatalogData.Entry> current = getSavedList(ctx, KEY_FAVS);
        List<CatalogData.Entry> updated = new ArrayList<>();
        boolean found = false;
        for (CatalogData.Entry e : current) {
            if (e.title != null && e.title.equalsIgnoreCase(title.trim())) {
                found = true;
            } else {
                updated.add(e);
            }
        }
        if (found)
            saveList(ctx, KEY_FAVS, updated, 80);
        return found;
    }

    public static boolean isWatchLater(Context ctx, CatalogData.Entry entry) {
        if (entry == null)
            return false;
        String key = entryKey(entry);
        for (CatalogData.Entry e : getSavedList(ctx, KEY_WATCH_LATER)) {
            if (entryKey(e).equals(key))
                return true;
        }
        return false;
    }

    public static boolean toggleWatchLater(Context ctx, CatalogData.Entry entry) {
        if (entry == null)
            return false;
        List<CatalogData.Entry> current = getSavedList(ctx, KEY_WATCH_LATER);
        String key = entryKey(entry);
        boolean removed = false;
        List<CatalogData.Entry> updated = new ArrayList<>();
        for (CatalogData.Entry e : current) {
            if (entryKey(e).equals(key))
                removed = true;
            else
                updated.add(e);
        }
        if (!removed)
            updated.add(0, entry);
        saveList(ctx, KEY_WATCH_LATER, updated, 80);
        return !removed;
    }

    public static void saveWatchLater(Context ctx, CatalogData.Entry entry) {
        if (!isWatchLater(ctx, entry)) {
            toggleWatchLater(ctx, entry);
        }
    }

    public static List<CatalogData.Entry> getWatchLater(Context ctx) {
        return getSavedList(ctx, KEY_WATCH_LATER);
    }

    public static void clearWatchLater(Context ctx) {
        saveList(ctx, KEY_WATCH_LATER, new ArrayList<>(), 0);
    }

    public static boolean removeWatchLater(Context ctx, String title) {
        if (title == null)
            return false;
        List<CatalogData.Entry> current = getSavedList(ctx, KEY_WATCH_LATER);
        List<CatalogData.Entry> updated = new ArrayList<>();
        boolean found = false;
        for (CatalogData.Entry e : current) {
            if (e.title != null && e.title.equalsIgnoreCase(title.trim())) {
                found = true;
            } else {
                updated.add(e);
            }
        }
        if (found)
            saveList(ctx, KEY_WATCH_LATER, updated, 80);
        return found;
    }

    // Personalización de Carruseles de Inicio (Orden y Visibilidad)
    public static List<String> getCarouselOrder(Context ctx, List<String> defaultOrder) {
        List<String> list = new ArrayList<>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_CAROUSEL_ORDER, null);
            if (raw != null) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i);
                    if (id != null && !id.isEmpty() && !list.contains(id))
                        list.add(id);
                }
            }
        } catch (Exception ignored) {
        }
        // Si falta alguno de los predeterminados, agregarlo al final
        for (String id : defaultOrder) {
            if (!list.contains(id))
                list.add(id);
        }
        return list;
    }

    public static void saveCarouselOrder(Context ctx, List<String> order) {
        try {
            JSONArray arr = new JSONArray();
            for (String id : order)
                arr.put(id);
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_CAROUSEL_ORDER, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static java.util.Set<String> getHiddenCarousels(Context ctx) {
        java.util.Set<String> set = new java.util.HashSet<>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_CAROUSEL_HIDDEN, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i);
                if (id != null && !id.isEmpty())
                    set.add(id);
            }
        } catch (Exception ignored) {
        }
        return set;
    }

    public static void saveHiddenCarousels(Context ctx, java.util.Set<String> hidden) {
        try {
            JSONArray arr = new JSONArray();
            for (String id : hidden)
                arr.put(id);
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_CAROUSEL_HIDDEN, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void addHistory(Context ctx, CatalogData.Entry entry) {
        List<CatalogData.Entry> current = getSavedList(ctx, KEY_HIST);
        String key = entryKey(entry);
        List<CatalogData.Entry> updated = new ArrayList<>();
        updated.add(entry);
        for (CatalogData.Entry e : current) {
            if (!entryKey(e).equals(key))
                updated.add(e);
        }
        saveList(ctx, KEY_HIST, updated, 60);
    }

    public static List<CatalogData.Entry> getHistory(Context ctx) {
        return getSavedList(ctx, KEY_HIST);
    }

    public static List<CatalogData.Entry> fetchSimilarTitles(CatalogData.Entry entry) {
        List<CatalogData.Entry> out = new ArrayList<>();
        if (entry == null)
            return out;
        try {
            boolean isMovie = entry.isMovie();
            long tmdbId = entry.tmdb > 0 ? entry.tmdb
                    : (isMovie ? resolveTmdbMovieId(entry) : resolveTmdbTvId(entry));
            if (tmdbId <= 0)
                return out;
            String apiKey = RatingEngine.getTmdbKey();
            String type = isMovie ? "movie" : "tv";
            String[] endpoints = new String[] {
                    "https://api.themoviedb.org/3/" + type + "/" + tmdbId + "/recommendations?api_key=" + apiKey + "&language=es-MX&page=1",
                    "https://api.themoviedb.org/3/" + type + "/" + tmdbId + "/similar?api_key=" + apiKey + "&language=es-MX&page=1"
            };
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String ep : endpoints) {
                if (out.size() >= 14)
                    break;
                try {
                    JSONObject resp = new JSONObject(HttpSupport.text(ep, "https://www.themoviedb.org/"));
                    JSONArray arr = resp.optJSONArray("results");
                    if (arr == null)
                        continue;
                    for (int i = 0; i < arr.length() && out.size() < 14; i++) {
                        JSONObject r = arr.optJSONObject(i);
                        if (r == null)
                            continue;
                        String title = isMovie ? r.optString("title", "") : r.optString("name", "");
                        String orig = isMovie ? r.optString("original_title", "") : r.optString("original_name", "");
                        if (title.isEmpty())
                            title = orig;
                        if (title.isEmpty())
                            continue;
                        String key = normalizeForSearch(title);
                        if (!seen.add(key))
                            continue;
                        String dateStr = isMovie ? r.optString("release_date", "") : r.optString("first_air_date", "");
                        int year = 0;
                        if (dateStr.length() >= 4) {
                            try {
                                year = Integer.parseInt(dateStr.substring(0, 4));
                            } catch (Exception ignored) {
                            }
                        }
                        String posterPath = r.optString("poster_path", "");
                        String backdropPath = r.optString("backdrop_path", "");
                        String poster = (!posterPath.isEmpty() && !"null".equals(posterPath))
                                ? ("https://image.tmdb.org/t/p/w342" + posterPath)
                                : "";
                        String backdrop = (!backdropPath.isEmpty() && !"null".equals(backdropPath))
                                ? ("https://image.tmdb.org/t/p/w780" + backdropPath)
                                : poster;
                        JSONObject item = new JSONObject();
                        item.put("tmdb_id", r.optLong("id", 0));
                        item.put("catalog_item_id", r.optLong("id", 0));
                        item.put("title", title);
                        item.put("original_title", orig);
                        item.put("kind", isMovie ? "movie" : "serie");
                        item.put("year", year);
                        item.put("vote_average", r.optDouble("vote_average", 0.0));
                        item.put("poster_path", poster);
                        item.put("backdrop_path", backdrop);
                        item.put("overview", r.optString("overview", "").trim());
                        item.put("provider_name", "CineHax");
                        out.add(new CatalogData.Entry(item, "CineHax"));
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static List<CatalogData.Entry> getSavedList(Context ctx, String prefKey) {
        List<CatalogData.Entry> out = new ArrayList<>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(prefKey, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null)
                    out.add(new CatalogData.Entry(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void saveList(Context ctx, String prefKey, List<CatalogData.Entry> list, int max) {
        try {
            JSONArray arr = new JSONArray();
            for (int i = 0; i < Math.min(list.size(), max); i++) {
                arr.put(list.get(i).toJson());
            }
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            sp.edit().putString(prefKey, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
