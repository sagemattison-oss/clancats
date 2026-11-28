package com.example.clancats;

import com.example.clancats.data.CatData;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Tells players how to start: shortly after joining, a player who isn't a cat yet is told to press J
 * (and a cat with no clan is told to press J to pick one). Text.keybind shows whatever key they bound.
 */
public final class JoinPrompts {
    private JoinPrompts() {}

    /** Ticks to wait after joining so the message isn't buried under join spam. */
    private static final int DELAY = 80;

    private static final Map<UUID, Integer> PENDING = new HashMap<>();

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                PENDING.put(handler.player.getUuid(), DELAY));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                PENDING.remove(handler.player.getUuid()));
        ServerTickEvents.END_SERVER_TICK.register(JoinPrompts::tick);
    }

    private static void tick(MinecraftServer server) {
        if (PENDING.isEmpty()) return;
        Iterator<Map.Entry<UUID, Integer>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            int left = e.getValue() - 1;
            if (left > 0) {
                e.setValue(left);
                continue;
            }
            it.remove();
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(e.getKey());
            if (p != null) prompt(p);
        }
    }

    private static void prompt(ServerPlayerEntity p) {
        CatData d = CatAbilities.data(p);
        Text key = Text.keybind("key.clancats.hub_menu");
        if (!d.cat()) {
            Text msg = Text.literal("Welcome to Clan Cats! Press ").append(key)
                    .append(" to open the clan hub and become a cat.").formatted(Formatting.GOLD);
            p.sendMessage(msg, false);
            p.sendMessage(msg, true);
        } else if (d.clanOpt().isEmpty()) {
            Text msg = Text.literal("You walk alone. Press ").append(key)
                    .append(" to choose a clan.").formatted(Formatting.GOLD);
            p.sendMessage(msg, true);
        }
    }
}
