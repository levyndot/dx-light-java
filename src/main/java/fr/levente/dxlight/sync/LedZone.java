package fr.levente.dxlight.sync;

/**
 * Zone de l'écran échantillonnée pour une LED, en coordonnées normalisées (0..1, origine en haut à gauche).
 *
 * @param edge bord auquel appartient la LED
 */
public record LedZone(Edge edge, double x0, double y0, double x1, double y1) {

    public LedZone {
        if (x0 < 0 || y0 < 0 || x1 > 1 || y1 > 1 || x1 <= x0 || y1 <= y0) {
            throw new IllegalArgumentException("Zone hors écran : " + x0 + "," + y0 + " → " + x1 + "," + y1);
        }
    }
}
