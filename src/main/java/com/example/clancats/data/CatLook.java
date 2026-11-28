package com.example.clancats.data;

import java.util.Locale;

/**
 * A cat's appearance choices on top of its coat pattern: a color tint, an ear shape, a tail shape
 * and a size step. Stored as a short string ("ff8800_1_2_3") in {@link CatData} and in a modifier name
 * on the scale attribute, so other players' clients can read it without custom networking.
 */
public record CatLook(int tint, int ears, int tail, int size) {
    public static final String[] EAR_NAMES = {"Standard", "Tall", "Wide", "Tufted"};
    public static final String[] TAIL_NAMES = {"Standard", "Bobtail", "Fluffy", "Long"};
    public static final String[] SIZE_NAMES = {"Small", "Smallish", "Average", "Largish", "Large"};
    private static final double[] SIZE_FACTORS = {0.8, 0.9, 1.0, 1.1, 1.2};

    // Declared after the arrays above: the constructor reads their lengths, so building DEFAULT earlier would fail.
    public static final CatLook DEFAULT = new CatLook(0xFFFFFF, 0, 0, 2);

    /** Clamps every field into its valid range. */
    public CatLook {
        tint &= 0xFFFFFF;
        ears = clamp(ears, EAR_NAMES.length);
        tail = clamp(tail, TAIL_NAMES.length);
        size = clamp(size, SIZE_NAMES.length);
    }

    private static int clamp(int v, int count) {
        return Math.max(0, Math.min(count - 1, v));
    }

    public double sizeFactor() {
        return SIZE_FACTORS[size];
    }

    public boolean isDefault() {
        return this.equals(DEFAULT);
    }

    public CatLook withTint(int v) { return new CatLook(v, ears, tail, size); }
    public CatLook withEars(int v) { return new CatLook(tint, v, tail, size); }
    public CatLook withTail(int v) { return new CatLook(tint, ears, v, size); }
    public CatLook withSize(int v) { return new CatLook(tint, ears, tail, v); }

    /** Lower-case letters, digits and underscores only, so it is safe inside an Identifier path. */
    public String encode() {
        return String.format(Locale.ROOT, "%06x_%d_%d_%d", tint, ears, tail, size);
    }

    public static CatLook decode(String s) {
        if (s == null || s.isEmpty()) return DEFAULT;
        String[] p = s.split("_");
        if (p.length != 4) return DEFAULT;
        try {
            return new CatLook(Integer.parseInt(p[0], 16), Integer.parseInt(p[1]),
                    Integer.parseInt(p[2]), Integer.parseInt(p[3]));
        } catch (NumberFormatException e) {
            return DEFAULT;
        }
    }
}
