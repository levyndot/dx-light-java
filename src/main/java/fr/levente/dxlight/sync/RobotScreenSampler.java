package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.Rgb;

import java.awt.AWTException;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Échantillonneur basé sur {@link Robot}. Ne capture que les bandes de bord nécessaires
 * (et pas l'écran entier) pour rester fluide en 4K.
 * <p>
 * Limite connue : les jeux en plein écran exclusif et les vidéos protégées (DRM) peuvent
 * apparaître noirs. Une capture DXGI (Desktop Duplication) lèverait cette limite.
 */
public final class RobotScreenSampler implements ScreenSampler {

    /** Nombre maximal d'échantillons par axe et par zone : au-delà la moyenne ne change plus. */
    private static final int SAMPLES_PER_AXIS = 24;

    private final Robot robot;
    private final Rectangle bounds;

    /** Valeur de configuration signifiant « suivre l'écran principal de Windows ». */
    public static final int PRIMARY_DISPLAY = -1;

    /**
     * @param displayIndex index de l'écran (ordre Java), ou {@link #PRIMARY_DISPLAY}
     */
    public RobotScreenSampler(int displayIndex) {
        GraphicsDevice screen = resolve(displayIndex);
        this.bounds = screen.getDefaultConfiguration().getBounds();
        try {
            this.robot = new Robot(screen);
        } catch (AWTException e) {
            throw new IllegalStateException("Capture d'écran impossible", e);
        }
    }

    public Rectangle bounds() {
        return new Rectangle(bounds);
    }

    private static GraphicsDevice resolve(int displayIndex) {
        GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        if (displayIndex == PRIMARY_DISPLAY) {
            return env.getDefaultScreenDevice();
        }
        GraphicsDevice[] screens = env.getScreenDevices();
        if (displayIndex < 0 || displayIndex >= screens.length) {
            throw new IllegalArgumentException("Écran " + displayIndex + " introuvable (" + screens.length + " détecté(s))");
        }
        return screens[displayIndex];
    }

    /** Description de chaque écran détecté, dans l'ordre des index. */
    public static List<String> describeDisplays() {
        GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice primary = env.getDefaultScreenDevice();
        GraphicsDevice[] screens = env.getScreenDevices();
        List<String> result = new ArrayList<>(screens.length);
        for (int i = 0; i < screens.length; i++) {
            GraphicsDevice s = screens[i];
            Rectangle b = s.getDefaultConfiguration().getBounds();
            int realWidth = s.getDisplayMode().getWidth();
            int realHeight = s.getDisplayMode().getHeight();
            result.add("Écran " + i + " : " + realWidth + "×" + realHeight
                    + " (zone " + b.width + "×" + b.height + " à " + b.x + "," + b.y + ")"
                    + (s.equals(primary) ? " – principal" : ""));
        }
        return result;
    }

    @Override
    public List<Rgb> sample(List<LedZone> zones) {
        Map<Edge, Strip> strips = new EnumMap<>(Edge.class);
        List<Rgb> colors = new ArrayList<>(zones.size());
        for (LedZone zone : zones) {
            Strip strip = strips.computeIfAbsent(zone.edge(), edge -> capture(edgeBox(zones, edge)));
            colors.add(strip.average(zone));
        }
        return colors;
    }

    /** Boîte englobante (normalisée) de toutes les zones d'un bord. */
    private static double[] edgeBox(List<LedZone> zones, Edge edge) {
        double x0 = 1;
        double y0 = 1;
        double x1 = 0;
        double y1 = 0;
        for (LedZone z : zones) {
            if (z.edge() == edge) {
                x0 = Math.min(x0, z.x0());
                y0 = Math.min(y0, z.y0());
                x1 = Math.max(x1, z.x1());
                y1 = Math.max(y1, z.y1());
            }
        }
        return new double[] {x0, y0, x1, y1};
    }

    private Strip capture(double[] box) {
        int px0 = (int) Math.floor(box[0] * bounds.width);
        int py0 = (int) Math.floor(box[1] * bounds.height);
        int px1 = (int) Math.ceil(box[2] * bounds.width);
        int py1 = (int) Math.ceil(box[3] * bounds.height);
        Rectangle area = new Rectangle(bounds.x + px0, bounds.y + py0, Math.max(1, px1 - px0), Math.max(1, py1 - py0));
        return new Strip(robot.createScreenCapture(area), px0, py0);
    }

    /** Bande capturée, avec sa position (en pixels) dans l'écran. */
    private final class Strip {
        private final BufferedImage image;
        private final int originX;
        private final int originY;

        Strip(BufferedImage image, int originX, int originY) {
            this.image = image;
            this.originX = originX;
            this.originY = originY;
        }

        Rgb average(LedZone zone) {
            // Robot renvoie une image en coordonnées logiques, donc à l'échelle de la zone capturée.
            int x0 = clamp((int) (zone.x0() * bounds.width) - originX, image.getWidth() - 1);
            int y0 = clamp((int) (zone.y0() * bounds.height) - originY, image.getHeight() - 1);
            int x1 = clamp((int) Math.ceil(zone.x1() * bounds.width) - originX, image.getWidth());
            int y1 = clamp((int) Math.ceil(zone.y1() * bounds.height) - originY, image.getHeight());
            int stepX = Math.max(1, (x1 - x0) / SAMPLES_PER_AXIS);
            int stepY = Math.max(1, (y1 - y0) / SAMPLES_PER_AXIS);

            long r = 0;
            long g = 0;
            long b = 0;
            long count = 0;
            for (int y = y0; y < Math.max(y0 + 1, y1); y += stepY) {
                for (int x = x0; x < Math.max(x0 + 1, x1); x += stepX) {
                    int rgb = image.getRGB(x, y);
                    r += (rgb >> 16) & 0xFF;
                    g += (rgb >> 8) & 0xFF;
                    b += rgb & 0xFF;
                    count++;
                }
            }
            return new Rgb((int) (r / count), (int) (g / count), (int) (b / count));
        }

        private static int clamp(int v, int max) {
            return Math.max(0, Math.min(max, v));
        }
    }
}
