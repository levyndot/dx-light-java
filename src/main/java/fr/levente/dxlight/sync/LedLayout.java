package fr.levente.dxlight.sync;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Disposition physique du ruban derrière l'écran.
 * <p>
 * Le ruban fait le tour de l'écran en partant d'un coin, dans le sens horaire ou anti-horaire
 * (vu de face). Le modèle 000609 en 27" compte 29 LED en largeur et 17 en hauteur, posé
 * d'origine depuis le coin bas-gauche dans le sens horaire : gauche ↑, haut →, droite ↓, bas ←.
 *
 * @param top       nombre de LED sur le bord haut
 * @param right     nombre de LED sur le bord droit
 * @param bottom    nombre de LED sur le bord bas (0 si le ruban ne couvre que 3 côtés)
 * @param left      nombre de LED sur le bord gauche
 * @param start     coin où commence le ruban (côté connecteur)
 * @param direction sens de pose
 * @param offset    décalage (en LED) si le ruban ne commence pas exactement au coin
 * @param depth     profondeur de la zone échantillonnée, en fraction de l'écran (0.05..0.5)
 */
public record LedLayout(int top, int right, int bottom, int left,
                        Corner start, Direction direction, int offset, double depth) {

    public enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT, BOTTOM_LEFT }

    public enum Direction { CLOCKWISE, COUNTER_CLOCKWISE }

    public LedLayout {
        if (top < 0 || right < 0 || bottom < 0 || left < 0 || top + right + bottom + left == 0) {
            throw new IllegalArgumentException("Nombre de LED invalide");
        }
        if (depth <= 0 || depth > 0.5) {
            throw new IllegalArgumentException("Profondeur d'échantillonnage hors limites : " + depth);
        }
    }

    public static LedLayout defaultFor27Inch() {
        return new LedLayout(29, 17, 29, 17, Corner.BOTTOM_LEFT, Direction.CLOCKWISE, 0, 0.12);
    }

    public int ledCount() {
        return top + right + bottom + left;
    }

    /** Zones dans l'ordre du ruban : l'élément i correspond à la LED physique i+1. */
    public List<LedZone> zones() {
        List<LedZone> clockwise = new ArrayList<>(ledCount());
        for (Edge edge : edgesClockwiseFrom(start)) {
            clockwise.addAll(edgeZones(edge));
        }
        List<LedZone> ordered = clockwise;
        if (direction == Direction.COUNTER_CLOCKWISE) {
            ordered = new ArrayList<>(clockwise);
            Collections.reverse(ordered);
        }
        if (offset != 0 && !ordered.isEmpty()) {
            Collections.rotate(ordered, offset);
        }
        return List.copyOf(ordered);
    }

    private static List<Edge> edgesClockwiseFrom(Corner corner) {
        return switch (corner) {
            case TOP_LEFT -> List.of(Edge.TOP, Edge.RIGHT, Edge.BOTTOM, Edge.LEFT);
            case TOP_RIGHT -> List.of(Edge.RIGHT, Edge.BOTTOM, Edge.LEFT, Edge.TOP);
            case BOTTOM_RIGHT -> List.of(Edge.BOTTOM, Edge.LEFT, Edge.TOP, Edge.RIGHT);
            case BOTTOM_LEFT -> List.of(Edge.LEFT, Edge.TOP, Edge.RIGHT, Edge.BOTTOM);
        };
    }

    /** Zones d'un bord, parcouru dans le sens horaire. */
    private List<LedZone> edgeZones(Edge edge) {
        int n = switch (edge) {
            case TOP -> top;
            case RIGHT -> right;
            case BOTTOM -> bottom;
            case LEFT -> left;
        };
        List<LedZone> zones = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            double a = (double) i / n;
            double b = (double) (i + 1) / n;
            zones.add(switch (edge) {
                case TOP -> new LedZone(edge, a, 0, b, depth);
                case RIGHT -> new LedZone(edge, 1 - depth, a, 1, b);
                case BOTTOM -> new LedZone(edge, 1 - b, 1 - depth, 1 - a, 1);
                case LEFT -> new LedZone(edge, 0, 1 - b, depth, 1 - a);
            });
        }
        return zones;
    }
}
