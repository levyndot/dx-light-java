package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.Rgb;

import java.util.List;
import java.util.Locale;

/**
 * Calcule la couleur moyenne de chaque zone de l'écran.
 */
@FunctionalInterface
public interface ScreenSampler extends AutoCloseable {

    System.Logger LOG = System.getLogger(ScreenSampler.class.getName());

    /** Une couleur par zone, dans le même ordre que {@code zones}. */
    List<Rgb> sample(List<LedZone> zones);

    /** Libère les ressources natives éventuelles. */
    @Override
    default void close() {
        // rien par défaut
    }

    /**
     * Crée l'échantillonneur demandé. En mode {@link CaptureMode#AUTO} (ou si la méthode demandée échoue),
     * on essaie dans l'ordre DXGI, GDI puis Robot.
     */
    static ScreenSampler forDisplay(int displayIndex, CaptureMode mode) {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (windows && (mode == CaptureMode.AUTO || mode == CaptureMode.DXGI)) {
            try {
                DxgiScreenSampler dxgi = new DxgiScreenSampler(displayIndex);
                LOG.log(System.Logger.Level.INFO, "Capture DXGI, zone physique {0}, vignette {1}",
                        dxgi.physicalBounds(), dxgi.thumbnailSize());
                return dxgi;
            } catch (RuntimeException | Error e) {
                LOG.log(System.Logger.Level.WARNING, "Capture DXGI indisponible, repli sur GDI", e);
            }
        }
        if (windows && mode != CaptureMode.ROBOT) {
            try {
                GdiScreenSampler gdi = new GdiScreenSampler(displayIndex);
                LOG.log(System.Logger.Level.INFO, "Capture GDI, zone physique {0}", gdi.physicalBounds());
                return gdi;
            } catch (RuntimeException | LinkageError e) {
                LOG.log(System.Logger.Level.WARNING, "Capture GDI indisponible, repli sur Robot : {0}", e.toString());
            }
        }
        RobotScreenSampler robot = new RobotScreenSampler(displayIndex);
        LOG.log(System.Logger.Level.INFO, "Capture Robot, zone {0}", robot.bounds());
        return robot;
    }
}
