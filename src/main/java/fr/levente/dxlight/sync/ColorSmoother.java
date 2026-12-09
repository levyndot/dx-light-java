package fr.levente.dxlight.sync;

import fr.levente.dxlight.color.Rgb;

import java.util.ArrayList;
import java.util.List;

/**
 * Lissage temporel (moyenne mobile exponentielle) pour éviter le scintillement.
 * {@code smoothing} = 0 : aucune inertie ; proche de 1 : transitions très douces.
 */
public final class ColorSmoother {

    private final double smoothing;
    private double[][] state;

    public ColorSmoother(double smoothing) {
        if (smoothing < 0 || smoothing >= 1) {
            throw new IllegalArgumentException("Lissage attendu dans [0, 1[ : " + smoothing);
        }
        this.smoothing = smoothing;
    }

    public List<Rgb> apply(List<Rgb> colors) {
        if (state == null || state.length != colors.size()) {
            state = new double[colors.size()][];
            for (int i = 0; i < colors.size(); i++) {
                Rgb c = colors.get(i);
                state[i] = new double[] {c.r(), c.g(), c.b()};
            }
        }
        double alpha = 1 - smoothing;
        List<Rgb> out = new ArrayList<>(colors.size());
        for (int i = 0; i < colors.size(); i++) {
            Rgb c = colors.get(i);
            double[] s = state[i];
            s[0] += alpha * (c.r() - s[0]);
            s[1] += alpha * (c.g() - s[1]);
            s[2] += alpha * (c.b() - s[2]);
            out.add(new Rgb((int) Math.round(s[0]), (int) Math.round(s[1]), (int) Math.round(s[2])));
        }
        return out;
    }

    public void reset() {
        state = null;
    }
}
