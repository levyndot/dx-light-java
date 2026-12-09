package fr.levente.dxlight;

import fr.levente.dxlight.color.ColorProcessor;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.config.AppConfig;
import fr.levente.dxlight.config.ConfigStore;
import fr.levente.dxlight.daylight.DaylightEngine;
import fr.levente.dxlight.device.DxLightDevice;
import fr.levente.dxlight.protocol.DeviceInfo;
import fr.levente.dxlight.protocol.LedSegment;
import fr.levente.dxlight.sync.CaptureMode;
import fr.levente.dxlight.sync.LedLayout;
import fr.levente.dxlight.sync.LedZone;
import fr.levente.dxlight.sync.RobotScreenSampler;
import fr.levente.dxlight.sync.ScreenSampler;
import fr.levente.dxlight.sync.ScreenSyncEngine;
import fr.levente.dxlight.sync.SegmentEncoder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Point d'entrée métier : gère la connexion (et la reconnexion) à la lampe et le mode actif.
 * Les interfaces (zone de notification, ligne de commande, API REST) ne font qu'appeler ce contrôleur.
 */
public final class LightController implements AutoCloseable {

    public enum Mode { SYNC, STATIC, OFF, LAYOUT_TEST, DAYLIGHT }

    private static final System.Logger LOG = System.getLogger(LightController.class.getName());
    private static final long WATCHDOG_PERIOD_S = 3;

    private final ConfigStore store;
    private final Supplier<DxLightDevice> connector;
    private final ScheduledExecutorService watchdog =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("dxlight-watchdog").factory());

    private AppConfig config;
    private DxLightDevice device;
    private ScreenSyncEngine engine;
    private DaylightEngine daylight;
    /** Capture d'écran conservée d'une synchro à l'autre : la recréer (surtout en DXGI) est coûteux et fragile. */
    private ScreenSampler sampler;
    private int samplerDisplay;
    private CaptureMode samplerMode;
    private Mode mode;
    /** Dernières couleurs envoyées (logiques, une par LED) : pour l'aperçu en direct de l'interface. */
    private volatile List<Rgb> currentLeds = List.of();

    public LightController(ConfigStore store, Supplier<DxLightDevice> connector) {
        this.store = store;
        this.connector = connector;
        this.config = store.load();
        this.mode = switch (config.startupMode()) {
            case SYNC -> Mode.SYNC;
            case STATIC -> Mode.STATIC;
            case OFF -> Mode.OFF;
            case DAYLIGHT -> Mode.DAYLIGHT;
        };
    }

    /** Se connecte et applique le mode de démarrage, puis surveille la connexion. */
    public void start() {
        ensureConnected();
        watchdog.scheduleWithFixedDelay(this::checkConnection, WATCHDOG_PERIOD_S, WATCHDOG_PERIOD_S, TimeUnit.SECONDS);
    }

    public synchronized Mode mode() {
        return mode;
    }

    public synchronized AppConfig config() {
        return config;
    }

    public synchronized Optional<DeviceInfo> deviceInfo() {
        return device == null ? Optional.empty() : device.info();
    }

    public synchronized boolean isConnected() {
        return device != null && device.isAlive();
    }

    public List<Rgb> currentLeds() {
        return currentLeds;
    }

    public synchronized void setMode(Mode newMode) {
        apply(newMode);
    }

    /** Remplace toute la configuration (interface web), l'enregistre et l'applique. */
    public synchronized void updateConfig(AppConfig newConfig) {
        config = newConfig;
        store.save(config);
        apply(mode);
    }

    /**
     * Remplace le fichier de configuration par un contenu saisi à la main, puis l'applique.
     *
     * @throws IllegalArgumentException si le contenu est invalide (rien n'est modifié)
     */
    public synchronized void replaceRawConfig(String content) {
        config = store.writeRaw(content);
        apply(mode);
    }

    public synchronized void startSync() {
        apply(Mode.SYNC);
    }

    public synchronized void showStaticColor(Rgb color) {
        config = config.withStaticColor(color);
        store.save(config);
        apply(Mode.STATIC);
    }

    public synchronized void turnOff() {
        apply(Mode.OFF);
    }

    /** Couleurs qui suivent la course du soleil. */
    public synchronized void startDaylight() {
        apply(Mode.DAYLIGHT);
    }

    /** Déroule une journée complète en 24 s, puis reprend l'heure réelle. */
    public synchronized void previewDaylight() {
        if (mode != Mode.DAYLIGHT || daylight == null) {
            apply(Mode.DAYLIGHT);
        }
        if (daylight != null) {
            daylight.preview(Duration.ofSeconds(24));
        }
    }

    /** Colore chaque bord différemment pour vérifier la disposition du ruban. */
    public synchronized void showLayoutTest() {
        apply(Mode.LAYOUT_TEST);
    }

    public synchronized void setBrightness(double brightness) {
        config = config.withBrightness(brightness);
        store.save(config);
        apply(mode);
    }

    /** Choisit l'écran suivi par la synchro ({@link AppConfig#PRIMARY_DISPLAY} = écran principal). */
    public synchronized void setDisplay(int displayIndex) {
        config = config.withDisplayIndex(displayIndex);
        store.save(config);
        if (mode == Mode.SYNC) {
            apply(Mode.SYNC);
        }
    }

    /** Relit le fichier de configuration (après édition manuelle). */
    public synchronized void reloadConfig() {
        config = store.load();
        apply(mode);
    }

    public synchronized void rememberCurrentModeAtStartup() {
        AppConfig.StartupMode startup = switch (mode) {
            case SYNC -> AppConfig.StartupMode.SYNC;
            case STATIC -> AppConfig.StartupMode.STATIC;
            case DAYLIGHT -> AppConfig.StartupMode.DAYLIGHT;
            case OFF, LAYOUT_TEST -> AppConfig.StartupMode.OFF;
        };
        config = config.withStartupMode(startup);
        store.save(config);
    }

    // ------------------------------------------------------------------ interne

    private void apply(Mode newMode) {
        mode = newMode;
        stopEngine();
        if (device == null) {
            return;
        }
        ColorProcessor processor = config.colorProcessor();
        int lamps = config.layout().ledCount();
        switch (newMode) {
            case SYNC -> {
                // Comme le logiciel d'origine : une commande de couleur (0x86) avant le flux de synchro,
                // ce qui sort la lampe d'un éventuel état "éteint" laissé par une commande 0x97.
                device.setColor(Rgb.BLACK, lamps);
                engine = new ScreenSyncEngine(obtainSampler(), config.layout(),
                        config.smoothing(), processor, config.fps(), config.maxSegments(), config.maxSendFps(), output(device));
                engine.start();
            }
            case STATIC -> {
                Rgb color = config.staticColorProcessor().process(config.staticColor());
                device.setColor(color, lamps);
                record(List.of(new LedSegment(1, color, lamps)));
            }
            // On éteint par une couleur noire et pas par 0x97 : cette commande laisse la lampe dans un état
            // où elle ignore ensuite les trames de synchro (jusqu'à débranchement).
            case OFF -> {
                device.setColor(Rgb.BLACK, lamps);
                record(List.of(new LedSegment(1, Rgb.BLACK, lamps)));
            }
            case LAYOUT_TEST -> {
                List<LedSegment> pattern = layoutTestPattern(config.layout(), processor);
                device.setSegments(pattern);
                record(pattern);
            }
            case DAYLIGHT -> {
                device.setColor(Rgb.BLACK, lamps);
                // Couleurs choisies à la main : pas de seuil de noir ni de gamma, seulement luminosité et protections.
                daylight = new DaylightEngine(config.daylight().schedule(), config.layout().zones(),
                        config.staticColorProcessor(), config.maxSegments(), output(device), LocalDateTime::now);
                daylight.start();
            }
        }
    }

    /** Envoie les trames à la lampe et les retient pour l'aperçu de l'interface. */
    private Consumer<List<LedSegment>> output(DxLightDevice target) {
        return frame -> {
            record(frame);
            target.sendSyncFrame(frame);
        };
    }

    private void record(List<LedSegment> frame) {
        WireOrder wires = config.wireOrder();
        Rgb[] leds = new Rgb[config.layout().ledCount()];
        java.util.Arrays.fill(leds, Rgb.BLACK);
        for (LedSegment segment : frame) {
            Rgb logical = wires.invert(segment.color());
            for (int i = segment.start(); i <= Math.min(segment.end(), leds.length); i++) {
                leds[i - 1] = logical;
            }
        }
        currentLeds = List.of(leds);
    }

    static List<LedSegment> layoutTestPattern(LedLayout layout, ColorProcessor processor) {
        List<LedZone> zones = layout.zones();
        List<Rgb> colors = new java.util.ArrayList<>(zones.size());
        for (int i = 0; i < zones.size(); i++) {
            Rgb c = i == 0 ? Rgb.WHITE : switch (zones.get(i).edge()) {
                case TOP -> new Rgb(255, 0, 0);
                case RIGHT -> new Rgb(0, 255, 0);
                case BOTTOM -> new Rgb(0, 0, 255);
                case LEFT -> new Rgb(255, 200, 0);
            };
            colors.add(processor.process(c));
        }
        return SegmentEncoder.encode(colors);
    }

    private synchronized void checkConnection() {
        if (device != null && !device.isAlive()) {
            LOG.log(System.Logger.Level.WARNING, "Lampe déconnectée, tentative de reconnexion…");
            stopEngine();
            device.close();
            device = null;
        }
        ensureConnected();
    }

    private synchronized void ensureConnected() {
        if (device != null) {
            return;
        }
        try {
            device = connector.get();
            DeviceInfo info = device.readInfo();
            LOG.log(System.Logger.Level.INFO, "Connecté : modèle {0}, firmware {1}, {2} LED, écran {3}\"",
                    info.modelId(), info.firmwareVersion(), info.lampsAmount(), info.displaySize());
            if (info.lampsAmount() != config.layout().ledCount()) {
                LOG.log(System.Logger.Level.WARNING, "La lampe annonce {0} LED mais la disposition en compte {1}",
                        info.lampsAmount(), config.layout().ledCount());
            }
            apply(mode);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.DEBUG, "Connexion impossible : {0}", e.getMessage());
            if (device != null) {
                device.close();
                device = null;
            }
        }
    }

    private void stopEngine() {
        if (engine != null) {
            engine.close();
            engine = null;
        }
        if (daylight != null) {
            daylight.close();
            daylight = null;
        }
    }

    /** Réutilise la capture existante si l'écran et la méthode n'ont pas changé. */
    private ScreenSampler obtainSampler() {
        if (sampler != null && samplerDisplay == config.displayIndex() && samplerMode == config.captureMode()) {
            return sampler;
        }
        closeSampler();
        RobotScreenSampler.describeDisplays().forEach(d -> LOG.log(System.Logger.Level.INFO, d));
        sampler = ScreenSampler.forDisplay(config.displayIndex(), config.captureMode());
        samplerDisplay = config.displayIndex();
        samplerMode = config.captureMode();
        return sampler;
    }

    private void closeSampler() {
        if (sampler != null) {
            LOG.log(System.Logger.Level.INFO, "Fermeture de la capture d'écran");
            sampler.close();
            sampler = null;
        }
    }

    @Override
    public synchronized void close() {
        watchdog.shutdownNow();
        stopEngine();
        closeSampler();
        if (device != null) {
            try {
                device.setColor(Rgb.BLACK, config.layout().ledCount());
            } finally {
                device.close();
                device = null;
            }
        }
    }
}
