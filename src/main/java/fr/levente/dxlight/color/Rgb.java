package fr.levente.dxlight.color;

import java.util.Locale;

/**
 * Couleur RGB 8 bits par canal (valeurs bornées à 0..255).
 */
public record Rgb(int r, int g, int b) {

    public static final Rgb BLACK = new Rgb(0, 0, 0);
    public static final Rgb WHITE = new Rgb(255, 255, 255);

    public Rgb {
        r = clamp(r);
        g = clamp(g);
        b = clamp(b);
    }

    public static Rgb fromHex(String hex) {
        String value = hex.startsWith("#") ? hex.substring(1) : hex;
        if (value.length() != 6) {
            throw new IllegalArgumentException("Couleur attendue au format #RRGGBB : " + hex);
        }
        int rgb = Integer.parseInt(value, 16);
        return new Rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    public static Rgb fromPackedRgb(int argb) {
        return new Rgb((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
    }

    public String toHex() {
        return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, b);
    }

    public int sum() {
        return r + g + b;
    }

    /** Valeur du canal le plus fort. */
    public int max() {
        return Math.max(r, Math.max(g, b));
    }

    public Rgb scale(double factor) {
        return new Rgb((int) Math.round(r * factor), (int) Math.round(g * factor), (int) Math.round(b * factor));
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
