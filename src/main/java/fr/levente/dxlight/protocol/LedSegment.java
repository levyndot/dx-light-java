package fr.levente.dxlight.protocol;

import fr.levente.dxlight.color.Rgb;

/**
 * Plage de LED (indices 1-based, bornes incluses) allumées d'une même couleur.
 * Encodée sur 5 octets : début, rouge, vert, bleu, fin.
 */
public record LedSegment(int start, Rgb color, int end) {

    public static final int ENCODED_SIZE = 5;
    /** Valeur de fin utilisée par le firmware pour désigner "jusqu'au bout du ruban". */
    public static final int END_OF_STRIP = 254;

    public LedSegment {
        if (start < 1 || start > 255 || end < start || end > 255) {
            throw new IllegalArgumentException("Segment invalide : " + start + ".." + end);
        }
    }

    public static LedSegment single(int index, Rgb color) {
        return new LedSegment(index, color, index);
    }

    void writeTo(byte[] buffer, int offset) {
        buffer[offset] = (byte) start;
        buffer[offset + 1] = (byte) color.r();
        buffer[offset + 2] = (byte) color.g();
        buffer[offset + 3] = (byte) color.b();
        buffer[offset + 4] = (byte) end;
    }
}
