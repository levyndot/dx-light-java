package fr.levente.dxlight.sync;

/**
 * Méthode de capture d'écran ({@code sync.capture}).
 */
public enum CaptureMode {
    /** DXGI si possible, sinon GDI, sinon Robot. */
    AUTO,
    /** Desktop Duplication : réduction sur la carte graphique, la plus rapide (Windows 8+). */
    DXGI,
    /** Copie d'écran GDI réduite par Windows (~70 ms en 4K). */
    GDI,
    /** java.awt.Robot : portable mais lent. */
    ROBOT
}
