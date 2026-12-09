package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.protocol.LedSegment;

import java.util.ArrayList;
import java.util.List;

/**
 * Convertit une couleur par LED en segments, en fusionnant les LED voisines de même couleur
 * pour alléger la trame.
 */
public final class SegmentEncoder {

    private SegmentEncoder() {
    }

    /** {@code colors.get(i)} est la couleur de la LED physique i+1. */
    public static List<LedSegment> encode(List<Rgb> colors) {
        List<LedSegment> segments = new ArrayList<>();
        int i = 0;
        while (i < colors.size()) {
            Rgb color = colors.get(i);
            int end = i;
            while (end + 1 < colors.size() && colors.get(end + 1).equals(color)) {
                end++;
            }
            segments.add(new LedSegment(i + 1, color, end + 1));
            i = end + 1;
        }
        return segments;
    }
}
