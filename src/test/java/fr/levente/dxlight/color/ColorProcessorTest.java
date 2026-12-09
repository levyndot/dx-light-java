package fr.levente.dxlight.color;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ColorProcessorTest {

    private static ColorProcessor neutral(boolean powerLimit) {
        return new ColorProcessor(1.0, 1.0, 10, 0, 1.0, powerLimit, WireOrder.RGB);
    }

    @Test
    void powerLimitCapsTheChannelSumTo255() {
        Rgb out = neutral(true).process(Rgb.WHITE);

        assertThat(out.sum()).isLessThanOrEqualTo(255);
        assertThat(out.r()).isBetween(84, 85);
    }

    @Test
    void withoutPowerLimitWhiteStaysWhite() {
        assertThat(neutral(false).process(Rgb.WHITE)).isEqualTo(Rgb.WHITE);
    }

    @Test
    void darkColorsBelowThresholdAreSwitchedOff() {
        assertThat(neutral(false).process(new Rgb(8, 10, 5))).isEqualTo(Rgb.BLACK);
    }

    @Test
    void brightnessScalesTheColor() {
        ColorProcessor half = new ColorProcessor(0.5, 1.0, 0, 0, 1.0, false, WireOrder.RGB);

        assertThat(half.process(new Rgb(200, 100, 50))).isEqualTo(new Rgb(100, 50, 25));
    }

    @Test
    void wireOrderReordersChannels() {
        ColorProcessor grb = new ColorProcessor(1.0, 1.0, 0, 0, 1.0, false, WireOrder.GRB);

        assertThat(grb.process(new Rgb(255, 0, 0))).isEqualTo(new Rgb(0, 255, 0));
    }

    @Test
    void saturationBoostMakesColorsMoreVivid() {
        ColorProcessor vivid = new ColorProcessor(1.0, 2.0, 0, 0, 1.0, false, WireOrder.RGB);

        Rgb out = vivid.process(new Rgb(200, 150, 150));

        assertThat(out.r()).isEqualTo(200);
        assertThat(out.g()).isLessThan(150);
    }

    @Test
    void darkThemeGreyIsAlmostOffWithDefaultSettings() {
        ColorProcessor defaults = fr.levente.dxlight.config.AppConfig.defaults().colorProcessor();

        // Gris typiques des thèmes sombres (IDE, Outlook, Windows)
        assertThat(defaults.process(new Rgb(30, 30, 30)).max()).isLessThanOrEqualTo(1);
        assertThat(defaults.process(new Rgb(45, 45, 45)).max()).isLessThanOrEqualTo(6);
        assertThat(defaults.process(new Rgb(12, 12, 12))).isEqualTo(Rgb.BLACK);
    }

    @Test
    void brightColorsKeepTheirIntensity() {
        ColorProcessor noLimit = new ColorProcessor(1.0, 1.0, 15, 30, 2.2, false, WireOrder.RGB);

        assertThat(noLimit.process(new Rgb(255, 0, 0))).isEqualTo(new Rgb(255, 0, 0));
    }

    @Test
    void darkFadeIsProgressiveAboveTheThreshold() {
        ColorProcessor fade = new ColorProcessor(1.0, 1.0, 10, 40, 1.0, false, WireOrder.RGB);

        assertThat(fade.process(new Rgb(10, 0, 0))).isEqualTo(Rgb.BLACK);
        assertThat(fade.process(new Rgb(30, 0, 0))).isEqualTo(new Rgb(15, 0, 0));   // mi-chemin : moitié
        assertThat(fade.process(new Rgb(60, 0, 0))).isEqualTo(new Rgb(60, 0, 0));   // au-delà : inchangé
    }

    @Test
    void gammaDimsMidTones() {
        ColorProcessor gamma = new ColorProcessor(1.0, 1.0, 0, 0, 2.2, false, WireOrder.RGB);

        assertThat(gamma.process(new Rgb(128, 128, 128)).r()).isBetween(54, 56);
    }

    @Test
    void cyanWithRoundingLeftoverDoesNotLoopForever() {
        // Cas réel (vidéo de test ambilight) : rouge à 0, vert + bleu au-dessus de 255
        assertThat(ColorProcessor.limitPower(new Rgb(0, 255, 255))).isEqualTo(new Rgb(0, 127, 127));
        assertThat(ColorProcessor.limitPower(new Rgb(0, 129, 128)).sum()).isLessThanOrEqualTo(255);
    }

    @Test
    void powerLimitHoldsForEveryPossibleColor() {
        for (int r = 0; r < 256; r += 3) {
            for (int g = 0; g < 256; g++) {
                for (int b = 0; b < 256; b++) {
                    Rgb out = ColorProcessor.limitPower(new Rgb(r, g, b));
                    if (out.sum() > 255) {
                        throw new AssertionError("Dépassement pour " + r + "," + g + "," + b + " → " + out);
                    }
                }
            }
        }
    }

    @Test
    void hexRoundTrip() {
        assertThat(Rgb.fromHex("#1a2B3c").toHex()).isEqualTo("#1A2B3C");
    }
}
