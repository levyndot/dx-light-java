package fr.levente.dxlight.sync;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LedLayoutTest {

    @Test
    void defaultLayoutHas92LedsStartingBottomLeftGoingUp() {
        List<LedZone> zones = LedLayout.defaultFor27Inch().zones();

        assertThat(zones).hasSize(92);
        LedZone first = zones.getFirst();
        assertThat(first.edge()).isEqualTo(Edge.LEFT);
        assertThat(first.y1()).isEqualTo(1.0);          // tout en bas de l'écran
        assertThat(zones.get(16).edge()).isEqualTo(Edge.LEFT);
        assertThat(zones.get(16).y0()).isZero();        // 17e LED : en haut à gauche
        assertThat(zones.get(17).edge()).isEqualTo(Edge.TOP);
        assertThat(zones.get(17).x0()).isZero();
        assertThat(zones.get(46).edge()).isEqualTo(Edge.RIGHT);
        assertThat(zones.get(63).edge()).isEqualTo(Edge.BOTTOM);
        assertThat(zones.getLast().x0()).isZero();      // dernière LED : retour en bas à gauche
    }

    @Test
    void counterClockwiseStartsAlongTheOtherEdgeOfTheSameCorner() {
        LedLayout layout = new LedLayout(29, 17, 29, 17, LedLayout.Corner.BOTTOM_LEFT,
                LedLayout.Direction.COUNTER_CLOCKWISE, 0, 0.1);

        List<LedZone> zones = layout.zones();

        assertThat(zones.getFirst().edge()).isEqualTo(Edge.BOTTOM);
        assertThat(zones.getFirst().x0()).isZero();
        assertThat(zones.get(29).edge()).isEqualTo(Edge.RIGHT);
        assertThat(zones.get(29).y1()).isEqualTo(1.0);
    }

    @Test
    void threeSidedLayoutSkipsTheBottomEdge() {
        LedLayout layout = new LedLayout(29, 17, 0, 17, LedLayout.Corner.BOTTOM_LEFT,
                LedLayout.Direction.CLOCKWISE, 0, 0.1);

        assertThat(layout.zones()).hasSize(63).noneMatch(z -> z.edge() == Edge.BOTTOM);
    }

    @Test
    void offsetRotatesTheStrip() {
        LedLayout base = LedLayout.defaultFor27Inch();
        LedLayout shifted = new LedLayout(29, 17, 29, 17, base.start(), base.direction(), 2, base.depth());

        assertThat(shifted.zones().get(2)).isEqualTo(base.zones().getFirst());
    }

    @Test
    void zonesStayInsideTheScreen() {
        for (LedLayout.Corner corner : LedLayout.Corner.values()) {
            for (LedLayout.Direction direction : LedLayout.Direction.values()) {
                LedLayout layout = new LedLayout(10, 5, 10, 5, corner, direction, 0, 0.5);
                assertThat(layout.zones()).hasSize(30);
            }
        }
    }

    @Test
    void rejectsEmptyLayout() {
        assertThatThrownBy(() -> new LedLayout(0, 0, 0, 0, LedLayout.Corner.TOP_LEFT,
                LedLayout.Direction.CLOCKWISE, 0, 0.1)).isInstanceOf(IllegalArgumentException.class);
    }
}
