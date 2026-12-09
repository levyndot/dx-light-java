package fr.levente.dxlight.sync;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import fr.levente.dxlight.color.Rgb;

import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Capture d'écran Windows via GDI : l'écran est réduit par Windows lui-même ({@code StretchBlt} en mode
 * HALFTONE, qui moyenne les pixels) dans une petite image, puis on lit seulement cette vignette.
 * Beaucoup plus rapide que {@link java.awt.Robot} en 4K.
 * <p>
 * Ressources GDI créées une fois et libérées par {@link #close()}.
 */
public final class GdiScreenSampler implements ScreenSampler, AutoCloseable {

    private static final System.Logger LOG = System.getLogger(GdiScreenSampler.class.getName());

    /** Largeur de la vignette : ~13 px par LED du bord haut, assez dense pour le mode rapide. */
    private static final int THUMB_WIDTH = 384;
    /** Le mode rapide n'est retenu que s'il fait gagner au moins ce temps sur le filtre de moyenne. */
    private static final double FAST_MODE_MIN_GAIN_MS = 5;
    private static final int CALIBRATION_ROUNDS = 5;
    private static final int SRCCOPY = 0x00CC0020;
    private static final int HALFTONE = 4;
    private static final int COLORONCOLOR = 3;
    private static final int DIB_RGB_COLORS = 0;
    private static final int BI_RGB = 0;

    // ------------------------------------------------------------------ liaisons natives minimales

    public interface User32 extends Library {
        User32 INSTANCE = Native.load("user32", User32.class);

        Pointer GetDC(Pointer hwnd);

        int ReleaseDC(Pointer hwnd, Pointer hdc);
    }

    public interface Gdi32 extends Library {
        Gdi32 INSTANCE = Native.load("gdi32", Gdi32.class);

        Pointer CreateCompatibleDC(Pointer hdc);

        Pointer CreateCompatibleBitmap(Pointer hdc, int width, int height);

        Pointer SelectObject(Pointer hdc, Pointer object);

        int SetStretchBltMode(Pointer hdc, int mode);

        boolean SetBrushOrgEx(Pointer hdc, int x, int y, Pointer previous);

        boolean StretchBlt(Pointer dest, int xDest, int yDest, int wDest, int hDest,
                           Pointer src, int xSrc, int ySrc, int wSrc, int hSrc, int rop);

        int GetDIBits(Pointer hdc, Pointer bitmap, int startScan, int scanLines, int[] bits,
                      BitmapInfoHeader info, int usage);

        boolean DeleteObject(Pointer object);

        boolean DeleteDC(Pointer hdc);
    }

    @Structure.FieldOrder({"biSize", "biWidth", "biHeight", "biPlanes", "biBitCount", "biCompression",
            "biSizeImage", "biXPelsPerMeter", "biYPelsPerMeter", "biClrUsed", "biClrImportant"})
    public static final class BitmapInfoHeader extends Structure {
        public int biSize;
        public int biWidth;
        public int biHeight;
        public short biPlanes;
        public short biBitCount;
        public int biCompression;
        public int biSizeImage;
        public int biXPelsPerMeter;
        public int biYPelsPerMeter;
        public int biClrUsed;
        public int biClrImportant;

        public BitmapInfoHeader() {
            biSize = size();
        }
    }

    // ------------------------------------------------------------------ état

    private final Rectangle physical;
    private final int thumbWidth;
    private final int thumbHeight;
    private final Pointer screenDc;
    private final Pointer memoryDc;
    private final Pointer bitmap;
    private final Pointer previousObject;
    private final int[] pixels;
    private final BitmapInfoHeader header = new BitmapInfoHeader();
    private boolean calibrated;

    public GdiScreenSampler(int displayIndex) {
        this.physical = physicalBounds(displayIndex);
        this.thumbWidth = THUMB_WIDTH;
        this.thumbHeight = Math.max(1, Math.round((float) THUMB_WIDTH * physical.height / physical.width));
        this.pixels = new int[thumbWidth * thumbHeight];

        screenDc = User32.INSTANCE.GetDC(null);
        if (screenDc == null) {
            throw new IllegalStateException("GetDC a échoué");
        }
        memoryDc = Gdi32.INSTANCE.CreateCompatibleDC(screenDc);
        bitmap = Gdi32.INSTANCE.CreateCompatibleBitmap(screenDc, thumbWidth, thumbHeight);
        if (memoryDc == null || bitmap == null) {
            close();
            throw new IllegalStateException("Création des ressources GDI impossible");
        }
        previousObject = Gdi32.INSTANCE.SelectObject(memoryDc, bitmap);
        Gdi32.INSTANCE.SetStretchBltMode(memoryDc, HALFTONE);
        Gdi32.INSTANCE.SetBrushOrgEx(memoryDc, 0, 0, null);

        header.biWidth = thumbWidth;
        header.biHeight = -thumbHeight; // négatif : lignes de haut en bas
        header.biPlanes = 1;
        header.biBitCount = 32;
        header.biCompression = BI_RGB;
    }

    public Rectangle physicalBounds() {
        return new Rectangle(physical);
    }

    /**
     * Zone de l'écran en pixels physiques. Java donne l'origine en pixels physiques mais la taille en pixels
     * logiques (mise à l'échelle Windows) : la taille réelle vient du mode d'affichage.
     */
    private static Rectangle physicalBounds(int displayIndex) {
        GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice screen = displayIndex == RobotScreenSampler.PRIMARY_DISPLAY
                ? env.getDefaultScreenDevice()
                : env.getScreenDevices()[displayIndex];
        Rectangle logical = screen.getDefaultConfiguration().getBounds();
        return new Rectangle(logical.x, logical.y,
                screen.getDisplayMode().getWidth(), screen.getDisplayMode().getHeight());
    }

    @Override
    public synchronized List<Rgb> sample(List<LedZone> zones) {
        if (!calibrated) {
            calibrate();
            calibrated = true;
        }
        grab();
        List<Rgb> colors = new ArrayList<>(zones.size());
        for (LedZone zone : zones) {
            colors.add(average(zone));
        }
        return colors;
    }

    /**
     * Copie l'écran entier en une seule opération. Chaque lecture GDI de l'écran attend le prochain
     * rafraîchissement (~16,7 ms à 60 Hz) : une copie par bord coûterait donc 4 rafraîchissements.
     */
    private void grab() {
        if (!Gdi32.INSTANCE.StretchBlt(memoryDc, 0, 0, thumbWidth, thumbHeight,
                screenDc, physical.x, physical.y, physical.width, physical.height, SRCCOPY)) {
            throw new IllegalStateException("StretchBlt a échoué (session verrouillée ?)");
        }
        int lines = Gdi32.INSTANCE.GetDIBits(memoryDc, bitmap, 0, thumbHeight, pixels, header, DIB_RGB_COLORS);
        if (lines != thumbHeight) {
            throw new IllegalStateException("GetDIBits a renvoyé " + lines + " lignes");
        }
    }

    /** Compare le filtre de moyenne et l'échantillonnage rapide ; garde le rapide s'il fait gagner > 5 ms. */
    private void calibrate() {
        double halftone = measure(HALFTONE);
        double fast = measure(COLORONCOLOR);
        if (fast + FAST_MODE_MIN_GAIN_MS < halftone) {
            LOG.log(System.Logger.Level.INFO, "Capture GDI : mode rapide retenu ({0} ms, filtre de moyenne : {1} ms)",
                    fmt(fast), fmt(halftone));
        } else {
            Gdi32.INSTANCE.SetStretchBltMode(memoryDc, HALFTONE);
            Gdi32.INSTANCE.SetBrushOrgEx(memoryDc, 0, 0, null);
            LOG.log(System.Logger.Level.INFO, "Capture GDI : filtre de moyenne retenu ({0} ms, mode rapide : {1} ms)",
                    fmt(halftone), fmt(fast));
        }
    }

    private double measure(int mode) {
        Gdi32.INSTANCE.SetStretchBltMode(memoryDc, mode);
        Gdi32.INSTANCE.SetBrushOrgEx(memoryDc, 0, 0, null);
        grab(); // première passe non comptée
        long start = System.nanoTime();
        for (int i = 0; i < CALIBRATION_ROUNDS; i++) {
            grab();
        }
        return (System.nanoTime() - start) / 1e6 / CALIBRATION_ROUNDS;
    }

    private static String fmt(double v) {
        return String.format("%.1f", v);
    }

    private Rgb average(LedZone zone) {
        int x0 = clamp((int) (zone.x0() * thumbWidth), thumbWidth - 1);
        int y0 = clamp((int) (zone.y0() * thumbHeight), thumbHeight - 1);
        int x1 = Math.max(x0 + 1, clamp((int) Math.ceil(zone.x1() * thumbWidth), thumbWidth));
        int y1 = Math.max(y0 + 1, clamp((int) Math.ceil(zone.y1() * thumbHeight), thumbHeight));
        long r = 0;
        long g = 0;
        long b = 0;
        for (int y = y0; y < y1; y++) {
            int row = y * thumbWidth;
            for (int x = x0; x < x1; x++) {
                int p = pixels[row + x];
                r += (p >> 16) & 0xFF;
                g += (p >> 8) & 0xFF;
                b += p & 0xFF;
            }
        }
        int count = (x1 - x0) * (y1 - y0);
        return new Rgb((int) (r / count), (int) (g / count), (int) (b / count));
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }

    @Override
    public synchronized void close() {
        if (memoryDc != null && previousObject != null) {
            Gdi32.INSTANCE.SelectObject(memoryDc, previousObject);
        }
        if (bitmap != null) {
            Gdi32.INSTANCE.DeleteObject(bitmap);
        }
        if (memoryDc != null) {
            Gdi32.INSTANCE.DeleteDC(memoryDc);
        }
        if (screenDc != null) {
            User32.INSTANCE.ReleaseDC(null, screenDc);
        }
    }
}
