package fr.levente.dxlight.color;

import java.awt.Color;

/**
 * Chaîne de traitement appliquée à chaque couleur avant envoi.
 * <p>
 * Ordre : seuil et fondu vers le noir → saturation → luminosité → gamma → limitation de puissance
 * → ordre des fils.
 *
 * @param brightness      facteur de luminosité logiciel (0.0..1.0)
 * @param saturation      facteur de saturation (1.0 = inchangé)
 * @param blackThreshold  si le canal le plus fort est à ce niveau ou en dessous, la LED est éteinte
 * @param darkFade        au-dessus du seuil, plage (en niveaux 0..255) sur laquelle la LED remonte
 *                        progressivement de 0 à sa pleine valeur. Évite qu'un gris foncé de thème
 *                        sombre éclaire fort, sans "saut" brutal au passage du seuil.
 * @param gamma           correction gamma (1.0 = aucune, 2.2 = perception humaine). Sans elle, les
 *                        couleurs sombres paraissent beaucoup trop lumineuses sur les LED.
 * @param powerLimit      si vrai, la somme R+G+B d'une LED est plafonnée à 255. Le firmware d'origine
 *                        le fait pour protéger l'alimentation USB : un blanc pur sur 92 LED dépasse
 *                        largement ce qu'un port USB peut fournir.
 * @param wireOrder       ordre des canaux du ruban
 */
public record ColorProcessor(double brightness, double saturation, int blackThreshold, int darkFade,
                             double gamma, boolean powerLimit, WireOrder wireOrder) {

    private static final int MAX_CHANNEL_SUM = 255;

    public ColorProcessor {
        if (gamma <= 0) {
            throw new IllegalArgumentException("Gamma doit être positif : " + gamma);
        }
        if (blackThreshold < 0 || darkFade < 0) {
            throw new IllegalArgumentException("Seuil et fondu doivent être positifs");
        }
    }

    public Rgb process(Rgb input) {
        Rgb c = fadeDarkColors(input);
        if (c.equals(Rgb.BLACK)) {
            return Rgb.BLACK;
        }
        if (saturation != 1.0) {
            c = adjustSaturation(c, saturation);
        }
        if (brightness < 1.0) {
            c = c.scale(Math.max(0.0, brightness));
        }
        if (gamma != 1.0) {
            c = new Rgb(applyGamma(c.r()), applyGamma(c.g()), applyGamma(c.b()));
        }
        if (powerLimit && c.sum() > MAX_CHANNEL_SUM) {
            c = limitPower(c);
        }
        return wireOrder.apply(c);
    }

    /**
     * Ramène R+G+B à 255 au plus en conservant les proportions. L'arrondi à l'inférieur de chaque canal
     * garantit mathématiquement une somme ≤ 255 (pas de boucle de correction : l'ancienne version tournait
     * à l'infini sur un cyan, dont le rouge est déjà à 0).
     */
    static Rgb limitPower(Rgb c) {
        int sum = c.sum();
        if (sum <= MAX_CHANNEL_SUM) {
            return c;
        }
        return new Rgb(c.r() * MAX_CHANNEL_SUM / sum, c.g() * MAX_CHANNEL_SUM / sum, c.b() * MAX_CHANNEL_SUM / sum);
    }

    /** Éteint sous le seuil, puis remonte linéairement sur {@code darkFade} niveaux. */
    private Rgb fadeDarkColors(Rgb c) {
        int level = c.max();
        if (level <= blackThreshold) {
            return Rgb.BLACK;
        }
        if (darkFade > 0 && level < blackThreshold + darkFade) {
            return c.scale((double) (level - blackThreshold) / darkFade);
        }
        return c;
    }

    private int applyGamma(int value) {
        return (int) Math.round(255.0 * Math.pow(value / 255.0, gamma));
    }

    private static Rgb adjustSaturation(Rgb c, double factor) {
        float[] hsb = Color.RGBtoHSB(c.r(), c.g(), c.b(), null);
        float s = (float) Math.min(1.0, hsb[1] * factor);
        return Rgb.fromPackedRgb(Color.HSBtoRGB(hsb[0], s, hsb[2]));
    }
}
