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

    /** Capture GDI sous Windows (rapide), sinon {@link RobotScreenSampler}. */
    static ScreenSampler forDisplay(int displayIndex) {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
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
