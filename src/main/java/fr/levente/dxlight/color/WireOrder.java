package fr.levente.dxlight.color;

/**
 * Ordre physique des canaux sur le ruban (certains rubans sont câblés en GRB, BGR...).
 */
public enum WireOrder {
    RGB, RBG, GRB, GBR, BRG, BGR;

    /** Réordonne une couleur logique pour qu'elle s'affiche correctement sur le ruban. */
    public Rgb apply(Rgb c) {
        return switch (this) {
            case RGB -> c;
            case RBG -> new Rgb(c.r(), c.b(), c.g());
            case GRB -> new Rgb(c.g(), c.r(), c.b());
            case GBR -> new Rgb(c.g(), c.b(), c.r());
            case BRG -> new Rgb(c.b(), c.r(), c.g());
            case BGR -> new Rgb(c.b(), c.g(), c.r());
        };
    }

    /** Opération inverse de {@link #apply} : retrouve la couleur logique à partir de celle envoyée au ruban. */
    public Rgb invert(Rgb c) {
        return switch (this) {
            case GBR -> BRG.apply(c);
            case BRG -> GBR.apply(c);
            default -> apply(c); // les autres permutations sont leur propre inverse
        };
    }
}
