package fr.levente.dxlight.daylight;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.sync.LedZone;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Déroulé des couleurs sur une journée : points clés liés au soleil, interpolés entre eux.
 */
public final class DaylightSchedule {

    /** Journée type par défaut : nuit bleue, aube orangé/bleu, blanc en journée, coucher orangé puis violet. */
    public static final String DEFAULT_KEYFRAMES = String.join(" ; ",
            "lever-60=#0A1030",
            "lever-20=#E0603A/#2A3C8C",
            "lever+30=#FFA060/#7FA0E0",
            "lever+150=#FFFFFF",
            "coucher-150=#FFFFFF",
            "coucher-60=#FFC080",
            "coucher-10=#FF7A30/#C05030",
            "coucher+30=#802050/#202A70",
            "coucher+75=#0A1030");

    /** Horaires de repli si le soleil ne se lève ou ne se couche pas (régions polaires). */
    private static final LocalTime FALLBACK_SUNRISE = LocalTime.of(7, 0);
    private static final LocalTime FALLBACK_SUNSET = LocalTime.of(19, 0);
    private static final double DAY_MINUTES = 1440;

    private final List<Keyframe> keyframes;
    private final double latitude;
    private final double longitude;
    private final ZoneId zone;

    private LocalDate cachedDate;
    private List<Point> cachedPoints;
    private SunCalculator.SunTimes cachedSun;

    public DaylightSchedule(List<Keyframe> keyframes, double latitude, double longitude, ZoneId zone) {
        if (keyframes.isEmpty()) {
            throw new IllegalArgumentException("Au moins un point clé est nécessaire");
        }
        this.keyframes = List.copyOf(keyframes);
        this.latitude = latitude;
        this.longitude = longitude;
        this.zone = zone;
    }

    /** Points clés séparés par « ; » (ou des retours à la ligne). */
    public static List<Keyframe> parseKeyframes(String text) {
        List<Keyframe> result = new ArrayList<>();
        for (String part : text.split("[;\\n]")) {
            if (!part.isBlank()) {
                result.add(Keyframe.parse(part));
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Aucun point clé dans « " + text + " »");
        }
        return result;
    }

    public static String formatKeyframes(List<Keyframe> keyframes) {
        return keyframes.stream().map(Keyframe::toString).collect(Collectors.joining(" ; "));
    }

    /** Horaires solaires du jour (pour le journal et l'affichage). */
    public synchronized SunCalculator.SunTimes sunTimes(LocalDate date) {
        points(date);
        return cachedSun;
    }

    /** Couleur de chaque LED à l'instant donné : dégradé vertical entre le ciel (haut) et l'horizon (bas). */
    public List<Rgb> colorsAt(LocalDateTime time, List<LedZone> zones) {
        Rgb[] sky = new Rgb[1];
        Rgb horizon = colorAt(time, sky);
        List<Rgb> colors = new ArrayList<>(zones.size());
        for (LedZone zone : zones) {
            double y = (zone.y0() + zone.y1()) / 2;   // 0 = haut de l'écran, 1 = bas
            colors.add(lerp(sky[0], horizon, y));
        }
        return colors;
    }

    /**
     * @param skyOut reçoit la couleur du ciel
     * @return la couleur de l'horizon
     */
    synchronized Rgb colorAt(LocalDateTime time, Rgb[] skyOut) {
        List<Point> points = points(time.toLocalDate());
        double minute = time.toLocalTime().toSecondOfDay() / 60.0;

        Point previous = points.getLast();
        double previousMinute = previous.minute() - DAY_MINUTES;
        Point next = points.getFirst();
        double nextMinute = next.minute();
        for (int i = 0; i < points.size(); i++) {
            Point p = points.get(i);
            if (p.minute() <= minute) {
                previous = p;
                previousMinute = p.minute();
                boolean last = i == points.size() - 1;
                next = last ? points.getFirst() : points.get(i + 1);
                nextMinute = last ? points.getFirst().minute() + DAY_MINUTES : next.minute();
            }
        }
        double span = nextMinute - previousMinute;
        double t = span <= 0 ? 0 : (minute - previousMinute) / span;
        skyOut[0] = lerp(previous.sky(), next.sky(), t);
        return lerp(previous.horizon(), next.horizon(), t);
    }

    private List<Point> points(LocalDate date) {
        if (!date.equals(cachedDate)) {
            SunCalculator.SunTimes sun = SunCalculator.compute(date, latitude, longitude, zone);
            LocalTime sunrise = sun.hasSunriseAndSunset() ? sun.sunrise() : FALLBACK_SUNRISE;
            LocalTime sunset = sun.hasSunriseAndSunset() ? sun.sunset() : FALLBACK_SUNSET;
            List<Point> points = new ArrayList<>();
            for (Keyframe k : keyframes) {
                points.add(new Point(k.minuteOfDay(sunrise, sun.solarNoon(), sunset), k.horizon(), k.sky()));
            }
            points.sort(Comparator.comparingDouble(Point::minute));
            cachedDate = date;
            cachedPoints = points;
            cachedSun = sun;
        }
        return cachedPoints;
    }

    static Rgb lerp(Rgb a, Rgb b, double t) {
        double u = Math.max(0, Math.min(1, t));
        return new Rgb((int) Math.round(a.r() + (b.r() - a.r()) * u),
                (int) Math.round(a.g() + (b.g() - a.g()) * u),
                (int) Math.round(a.b() + (b.b() - a.b()) * u));
    }

    private record Point(double minute, Rgb horizon, Rgb sky) {
    }
}
