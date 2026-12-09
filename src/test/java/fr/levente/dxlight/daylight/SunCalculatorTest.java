package fr.levente.dxlight.daylight;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class SunCalculatorTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private static void assertNear(LocalTime actual, String expected) {
        long diff = Math.abs(Duration.between(actual, LocalTime.parse(expected)).toMinutes());
        assertThat(diff).as("%s attendu vers %s", actual, expected).isLessThanOrEqualTo(3);
    }

    @Test
    void parisAtSummerSolstice() {
        SunCalculator.SunTimes sun = SunCalculator.compute(LocalDate.of(2026, 6, 21), 48.8566, 2.3522, PARIS);

        assertNear(sun.sunrise(), "05:47");
        assertNear(sun.sunset(), "21:58");
    }

    @Test
    void parisAtWinterSolstice() {
        SunCalculator.SunTimes sun = SunCalculator.compute(LocalDate.of(2026, 12, 21), 48.8566, 2.3522, PARIS);

        assertNear(sun.sunrise(), "08:42");
        assertNear(sun.sunset(), "16:56");
    }

    @Test
    void polarNightAndPolarDayHaveNoSunriseOrSunset() {
        ZoneId oslo = ZoneId.of("Europe/Oslo");

        SunCalculator.SunTimes winter = SunCalculator.compute(LocalDate.of(2026, 12, 21), 69.65, 18.96, oslo);
        SunCalculator.SunTimes summer = SunCalculator.compute(LocalDate.of(2026, 6, 21), 69.65, 18.96, oslo);

        assertThat(winter.hasSunriseAndSunset()).isFalse();
        assertThat(winter.polarDay()).isFalse();
        assertThat(summer.hasSunriseAndSunset()).isFalse();
        assertThat(summer.polarDay()).isTrue();
    }
}
