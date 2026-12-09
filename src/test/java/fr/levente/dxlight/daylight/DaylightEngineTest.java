package fr.levente.dxlight.daylight;

import fr.levente.dxlight.color.ColorProcessor;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.protocol.LedSegment;
import fr.levente.dxlight.sync.LedLayout;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class DaylightEngineTest {

    private static DaylightEngine engine(List<List<LedSegment>> sent, LocalDateTime now) {
        DaylightSchedule schedule = new DaylightSchedule(
                DaylightSchedule.parseKeyframes(DaylightSchedule.DEFAULT_KEYFRAMES), 43.76, 4.08, ZoneId.of("Europe/Paris"));
        return new DaylightEngine(schedule, LedLayout.defaultFor27Inch().zones(),
                new ColorProcessor(1.0, 1.0, 0, 0, 1.0, false, WireOrder.RGB), 48, sent::add, () -> now);
    }

    @Test
    void wholeStripIsWhiteAtSolarNoon() {
        try (DaylightEngine e = engine(new CopyOnWriteArrayList<>(), LocalDateTime.now())) {
            List<LedSegment> frame = e.frameAt(LocalDateTime.parse("2026-12-09T12:36:00"));

            assertThat(frame).containsExactly(new LedSegment(1, Rgb.WHITE, 92));
        }
    }

    @Test
    void dawnFrameStaysWithinTheSegmentLimit() {
        try (DaylightEngine e = engine(new CopyOnWriteArrayList<>(), LocalDateTime.now())) {
            List<LedSegment> frame = e.frameAt(LocalDateTime.parse("2026-12-09T07:45:00"));

            assertThat(frame).hasSizeLessThanOrEqualTo(48);
            assertThat(frame.getLast().end()).isEqualTo(92);
        }
    }

    @Test
    void sendsOnlyWhenTheColorsChange() throws Exception {
        List<List<LedSegment>> sent = new CopyOnWriteArrayList<>();
        try (DaylightEngine e = engine(sent, LocalDateTime.parse("2026-12-09T12:36:00"))) {
            e.start();
            Thread.sleep(300);
        }
        assertThat(sent).hasSize(1);
    }
}
