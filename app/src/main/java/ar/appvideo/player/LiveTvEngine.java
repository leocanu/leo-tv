package ar.appvideo.player;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LiveTvEngine {
    private static final String PREF_NAME = "leo_tv_live_data";
    private static final String KEY_FAVS = "tv_favs_json";
    private static final String KEY_RECENTS = "tv_recents_json";

    public static final class LiveChannel {
        public final String id;
        public final String name;
        public final String category;
        public final String streamUrl;
        public final String backupUrl;
        public final String logoUrl;
        public final String quality;
        public final String epgTitle;
        public final String epgNext;

        public LiveChannel(String id, String name, String category, String streamUrl, String backupUrl, String logoUrl,
                String quality, String epgTitle, String epgNext) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.streamUrl = streamUrl;
            this.backupUrl = backupUrl;
            this.logoUrl = logoUrl != null ? logoUrl : "";
            this.quality = quality != null ? quality : "HD";
            this.epgTitle = epgTitle != null ? epgTitle : "Transmisión Oficial en Vivo";
            this.epgNext = epgNext != null ? epgNext : "Programación Continua 24/7";
        }

        public JSONObject toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("name", name);
                o.put("category", category);
                o.put("streamUrl", streamUrl);
                o.put("backupUrl", backupUrl);
                o.put("logoUrl", logoUrl);
                o.put("quality", quality);
                o.put("epgTitle", epgTitle);
                o.put("epgNext", epgNext);
                return o;
            } catch (Exception e) {
                return new JSONObject();
            }
        }

        public static LiveChannel fromJson(JSONObject o) {
            return new LiveChannel(
                    o.optString("id"),
                    o.optString("name", "Canal de TV"),
                    o.optString("category", "argentina"),
                    o.optString("streamUrl", ""),
                    o.optString("backupUrl", ""),
                    o.optString("logoUrl", ""),
                    o.optString("quality", "HD"),
                    o.optString("epgTitle", "En emisión"),
                    o.optString("epgNext", "Siguiente programa"));
        }
    }

    public static final class TvCategory {
        public final String id;
        public final String label;
        public final String icon;

        public TvCategory(String id, String label, String icon) {
            this.id = id;
            this.label = label;
            this.icon = icon;
        }
    }

    public static List<TvCategory> getCategories() {
        List<TvCategory> cats = new ArrayList<>();
        cats.add(new TvCategory("argentina", "🇦🇷 Argentina (Aire y Noticias)", "🇦🇷"));
        cats.add(new TvCategory("deportes", "⚽ Deportes en Directo", "⚽"));
        cats.add(new TvCategory("iptv_dazn_laliga", "🥇 España VIP & DAZN (13.830 Ch)", "🥇"));
        cats.add(new TvCategory("iptv_elmatematico", "🥈 El Matemático Deportes (9.807 Ch)", "🥈"));
        cats.add(new TvCategory("iptv_mamadas", "🥉 Dejate de Mamadas (9.876 Ch)", "🥉"));
        cats.add(new TvCategory("iptv_superxlatino", "⚽ SuperX Latino & Conmebol (2.209 Ch)", "⚽"));
        cats.add(new TvCategory("iptv_birdkick", "🥊 BirdKick Deportes & PPV (6.034 Ch)", "🥊"));
        cats.add(new TvCategory("noticias", "📰 Noticias 24/7", "📰"));
        cats.add(new TvCategory("cine", "🎬 Cine y Series", "🎬"));
        cats.add(new TvCategory("favs", "⭐ Favoritos de TV", "⭐"));
        cats.add(new TvCategory("recents", "🕒 Canales Recientes", "🕒"));
        cats.add(new TvCategory("iptv_org_ar", "🇦🇷 IPTV-org Argentina (186 Canales)", "🇦🇷"));
        cats.add(new TvCategory("tdtchannels", "🇪🇸 TDTChannels TV (574 Canales)", "🇪🇸"));
        cats.add(new TvCategory("freetv", "🌐 Free-TV Global IPTV (2.200 Canales)", "🌐"));
        cats.add(new TvCategory("iptv_org_explorer", "🌍 IPTV-org (Filtros por País y Género)", "🌍"));
        cats.add(new TvCategory("adults", "🔞 Adultos +18 (PIN Requerido)", "🔞"));
        return cats;
    }

    public static List<LiveChannel> getChannelsForCategory(Context ctx, String catId) {
        if ("favs".equals(catId)) {
            return getFavorites(ctx);
        } else if ("recents".equals(catId)) {
            return getRecents(ctx);
        } else if ("iptv_org_ar".equals(catId)) {
            return getIptvOrgArgentinaChannels(ctx);
        }
        return getPresetChannels(catId);
    }

    public static List<LiveChannel> getPresetChannels(String catId) {
        List<LiveChannel> list = new ArrayList<>();

        if ("argentina".equals(catId)) {
            list.add(new LiveChannel("ar_telefe", "Telefe (Buenos Aires)", "argentina",
                    "https://57j4mtvcjjf7siqnnvkixb5d3i0uvjei.lambda-url.us-east-1.on.aws/?stream_id=6a024684fd4ca6a938f3a118",
                    "http://45.134.141.161:2200/ARG/TELEFE_HD/tracks-v1a1/mono.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/8/80/Telefe_%282020%29.svg/500px-Telefe_%282020%29.svg.png",
                    "HD 1080p", "Telefe Noticias · En Vivo", "Ficción y Entretenimiento Familiar"));

            list.add(new LiveChannel("ar_eltrece", "El Trece (Canal 13 Artear)", "argentina",
                    "https://livetrx01.vodgc.net/eltrecetv/index.m3u8",
                    "https://live-01-01-tn.vodgc.net/eltrecetv/index.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4b/El_Trece_2016.svg/500px-El_Trece_2016.svg.png",
                    "HD 1080p", "Telenoche · Noticiero Central", "Los 8 Escalones del Millón"));

            list.add(new LiveChannel("ar_america", "América TV HD", "argentina",
                    "http://31.43.191.125:8080/vip5011768122994/95f89d016cbe/4723",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10072",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c8/Am%C3%A9rica_TV_%28Nuevo_logo_Junio_2020%29.png/500px-Am%C3%A9rica_TV_%28Nuevo_logo_Junio_2020%29.png",
                    "HD 1080p", "América Noticias · Emisión Central", "LAM / Intrusos en el Espectáculo"));

            list.add(new LiveChannel("ar_tn", "TN (Todo Noticias 24H)", "argentina",
                    "https://live-01-01-tn.vodgc.net/TN_DAI_Beta/index.m3u8",
                    "http://158.172.155.130:8000/play/a0dp/index.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4f/TN_todo_noticias_logo.svg/500px-TN_todo_noticias_logo.svg.png",
                    "HD 1080p", "TN Central · Noticias en Vivo", "Desde el Llano / La Rosca"));

            list.add(new LiveChannel("ar_c5n", "C5N (Noticias 24/7)", "argentina",
                    "http://dejatedemamadas.neospaxy.top:8080/live/2071731269309618/53fe1f9c7510/9989.m3u8",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9989",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/3/36/C5N_logo_2019.svg/500px-C5N_logo_2019.svg.png",
                    "HD 1080p", "Minuto Uno con Gustavo Sylvestre", "Sobredosis de TV"));

            list.add(new LiveChannel("ar_c26", "Canal 26 (Argentina)", "argentina",
                    "https://stream-gtlc.telecentro.net.ar/hls/canal26hls/main.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Canal_26_logo_%282022%29.svg/500px-Canal_26_logo_%282022%29.svg.png",
                    "HD 1080p", "Las Noticias de las 26 · En directo", "Resumen Internacional 24H"));

            list.add(new LiveChannel("ar_a24", "A24 Noticias", "argentina",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/490464.m3u8",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/490467.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7b/A24_logo_2021.svg/500px-A24_logo_2021.svg.png",
                    "HD 1080p", "El Noticiero de A24 · En Vivo", "Debate Abierto"));

            list.add(new LiveChannel("ar_c9", "Canal 9 (El Nueve)", "argentina",
                    "https://617c5175c970b.streamlock.net:4444/9linklivert/smil:9linkmultibr.smil/playlist.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/6/6b/El_Nueve_logo_2021.svg/500px-El_Nueve_logo_2021.svg.png",
                    "HD 720p", "Telenueve Central", "Bendita TV"));

            list.add(new LiveChannel("ar_nettv", "Net TV Argentina", "argentina",
                    "https://unlimited1-us.dps.live/nettv/nettv.smil/playlist.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7c/Net_TV_logo.svg/500px-Net_TV_logo.svg.png",
                    "HD 720p", "Entrometidos en la Tarde", "Cine Net"));

            list.add(new LiveChannel("ar_tvpublica", "TV Pública Argentina", "argentina",
                    "https://nd106.republicaservers.com/hls/c8094/index.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c2/TV_P%C3%BAblica_Argentina_%282021%29.svg/500px-TV_P%C3%BAblica_Argentina_%282021%29.svg.png",
                    "HD 1080p", "Noticias y Ficción Nacional", "Deportes y Festival País"));

            list.add(new LiveChannel("ar_telemax", "Telemax Noticias", "argentina",
                    "https://stream-gtlc.telecentro.net.ar/hls/telemaxhls/main.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b3/Telemax_Argentina_%282018%29.png/500px-Telemax_Argentina_%282018%29.png",
                    "HD 1080p", "Telemax Noticias y Actualidad", "Música y Deportes"));

            list.add(new LiveChannel("ar_perfil", "+Perfil TV", "argentina",
                    "https://unlimited1-us.dps.live/perfiltv/perfiltv.smil/perfiltv/livestream2/chunks.m3u8", "",
                    "https://i.imgur.com/3wZdPwN.png",
                    "HD 720p", "Perfil Periodismo Puro", "Noticias de Fondo"));

            list.add(new LiveChannel("ar_deportv", "DeporTV Argentina", "argentina",
                    "http://158.172.155.130:8000/play/a09y/index.m3u8", "",
                    "https://i.imgur.com/iyYLNRt.png",
                    "HD 720p", "Deporte Inclusivo y Federal", "Torneos y Magazine"));

            list.add(new LiveChannel("ar_aire", "Aire de Santa Fe HD", "argentina",
                    "https://mdstrm.com/live-stream-playlist/6931a0eb06778645348008e0.m3u8", "",
                    "https://i.imgur.com/60vSWW0.png",
                    "HD 1080p", "Ahora Vengo · Conducción en directo", "Informe Central"));

            list.add(new LiveChannel("ar_c247", "24/7 Canal de Noticias", "argentina",
                    "https://panel.host-live.com:19360/cn247tv/cn247tv.m3u8", "",
                    "https://i.imgur.com/4hDCB1M.png",
                    "SD 540p", "Noticias Federales 24 Horas", "Panorama Económico"));

            list.add(new LiveChannel("ar_5tv", "5TV Corrientes", "argentina",
                    "https://617c5175c970b.streamlock.net:4444/tvcinco/live1/playlist.m3u8", "",
                    "https://i.imgur.com/mSn7ACs.png",
                    "SD 540p", "Noticiero Regional", "Cultura y Deportes del Litoral"));

            list.add(new LiveChannel("ar_argentinisima", "Argentinísima Satelital", "argentina",
                    "https://stream1.sersat.com/hls/argentinisima.m3u8", "",
                    "https://i.imgur.com/xFgJawa.png",
                    "SD 540p", "Tradición y Música Argentina", "Folklore y Paisajes"));
        } else if ("deportes".equals(catId)) {
            list.add(new LiveChannel("dep_daznlaliga", "DAZN LaLiga HD (España)", "deportes",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/243.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/244.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0b/DAZN_logo.svg/500px-DAZN_logo.svg.png",
                    "HD 1080p", "LaLiga EA Sports · En Vivo", "Partidos y Transmisiones Exclusivas"));

            list.add(new LiveChannel("dep_mlaliga", "Movistar+ LaLiga HD", "deportes",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/252.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/253.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/ca/Movistar_Plus%2B_2021.svg/500px-Movistar_Plus%2B_2021.svg.png",
                    "HD 1080p", "LaLiga Santander & El Partidazo", "Estudio Estadio y Previa"));

            list.add(new LiveChannel("dep_daznf1", "DAZN F1 HD (Fórmula 1)", "deportes",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/56469.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/97147.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/3/33/F1.svg/500px-F1.svg.png",
                    "HD 1080p", "Fórmula 1 · GP y Entrenamientos", "Carreras en Directo y Rueda de Prensa"));

            list.add(new LiveChannel("dep_copadelrey", "Movistar+ Copa del Rey", "deportes",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/130169.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/ca/Movistar_Plus%2B_2021.svg/500px-Movistar_Plus%2B_2021.svg.png",
                    "HD 1080p", "Copa del Rey & Eliminatorias", "Fútbol Español en Vivo"));

            list.add(new LiveChannel("dep_tyc", "TyC Sports HD", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9979",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/327918.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/5/54/TyC_Sports_logo.svg/500px-TyC_Sports_logo.svg.png",
                    "HD 1080p", "Sportia Noticiero & Fútbol de Primera", "Copa Argentina y Polideportivo"));

            list.add(new LiveChannel("dep_espnpremium", "ESPN Premium (Fútbol Argentino)", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/52470",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/564194.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/2/2f/ESPN_wordmark.svg/500px-ESPN_wordmark.svg.png",
                    "HD 1080p", "Liga Profesional de Fútbol AFA", "Partidos en Directo & Pasión"));

            list.add(new LiveChannel("dep_tntsports", "TNT Sports Argentina", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9980",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10059",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/d/d3/TNT_Sports_2021_logo.svg/500px-TNT_Sports_2021_logo.svg.png",
                    "HD 1080p", "Liga Profesional & Todos Al Gol", "Fútbol en Directo"));

            list.add(new LiveChannel("dep_foxsports1", "Fox Sports 1 HD", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9982",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/564189.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4b/Fox_Sports_logo.svg/500px-Fox_Sports_logo.svg.png",
                    "HD 1080p", "Copa Libertadores & Polideportivo", "Fútbol en Directo"));

            list.add(new LiveChannel("dep_foxsports2", "Fox Sports 2 HD", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9983",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/564191.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4b/Fox_Sports_logo.svg/500px-Fox_Sports_logo.svg.png",
                    "HD 1080p", "WWE, Conmebol y Deportes Extremos", "Eventos Internacionales"));

            list.add(new LiveChannel("dep_foxsports3", "Fox Sports 3 HD", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10084",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/564193.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4b/Fox_Sports_logo.svg/500px-Fox_Sports_logo.svg.png",
                    "HD 1080p", "Mundo Motor, F1 y Fórmula E", "Velocidad y Adrenalina"));

            list.add(new LiveChannel("dep_dsports", "DSports HD (DirecTV)", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10083",
                    "http://31.43.191.125:8080/vip5011768122994/95f89d016cbe/10083",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/1/1a/DSports_logo_%282022%29.svg/500px-DSports_logo_%282022%29.svg.png",
                    "HD 1080p", "Copa Sudamericana & LaLiga", "Exclusivas DSports"));

            list.add(new LiveChannel("dep_espn1", "ESPN HD", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10009",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/564194.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/2/2f/ESPN_wordmark.svg/500px-ESPN_wordmark.svg.png",
                    "HD 1080p", "SportsCenter, UEFA Champions League", "El Líder Mundial en Deportes"));

            list.add(new LiveChannel("dep_espn2", "ESPN 2 HD", "deportes",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10009",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/564188.ts",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/2/2f/ESPN_wordmark.svg/500px-ESPN_wordmark.svg.png",
                    "HD 1080p", "Fútbol Europeo & Tenis Grand Slam", "Transmisión en Directo"));

            list.add(new LiveChannel("dep_rmtv", "Real Madrid TV HD (Español)", "deportes",
                    "https://rmtv.akamaized.net/hls/live/2043153/rmtv-es-web/master.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/5/56/Real_Madrid_CF.svg/600px-Real_Madrid_CF.svg.png",
                    "HD 1080p", "Hoy Jugamos · Actualidad del Club Blanco", "La Fábrica y Partidos Históricos"));

            list.add(new LiveChannel("dep_clarosports", "Claro Sports HD", "deportes",
                    "https://jmp2.uk/plu-6320d2755e54db000783fd87.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b8/Claro_Sports_logo.svg/500px-Claro_Sports_logo.svg.png",
                    "HD 1080p", "Juegos Olímpicos & Polideportivo", "Emisión Internacional"));

            list.add(new LiveChannel("dep_deportv", "DeporTV Argentina", "deportes",
                    "http://158.172.155.130:8000/play/a09y/index.m3u8", "",
                    "https://i.imgur.com/iyYLNRt.png",
                    "HD 720p", "Deporte Inclusivo y Federal", "Torneos y Magazine"));

            list.add(new LiveChannel("dep_redbull", "Red Bull TV Deportes", "deportes",
                    "https://rbmn-live.akamaized.net/hls/live/590964/BoRB-AT/master.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/f/f5/Red_Bull_GmbH_logo.svg/500px-Red_Bull_GmbH_logo.svg.png",
                    "HD 1080p", "Cliff Diving, F1, Rally & Downhill Extremo", "Deportes Extremos y Aventura"));

            list.add(new LiveChannel("dep_redbull", "Red Bull TV Deportes Extremos", "deportes",
                    "https://rbmn-live.akamaized.net/hls/live/590964/BoRB-AT/master.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/9/94/Red_Bull_logo.svg/600px-Red_Bull_logo.svg.png",
                    "HD 1080p", "Red Bull Cliff Diving & Motorsport", "Ciclismo Downhill Extremo"));

            list.add(new LiveChannel("dep_fctv1", "Fútbol Libre TV 1 (FCTV HD)", "deportes",
                    "https://fctv33hd.garden/hls/fctv1.m3u8", "https://api.ppv.cx/api/live/fctv1.m3u8",
                    "https://i.imgur.com/iyYLNRt.png",
                    "HD 1080p", "Fútbol Libre TV en Directo", "Partidos Internacionales & Conmebol"));

            list.add(new LiveChannel("dep_fctv2", "Fútbol Libre TV 2 (FCTV Alternativo)", "deportes",
                    "https://fctv33hd.garden/hls/fctv2.m3u8", "https://api.ppv.st/api/live/fctv2.m3u8",
                    "https://i.imgur.com/iyYLNRt.png",
                    "HD 1080p", "Señal Deportiva de Contingencia", "Transmisiones simultáneas"));

            list.add(new LiveChannel("dep_ppv_events", "PPV Deportes Especiales HD", "deportes",
                    "https://api.ppv.cx/api/live/events.m3u8", "https://api.ppv.st/api/live/events.m3u8",
                    "https://i.imgur.com/iyYLNRt.png",
                    "FHD 1080p", "Eventos Especiales y Boxeo/UFC", "Cartelera Estelar"));
        } else if ("iptv_dazn_laliga".equals(catId)) {
            list.add(new LiveChannel("vip_dazn1", "ES: (HD) DAZN LaLiga", "iptv_dazn_laliga",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/243.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/244.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0b/DAZN_logo.svg/500px-DAZN_logo.svg.png",
                    "HD 1080p", "LaLiga EA Sports · Señal VIP", "Partidos en Directo de España"));

            list.add(new LiveChannel("vip_dazn2", "ES: DAZN LaLiga 2", "iptv_dazn_laliga",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/128942.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0b/DAZN_logo.svg/500px-DAZN_logo.svg.png",
                    "HD 1080p", "LaLiga EA Sports · Canal 2", "Partidos en simultáneo"));

            list.add(new LiveChannel("vip_mlaliga", "ES: (HD) Movistar+ LaLiga", "iptv_dazn_laliga",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/252.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/253.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/ca/Movistar_Plus%2B_2021.svg/500px-Movistar_Plus%2B_2021.svg.png",
                    "HD 1080p", "El Partidazo & LaLiga Santander", "Transmisión Central"));

            list.add(new LiveChannel("vip_daznf1", "ES: (HD) DAZN F1", "iptv_dazn_laliga",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/56469.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/97147.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/3/33/F1.svg/500px-F1.svg.png",
                    "HD 1080p", "Fórmula 1 Oficial · Carreras y Clasificación", "Motor y Paddock"));

            list.add(new LiveChannel("vip_copadelrey", "ES: Movistar+ Copa del Rey", "iptv_dazn_laliga",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/130169.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/ca/Movistar_Plus%2B_2021.svg/500px-Movistar_Plus%2B_2021.svg.png",
                    "HD 1080p", "Copa del Rey de España", "Fútbol Español"));

            list.add(new LiveChannel("vip_bar", "ES: (FHD) M+ LaLiga TV BAR", "iptv_dazn_laliga",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/283.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/ca/Movistar_Plus%2B_2021.svg/500px-Movistar_Plus%2B_2021.svg.png",
                    "FHD 1080p", "Hostelería & Partidos Bar", "Fútbol Español"));
        } else if ("iptv_elmatematico".equals(catId)) {
            list.add(new LiveChannel("mat_daznlaliga", "ES: (HD) DAZN LaLiga", "iptv_elmatematico",
                    "http://elmatematicoeseljotodejc.neospaxy.top:8080/live/7741782596139/10b6962e94db/243.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/243.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0b/DAZN_logo.svg/500px-DAZN_logo.svg.png",
                    "HD 1080p", "LaLiga EA Sports · El Matemático", "Fútbol de Primera"));

            list.add(new LiveChannel("mat_dazn2", "ES: DAZN LaLiga 2", "iptv_elmatematico",
                    "http://elmatematicoeseljotodejc.neospaxy.top:8080/live/7741782596139/10b6962e94db/128942.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/128942.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/0/0b/DAZN_logo.svg/500px-DAZN_logo.svg.png",
                    "HD 1080p", "LaLiga EA Sports · Canal 2", "Partidos en simultáneo"));

            list.add(new LiveChannel("mat_mlaliga", "ES: (HD) Movistar+ LaLiga", "iptv_elmatematico",
                    "http://elmatematicoeseljotodejc.neospaxy.top:8080/live/7741782596139/10b6962e94db/252.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/252.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/ca/Movistar_Plus%2B_2021.svg/500px-Movistar_Plus%2B_2021.svg.png",
                    "HD 1080p", "LaLiga Santander & Partidazo", "Fútbol Español"));

            list.add(new LiveChannel("mat_daznf1", "ES: (HD) DAZN F1", "iptv_elmatematico",
                    "http://elmatematicoeseljotodejc.neospaxy.top:8080/live/7741782596139/10b6962e94db/56469.m3u8",
                    "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/56469.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/3/33/F1.svg/500px-F1.svg.png",
                    "HD 1080p", "Fórmula 1 · Entrenamientos y Carrera", "F1 en Vivo"));
        } else if ("iptv_superxlatino".equals(catId)) {
            list.add(new LiveChannel("sxl_chilevision", "CL | Chilevisión HD", "iptv_superxlatino",
                    "http://superxlatino.com:8880/IptvLobito/wfvsRxSPThXr/58287", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/8/87/Chilevisi%C3%B3n_2018.svg/500px-Chilevisi%C3%B3n_2018.svg.png",
                    "HD 1080p", "Chilevisión Noticias & Deportes", "Señal Chilena en Vivo"));

            list.add(new LiveChannel("sxl_mega", "CL | MEGA HD", "iptv_superxlatino",
                    "http://superxlatino.com:8880/IptvLobito/wfvsRxSPThXr/28244", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/8/83/Mega_2020.svg/500px-Mega_2020.svg.png",
                    "HD 1080p", "Mega Noticias y Telenovelas", "Señal Abierta"));

            list.add(new LiveChannel("sxl_fox1", "Fox Sports 1 (Chile)", "iptv_superxlatino",
                    "http://superxlatino.com:8880/IptvLobito/wfvsRxSPThXr/120545", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Fox_Sports_logo_2020.svg/500px-Fox_Sports_logo_2020.svg.png",
                    "HD 1080p", "Copa Libertadores y Sudamericana", "Fútbol Conmebol"));

            list.add(new LiveChannel("sxl_fox2", "Fox Sports 2 (Chile)", "iptv_superxlatino",
                    "http://superxlatino.com:8880/IptvLobito/wfvsRxSPThXr/120546", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Fox_Sports_logo_2020.svg/500px-Fox_Sports_logo_2020.svg.png",
                    "HD 1080p", "Eventos y Torneos Conmebol", "Deportes en Vivo"));
        } else if ("iptv_birdkick".equals(catId)) {
            list.add(new LiveChannel("bk_sn360", "CA: SportsNet 360", "iptv_birdkick",
                    "http://7liveshosting.store:2096/Cathyscare53/0791425368/815115", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/2/27/Sportsnet_logo.svg/500px-Sportsnet_logo.svg.png",
                    "HD 1080p", "SportsNet Canadá · Deportes 24/7", "NHL, MLB y NBA"));

            list.add(new LiveChannel("bk_snone", "CA: SportsNet One", "iptv_birdkick",
                    "http://7liveshosting.store:2096/Cathyscare53/0791425368/815117", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/2/27/Sportsnet_logo.svg/500px-Sportsnet_logo.svg.png",
                    "HD 1080p", "Deportes Internacionales", "Emisión en Vivo"));

            list.add(new LiveChannel("bk_tsn1", "CA: TSN 1 HD", "iptv_birdkick",
                    "http://7liveshosting.store:2096/Cathyscare53/0791425368/815122", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/7/77/The_Sports_Network_Logo.svg/500px-The_Sports_Network_Logo.svg.png",
                    "HD 1080p", "TSN Sports Network", "Hockey y Basketball"));
        } else if ("iptv_mamadas".equals(catId)) {
            list.add(new LiveChannel("mam_band", "BR: Band Sports", "iptv_mamadas",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/374", "",
                    "https://i.imgur.com/iyYLNRt.png",
                    "HD 720p", "Band Sports Brasil", "Fútbol Brasileño"));

            list.add(new LiveChannel("mam_combate", "BR: Combate HD (UFC)", "iptv_mamadas",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/377", "",
                    "https://i.imgur.com/iyYLNRt.png",
                    "HD 1080p", "UFC y Artes Marciales Mixtas", "Combates en Vivo"));
        } else if ("noticias".equals(catId)) {
            list.add(new LiveChannel("not_tn", "TN (Todo Noticias 24H)", "noticias",
                    "https://live-01-01-tn.vodgc.net/TN_DAI_Beta/index.m3u8",
                    "http://158.172.155.130:8000/play/a0dp/index.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4f/TN_todo_noticias_logo.svg/500px-TN_todo_noticias_logo.svg.png",
                    "HD 1080p", "TN Central · Noticias en Vivo", "Desde el Llano / La Rosca"));

            list.add(new LiveChannel("not_c5n", "C5N (Noticias 24/7)", "noticias",
                    "http://dejatedemamadas.neospaxy.top:8080/live/2071731269309618/53fe1f9c7510/9989.m3u8",
                    "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9989",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/3/36/C5N_logo_2019.svg/500px-C5N_logo_2019.svg.png",
                    "HD 1080p", "Minuto Uno con Gustavo Sylvestre", "Sobredosis de TV"));

            list.add(new LiveChannel("not_c26", "Canal 26 HD Noticias", "noticias",
                    "https://stream-gtlc.telecentro.net.ar/hls/canal26hls/main.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Canal_26_logo_%282022%29.svg/500px-Canal_26_logo_%282022%29.svg.png",
                    "HD 1080p", "La Mañana de Canal 26", "Guerra y Geopolítica Global"));

            list.add(new LiveChannel("not_a24", "A24 Noticias", "noticias",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/490464.m3u8",
                    "http://superxlatino.com:8880/live/IptvLobito/wfvsRxSPThXr/490467.m3u8",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7b/A24_logo_2021.svg/500px-A24_logo_2021.svg.png",
                    "HD 1080p", "El Noticiero de A24", "Debate Abierto"));

            list.add(new LiveChannel("not_telemax", "Telemax Noticias", "noticias",
                    "https://stream-gtlc.telecentro.net.ar/hls/telemaxhls/main.m3u8", "",
                    "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b3/Telemax_Argentina_%282018%29.png/500px-Telemax_Argentina_%282018%29.png",
                    "HD 1080p", "Telemax Noticias y Actualidad", "Música y Deportes"));
        } else if ("cine".equals(catId)) {
            list.add(new LiveChannel("cine_pluto_estelar", "Pluto TV Cine Estelar", "cine",
                    "http://service-stitcher.clusters.pluto.tv/stitch/hls/channel/5d93e176b976db0009653a94/master.m3u8?advertisingId=&appName=web&appVersion=unknown&appStoreUrl=&architecture=&buildVersion=&clientDeviceType=0&deviceDNT=0&deviceId=1&deviceMake=Chrome&deviceModel=Chrome&deviceType=web&deviceVersion=unknown&includeExtendedEvents=false&sid=1&userId=",
                    "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Grandes Éxitos de Hollywood", "Cine Internacional 24/7"));

            list.add(new LiveChannel("cine_pluto_accion", "Pluto TV Cine Acción", "cine",
                    "http://service-stitcher.clusters.pluto.tv/stitch/hls/channel/5d93e180b976db0009653a98/master.m3u8?advertisingId=&appName=web&appVersion=unknown&appStoreUrl=&architecture=&buildVersion=&clientDeviceType=0&deviceDNT=0&deviceId=1&deviceMake=Chrome&deviceModel=Chrome&deviceType=web&deviceVersion=unknown&includeExtendedEvents=false&sid=1&userId=",
                    "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Adrenalina y Suspense", "Películas de Acción y Aventura"));

            list.add(new LiveChannel("cine_pluto_drama", "Pluto TV Cine Drama", "cine",
                    "http://service-stitcher.clusters.pluto.tv/stitch/hls/channel/5d93e18ab976db0009653a9c/master.m3u8?advertisingId=&appName=web&appVersion=unknown&appStoreUrl=&architecture=&buildVersion=&clientDeviceType=0&deviceDNT=0&deviceId=1&deviceMake=Chrome&deviceModel=Chrome&deviceType=web&deviceVersion=unknown&includeExtendedEvents=false&sid=1&userId=",
                    "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Cine Dramático y Romántico", "Historias Emocionantes y Premiadas"));

            list.add(new LiveChannel("cine_bom", "BOM Cine HD", "cine",
                    "https://cdn78-at.azotosolutions.com/cdnedge39/Canale3/master.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Cine de Todos los Géneros", "Películas Destacadas 24 Horas"));

            list.add(new LiveChannel("cine_canela", "Canela TV Cine Latino", "cine",
                    "https://stream.ads.ottera.tv/playlist.m3u8?network_id=2376", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Cine Mexicano, Clásico y Estrenos", "Festival de Películas Latinas"));

            list.add(new LiveChannel("cine_alterna", "Alterna TV Cine y Series", "cine",
                    "https://tv.alterna.ar/stream/hls/live.m3u8", "",
                    "https://tv.alterna.ar/alternatv.png",
                    "HD 720p", "Cine Independiente y Series", "Maratón Nocturno de Ficción"));

            list.add(new LiveChannel("cine_cinerama", "Cinerama Televisión", "cine",
                    "https://tv.cineramatvbo.com/hls/stream.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Películas y Series Clásicas", "Cine Latinoamericano y Universal"));

            list.add(new LiveChannel("cine_mytime", "MyTime Movie Network", "cine",
                    "https://appletree-mytime-samsungmexico.amagi.tv/playlist.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Cine Familiar y Thrillers", "Películas y Estrenos Semanales"));

            list.add(new LiveChannel("cine_megacine", "Mega Cine TV", "cine",
                    "https://cnn.hostlagarto.com/megacinetv/playlist.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Grandes Éxitos y Estrenos", "Cine en Español 24 Horas"));

            list.add(new LiveChannel("cine_xtrema_accion", "Xtrema Acción", "cine",
                    "https://stmv6.voxtvhd.com.br/cineaccion/cineaccion/playlist.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Películas de Acción y Explosión", "Adrenalina Pura"));

            list.add(new LiveChannel("cine_xtrema_terror", "Xtrema Terror", "cine",
                    "https://stmv6.voxtvhd.com.br/cineterror/cineterror/playlist.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Terror, Suspenso y Gore", "Noches de Pesadilla"));

            list.add(new LiveChannel("cine_xtrema_clasico", "Xtrema Cine Clásico", "cine",
                    "https://stmv6.voxtvhd.com.br/cineclasico/cineclasico/playlist.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Grandes Clásicos del Cine", "Joyas del Séptimo Arte"));

            list.add(new LiveChannel("cine_zylo_friki", "Zylo Cine Friki", "cine",
                    "https://d2mr4fu91mjx9m.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-rb0tx75ojbc5u/CineFriki_ES.m3u8",
                    "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Ciencia Ficción, Culto y Anime", "Cine Friki en Español"));

            list.add(new LiveChannel("cine_zylo_western", "Zylo Cine Western", "cine",
                    "https://d2nq34q0i1r3la.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-awohw8g217ho8/CineWestern_ES.m3u8",
                    "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 1080p", "Clásicos del Viejo Oeste", "Westerns y Forajidos"));

            list.add(new LiveChannel("cine_cinevision", "Cinevisión Canal 19", "cine",
                    "https://5790d294af2dc.streamlock.net/tvhdlive/tvhdlive/playlist.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Películas y Miniseries", "Cine Internacional"));
        } else if ("adults".equals(catId)) {
            list.add(new LiveChannel("xxx_latina", "Latina Live (+18)", "adults",
                    "https://cdn.adultiptv.net/latina.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Producciones Latinas Exclusivas", "Transmisión Continua +18"));

            list.add(new LiveChannel("xxx_hardcore", "Hardcore TV (+18)", "adults",
                    "https://cdn.adultiptv.net/hardcore.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Contenido Explícito sin Censura", "Hardcore Internacional"));

            list.add(new LiveChannel("xxx_milf", "MILF TV (+18)", "adults",
                    "https://cdn.adultiptv.net/milf.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Categoría Especial MILF", "Transmisión 24/7"));

            list.add(new LiveChannel("xxx_bigtits", "Big Tits TV (+18)", "adults",
                    "https://cdn.adultiptv.net/bigtits.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Colección Big Tits", "Estrenos Continuos"));

            list.add(new LiveChannel("xxx_bigass", "Big Ass TV (+18)", "adults",
                    "https://cdn.adultiptv.net/bigass.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Grandes Curvas y Pasión", "Transmisión Continua"));

            list.add(new LiveChannel("xxx_lesbian", "Lesbian TV (+18)", "adults",
                    "https://cdn.adultiptv.net/lesbian.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Pasión y Sensualidad Lésbica", "Cine Erótico Lésbico"));

            list.add(new LiveChannel("xxx_brunette", "Brunette Live (+18)", "adults",
                    "https://cdn.adultiptv.net/brunette.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Morochas y Latinas", "Transmisión en Vivo"));

            list.add(new LiveChannel("xxx_blowjob", "Blowjob TV (+18)", "adults",
                    "https://cdn.adultiptv.net/blowjob.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Oral y Primer Plano", "Contenido Explícito"));

            list.add(new LiveChannel("xxx_anal", "Anal TV (+18)", "adults",
                    "https://cdn.adultiptv.net/anal.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Especialidad Anal", "Transmisión Continua"));

            list.add(new LiveChannel("xxx_teen", "Teen Live (+18)", "adults",
                    "https://cdn.adultiptv.net/teen.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Juventud y Frescura Legal 18+", "Colección Juvenil"));

            list.add(new LiveChannel("xxx_asian", "Asian TV (+18)", "adults",
                    "https://cdn.adultiptv.net/asian.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Estrellas Orientales", "Cine para Adultos"));

            list.add(new LiveChannel("xxx_threesome", "Threesome TV (+18)", "adults",
                    "https://cdn.adultiptv.net/threesome.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Tríos y Fiestas Privadas", "Transmisión Continua"));

            list.add(new LiveChannel("xxx_russian", "Russian Live (+18)", "adults",
                    "https://cdn.adultiptv.net/russian.m3u8", "",
                    "https://i.imgur.com/8QO9n8R.png",
                    "HD 720p", "Bellezas Europeas y Rusas", "Estrenos Exclusivos"));
        }

        return list;
    }

    public static List<LiveChannel> getFavorites(Context ctx) {
        List<LiveChannel> favs = new ArrayList<>();
        if (ctx == null)
            return favs;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_FAVS, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                favs.add(LiveChannel.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return favs;
    }

    public static boolean isFavorite(Context ctx, String channelId) {
        if (ctx == null || channelId == null)
            return false;
        List<LiveChannel> favs = getFavorites(ctx);
        for (LiveChannel c : favs) {
            if (channelId.equals(c.id))
                return true;
        }
        return false;
    }

    public static boolean toggleFavorite(Context ctx, LiveChannel ch) {
        if (ctx == null || ch == null)
            return false;
        List<LiveChannel> favs = getFavorites(ctx);
        boolean found = false;
        Iterator<LiveChannel> it = favs.iterator();
        while (it.hasNext()) {
            if (it.next().id.equals(ch.id)) {
                it.remove();
                found = true;
                break;
            }
        }
        if (!found) {
            favs.add(0, ch);
        }
        saveFavorites(ctx, favs);
        return !found;
    }

    private static void saveFavorites(Context ctx, List<LiveChannel> favs) {
        try {
            JSONArray arr = new JSONArray();
            for (LiveChannel c : favs) {
                arr.put(c.toJson());
            }
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_FAVS, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static List<LiveChannel> getRecents(Context ctx) {
        List<LiveChannel> recents = new ArrayList<>();
        if (ctx == null)
            return recents;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_RECENTS, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                recents.add(LiveChannel.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return recents;
    }

    public static void addRecent(Context ctx, LiveChannel ch) {
        if (ctx == null || ch == null)
            return;
        List<LiveChannel> list = getRecents(ctx);
        Iterator<LiveChannel> it = list.iterator();
        while (it.hasNext()) {
            if (it.next().id.equals(ch.id)) {
                it.remove();
            }
        }
        list.add(0, ch);
        while (list.size() > 20) {
            list.remove(list.size() - 1);
        }
        try {
            JSONArray arr = new JSONArray();
            for (LiveChannel c : list) {
                arr.put(c.toJson());
            }
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_RECENTS, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public interface M3uCallback {
        void onSuccess(List<LiveChannel> channels);

        void onError(String message);
    }

    public static void parseRemoteM3uAsync(final String sourceUrl, final String categoryTag, final M3uCallback cb) {
        new Thread(() -> {
            List<LiveChannel> channels = new ArrayList<>();
            String err = null;
            try {
                URL u = new URL(sourceUrl);
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", HttpSupport.USER_AGENT);
                c.setInstanceFollowRedirects(true);
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line;
                    String title = null;
                    String logo = "";
                    String group = categoryTag;
                    int count = 0;
                    while ((line = r.readLine()) != null && count++ < 30000 && channels.size() < 120) {
                        line = line.trim();
                        if (line.startsWith("#EXTINF")) {
                            int comma = line.lastIndexOf(',');
                            title = comma >= 0 ? line.substring(comma + 1).trim() : "Canal TV";

                            Matcher mLogo = Pattern.compile("tvg-logo=\"([^\"]*)\"").matcher(line);
                            logo = mLogo.find() ? mLogo.group(1) : "";

                            Matcher mGroup = Pattern.compile("group-title=\"([^\"]*)\"").matcher(line);
                            group = mGroup.find() ? mGroup.group(1) : categoryTag;
                        } else if (title != null && (line.startsWith("http://") || line.startsWith("https://"))) {
                            String id = "m3u_" + Math.abs((title + line).hashCode());
                            channels.add(
                                    new LiveChannel(id, title, group, line, "", logo, "HD", "En directo", "Guía 24/7"));
                            title = null;
                            logo = "";
                        }
                    }
                } finally {
                    c.disconnect();
                }
            } catch (Exception ex) {
                err = ex.getMessage();
            }

            final String finalErr = err;
            if (cb != null) {
                if (finalErr != null)
                    cb.onError(finalErr);
                else
                    cb.onSuccess(channels);
            }
        }, "live-m3u-parse").start();
    }

    public static final class LiveSportEvent {
        public final String id;
        public final String title;
        public final String tournament;
        public final String timeStatus;
        public final boolean isLiveNow;
        public final String streamUrl;
        public final String icon;
        public final String logoUrl;

        public LiveSportEvent(String id, String title, String tournament, String timeStatus, boolean isLiveNow,
                String streamUrl, String icon, String logoUrl) {
            this.id = id;
            this.title = title;
            this.tournament = tournament;
            this.timeStatus = timeStatus;
            this.isLiveNow = isLiveNow;
            this.streamUrl = streamUrl;
            this.icon = icon != null ? icon : "⚽";
            this.logoUrl = logoUrl != null ? logoUrl : "";
        }

        public JSONObject toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("title", title);
                o.put("tournament", tournament);
                o.put("timeStatus", timeStatus);
                o.put("isLiveNow", isLiveNow);
                o.put("streamUrl", streamUrl);
                o.put("icon", icon);
                o.put("logoUrl", logoUrl);
                return o;
            } catch (Exception e) {
                return new JSONObject();
            }
        }

        public static LiveSportEvent fromJson(JSONObject o) {
            return new LiveSportEvent(
                    o.optString("id"),
                    o.optString("title"),
                    o.optString("tournament"),
                    o.optString("timeStatus"),
                    o.optBoolean("isLiveNow", true),
                    o.optString("streamUrl"),
                    o.optString("icon", "⚽"),
                    o.optString("logoUrl", ""));
        }
    }

    public static String mapSportChannelToDirectStream(String candidateName, String desc) {
        String combined = ((candidateName != null ? candidateName : "") + " " + (desc != null ? desc : ""))
                .toLowerCase();
        if (combined.contains("espn premium") || combined.contains("espn ar") || combined.contains("espn 4")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/52470";
        }
        if (combined.contains("tnt sports") || combined.contains("tnt ar")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9980";
        }
        if (combined.contains("tyc") || combined.contains("tyc sports")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9979";
        }
        if (combined.contains("fox sports 1") || combined.contains("fox sports ar")
                || (combined.contains("fox sports") && !combined.contains("2") && !combined.contains("3"))) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9982";
        }
        if (combined.contains("fox sports 2")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/9983";
        }
        if (combined.contains("fox sports 3")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10084";
        }
        if (combined.contains("dsports") || combined.contains("directv sports") || combined.contains("directv")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10083";
        }
        if (combined.contains("dazn") || combined.contains("laliga") || combined.contains("movistar")) {
            return "http://31.43.191.125:8080/live/vip5011768122994/95f89d016cbe/243.m3u8";
        }
        if (combined.contains("espn 2")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10009";
        }
        if (combined.contains("espn")) {
            return "http://dejatedemamadas.neospaxy.top:8080/2071731269309618/53fe1f9c7510/10009";
        }
        return null;
    }

    private static final String KEY_SPORTS_DIARY = "sports_diary_cache_json";

    public static List<LiveSportEvent> fetchSportsDiarySync(Context ctx, boolean forceNetwork) {
        List<LiveSportEvent> list = new ArrayList<>();
        SharedPreferences sp = ctx != null ? ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) : null;

        if (forceNetwork || sp == null || !sp.contains(KEY_SPORTS_DIARY)) {
            try {
                URL u = new URL("https://api.wqxag.com/diaries.json");
                HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
                conn.setRequestProperty("Referer", "https://futbol-libre.app/");

                if (conn.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line);
                    }
                    br.close();
                    conn.disconnect();

                    JSONObject root = new JSONObject(sb.toString());
                    JSONArray data = root.optJSONArray("data");
                    if (data != null && data.length() > 0) {
                        for (int i = 0; i < data.length() && list.size() < 25; i++) {
                            JSONObject item = data.optJSONObject(i);
                            if (item == null)
                                continue;
                            JSONObject attr = item.optJSONObject("attributes");
                            if (attr == null)
                                continue;

                            String desc = attr.optString("diary_description", "Partido en Vivo").replace("\n", " ")
                                    .trim();
                            String hour = attr.optString("diary_hour", "20:00");
                            if (hour.length() >= 5)
                                hour = hour.substring(0, 5);

                            String countryName = "Fútbol";
                            String icon = "⚽";
                            JSONObject country = attr.optJSONObject("country");
                            if (country != null) {
                                JSONObject cData = country.optJSONObject("data");
                                if (cData != null) {
                                    JSONObject cAttr = cData.optJSONObject("attributes");
                                    if (cAttr != null) {
                                        countryName = cAttr.optString("name", "Deporte");
                                    }
                                }
                            }
                            String lowDesc = desc.toLowerCase();
                            String lowCountry = countryName.toLowerCase();
                            if (lowCountry.contains("nba") || lowDesc.contains("nba") || lowDesc.contains("basketball"))
                                icon = "🏀";
                            else if (lowCountry.contains("f1") || lowDesc.contains("f1") || lowDesc.contains("formula"))
                                icon = "🏎️";
                            else if (lowCountry.contains("nfl") || lowDesc.contains("nfl"))
                                icon = "🏈";
                            else if (lowCountry.contains("tenis") || lowDesc.contains("atp"))
                                icon = "🎾";
                            else if (lowCountry.contains("nhl") || lowDesc.contains("hockey"))
                                icon = "🏒";

                            String channelTitle = countryName;
                            String streamTarget = "";

                            JSONObject embeds = attr.optJSONObject("embeds");
                            if (embeds != null) {
                                JSONArray eData = embeds.optJSONArray("data");
                                if (eData != null && eData.length() > 0) {
                                    // Buscar preferentemente una fuente directa o sin DRM
                                    for (int ej = 0; ej < eData.length(); ej++) {
                                        JSONObject embObj = eData.optJSONObject(ej);
                                        if (embObj == null)
                                            continue;
                                        JSONObject embAttr = embObj.optJSONObject("attributes");
                                        if (embAttr == null)
                                            continue;
                                        String rawIframe = embAttr.optString("embed_iframe", "");
                                        String candidateName = embAttr.optString("embed_name", countryName);
                                        if (rawIframe.isEmpty())
                                            continue;

                                        // Priorizar stream directo verificado si el canal es conocido (TyC, ESPN, TNT,
                                        // Fox, DSports, DAZN)
                                        String directVerified = mapSportChannelToDirectStream(candidateName, desc);
                                        if (directVerified != null && !directVerified.isEmpty()) {
                                            streamTarget = directVerified;
                                            channelTitle = candidateName;
                                            break;
                                        }

                                        // Decodificar r= si viene codificado en base64
                                        String resolvedCandidate = rawIframe;
                                        if (rawIframe.contains("r=")) {
                                            try {
                                                int rIdx = rawIframe.indexOf("r=");
                                                String b64 = rawIframe.substring(rIdx + 2);
                                                int amp = b64.indexOf('&');
                                                if (amp > 0)
                                                    b64 = b64.substring(0, amp);
                                                byte[] dec = android.util.Base64.decode(b64,
                                                        android.util.Base64.DEFAULT);
                                                resolvedCandidate = new String(dec, "UTF-8").trim();
                                            } catch (Exception ignored) {
                                            }
                                        } else if (rawIframe.startsWith("/")) {
                                            resolvedCandidate = "https://futbol-libre.app" + rawIframe;
                                        }

                                        if (streamTarget.isEmpty()) {
                                            streamTarget = resolvedCandidate;
                                            channelTitle = candidateName;
                                        }

                                        // Si encontramos una fuente limpia no DRM, la elegimos de inmediato
                                        if (!resolvedCandidate.contains("/drm/")
                                                && !resolvedCandidate.contains("drm/")) {
                                            streamTarget = resolvedCandidate;
                                            channelTitle = candidateName;
                                            break;
                                        }
                                    }
                                }
                            }

                            if (streamTarget.isEmpty()) {
                                String fallbackDirect = mapSportChannelToDirectStream("", desc);
                                if (fallbackDirect != null) {
                                    streamTarget = fallbackDirect;
                                    channelTitle = "Directo VIP";
                                }
                            }

                            if (!streamTarget.isEmpty()) {
                                String id = "diary_" + item.optInt("id", i);
                                list.add(new LiveSportEvent(id, desc, countryName + " · " + channelTitle,
                                        "⏰ " + hour + " · En Vivo", true, streamTarget, icon, ""));
                            }
                        }

                        if (!list.isEmpty() && sp != null) {
                            JSONArray cacheArr = new JSONArray();
                            for (LiveSportEvent ev : list) {
                                cacheArr.put(ev.toJson());
                            }
                            sp.edit().putString(KEY_SPORTS_DIARY, cacheArr.toString()).apply();
                        }
                    }
                }
            } catch (Exception ex) {
                android.util.Log.w("LiveTvEngine", "Error actualizando agenda de deportes: " + ex.getMessage());
            }
        }

        if (list.isEmpty() && sp != null && sp.contains(KEY_SPORTS_DIARY)) {
            try {
                JSONArray arr = new JSONArray(sp.getString(KEY_SPORTS_DIARY, "[]"));
                for (int i = 0; i < arr.length(); i++) {
                    list.add(LiveSportEvent.fromJson(arr.getJSONObject(i)));
                }
            } catch (Exception ignored) {
            }
        }

        return list;
    }

    public static String resolveDynamicStream(String rawUrl, Map<String, String> outHeaders) {
        if (rawUrl == null || rawUrl.isEmpty())
            return "";
        if (GiaP2pEngine.isGiaUrl(rawUrl)) {
            String giaResolved = GiaP2pEngine.resolve(rawUrl, outHeaders);
            if (giaResolved != null && !giaResolved.isEmpty()) {
                return giaResolved;
            }
        }
        if (rawUrl.endsWith(".m3u8") && !rawUrl.contains("tvf90.com")) {
            return rawUrl;
        }
        if (rawUrl.endsWith(".ts") || rawUrl.contains(":8080/") || rawUrl.contains(":8880/") || rawUrl.contains(":83/")
                || rawUrl.startsWith("http://31.43") || rawUrl.startsWith("http://dejatedemamadas")
                || rawUrl.startsWith("http://elmatematico") || rawUrl.startsWith("http://superxlatino")
                || rawUrl.startsWith("http://birdkick")) {
            return rawUrl;
        }

        String target = rawUrl;
        if (target.contains("r=")) {
            int rIdx = target.indexOf("r=");
            String b64 = target.substring(rIdx + 2);
            int amp = b64.indexOf('&');
            if (amp > 0)
                b64 = b64.substring(0, amp);
            try {
                byte[] decoded = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                target = new String(decoded, "UTF-8").trim();
            } catch (Exception ignored) {
            }
        }

        // Si mapea directamente a un canal deportivo oficial verificado, devolverlo de
        // inmediato
        String directMapped = mapSportChannelToDirectStream(target, target);
        if (directMapped != null && !directMapped.isEmpty()) {
            return directMapped;
        }

        if (GiaP2pEngine.isGiaUrl(target)) {
            String giaResolved = GiaP2pEngine.resolve(target, outHeaders);
            if (giaResolved != null && !giaResolved.isEmpty()) {
                return giaResolved;
            }
        }

        if (target.contains("tvf90.com") || target.contains("futbollibre") || target.contains("tv-90.com")) {
            try {
                String streamName = "";
                Matcher mStream = Pattern.compile("stream=([a-zA-Z0-9_-]+)").matcher(target);
                if (mStream.find()) {
                    streamName = mStream.group(1);
                }
                if (!streamName.isEmpty()) {
                    String[] endpoints = new String[] {
                            "https://tvf90.com/5.php?stream=" + streamName,
                            "https://tvf90.com/1.php?stream=" + streamName,
                            "https://tvf90.com/hd.php?stream=" + streamName
                    };
                    for (String resolveUrl : endpoints) {
                        try {
                            URL u = new URL(resolveUrl);
                            HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                            conn.setConnectTimeout(6000);
                            conn.setReadTimeout(6000);
                            conn.setRequestProperty("User-Agent",
                                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
                            conn.setRequestProperty("Referer", "https://tvf90.com/1.php?stream=" + streamName);
                            BufferedReader r = new BufferedReader(
                                    new InputStreamReader(conn.getInputStream(), "UTF-8"));
                            StringBuilder sb = new StringBuilder();
                            String line;
                            while ((line = r.readLine()) != null) {
                                sb.append(line);
                            }
                            r.close();
                            conn.disconnect();

                            Matcher mM3u8 = Pattern.compile("(https?://[^\\s\"'<>]+\\.m3u8[^\\s\"'<>]*)")
                                    .matcher(sb.toString());
                            if (mM3u8.find()) {
                                String realM3u8 = mM3u8.group(1);
                                if (outHeaders != null) {
                                    outHeaders.put("Referer", "https://tvf90.com/");
                                    outHeaders.put("Origin", "https://tvf90.com");
                                    outHeaders.put("User-Agent",
                                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
                                }
                                return realM3u8;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
            } catch (Exception ex) {
                android.util.Log.w("LiveTvEngine", "Error resolviendo stream dinámico: " + ex.getMessage());
            }
        }

        if (outHeaders != null) {
            if (target.contains("mdstrm.com")) {
                outHeaders.put("Referer", "https://mitelefe.com/");
                outHeaders.put("Origin", "https://mitelefe.com");
            } else if (target.contains("eltrecetv")) {
                outHeaders.put("Referer", "https://www.eltrecetv.com.ar/");
                outHeaders.put("Origin", "https://www.eltrecetv.com.ar");
            } else if (target.contains("vodgc.net") || target.contains("tn.com.ar") || target.contains("tyc24")) {
                outHeaders.put("Referer", "https://tn.com.ar/");
                outHeaders.put("Origin", "https://tn.com.ar");
            } else if (target.contains("qaotic.net") || target.contains("americatv")) {
                outHeaders.put("Referer", "https://www.americatv.com.ar/");
                outHeaders.put("Origin", "https://www.americatv.com.ar");
            } else if (target.contains("tvf90.com") || target.contains("ftlly.com") || target.contains("tv-90.com")
                    || target.contains("futbollibre")) {
                outHeaders.put("Referer", "https://tvf90.com/");
                outHeaders.put("Origin", "https://tvf90.com");
            } else if (target.contains("flow.com.ar") || target.contains("flow.com.py")
                    || target.contains("cvatt.com")) {
                outHeaders.put("x-flow-origin", "Android");
                outHeaders.put("Referer", "https://portal.app.flow.com.ar/");
                outHeaders.put("User-Agent",
                        "Mozilla/5.0 (Linux; Android 10; SM-G981B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/80.0.3987.162 Mobile Safari/537.36");
            } else if (target.contains("fctv") || target.contains("garden") || target.contains("ppv")) {
                outHeaders.put("Referer", "https://fctv33hd.garden/");
                outHeaders.put("Origin", "https://fctv33hd.garden");
                outHeaders.put("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            }
        }
        return target;
    }

    public static final String DEFAULT_IPTV_ORG_AR_URL = "https://iptv-org.github.io/iptv/countries/ar.m3u";
    private static final String PREF_IPTV_ORG = "leo_tv_iptv_org";
    private static final String KEY_IPTV_URL = "iptv_org_ar_url";

    public static String getIptvOrgArUrl(Context ctx) {
        return ctx.getSharedPreferences(PREF_IPTV_ORG, Context.MODE_PRIVATE)
                .getString(KEY_IPTV_URL, DEFAULT_IPTV_ORG_AR_URL);
    }

    public static void setIptvOrgArUrl(Context ctx, String url) {
        ctx.getSharedPreferences(PREF_IPTV_ORG, Context.MODE_PRIVATE)
                .edit().putString(KEY_IPTV_URL, url).apply();
    }

    public static List<LiveChannel> getIptvOrgArgentinaChannels(Context ctx) {
        List<LiveChannel> out = new ArrayList<>();
        try {
            String jsonStr = null;
            java.io.File customFile = new java.io.File(ctx.getFilesDir(), "iptv_org_ar_custom.json");
            if (customFile.exists() && customFile.length() > 100) {
                try (java.io.FileInputStream fis = new java.io.FileInputStream(customFile);
                        BufferedReader br = new BufferedReader(new InputStreamReader(fis, "UTF-8"))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null)
                        sb.append(line);
                    jsonStr = sb.toString();
                }
            }
            if (jsonStr == null) {
                try (java.io.InputStream is = ctx.getAssets().open("iptv_org_ar.json");
                        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null)
                        sb.append(line);
                    jsonStr = sb.toString();
                }
            }

            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String id = obj.optString("id", "iptv_ar_" + i);
                String name = obj.optString("name", "Canal " + (i + 1));
                String logo = obj.optString("logo", "");
                String group = obj.optString("group", "General");
                JSONArray streams = obj.optJSONArray("streams");
                String streamUrl = "";
                String backupUrl = "";
                if (streams != null && streams.length() > 0) {
                    streamUrl = streams.getJSONObject(0).optString("url", "");
                    if (streams.length() > 1) {
                        backupUrl = streams.getJSONObject(1).optString("url", "");
                    }
                }
                if (!streamUrl.isEmpty()) {
                    String epgSub = (streams != null && streams.length() > 1)
                            ? ("Alternativas: " + streams.length() + " señales")
                            : "Señal Oficial en Directo";
                    out.add(new LiveChannel(id, name, "iptv_org_ar", streamUrl, backupUrl, logo, "HD", group, epgSub));
                }
            }
        } catch (Exception e) {
            android.util.Log.w("LiveTvEngine", "Error cargando iptv_org_ar: " + e.getMessage());
        }
        return out;
    }

    public static int updateIptvOrgArFromNetwork(Context ctx) throws Exception {
        String m3uUrl = getIptvOrgArUrl(ctx);
        URL endpoint = new URL(m3uUrl);
        HttpURLConnection c = (HttpURLConnection) endpoint.openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "VideoPropia-TV/0.4");
        c.setInstanceFollowRedirects(true);

        LinkedHashMap<String, JSONObject> channels = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            String line, title = null, group = "General", logo = "", id = "", ua = "", ref = "";
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("#EXTINF:")) {
                    int comma = line.lastIndexOf(',');
                    title = comma >= 0 ? line.substring(comma + 1).trim() : "Sin nombre";
                    Matcher mId = Pattern.compile("tvg-id=\"([^\"]*)\"").matcher(line);
                    id = mId.find() ? mId.group(1) : "";
                    Matcher mLogo = Pattern.compile("tvg-logo=\"([^\"]*)\"").matcher(line);
                    logo = mLogo.find() ? mLogo.group(1) : "";
                    Matcher mGrp = Pattern.compile("group-title=\"([^\"]*)\"").matcher(line);
                    group = mGrp.find() ? mGrp.group(1) : "General";
                    Matcher mUa = Pattern.compile("user-agent=\"([^\"]*)\"").matcher(line);
                    ua = mUa.find() ? mUa.group(1) : "";
                    Matcher mRef = Pattern.compile("referrer=\"([^\"]*)\"").matcher(line);
                    ref = mRef.find() ? mRef.group(1) : "";
                } else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
                    ua = line.substring(line.indexOf('=') + 1);
                } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) {
                    ref = line.substring(line.indexOf('=') + 1);
                } else if (title != null && (line.startsWith("http://") || line.startsWith("https://"))) {
                    String baseId = id.contains("@") ? id.split("@")[0].trim() : id;
                    String cleanName = title.replaceAll("\\s*\\([^)]*\\)", "").trim();
                    String key = (!baseId.isEmpty()) ? baseId.toLowerCase() : cleanName.toLowerCase();

                    JSONObject chObj = channels.get(key);
                    if (chObj == null) {
                        chObj = new JSONObject();
                        chObj.put("id", id);
                        chObj.put("name", cleanName.isEmpty() ? title : cleanName);
                        chObj.put("logo", logo);
                        chObj.put("group", group);
                        chObj.put("streams", new JSONArray());
                        channels.put(key, chObj);
                    } else {
                        if (chObj.optString("logo").isEmpty() && !logo.isEmpty())
                            chObj.put("logo", logo);
                    }
                    JSONObject sObj = new JSONObject();
                    sObj.put("url", line);
                    sObj.put("label", title);
                    sObj.put("ua", ua);
                    sObj.put("ref", ref);
                    chObj.getJSONArray("streams").put(sObj);

                    title = null;
                    id = "";
                    logo = "";
                    group = "General";
                    ua = "";
                    ref = "";
                } else if (!line.isEmpty() && !line.startsWith("#")) {
                    title = null;
                }
            }
        } finally {
            c.disconnect();
        }

        if (!channels.isEmpty()) {
            JSONArray outArr = new JSONArray();
            for (JSONObject chObj : channels.values()) {
                outArr.put(chObj);
            }
            java.io.File customFile = new java.io.File(ctx.getFilesDir(), "iptv_org_ar_custom.json");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(customFile);
                    java.io.OutputStreamWriter osw = new java.io.OutputStreamWriter(fos, "UTF-8")) {
                osw.write(outArr.toString());
            }
        }
        return channels.size();
    }

    public static final Map<String, String> CATEGORY_LABELS = new LinkedHashMap<>();
    static {
        CATEGORY_LABELS.put("general", "General");
        CATEGORY_LABELS.put("news", "Noticias");
        CATEGORY_LABELS.put("sports", "Deportes");
        CATEGORY_LABELS.put("movies", "Películas y cine");
        CATEGORY_LABELS.put("series", "Series");
        CATEGORY_LABELS.put("documentary", "Documentales");
        CATEGORY_LABELS.put("kids", "Infantil");
        CATEGORY_LABELS.put("animation", "Animación");
        CATEGORY_LABELS.put("music", "Música");
        CATEGORY_LABELS.put("entertainment", "Entretenimiento");
        CATEGORY_LABELS.put("comedy", "Comedia");
        CATEGORY_LABELS.put("cooking", "Cocina");
        CATEGORY_LABELS.put("culture", "Cultura");
        CATEGORY_LABELS.put("science", "Ciencia y tecnología");
        CATEGORY_LABELS.put("travel", "Viajes");
        CATEGORY_LABELS.put("classic", "Clásicos");
        CATEGORY_LABELS.put("family", "Familiar");
        CATEGORY_LABELS.put("education", "Educación");
        CATEGORY_LABELS.put("uncategorized", "Sin categoría");
    }

    public static final class IptvOrgChannel {
        public final String id;
        public final String name;
        public final String logo;
        public final String country;
        public final String countryName;
        public final List<String> categories;
        public final List<String> streamUrls;

        public IptvOrgChannel(String id, String name, String logo, String country, String countryName,
                List<String> categories, List<String> streamUrls) {
            this.id = id;
            this.name = name;
            this.logo = logo != null ? logo : "";
            this.country = country != null ? country : "";
            this.countryName = countryName != null ? countryName : country;
            this.categories = categories != null ? categories : new ArrayList<>();
            this.streamUrls = streamUrls != null ? streamUrls : new ArrayList<>();
        }

        public String getPrimaryStream() {
            return !streamUrls.isEmpty() ? streamUrls.get(0) : "";
        }

        public String getBackupStream() {
            return streamUrls.size() > 1 ? streamUrls.get(1) : "";
        }

        public String getLanguageCode() {
            String c = country != null ? country.toUpperCase() : "";
            if (c.equals("AR") || c.equals("ES") || c.equals("MX") || c.equals("CO") || c.equals("CL") ||
                    c.equals("PE") || c.equals("UY") || c.equals("PY") || c.equals("BO") || c.equals("EC") ||
                    c.equals("VE") || c.equals("CR") || c.equals("GT") || c.equals("HN") || c.equals("NI") ||
                    c.equals("PA") || c.equals("SV") || c.equals("DO") || c.equals("PR")) {
                return "es";
            }
            if (c.equals("US") || c.equals("GB") || c.equals("UK") || c.equals("CA") || c.equals("AU") ||
                    c.equals("NZ") || c.equals("IE")) {
                return "en";
            }
            if (c.equals("BR") || c.equals("PT")) {
                return "pt";
            }
            if (c.equals("FR") || c.equals("BE")) {
                return "fr";
            }
            if (c.equals("IT")) {
                return "it";
            }
            if (c.equals("DE") || c.equals("AT") || c.equals("CH")) {
                return "de";
            }
            return "other";
        }
    }

    private static List<IptvOrgChannel> iptvCatalogCache = null;

    public static synchronized List<IptvOrgChannel> loadIptvOrgCatalog(Context ctx) {
        if (iptvCatalogCache != null && !iptvCatalogCache.isEmpty()) {
            return iptvCatalogCache;
        }

        List<IptvOrgChannel> list = new ArrayList<>();
        try {
            String jsonStr = null;
            java.io.File customFile = new java.io.File(ctx.getFilesDir(), "iptv_catalog_updated.json");
            if (customFile.exists() && customFile.length() > 500) {
                try (java.io.FileInputStream fis = new java.io.FileInputStream(customFile);
                        BufferedReader br = new BufferedReader(new InputStreamReader(fis, "UTF-8"))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null)
                        sb.append(line);
                    jsonStr = sb.toString();
                }
            }
            if (jsonStr == null) {
                try (java.io.InputStream is = ctx.getAssets().open("iptv_catalog.json");
                        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null)
                        sb.append(line);
                    jsonStr = sb.toString();
                }
            }

            if (jsonStr != null) {
                JSONArray arr = new JSONArray(jsonStr);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.getJSONObject(i);
                    String id = obj.optString("id", "ch_" + i);
                    String name = obj.optString("name", "Canal " + (i + 1));
                    String logo = obj.optString("logo", "");
                    String country = obj.optString("country", "");
                    String countryName = obj.optString("country_name", country);

                    List<String> cats = new ArrayList<>();
                    JSONArray cArr = obj.optJSONArray("categories");
                    if (cArr != null) {
                        for (int j = 0; j < cArr.length(); j++) {
                            cats.add(cArr.getString(j));
                        }
                    }

                    List<String> streams = new ArrayList<>();
                    JSONArray sArr = obj.optJSONArray("streams");
                    if (sArr != null) {
                        for (int j = 0; j < sArr.length(); j++) {
                            JSONObject sObj = sArr.optJSONObject(j);
                            if (sObj != null) {
                                String u = sObj.optString("url", "");
                                if (!u.isEmpty())
                                    streams.add(u);
                            }
                        }
                    }

                    if (!streams.isEmpty()) {
                        list.add(new IptvOrgChannel(id, name, logo, country, countryName, cats, streams));
                    }
                }
            }
            iptvCatalogCache = list;
        } catch (Exception ex) {
            android.util.Log.w("LiveTvEngine", "Error cargando iptv_catalog: " + ex.getMessage());
        }
        return list;
    }

    // ==================== GUÍA EPG XMLTV (.xml.gz) PARA TDTCHANNELS Y LISTAS M3U ====================
    public static final class XmltvProgram {
        public final String title;
        public final long startMs;
        public final long stopMs;

        public XmltvProgram(String title, long startMs, long stopMs) {
            this.title = title;
            this.startMs = startMs;
            this.stopMs = stopMs;
        }
    }

    private static final java.util.Map<String, List<XmltvProgram>> XMLTV_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile String lastXmltvUrl = "";
    private static volatile long lastXmltvLoadedAt = 0L;

    private static long parseXmltvDate(String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0L;
        String s = raw.trim();
        try {
            java.text.SimpleDateFormat sdf = s.contains("+") || s.contains("-")
                    ? new java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US)
                    : new java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US);
            if (!s.contains("+") && !s.contains("-")) {
                sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            }
            java.util.Date d = sdf.parse(s);
            return d != null ? d.getTime() : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    public static void loadXmltvEpgAsync(String epgUrl, Runnable onLoaded) {
        if (epgUrl == null || epgUrl.trim().isEmpty()) return;
        final String url = epgUrl.trim();
        long now = System.currentTimeMillis();
        if (url.equals(lastXmltvUrl) && !XMLTV_CACHE.isEmpty() && (now - lastXmltvLoadedAt) < 1_800_000L) {
            if (onLoaded != null) onLoaded.run();
            return;
        }
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                conn.setInstanceFollowRedirects(true);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    if (url.toLowerCase(java.util.Locale.ROOT).endsWith(".gz")
                            || "gzip".equalsIgnoreCase(conn.getContentEncoding())) {
                        in = new java.util.zip.GZIPInputStream(new java.io.BufferedInputStream(in));
                    } else {
                        in = new java.io.BufferedInputStream(in);
                    }
                    org.xmlpull.v1.XmlPullParser parser = android.util.Xml.newPullParser();
                    parser.setInput(in, "UTF-8");

                    long curNow = System.currentTimeMillis();
                    long minKeep = curNow - 300_000L;
                    long maxKeep = curNow + 6 * 3_600_000L;

                    java.util.Map<String, List<XmltvProgram>> parsed = new java.util.HashMap<>();
                    String curChan = null;
                    long curStart = 0, curStop = 0;
                    String curTitle = null;
                    boolean inProg = false;

                    int ev = parser.getEventType();
                    while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                        if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                            String tag = parser.getName();
                            if ("programme".equalsIgnoreCase(tag)) {
                                curChan = parser.getAttributeValue(null, "channel");
                                curStart = parseXmltvDate(parser.getAttributeValue(null, "start"));
                                curStop = parseXmltvDate(parser.getAttributeValue(null, "stop"));
                                curTitle = null;
                                inProg = curChan != null && curStop > minKeep && curStart < maxKeep;
                            } else if (inProg && "title".equalsIgnoreCase(tag)) {
                                curTitle = parser.nextText();
                            }
                        } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG) {
                            if ("programme".equalsIgnoreCase(parser.getName())) {
                                if (inProg && curChan != null && curTitle != null && !curTitle.trim().isEmpty()) {
                                    String key = curChan.trim().toLowerCase(java.util.Locale.ROOT);
                                    List<XmltvProgram> lst = parsed.get(key);
                                    if (lst == null) {
                                        lst = new ArrayList<>();
                                        parsed.put(key, lst);
                                    }
                                    lst.add(new XmltvProgram(curTitle.trim(), curStart, curStop));
                                }
                                inProg = false;
                            }
                        }
                        ev = parser.next();
                    }
                    in.close();

                    if (!parsed.isEmpty()) {
                        for (List<XmltvProgram> lst : parsed.values()) {
                            java.util.Collections.sort(lst, (a, b) -> Long.compare(a.startMs, b.startMs));
                        }
                        XMLTV_CACHE.clear();
                        XMLTV_CACHE.putAll(parsed);
                        lastXmltvUrl = url;
                        lastXmltvLoadedAt = System.currentTimeMillis();
                        if (onLoaded != null) onLoaded.run();
                    }
                }
            } catch (Exception ex) {
                android.util.Log.w("LiveTvEngine", "EPG XMLTV error: " + ex.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "xmltv-epg-loader").start();
    }

    public static String getXmltvNowLine(String tvgId) {
        if (tvgId == null || tvgId.trim().isEmpty() || XMLTV_CACHE.isEmpty()) return null;
        List<XmltvProgram> lst = XMLTV_CACHE.get(tvgId.trim().toLowerCase(java.util.Locale.ROOT));
        if (lst == null || lst.isEmpty()) return null;
        long now = System.currentTimeMillis();
        XmltvProgram current = null;
        XmltvProgram next = null;
        for (XmltvProgram p : lst) {
            if (p.startMs <= now && p.stopMs > now) {
                current = p;
            } else if (p.startMs > now && next == null) {
                next = p;
            }
        }
        java.text.SimpleDateFormat tf = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
        if (current != null) {
            String line = "▶ " + current.title + " (" + tf.format(new java.util.Date(current.startMs))
                    + "–" + tf.format(new java.util.Date(current.stopMs)) + ")";
            if (next != null) {
                line += "  ·  Luego: " + next.title;
            }
            return line;
        }
        if (next != null) {
            return "⏭ " + tf.format(new java.util.Date(next.startMs)) + " " + next.title;
        }
        return null;
    }
}
