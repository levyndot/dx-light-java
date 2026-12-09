package fr.levente.dxlight.device;

import java.util.Optional;

/**
 * Canal HID brut vers la lampe. Abstrait pour pouvoir tester {@link DxLightDevice} sans matériel.
 */
public interface HidTransport extends AutoCloseable {

    /** Taille d'un rapport HID (hors identifiant de rapport). */
    int REPORT_SIZE = 64;

    /** Écrit un rapport d'au plus {@link #REPORT_SIZE} octets (complété par des zéros). */
    void write(byte[] report);

    /** Lit un rapport, ou vide si rien n'arrive avant le délai. */
    Optional<byte[]> read(int timeoutMillis);

    @Override
    void close();
}
