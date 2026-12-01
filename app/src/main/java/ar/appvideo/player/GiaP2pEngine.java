package ar.appvideo.player;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.TransferListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extractor y puente de transporte P2P-HLS para señales de p2p.gia.tv / p2p.giatvcdn.com.
 * Resuelve embeds P2PPlayer / window.P2P_SITE y opcionalmente enruta segmentos HLS vía WebView
 * (assets/gia/transport.html) con fallback transparente a HTTP directo si P2P no responde.
 */
public final class GiaP2pEngine {

    private static final String TAG = "GiaP2pEngine";
    public static final String DEFAULT_CDN_ORIGIN = "https://p2p.giatvcdn.com";
    private static final String CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private static final Pattern P2P_SITE_PATTERN =
            Pattern.compile("window\\.P2P_SITE\\s*=\\s*(\\{[^;]+\\})\\s*;");
    private static final Pattern P2P_PLAYER_SRC_PATTERN =
            Pattern.compile("P2PPlayer\\.create\\(\\{\\s*mode:\\s*'player',\\s*src:\\s*(\"((?:\\\\.|[^\"\\\\])*)\")");
    private static final Pattern GENERIC_M3U8_PATTERN =
            Pattern.compile("(https?://[^\\s\"'<>\\\\]+\\.m3u8(?:[?#][^\\s\"'<>\\\\]*)?)", Pattern.CASE_INSENSITIVE);

    private static final ConcurrentHashMap<String, GiaConfig> CONFIG_CACHE = new ConcurrentHashMap<>();
    private static volatile GiaP2pBridge activeBridge = null;

    private GiaP2pEngine() {
    }

    public static final class GiaConfig {
        public final String streamUrl;
        public final String swarmId;
        public final String origin;
        public final String iceServersJson;
        public final String embedUrl;

        public GiaConfig(String streamUrl, String swarmId, String origin, String iceServersJson, String embedUrl) {
            this.streamUrl = streamUrl;
            this.swarmId = swarmId != null ? swarmId : "";
            this.origin = (origin != null && !origin.isEmpty()) ? origin : DEFAULT_CDN_ORIGIN;
            this.iceServersJson = (iceServersJson != null && !iceServersJson.isEmpty()) ? iceServersJson : "[]";
            this.embedUrl = embedUrl != null ? embedUrl : "";
        }
    }

    public static boolean isGiaUrl(@Nullable String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) {
            return false;
        }
        try {
            URL u = new URL(rawUrl);
            String host = u.getHost().toLowerCase(Locale.ROOT);
            return host.equals("p2p.gia.tv")
                    || host.endsWith(".p2p.gia.tv")
                    || host.equals("p2p.giatvcdn.com")
                    || host.endsWith(".p2p.giatvcdn.com")
                    || host.endsWith(".gia.tv");
        } catch (Exception ignored) {
            String low = rawUrl.toLowerCase(Locale.ROOT);
            return low.contains("p2p.gia.tv") || low.contains("p2p.giatvcdn.com");
        }
    }

    public static boolean isP2pActiveForUrl(@Nullable String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        return CONFIG_CACHE.containsKey(url) || isGiaUrl(url);
    }

    /**
     * Resuelve un enlace de p2p.gia.tv / p2p.giatvcdn.com obteniendo el .m3u8 real y la
     * configuración P2P (swarmId, origin, iceServers), aplicando los headers necesarios.
     */
    @Nullable
    public static String resolve(String rawUrl, @Nullable Map<String, String> outHeaders) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return null;
        }
        String url = rawUrl.trim();
        if (url.startsWith("http://") && isGiaUrl(url)) {
            url = "https://" + url.substring(7);
        }

        // Si ya es un playlist .m3u8 directo de Gia, agregar headers y devolver
        if (url.contains(".m3u8")) {
            applyGiaHeaders(DEFAULT_CDN_ORIGIN, outHeaders);
            if (!CONFIG_CACHE.containsKey(url)) {
                CONFIG_CACHE.put(url, new GiaConfig(url, deriveSwarmId(url), DEFAULT_CDN_ORIGIN, "[]", url));
            }
            return url;
        }

        try {
            URL parsed = new URL(url);
            String pageOrigin = parsed.getProtocol() + "://" + parsed.getAuthority();
            String html = fetchText(url, pageOrigin + "/", pageOrigin);
            if (html == null || html.isEmpty()) {
                return null;
            }

            String swarmId = "";
            String origin = DEFAULT_CDN_ORIGIN;
            String iceServersJson = "[]";

            Matcher mSite = P2P_SITE_PATTERN.matcher(html);
            if (mSite.find()) {
                try {
                    JSONObject siteJson = new JSONObject(mSite.group(1));
                    String o = siteJson.optString("origin", "").trim();
                    if (o.startsWith("https://")) {
                        origin = o.replaceAll("/+$", "");
                    }
                    swarmId = siteJson.optString("swarmId", "").trim();
                    JSONArray ice = siteJson.optJSONArray("iceServers");
                    if (ice != null) {
                        iceServersJson = ice.toString();
                    }
                } catch (Exception ex) {
                    Log.w(TAG, "No se pudo parsear window.P2P_SITE: " + ex.getMessage());
                }
            }

            String streamUrl = null;
            Matcher mPlayer = P2P_PLAYER_SRC_PATTERN.matcher(html);
            if (mPlayer.find()) {
                streamUrl = unescapeJsonString(mPlayer.group(1));
            }
            if (streamUrl == null || streamUrl.isEmpty()) {
                Matcher mHls = GENERIC_M3U8_PATTERN.matcher(html);
                if (mHls.find()) {
                    streamUrl = mHls.group(1).replace("\\/", "/");
                }
            }
            if (streamUrl == null || streamUrl.isEmpty()) {
                return null;
            }

            if (streamUrl.startsWith("//")) {
                streamUrl = "https:" + streamUrl;
            } else if (streamUrl.startsWith("/")) {
                streamUrl = pageOrigin + streamUrl;
            }
            if (swarmId.isEmpty()) {
                swarmId = deriveSwarmId(streamUrl);
            }

            // Si la página tenía un origin propio válido para CDN, respetarlo
            if (!origin.startsWith("https://")) {
                origin = DEFAULT_CDN_ORIGIN;
            }

            GiaConfig cfg = new GiaConfig(streamUrl, swarmId, origin, iceServersJson, url);
            CONFIG_CACHE.put(streamUrl, cfg);
            CONFIG_CACHE.put(url, cfg);
            applyGiaHeaders(origin, outHeaders);
            Log.i(TAG, "Resuelto Gia P2P-HLS: " + streamUrl + " (swarm=" + swarmId + ", origin=" + origin + ")");
            return streamUrl;
        } catch (Exception e) {
            Log.w(TAG, "Error resolviendo enlace Gia P2P (" + url + "): " + e.getMessage());
            return null;
        }
    }

    public static void applyGiaHeaders(@Nullable String origin, @Nullable Map<String, String> outHeaders) {
        if (outHeaders == null) {
            return;
        }
        String safeOrigin = (origin != null && origin.startsWith("http"))
                ? origin.replaceAll("/+$", "")
                : DEFAULT_CDN_ORIGIN;
        outHeaders.put("Origin", safeOrigin);
        outHeaders.put("Referer", safeOrigin + "/");
        if (!outHeaders.containsKey("User-Agent")) {
            outHeaders.put("User-Agent", CHROME_UA);
        }
    }

    /**
     * Devuelve un DataSource.Factory adecuado para la URL:
     * - Si es un stream Gia P2P-HLS, activa el puente WebView P2P con fallback HTTP automático.
     * - En cualquier otro caso, devuelve DefaultDataSource.Factory (soporta HTTP/HTTPS y file:// offline).
     */
    public static DataSource.Factory createDataSourceFactory(
            Context context,
            DefaultHttpDataSource.Factory httpFactory,
            @Nullable String url) {
        Context appCtx = context.getApplicationContext();
        if (url != null && isP2pActiveForUrl(url)) {
            GiaConfig cfg = CONFIG_CACHE.get(url);
            if (cfg == null) {
                cfg = new GiaConfig(url, deriveSwarmId(url), DEFAULT_CDN_ORIGIN, "[]", url);
            }
            releaseActiveBridge();
            GiaP2pBridge bridge = new GiaP2pBridge(appCtx, cfg);
            activeBridge = bridge;
            bridge.startAsync();
            final GiaP2pBridge boundBridge = bridge;
            return () -> new GiaP2pDataSource(boundBridge, httpFactory.createDataSource());
        }
        return new DefaultDataSource.Factory(appCtx, httpFactory);
    }

    public static void releaseActiveBridge() {
        GiaP2pBridge b = activeBridge;
        activeBridge = null;
        if (b != null) {
            b.release();
        }
    }

    private static String deriveSwarmId(String url) {
        try {
            URL u = new URL(url);
            String path = u.getPath();
            if (path != null && !path.isEmpty()) {
                return path.replaceAll("^/+", "").replaceAll("\\.m3u8.*$", "");
            }
        } catch (Exception ignored) {
        }
        return "gia-live";
    }

    private static String unescapeJsonString(String quotedJsonString) {
        try {
            return new JSONArray("[" + quotedJsonString + "]").getString(0);
        } catch (Exception ignored) {
            if (quotedJsonString.length() >= 2
                    && quotedJsonString.startsWith("\"")
                    && quotedJsonString.endsWith("\"")) {
                return quotedJsonString.substring(1, quotedJsonString.length() - 1).replace("\\/", "/");
            }
            return quotedJsonString;
        }
    }

    private static String fetchText(String urlStr, String referer, String origin) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", CHROME_UA);
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        if (referer != null) conn.setRequestProperty("Referer", referer);
        if (origin != null) conn.setRequestProperty("Origin", origin);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                return sb.toString();
            }
        } finally {
            conn.disconnect();
        }
    }

    /**
     * Puente WebView que ejecuta assets/gia/transport.html sobre el origen de p2p.giatvcdn.com
     * para descargar fragmentos HLS por WebRTC P2P.
     */
    private static final class GiaP2pBridge {
        private final Context appContext;
        private final GiaConfig config;
        private final Handler mainHandler = new Handler(Looper.getMainLooper());
        private final AtomicInteger jobSeq = new AtomicInteger(1);
        private final CountDownLatch readyLatch = new CountDownLatch(1);
        private volatile WebView webView;
        private volatile boolean ready = false;
        private volatile boolean released = false;

        GiaP2pBridge(Context appContext, GiaConfig config) {
            this.appContext = appContext;
            this.config = config;
        }

        void startAsync() {
            mainHandler.post(() -> {
                if (released) return;
                try {
                    String html = readAssetHtml(appContext, "gia/transport.html");
                    if (html == null || html.isEmpty()) {
                        readyLatch.countDown();
                        return;
                    }
                    WebView wv = new WebView(appContext);
                    WebSettings ws = wv.getSettings();
                    ws.setJavaScriptEnabled(true);
                    ws.setDomStorageEnabled(true);
                    ws.setUserAgentString(CHROME_UA);
                    ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            if (released || ready) return;
                            String js = "try{if(typeof P2PHls!=='undefined'){start("
                                    + JSONObject.quote(config.streamUrl) + ","
                                    + JSONObject.quote(config.swarmId) + ","
                                    + config.iceServersJson
                                    + ");'ok'}else{'no_lib'}}catch(e){'err:'+e}";
                            view.evaluateJavascript(js, val -> {
                                if (val != null && val.contains("ok")) {
                                    ready = true;
                                    Log.i(TAG, "Puente WebView P2P-HLS iniciado para " + config.origin);
                                } else {
                                    Log.w(TAG, "P2P-HLS no disponible en WebView (" + val + "), se usará HTTP directo");
                                }
                                readyLatch.countDown();
                            });
                        }
                    });
                    webView = wv;
                    wv.loadDataWithBaseURL(config.origin + "/", html, "text/html", "UTF-8", null);
                } catch (Throwable t) {
                    Log.w(TAG, "No se pudo inicializar WebView P2P-HLS: " + t.getMessage());
                    readyLatch.countDown();
                }
            });
        }

        @Nullable
        byte[] fetchSegment(String segUrl, long rangeStart, long rangeEnd) {
            if (released) return null;
            if (!ready) {
                try {
                    readyLatch.await(1800, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
            if (!ready || released || webView == null) return null;

            final int id = jobSeq.getAndIncrement();
            long endArg = rangeEnd > 0 ? rangeEnd : -1;
            String reqJs = "requestSegment(" + id + "," + JSONObject.quote(segUrl) + ","
                    + Math.max(0, rangeStart) + "," + endArg + ",8000);true";
            if (evalSync(reqJs, 1200) == null) {
                return null;
            }

            try {
                long deadline = System.currentTimeMillis() + 5500;
                int totalLen = -1;
                while (System.currentTimeMillis() < deadline && !released) {
                    String status = evalSync("(jobs.get(" + id + ")||{}).status", 800);
                    if (status == null || "failed".equals(status) || "null".equals(status)) {
                        return null;
                    }
                    if (!"pending".equals(status)) {
                        String[] parts = status.split(",");
                        if (parts.length >= 2) {
                            totalLen = Integer.parseInt(parts[1].trim());
                            break;
                        }
                        return null;
                    }
                    try {
                        Thread.sleep(60);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                }
                if (totalLen <= 0 || totalLen > 16 * 1024 * 1024 || released) {
                    return null;
                }

                ByteArrayOutputStream out = new ByteArrayOutputStream(totalLen);
                int offset = 0;
                while (offset < totalLen && !released) {
                    String b64 = evalSync("readChunk(" + id + "," + offset + ")", 1500);
                    if (b64 == null || b64.isEmpty()) {
                        return null;
                    }
                    byte[] chunk = Base64.decode(b64, Base64.DEFAULT);
                    if (chunk.length == 0) break;
                    out.write(chunk);
                    offset += chunk.length;
                }
                return out.size() > 0 ? out.toByteArray() : null;
            } catch (Exception e) {
                Log.w(TAG, "Fallback HTTP tras fallo P2P en segmento: " + e.getMessage());
                return null;
            } finally {
                final int relId = id;
                mainHandler.post(() -> {
                    WebView wv = webView;
                    if (wv != null && !released) {
                        try {
                            wv.evaluateJavascript("releaseJob(" + relId + ");", null);
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }

        @Nullable
        private String evalSync(String js, long timeoutMs) {
            if (released || webView == null) return null;
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<String> ref = new AtomicReference<>(null);
            mainHandler.post(() -> {
                WebView wv = webView;
                if (wv == null || released) {
                    latch.countDown();
                    return;
                }
                try {
                    wv.evaluateJavascript(js, value -> {
                        ref.set(cleanJsValue(value));
                        latch.countDown();
                    });
                } catch (Exception e) {
                    latch.countDown();
                }
            });
            try {
                if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                    return null;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
            return ref.get();
        }

        void release() {
            released = true;
            ready = false;
            readyLatch.countDown();
            mainHandler.post(() -> {
                WebView wv = webView;
                webView = null;
                if (wv != null) {
                    try {
                        wv.stopLoading();
                        wv.loadUrl("about:blank");
                        wv.destroy();
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        @Nullable
        private static String cleanJsValue(@Nullable String raw) {
            if (raw == null || "null".equals(raw) || "undefined".equals(raw)) {
                return null;
            }
            if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
                return unescapeJsonString(raw);
            }
            return raw;
        }

        @Nullable
        private static String readAssetHtml(Context ctx, String path) {
            try (InputStream is = ctx.getAssets().open(path);
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[2048];
                int r;
                while ((r = is.read(buf)) != -1) {
                    baos.write(buf, 0, r);
                }
                return new String(baos.toByteArray(), StandardCharsets.UTF_8);
            } catch (Exception e) {
                Log.w(TAG, "No se pudo leer asset " + path + ": " + e.getMessage());
                return null;
            }
        }
    }

    /**
     * DataSource híbrido: intenta descargar segmentos multimedia vía P2P-HLS y, ante cualquier
     * fallo o para playlists .m3u8, delega de forma transparente al HttpDataSource nativo.
     */
    private static final class GiaP2pDataSource implements DataSource {
        private final GiaP2pBridge bridge;
        private final DataSource fallbackHttp;
        private byte[] p2pBytes = null;
        private int p2pPos = 0;
        private Uri currentUri = null;
        private boolean usingHttp = false;

        GiaP2pDataSource(GiaP2pBridge bridge, DataSource fallbackHttp) {
            this.bridge = bridge;
            this.fallbackHttp = fallbackHttp;
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {
            fallbackHttp.addTransferListener(transferListener);
        }

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            currentUri = dataSpec.uri;
            p2pBytes = null;
            p2pPos = 0;
            usingHttp = false;

            String urlStr = dataSpec.uri != null ? dataSpec.uri.toString() : "";
            String low = urlStr.toLowerCase(Locale.ROOT);
            boolean isMediaSegment = !low.contains(".m3u8")
                    && !low.contains(".key")
                    && (low.contains(".ts") || low.contains(".m4s") || low.contains(".aac") || low.contains(".mp4") || low.contains("/seg"));

            if (isMediaSegment && bridge != null) {
                long start = dataSpec.position > 0 ? dataSpec.position : 0;
                long end = (dataSpec.length != C.LENGTH_UNSET && dataSpec.length > 0)
                        ? (start + dataSpec.length - 1) : -1;
                byte[] bytes = bridge.fetchSegment(urlStr, start, end);
                if (bytes != null && bytes.length > 0) {
                    p2pBytes = bytes;
                    p2pPos = 0;
                    return bytes.length;
                }
            }

            usingHttp = true;
            return fallbackHttp.open(dataSpec);
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (usingHttp) {
                return fallbackHttp.read(buffer, offset, length);
            }
            if (p2pBytes == null || p2pPos >= p2pBytes.length) {
                return C.RESULT_END_OF_INPUT;
            }
            int toRead = Math.min(length, p2pBytes.length - p2pPos);
            System.arraycopy(p2pBytes, p2pPos, buffer, offset, toRead);
            p2pPos += toRead;
            return toRead;
        }

        @Nullable
        @Override
        public Uri getUri() {
            return usingHttp ? fallbackHttp.getUri() : currentUri;
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return usingHttp ? fallbackHttp.getResponseHeaders() : Collections.emptyMap();
        }

        @Override
        public void close() throws IOException {
            p2pBytes = null;
            p2pPos = 0;
            if (usingHttp) {
                usingHttp = false;
                fallbackHttp.close();
            }
        }
    }
}
