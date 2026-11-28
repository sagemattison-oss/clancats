package com.example.clancats.data;

import com.example.clancats.CampUpgrade;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Uuids;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A wild camp that a clan has claimed. {@code center} is the floor under the Great Rock,
 * {@code markerY} is the height of the rock's top above it, {@code kind} is cave (0) or surface (1),
 * {@code upgrades} are the ids of the {@link CampUpgrade}s the camp has bought, and {@code cats} is the
 * camp's roster: the UUIDs of the recruited cats that live there (a camp holds at most 25).
 */
public record CampClaim(BlockPos center, int rot, String clan, int markerY, int kind, List<String> upgrades,
                        List<UUID> cats) {
    public static final Codec<CampClaim> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("center").forGetter(CampClaim::center),
            Codec.INT.fieldOf("rot").forGetter(CampClaim::rot),
            Codec.STRING.fieldOf("clan").forGetter(CampClaim::clan),
            Codec.INT.optionalFieldOf("marker_y", 7).forGetter(CampClaim::markerY),
            Codec.INT.optionalFieldOf("kind", 0).forGetter(CampClaim::kind),
            Codec.STRING.listOf().optionalFieldOf("upgrades", List.of()).forGetter(CampClaim::upgrades),
            Uuids.CODEC.listOf().optionalFieldOf("cats", List.of()).forGetter(CampClaim::cats)
    ).apply(i, CampClaim::new));

    public boolean has(CampUpgrade u) {
        return upgrades.contains(u.id);
    }

    public CampClaim withUpgrade(CampUpgrade u) {
        List<String> list = new ArrayList<>(upgrades);
        list.add(u.id);
        return new CampClaim(center, rot, clan, markerY, kind, List.copyOf(list), cats);
    }

    public CampClaim withCat(UUID id) {
        if (cats.contains(id)) return this;
        List<UUID> list = new ArrayList<>(cats);
        list.add(id);
        return new CampClaim(center, rot, clan, markerY, kind, upgrades, List.copyOf(list));
    }

    public CampClaim withoutCat(UUID id) {
        if (!cats.contains(id)) return this;
        List<UUID> list = new ArrayList<>(cats);
        list.remove(id);
        return new CampClaim(center, rot, clan, markerY, kind, upgrades, List.copyOf(list));
    }
}
