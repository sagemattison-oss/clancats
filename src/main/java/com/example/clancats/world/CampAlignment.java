package com.example.clancats.world;

import com.example.clancats.data.CatClan;

/**
 * Some wild camps are born aligned to a clan: their cats are that clan's guards (hostile to members of
 * other clans) until someone claims the camp. Decided from the camp's own random seed, so it is
 * the same every time the camp is generated.
 */
public final class CampAlignment {
    private CampAlignment() {}

    /** Roughly this share of wild camps start aligned to a clan. */
    public static final int ALIGNED_PERCENT = 40;

    /** The clan this camp belongs to, or null for an ordinary wild camp. */
    public static CatClan clanFor(long seed) {
        long h = seed * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        if (Math.floorMod(h, 100L) >= ALIGNED_PERCENT) return null;
        CatClan[] all = CatClan.values();
        return all[(int) Math.floorMod(h >>> 8, (long) all.length)];
    }
}
