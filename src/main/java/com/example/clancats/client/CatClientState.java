package com.example.clancats.client;

import com.example.clancats.CatAbilities;
import com.example.clancats.PouncePayload;
import com.example.clancats.data.CatLook;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.CatVariant;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cat players are drawn by a hidden, client-only {@link CatEntity} that mirrors the player's
 * position, rotation, walking animation and pose. Nothing is spawned in the world.
 */
public final class CatClientState {
    private static final Map<UUID, CatEntity> CATS = new HashMap<>();
    /** Fur name last applied to each dummy cat ("" = default). */
    private static final Map<UUID, String> FUR = new HashMap<>();

    /** Color / ears / tail / size of each dummy cat (read by {@link CatLookRenderer}). */
    private static final Map<CatEntity, CatLook> LOOKS = new IdentityHashMap<>();
    /** While the cat creator is open, the local player's cat shows this instead of the saved look. */
    public static CatLook PREVIEW = null;

    private CatClientState() {}

    /** The look to draw this dummy cat with, or null for any other cat (vanilla, wild). */
    public static CatLook lookFor(CatEntity cat) {
        return LOOKS.get(cat);
    }

    private static void applyLook(AbstractClientPlayerEntity p, CatEntity cat) {
        boolean local = p == MinecraftClient.getInstance().player;
        CatLook look = (local && PREVIEW != null) ? PREVIEW : CatAbilities.lookOf(p);
        LOOKS.put(cat, look);
        // Size: the dummy cat's own scale attribute is what the renderer scales by.
        EntityAttributeInstance scale = cat.getAttributeInstance(EntityAttributes.GENERIC_SCALE);
        if (scale != null && scale.getBaseValue() != look.sizeFactor()) {
            scale.setBaseValue(look.sizeFactor());
        }
    }

    public static boolean isCat(AbstractClientPlayerEntity p) {
        return CatAbilities.isCat(p);
    }

    public static CatEntity catFor(AbstractClientPlayerEntity p) {
        if (!CatAbilities.isCat(p)) return null;
        CatEntity cat = CATS.get(p.getUuid());
        if (cat == null || cat.getWorld() != p.getWorld()) {
            if (cat != null) LOOKS.remove(cat);
            cat = new CatEntity(EntityType.CAT, p.getWorld());
            CATS.put(p.getUuid(), cat);
            FUR.remove(p.getUuid());
        }
        applyFur(p, cat);
        applyLook(p, cat);
        return cat;
    }

    /** Uses the player's chosen fur, or a pattern picked from their UUID if they have none. */
    private static void applyFur(AbstractClientPlayerEntity p, CatEntity cat) {
        String fur = CatAbilities.furOf(p);
        if (fur.equals(FUR.get(p.getUuid()))) return;
        FUR.put(p.getUuid(), fur);

        List<RegistryEntry.Reference<CatVariant>> variants = Registries.CAT_VARIANT.streamEntries().toList();
        RegistryEntry.Reference<CatVariant> pick = null;
        if (!fur.isEmpty()) {
            for (RegistryEntry.Reference<CatVariant> v : variants) {
                if (v.registryKey().getValue().getPath().equals(fur)) pick = v;
            }
        }
        if (pick == null && !variants.isEmpty()) {
            pick = variants.get(Math.floorMod(p.getUuid().hashCode(), variants.size()));
        }
        if (pick != null) cat.setVariant(pick);
    }

    public static void clear() {
        CATS.clear();
        FUR.clear();
        LOOKS.clear();
    }

    public static void tick(MinecraftClient mc) {
        ClientWorld world = mc.world;
        if (world == null) {
            clear();
            return;
        }
        for (AbstractClientPlayerEntity p : world.getPlayers()) {
            CatEntity cat = catFor(p);
            if (cat == null) {
                CatEntity old = CATS.remove(p.getUuid());
                if (old != null) LOOKS.remove(old);
                FUR.remove(p.getUuid());
                continue;
            }
            sync(mc, p, cat);
        }
    }

    private static void sync(MinecraftClient mc, AbstractClientPlayerEntity p, CatEntity cat) {
        double dx = p.getX() - p.prevX;
        double dz = p.getZ() - p.prevZ;
        double distSq = dx * dx + dz * dz;
        boolean still = distSq < 1.0E-5;

        cat.limbAnimator.updateLimbs(Math.min((float) Math.sqrt(distSq) * 4.0f, 1.0f), 0.4f);
        cat.setPosition(p.getX(), p.getY(), p.getZ());
        cat.age = p.age;

        cat.prevBodyYaw = p.prevBodyYaw;
        cat.bodyYaw = p.bodyYaw;
        cat.prevHeadYaw = p.prevHeadYaw;
        cat.headYaw = p.headYaw;
        cat.prevYaw = p.prevYaw;
        cat.setYaw(p.getYaw());
        cat.prevPitch = p.prevPitch;
        cat.setPitch(p.getPitch());

        // Sneak while moving = stalking crouch. Sneak while still = sit.
        cat.setPose(p.isSneaking() && !still ? EntityPose.CROUCHING : EntityPose.STANDING);
        cat.setInSittingPose(p.isSneaking() && still);
        cat.setSprinting(p.isSprinting());
        cat.hurtTime = p.hurtTime;
        cat.deathTime = p.deathTime;

        if (p != mc.player) {
            cat.setCustomName(p.getDisplayName()); // keeps clan colours / rank suffix
            cat.setCustomNameVisible(true);
        } else {
            cat.setCustomNameVisible(false);
        }
    }

    private static boolean prevOnGround = true;
    private static int pounceCooldown = 0;

    /** Jump while sneaking (stalking) to launch forward in a pounce. The server resolves the hit. */
    public static void tickPounce(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null) {
            prevOnGround = true;
            return;
        }
        if (pounceCooldown > 0) pounceCooldown--;

        boolean onGround = p.isOnGround();
        boolean jumped = prevOnGround && !onGround && p.getVelocity().y > 0.1;
        prevOnGround = onGround;
        if (!jumped || pounceCooldown > 0) return;
        if (!CatAbilities.isCat(p) || !p.isSneaking() || p.isSpectator()
                || p.getAbilities().flying || p.isTouchingWater()) return;
        if (!mc.options.jumpKey.isPressed()) return;

        Vec3d dir = Vec3d.fromPolar(0.0f, p.getYaw());
        Vec3d v = p.getVelocity();
        p.setVelocity(v.x + dir.x * 0.75, v.y + 0.12, v.z + dir.z * 0.75);
        pounceCooldown = 30;
        ClientPlayNetworking.send(new PouncePayload());
    }

    /** Hold jump against logs, leaves or fences to scramble up them. */
    public static void tickClimbing(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null) return;
        if (!CatAbilities.isCat(p) || p.isSpectator() || p.getAbilities().flying) return;
        if (!mc.options.jumpKey.isPressed() || !p.horizontalCollision) return;

        BlockPos base = p.getBlockPos();
        boolean nearClimbable = false;
        for (Direction d : Direction.Type.HORIZONTAL) {
            if (isClimbable(mc.world.getBlockState(base.offset(d))) || isClimbable(mc.world.getBlockState(base.up().offset(d)))) {
                nearClimbable = true;
                break;
            }
        }
        if (!nearClimbable) return;

        Vec3d v = p.getVelocity();
        p.setVelocity(v.x, 0.2, v.z);
        p.fallDistance = 0;
    }

    private static boolean isClimbable(BlockState s) {
        return s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.FENCES);
    }
}
