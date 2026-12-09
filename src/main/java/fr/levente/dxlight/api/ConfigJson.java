package fr.levente.dxlight.api;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.config.AppConfig;
import fr.levente.dxlight.config.DaylightConfig;
import fr.levente.dxlight.daylight.DaylightSchedule;
import fr.levente.dxlight.daylight.Keyframe;
import fr.levente.dxlight.sync.CaptureMode;
import fr.levente.dxlight.sync.LedLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Conversion de la configuration en JSON pour l'interface, et inversement.
 *
 * <pre>
 * {
 *   "layout":   { "top", "right", "bottom", "left", "start", "direction", "offset", "depth" },
 *   "sync":     { "display", "capture", "fps", "maxSendFps", "maxSegments", "smoothing" },
 *   "color":    { "brightness", "saturation", "blackThreshold", "darkFade", "gamma", "powerLimit", "wireOrder" },
 *   "staticColor": "#RRGGBB",
 *   "startupMode": "SYNC|STATIC|OFF|DAYLIGHT",
 *   "daylight": { "latitude", "longitude", "keyframes": [ { "moment", "horizon", "sky" } ] }
 * }
 * </pre>
 */
public final class ConfigJson {

    private ConfigJson() {
    }

    public static Map<String, Object> toJson(AppConfig c) {
        Map<String, Object> json = new LinkedHashMap<>();
        LedLayout l = c.layout();
        json.put("layout", map(
                "top", l.top(), "right", l.right(), "bottom", l.bottom(), "left", l.left(),
                "start", l.start().name(), "direction", l.direction().name(),
                "offset", l.offset(), "depth", l.depth()));
        json.put("sync", map(
                "display", c.displayIndex(), "capture", c.captureMode().name(), "fps", c.fps(),
                "maxSendFps", c.maxSendFps(), "maxSegments", c.maxSegments(), "smoothing", c.smoothing()));
        json.put("color", map(
                "brightness", c.brightness(), "saturation", c.saturation(), "blackThreshold", c.blackThreshold(),
                "darkFade", c.darkFade(), "gamma", c.gamma(), "powerLimit", c.powerLimit(),
                "wireOrder", c.wireOrder().name()));
        json.put("staticColor", c.staticColor().toHex());
        json.put("startupMode", c.startupMode().name());
        List<Object> keyframes = new ArrayList<>();
        for (Keyframe k : DaylightSchedule.parseKeyframes(c.daylight().keyframes())) {
            keyframes.add(map("moment", k.moment(), "horizon", k.horizon().toHex(), "sky", k.sky().toHex()));
        }
        json.put("daylight", map(
                "latitude", c.daylight().latitude(), "longitude", c.daylight().longitude(), "keyframes", keyframes));
        return json;
    }

    /** Lit la configuration envoyée par l'interface. Les sections absentes gardent les valeurs de {@code base}. */
    @SuppressWarnings("unchecked")
    public static AppConfig fromJson(Map<String, Object> json, AppConfig base) {
        Map<String, Object> layout = section(json, "layout");
        Map<String, Object> sync = section(json, "sync");
        Map<String, Object> color = section(json, "color");
        Map<String, Object> daylight = section(json, "daylight");
        LedLayout bl = base.layout();

        LedLayout newLayout = new LedLayout(
                integer(layout, "top", bl.top()), integer(layout, "right", bl.right()),
                integer(layout, "bottom", bl.bottom()), integer(layout, "left", bl.left()),
                enumOf(layout, "start", LedLayout.Corner.class, bl.start()),
                enumOf(layout, "direction", LedLayout.Direction.class, bl.direction()),
                integer(layout, "offset", bl.offset()), decimal(layout, "depth", bl.depth()));

        String keyframes = base.daylight().keyframes();
        if (daylight.get("keyframes") instanceof List<?> list) {
            List<Keyframe> parsed = new ArrayList<>();
            for (Object item : list) {
                Map<String, Object> k = (Map<String, Object>) item;
                parsed.add(Keyframe.of(String.valueOf(k.get("moment")), String.valueOf(k.get("horizon")),
                        k.get("sky") == null ? null : String.valueOf(k.get("sky"))));
            }
            keyframes = DaylightSchedule.formatKeyframes(parsed);
        }
        DaylightConfig newDaylight = new DaylightConfig(
                decimal(daylight, "latitude", base.daylight().latitude()),
                decimal(daylight, "longitude", base.daylight().longitude()),
                keyframes);

        return new AppConfig(
                newLayout,
                integer(sync, "display", base.displayIndex()),
                enumOf(sync, "capture", CaptureMode.class, base.captureMode()),
                bounded(integer(sync, "fps", base.fps()), 1, 240, "sync.fps"),
                bounded(integer(sync, "maxSegments", base.maxSegments()), 1, 92, "sync.maxSegments"),
                bounded(integer(sync, "maxSendFps", base.maxSendFps()), 1, 120, "sync.maxSendFps"),
                decimal(sync, "smoothing", base.smoothing()),
                decimal(color, "brightness", base.brightness()),
                decimal(color, "saturation", base.saturation()),
                integer(color, "blackThreshold", base.blackThreshold()),
                integer(color, "darkFade", base.darkFade()),
                decimal(color, "gamma", base.gamma()),
                color.get("powerLimit") instanceof Boolean b ? b : base.powerLimit(),
                enumOf(color, "wireOrder", WireOrder.class, base.wireOrder()),
                json.get("staticColor") instanceof String s ? Rgb.fromHex(s) : base.staticColor(),
                json.get("startupMode") instanceof String s
                        ? AppConfig.StartupMode.valueOf(s.toUpperCase(Locale.ROOT)) : base.startupMode(),
                newDaylight);
    }

    // ------------------------------------------------------------------ outils

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> json, String name) {
        Object value = json.get(name);
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    private static int integer(Map<String, Object> m, String key, int fallback) {
        return m.get(key) instanceof Number n ? (int) Math.round(n.doubleValue()) : fallback;
    }

    private static double decimal(Map<String, Object> m, String key, double fallback) {
        return m.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }

    private static <E extends Enum<E>> E enumOf(Map<String, Object> m, String key, Class<E> type, E fallback) {
        return m.get(key) instanceof String s ? Enum.valueOf(type, s.toUpperCase(Locale.ROOT)) : fallback;
    }

    private static int bounded(int value, int min, int max, String name) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(name + " doit être compris entre " + min + " et " + max);
        }
        return value;
    }
}
