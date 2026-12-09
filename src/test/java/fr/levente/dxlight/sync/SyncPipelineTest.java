package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.ColorProcessor;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.protocol.LedSegment;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SyncPipelineTest {

    @Test
    void encoderMergesNeighboursOfTheSameColor() {
        Rgb red = new Rgb(255, 0, 0);
        Rgb blue = new Rgb(0, 0, 255);

        List<LedSegment> segments = SegmentEncoder.encode(List.of(red, red, red, blue, red));

        assertThat(segments).containsExactly(
                new LedSegment(1, red, 3),
                new LedSegment(4, blue, 4),
                new LedSegment(5, red, 5));
    }

    @Test
    void detailedFrameIsReducedToTheSegmentLimitWithoutGaps() {
        List<Rgb> gradient = new ArrayList<>();
        for (int i = 0; i < 92; i++) {
            gradient.add(new Rgb(i * 2, 255 - i * 2, i % 7 * 30));   // 92 couleurs toutes différentes
        }

        List<LedSegment> segments = SegmentEncoder.encode(gradient, 48);

        assertThat(segments).hasSizeLessThanOrEqualTo(48);
        assertThat(segments.getFirst().start()).isEqualTo(1);
        assertThat(segments.getLast().end()).isEqualTo(92);
        for (int i = 1; i < segments.size(); i++) {
            assertThat(segments.get(i).start()).isEqualTo(segments.get(i - 1).end() + 1);
        }
    }

    @Test
    void mergingKeepsStrongContrasts() {
        Rgb red = new Rgb(255, 0, 0);
        Rgb almostRed = new Rgb(250, 0, 0);
        Rgb blue = new Rgb(0, 0, 255);

        List<LedSegment> segments = SegmentEncoder.encode(List.of(red, almostRed, blue), 2);

        // Les deux rouges proches sont fusionnés, le bleu reste séparé
        assertThat(segments).hasSize(2);
        assertThat(segments.get(1)).isEqualTo(new LedSegment(3, blue, 3));
    }

    @Test
    void smootherConvergesTowardsTheTarget() {
        ColorSmoother smoother = new ColorSmoother(0.5);
        smoother.apply(List.of(Rgb.BLACK));

        Rgb first = smoother.apply(List.of(new Rgb(200, 200, 200))).getFirst();
        Rgb second = smoother.apply(List.of(new Rgb(200, 200, 200))).getFirst();

        assertThat(first.r()).isEqualTo(100);
        assertThat(second.r()).isEqualTo(150);
    }

    @Test
    void engineProducesOneColorPerZoneFromTheSampler() {
        LedLayout layout = LedLayout.defaultFor27Inch();
        // Faux écran : bord haut rouge, le reste vert.
        ScreenSampler fakeScreen = zones -> {
            List<Rgb> colors = new ArrayList<>();
            zones.forEach(z -> colors.add(z.edge() == Edge.TOP ? new Rgb(200, 0, 0) : new Rgb(0, 200, 0)));
            return colors;
        };
        ColorProcessor processor = new ColorProcessor(1.0, 1.0, 0, 0, 1.0, true, WireOrder.RGB);

        try (ScreenSyncEngine engine = new ScreenSyncEngine(fakeScreen, layout, 0.0, processor, 30, s -> { })) {
            List<LedSegment> frame = engine.computeFrame();

            // gauche (17, vert) | haut (29, rouge) | droite + bas (46, vert)
            assertThat(frame).containsExactly(
                    new LedSegment(1, new Rgb(0, 200, 0), 17),
                    new LedSegment(18, new Rgb(200, 0, 0), 46),
                    new LedSegment(47, new Rgb(0, 200, 0), 92));
        }
    }
}
