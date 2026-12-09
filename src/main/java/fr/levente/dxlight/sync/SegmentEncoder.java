package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.protocol.LedSegment;

import java.util.ArrayList;
import java.util.List;

/**
 * Convertit une couleur par LED en segments.
 * <p>
 * Les LED voisines de même couleur sont toujours fusionnées. Si l'image reste trop détaillée, on fusionne
 * ensuite les segments voisins les plus proches en couleur jusqu'à respecter {@code maxSegments} :
 * la lampe a un tampon de réception limité et se bloque si on lui envoie des trames trop longues
 * (le logiciel d'origine ne dépasse jamais ~50 segments).
 */
public final class SegmentEncoder {

    /** Limite par défaut : 48 segments = 247 octets en trame SC, soit 4 rapports HID. */
    public static final int DEFAULT_MAX_SEGMENTS = 48;

    private SegmentEncoder() {
    }

    /** Fusion des seules LED identiques (sans limite de nombre de segments). */
    public static List<LedSegment> encode(List<Rgb> colors) {
        return encode(colors, Integer.MAX_VALUE);
    }

    /** {@code colors.get(i)} est la couleur de la LED physique i+1. */
    public static List<LedSegment> encode(List<Rgb> colors, int maxSegments) {
        List<Run> runs = new ArrayList<>();
        for (int i = 0; i < colors.size(); i++) {
            Rgb c = colors.get(i);
            Run last = runs.isEmpty() ? null : runs.getLast();
            if (last != null && last.color().equals(c)) {
                runs.set(runs.size() - 1, last.extendTo(i + 1));
            } else {
                runs.add(new Run(i + 1, i + 1, c.r(), c.g(), c.b()));
            }
        }
        while (runs.size() > Math.max(1, maxSegments)) {
            int best = 0;
            long bestDistance = Long.MAX_VALUE;
            for (int i = 0; i + 1 < runs.size(); i++) {
                long d = runs.get(i).distance(runs.get(i + 1));
                if (d < bestDistance) {
                    bestDistance = d;
                    best = i;
                }
            }
            runs.set(best, runs.get(best).merge(runs.get(best + 1)));
            runs.remove(best + 1);
        }
        List<LedSegment> segments = new ArrayList<>(runs.size());
        for (Run run : runs) {
            segments.add(new LedSegment(run.start(), run.color(), run.end()));
        }
        return segments;
    }

    /** Plage de LED avec sa couleur moyenne (en double pour des fusions successives sans dérive). */
    private record Run(int start, int end, double r, double g, double b) {

        int length() {
            return end - start + 1;
        }

        Rgb color() {
            return new Rgb((int) Math.round(r), (int) Math.round(g), (int) Math.round(b));
        }

        Run extendTo(int newEnd) {
            return new Run(start, newEnd, r, g, b);
        }

        /** Moyenne pondérée par le nombre de LED. */
        Run merge(Run next) {
            int a = length();
            int n = next.length();
            int total = a + n;
            return new Run(start, next.end(),
                    (r * a + next.r() * n) / total,
                    (g * a + next.g() * n) / total,
                    (b * a + next.b() * n) / total);
        }

        /** Écart de couleur au carré, pondéré par la taille (fusionner de grands segments coûte plus). */
        long distance(Run next) {
            double dr = r - next.r();
            double dg = g - next.g();
            double db = b - next.b();
            double weight = (double) length() * next.length() / (length() + next.length());
            return (long) ((dr * dr + dg * dg + db * db) * weight);
        }
    }
}
