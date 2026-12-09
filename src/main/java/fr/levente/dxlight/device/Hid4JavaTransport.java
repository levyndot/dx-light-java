package fr.levente.dxlight.device;

import org.hid4java.HidDevice;
import org.hid4java.HidManager;
import org.hid4java.HidServices;
import org.hid4java.HidServicesSpecification;
import org.hid4java.ScanMode;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;

/**
 * Transport HID basé sur hid4java (hidapi). Fonctionne sous Windows, macOS et Linux.
 */
public final class Hid4JavaTransport implements HidTransport {

    private static final System.Logger LOG = System.getLogger(Hid4JavaTransport.class.getName());
    private static final byte REPORT_ID = 0;

    private final HidServices services;
    private final HidDevice device;

    private Hid4JavaTransport(HidServices services, HidDevice device) {
        this.services = services;
        this.device = device;
    }

    /** Recherche la lampe branchée et ouvre la connexion. */
    public static Hid4JavaTransport openFirst() {
        HidServicesSpecification spec = new HidServicesSpecification();
        // Pas de scan périodique : la reconnexion est gérée par LightController.
        spec.setScanMode(ScanMode.NO_SCAN);
        spec.setAutoShutdown(false);
        HidServices services = HidManager.getHidServices(spec);

        HidDevice candidate = services.getAttachedHidDevices().stream()
                .filter(d -> d.getVendorId() == DeviceIds.VENDOR_ID && d.getProductId() == DeviceIds.PRODUCT_ID)
                .min(Comparator.comparingInt(Hid4JavaTransport::preference))
                .orElseThrow(() -> {
                    services.shutdown();
                    return new DeviceNotFoundException("Lampe introuvable (VID 0x1A86 / PID 0xFE07). Est-elle branchée ?");
                });

        if (candidate.isClosed() && !candidate.open()) {
            services.shutdown();
            throw new DeviceNotFoundException("Impossible d'ouvrir la lampe : " + candidate.getLastErrorMessage()
                    + ". Fermez DX Light s'il est lancé.");
        }
        LOG.log(System.Logger.Level.INFO, "Lampe ouverte : {0}", candidate.getPath());
        return new Hid4JavaTransport(services, candidate);
    }

    /** Préfère l'interface 0 annoncée par le fabricant ROBOBLOQ. */
    private static int preference(HidDevice d) {
        int score = 0;
        if (d.getInterfaceNumber() != DeviceIds.INTERFACE) {
            score += 2;
        }
        if (!DeviceIds.MANUFACTURER.equalsIgnoreCase(String.valueOf(d.getManufacturer()))) {
            score += 1;
        }
        return score;
    }

    @Override
    public void write(byte[] report) {
        if (report.length > REPORT_SIZE) {
            throw new IllegalArgumentException("Rapport HID trop long : " + report.length);
        }
        int written = device.write(report, REPORT_SIZE, REPORT_ID);
        if (written < 0) {
            throw new IllegalStateException("Écriture HID échouée : " + device.getLastErrorMessage());
        }
    }

    @Override
    public Optional<byte[]> read(int timeoutMillis) {
        byte[] buffer = new byte[REPORT_SIZE];
        int count = device.read(buffer, timeoutMillis);
        if (count < 0) {
            throw new IllegalStateException("Lecture HID échouée : " + device.getLastErrorMessage());
        }
        return count == 0 ? Optional.empty() : Optional.of(Arrays.copyOf(buffer, count));
    }

    @Override
    public void close() {
        try {
            device.close();
        } finally {
            services.shutdown();
        }
    }
}
