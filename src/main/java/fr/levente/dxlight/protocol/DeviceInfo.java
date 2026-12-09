package fr.levente.dxlight.protocol;

import java.util.HexFormat;

/**
 * Informations renvoyées par la commande {@link Command#READ_DEVICE_INFO}.
 *
 * @param modelId          identifiant du modèle (ex. "000609" = pc_sync_backlight)
 * @param uuid             identifiant unique de la lampe
 * @param firmwareVersion  version du firmware (ex. "1.8.2")
 * @param lampsAmount      nombre de LED du ruban
 * @param displaySize      taille d'écran configurée, en pouces
 */
public record DeviceInfo(String modelId, String uuid, String firmwareVersion, int lampsAmount, int displaySize) {

    private static final HexFormat HEX = HexFormat.of();
    private static final int MIN_RESPONSE_LENGTH = 24;

    public static DeviceInfo parse(byte[] response) {
        if (response.length < MIN_RESPONSE_LENGTH || response[0] != 'R' || response[1] != 'B') {
            throw new IllegalArgumentException("Réponse d'information invalide");
        }
        String modelId = HEX.formatHex(response, 5, 8);
        int displaySize = response[8] & 0xFF;
        int lampsAmount = response[11] & 0xFF;
        String uuid = HEX.formatHex(response, 12, 20);
        String version = (response[21] & 0xFF) + "." + (response[22] & 0xFF) + "." + (response[23] & 0xFF);
        return new DeviceInfo(modelId, uuid, version, lampsAmount, displaySize);
    }

    /** Le firmware ≥ 1.0.3 accepte les trames de synchro "SC" de longueur arbitraire. */
    public boolean supportsScFrames() {
        return compareVersion(firmwareVersion, "1.0.2") > 0;
    }

    static int compareVersion(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int va = i < pa.length ? Integer.parseInt(pa[i]) : 0;
            int vb = i < pb.length ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }
}
