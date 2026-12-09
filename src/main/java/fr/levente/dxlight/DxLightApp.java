package fr.levente.dxlight;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.config.ConfigStore;
import fr.levente.dxlight.device.DxLightDevice;
import fr.levente.dxlight.protocol.DeviceInfo;
import fr.levente.dxlight.protocol.LedSegment;
import fr.levente.dxlight.ui.TrayApp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

/**
 * Lanceur.
 *
 * <pre>
 *   java -jar dx-light.jar              → icône dans la zone de notification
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
            case "tray" -> runTray(store);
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

    private static void runTray(ConfigStore store) throws Exception {
        LightController controller = new LightController(store, DxLightDevice::connect);
        controller.start();
        new TrayApp(controller, store).show();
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
