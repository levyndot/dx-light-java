package fr.levente.dxlight.config;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.sync.CaptureMode;
import fr.levente.dxlight.sync.LedLayout;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * Lecture / écriture de la configuration dans un fichier .properties lisible et éditable à la main.
 * Emplacement par défaut : %APPDATA%\dx-light-java\config.properties
 */
public final class ConfigStore {

    private final Path file;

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
        return fromProperties(p);
    }

    public void save(AppConfig config) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                toProperties(config).store(writer, """
                        DX Light Java - configuration
                         layout.start     : TOP_LEFT | TOP_RIGHT | BOTTOM_RIGHT | BOTTOM_LEFT (coin du connecteur, vu de face)
                         layout.direction : CLOCKWISE | COUNTER_CLOCKWISE (vu de face)
                         layout.offset    : décalage en LED si le ruban ne commence pas pile au coin
                         sync.display     : -1 = écran principal de Windows, sinon index (voir dx-light0.log)
                         sync.capture     : AUTO (DXGI puis GDI puis Robot) | DXGI | GDI | ROBOT
                         sync.maxSegments : plages de couleur max par image (48 ; la lampe se bloque si on en envoie trop)
                         sync.fps         : images capturées par seconde
                         sync.maxSendFps  : images envoyées à la lampe par seconde, au plus (30 ; au-delà, couleurs parasites)
                         layout.depth     : profondeur de la zone capturée (fraction de l'écran, 0.05 à 0.5)
                         color.blackThreshold : sous ce niveau (canal le plus fort, 0-255) la LED s'éteint
                         color.darkFade   : plage au-dessus du seuil où la LED remonte progressivement
                         color.gamma      : 1.0 = aucune correction, 2.2 = recommandé, plus haut = zones sombres plus éteintes
                         color.powerLimit : plafonne R+G+B à 255 par LED (protège l'alimentation USB)
                         color.wireOrder  : RGB | RBG | GRB | GBR | BRG | BGR
                         startup.mode     : SYNC | STATIC | OFF""");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture de " + file + " impossible", e);
        }
    }

    static AppConfig fromProperties(Properties p) {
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
                Boolean.parseBoolean(p.getProperty("color.powerLimit", String.valueOf(d.powerLimit()))),
                enumOf(p, "color.wireOrder", WireOrder.class, d.wireOrder()),
                Rgb.fromHex(p.getProperty("static.color", d.staticColor().toHex())),
                enumOf(p, "startup.mode", AppConfig.StartupMode.class, d.startupMode()));
    }

    static Properties toProperties(AppConfig c) {
        Properties p = new Properties();
        LedLayout l = c.layout();
        p.setProperty("layout.top", String.valueOf(l.top()));
        p.setProperty("layout.right", String.valueOf(l.right()));
        p.setProperty("layout.bottom", String.valueOf(l.bottom()));
        p.setProperty("layout.left", String.valueOf(l.left()));
        p.setProperty("layout.start", l.start().name());
        p.setProperty("layout.direction", l.direction().name());
        p.setProperty("layout.offset", String.valueOf(l.offset()));
        p.setProperty("layout.depth", String.valueOf(l.depth()));
        p.setProperty("sync.display", String.valueOf(c.displayIndex()));
        p.setProperty("sync.capture", c.captureMode().name());
        p.setProperty("sync.fps", String.valueOf(c.fps()));
        p.setProperty("sync.maxSegments", String.valueOf(c.maxSegments()));
        p.setProperty("sync.maxSendFps", String.valueOf(c.maxSendFps()));
        p.setProperty("sync.smoothing", String.valueOf(c.smoothing()));
        p.setProperty("color.brightness", String.valueOf(c.brightness()));
        p.setProperty("color.saturation", String.valueOf(c.saturation()));
        p.setProperty("color.blackThreshold", String.valueOf(c.blackThreshold()));
        p.setProperty("color.darkFade", String.valueOf(c.darkFade()));
        p.setProperty("color.gamma", String.valueOf(c.gamma()));
        p.setProperty("color.powerLimit", String.valueOf(c.powerLimit()));
        p.setProperty("color.wireOrder", c.wireOrder().name());
        p.setProperty("static.color", c.staticColor().toHex());
        p.setProperty("startup.mode", c.startupMode().name());
        return p;
    }

    private static int intOf(Properties p, String key, int fallback) {
        String v = p.getProperty(key);
        return v == null || v.isBlank() ? fallback : Integer.parseInt(v.trim());
    }

    private static double doubleOf(Properties p, String key, double fallback) {
        String v = p.getProperty(key);
        return v == null || v.isBlank() ? fallback : Double.parseDouble(v.trim().replace(',', '.'));
    }

    private static <E extends Enum<E>> E enumOf(Properties p, String key, Class<E> type, E fallback) {
        String v = p.getProperty(key);
        return v == null || v.isBlank() ? fallback : Enum.valueOf(type, v.trim().toUpperCase(Locale.ROOT));
    }
}
