package fr.levente.dxlight.config;

import fr.levente.dxlight.daylight.DaylightSchedule;
import fr.levente.dxlight.daylight.Keyframe;

import java.time.ZoneId;
import java.util.List;

/**
 * Réglages du mode « lumière du jour ».
 *
 * @param latitude  latitude du lieu (degrés, positif au nord)
 * @param longitude longitude du lieu (degrés, positif à l'est)
 * @param keyframes points clés de la journée (voir {@link Keyframe})
 */
public record DaylightConfig(double latitude, double longitude, String keyframes) {

    /** Centre de la France : à remplacer par ses propres coordonnées pour des horaires exacts. */
    public static DaylightConfig defaults() {
        return new DaylightConfig(46.6, 2.4, DaylightSchedule.DEFAULT_KEYFRAMES);
    }

    public DaylightConfig {
        if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Coordonnées invalides : " + latitude + ", " + longitude);
        }
        DaylightSchedule.parseKeyframes(keyframes); // valide la syntaxe dès le chargement
    }

    public DaylightSchedule schedule() {
        List<Keyframe> parsed = DaylightSchedule.parseKeyframes(keyframes);
        return new DaylightSchedule(parsed, latitude, longitude, ZoneId.systemDefault());
    }
}
