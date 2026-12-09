package fr.levente.dxlight.config;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.daylight.DaylightSchedule;
import fr.levente.dxlight.sync.CaptureMode;
import fr.levente.dxlight.sync.LedLayout;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Lecture / écriture de la configuration dans un fichier .properties lisible et éditable à la main.
 * Emplacement par défaut : %APPDATA%\dx-light-java\config.properties
 * <p>
 * L'écriture est faite à la main (et non par {@link Properties#store}) pour garder un fichier propre :
 * sections commentées, pas d'échappement des caractères {@code = : #}, un point clé par ligne.
 */
public final class ConfigStore {

    private static final String NL = System.lineSeparator();
    private static final System.Logger LOG = System.getLogger(ConfigStore.class.getName());

    private final Path file;
    /** Problèmes rencontrés lors du dernier chargement (valeurs ignorées au profit des valeurs par défaut). */
    private final List<String> warnings = new ArrayList<>();

    public ConfigStore(Path file) {
        this.file = file;
    }

    public static ConfigStore defaultLocation() {
        String appData = System.getenv("APPDATA");
        Path base = appData != null ? Path.of(appData) : Path.of(System.getProperty("user.home"), ".config");
        return new ConfigStore(base.resolve("dx-light-java").resolve("config.properties"));
    }

    public Path file() {
        return file;
    }

    /** Charge la configuration ; crée le fichier avec les valeurs par défaut s'il n'existe pas. */
    public AppConfig load() {
        if (!Files.exists(file)) {
            AppConfig defaults = AppConfig.defaults();
            save(defaults);
            return defaults;
        }
        Properties p = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(reader);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture de " + file + " impossible", e);
        }
        warnings.clear();
        return fromProperties(p, warnings);
    }

    /** Contenu brut du fichier (pour l'éditeur de l'interface). */
    public String readRaw() {
        if (!Files.exists(file)) {
            save(AppConfig.defaults());
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Lecture de " + file + " impossible", e);
        }
    }

    /**
     * Remplace le fichier par un contenu saisi à la main, après l'avoir validé.
     *
     * @throws IllegalArgumentException si le contenu est invalide (le fichier n'est alors pas modifié)
     */
    public AppConfig writeRaw(String content) {
        Properties p = new Properties();
        try {
            p.load(new java.io.StringReader(content));
        } catch (IOException e) {
            throw new IllegalArgumentException("Contenu illisible : " + e.getMessage(), e);
        }
        List<String> problems = new ArrayList<>();
        AppConfig parsed;
        try {
            parsed = fromProperties(p, problems);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Fichier non enregistré. " + e.getMessage(), e);
        }
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("Fichier non enregistré. "
                    + String.join(" ", problems).replace(" Journée par défaut utilisée.", ""));
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture de " + file + " impossible", e);
        }
        warnings.clear();
        return parsed;
    }

    /** Erreurs du dernier chargement (vide si tout allait bien). */
    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public void save(AppConfig config) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, render(config), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture de " + file + " impossible", e);
        }
    }

    // ------------------------------------------------------------------ écriture

    static String render(AppConfig c) {
        Map<String, String> v = values(c);
        StringBuilder out = new StringBuilder();
        out.append("# DX Light Java - configuration").append(NL)
                .append("# Après modification : menu « Recharger la configuration ».").append(NL);

        section(out, "Disposition du ruban",
                "layout.top/right/bottom/left : LED par bord (bottom=0 si le ruban ne couvre que 3 côtés)",
                "layout.start     : TOP_LEFT | TOP_RIGHT | BOTTOM_RIGHT | BOTTOM_LEFT (coin du connecteur, vu de face)",
                "layout.direction : CLOCKWISE | COUNTER_CLOCKWISE (vu de face)",
                "layout.offset    : décalage en LED si le ruban ne commence pas pile au coin",
                "layout.depth     : profondeur de la zone capturée (fraction de l'écran, 0.05 à 0.5)");
        lines(out, v, "layout.");

        section(out, "Synchro écran",
                "sync.display     : -1 = écran principal de Windows, sinon index (voir dx-light0.log)",
                "sync.capture     : AUTO (DXGI puis GDI puis Robot) | DXGI | GDI | ROBOT",
                "sync.fps         : images capturées par seconde",
                "sync.maxSendFps  : images envoyées à la lampe par seconde, au plus (30 ; au-delà, couleurs parasites)",
                "sync.maxSegments : plages de couleur max par image (48 ; la lampe se bloque si on en envoie trop)",
                "sync.smoothing   : inertie des transitions (0 = instantané, 0.9 = très doux)");
        lines(out, v, "sync.");

        section(out, "Couleurs",
                "color.blackThreshold : sous ce niveau (canal le plus fort, 0-255) la LED s'éteint",
                "color.darkFade   : plage au-dessus du seuil où la LED remonte progressivement",
                "color.gamma      : 1.0 = aucune correction, 2.2 = recommandé, plus haut = zones sombres plus éteintes",
                "color.powerLimit : plafonne R+G+B à 255 par LED (protège l'alimentation USB)",
                "color.wireOrder  : RGB | RBG | GRB | GBR | BRG | BGR");
        lines(out, v, "color.");

        section(out, "Couleur fixe et démarrage",
                "startup.mode     : SYNC | STATIC | OFF | DAYLIGHT");
        lines(out, v, "static.");
        lines(out, v, "startup.");

        section(out, "Lumière du jour",
                "daylight.latitude / longitude : coordonnées du lieu, en degrés (pour les heures de lever et de coucher)",
                "daylight.keyframes : points clés « moment=horizon/ciel », séparés par « ; »",
                "  moment  : lever, midi ou coucher, avec un décalage en minutes (lever-20, coucher+30), ou une heure fixe (22:30)",
                "  couleurs: #RRGGBB pour le bas de l'écran (horizon), puis /#RRGGBB optionnel pour le haut (ciel)",
                "  Entre deux points clés, les couleurs passent progressivement de l'une à l'autre.",
                "  Menu « Aperçu de la journée » : déroule 24 h en 24 s pour régler les couleurs.");
        out.append("daylight.latitude=").append(v.get("daylight.latitude")).append(NL);
        out.append("daylight.longitude=").append(v.get("daylight.longitude")).append(NL);
        out.append("daylight.keyframes=");
        String[] keyframes = v.get("daylight.keyframes").split("\\s*;\\s*");
        for (int i = 0; i < keyframes.length; i++) {
            out.append(i == 0 ? "" : "    ").append(keyframes[i]);
            out.append(i < keyframes.length - 1 ? " ; \\" + NL : NL);
        }
        return out.toString();
    }

    private static void section(StringBuilder out, String title, String... comments) {
        out.append(NL).append("# ---- ").append(title).append(NL);
        for (String c : comments) {
            out.append("# ").append(c).append(NL);
        }
    }

    private static void lines(StringBuilder out, Map<String, String> values, String prefix) {
        values.forEach((key, value) -> {
            if (key.startsWith(prefix)) {
                out.append(key).append('=').append(value).append(NL);
            }
        });
    }

    static Map<String, String> values(AppConfig c) {
        Map<String, String> v = new LinkedHashMap<>();
        LedLayout l = c.layout();
        v.put("layout.top", String.valueOf(l.top()));
        v.put("layout.right", String.valueOf(l.right()));
        v.put("layout.bottom", String.valueOf(l.bottom()));
        v.put("layout.left", String.valueOf(l.left()));
        v.put("layout.start", l.start().name());
        v.put("layout.direction", l.direction().name());
        v.put("layout.offset", String.valueOf(l.offset()));
        v.put("layout.depth", String.valueOf(l.depth()));
        v.put("sync.display", String.valueOf(c.displayIndex()));
        v.put("sync.capture", c.captureMode().name());
        v.put("sync.fps", String.valueOf(c.fps()));
        v.put("sync.maxSendFps", String.valueOf(c.maxSendFps()));
        v.put("sync.maxSegments", String.valueOf(c.maxSegments()));
        v.put("sync.smoothing", String.valueOf(c.smoothing()));
        v.put("color.brightness", String.valueOf(c.brightness()));
        v.put("color.saturation", String.valueOf(c.saturation()));
        v.put("color.blackThreshold", String.valueOf(c.blackThreshold()));
        v.put("color.darkFade", String.valueOf(c.darkFade()));
        v.put("color.gamma", String.valueOf(c.gamma()));
        v.put("color.powerLimit", String.valueOf(c.powerLimit()));
        v.put("color.wireOrder", c.wireOrder().name());
        v.put("static.color", c.staticColor().toHex());
        v.put("startup.mode", c.startupMode().name());
        v.put("daylight.latitude", String.valueOf(c.daylight().latitude()));
        v.put("daylight.longitude", String.valueOf(c.daylight().longitude()));
        v.put("daylight.keyframes", c.daylight().keyframes());
        return v;
    }

    // ------------------------------------------------------------------ lecture

    static AppConfig fromProperties(Properties p) {
        return fromProperties(p, new ArrayList<>());
    }

    static AppConfig fromProperties(Properties p, List<String> warnings) {
        AppConfig d = AppConfig.defaults();
        LedLayout dl = d.layout();
        LedLayout layout = new LedLayout(
                intOf(p, "layout.top", dl.top()),
                intOf(p, "layout.right", dl.right()),
                intOf(p, "layout.bottom", dl.bottom()),
                intOf(p, "layout.left", dl.left()),
                enumOf(p, "layout.start", LedLayout.Corner.class, dl.start()),
                enumOf(p, "layout.direction", LedLayout.Direction.class, dl.direction()),
                intOf(p, "layout.offset", dl.offset()),
                doubleOf(p, "layout.depth", dl.depth()));
        DaylightConfig daylight = readDaylight(p, d.daylight(), warnings);
        return new AppConfig(
                layout,
                intOf(p, "sync.display", d.displayIndex()),
                enumOf(p, "sync.capture", CaptureMode.class, d.captureMode()),
                intOf(p, "sync.fps", d.fps()),
                intOf(p, "sync.maxSegments", d.maxSegments()),
                intOf(p, "sync.maxSendFps", d.maxSendFps()),
                doubleOf(p, "sync.smoothing", d.smoothing()),
                doubleOf(p, "color.brightness", d.brightness()),
                doubleOf(p, "color.saturation", d.saturation()),
                intOf(p, "color.blackThreshold", d.blackThreshold()),
                intOf(p, "color.darkFade", d.darkFade()),
                doubleOf(p, "color.gamma", d.gamma()),
                Boolean.parseBoolean(p.getProperty("color.powerLimit", String.valueOf(d.powerLimit())).trim()),
                enumOf(p, "color.wireOrder", WireOrder.class, d.wireOrder()),
                Rgb.fromHex(p.getProperty("static.color", d.staticColor().toHex()).trim()),
                enumOf(p, "startup.mode", AppConfig.StartupMode.class, d.startupMode()),
                daylight);
    }

    /** Une faute de frappe dans les points clés ne doit pas empêcher l'application de démarrer. */
    private static DaylightConfig readDaylight(Properties p, DaylightConfig defaults, List<String> warnings) {
        try {
            String keyframes = p.getProperty("daylight.keyframes", defaults.keyframes()).trim();
            return new DaylightConfig(
                    doubleOf(p, "daylight.latitude", defaults.latitude()),
                    doubleOf(p, "daylight.longitude", defaults.longitude()),
                    // Normalise l'écriture (espaces, sauts de ligne) pour un fichier toujours propre.
                    DaylightSchedule.formatKeyframes(DaylightSchedule.parseKeyframes(keyframes)));
        } catch (IllegalArgumentException e) {
            String message = "Lumière du jour : " + e.getMessage() + ". Journée par défaut utilisée.";
            LOG.log(System.Logger.Level.WARNING, message);
            warnings.add(message);
            return defaults;
        }
    }

    private static int intOf(Properties p, String key, int fallback) {
        String v = p.getProperty(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " : nombre entier attendu, « " + v.trim() + " » trouvé", e);
        }
    }

    private static double doubleOf(Properties p, String key, double fallback) {
        String v = p.getProperty(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(v.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " : nombre attendu, « " + v.trim() + " » trouvé", e);
        }
    }

    private static <E extends Enum<E>> E enumOf(Properties p, String key, Class<E> type, E fallback) {
        String v = p.getProperty(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + " : valeur « " + v.trim() + " » inconnue (attendu : "
                    + String.join(", ", java.util.Arrays.stream(type.getEnumConstants()).map(Enum::name).toList()) + ")", e);
        }
    }
}
