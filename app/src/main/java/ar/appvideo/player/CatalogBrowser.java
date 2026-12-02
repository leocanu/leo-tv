package ar.appvideo.player;

import android.app.Activity;
import android.content.Context;
import java.io.File;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.util.Stack;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Navegador de catálogo y ficha enriquecida estilo Zapp TV:
 * - Cabecera con portada grande, título original/alternativo, calificación,
 * año, duración, sinopsis y Favoritos.
 * - Carrusel de Actores / Reparto con fotos y personajes -> clic abre Ficha
 * Individual del Actor (PersonActivity) con filmografía.
 * - Selector de Temporadas, rangos de capítulos (1-25, 26-50...) y Episodios
 * con miniatura 16:9, duración, fecha y sinopsis.
 */
public final class CatalogBrowser {
    public interface Host {
        boolean active();

        void play(CatalogData.Entry entry, int season, int episode, String title);

        default void download(CatalogData.Entry entry, int season, int episode, String title) {
        }

        default void playWithProvider(CatalogData.Entry entry, int season, int episode, String title,
                String providerName) {
        }

        default void playExternal(CatalogData.Entry entry, int season, int episode, String title) {
        }
    }

    private int dp(int dps) {
        return Math.round(dps * activity.getResources().getDisplayMetrics().density);
    }

    public static final class State {
        String kind = "movie", query = "";
        int page = 1, season = 0;
        CatalogData.Entry selected;
        ZappCatalogEngine.ActorItem selectedActor;
        String lastClickedTitle = "";
        CatalogData.CatalogPage cachedPage = null;
        String cachedPageKey = "";
        final Stack<Runnable> backStack = new Stack<>();
    }

    private static final ExecutorService NETWORK = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "catalog-net");
        t.setDaemon(true);
        return t;
    });
    private static final ExecutorService IMAGES = Executors.newFixedThreadPool(5, r -> {
        Thread t = new Thread(r, "poster-img");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final java.util.Set<String> IN_FLIGHT_PRELOADS = java.util.Collections
            .synchronizedSet(new java.util.HashSet<>());
    private static final int MAX_CACHE_BYTES = (int) Math.min(20L * 1024L * 1024L,
            Math.max(8L * 1024L * 1024L, Runtime.getRuntime().maxMemory() / 8L));
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getAllocationByteCount();
        }
    };

    public static void trimMemory() {
        try {
            CACHE.trimToSize(MAX_CACHE_BYTES / 3);
        } catch (Throwable ignored) {
        }
    }

    public static void clearMemoryCache() {
        try {
            CACHE.evictAll();
        } catch (Throwable ignored) {
        }
    }

    public static void preloadPosters(final Context ctx, final List<String> urls) {
        if (ctx == null || urls == null || urls.isEmpty())
            return;
        final Context appCtx = ctx.getApplicationContext();
        int submitted = 0;
        for (final String rawUrl : urls) {
            if (submitted >= 24)
                break;
            if (rawUrl == null || rawUrl.isEmpty() || CACHE.get(rawUrl) != null)
                continue;
            if (!IN_FLIGHT_PRELOADS.add(rawUrl))
                continue;
            submitted++;
            IMAGES.submit(() -> {
                try {
                    fetchAndCachePosterBitmap(appCtx, rawUrl);
                } catch (Throwable ignored) {
                } finally {
                    IN_FLIGHT_PRELOADS.remove(rawUrl);
                }
            });
        }
    }

    public static File getPosterDiskCacheDir(Context ctx) {
        if (ctx == null)
            return null;
        File dir = new File(ctx.getCacheDir(), "posters");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static String getCacheKey(String url) {
        if (url == null)
            return "unknown";
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] b = md.digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(Math.abs(url.hashCode()));
        }
    }

    private final Activity activity;
    private final Host host;
    private final VideoProvider provider;
    private final State state;
    private final LinearLayout results;
    private final TextView message;
    private final EditText search;
    private final LinearLayout searchBarContainer;
    private final LinearLayout filterBarContainer;
    private boolean disposed;
    private int generation;
    private Future<?> pending;
    private final int violet = Color.rgb(129, 107, 245);
    private final int panel = Color.rgb(27, 33, 52);
    private final int cardDark = Color.rgb(22, 27, 40);

    public CatalogBrowser(Activity owner, LinearLayout body, State saved, VideoProvider source, Host events) {
        activity = owner;
        host = events;
        state = saved;
        provider = source;

        searchBarContainer = row();
        search = new EditText(owner);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.LTGRAY);
        search.setTextSize(17);
        search.setSingleLine(true);
        search.setHint("Buscar en " + provider.name());
        search.setText(state.query);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBarContainer.addView(search, new LinearLayout.LayoutParams(0, 74, 1));
        button(searchBarContainer, "Buscar", this::submitSearch, 170);
        body.addView(searchBarContainer);

        search.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                submitSearch();
                return true;
            }
            return false;
        });

        android.widget.HorizontalScrollView filterScroll = new android.widget.HorizontalScrollView(activity);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterBarContainer = row();
        filterBarContainer.setPadding(0, 4, 16, 8);
        filterScroll.addView(filterBarContainer);
        body.addView(filterScroll, new LinearLayout.LayoutParams(-1, -2));

        String pName = provider.name();
        if ("CineHax".equals(pName)) {
            button(filterBarContainer, "⭐ Estrenos Películas", () -> category("movie"), -2);
            button(filterBarContainer, "📺 Series", () -> category("serie"), -2);
            button(filterBarContainer, "🇹🇷 Novelas Turcas", () -> category("country:tr"), -2);
            button(filterBarContainer, "🇰🇷 K-Dramas (Corea)", () -> category("country:kr"), -2);
            button(filterBarContainer, "🇯🇵 Japón y Anime", () -> category("country:jp"), -2);
            button(filterBarContainer, "💥 Acción", () -> category("genre:accion"), -2);
            button(filterBarContainer, "👻 Terror", () -> category("genre:terror"), -2);
            button(filterBarContainer, "😂 Comedia", () -> category("genre:comedia"), -2);
            button(filterBarContainer, "🚀 Ciencia Ficción", () -> category("genre:ciencia-ficcion"), -2);
            button(filterBarContainer, "❤️ Romance", () -> category("genre:romance"), -2);
            button(filterBarContainer, "🕵️ Crimen / Suspenso", () -> category("genre:crimen"), -2);
            button(filterBarContainer, "👶 Animación", () -> category("genre:animacion"), -2);
            button(filterBarContainer, "📜 Documentales", () -> category("genre:documental"), -2);
        } else if ("DoramasFlix".equals(pName)) {
            button(filterBarContainer, "🌸 Doramas y K-Dramas", () -> category("serie"), -2);
            button(filterBarContainer, "🇹🇷 Novelas Turcas", () -> category("turcas"), -2);
            button(filterBarContainer, "🎬 Películas Asiáticas", () -> category("movie"), -2);
        } else if (pName.contains("Anime")) {
            button(filterBarContainer, "🔥 Anime en Emisión", () -> category("movie"), -2);
            button(filterBarContainer, "🎙️ Doblaje Latino", () -> category("serie"), -2);
            button(filterBarContainer, "🎬 Películas de Anime", () -> category("movie"), -2);
        } else if ("SeriesMetro".equals(pName) || "Seriesflix".equals(pName)) {
            button(filterBarContainer, "📺 Series Nuevas", () -> category("serie"), -2);
            button(filterBarContainer, "🇹🇷 Novelas Turcas", () -> category("turcas"), -2);
            button(filterBarContainer, "🎬 Películas", () -> category("movie"), -2);
        } else {
            button(filterBarContainer, provider.primaryCategoryLabel(), () -> category("movie"), -2);
            if (provider.supportsSeries())
                button(filterBarContainer, "Series", () -> category("serie"), -2);
            if (provider.supportsNovels())
                button(filterBarContainer, "Novelas Turcas", () -> category("novel"), -2);
            button(filterBarContainer, "💥 Acción", () -> category("genre:accion"), -2);
            button(filterBarContainer, "👻 Terror", () -> category("genre:terror"), -2);
            button(filterBarContainer, "😂 Comedia", () -> category("genre:comedia"), -2);
        }

        message = label("", 16);
        body.addView(message);

        results = new LinearLayout(owner);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(results);

        if (state.selectedActor != null) {
            showActorSheet(state.selectedActor, null);
        } else if (state.selected != null) {
            detail(state.selected);
        } else {
            catalog();
        }
    }

    private void setHeaderControlsVisible(boolean visible) {
        int vis = visible ? View.VISIBLE : View.GONE;
        if (searchBarContainer != null)
            searchBarContainer.setVisibility(vis);
        if (filterBarContainer != null)
            filterBarContainer.setVisibility(vis);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private TextView label(String value, int size) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(Color.LTGRAY);
        text.setPadding(4, 8, 4, 8);
        return text;
    }

    private GradientDrawable background(boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(selected ? violet : panel);
        d.setCornerRadius(14);
        d.setStroke(2, selected ? Color.WHITE : Color.rgb(70, 80, 113));
        return d;
    }

    private GradientDrawable pillBg(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (stroke != 0)
            d.setStroke(2, stroke);
        return d;
    }

    private Button button(LinearLayout parent, String text, Runnable action, int width) {
        Button b = new Button(activity);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setSingleLine(true);
        b.setAllCaps(false);
        b.setFocusable(true);
        b.setPadding(32, 10, 32, 10);
        b.setBackground(background(false));
        int minH = Math.round(48 * activity.getResources().getDisplayMetrics().density);
        b.setMinHeight(minH);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width > 0 ? width : -2, -2);
        lp.setMargins(0, 6, 12, 6);
        parent.addView(b, lp);
        b.setOnClickListener(v -> action.run());
        b.setOnFocusChangeListener((v, focused) -> b.setBackground(background(focused)));
        return b;
    }

    private void submitSearch() {
        String query = search.getText().toString().trim();
        if (query.length() > 120) {
            message.setText("La búsqueda es demasiado larga.");
            return;
        }
        ((android.view.inputmethod.InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(search.getWindowToken(), 0);
        state.query = query;
        state.page = 1;
        state.selected = null;
        state.selectedActor = null;
        state.season = 0;
        state.backStack.clear();
        catalog();
    }

    private void category(String kind) {
        state.kind = kind;
        state.query = "";
        state.page = 1;
        state.selected = null;
        state.selectedActor = null;
        state.season = 0;
        state.backStack.clear();
        search.setText("");
        catalog();
    }

    private boolean current(int token) {
        return !disposed && host.active() && generation == token;
    }

    private interface Work {
        Object run() throws Exception;
    }

    private interface Render {
        void run(Object result) throws Exception;
    }

    private void load(String loading, Work work, Render render) {
        final int token = ++generation;
        if (pending != null)
            pending.cancel(true);
        results.removeAllViews();
        message.setText(loading);
        pending = NETWORK.submit(() -> {
            try {
                Object data = work.run();
                activity.runOnUiThread(() -> {
                    if (!current(token))
                        return;
                    try {
                        render.run(data);
                    } catch (Exception error) {
                        message.setText("No se pudo mostrar el resultado.");
                    }
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (current(token))
                        message.setText("No se pudo cargar. Reintentá con Buscar o cambiá de categoría.");
                });
            }
        });
    }

    private void catalog() {
        setHeaderControlsVisible(true);
        state.selected = null;
        state.selectedActor = null;
        final String kind = state.kind, query = state.query;
        final int page = state.page;
        final String cacheKey = provider.name() + "|" + kind + "|" + query + "|" + page;

        Render renderCatalog = data -> {
            CatalogData.CatalogPage response = (CatalogData.CatalogPage) data;
            state.cachedPage = response;
            state.cachedPageKey = cacheKey;
            message.setText((query.isEmpty() ? "Catálogo" : "Resultados de \"" + query + "\"")
                    + " · Página " + response.page + " · "
                    + (response.totalKnown ? response.total + " títulos informados por la fuente"
                            : response.entries.size() + " títulos en esta página"));
            if (response.entries.isEmpty()) {
                results.addView(label("No se encontraron títulos.", 18));
                return;
            }
            int columns = activity.getResources().getDisplayMetrics().widthPixels >= 1100 ? 5 : 3;
            int availWidth = Math.max(700, activity.getResources().getDisplayMetrics().widthPixels - 210);
            int size = (availWidth - (columns - 1) * 18) / columns;
            GridLayout grid = new GridLayout(activity);
            grid.setColumnCount(columns);
            results.addView(grid);
            View focusRestoreView = null;
            for (CatalogData.Entry entry : response.entries) {
                View cardView = card(grid, entry, size);
                if (state.lastClickedTitle != null && !state.lastClickedTitle.isEmpty()
                        && state.lastClickedTitle.equalsIgnoreCase(entry.title)) {
                    focusRestoreView = cardView;
                }
            }
            LinearLayout pages = row();
            if (page > 1)
                button(pages, "Página anterior", () -> {
                    state.page = page - 1;
                    state.lastClickedTitle = "";
                    catalog();
                }, 280);
            if (response.next)
                button(pages, "Cargar más · Página " + (page + 1), () -> {
                    state.page = page + 1;
                    state.lastClickedTitle = "";
                    catalog();
                }, 360);
            results.addView(pages);
            if (focusRestoreView != null) {
                final View targetFocus = focusRestoreView;
                targetFocus.post(targetFocus::requestFocus);
            }
        };

        if (state.cachedPage != null && cacheKey.equals(state.cachedPageKey)) {
            ++generation;
            if (pending != null)
                pending.cancel(true);
            results.removeAllViews();
            try {
                renderCatalog.run(state.cachedPage);
                return;
            } catch (Exception ignored) {
            }
        }

        load("Cargando catálogo de " + provider.name() + "...", () -> provider.catalog(kind, query, page),
                renderCatalog);
    }

    private View card(GridLayout grid, CatalogData.Entry entry, int width) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(6, 6, 6, 8);
        card.setFocusable(true);
        card.setClickable(true);
        GradientDrawable normalBg = new GradientDrawable();
        normalBg.setColor(Color.TRANSPARENT);
        normalBg.setCornerRadius(14);
        card.setBackground(normalBg);
        int posterHeight = (int) (width * 1.40f);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = width;
        lp.height = posterHeight + 84;
        lp.setMargins(0, 0, 16, 20);
        grid.addView(card, lp);

        FrameLayout posterWrap = new FrameLayout(activity);
        GradientDrawable imgBg = new GradientDrawable();
        imgBg.setColor(panel);
        imgBg.setCornerRadius(14);
        posterWrap.setBackground(imgBg);
        posterWrap.setClipToOutline(true);

        TextView fallback = new TextView(activity);
        fallback.setText(entry.title);
        fallback.setTextSize(13);
        fallback.setTextColor(Color.rgb(180, 192, 215));
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(10, 10, 10, 10);
        posterWrap.addView(fallback, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        ImageView image = new ImageView(activity);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        posterWrap.addView(image, new FrameLayout.LayoutParams(-1, -1));
        card.addView(posterWrap, new LinearLayout.LayoutParams(-1, posterHeight));
        loadPoster(activity, image, entry.poster);

        TextView meta = new TextView(activity);
        meta.setTextSize(11);
        meta.setTypeface(null, Typeface.BOLD);
        meta.setPadding(4, 6, 4, 2);

        RatingEngine.RatingInfo rInfo = RatingEngine.getRating(entry, activity);
        final int year = entry.year > 1900 ? entry.year : rInfo.year;
        final String yearStr = year > 1900 ? "  ·  " + year : "";
        final String kindSuffix = entry.isMovie() ? "" : "  ·  SERIE";
        if (rInfo.hasScore()) {
            meta.setText(String.format(java.util.Locale.US, "⭐ %.1f %s%s%s", rInfo.score, rInfo.source, yearStr,
                    kindSuffix));
            meta.setTextColor(Color.rgb(245, 197, 66));
        } else {
            meta.setText(year > 1900 ? "Sin calificación  ·  " + year + kindSuffix : "Sin calificación" + kindSuffix);
            meta.setTextColor(Color.rgb(175, 185, 200));
            RatingEngine.resolveRatingAsync(entry.title, entry.year, !entry.isMovie(), entry, activity, r -> {
                if (r != null) {
                    int ry = year > 1900 ? year : r.year;
                    String yPart = ry > 1900 ? "  ·  " + ry : "";
                    if (r.hasScore()) {
                        meta.setText(String.format(java.util.Locale.US, "⭐ %.1f %s%s%s", r.score, r.source, yPart,
                                kindSuffix));
                        meta.setTextColor(Color.rgb(245, 197, 66));
                    } else if (ry > 1900) {
                        meta.setText("Sin calificación  ·  " + ry + kindSuffix);
                    }
                }
            });
        }
        card.addView(meta);

        TextView title = new TextView(activity);
        title.setText(entry.title);
        title.setTextSize(13);
        title.setTextColor(Color.WHITE);
        title.setTypeface(null, Typeface.BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(4, 0, 4, 4);
        card.addView(title, new LinearLayout.LayoutParams(-1, -2));

        card.setOnClickListener(v -> {
            state.lastClickedTitle = entry.title != null ? entry.title : "";
            state.backStack.push(this::catalog);
            detail(entry);
        });
        card.setOnFocusChangeListener((v, focused) -> {
            GradientDrawable focusBg = new GradientDrawable();
            focusBg.setColor(focused ? Color.rgb(24, 30, 44) : Color.TRANSPARENT);
            focusBg.setCornerRadius(14);
            if (focused)
                focusBg.setStroke(3, Color.WHITE);
            card.setBackground(focusBg);
            card.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f).setDuration(130).start();
        });
        return card;
    }

    private static Bitmap fetchAndCachePosterBitmap(Context ctx, String address) {
        if (address == null || address.isEmpty())
            return null;
        Bitmap cached = CACHE.get(address);
        if (cached != null && !cached.isRecycled())
            return cached;

        File diskCacheDir = getPosterDiskCacheDir(ctx);
        String cacheKey = getCacheKey(address);
        File diskFile = diskCacheDir != null ? new File(diskCacheDir, cacheKey + ".bin") : null;

        // 1. Verificar si ya existe en almacenamiento local (Carga instantánea < 15ms)
        if (diskFile != null && diskFile.exists() && diskFile.length() > 500) {
            try {
                BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
                boundsOpts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(diskFile.getAbsolutePath(), boundsOpts);

                int targetW = 260;
                int targetH = 390;
                int inSampleSize = 1;
                if (boundsOpts.outHeight > targetH || boundsOpts.outWidth > targetW) {
                    int halfH = boundsOpts.outHeight / 2;
                    int halfW = boundsOpts.outWidth / 2;
                    while ((halfH / inSampleSize) >= targetH && (halfW / inSampleSize) >= targetW) {
                        inSampleSize *= 2;
                    }
                }

                BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
                decodeOpts.inSampleSize = Math.max(1, inSampleSize);
                decodeOpts.inPreferredConfig = Bitmap.Config.RGB_565;
                decodeOpts.inDither = true;

                Bitmap diskBitmap = BitmapFactory.decodeFile(diskFile.getAbsolutePath(), decodeOpts);
                if (diskBitmap != null) {
                    CACHE.put(address, diskBitmap);
                    return diskBitmap;
                }
            } catch (OutOfMemoryError oom) {
                trimMemory();
            } catch (Throwable ignored) {
            }
        }

        // 2. Si no está en disco, descargar vía HTTP y almacenar localmente
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            String currentUrl = address;
            int redirects = 0;
            while (redirects < 4) {
                conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                conn.setRequestProperty("User-Agent", HttpSupport.USER_AGENT);
                conn.setRequestProperty("Accept",
                        "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8");
                conn.setRequestProperty("Referer", currentUrl);
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(9000);
                conn.setInstanceFollowRedirects(true);
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    if (loc != null && !loc.isEmpty()) {
                        if (!loc.startsWith("http")) {
                            loc = new URL(new URL(currentUrl), loc).toString();
                        }
                        currentUrl = loc;
                        conn.disconnect();
                        redirects++;
                        continue;
                    }
                }
                if (code != 200)
                    return null;
                break;
            }
            in = conn.getInputStream();
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] temp = new byte[8192];
            int read;
            while ((read = in.read(temp, 0, temp.length)) != -1) {
                buffer.write(temp, 0, read);
                if (buffer.size() > 3 * 1024 * 1024)
                    break;
            }
            byte[] data = buffer.toByteArray();
            if (data.length == 0)
                return null;

            if (diskFile != null) {
                try {
                    File tmpFile = new File(diskCacheDir, cacheKey + ".tmp");
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(tmpFile);
                    fos.write(data);
                    fos.flush();
                    fos.close();
                    tmpFile.renameTo(diskFile);
                } catch (Throwable ignored) {
                }
            }

            BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
            boundsOpts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, boundsOpts);

            int targetW = 260;
            int targetH = 390;
            int inSampleSize = 1;
            if (boundsOpts.outHeight > targetH || boundsOpts.outWidth > targetW) {
                int halfH = boundsOpts.outHeight / 2;
                int halfW = boundsOpts.outWidth / 2;
                while ((halfH / inSampleSize) >= targetH && (halfW / inSampleSize) >= targetW) {
                    inSampleSize *= 2;
                }
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = Math.max(1, inSampleSize);
            decodeOpts.inPreferredConfig = Bitmap.Config.RGB_565;
            decodeOpts.inDither = true;

            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, decodeOpts);
            if (bitmap == null)
                return null;
            CACHE.put(address, bitmap);
            return bitmap;
        } catch (OutOfMemoryError oom) {
            clearMemoryCache();
            return null;
        } catch (Exception ignored) {
            return null;
        } finally {
            try {
                if (in != null)
                    in.close();
            } catch (Exception ignored) {
            }
            if (conn != null)
                conn.disconnect();
        }
    }

    public static void loadPoster(Activity act, ImageView target, String address) {
        if (address == null || address.isEmpty()) {
            target.setImageDrawable(null);
            return;
        }
        Bitmap cached = CACHE.get(address);
        if (cached != null && !cached.isRecycled()) {
            target.setTag(address);
            target.setImageBitmap(cached);
            return;
        }
        target.setImageDrawable(null);
        target.setTag(address);
        final Context appCtx = act.getApplicationContext();
        IMAGES.submit(() -> {
            if (!address.equals(target.getTag()) || act.isDestroyed() || act.isFinishing())
                return;
            Bitmap bitmap = fetchAndCachePosterBitmap(appCtx, address);
            if (bitmap == null)
                return;
            act.runOnUiThread(() -> {
                if (!act.isDestroyed() && !act.isFinishing() && address.equals(target.getTag())) {
                    target.setImageBitmap(bitmap);
                }
            });
        });
    }

    /**
     * Ficha enriquecida estilo Zapp TV (DetailInfoTemplate +
     * RowPersonLiteInfoTemplate + EpisodeSelectTemplate).
     */
    public void detail(CatalogData.Entry entry) {
        setHeaderControlsVisible(false);
        state.selected = entry;
        state.selectedActor = null;
        state.season = 0;
        final int token = ++generation;
        if (pending != null)
            pending.cancel(true);
        results.removeAllViews();
        message.setText("");

        // Guardar en historial de vistos recientemente (como en Lunified/Zapp TV)
        ZappCatalogEngine.addHistory(activity, entry);

        // Barra superior de retorno
        LinearLayout topNav = row();
        topNav.setGravity(Gravity.CENTER_VERTICAL);
        Button backBtn = button(topNav, "←  Volver", () -> {
            if (!state.backStack.isEmpty())
                state.backStack.pop().run();
            else {
                state.selected = null;
                catalog();
            }
        }, 190);
        TextView provBadge = new TextView(activity);
        String pName = (entry.providerName != null && !entry.providerName.isEmpty()) ? entry.providerName
                : provider.name();
        provBadge.setText("FUENTE: " + pName.toUpperCase());
        provBadge.setTextSize(12);
        provBadge.setTextColor(Color.rgb(160, 178, 210));
        provBadge.setTypeface(null, Typeface.BOLD);
        provBadge.setPadding(16, 6, 16, 6);
        topNav.addView(provBadge);
        results.addView(topNav);

        // Contenedor principal estilo Vyse TV: Banner panorámico con fondo difuminado +
        // degradé
        FrameLayout heroWrapper = new FrameLayout(activity);
        heroWrapper.setBackground(pillBg(Color.rgb(18, 22, 34), Color.rgb(44, 54, 78), 20));
        heroWrapper.setClipToOutline(true);
        LinearLayout.LayoutParams hwLp = new LinearLayout.LayoutParams(-1, -2);
        hwLp.setMargins(0, 6, 16, 18);
        results.addView(heroWrapper, hwLp);

        // Fondo panorámico (Backdrop)
        ImageView heroBackdrop = new ImageView(activity);
        heroBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroBackdrop.setAlpha(0.25f);
        heroWrapper.addView(heroBackdrop, new FrameLayout.LayoutParams(-1, -1));

        // Gradiente oscuro sobre el backdrop para legibilidad impecable
        View heroGradient = new View(activity);
        android.graphics.drawable.GradientDrawable heroGradDrawable = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { Color.argb(245, 12, 16, 26), Color.argb(220, 15, 20, 32), Color.argb(160, 15, 20, 32) });
        heroGradient.setBackground(heroGradDrawable);
        heroWrapper.addView(heroGradient, new FrameLayout.LayoutParams(-1, -1));

        String backdropUrl = (entry.backdrop != null && !entry.backdrop.isEmpty()) ? entry.backdrop : entry.poster;
        if (backdropUrl != null && !backdropUrl.isEmpty()) {
            loadPoster(activity, heroBackdrop, backdropUrl);
        }

        // Contenedor 2 columnas (Póster a la izquierda + Metadatos y Acciones a la
        // derecha)
        LinearLayout heroCard = new LinearLayout(activity);
        heroCard.setOrientation(LinearLayout.HORIZONTAL);
        heroCard.setPadding(22, 20, 22, 22);
        heroWrapper.addView(heroCard, new FrameLayout.LayoutParams(-1, -2));

        // Póster grande con bordes redondeados (estilo Zapp TV)
        FrameLayout posterFrame = new FrameLayout(activity);
        posterFrame.setBackground(pillBg(Color.rgb(32, 38, 56), Color.rgb(82, 94, 130), 16));
        posterFrame.setClipToOutline(true);
        TextView posterFallback = new TextView(activity);
        posterFallback.setText(entry.title);
        posterFallback.setTextColor(Color.LTGRAY);
        posterFallback.setGravity(Gravity.CENTER);
        posterFallback.setPadding(12, 12, 12, 12);
        posterFrame.addView(posterFallback, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        ImageView posterImg = new ImageView(activity);
        posterImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        posterFrame.addView(posterImg, new FrameLayout.LayoutParams(-1, -1));
        loadPoster(activity, posterImg, entry.poster);
        boolean isPortraitDetail = activity.getResources()
                .getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
        int posterW = isPortraitDetail ? dp(115) : dp(180);
        int posterH = isPortraitDetail ? dp(165) : dp(260);
        heroCard.addView(posterFrame, new LinearLayout.LayoutParams(posterW, posterH));

        // Columna derecha: Título, Título original/AKA, Badges, Sinopsis, Botones de
        // acción
        LinearLayout infoCol = new LinearLayout(activity);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setPadding(isPortraitDetail ? dp(12) : 26, 2, 8, 2);
        heroCard.addView(infoCol, new LinearLayout.LayoutParams(0, -2, 1));

        TextView titleView = new TextView(activity);
        titleView.setText(entry.title);
        titleView.setTextSize(26);
        titleView.setTextColor(Color.WHITE);
        titleView.setTypeface(null, Typeface.BOLD);
        infoCol.addView(titleView);

        if (entry.originalTitle != null && !entry.originalTitle.isEmpty()
                && !entry.originalTitle.equalsIgnoreCase(entry.title)) {
            TextView origView = new TextView(activity);
            origView.setText("Título original / AKA: " + entry.originalTitle);
            origView.setTextSize(14);
            origView.setTextColor(Color.rgb(175, 190, 220));
            origView.setPadding(0, 4, 0, 4);
            infoCol.addView(origView);
        }

        // Fila de insignias (Rating, Año, Duración, Tipo, Idioma)
        LinearLayout badgesRow = row();
        badgesRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-1, -2);
        brLp.setMargins(0, 10, 0, 12);
        infoCol.addView(badgesRow, brLp);

        RatingEngine.RatingInfo detailRating = RatingEngine.getRating(entry, activity);
        String ratingTxt = detailRating.hasScore()
                ? detailRating.formattedDetail()
                : "Sin calificación";
        TextView ratingBadge = addBadge(badgesRow, ratingTxt, Color.rgb(55, 44, 14), Color.rgb(250, 200, 50));
        if (!detailRating.hasScore()) {
            ratingBadge.setTextColor(Color.rgb(180, 190, 205));
            ratingBadge.setBackground(pillBg(Color.rgb(38, 44, 58), 0, 8));
        }
        if (entry.year > 0)
            addBadge(badgesRow, String.valueOf(entry.year), Color.rgb(34, 42, 62), Color.WHITE);
        addBadge(badgesRow, entry.isMovie() ? "PELÍCULA" : "SERIE TV", Color.rgb(36, 52, 84), Color.rgb(150, 205, 255));
        if (entry.runtime > 0)
            addBadge(badgesRow, entry.runtime + " min", Color.rgb(34, 42, 62), Color.LTGRAY);
        addBadge(badgesRow, "ESPAÑOL / LATINO", Color.rgb(20, 68, 48), Color.rgb(110, 240, 165));
        String provBadgeText = (entry.providerName != null && !entry.providerName.isEmpty()) ? entry.providerName
                : "CineHax HD";
        addBadge(badgesRow, "🌐 " + provBadgeText, Color.rgb(45, 36, 68), Color.rgb(215, 175, 255));

        final TextView synopsisView = new TextView(activity);
        String initialOverview = (entry.overview != null && entry.overview.trim().length() >= 15)
                ? entry.overview
                : (detailRating.overview != null && detailRating.overview.trim().length() >= 15)
                        ? detailRating.overview
                        : "Cargando sinopsis y detalles verificados en español...";
        synopsisView.setText(initialOverview);
        synopsisView.setTextSize(15);
        synopsisView.setTextColor(Color.rgb(220, 228, 240));
        synopsisView.setLineSpacing(4f, 1.08f);
        synopsisView.setMaxLines(10);
        synopsisView.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(synopsisView, new LinearLayout.LayoutParams(-1, -2));

        TextView tipView = new TextView(activity);
        tipView.setText(
                "💡 Si el video se ve pixelado o anda lento, tocá '🌐 Elegir servidor' para probar otras fuentes o '📺 Reproductor externo' para abrir con VLC / JustPlayer.");
        tipView.setTextSize(12);
        tipView.setTextColor(Color.rgb(160, 180, 215));
        tipView.setPadding(0, 8, 0, 4);
        infoCol.addView(tipView);

        boolean needsScore = !detailRating.hasScore();
        boolean needsOverview = (entry.overview == null || entry.overview.trim().length() < 15)
                && (detailRating.overview == null || detailRating.overview.trim().length() < 15);
        if (needsScore || needsOverview) {
            RatingEngine.resolveRatingAsync(entry.title, entry.year, !entry.isMovie(), entry, activity, r -> {
                if (r != null) {
                    if (r.hasScore()) {
                        ratingBadge.setText(r.formattedDetail());
                        ratingBadge.setTextColor(Color.rgb(250, 200, 50));
                        ratingBadge.setBackground(pillBg(Color.rgb(55, 44, 14), 0, 8));
                    }
                    if (r.overview != null && r.overview.trim().length() >= 15) {
                        entry.setOverview(r.overview);
                        synopsisView.setText(r.overview);
                    } else if (entry.overview == null || entry.overview.trim().isEmpty()) {
                        synopsisView.setText(
                                "Ficha disponible en el catálogo de Leo TV. Seleccioná Reproducir o elegí un capítulo para iniciar la reproducción.");
                    }
                }
            });
        }

        // Botones de acción principales (Reproducir + Descargar + Favoritos) con scroll
        // horizontal para celulares y TV
        android.widget.HorizontalScrollView actionsScroll = new android.widget.HorizontalScrollView(activity);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actionsRow = row();
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        actionsScroll.addView(actionsRow);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.setMargins(0, 16, 0, 0);
        infoCol.addView(actionsScroll, actLp);

        if (entry.directPlayback()) {
            Button playBtn = button(actionsRow, "▶   Reproducir ahora", () -> host.play(entry, 0, 0, entry.title), -2);
            playBtn.requestFocus();
            button(actionsRow, "🌐  Elegir servidor", () -> showSourceSelectionDialog(entry, 0, 0), -2);
            button(actionsRow, "📺  Reproductor externo", () -> host.playExternal(entry, 0, 0, entry.title), -2);
            button(actionsRow, "⬇   Descargar película", () -> host.download(entry, 0, 0, entry.title), -2);
        } else {
            Button playFirstBtn = button(actionsRow, "▶   Reproducir T1 · Cap. 1",
                    () -> host.play(entry, 1, 1, entry.title + " · T1 E1"), -2);
            playFirstBtn.requestFocus();
            button(actionsRow, "🌐  Elegir servidor", () -> showSourceSelectionDialog(entry, 1, 1), -2);
            button(actionsRow, "📺  Reproductor externo",
                    () -> host.playExternal(entry, 1, 1, entry.title + " · T1 E1"), -2);
            button(actionsRow, "⬇   Descargar T1 · Cap. 1", () -> host.download(entry, 1, 1, entry.title + " · T1 E1"),
                    -2);
        }

        boolean favInitial = ZappCatalogEngine.isFavorite(activity, entry);
        final Button favBtn = new Button(activity);
        updateFavButtonStyle(favBtn, favInitial);
        LinearLayout.LayoutParams favLp = new LinearLayout.LayoutParams(230, 76);
        favLp.setMargins(4, 6, 10, 6);
        actionsRow.addView(favBtn, favLp);
        favBtn.setOnClickListener(v -> {
            boolean nowFav = ZappCatalogEngine.toggleFavorite(activity, entry);
            updateFavButtonStyle(favBtn, nowFav);
            Toast.makeText(activity, nowFav ? "Agregado a Favoritos ❤️" : "Quitado de Favoritos", Toast.LENGTH_SHORT)
                    .show();
        });
        favBtn.setOnFocusChangeListener(
                (v, focused) -> updateFavButtonStyle(favBtn, ZappCatalogEngine.isFavorite(activity, entry), focused));

        boolean wlInitial = ZappCatalogEngine.isWatchLater(activity, entry);
        final Button wlBtn = new Button(activity);
        updateWatchLaterButtonStyle(wlBtn, wlInitial);
        LinearLayout.LayoutParams wlLp = new LinearLayout.LayoutParams(230, 76);
        wlLp.setMargins(4, 6, 12, 6);
        actionsRow.addView(wlBtn, wlLp);
        wlBtn.setOnClickListener(v -> {
            boolean nowWl = ZappCatalogEngine.toggleWatchLater(activity, entry);
            updateWatchLaterButtonStyle(wlBtn, nowWl);
            Toast.makeText(activity, nowWl ? "Guardado en Ver más tarde 🔖" : "Quitado de Ver más tarde",
                    Toast.LENGTH_SHORT).show();
        });
        wlBtn.setOnFocusChangeListener((v, focused) -> updateWatchLaterButtonStyle(wlBtn,
                ZappCatalogEngine.isWatchLater(activity, entry), focused));

        Button trailerBtn = button(actionsRow, "🎬  Ver Tráiler (YouTube+)", () -> {
            Toast.makeText(activity, "Buscando tráiler oficial en YouTube+...", Toast.LENGTH_SHORT).show();
            String tQuery = entry.title + " " + (entry.year > 0 ? entry.year : "") + " trailer oficial espanol latino";
            YouTubeEngine.searchAsync(tQuery, ytResults -> {
                if (ytResults != null && !ytResults.isEmpty()) {
                    CatalogData.Entry yt = ytResults.get(0);
                    YouTubePlayerActivity.start(activity, yt.pageUrl, entry.title + " (Tráiler Oficial)",
                            yt.originalTitle);
                } else {
                    Toast.makeText(activity, "No se encontró tráiler en YouTube+", Toast.LENGTH_SHORT).show();
                }
            });
        }, 270);
        LinearLayout.LayoutParams tLp = (LinearLayout.LayoutParams) trailerBtn.getLayoutParams();
        if (tLp != null) {
            tLp.setMargins(4, 6, 10, 6);
        }

        Button reportCatBtn = button(actionsRow, "⚠️  Categoría incorrecta", () -> {
            showReportCategoryDialog(entry);
        }, 260);
        LinearLayout.LayoutParams rcLp = (LinearLayout.LayoutParams) reportCatBtn.getLayoutParams();
        if (rcLp != null) {
            rcLp.setMargins(4, 6, 10, 6);
        }

        // SECCIÓN 1: REPARTO Y ACTORES CON FICHAS INDIVIDUALES (Estilo Zapp TV
        // RowPersonLiteInfoTemplate)
        LinearLayout castSection = new LinearLayout(activity);
        castSection.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams castSecLp = new LinearLayout.LayoutParams(-1, -2);
        castSecLp.setMargins(0, 6, 16, 16);
        results.addView(castSection, castSecLp);

        TextView castHeader = new TextView(activity);
        castHeader.setText("REPARTO Y ACTORES  ·  TOCÁ UN ACTOR PARA VER SU FICHA Y FILMOGRAFÍA");
        castHeader.setTextSize(15);
        castHeader.setTextColor(Color.rgb(245, 197, 66));
        castHeader.setTypeface(null, Typeface.BOLD);
        castHeader.setPadding(4, 6, 4, 8);
        castSection.addView(castHeader);

        TextView castStatus = label("Cargando actores y fotos del reparto...", 14);
        castSection.addView(castStatus);

        HorizontalScrollView castScroll = new HorizontalScrollView(activity);
        castScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout castRail = row();
        castRail.setPadding(4, 6, 20, 8);
        castScroll.addView(castRail);
        castSection.addView(castScroll);

        NETWORK.submit(() -> {
            final List<ZappCatalogEngine.ActorItem> castList = ZappCatalogEngine.fetchCast(entry);
            activity.runOnUiThread(() -> {
                if (!current(token))
                    return;
                if (castList.isEmpty()) {
                    castStatus.setText("Reparto principal no informado para este título.");
                    return;
                }
                castSection.removeView(castStatus);
                for (ZappCatalogEngine.ActorItem actor : castList) {
                    castRail.addView(createActorCard(actor, entry));
                }
            });
        });

        // SECCIÓN 2: TEMPORADAS Y CAPÍTULOS — LÍNEA CRONOLÓGICA ESTILO VYSE TV
        if (!entry.directPlayback()) {
            LinearLayout epSection = new LinearLayout(activity);
            epSection.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams epSecLp = new LinearLayout.LayoutParams(-1, -2);
            epSecLp.setMargins(0, dp(8), dp(16), dp(28));
            results.addView(epSection, epSecLp);

            TextView epHeader = new TextView(activity);
            epHeader.setText("EPISODIOS  ·  LÍNEA CRONOLÓGICA");
            epHeader.setTextSize(17);
            epHeader.setTextColor(Color.rgb(245, 197, 66));
            epHeader.setTypeface(null, Typeface.BOLD);
            epHeader.setPadding(dp(4), dp(4), dp(4), dp(10));
            epSection.addView(epHeader);

            boolean isPortraitEp = activity.getResources()
                    .getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;

            // Layout principal: Columna vertical de temporadas a la izquierda + Spotlight y
            // línea de puntos a la derecha
            LinearLayout vyseBody = new LinearLayout(activity);
            vyseBody.setOrientation(isPortraitEp ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            vyseBody.setPadding(dp(16), dp(16), dp(16), dp(18));
            vyseBody.setBackground(pillBg(Color.rgb(16, 20, 32), Color.rgb(42, 52, 76), 18));
            epSection.addView(vyseBody, new LinearLayout.LayoutParams(-1, -2));

            // Columna izquierda: selector vertical de temporadas (01, 02, 03...)
            final LinearLayout seasonCol = new LinearLayout(activity);
            seasonCol.setOrientation(isPortraitEp ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            if (isPortraitEp) {
                HorizontalScrollView sHScroll = new HorizontalScrollView(activity);
                sHScroll.setHorizontalScrollBarEnabled(false);
                sHScroll.addView(seasonCol);
                vyseBody.addView(sHScroll, new LinearLayout.LayoutParams(-1, -2));
            } else {
                android.widget.ScrollView sVScroll = new android.widget.ScrollView(activity);
                sVScroll.setVerticalScrollBarEnabled(false);
                sVScroll.addView(seasonCol);
                LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(dp(140), dp(290));
                scLp.setMargins(0, 0, dp(16), 0);
                vyseBody.addView(sVScroll, scLp);
            }

            // Columna derecha: Spotlight del episodio seleccionado + Rangos + Línea
            // cronológica de nodos
            final LinearLayout rightCol = new LinearLayout(activity);
            rightCol.setOrientation(LinearLayout.VERTICAL);
            vyseBody.addView(rightCol, isPortraitEp
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1));

            final TextView epLoading = label("Cargando temporadas y capítulos...", 14);
            rightCol.addView(epLoading);

            // Contenedor Spotlight (Miniatura 16:9 + Info + Play)
            final LinearLayout spotlightHost = new LinearLayout(activity);
            spotlightHost.setOrientation(LinearLayout.VERTICAL);
            rightCol.addView(spotlightHost, new LinearLayout.LayoutParams(-1, -2));

            // Barra de rangos (solo para temporadas largas > 25 capítulos)
            HorizontalScrollView rangeScroll = new HorizontalScrollView(activity);
            rangeScroll.setHorizontalScrollBarEnabled(false);
            final LinearLayout rangeBar = row();
            rangeBar.setPadding(0, dp(10), 0, dp(4));
            rangeScroll.addView(rangeBar);
            rightCol.addView(rangeScroll, new LinearLayout.LayoutParams(-1, -2));

            // Línea cronológica horizontal de nodos (1 — 2 — 3 — ... — N)
            final HorizontalScrollView timelineScroll = new HorizontalScrollView(activity);
            timelineScroll.setHorizontalScrollBarEnabled(false);
            timelineScroll.setClipToPadding(false);
            final FrameLayout timelineTrackWrap = new FrameLayout(activity);
            timelineTrackWrap.setPadding(dp(8), dp(14), dp(24), dp(8));
            timelineScroll.addView(timelineTrackWrap);
            rightCol.addView(timelineScroll, new LinearLayout.LayoutParams(-1, -2));

            NETWORK.submit(() -> {
                final JSONArray seasons = ZappCatalogEngine.fetchSeasonsWithFallback(entry, provider);
                activity.runOnUiThread(() -> {
                    if (!current(token))
                        return;
                    if (seasons == null || seasons.length() == 0) {
                        epLoading.setText("No se encontraron temporadas disponibles.");
                        return;
                    }
                    int firstSeason = 1;
                    final List<LinearLayout> seasonRows = new ArrayList<>();
                    final List<View> seasonBars = new ArrayList<>();
                    final List<TextView> seasonNums = new ArrayList<>();
                    for (int i = 0; i < seasons.length(); i++) {
                        JSONObject sObj = seasons.optJSONObject(i);
                        if (sObj == null)
                            continue;
                        final int sNum = sObj.optInt("season", i + 1);
                        if (i == 0)
                            firstSeason = sNum;
                        int epCount = sObj.optInt("count", 0);
                        final int sIndex = seasonRows.size();

                        LinearLayout sRow = new LinearLayout(activity);
                        sRow.setOrientation(LinearLayout.HORIZONTAL);
                        sRow.setGravity(Gravity.CENTER_VERTICAL);
                        sRow.setFocusable(true);
                        sRow.setClickable(true);
                        sRow.setPadding(dp(8), dp(8), dp(10), dp(8));
                        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                                isPortraitEp ? -2 : -1, -2);
                        sLp.setMargins(0, 0, isPortraitEp ? dp(8) : 0, dp(6));

                        View accentBar = new View(activity);
                        accentBar.setBackgroundColor(Color.TRANSPARENT);
                        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(dp(4), dp(34));
                        abLp.setMargins(0, 0, dp(10), 0);
                        sRow.addView(accentBar, abLp);

                        TextView numTv = new TextView(activity);
                        numTv.setText(String.format(Locale.US, "%02d", sNum));
                        numTv.setTextSize(26);
                        numTv.setTypeface(null, Typeface.BOLD);
                        numTv.setTextColor(Color.rgb(120, 130, 152));
                        sRow.addView(numTv);

                        LinearLayout subCol = new LinearLayout(activity);
                        subCol.setOrientation(LinearLayout.VERTICAL);
                        subCol.setPadding(dp(8), 0, 0, 0);
                        TextView cntTv = new TextView(activity);
                        cntTv.setText(epCount > 0 ? (epCount + " caps.") : ("Temp. " + sNum));
                        cntTv.setTextSize(11);
                        cntTv.setTextColor(Color.rgb(165, 178, 200));
                        subCol.addView(cntTv);
                        sRow.addView(subCol);

                        seasonRows.add(sRow);
                        seasonBars.add(accentBar);
                        seasonNums.add(numTv);
                        seasonCol.addView(sRow, sLp);

                        Runnable selectThisSeason = () -> {
                            updateVyseSeasonSelection(seasonRows, seasonBars, seasonNums, sIndex);
                            loadVyseSeasonTimeline(entry, sNum, rangeBar, epLoading, spotlightHost,
                                    timelineTrackWrap, timelineScroll, token);
                        };
                        sRow.setOnClickListener(v -> selectThisSeason.run());
                        sRow.setOnFocusChangeListener((v, focused) -> {
                            boolean isSel = (state.season == sNum);
                            sRow.setBackground(pillBg(
                                    focused ? Color.rgb(36, 46, 72)
                                            : (isSel ? Color.rgb(24, 30, 48) : Color.TRANSPARENT),
                                    focused ? Color.rgb(245, 166, 35) : 0, 10));
                            if (focused) {
                                numTv.setTextColor(Color.WHITE);
                            } else {
                                numTv.setTextColor(isSel ? Color.WHITE : Color.rgb(120, 130, 152));
                            }
                        });
                    }
                    if (!seasonRows.isEmpty()) {
                        updateVyseSeasonSelection(seasonRows, seasonBars, seasonNums, 0);
                    }
                    loadVyseSeasonTimeline(entry, firstSeason, rangeBar, epLoading, spotlightHost,
                            timelineTrackWrap, timelineScroll, token);
                });
            });
        } else {
            backBtn.setNextFocusDownId(View.NO_ID);
        }

        // SECCIÓN 3: TRÁILERS Y ADELANTOS OFICIALES (YouTube+ integrado en la ficha)
        final LinearLayout trailerSection = new LinearLayout(activity);
        trailerSection.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams trSecLp = new LinearLayout.LayoutParams(-1, -2);
        trSecLp.setMargins(0, dp(4), dp(16), dp(18));
        trailerSection.setVisibility(View.GONE);
        results.addView(trailerSection, trSecLp);

        TextView trHeader = new TextView(activity);
        trHeader.setText("🎬  TRÁILERS Y ADELANTOS OFICIALES");
        trHeader.setTextSize(16);
        trHeader.setTextColor(Color.rgb(245, 197, 66));
        trHeader.setTypeface(null, Typeface.BOLD);
        trHeader.setPadding(dp(4), dp(4), dp(4), dp(8));
        trailerSection.addView(trHeader);

        HorizontalScrollView trScroll = new HorizontalScrollView(activity);
        trScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout trRail = row();
        trRail.setPadding(dp(4), dp(4), dp(20), dp(8));
        trScroll.addView(trRail);
        trailerSection.addView(trScroll);

        String trailerQuery = entry.title + (entry.year > 1900 ? (" " + entry.year) : "") + " trailer oficial espanol";
        YouTubeEngine.searchAsync(trailerQuery, ytList -> {
            if (!current(token) || ytList == null || ytList.isEmpty())
                return;
            trailerSection.setVisibility(View.VISIBLE);
            int maxTrailers = Math.min(5, ytList.size());
            for (int i = 0; i < maxTrailers; i++) {
                final CatalogData.Entry yt = ytList.get(i);
                trRail.addView(createTrailerThumbCard(yt));
            }
        });

        // SECCIÓN 4: SIMILARES Y RECOMENDADOS ("Más como esto", estilo Vyse TV)
        final LinearLayout similarSection = new LinearLayout(activity);
        similarSection.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams simSecLp = new LinearLayout.LayoutParams(-1, -2);
        simSecLp.setMargins(0, dp(4), dp(16), dp(28));
        similarSection.setVisibility(View.GONE);
        results.addView(similarSection, simSecLp);

        TextView simHeader = new TextView(activity);
        simHeader.setText("✨  MÁS COMO ESTO  ·  TÍTULOS SIMILARES");
        simHeader.setTextSize(16);
        simHeader.setTextColor(Color.WHITE);
        simHeader.setTypeface(null, Typeface.BOLD);
        simHeader.setPadding(dp(4), dp(4), dp(4), dp(8));
        similarSection.addView(simHeader);

        HorizontalScrollView simScroll = new HorizontalScrollView(activity);
        simScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout simRail = row();
        simRail.setPadding(dp(4), dp(4), dp(20), dp(10));
        simScroll.addView(simRail);
        similarSection.addView(simScroll);

        NETWORK.submit(() -> {
            final List<CatalogData.Entry> similars = ZappCatalogEngine.fetchSimilarTitles(entry);
            activity.runOnUiThread(() -> {
                if (!current(token) || similars == null || similars.isEmpty())
                    return;
                similarSection.setVisibility(View.VISIBLE);
                for (CatalogData.Entry sim : similars) {
                    simRail.addView(createSimilarEntryCard(sim, entry));
                }
            });
        });
    }

    private View createTrailerThumbCard(CatalogData.Entry yt) {
        int cardW = dp(240);
        int thumbH = dp(135);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(6), dp(6), dp(6), dp(8));
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(pillBg(cardDark, Color.rgb(52, 62, 88), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, -2);
        lp.setMargins(0, 0, dp(14), dp(4));
        card.setLayoutParams(lp);

        FrameLayout thumbBox = new FrameLayout(activity);
        thumbBox.setBackground(pillBg(Color.rgb(24, 28, 42), Color.rgb(65, 76, 105), 10));
        thumbBox.setClipToOutline(true);

        ImageView img = new ImageView(activity);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbBox.addView(img, new FrameLayout.LayoutParams(-1, -1));
        loadPoster(activity, img, yt.poster);

        TextView playPill = new TextView(activity);
        playPill.setText(" ▶ ");
        playPill.setTextSize(16);
        playPill.setTextColor(Color.WHITE);
        playPill.setGravity(Gravity.CENTER);
        playPill.setBackground(pillBg(Color.argb(215, 204, 0, 0), Color.WHITE, 20));
        thumbBox.addView(playPill, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));

        card.addView(thumbBox, new LinearLayout.LayoutParams(-1, thumbH));

        TextView tTv = new TextView(activity);
        tTv.setText(yt.title);
        tTv.setTextSize(12);
        tTv.setTextColor(Color.WHITE);
        tTv.setTypeface(null, Typeface.BOLD);
        tTv.setMaxLines(2);
        tTv.setEllipsize(TextUtils.TruncateAt.END);
        tTv.setPadding(dp(2), dp(6), dp(2), 0);
        card.addView(tTv);

        card.setOnClickListener(v -> YouTubePlayerActivity.start(activity, yt.pageUrl, yt.title,
                yt.originalTitle != null ? yt.originalTitle : "YouTube+"));
        card.setOnFocusChangeListener((v, focused) -> {
            card.setBackground(pillBg(focused ? Color.rgb(44, 54, 86) : cardDark,
                    focused ? Color.rgb(245, 197, 66) : Color.rgb(52, 62, 88), 14));
            card.animate().scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(120).start();
        });
        return card;
    }

    private View createSimilarEntryCard(CatalogData.Entry sim, CatalogData.Entry fromEntry) {
        int cardW = dp(148);
        int posterH = dp(212);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(5), dp(5), dp(5), dp(8));
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(pillBg(cardDark, Color.rgb(48, 58, 82), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, -2);
        lp.setMargins(0, 0, dp(14), dp(4));
        card.setLayoutParams(lp);

        FrameLayout pWrap = new FrameLayout(activity);
        pWrap.setBackground(pillBg(panel, 0, 12));
        pWrap.setClipToOutline(true);

        TextView fb = new TextView(activity);
        fb.setText(sim.title);
        fb.setTextSize(12);
        fb.setTextColor(Color.rgb(180, 192, 215));
        fb.setGravity(Gravity.CENTER);
        fb.setPadding(dp(8), dp(8), dp(8), dp(8));
        pWrap.addView(fb, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        ImageView img = new ImageView(activity);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pWrap.addView(img, new FrameLayout.LayoutParams(-1, -1));
        loadPoster(activity, img, sim.poster);
        card.addView(pWrap, new LinearLayout.LayoutParams(-1, posterH));

        String metaStr = (sim.rating > 0 ? String.format(Locale.US, "⭐ %.1f", sim.rating) : "TMDB")
                + (sim.year > 1900 ? ("  ·  " + sim.year) : "");
        TextView mTv = new TextView(activity);
        mTv.setText(metaStr);
        mTv.setTextSize(11);
        mTv.setTypeface(null, Typeface.BOLD);
        mTv.setTextColor(Color.rgb(245, 197, 66));
        mTv.setPadding(dp(2), dp(6), dp(2), dp(2));
        card.addView(mTv);

        TextView tTv = new TextView(activity);
        tTv.setText(sim.title);
        tTv.setTextSize(12);
        tTv.setTextColor(Color.WHITE);
        tTv.setTypeface(null, Typeface.BOLD);
        tTv.setMaxLines(2);
        tTv.setEllipsize(TextUtils.TruncateAt.END);
        tTv.setPadding(dp(2), 0, dp(2), 0);
        card.addView(tTv);

        card.setOnClickListener(v -> {
            if (fromEntry != null) {
                state.backStack.push(() -> detail(fromEntry));
            }
            detail(sim);
        });
        card.setOnFocusChangeListener((v, focused) -> {
            card.setBackground(pillBg(focused ? Color.rgb(42, 52, 82) : cardDark,
                    focused ? Color.WHITE : Color.rgb(48, 58, 82), 14));
            card.animate().scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(120).start();
        });
        return card;
    }

    private void showSourceSelectionDialog(CatalogData.Entry entry, int season, int episode) {
        final String playTitle = (season > 0 && episode > 0)
                ? entry.title + " · T" + season + " E" + episode
                : entry.title;

        final android.app.Dialog dialog = new android.app.Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));
        root.setBackground(pillBg(Color.rgb(18, 22, 32), Color.rgb(48, 58, 86), 18));

        // Cabecera del diálogo modal estilo Vyse TV
        TextView titleTv = new TextView(activity);
        titleTv.setText("⚡ FUENTES Y SERVIDORES DISPONIBLES");
        titleTv.setTextSize(17);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setTextColor(Color.WHITE);
        root.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setText(playTitle + "  ·  Seleccioná el servidor o calidad preferida");
        subTv.setTextSize(13);
        subTv.setTextColor(Color.rgb(160, 178, 208));
        subTv.setPadding(0, dp(4), 0, dp(14));
        root.addView(subTv);

        android.widget.ScrollView sv = new android.widget.ScrollView(activity);
        sv.setVerticalScrollBarEnabled(true);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(dp(440), dp(320)));

        class SourceOption {
            final String provider;
            final String name;
            final String quality;
            final int qualityColor;
            final String audio;
            final int audioColor;
            final String desc;

            SourceOption(String provider, String name, String quality, int qualityColor, String audio, int audioColor,
                    String desc) {
                this.provider = provider;
                this.name = name;
                this.quality = quality;
                this.qualityColor = qualityColor;
                this.audio = audio;
                this.audioColor = audioColor;
                this.desc = desc;
            }
        }

        List<SourceOption> sources = new ArrayList<>();
        if (entry.isMovie()) {
            sources.add(new SourceOption("CineHax", "CineHax Ultra", "1080p FHD", Color.rgb(74, 222, 128), "LATINO",
                    Color.rgb(56, 189, 248), "Servidores Vimeos de alta velocidad sin cortes"));
            sources.add(new SourceOption("SoloLatino", "SoloLatino HD", "1080p", Color.rgb(74, 222, 128), "LATINO DUAL",
                    Color.rgb(250, 204, 21), "Multi-servidor en audio latino nativo"));
            sources.add(new SourceOption("Cuevana", "Cuevana Direct", "720p HD", Color.rgb(147, 197, 253),
                    "LATINO / SUB", Color.rgb(167, 139, 250), "Streams rápidos y estables"));
            sources.add(new SourceOption("CineCalidad", "CineCalidad", "1080p", Color.rgb(74, 222, 128), "ESPAÑOL",
                    Color.rgb(244, 114, 182), "Estrenos y versiones optimizadas"));
            sources.add(new SourceOption("Pelispedia", "Pelispedia Web", "720p", Color.rgb(147, 197, 253),
                    "MULTI-AUDIO", Color.rgb(251, 146, 60), "Servidores alternativos de respaldo"));
        } else {
            sources.add(new SourceOption("CineHax", "CineHax Series", "1080p FHD", Color.rgb(74, 222, 128), "LATINO",
                    Color.rgb(56, 189, 248), "Temporadas completas en Full HD"));
            sources.add(new SourceOption("SoloLatino", "SoloLatino Series", "1080p", Color.rgb(74, 222, 128),
                    "LATINO DUAL", Color.rgb(250, 204, 21), "Capítulos en español latino"));
            sources.add(new SourceOption("Cuevana", "Cuevana Series", "720p HD", Color.rgb(147, 197, 253),
                    "LATINO / SUB", Color.rgb(167, 139, 250), "Emisiones al día y finalizadas"));
            sources.add(new SourceOption("Seriesflix", "Seriesflix", "720p", Color.rgb(147, 197, 253), "ESPAÑOL",
                    Color.rgb(244, 114, 182), "Catálogo de series y miniseries"));
            sources.add(new SourceOption("LatAnime", "LatAnime HD", "1080p FHD", Color.rgb(74, 222, 128),
                    "JAP / LATINO", Color.rgb(250, 204, 21), "Especializado en anime y subtítulos fieles"));
            sources.add(new SourceOption("TioAnime", "TioAnime", "720p HD", Color.rgb(147, 197, 253), "SUBTITULADO",
                    Color.rgb(167, 139, 250), "Emisiones simultáneas desde Japón"));
            sources.add(new SourceOption("Pelispedia", "Pelispedia", "720p", Color.rgb(147, 197, 253), "MULTI-AUDIO",
                    Color.rgb(251, 146, 60), "Respaldo multicanal"));
        }

        for (int i = 0; i < sources.size(); i++) {
            final SourceOption opt = sources.get(i);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setFocusable(true);
            row.setClickable(true);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setBackground(pillBg(Color.rgb(26, 32, 48), Color.rgb(46, 56, 82), 12));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            rLp.setMargins(0, 0, 0, dp(8));
            row.setLayoutParams(rLp);

            LinearLayout topRow = new LinearLayout(activity);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(topRow);

            TextView provName = new TextView(activity);
            provName.setText(opt.name);
            provName.setTextSize(14);
            provName.setTextColor(Color.WHITE);
            provName.setTypeface(null, Typeface.BOLD);
            topRow.addView(provName, new LinearLayout.LayoutParams(0, -2, 1));

            TextView qBadge = new TextView(activity);
            qBadge.setText(" " + opt.quality + " ");
            qBadge.setTextSize(10);
            qBadge.setTypeface(null, Typeface.BOLD);
            qBadge.setTextColor(Color.BLACK);
            qBadge.setBackground(pillBg(opt.qualityColor, 0, 4));
            topRow.addView(qBadge);

            TextView aBadge = new TextView(activity);
            aBadge.setText(" " + opt.audio + " ");
            aBadge.setTextSize(10);
            aBadge.setTypeface(null, Typeface.BOLD);
            aBadge.setTextColor(Color.BLACK);
            aBadge.setBackground(pillBg(opt.audioColor, 0, 4));
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, -2);
            aLp.setMargins(dp(6), 0, 0, 0);
            topRow.addView(aBadge, aLp);

            TextView descTv = new TextView(activity);
            descTv.setText(opt.desc);
            descTv.setTextSize(11);
            descTv.setTextColor(Color.rgb(150, 165, 190));
            descTv.setPadding(0, dp(4), 0, 0);
            row.addView(descTv);

            row.setOnClickListener(v -> {
                dialog.dismiss();
                Toast.makeText(activity, "Conectando con " + opt.name + "...", Toast.LENGTH_SHORT).show();
                host.playWithProvider(entry, season, episode, playTitle, opt.provider);
            });

            row.setOnFocusChangeListener((v, f) -> {
                row.setBackground(pillBg(
                        f ? Color.rgb(42, 54, 86) : Color.rgb(26, 32, 48),
                        f ? Color.WHITE : Color.rgb(46, 56, 82),
                        12));
                row.setScaleX(f ? 1.02f : 1.0f);
                row.setScaleY(f ? 1.02f : 1.0f);
            });

            list.addView(row);
            if (i == 0)
                row.requestFocus();
        }

        // Opción de Reproductor Externo
        LinearLayout extRow = new LinearLayout(activity);
        extRow.setOrientation(LinearLayout.HORIZONTAL);
        extRow.setGravity(Gravity.CENTER_VERTICAL);
        extRow.setFocusable(true);
        extRow.setClickable(true);
        extRow.setPadding(dp(14), dp(12), dp(14), dp(12));
        extRow.setBackground(pillBg(Color.rgb(22, 38, 32), Color.rgb(44, 82, 64), 12));
        LinearLayout.LayoutParams extLp = new LinearLayout.LayoutParams(-1, -2);
        extLp.setMargins(0, dp(4), 0, dp(8));
        extRow.setLayoutParams(extLp);

        TextView extIcon = new TextView(activity);
        extIcon.setText("📺 ");
        extIcon.setTextSize(16);
        extRow.addView(extIcon);

        TextView extTitle = new TextView(activity);
        extTitle.setText("Abrir con Reproductor Externo (VLC / JustPlayer / Nova)");
        extTitle.setTextSize(13);
        extTitle.setTextColor(Color.rgb(160, 240, 190));
        extTitle.setTypeface(null, Typeface.BOLD);
        extRow.addView(extTitle);

        extRow.setOnClickListener(v -> {
            dialog.dismiss();
            host.playExternal(entry, season, episode, playTitle);
        });
        extRow.setOnFocusChangeListener((v, f) -> {
            extRow.setBackground(pillBg(
                    f ? Color.rgb(32, 58, 48) : Color.rgb(22, 38, 32),
                    f ? Color.WHITE : Color.rgb(44, 82, 64),
                    12));
            extRow.setScaleX(f ? 1.02f : 1.0f);
            extRow.setScaleY(f ? 1.02f : 1.0f);
        });
        list.addView(extRow);

        // Botón Cancelar al pie
        Button cancelBtn = button(root, "Cerrar", dialog::dismiss, -1);
        cancelBtn.setPadding(0, dp(8), 0, dp(8));

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.show();
    }

    private void showReportCategoryDialog(CatalogData.Entry entry) {
        final android.app.Dialog dialog = new android.app.Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));
        root.setBackground(pillBg(Color.rgb(18, 22, 32), Color.rgb(48, 58, 86), 18));

        TextView titleTv = new TextView(activity);
        titleTv.setText("⚠️ REPORTAR CATEGORÍA INCORRECTA");
        titleTv.setTextSize(17);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setTextColor(Color.WHITE);
        root.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setText("'" + entry.title + "'  ·  Seleccioná el motivo del reporte:");
        subTv.setTextSize(13);
        subTv.setTextColor(Color.rgb(160, 178, 208));
        subTv.setPadding(0, dp(4), 0, dp(14));
        root.addView(subTv);

        String[] reasons = new String[] {
                "No pertenece a Novelas / Series Turcas",
                "No pertenece a Doramas / Series Asiáticas",
                "No pertenece a Series / Películas Latinas",
                "No pertenece a Animación / Infantil (contenido adulto)",
                "Género incorrecto (Acción, Terror, Comedia, etc.)",
                "Título repetido o carátula equivocada"
        };

        for (int i = 0; i < reasons.length; i++) {
            final String reason = reasons[i];
            Button optBtn = new Button(activity);
            optBtn.setText("• " + reason);
            optBtn.setTextSize(13);
            optBtn.setTextColor(Color.WHITE);
            optBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            optBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
            optBtn.setFocusable(true);
            optBtn.setBackground(pillBg(Color.rgb(26, 32, 48), Color.rgb(46, 56, 82), 12));
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(dp(440), -2);
            oLp.setMargins(0, 0, 0, dp(8));
            root.addView(optBtn, oLp);

            optBtn.setOnFocusChangeListener((v, f) -> {
                optBtn.setBackground(pillBg(
                        f ? Color.rgb(42, 54, 86) : Color.rgb(26, 32, 48),
                        f ? Color.WHITE : Color.rgb(46, 56, 82),
                        12));
                optBtn.setScaleX(f ? 1.02f : 1.0f);
                optBtn.setScaleY(f ? 1.02f : 1.0f);
            });

            optBtn.setOnClickListener(v -> {
                try {
                    android.content.SharedPreferences sp = activity.getSharedPreferences("flagged_categories",
                            Context.MODE_PRIVATE);
                    String existing = sp.getString("reports", "[]");
                    org.json.JSONArray arr = new org.json.JSONArray(existing);
                    org.json.JSONObject rep = new org.json.JSONObject();
                    rep.put("title", entry.title);
                    rep.put("year", entry.year);
                    rep.put("kind", entry.kind);
                    rep.put("reason", reason);
                    rep.put("provider", entry.providerName != null ? entry.providerName : provider.name());
                    rep.put("timestamp", System.currentTimeMillis());
                    arr.put(rep);
                    sp.edit().putString("reports", arr.toString()).apply();

                    // Guardar set rápido para filtrado inmediato en MainActivity
                    java.util.Set<String> titles = new java.util.HashSet<>(
                            sp.getStringSet("flagged_titles", new java.util.HashSet<>()));
                    titles.add(entry.title.trim().toLowerCase(java.util.Locale.ROOT));
                    sp.edit().putStringSet("flagged_titles", titles).apply();

                    Toast.makeText(activity,
                            "✓ Gracias. '" + entry.title + "' reportado y ocultado de categorías incorrectas.",
                            Toast.LENGTH_LONG).show();
                } catch (Exception ex) {
                    Toast.makeText(activity, "✓ Reporte guardado.", Toast.LENGTH_SHORT).show();
                }
                dialog.dismiss();
            });
            if (i == 0)
                optBtn.requestFocus();
        }

        Button cancelBtn = button(root, "Cancelar", dialog::dismiss, -1);
        cancelBtn.setPadding(0, dp(8), 0, dp(8));

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.show();
    }

    private void updateVyseSeasonSelection(List<LinearLayout> rows, List<View> bars, List<TextView> nums,
            int selectedIdx) {
        int vyseOrange = Color.rgb(245, 166, 35);
        for (int i = 0; i < rows.size(); i++) {
            boolean isSel = (i == selectedIdx);
            bars.get(i).setBackgroundColor(isSel ? vyseOrange : Color.TRANSPARENT);
            nums.get(i).setTextColor(isSel ? Color.WHITE : Color.rgb(120, 130, 152));
            rows.get(i).setBackground(pillBg(
                    isSel ? Color.rgb(24, 30, 48) : Color.TRANSPARENT,
                    rows.get(i).isFocused() ? vyseOrange : 0, 10));
        }
    }

    private void loadVyseSeasonTimeline(CatalogData.Entry entry, int seasonNum, LinearLayout rangeBar,
            TextView epStatus, LinearLayout spotlightHost, FrameLayout timelineTrackWrap,
            HorizontalScrollView timelineScroll, int token) {
        state.season = seasonNum;
        rangeBar.removeAllViews();
        spotlightHost.removeAllViews();
        timelineTrackWrap.removeAllViews();
        epStatus.setVisibility(View.VISIBLE);
        epStatus.setText("Cargando línea cronológica de la Temporada " + seasonNum + "...");

        NETWORK.submit(() -> {
            final List<ZappCatalogEngine.EpisodeCard> episodes = ZappCatalogEngine.fetchRichEpisodes(entry, provider,
                    seasonNum, 1);
            activity.runOnUiThread(() -> {
                if (!current(token))
                    return;
                if (episodes.isEmpty()) {
                    epStatus.setText("No hay capítulos disponibles en la Temporada " + seasonNum + ".");
                    return;
                }
                epStatus.setText("Temporada " + String.format(Locale.US, "%02d", seasonNum)
                        + "  ·  " + episodes.size()
                        + " capítulos  ·  Navegá los puntos de la línea para previsualizar");

                final int pageSize = 25;
                if (episodes.size() > pageSize) {
                    int totalGroups = (episodes.size() + pageSize - 1) / pageSize;
                    for (int g = 0; g < totalGroups; g++) {
                        final int startIdx = g * pageSize;
                        final int endIdx = Math.min(episodes.size(), startIdx + pageSize);
                        int firstEpNum = episodes.get(startIdx).episode;
                        int lastEpNum = episodes.get(endIdx - 1).episode;
                        button(rangeBar, "Cap. " + firstEpNum + " – " + lastEpNum,
                                () -> renderVyseTimelineSlice(entry, seasonNum,
                                        episodes.subList(startIdx, endIdx), spotlightHost,
                                        timelineTrackWrap, timelineScroll),
                                -2);
                    }
                    renderVyseTimelineSlice(entry, seasonNum, episodes.subList(0, pageSize),
                            spotlightHost, timelineTrackWrap, timelineScroll);
                } else {
                    renderVyseTimelineSlice(entry, seasonNum, episodes, spotlightHost,
                            timelineTrackWrap, timelineScroll);
                }
            });
        });
    }

    private void renderVyseTimelineSlice(CatalogData.Entry entry, int seasonNum,
            List<ZappCatalogEngine.EpisodeCard> slice, LinearLayout spotlightHost,
            FrameLayout timelineTrackWrap, HorizontalScrollView timelineScroll) {
        spotlightHost.removeAllViews();
        timelineTrackWrap.removeAllViews();
        if (slice == null || slice.isEmpty())
            return;

        final int vyseOrange = Color.rgb(245, 166, 35);
        final boolean isPortrait = activity.getResources()
                .getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;

        // 1. Spotlight central del episodio (Miniatura 16:9 grande + S01·E01 + Título +
        // Sinopsis + Play)
        LinearLayout spotRow = new LinearLayout(activity);
        spotRow.setOrientation(isPortrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        spotRow.setGravity(Gravity.CENTER_VERTICAL);
        spotRow.setPadding(dp(4), dp(8), dp(4), dp(10));
        spotlightHost.addView(spotRow, new LinearLayout.LayoutParams(-1, -2));

        int thumbW = isPortrait ? dp(280) : dp(330);
        int thumbH = isPortrait ? dp(158) : dp(186);

        FrameLayout thumbFrame = new FrameLayout(activity);
        thumbFrame.setBackground(pillBg(Color.rgb(24, 28, 42), Color.rgb(62, 74, 102), 14));
        thumbFrame.setClipToOutline(true);

        final ImageView spotThumb = new ImageView(activity);
        spotThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbFrame.addView(spotThumb, new FrameLayout.LayoutParams(-1, -1));

        // Marca de agua numérica grande estilo Vyse TV (01, 02...)
        final TextView watermarkNum = new TextView(activity);
        watermarkNum.setTextSize(46);
        watermarkNum.setTypeface(null, Typeface.BOLD);
        watermarkNum.setTextColor(Color.argb(150, 255, 255, 255));
        watermarkNum.setShadowLayer(8f, 0f, 2f, Color.argb(180, 0, 0, 0));
        FrameLayout.LayoutParams wmLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        wmLp.setMargins(0, 0, dp(12), dp(4));
        thumbFrame.addView(watermarkNum, wmLp);

        // Badge Visto / Progreso
        final TextView spotWatchedBadge = new TextView(activity);
        spotWatchedBadge.setText(" ✓ Visto ");
        spotWatchedBadge.setTextSize(11);
        spotWatchedBadge.setTypeface(null, Typeface.BOLD);
        spotWatchedBadge.setTextColor(Color.rgb(18, 48, 28));
        spotWatchedBadge.setBackground(pillBg(Color.rgb(74, 222, 128), 0, 6));
        spotWatchedBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams wbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        wbLp.setMargins(dp(10), dp(10), 0, 0);
        thumbFrame.addView(spotWatchedBadge, wbLp);

        final FrameLayout spotProgTrack = new FrameLayout(activity);
        spotProgTrack.setBackgroundColor(Color.argb(180, 15, 18, 25));
        spotProgTrack.setVisibility(View.GONE);
        final View spotProgFill = new View(activity);
        spotProgFill.setBackgroundColor(vyseOrange);
        spotProgTrack.addView(spotProgFill, new FrameLayout.LayoutParams(dp(4), -1));
        thumbFrame.addView(spotProgTrack, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));

        LinearLayout.LayoutParams tfLp = new LinearLayout.LayoutParams(thumbW, thumbH);
        tfLp.setMargins(0, 0, isPortrait ? 0 : dp(20), isPortrait ? dp(12) : 0);
        spotRow.addView(thumbFrame, tfLp);

        // Columna de metadatos del episodio seleccionado
        LinearLayout spotInfo = new LinearLayout(activity);
        spotInfo.setOrientation(LinearLayout.VERTICAL);
        spotRow.addView(spotInfo, isPortrait
                ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1));

        final TextView spotCode = new TextView(activity);
        spotCode.setTextSize(13);
        spotCode.setTypeface(null, Typeface.BOLD);
        spotCode.setTextColor(vyseOrange);
        spotInfo.addView(spotCode);

        final TextView spotTitle = new TextView(activity);
        spotTitle.setTextSize(21);
        spotTitle.setTypeface(null, Typeface.BOLD);
        spotTitle.setTextColor(Color.WHITE);
        spotTitle.setMaxLines(2);
        spotTitle.setEllipsize(TextUtils.TruncateAt.END);
        spotTitle.setPadding(0, dp(2), 0, dp(4));
        spotInfo.addView(spotTitle);

        final TextView spotMeta = new TextView(activity);
        spotMeta.setTextSize(12);
        spotMeta.setTextColor(Color.rgb(175, 190, 215));
        spotMeta.setPadding(0, 0, 0, dp(8));
        spotInfo.addView(spotMeta);

        final TextView spotSynopsis = new TextView(activity);
        spotSynopsis.setTextSize(13);
        spotSynopsis.setTextColor(Color.rgb(205, 215, 232));
        spotSynopsis.setMaxLines(4);
        spotSynopsis.setEllipsize(TextUtils.TruncateAt.END);
        spotSynopsis.setPadding(0, 0, 0, dp(14));
        spotInfo.addView(spotSynopsis);

        LinearLayout spotActions = row();
        spotActions.setGravity(Gravity.CENTER_VERTICAL);
        spotInfo.addView(spotActions);

        final Button spotPlayBtn = new Button(activity);
        spotPlayBtn.setTextColor(Color.rgb(18, 22, 32));
        spotPlayBtn.setTextSize(14);
        spotPlayBtn.setTypeface(null, Typeface.BOLD);
        spotPlayBtn.setAllCaps(false);
        spotPlayBtn.setFocusable(true);
        spotPlayBtn.setPadding(dp(22), dp(8), dp(22), dp(8));
        spotPlayBtn.setBackground(pillBg(Color.WHITE, 0, 24));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, dp(44));
        plp.setMargins(0, 0, dp(10), 0);
        spotActions.addView(spotPlayBtn, plp);
        spotPlayBtn.setOnFocusChangeListener((v, f) -> {
            spotPlayBtn.setBackground(pillBg(f ? vyseOrange : Color.WHITE, f ? Color.WHITE : 0, 24));
            spotPlayBtn.setTextColor(f ? Color.BLACK : Color.rgb(18, 22, 32));
            spotPlayBtn.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).setDuration(110).start();
        });

        final Button spotDlBtn = new Button(activity);
        spotDlBtn.setText("⬇ Descargar");
        spotDlBtn.setTextColor(Color.WHITE);
        spotDlBtn.setTextSize(13);
        spotDlBtn.setAllCaps(false);
        spotDlBtn.setFocusable(true);
        spotDlBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        spotDlBtn.setBackground(pillBg(Color.rgb(32, 42, 66), Color.rgb(65, 82, 118), 20));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, dp(42));
        dlp.setMargins(0, 0, dp(10), 0);
        spotActions.addView(spotDlBtn, dlp);
        spotDlBtn.setOnFocusChangeListener((v, f) -> {
            spotDlBtn.setBackground(
                    pillBg(f ? violet : Color.rgb(32, 42, 66), f ? Color.WHITE : Color.rgb(65, 82, 118), 20));
        });

        final Button spotSrcBtn = new Button(activity);
        spotSrcBtn.setText("⚡ Fuentes");
        spotSrcBtn.setTextColor(Color.WHITE);
        spotSrcBtn.setTextSize(13);
        spotSrcBtn.setAllCaps(false);
        spotSrcBtn.setFocusable(true);
        spotSrcBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        spotSrcBtn.setBackground(pillBg(Color.rgb(32, 42, 66), Color.rgb(65, 82, 118), 20));
        spotActions.addView(spotSrcBtn, new LinearLayout.LayoutParams(-2, dp(42)));
        spotSrcBtn.setOnFocusChangeListener((v, f) -> {
            spotSrcBtn.setBackground(
                    pillBg(f ? violet : Color.rgb(32, 42, 66), f ? Color.WHITE : Color.rgb(65, 82, 118), 20));
        });

        // 2. Línea cronológica horizontal conectada (●———●———●)
        View connectorLine = new View(activity);
        connectorLine.setBackgroundColor(Color.rgb(75, 86, 112));
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(-1, dp(2), Gravity.TOP);
        lineLp.setMargins(dp(22), dp(13), dp(22), 0);
        timelineTrackWrap.addView(connectorLine, lineLp);

        LinearLayout nodesRow = new LinearLayout(activity);
        nodesRow.setOrientation(LinearLayout.HORIZONTAL);
        nodesRow.setGravity(Gravity.CENTER_VERTICAL);
        timelineTrackWrap.addView(nodesRow, new FrameLayout.LayoutParams(-2, -2));

        final List<View> dotViews = new ArrayList<>();
        final List<TextView> numLabels = new ArrayList<>();
        final int[] activeIdx = new int[] { 0 };

        // Elegir por defecto el primer episodio no visto (o el último con progreso)
        for (int i = 0; i < slice.size(); i++) {
            ZappCatalogEngine.EpisodeCard epCand = slice.get(i);
            String epId = entry.title + " · T" + seasonNum + " E" + epCand.episode;
            if (!PlaybackEngine.isWatched(activity, epId)) {
                activeIdx[0] = i;
                break;
            }
        }

        final Runnable[] updateSpotlight = new Runnable[1];
        updateSpotlight[0] = () -> {
            int idx = Math.max(0, Math.min(activeIdx[0], slice.size() - 1));
            ZappCatalogEngine.EpisodeCard ep = slice.get(idx);
            String playLabel = entry.title + " · T" + seasonNum + " E" + ep.episode + " · " + ep.title;
            String epId = entry.title + " · T" + seasonNum + " E" + ep.episode;
            boolean isWatched = PlaybackEngine.isWatched(activity, epId)
                    || PlaybackEngine.isWatched(activity, playLabel);
            PlaybackEngine.PlaybackProgress prog = PlaybackEngine.getProgress(activity, epId);
            int pct = prog != null ? prog.getPercentage() : 0;

            String thumbUrl = (ep.thumbUrl != null && !ep.thumbUrl.isEmpty()) ? ep.thumbUrl : entry.poster;
            loadPoster(activity, spotThumb, thumbUrl);
            watermarkNum.setText(String.format(Locale.US, "%02d", ep.episode));
            spotCode.setText(String.format(Locale.US, "T%02d  ·  E%02d", seasonNum, ep.episode));

            String cleanTitle = (ep.title != null && !ep.title.trim().isEmpty()
                    && !"null".equalsIgnoreCase(ep.title.trim())) ? ep.title.trim() : ("Episodio " + ep.episode);
            spotTitle.setText(cleanTitle);

            StringBuilder metaSb = new StringBuilder();
            if (ep.airDate != null && !ep.airDate.isEmpty())
                metaSb.append(ep.airDate);
            if (ep.runtime > 0) {
                if (metaSb.length() > 0)
                    metaSb.append("   ·   ");
                metaSb.append(ep.runtime).append(" min");
            }
            if (isWatched) {
                if (metaSb.length() > 0)
                    metaSb.append("   ·   ");
                metaSb.append("✓ Visto");
            } else if (pct > 0) {
                if (metaSb.length() > 0)
                    metaSb.append("   ·   ");
                metaSb.append(pct).append("% visto");
            }
            spotMeta.setText(metaSb.toString());

            String syn = (ep.overview != null && !ep.overview.isEmpty() && !"null".equalsIgnoreCase(ep.overview.trim()))
                    ? ep.overview.trim()
                    : ("Capítulo " + ep.episode + " de la temporada " + seasonNum + " de " + entry.title + ".");
            spotSynopsis.setText(syn);

            spotWatchedBadge.setVisibility(isWatched ? View.VISIBLE : View.GONE);
            if (!isWatched && pct > 0) {
                spotProgTrack.setVisibility(View.VISIBLE);
                spotProgFill.setLayoutParams(new FrameLayout.LayoutParams(Math.max(dp(6), (thumbW * pct) / 100), -1));
            } else {
                spotProgTrack.setVisibility(View.GONE);
            }

            spotPlayBtn.setText(
                    pct > 0 && !isWatched ? ("▶  Continuar E" + ep.episode) : ("▶  Reproducir E" + ep.episode));
            spotPlayBtn.setOnClickListener(v -> host.play(entry, seasonNum, ep.episode, playLabel));
            spotDlBtn.setOnClickListener(v -> host.download(entry, seasonNum, ep.episode, playLabel));
            spotSrcBtn.setOnClickListener(v -> showSourceSelectionDialog(entry, seasonNum, ep.episode));

            // Actualizar estado visual de los puntos en la línea cronológica
            for (int i = 0; i < dotViews.size(); i++) {
                boolean isSel = (i == idx);
                ZappCatalogEngine.EpisodeCard epI = slice.get(i);
                String idI = entry.title + " · T" + seasonNum + " E" + epI.episode;
                boolean wI = PlaybackEngine.isWatched(activity, idI);
                View dot = dotViews.get(i);
                int dotColor = isSel ? vyseOrange : (wI ? Color.rgb(74, 222, 128) : Color.rgb(145, 155, 175));
                GradientDrawable dg = new GradientDrawable();
                dg.setShape(GradientDrawable.OVAL);
                dg.setColor(dotColor);
                if (isSel) {
                    dg.setStroke(dp(3), Color.WHITE);
                }
                dot.setBackground(dg);
                int sz = isSel ? dp(20) : dp(12);
                LinearLayout.LayoutParams dl = (LinearLayout.LayoutParams) dot.getLayoutParams();
                if (dl != null) {
                    dl.width = sz;
                    dl.height = sz;
                    dl.topMargin = isSel ? dp(4) : dp(8);
                    dl.bottomMargin = isSel ? dp(4) : dp(8);
                    dot.setLayoutParams(dl);
                }
                TextView nl = numLabels.get(i);
                nl.setTextColor(isSel ? Color.WHITE : (wI ? Color.rgb(120, 220, 160) : Color.rgb(140, 150, 172)));
                nl.setTypeface(null, isSel ? Typeface.BOLD : Typeface.NORMAL);
            }
        };

        for (int i = 0; i < slice.size(); i++) {
            final int nodeIndex = i;
            final ZappCatalogEngine.EpisodeCard ep = slice.get(i);
            final String playLabel = entry.title + " · T" + seasonNum + " E" + ep.episode + " · " + ep.title;

            LinearLayout node = new LinearLayout(activity);
            node.setOrientation(LinearLayout.VERTICAL);
            node.setGravity(Gravity.CENTER_HORIZONTAL);
            node.setFocusable(true);
            node.setClickable(true);
            node.setPadding(dp(8), 0, dp(8), dp(4));

            View dot = new View(activity);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(12), dp(12));
            dotLp.topMargin = dp(8);
            dotLp.bottomMargin = dp(8);
            node.addView(dot, dotLp);

            TextView numTv = new TextView(activity);
            numTv.setText(String.valueOf(ep.episode));
            numTv.setTextSize(12);
            numTv.setGravity(Gravity.CENTER);
            numTv.setTextColor(Color.rgb(145, 155, 175));
            node.addView(numTv);

            dotViews.add(dot);
            numLabels.add(numTv);

            LinearLayout.LayoutParams nodeLp = new LinearLayout.LayoutParams(dp(46), -2);
            nodesRow.addView(node, nodeLp);

            node.setOnFocusChangeListener((v, focused) -> {
                if (focused) {
                    activeIdx[0] = nodeIndex;
                    updateSpotlight[0].run();
                    int targetX = Math.max(0, v.getLeft() - (timelineScroll.getWidth() / 2) + (v.getWidth() / 2));
                    timelineScroll.smoothScrollTo(targetX, 0);
                }
            });
            node.setOnClickListener(v -> {
                if (activeIdx[0] != nodeIndex) {
                    activeIdx[0] = nodeIndex;
                    updateSpotlight[0].run();
                } else {
                    host.play(entry, seasonNum, ep.episode, playLabel);
                }
            });
        }

        updateSpotlight[0].run();
    }

    private View createEpisodeCardView(CatalogData.Entry entry, int seasonNum, ZappCatalogEngine.EpisodeCard ep) {
        int cardW = dp(270);
        int thumbH = dp(152);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(pillBg(cardDark, Color.rgb(48, 58, 82), 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, -2);
        lp.setMargins(0, 0, dp(16), dp(12));
        card.setLayoutParams(lp);

        // Miniatura 16:9 del capítulo con badges superpuestos (Estilo Vyse TV /
        // Stremio)
        FrameLayout thumbBox = new FrameLayout(activity);
        thumbBox.setBackground(pillBg(Color.rgb(24, 28, 42), Color.rgb(55, 65, 92), 14));
        thumbBox.setClipToOutline(true);

        TextView epNumFallback = new TextView(activity);
        epNumFallback.setText("CAP. " + ep.episode);
        epNumFallback.setTextSize(14);
        epNumFallback.setTextColor(Color.rgb(185, 198, 222));
        epNumFallback.setTypeface(null, Typeface.BOLD);
        epNumFallback.setGravity(Gravity.CENTER);
        thumbBox.addView(epNumFallback, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        ImageView thumbImg = new ImageView(activity);
        thumbImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbBox.addView(thumbImg, new FrameLayout.LayoutParams(-1, -1));
        String thumbUrl = (ep.thumbUrl != null && !ep.thumbUrl.isEmpty()) ? ep.thumbUrl : entry.poster;
        loadPoster(activity, thumbImg, thumbUrl);

        // Badge Número de episodio en esquina superior izquierda (ej: E1, E12)
        TextView epBadge = new TextView(activity);
        epBadge.setText(" E" + ep.episode + " ");
        epBadge.setTextSize(11);
        epBadge.setTypeface(null, Typeface.BOLD);
        epBadge.setTextColor(Color.WHITE);
        epBadge.setBackground(pillBg(Color.argb(210, 15, 20, 32), Color.rgb(75, 88, 120), 6));
        FrameLayout.LayoutParams ebLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        ebLp.setMargins(dp(8), dp(8), 0, 0);
        thumbBox.addView(epBadge, ebLp);

        // Badge Duración en esquina superior derecha
        if (ep.runtime > 0) {
            TextView durBadge = new TextView(activity);
            durBadge.setText(" " + ep.runtime + "m ");
            durBadge.setTextSize(11);
            durBadge.setTextColor(Color.rgb(220, 230, 245));
            durBadge.setBackground(pillBg(Color.argb(190, 20, 25, 40), 0, 6));
            FrameLayout.LayoutParams dbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            dbLp.setMargins(0, dp(8), dp(8), 0);
            thumbBox.addView(durBadge, dbLp);
        }

        // Icono flotante Play ▶ centrado
        TextView centerPlay = new TextView(activity);
        centerPlay.setText(" ▶ ");
        centerPlay.setTextSize(16);
        centerPlay.setTextColor(Color.WHITE);
        centerPlay.setGravity(Gravity.CENTER);
        centerPlay.setBackground(pillBg(Color.argb(180, 129, 107, 245), 0, 20));
        FrameLayout.LayoutParams cplp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER);
        thumbBox.addView(centerPlay, cplp);

        String playLabel = entry.title + " · T" + seasonNum + " E" + ep.episode + " · " + ep.title;
        String epId = entry.title + " · T" + seasonNum + " E" + ep.episode;
        boolean isEpWatched = PlaybackEngine.isWatched(activity, epId) || PlaybackEngine.isWatched(activity, playLabel);
        PlaybackEngine.PlaybackProgress progress = PlaybackEngine.getProgress(activity, epId);
        int pct = progress != null ? progress.getPercentage() : 0;

        // Si ya está visto: badge verde en esquina inferior izquierda
        if (isEpWatched) {
            TextView watchedBadge = new TextView(activity);
            watchedBadge.setText(" ✓ Visto ");
            watchedBadge.setTextSize(10);
            watchedBadge.setTypeface(null, Typeface.BOLD);
            watchedBadge.setTextColor(Color.rgb(18, 48, 28));
            watchedBadge.setBackground(pillBg(Color.rgb(74, 222, 128), 0, 4));
            FrameLayout.LayoutParams wbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            wbLp.setMargins(dp(8), 0, 0, dp(8));
            thumbBox.addView(watchedBadge, wbLp);
        } else if (pct > 0) {
            // Barra de progreso de reproducción en la base de la miniatura
            FrameLayout progTrack = new FrameLayout(activity);
            progTrack.setBackgroundColor(Color.argb(180, 20, 20, 25));
            FrameLayout.LayoutParams trackLp = new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM);
            thumbBox.addView(progTrack, trackLp);

            View progFill = new View(activity);
            progFill.setBackgroundColor(Color.rgb(229, 9, 20)); // Rojo Netflix/Vyse
            int fillW = Math.max(dp(4), (cardW * pct) / 100);
            progTrack.addView(progFill, new FrameLayout.LayoutParams(fillW, -1));
        }

        card.addView(thumbBox, new LinearLayout.LayoutParams(-1, thumbH));

        // Metadatos y texto debajo de la miniatura
        LinearLayout infoBox = new LinearLayout(activity);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.addView(infoBox, new LinearLayout.LayoutParams(-1, -2));

        TextView epTitle = new TextView(activity);
        String epCleanTitle = (ep.title != null && !ep.title.trim().isEmpty()
                && !"null".equalsIgnoreCase(ep.title.trim()))
                        ? ep.title.trim()
                        : ("Episodio " + ep.episode);
        String displayTitle = epCleanTitle.toLowerCase(Locale.ROOT).startsWith("episodio " + ep.episode)
                || epCleanTitle.toLowerCase(Locale.ROOT).startsWith("capítulo " + ep.episode)
                || epCleanTitle.toLowerCase(Locale.ROOT).startsWith("capitulo " + ep.episode)
                || epCleanTitle.startsWith(ep.episode + ".")
                        ? epCleanTitle
                        : (ep.episode + ". " + epCleanTitle);
        epTitle.setText(displayTitle);
        epTitle.setTextSize(14);
        epTitle.setTextColor(isEpWatched ? Color.rgb(120, 220, 160) : Color.WHITE);
        epTitle.setTypeface(null, Typeface.BOLD);
        epTitle.setMaxLines(2);
        epTitle.setEllipsize(TextUtils.TruncateAt.END);
        infoBox.addView(epTitle);

        String dateStr = (ep.airDate != null && !ep.airDate.isEmpty()) ? ep.airDate : "";
        if (!dateStr.isEmpty() || ep.runtime > 0) {
            TextView metaSub = new TextView(activity);
            String sub = (!dateStr.isEmpty() ? dateStr : "") + (ep.runtime > 0 ? "  ·  " + ep.runtime + " min" : "");
            metaSub.setText(sub);
            metaSub.setTextSize(11);
            metaSub.setTextColor(Color.rgb(160, 175, 200));
            metaSub.setPadding(0, dp(3), 0, dp(3));
            infoBox.addView(metaSub);
        }

        String syn = (ep.overview != null && !ep.overview.isEmpty() && !"null".equalsIgnoreCase(ep.overview.trim()))
                ? ep.overview.trim()
                : ("Capítulo " + ep.episode + " de la temporada " + seasonNum + " de " + entry.title + ".");
        TextView epSyn = new TextView(activity);
        epSyn.setText(syn);
        epSyn.setTextSize(12);
        epSyn.setTextColor(Color.rgb(170, 182, 202));
        epSyn.setMaxLines(2);
        epSyn.setEllipsize(TextUtils.TruncateAt.END);
        infoBox.addView(epSyn);

        // Fila de acciones al pie de la tarjeta: Botón Play y botón Descargar
        LinearLayout actionsRow = new LinearLayout(activity);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        actionsRow.setPadding(0, dp(8), 0, 0);
        infoBox.addView(actionsRow, new LinearLayout.LayoutParams(-1, -2));

        TextView btnPlayText = new TextView(activity);
        btnPlayText.setText("▶ Ver ahora");
        btnPlayText.setTextSize(12);
        btnPlayText.setTextColor(Color.rgb(200, 220, 255));
        actionsRow.addView(btnPlayText, new LinearLayout.LayoutParams(0, -2, 1));

        Button epDlBtn = new Button(activity);
        epDlBtn.setText("⬇");
        epDlBtn.setTextSize(12);
        epDlBtn.setTextColor(Color.WHITE);
        epDlBtn.setFocusable(true);
        epDlBtn.setContentDescription("Descargar capítulo");
        epDlBtn.setBackground(pillBg(Color.rgb(36, 50, 78), Color.rgb(65, 85, 130), 8));
        epDlBtn.setOnClickListener(v -> host.download(entry, seasonNum, ep.episode, playLabel));
        actionsRow.addView(epDlBtn, new LinearLayout.LayoutParams(dp(36), dp(36)));

        card.setOnClickListener(v -> host.play(entry, seasonNum, ep.episode, playLabel));

        card.setOnFocusChangeListener((v, focused) -> {
            card.setBackground(pillBg(
                    focused ? Color.rgb(38, 48, 76) : cardDark,
                    focused ? Color.WHITE : Color.rgb(48, 58, 82),
                    16));
            if (focused) {
                card.setScaleX(1.03f);
                card.setScaleY(1.03f);
                card.setElevation(dp(8));
            } else {
                card.setScaleX(1.0f);
                card.setScaleY(1.0f);
                card.setElevation(0);
            }
        });

        return card;
    }

    private View createActorCard(ZappCatalogEngine.ActorItem actor, CatalogData.Entry fromEntry) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(8, 8, 8, 10);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(pillBg(cardDark, Color.rgb(52, 62, 88), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(148, 224);
        lp.setMargins(0, 0, 14, 4);
        card.setLayoutParams(lp);

        FrameLayout photoBox = new FrameLayout(activity);
        photoBox.setBackground(pillBg(Color.rgb(34, 42, 62), Color.rgb(75, 88, 120), 12));
        photoBox.setClipToOutline(true);

        String initials = actor.name.length() >= 2 ? actor.name.substring(0, 2).toUpperCase() : "★";
        TextView initView = new TextView(activity);
        initView.setText(initials);
        initView.setTextSize(22);
        initView.setTextColor(Color.rgb(190, 205, 230));
        initView.setTypeface(null, Typeface.BOLD);
        initView.setGravity(Gravity.CENTER);
        photoBox.addView(initView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        ImageView photo = new ImageView(activity);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoBox.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        loadPoster(activity, photo, actor.photoUrl);
        card.addView(photoBox, new LinearLayout.LayoutParams(128, 142));

        TextView nameView = new TextView(activity);
        nameView.setText(actor.name);
        nameView.setTextSize(13);
        nameView.setTextColor(Color.WHITE);
        nameView.setTypeface(null, Typeface.BOLD);
        nameView.setGravity(Gravity.CENTER);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setPadding(2, 6, 2, 0);
        card.addView(nameView, new LinearLayout.LayoutParams(-1, -2));

        TextView roleView = new TextView(activity);
        roleView.setText(actor.role != null && !actor.role.isEmpty() ? actor.role : "Ver filmografía");
        roleView.setTextSize(11);
        roleView.setTextColor(Color.rgb(175, 190, 215));
        roleView.setGravity(Gravity.CENTER);
        roleView.setSingleLine(true);
        roleView.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(roleView, new LinearLayout.LayoutParams(-1, -2));

        card.setOnClickListener(v -> showActorSheet(actor, fromEntry));
        card.setOnFocusChangeListener((v, focused) -> {
            card.setBackground(pillBg(
                    focused ? Color.rgb(44, 54, 86) : cardDark,
                    focused ? Color.rgb(245, 197, 66) : Color.rgb(52, 62, 88),
                    14));
            card.animate().scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f).setDuration(130).start();
        });
        return card;
    }

    /**
     * Ficha Individual de Actor (estilo Zapp TV PersonActivity / PersonInfoTemplate
     * + Lunified PeopleTvFragment).
     */
    public void showActorSheet(ZappCatalogEngine.ActorItem actor, CatalogData.Entry returnToEntry) {
        setHeaderControlsVisible(false);
        if (returnToEntry != null) {
            state.backStack.push(() -> detail(returnToEntry));
        }
        state.selectedActor = actor;
        final int token = ++generation;
        if (pending != null)
            pending.cancel(true);
        results.removeAllViews();
        message.setText("");

        LinearLayout topNav = row();
        topNav.setGravity(Gravity.CENTER_VERTICAL);
        Button backBtn = button(topNav, "←  Volver", () -> {
            if (!state.backStack.isEmpty())
                state.backStack.pop().run();
            else if (state.selected != null)
                detail(state.selected);
            else
                catalog();
        }, 190);
        TextView sectionTag = new TextView(activity);
        sectionTag.setText("FICHA INDIVIDUAL DE ACTOR / ACTRIZ  ·  ZAPP TV");
        sectionTag.setTextSize(13);
        sectionTag.setTextColor(Color.rgb(245, 197, 66));
        sectionTag.setTypeface(null, Typeface.BOLD);
        sectionTag.setPadding(16, 6, 16, 6);
        topNav.addView(sectionTag);
        results.addView(topNav);

        // Cabecera biográfica del actor
        LinearLayout bioCard = new LinearLayout(activity);
        bioCard.setOrientation(LinearLayout.HORIZONTAL);
        bioCard.setGravity(Gravity.CENTER_VERTICAL);
        bioCard.setPadding(22, 18, 22, 18);
        bioCard.setBackground(pillBg(Color.rgb(20, 26, 40), Color.rgb(60, 74, 108), 18));
        LinearLayout.LayoutParams bioLp = new LinearLayout.LayoutParams(-1, -2);
        bioLp.setMargins(0, 8, 16, 18);
        results.addView(bioCard, bioLp);

        FrameLayout avatarBox = new FrameLayout(activity);
        avatarBox.setBackground(pillBg(Color.rgb(34, 42, 62), Color.rgb(245, 197, 66), 16));
        avatarBox.setClipToOutline(true);
        ImageView avatarImg = new ImageView(activity);
        avatarImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarBox.addView(avatarImg, new FrameLayout.LayoutParams(-1, -1));
        loadPoster(activity, avatarImg, actor.photoUrl);
        bioCard.addView(avatarBox, new LinearLayout.LayoutParams(165, 215));

        LinearLayout actorInfo = new LinearLayout(activity);
        actorInfo.setOrientation(LinearLayout.VERTICAL);
        actorInfo.setPadding(24, 4, 8, 4);
        bioCard.addView(actorInfo, new LinearLayout.LayoutParams(0, -2, 1));

        TextView actorName = new TextView(activity);
        actorName.setText(actor.name);
        actorName.setTextSize(26);
        actorName.setTextColor(Color.WHITE);
        actorName.setTypeface(null, Typeface.BOLD);
        actorInfo.addView(actorName);

        if (actor.role != null && !actor.role.isEmpty()) {
            TextView roleTxt = new TextView(activity);
            roleTxt.setText("Personaje destacado: " + actor.role);
            roleTxt.setTextSize(15);
            roleTxt.setTextColor(Color.rgb(245, 197, 66));
            roleTxt.setPadding(0, 4, 0, 4);
            actorInfo.addView(roleTxt);
        }

        final TextView metaBio = new TextView(activity);
        metaBio.setText("Consultando datos biográficos y filmografía completa...");
        metaBio.setTextSize(14);
        metaBio.setTextColor(Color.rgb(190, 205, 228));
        metaBio.setPadding(0, 6, 0, 6);
        actorInfo.addView(metaBio);

        TextView worksHeader = new TextView(activity);
        worksHeader.setText("PELÍCULAS Y SERIES DE " + actor.name.toUpperCase());
        worksHeader.setTextSize(17);
        worksHeader.setTextColor(Color.WHITE);
        worksHeader.setTypeface(null, Typeface.BOLD);
        worksHeader.setPadding(4, 8, 4, 10);
        results.addView(worksHeader);

        final LinearLayout worksContainer = new LinearLayout(activity);
        worksContainer.setOrientation(LinearLayout.VERTICAL);
        results.addView(worksContainer);
        backBtn.requestFocus();

        NETWORK.submit(() -> {
            final ZappCatalogEngine.ActorProfile profile = ZappCatalogEngine.fetchActorProfile(actor);
            activity.runOnUiThread(() -> {
                if (!current(token))
                    return;
                StringBuilder sb = new StringBuilder();
                if (profile.actor.country != null && !profile.actor.country.isEmpty()) {
                    sb.append("País: ").append(profile.actor.country).append("   ·   ");
                }
                if (profile.actor.birthday != null && !profile.actor.birthday.isEmpty()) {
                    sb.append("Nacimiento: ").append(profile.actor.birthday).append("   ·   ");
                }
                sb.append(profile.works.size()).append(" títulos disponibles en catálogo");
                metaBio.setText(sb.toString());

                if (profile.works.isEmpty()) {
                    worksContainer.addView(label("No se encontraron otras obras registradas para este actor.", 16));
                    return;
                }
                int columns = activity.getResources().getDisplayMetrics().widthPixels >= 1100 ? 5 : 3;
                int availWidth = Math.max(700, activity.getResources().getDisplayMetrics().widthPixels - 210);
                int size = (availWidth - (columns - 1) * 18) / columns;
                GridLayout grid = new GridLayout(activity);
                grid.setColumnCount(columns);
                worksContainer.addView(grid);
                for (CatalogData.Entry work : profile.works) {
                    card(grid, work, size);
                }
            });
        });
    }

    private TextView addBadge(LinearLayout row, String textVal, int bgColor, int textColor) {
        TextView badge = new TextView(activity);
        badge.setText(textVal);
        badge.setTextSize(12);
        badge.setTextColor(textColor);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setPadding(12, 5, 12, 5);
        badge.setBackground(pillBg(bgColor, 0, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, 0, 10, 0);
        row.addView(badge, lp);
        return badge;
    }

    private void updateFavButtonStyle(Button btn, boolean isFav) {
        updateFavButtonStyle(btn, isFav, btn.isFocused());
    }

    private void updateFavButtonStyle(Button btn, boolean isFav, boolean focused) {
        btn.setText(isFav ? "❤️   En Favoritos" : "🤍   Agregar a Favoritos");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(15);
        btn.setAllCaps(false);
        int fill = isFav ? Color.rgb(175, 28, 62) : panel;
        if (focused)
            fill = isFav ? Color.rgb(210, 38, 78) : violet;
        btn.setBackground(pillBg(fill, focused ? Color.WHITE : Color.rgb(90, 102, 138), 14));
    }

    private void updateWatchLaterButtonStyle(Button btn, boolean isWl) {
        updateWatchLaterButtonStyle(btn, isWl, btn.isFocused());
    }

    private void updateWatchLaterButtonStyle(Button btn, boolean isWl, boolean focused) {
        btn.setText(isWl ? "🔖   En Ver más tarde" : "📑   Ver más tarde");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(15);
        btn.setAllCaps(false);
        int fill = isWl ? Color.rgb(38, 110, 175) : panel;
        if (focused)
            fill = isWl ? Color.rgb(48, 140, 220) : violet;
        btn.setBackground(pillBg(fill, focused ? Color.WHITE : Color.rgb(90, 102, 138), 14));
    }

    public boolean back() {
        if (!state.backStack.isEmpty()) {
            state.backStack.pop().run();
            return true;
        }
        if (state.selectedActor != null) {
            state.selectedActor = null;
            if (state.selected != null)
                detail(state.selected);
            else
                catalog();
            return true;
        }
        if (state.selected != null) {
            state.selected = null;
            catalog();
            return true;
        }
        return false;
    }

    public void dispose() {
        disposed = true;
        ++generation;
        if (pending != null)
            pending.cancel(true);
    }
}
