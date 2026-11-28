package com.example.clancats.client;

import com.example.clancats.ActionPayload;
import com.example.clancats.MenuPayload;
import com.example.clancats.OpenRecruitPayload;
import com.example.clancats.entity.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.EntityType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

public class ClanCatsClient implements ClientModInitializer {
    private static KeyBinding furMenuKey;
    private static KeyBinding hubMenuKey;
    /** The on-screen "press J" hint stops once the hub has been opened this session. */
    private static boolean hubSeen = false;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(OpenRecruitPayload.ID, (payload, context) ->
                context.client().execute(() ->
                        context.client().setScreen(new RecruitScreen(payload.entityId(), payload.suggestedName()))));

        // Menus are built from state the server sends.
        ClientPlayNetworking.registerGlobalReceiver(MenuPayload.ID, (payload, context) ->
                context.client().execute(() ->
                        MenuScreen.receive(context.client(), payload.menu(), payload.json())));

        // Cats (ours and vanilla) use the look-aware renderer: color tint, ear and tail shapes, size.
        // Cats without a creator look render exactly like vanilla.
        EntityRendererRegistry.register(EntityType.CAT, CatLookRenderer::new);
        EntityRendererRegistry.register(ModEntities.WILD_CAT, CatLookRenderer::new);

        furMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.clancats.fur_menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.clancats"));
        hubMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.clancats.hub_menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.clancats"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            CatClientState.tick(client);
            CatClientState.tickClimbing(client);
            CatClientState.tickPounce(client);
            while (furMenuKey.wasPressed()) {
                if (client.currentScreen == null && client.player != null) {
                    client.setScreen(new CreatorScreen());
                }
            }
            while (hubMenuKey.wasPressed()) {
                if (client.currentScreen == null && client.player != null) {
                    hubSeen = true;
                    ClientPlayNetworking.send(new ActionPayload("open", "hub", ""));
                }
            }
        });
        // Until you open the hub, a non-cat sees a hint at the top of the screen.
        HudRenderCallback.EVENT.register((context, tickCounter) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (hubSeen || mc.player == null || mc.currentScreen != null || mc.options.hudHidden) return;
            if (CatClientState.isCat(mc.player)) return;
            Text hint = Text.literal("Press ").append(hubMenuKey.getBoundKeyLocalizedText())
                    .append(" to become a cat").formatted(Formatting.GOLD);
            int x = (mc.getWindow().getScaledWidth() - mc.textRenderer.getWidth(hint)) / 2;
            context.drawTextWithShadow(mc.textRenderer, hint, x, 12, 0xFFFFAA00);
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            CatClientState.clear();
            hubSeen = false;
        });
    }
}
