package fr.levente.dxlight.daylight;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * Heures de lever, de midi solaire et de coucher du soleil pour un lieu et une date.
 * <p>
 * Algorithme simplifié de la NOAA (Global Monitoring Laboratory), précis à une ou deux minutes près
 * sous nos latitudes. Le lever et le coucher correspondent au bord supérieur du soleil à l'horizon,
 * réfraction comprise (angle zénithal de 90,833°).
 */
public final class SunCalculator {

    private static final double SUNRISE_ZENITH_DEG = 90.833;

    private SunCalculator() {
    }

    /**
     * @param sunrise    lever (ou null en période de nuit ou de jour polaire)
     * @param solarNoon  midi solaire
     * @param sunset     coucher (ou null en période de nuit ou de jour polaire)
     * @param polarDay   vrai si le soleil ne se couche pas ce jour-là
     */
    public record SunTimes(LocalTime sunrise, LocalTime solarNoon, LocalTime sunset, boolean polarDay) {

        public boolean hasSunriseAndSunset() {
            return sunrise != null && sunset != null;
        }
    }

    public static SunTimes compute(LocalDate date, double latitude, double longitude, ZoneId zone) {
        int dayOfYear = date.getDayOfYear();
        double gamma = 2 * Math.PI / (date.isLeapYear() ? 366 : 365) * (dayOfYear - 1);

        double eqTime = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma) - 0.032077 * Math.sin(gamma)
                - 0.014615 * Math.cos(2 * gamma) - 0.040849 * Math.sin(2 * gamma));
        double declination = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma)
                - 0.006758 * Math.cos(2 * gamma) + 0.000907 * Math.sin(2 * gamma)
                - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma);

        double latRad = Math.toRadians(latitude);
        double cosHourAngle = Math.cos(Math.toRadians(SUNRISE_ZENITH_DEG)) / (Math.cos(latRad) * Math.cos(declination))
                - Math.tan(latRad) * Math.tan(declination);

        double noonUtcMinutes = 720 - 4 * longitude - eqTime;
        LocalTime noon = toLocal(date, noonUtcMinutes, zone);
        if (cosHourAngle > 1) {
            return new SunTimes(null, noon, null, false);   // nuit polaire
        }
        if (cosHourAngle < -1) {
            return new SunTimes(null, noon, null, true);    // jour polaire
        }
        double hourAngleDeg = Math.toDegrees(Math.acos(cosHourAngle));
        double sunriseUtc = 720 - 4 * (longitude + hourAngleDeg) - eqTime;
        double sunsetUtc = 720 - 4 * (longitude - hourAngleDeg) - eqTime;
        return new SunTimes(toLocal(date, sunriseUtc, zone), noon, toLocal(date, sunsetUtc, zone), false);
    }

    private static LocalTime toLocal(LocalDate date, double utcMinutes, ZoneId zone) {
        long seconds = Math.round(utcMinutes * 60);
        ZonedDateTime utc = date.atStartOfDay(ZoneOffset.UTC).plusSeconds(seconds);
        return utc.withZoneSameInstant(zone).toLocalTime();
    }
}
