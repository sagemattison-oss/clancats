package com.example.clancats;

import com.example.clancats.data.CampClaim;
import com.example.clancats.data.CatClan;
import com.example.clancats.entity.ModEntities;
import com.example.clancats.entity.WildCatEntity;
import com.example.clancats.world.CampLayout;
import com.example.clancats.world.CampSpots;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Clan-vs-clan raids. Once a claimed camp has {@link #MIN_CATS} or more cats on its roster and a member of
 * the clan is nearby, a rival clan's cats turn up now and then and attack the camp. Raids end when every
 * raider is down or after a few minutes, when the survivors retreat. Never on Peaceful.
 */
public final class RaidManager {
    private RaidManager() {}

    public static final int MIN_CATS = 5;
    private static final int RAID_TICKS = 9000;      // 7.5 minutes
    private static final int FIRST_DELAY = 12000;    // 10 to 20 minutes after the camp reaches 5 cats
    private static final int REPEAT_DELAY = 24000;   // 20 to 40 minutes between raids

    private static final class Raid {
        final String victim;
        final String attacker;
        final List<UUID> raiders;
        final long start;

        Raid(String victim, String attacker, List<UUID> raiders, long start) {
            this.victim = victim;
            this.attacker = attacker;
            this.raiders = raiders;
            this.start = start;
        }
    }

    /** When each camp's next raid is due (server ticks). Not saved: a restart just resets the countdown. */
    private static final Map<BlockPos, Long> NEXT = new HashMap<>();
    private static final Map<BlockPos, Raid> ACTIVE = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(RaidManager::tick);
    }

    private static void tick(MinecraftServer server) {
        int t = server.getTicks();
        if (t % 100 != 0) return;
        ServerWorld world = server.getOverworld();
        updateRaids(server, world, t);
        if (world.getDifficulty() == Difficulty.PEACEFUL) return;

        for (CampClaim c : CampClaims.all(server)) {
            BlockPos key = c.center();
            if (ACTIVE.containsKey(key)) continue;
            if (c.cats().size() < MIN_CATS) {
                NEXT.remove(key); // the countdown starts when the camp reaches 5 cats
                continue;
            }
            if (!clanMemberNear(world, c)) continue;
            Long due = NEXT.get(key);
            if (due == null) {
                NEXT.put(key, (long) t + FIRST_DELAY + world.getRandom().nextInt(FIRST_DELAY));
                continue;
            }
            if (t < due) continue;
            if (start(server, world, c)) {
                NEXT.put(key, (long) t + REPEAT_DELAY + world.getRandom().nextInt(REPEAT_DELAY));
            } else {
                NEXT.put(key, (long) t + 1200); // no room to spawn raiders right now; try again in a minute
            }
        }
    }

    private static boolean clanMemberNear(ServerWorld world, CampClaim c) {
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (!CatAbilities.data(p).clan().equals(c.clan())) continue;
            double dx = p.getX() - (c.center().getX() + 0.5);
            double dz = p.getZ() - (c.center().getZ() + 0.5);
            if (dx * dx + dz * dz < 80.0 * 80.0 && Math.abs(p.getY() - c.center().getY()) < 60.0) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ starting a raid
    /** Operator test command: raid the nearest camp of your clan right now. */
    public static CatActions.Result startNow(ServerPlayerEntity p) {
        CatClan clan = CatAbilities.data(p).clanOpt().orElse(null);
        if (clan == null) return CatActions.Result.bad("Join a clan first.");
        MinecraftServer server = p.getServer();
        Optional<CampClaim> camp = CampClaims.nearest(server, clan.id, p.getPos());
        if (camp.isEmpty()) return CatActions.Result.bad(clan.display + " has no camp to raid.");
        if (ACTIVE.containsKey(camp.get().center())) return CatActions.Result.bad("A raid is already under way.");
        if (!start(server, server.getOverworld(), camp.get())) {
            return CatActions.Result.bad("Couldn't find room to spawn raiders at that camp.");
        }
        NEXT.put(camp.get().center(), (long) server.getTicks() + REPEAT_DELAY);
        return CatActions.Result.good("Raid started.", Formatting.RED);
    }

    private static boolean start(MinecraftServer server, ServerWorld world, CampClaim claim) {
        List<CatClan> rivals = Arrays.stream(CatClan.values()).filter(c -> !c.id.equals(claim.clan())).toList();
        if (rivals.isEmpty()) return false;
        CatClan attacker = rivals.get(world.getRandom().nextInt(rivals.size()));
        int count = Math.min(8, 2 + claim.cats().size() / 4); // 3 raiders at 5 cats, 8 at 24+

        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BlockPos spot = spawnSpot(world, claim, i);
            if (spot == null) continue;
            WildCatEntity raider = new WildCatEntity(ModEntities.WILD_CAT, world);
            raider.refreshPositionAndAngles(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5,
                    world.getRandom().nextFloat() * 360.0f, 0.0f);
            raider.initialize(world, world.getLocalDifficulty(spot), SpawnReason.EVENT, null);
            raider.becomeRaider(attacker.id, claim.clan(), claim.center());
            world.spawnEntity(raider);
            world.spawnParticles(ParticleTypes.CLOUD, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5,
                    8, 0.3, 0.3, 0.3, 0.02);
            ids.add(raider.getUuid());
        }
        if (ids.isEmpty()) return false;

        ACTIVE.put(claim.center(), new Raid(claim.clan(), attacker.id, ids, server.getTicks()));
        CatActions.tellClan(server, claim.clan(), "RAID! " + attacker.display + " cats are attacking your camp at x "
                + claim.center().getX() + ", z " + claim.center().getZ() + ". Defend it!");
        return true;
    }

    /** A free floor spot where raiders appear: just inside a cave camp's entrance, or outside a surface camp's gap. */
    private static BlockPos spawnSpot(ServerWorld world, CampClaim claim, int index) {
        BlockPos c = claim.center();
        int rot = claim.rot();
        for (int attempt = 0; attempt < 6; attempt++) {
            int lz = (index * 3 + attempt * 2) % 7 - 3;
            if (claim.kind() == CampSpots.SURFACE) {
                int lx = 22 + world.getRandom().nextInt(4);
                int wx = c.getX() + CampLayout.worldDX(rot, lx, lz);
                int wz = c.getZ() + CampLayout.worldDZ(rot, lx, lz);
                if (!world.isChunkLoaded(wx >> 4, wz >> 4)) continue;
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, wx, wz);
                BlockPos p = new BlockPos(wx, y, wz);
                if (world.getBlockState(p).isAir() && world.getBlockState(p.down()).isSolidBlock(world, p.down())) return p;
            } else {
                int lx = 8 + (attempt % 2);
                int wx = c.getX() + CampLayout.worldDX(rot, lx, lz);
                int wz = c.getZ() + CampLayout.worldDZ(rot, lx, lz);
                BlockPos p = new BlockPos(wx, c.getY(), wz);
                if (!world.isChunkLoaded(p)) continue;
                if (world.getBlockState(p).isAir() && world.getBlockState(p.up()).isAir()
                        && !world.getBlockState(p.down()).isAir()) return p;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ ending raids
    private static void updateRaids(MinecraftServer server, ServerWorld world, int t) {
        Iterator<Map.Entry<BlockPos, Raid>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Raid> e = it.next();
            Raid raid = e.getValue();
            boolean campExists = CampClaims.at(server, e.getKey()).isPresent();

            List<WildCatEntity> alive = new ArrayList<>();
            for (UUID id : raid.raiders) {
                Entity en = world.getEntity(id);
                if (en instanceof WildCatEntity w && w.isAlive()) alive.add(w);
            }
            boolean timedOut = t - raid.start > RAID_TICKS;
            if (!alive.isEmpty() && !timedOut && campExists) continue;

            String attacker = CatActions.clanName(raid.attacker);
            if (!alive.isEmpty()) {
                for (WildCatEntity w : alive) {
                    world.spawnParticles(ParticleTypes.CLOUD, w.getX(), w.getY() + 0.5, w.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
                    w.discard();
                }
                if (campExists) CatActions.tellClan(server, raid.victim, "The " + attacker + " raiders retreated.");
            } else if (campExists) {
                CatActions.tellClan(server, raid.victim, "The " + attacker + " raid is over. Your camp held!");
            }
            it.remove();
        }
    }
}
