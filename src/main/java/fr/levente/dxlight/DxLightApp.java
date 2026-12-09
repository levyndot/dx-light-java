package fr.levente.dxlight;

import fr.levente.dxlight.api.ApiServer;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.config.ConfigStore;
import fr.levente.dxlight.device.DxLightDevice;
import fr.levente.dxlight.protocol.DeviceInfo;
import fr.levente.dxlight.protocol.LedSegment;
import fr.levente.dxlight.system.Autostart;
import fr.levente.dxlight.ui.TrayApp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

/**
 * Lanceur.
 *
 * <pre>
 *   java -jar dx-light.jar              → icône + interface web (http://localhost:7979)
 *   java -jar dx-light.jar --no-ui      → icône seule, sans ouvrir le navigateur (démarrage de Windows)
 *   java -jar dx-light.jar info         → informations de la lampe
 *   java -jar dx-light.jar color #FF8800
 *   java -jar dx-light.jar off
 *   java -jar dx-light.jar chase        → allume les LED une par une (repérage du sens)
 *   java -jar dx-light.jar sync         → synchro écran sans interface
 * </pre>
 */
public final class DxLightApp {

    private DxLightApp() {
    }

    public static void main(String[] args) throws Exception {
        String command = args.length == 0 ? "tray" : args[0].toLowerCase(Locale.ROOT);
        ConfigStore store = ConfigStore.defaultLocation();
        LogSetup.toFile(store.file().resolveSibling("dx-light.log"));
        switch (command) {
            case "tray" -> runTray(store, !List.of(args).contains("--no-ui"));
            case "--no-ui" -> runTray(store, false);
            case "sync" -> runHeadlessSync(store);
            case "info" -> withDevice(device -> System.out.println(describe(device.readInfo())));
            case "color" -> withDevice(device -> {
                DeviceInfo info = device.readInfo();
                device.setColor(Rgb.fromHex(requireArg(args, "couleur #RRGGBB")), info.lampsAmount());
            });
            case "off" -> withDevice(device -> device.setColor(Rgb.BLACK, device.readInfo().lampsAmount()));
            case "chase" -> withDevice(DxLightApp::chase);
            default -> {
                System.err.println("Commande inconnue : " + command);
                System.err.println("Commandes : tray | sync | info | color #RRGGBB | off | chase");
                System.exit(2);
            }
        }
    }

    /**
     * Mode normal : icône dans la zone de notification + interface web locale.
     *
     * @param openInterface ouvre l'interface dans le navigateur au démarrage
     */
    private static void runTray(ConfigStore store, boolean openInterface) throws Exception {
        LightController controller = new LightController(store, DxLightDevice::connect);
        controller.start();
        Autostart autostart = Autostart.forCurrentPlatform(store.file().getParent());
        try {
            autostart.refreshIfMoved();
        } catch (IllegalStateException e) {
            System.getLogger(DxLightApp.class.getName()).log(System.Logger.Level.WARNING, e.getMessage());
        }

        TrayApp[] tray = new TrayApp[1];
        ApiServer[] api = new ApiServer[1];
        Runnable shutdown = () -> {
            if (tray[0] != null) {
                tray[0].remove();
            }
            if (api[0] != null) {
                api[0].close();
            }
            controller.close();
            System.exit(0);
        };
        int port = Integer.getInteger("dxlight.port", ApiServer.DEFAULT_PORT);
        try {
            api[0] = new ApiServer(controller, store, autostart, logFile(store), port, shutdown);
            api[0].start();
        } catch (java.net.BindException e) {
            // Une autre instance tourne déjà : on lui laisse la place et on ouvre son interface.
            System.err.println("DX Light Java est déjà lancé (port " + port + " occupé).");
            java.awt.Desktop.getDesktop().browse(java.net.URI.create("http://localhost:" + port + "/"));
            controller.close();
            System.exit(0);
        }
        tray[0] = new TrayApp(controller, store, autostart, api[0].url(), shutdown);
        tray[0].show();
        if (openInterface) {
            tray[0].openInterface();
        }
    }

    private static java.nio.file.Path logFile(ConfigStore store) {
        return store.file().resolveSibling("dx-light0.log");
    }

    private static void runHeadlessSync(ConfigStore store) throws InterruptedException {
        LightController controller = new LightController(store, DxLightDevice::connect);
        CountDownLatch stop = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            controller.close();
            stop.countDown();
        }));
        controller.start();
        controller.startSync();
        System.out.println("Synchro écran en cours. Ctrl+C pour arrêter.");
        stop.await();
    }

    private static void chase(DxLightDevice device) {
        DeviceInfo info = device.readInfo();
        int n = info.lampsAmount();
        System.out.println("Défilement sur " + n + " LED (LED n°1 en rouge, puis blanc)…");
        for (int i = 1; i <= n; i++) {
            List<LedSegment> segments = new ArrayList<>();
            if (i > 1) {
                segments.add(new LedSegment(1, Rgb.BLACK, i - 1));
            }
            segments.add(LedSegment.single(i, i == 1 ? new Rgb(255, 0, 0) : new Rgb(80, 80, 80)));
            if (i < n) {
                segments.add(new LedSegment(i + 1, Rgb.BLACK, n));
            }
            device.setSegments(segments);
            sleep(60);
        }
        device.setColor(Rgb.BLACK, n);
    }

    private interface DeviceAction {
        void run(DxLightDevice device);
    }

    private static void withDevice(DeviceAction action) {
        try (DxLightDevice device = DxLightDevice.connect()) {
            action.run(device);
        }
    }

    private static String describe(DeviceInfo i) {
        return "Modèle    : " + i.modelId() + System.lineSeparator()
                + "UUID      : " + i.uuid() + System.lineSeparator()
                + "Firmware  : " + i.firmwareVersion() + System.lineSeparator()
                + "LED       : " + i.lampsAmount() + System.lineSeparator()
                + "Écran     : " + i.displaySize() + "\"";
    }

    private static String requireArg(String[] args, String what) {
        if (args.length < 2) {
            throw new IllegalArgumentException("Argument manquant : " + what);
        }
        return args[1];
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
