package fr.levente.dxlight.config;

import fr.levente.dxlight.color.ColorProcessor;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.color.WireOrder;
import fr.levente.dxlight.sync.CaptureMode;
import fr.levente.dxlight.sync.LedLayout;
import fr.levente.dxlight.sync.ScreenSyncEngine;
import fr.levente.dxlight.sync.SegmentEncoder;

/**
 * Configuration complète de l'application (persistée par {@link ConfigStore}).
 */
public record AppConfig(
        LedLayout layout,
        int displayIndex,
        CaptureMode captureMode,
        int fps,
        int maxSegments,
        int maxSendFps,
        double smoothing,
        double brightness,
        double saturation,
        int blackThreshold,
        int darkFade,
        double gamma,
        boolean powerLimit,
        WireOrder wireOrder,
        Rgb staticColor,
        StartupMode startupMode,
        DaylightConfig daylight) {

    public enum StartupMode { SYNC, STATIC, OFF, DAYLIGHT }


    /** {@code sync.display=-1} : suivre l'écran principal de Windows. */
    public static final int PRIMARY_DISPLAY = -1;

    public AppConfig withDisplayIndex(int index) {
        return new AppConfig(layout, index, captureMode, fps, maxSegments, maxSendFps, smoothing, brightness, saturation, blackThreshold,
                darkFade, gamma, powerLimit, wireOrder, staticColor, startupMode, daylight);
    }

    public static AppConfig defaults() {
        return new AppConfig(LedLayout.defaultFor27Inch(), PRIMARY_DISPLAY, CaptureMode.AUTO, 30, SegmentEncoder.DEFAULT_MAX_SEGMENTS, ScreenSyncEngine.DEFAULT_MAX_SEND_FPS, 0.3, 1.0, 1.2, 15, 30, 2.2, true,
                WireOrder.RGB, Rgb.fromHex("#0000FF"), StartupMode.SYNC, DaylightConfig.defaults());
    }

    public ColorProcessor colorProcessor() {
        return new ColorProcessor(brightness, saturation, blackThreshold, darkFade, gamma, powerLimit, wireOrder);
    }

    /**
     * Traitement pour la couleur fixe : la couleur choisie est affichée telle quelle
     * (pas de seuil de noir, de saturation ni de gamma), seules luminosité et protections s'appliquent.
     */
    public ColorProcessor staticColorProcessor() {
        return new ColorProcessor(brightness, 1.0, 0, 0, 1.0, powerLimit, wireOrder);
    }

    public AppConfig withStaticColor(Rgb color) {
        return new AppConfig(layout, displayIndex, captureMode, fps, maxSegments, maxSendFps, smoothing, brightness, saturation, blackThreshold,
                darkFade, gamma, powerLimit, wireOrder, color, startupMode, daylight);
    }

    public AppConfig withBrightness(double value) {
        return new AppConfig(layout, displayIndex, captureMode, fps, maxSegments, maxSendFps, smoothing, value, saturation, blackThreshold,
                darkFade, gamma, powerLimit, wireOrder, staticColor, startupMode, daylight);
    }

    public AppConfig withStartupMode(StartupMode mode) {
        return new AppConfig(layout, displayIndex, captureMode, fps, maxSegments, maxSendFps, smoothing, brightness, saturation, blackThreshold,
                darkFade, gamma, powerLimit, wireOrder, staticColor, mode, daylight);
    }
}
