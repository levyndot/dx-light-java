package fr.levente.dxlight.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.levente.dxlight.LightController;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.config.AppConfig;
import fr.levente.dxlight.config.ConfigStore;
import fr.levente.dxlight.daylight.SunCalculator;
import fr.levente.dxlight.protocol.DeviceInfo;
import fr.levente.dxlight.sync.LedZone;
import fr.levente.dxlight.sync.RobotScreenSampler;
import fr.levente.dxlight.system.Autostart;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * API REST et interface web, servies par le serveur HTTP intégré au JDK.
 * <p>
 * Sécurité : écoute uniquement sur 127.0.0.1 ; les requêtes dont l'en-tête Host n'est pas local sont refusées
 * (protection contre le « DNS rebinding ») ; toute requête qui modifie quelque chose doit porter l'en-tête
 * {@code X-DxLight: 1}, qu'un site web tiers ne peut pas ajouter sans autorisation CORS (que l'on ne donne pas).
 *
 * <pre>
 * GET  /api/status                 état : mode, lampe, horaires solaires du jour
 * POST /api/mode        {mode}     SYNC | STATIC | OFF | DAYLIGHT | LAYOUT_TEST
 * GET  /api/config                 configuration (JSON structuré)
 * PUT  /api/config                 remplace la configuration, l'enregistre et l'applique
 * POST /api/config/reload          relit le fichier de configuration
 * GET  /api/config/raw             fichier de configuration brut (texte)
 * PUT  /api/config/raw             remplace le fichier brut (validé avant écriture)
 * GET  /api/displays               écrans détectés
 * GET  /api/layout                 position de chaque LED autour de l'écran (pour les dessins)
 * GET  /api/sun?lat=&amp;lon=&amp;date=    lever, midi solaire et coucher
 * POST /api/daylight/preview       aperçu de la journée en 24 s
 * GET  /api/leds                   couleurs actuelles des LED
 * GET  /api/leds/stream            idem en flux continu (Server-Sent Events, 10 images/s)
 * GET  /api/autostart              démarrage avec Windows : {supported, enabled, command}
 * PUT  /api/autostart   {enabled}  active ou désactive le démarrage avec Windows
 * GET  /api/logs?lines=            fin du journal
 * POST /api/quit                   quitte l'application
 * </pre>
 */
public final class ApiServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 7979;

    private static final System.Logger LOG = System.getLogger(ApiServer.class.getName());
    private static final String CSRF_HEADER = "X-DxLight";
    private static final long STREAM_PERIOD_MS = 100;

    private final LightController controller;
    private final ConfigStore store;
    private final Autostart autostart;
    private final Path logFile;
    private final Runnable onQuit;
    private final int port;
    private final HttpServer server;
    private final ExecutorService executor = Executors.newCachedThreadPool(
            Thread.ofPlatform().daemon().name("dxlight-http-", 0).factory());

    public ApiServer(LightController controller, ConfigStore store, Autostart autostart, Path logFile, int port,
                     Runnable onQuit)
            throws IOException {
        this.controller = controller;
        this.store = store;
        this.autostart = autostart;
        this.logFile = logFile;
        this.onQuit = onQuit;
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        this.port = server.getAddress().getPort();
        server.setExecutor(executor);
        server.createContext("/", this::handle);
    }

    public void start() {
        server.start();
        LOG.log(System.Logger.Level.INFO, "Interface disponible sur {0}", url());
    }

    public URI url() {
        return URI.create("http://localhost:" + port + "/");
    }

    public int port() {
        return port;
    }

    // ------------------------------------------------------------------ routage

    private void handle(HttpExchange ex) throws IOException {
        // Attention : dans un try-with-resources, le catch s'exécute APRÈS la fermeture de la ressource.
        // Les erreurs sont donc interceptées dans un try interne, pendant que l'échange est encore ouvert.
        try (ex) {
            try {
                dispatch(ex);
            } catch (IllegalArgumentException e) {
                sendJson(ex, 400, error(e.getMessage()));
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Erreur sur " + ex.getRequestURI(), e);
                sendJson(ex, 500, error(e.getMessage() == null ? e.toString() : e.getMessage()));
            }
        }
    }

    private void dispatch(HttpExchange ex) throws IOException {
        if (!isLocalHost(ex)) {
            send(ex, 403, "text/plain", "Accès refusé");
            return;
        }
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        if (!path.startsWith("/api/")) {
            serveStatic(ex, path);
            return;
        }
        if (!"GET".equals(method) && !"1".equals(ex.getRequestHeaders().getFirst(CSRF_HEADER))) {
            sendJson(ex, 403, error("En-tête " + CSRF_HEADER + " manquant"));
            return;
        }
        route(ex, method, path);
    }

    private void route(HttpExchange ex, String method, String path) throws IOException {
        switch (method + " " + path) {
            case "GET /api/status" -> sendJson(ex, 200, status());
            case "POST /api/mode" -> {
                String mode = String.valueOf(body(ex).get("mode")).toUpperCase(Locale.ROOT);
                controller.setMode(LightController.Mode.valueOf(mode));
                sendJson(ex, 200, status());
            }
            case "GET /api/config" -> sendJson(ex, 200, ConfigJson.toJson(controller.config()));
            case "PUT /api/config" -> {
                AppConfig updated = ConfigJson.fromJson(body(ex), controller.config());
                controller.updateConfig(updated);
                sendJson(ex, 200, ConfigJson.toJson(controller.config()));
            }
            case "POST /api/config/reload" -> {
                controller.reloadConfig();
                Map<String, Object> result = new LinkedHashMap<>(ConfigJson.toJson(controller.config()));
                result.put("warnings", store.warnings());
                sendJson(ex, 200, result);
            }
            case "GET /api/config/raw" -> send(ex, 200, "text/plain; charset=utf-8", store.readRaw());
            case "PUT /api/config/raw" -> {
                controller.replaceRawConfig(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                sendJson(ex, 200, ConfigJson.toJson(controller.config()));
            }
            case "GET /api/displays" -> sendJson(ex, 200, displays());
            case "GET /api/layout" -> sendJson(ex, 200, layout());
            case "GET /api/sun" -> sendJson(ex, 200, sun(query(ex)));
            case "POST /api/daylight/preview" -> {
                controller.previewDaylight();
                sendJson(ex, 200, status());
            }
            case "GET /api/leds" -> sendJson(ex, 200, ledsAsHex());
            case "GET /api/leds/stream" -> streamLeds(ex);
            case "GET /api/autostart" -> sendJson(ex, 200, autostart());
            case "PUT /api/autostart" -> {
                if (!(body(ex).get("enabled") instanceof Boolean enabled)) {
                    throw new IllegalArgumentException("enabled : true ou false attendu");
                }
                try {
                    autostart.setEnabled(enabled);
                } catch (IllegalStateException e) {
                    throw new IllegalArgumentException(e.getMessage(), e);
                }
                sendJson(ex, 200, autostart());
            }
            case "GET /api/logs" -> sendJson(ex, 200, logs(query(ex)));
            case "POST /api/quit" -> {
                sendJson(ex, 200, Map.of("quitting", true));
                Thread.ofPlatform().start(onQuit);
            }
            default -> sendJson(ex, 404, error("Route inconnue : " + method + " " + path));
        }
    }

    // ------------------------------------------------------------------ contenus

    private Map<String, Object> status() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("mode", controller.mode().name());
        s.put("connected", controller.isConnected());
        DeviceInfo info = controller.deviceInfo().orElse(null);
        s.put("device", info == null ? null : Map.of(
                "modelId", info.modelId(), "firmware", info.firmwareVersion(), "lamps", info.lampsAmount(),
                "displaySize", info.displaySize(), "uuid", info.uuid()));
        AppConfig c = controller.config();
        s.put("sun", sunTimes(LocalDate.now(), c.daylight().latitude(), c.daylight().longitude()));
        s.put("configFile", store.file().toString());
        s.put("warnings", store.warnings());
        return s;
    }

    private Map<String, Object> autostart() {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("supported", autostart.isSupported());
        a.put("enabled", autostart.isEnabled());
        a.put("command", autostart.command().orElse(null));
        return a;
    }

    private static List<Object> displays() {
        List<Object> list = new ArrayList<>();
        list.add(Map.of("index", AppConfig.PRIMARY_DISPLAY, "label", "Écran principal (automatique)"));
        List<String> descriptions;
        try {
            descriptions = RobotScreenSampler.describeDisplays();
        } catch (java.awt.HeadlessException e) {
            descriptions = List.of(); // pas d'écran détectable (session sans affichage)
        }
        for (int i = 0; i < descriptions.size(); i++) {
            list.add(Map.of("index", i, "label", descriptions.get(i)));
        }
        return list;
    }

    /** Centre de la zone de chaque LED (0..1) et son bord : l'interface dessine le ruban avec. */
    private List<Object> layout() {
        List<Object> list = new ArrayList<>();
        for (LedZone z : controller.config().layout().zones()) {
            list.add(Map.of("x", round((z.x0() + z.x1()) / 2), "y", round((z.y0() + z.y1()) / 2),
                    "edge", z.edge().name()));
        }
        return list;
    }

    private Map<String, Object> sun(Map<String, String> q) {
        AppConfig c = controller.config();
        double lat = q.containsKey("lat") ? Double.parseDouble(q.get("lat")) : c.daylight().latitude();
        double lon = q.containsKey("lon") ? Double.parseDouble(q.get("lon")) : c.daylight().longitude();
        LocalDate date = q.containsKey("date") ? LocalDate.parse(q.get("date")) : LocalDate.now();
        return sunTimes(date, lat, lon);
    }

    private static Map<String, Object> sunTimes(LocalDate date, double lat, double lon) {
        SunCalculator.SunTimes t = SunCalculator.compute(date, lat, lon, ZoneId.systemDefault());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date.toString());
        m.put("sunrise", minutes(t.sunrise()));
        m.put("noon", minutes(t.solarNoon()));
        m.put("sunset", minutes(t.sunset()));
        m.put("polarDay", t.polarDay());
        return m;
    }

    /** Minutes depuis minuit (décimales), ou null. */
    private static Double minutes(LocalTime time) {
        return time == null ? null : time.toSecondOfDay() / 60.0;
    }

    private List<String> ledsAsHex() {
        return controller.currentLeds().stream().map(Rgb::toHex).toList();
    }

    private Map<String, Object> logs(Map<String, String> q) throws IOException {
        int lines = q.containsKey("lines") ? Integer.parseInt(q.get("lines")) : 300;
        List<String> all = Files.exists(logFile)
                ? Files.readAllLines(logFile, StandardCharsets.UTF_8) : List.of();
        return Map.of("file", logFile.toString(),
                "lines", all.subList(Math.max(0, all.size() - lines), all.size()));
    }

    /** Server-Sent Events : envoie les couleurs des LED dès qu'elles changent (au plus 10 fois par seconde). */
    private void streamLeds(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, 0);
        OutputStream out = ex.getResponseBody();
        String last = null;
        long lastKeepAlive = System.currentTimeMillis();
        try {
            while (!Thread.currentThread().isInterrupted()) {
                String current = Json.write(ledsAsHex());
                long now = System.currentTimeMillis();
                if (!current.equals(last)) {
                    out.write(("data: " + current + "\n\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    last = current;
                    lastKeepAlive = now;
                } else if (now - lastKeepAlive > 15_000) {
                    out.write(": ok\n\n".getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    lastKeepAlive = now;
                }
                Thread.sleep(STREAM_PERIOD_MS);
            }
        } catch (IOException e) {
            // onglet fermé : fin normale du flux
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ fichiers de l'interface

    private void serveStatic(HttpExchange ex, String path) throws IOException {
        String resource = path.equals("/") ? "index.html" : path.substring(1);
        if (resource.contains("..")) {
            send(ex, 400, "text/plain", "Chemin invalide");
            return;
        }
        InputStream in = ApiServer.class.getResourceAsStream("/web/" + resource);
        if (in == null && !resource.contains(".")) {
            in = ApiServer.class.getResourceAsStream("/web/index.html"); // routes de l'application Angular
            resource = "index.html";
        }
        if (in == null) {
            send(ex, 404, "text/plain; charset=utf-8", resource.equals("index.html")
                    ? "Interface absente du jar : compilez avec Maven sans -DskipFrontend."
                    : "Introuvable : " + resource);
            return;
        }
        try (InputStream content = in) {
            byte[] bytes = content.readAllBytes();
            ex.getResponseHeaders().set("Content-Type", contentType(resource));
            ex.getResponseHeaders().set("Cache-Control", resource.equals("index.html") ? "no-cache" : "max-age=86400");
            ex.sendResponseHeaders(200, bytes.length);
            ex.getResponseBody().write(bytes);
        }
    }

    private static String contentType(String file) {
        String ext = file.substring(file.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return switch (ext) {
            case "html" -> "text/html; charset=utf-8";
            case "js", "mjs" -> "text/javascript; charset=utf-8";
            case "css" -> "text/css; charset=utf-8";
            case "json" -> "application/json; charset=utf-8";
            case "svg" -> "image/svg+xml";
            case "png" -> "image/png";
            case "ico" -> "image/x-icon";
            case "woff2" -> "font/woff2";
            case "txt" -> "text/plain; charset=utf-8";
            default -> "application/octet-stream";
        };
    }

    // ------------------------------------------------------------------ outils HTTP

    private boolean isLocalHost(HttpExchange ex) {
        String host = ex.getRequestHeaders().getFirst("Host");
        if (host == null) {
            return false;
        }
        String name = host.contains(":") && !host.startsWith("[") ? host.substring(0, host.lastIndexOf(':')) : host;
        return name.equalsIgnoreCase("localhost") || name.equals("127.0.0.1") || name.equals("[::1]");
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        String text = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return text.isBlank() ? Map.of() : Json.parseObject(text);
    }

    private static Map<String, String> query(HttpExchange ex) {
        Map<String, String> q = new LinkedHashMap<>();
        String raw = ex.getRequestURI().getRawQuery();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                String[] kv = pair.split("=", 2);
                q.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                        kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
            }
        }
        return q;
    }

    private static Map<String, Object> error(String message) {
        return Map.of("error", message == null ? "Erreur inconnue" : message);
    }

    private static double round(double v) {
        return Math.round(v * 10000) / 10000.0;
    }

    private static void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body));
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            ex.getResponseBody().write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
