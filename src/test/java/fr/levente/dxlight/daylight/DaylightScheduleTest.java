package fr.levente.dxlight.daylight;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.sync.LedLayout;
import fr.levente.dxlight.sync.LedZone;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DaylightScheduleTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private static DaylightSchedule schedule(String keyframes) {
        return new DaylightSchedule(DaylightSchedule.parseKeyframes(keyframes), 48.8566, 2.3522, PARIS);
    }

    private static Rgb horizonAt(DaylightSchedule s, String time) {
        return s.colorAt(LocalDateTime.parse(time), new Rgb[1]);
    }

    @Test
    void parsesSolarAndClockKeyframes() {
        List<Keyframe> keyframes = DaylightSchedule.parseKeyframes(
                "lever-20=#E0603A/#2A3C8C ; midi=#FFFFFF ; coucher+30=#802050 ; 22:30=#0A1030");

        assertThat(keyframes).hasSize(4);
        assertThat(keyframes.get(0).anchor()).isEqualTo(Keyframe.Anchor.SUNRISE);
        assertThat(keyframes.get(0).offsetMinutes()).isEqualTo(-20);
        assertThat(keyframes.get(0).sky()).isEqualTo(Rgb.fromHex("#2A3C8C"));
        assertThat(keyframes.get(2).sky()).isEqualTo(keyframes.get(2).horizon());
        assertThat(keyframes.get(3).anchor()).isEqualTo(Keyframe.Anchor.CLOCK);
    }

    @Test
    void formatIsTheInverseOfParse() {
        assertThat(DaylightSchedule.formatKeyframes(DaylightSchedule.parseKeyframes(DaylightSchedule.DEFAULT_KEYFRAMES)))
                .isEqualTo(DaylightSchedule.DEFAULT_KEYFRAMES);
    }

    @Test
    void reportsReadableErrors() {
        assertThatThrownBy(() -> DaylightSchedule.parseKeyframes("aube=#FF0000"))
                .hasMessageContaining("Moment inconnu");
        assertThatThrownBy(() -> DaylightSchedule.parseKeyframes("midi=rouge"))
                .hasMessageContaining("Couleur invalide");
    }

    @Test
    void interpolatesBetweenTwoClockKeyframes() {
        DaylightSchedule s = schedule("10:00=#000000 ; 12:00=#C8C8C8");

        assertThat(horizonAt(s, "2026-12-09T10:00:00")).isEqualTo(new Rgb(0, 0, 0));
        assertThat(horizonAt(s, "2026-12-09T11:00:00")).isEqualTo(new Rgb(100, 100, 100));
        assertThat(horizonAt(s, "2026-12-09T12:00:00")).isEqualTo(new Rgb(200, 200, 200));
    }

    @Test
    void wrapsAroundMidnight() {
        DaylightSchedule s = schedule("22:00=#000000 ; 02:00=#C8C8C8");

        // 22:00 → 02:00 dure 4 h : à minuit, on est à mi-chemin
        assertThat(horizonAt(s, "2026-12-09T00:00:00")).isEqualTo(new Rgb(100, 100, 100));
        // 02:00 → 22:00 le lendemain : à 12:00, on est à mi-chemin dans l'autre sens
        assertThat(horizonAt(s, "2026-12-09T12:00:00")).isEqualTo(new Rgb(100, 100, 100));
    }

    @Test
    void defaultDayIsWhiteAtNoonAndDarkBlueAtNight() {
        DaylightSchedule s = schedule(DaylightSchedule.DEFAULT_KEYFRAMES);

        assertThat(horizonAt(s, "2026-06-21T13:30:00")).isEqualTo(Rgb.WHITE);
        Rgb night = horizonAt(s, "2026-06-21T02:00:00");
        assertThat(night).isEqualTo(Rgb.fromHex("#0A1030"));
    }

    @Test
    void dawnIsOrangeAtTheBottomAndBlueAtTheTop() {
        DaylightSchedule s = schedule("lever-20=#E0603A/#2A3C8C");
        List<LedZone> zones = LedLayout.defaultFor27Inch().zones();

        List<Rgb> colors = s.colorsAt(LocalDateTime.parse("2026-12-09T08:00:00"), zones);

        Rgb bottom = colors.get(70);   // bord bas
        Rgb top = colors.get(30);      // bord haut
        assertThat(bottom.r()).isGreaterThan(bottom.b());
        assertThat(top.b()).isGreaterThan(top.r());
    }
}
