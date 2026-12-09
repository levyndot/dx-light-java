package fr.levente.dxlight.daylight;

import fr.levente.dxlight.color.Rgb;

import java.time.LocalTime;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Point clé de la journée : un moment (lié au soleil ou à une heure fixe) et ses couleurs.
 * <p>
 * Syntaxe : {@code <moment>=<horizon>[/<ciel>]}, par exemple :
 * <ul>
 *   <li>{@code lever-20=#E0603A/#2A3C8C} : 20 min avant le lever, orangé en bas, bleu en haut ;</li>
 *   <li>{@code midi=#FFFFFF} : midi solaire, blanc partout ;</li>
 *   <li>{@code coucher+30=#802050/#202A70} ;</li>
 *   <li>{@code 22:30=#0A1030} : heure fixe.</li>
 * </ul>
 * Moments acceptés : {@code lever}, {@code midi}, {@code coucher} (avec un décalage optionnel en minutes),
 * ou une heure {@code HH:mm}.
 *
 * @param anchor        référence du moment
 * @param offsetMinutes décalage par rapport au lever, au midi solaire ou au coucher
 * @param clock         heure fixe (si {@code anchor == CLOCK})
 * @param horizon       couleur du bas de l'écran
 * @param sky           couleur du haut de l'écran
 */
public record Keyframe(Anchor anchor, int offsetMinutes, LocalTime clock, Rgb horizon, Rgb sky) {

    public enum Anchor {
        SUNRISE("lever"), NOON("midi"), SUNSET("coucher"), CLOCK("");

        private final String label;

        Anchor(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    private static final Pattern SOLAR = Pattern.compile("(lever|midi|coucher)\\s*(?:([+-])\\s*(\\d+))?");
    private static final Pattern CLOCK_TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");

    public static Keyframe parse(String text) {
        String[] parts = text.trim().split("=", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Point clé sans « = » : « " + text.trim() + " »");
        }
        String moment = parts[0].trim().toLowerCase(Locale.ROOT);
        String[] colors = parts[1].trim().split("/");
        if (colors.length > 2) {
            throw new IllegalArgumentException("Au plus deux couleurs (horizon/ciel) : « " + text.trim() + " »");
        }
        Rgb horizon;
        Rgb sky;
        try {
            horizon = Rgb.fromHex(colors[0].trim());
            sky = colors.length == 2 ? Rgb.fromHex(colors[1].trim()) : horizon;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Couleur invalide dans « " + text.trim() + " » (format #RRGGBB attendu)", e);
        }

        Matcher solar = SOLAR.matcher(moment);
        if (solar.matches()) {
            Anchor anchor = switch (solar.group(1)) {
                case "lever" -> Anchor.SUNRISE;
                case "midi" -> Anchor.NOON;
                default -> Anchor.SUNSET;
            };
            int offset = solar.group(3) == null ? 0 : Integer.parseInt(solar.group(3));
            if ("-".equals(solar.group(2))) {
                offset = -offset;
            }
            return new Keyframe(anchor, offset, null, horizon, sky);
        }
        Matcher clock = CLOCK_TIME.matcher(moment);
        if (clock.matches()) {
            return new Keyframe(Anchor.CLOCK, 0,
                    LocalTime.of(Integer.parseInt(clock.group(1)), Integer.parseInt(clock.group(2))), horizon, sky);
        }
        throw new IllegalArgumentException("Moment inconnu « " + parts[0].trim()
                + " » (attendu : lever, midi, coucher, avec ±minutes, ou HH:mm)");
    }

    /** Minute de la journée (0..1440) à laquelle ce point clé tombe, pour les horaires solaires donnés. */
    double minuteOfDay(LocalTime sunrise, LocalTime noon, LocalTime sunset) {
        LocalTime base = switch (anchor) {
            case SUNRISE -> sunrise;
            case NOON -> noon;
            case SUNSET -> sunset;
            case CLOCK -> clock;
        };
        double minute = base.toSecondOfDay() / 60.0 + offsetMinutes;
        return ((minute % 1440) + 1440) % 1440;
    }

    /** Moment au format texte : {@code lever-20}, {@code midi}, {@code 22:30}… */
    public String moment() {
        return anchor == Anchor.CLOCK
                ? String.format(Locale.ROOT, "%02d:%02d", clock.getHour(), clock.getMinute())
                : anchor.label() + (offsetMinutes == 0 ? "" : (offsetMinutes > 0 ? "+" : "") + offsetMinutes);
    }

    /** Construit un point clé à partir de ses trois éléments (horizon et ciel au format #RRGGBB). */
    public static Keyframe of(String moment, String horizon, String sky) {
        return parse(moment + "=" + horizon + (sky == null || sky.isBlank() ? "" : "/" + sky));
    }

    @Override
    public String toString() {
        return moment() + "=" + horizon.toHex() + (sky.equals(horizon) ? "" : "/" + sky.toHex());
    }
}
