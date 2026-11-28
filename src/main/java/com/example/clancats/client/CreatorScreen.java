package com.example.clancats.client;

import com.example.clancats.ActionPayload;
import com.example.clancats.CatAbilities;
import com.example.clancats.CatVariants;
import com.example.clancats.data.CatLook;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/**
 * The cat creator (K, or the hub): coat pattern, color, ears, tail and size, with a live preview.
 * Changes show instantly in the preview and are sent to the server, which saves them and syncs them to everyone.
 */
public class CreatorScreen extends Screen {
    private static final String[] PRESET_NAMES = {
            "Natural", "Cream", "Ginger", "Rust", "Tan", "Brown",
            "Chocolate", "Silver", "Slate", "Charcoal", "Rose", "Frost"};
    private static final int[] PRESET_RGB = {
            0xFFFFFF, 0xFFE9B8, 0xFFA860, 0xD9783A, 0xD2B48C, 0xA0703C,
            0x6B4A32, 0xC8C8D0, 0x8A94A6, 0x55555A, 0xF2B6C9, 0xB7D4F5};

    private final List<String> furs = CatVariants.namesWithDefault();
    private final List<Swatch> swatches = new ArrayList<>();
    private final ColorSlider[] sliders = new ColorSlider[3];
    private CatLook look = CatLook.DEFAULT;
    private int furIndex = 0;
    private boolean loaded = false;

    public CreatorScreen() {
        super(Text.literal("Cat creator"));
    }

    private boolean isCat() {
        return this.client != null && this.client.player != null && CatAbilities.isCat(this.client.player);
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        swatches.clear();

        if (!isCat()) {
            this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> this.close())
                    .dimensions(cx - 50, this.height / 2 + 10, 100, 20).build());
            return;
        }

        if (!loaded) {
            look = CatAbilities.lookOf(this.client.player);
            String fur = CatAbilities.furOf(this.client.player);
            furIndex = fur.isEmpty() ? 0 : Math.max(0, furs.indexOf(fur));
            loaded = true;
        }
        CatClientState.PREVIEW = look;

        int left = cx - 160;
        int right = cx + 5;

        // ---- left column: pattern, ears, tail, size ----
        int y = 108;
        addCycle(left, y, "Pattern", furs.size(), () -> furIndex, v -> {
            furIndex = v;
            ClientPlayNetworking.send(new ActionPayload("fur", furs.get(v), ""));
        }, i -> furs.get(i).equals("default") ? "Default" : CatVariants.pretty(furs.get(i)));
        y += 24;
        addCycle(left, y, "Ears", CatLook.EAR_NAMES.length, () -> look.ears(), v -> {
            look = look.withEars(v);
            pushLook();
        }, i -> CatLook.EAR_NAMES[i]);
        y += 24;
        addCycle(left, y, "Tail", CatLook.TAIL_NAMES.length, () -> look.tail(), v -> {
            look = look.withTail(v);
            pushLook();
        }, i -> CatLook.TAIL_NAMES[i]);
        y += 24;
        addCycle(left, y, "Size", CatLook.SIZE_NAMES.length, () -> look.size(), v -> {
            look = look.withSize(v);
            pushLook();
        }, i -> CatLook.SIZE_NAMES[i]);

        // ---- right column: color ----
        for (int i = 0; i < PRESET_RGB.length; i++) {
            final int rgb = PRESET_RGB[i];
            Swatch sw = new Swatch(right + (i % 4) * 40, 38 + (i / 4) * 22, 36, 18, rgb, PRESET_NAMES[i], () -> {
                look = look.withTint(rgb);
                syncSliders();
                refreshSwatches();
                pushLook();
            });
            swatches.add(this.addDrawableChild(sw));
        }
        String[] channel = {"Red", "Green", "Blue"};
        int[] shift = {16, 8, 0};
        for (int c = 0; c < 3; c++) {
            final int sh = shift[c];
            sliders[c] = this.addDrawableChild(new ColorSlider(right, 118 + c * 22, 155, channel[c],
                    (look.tint() >> sh) & 0xFF,
                    v -> {
                        int tint = (look.tint() & ~(0xFF << sh)) | (v << sh);
                        look = look.withTint(tint);
                        CatClientState.PREVIEW = look;
                        refreshSwatches();
                    },
                    this::pushLook));
        }
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset color, ears, tail, size"), b -> {
            look = CatLook.DEFAULT;
            this.clearChildren();
            this.init();
            pushLook();
        }).dimensions(right, 186, 155, 20).build());
        refreshSwatches();

        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> this.close())
                .dimensions(cx - 50, this.height - 28, 100, 20).build());
    }

    private void pushLook() {
        CatClientState.PREVIEW = look;
        ClientPlayNetworking.send(new ActionPayload("look", look.encode(), ""));
    }

    private void syncSliders() {
        for (int c = 0; c < 3; c++) {
            if (sliders[c] != null) sliders[c].setChannel((look.tint() >> (16 - 8 * c)) & 0xFF);
        }
    }

    private void refreshSwatches() {
        for (int i = 0; i < swatches.size(); i++) {
            swatches.get(i).selected = PRESET_RGB[i] == look.tint();
        }
    }

    /** [<] [Title: value] [>]  -- the middle button also steps forward. */
    private void addCycle(int x, int y, String title, int count, IntSupplier get, IntConsumer set, IntFunction<String> name) {
        ButtonWidget middle = ButtonWidget.builder(Text.literal(title + ": " + name.apply(get.getAsInt())), b -> {
            set.accept((get.getAsInt() + 1) % count);
            b.setMessage(Text.literal(title + ": " + name.apply(get.getAsInt())));
        }).dimensions(x + 22, y, 111, 20).build();
        ButtonWidget prev = ButtonWidget.builder(Text.literal("<"), b -> {
            set.accept((get.getAsInt() + count - 1) % count);
            middle.setMessage(Text.literal(title + ": " + name.apply(get.getAsInt())));
        }).dimensions(x, y, 20, 20).build();
        ButtonWidget next = ButtonWidget.builder(Text.literal(">"), b -> {
            set.accept((get.getAsInt() + 1) % count);
            middle.setMessage(Text.literal(title + ": " + name.apply(get.getAsInt())));
        }).dimensions(x + 135, y, 20, 20).build();
        this.addDrawableChild(prev);
        this.addDrawableChild(middle);
        this.addDrawableChild(next);
    }

    @Override
    public void removed() {
        CatClientState.PREVIEW = null;
        super.removed();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int cx = this.width / 2;
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, 10, 0xFFAA00);

        if (!isCat()) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal("You are not a cat yet. Close this and press J to become one."),
                    cx, this.height / 2 - 20, 0xFFAAAA);
            return;
        }
        context.drawTextWithShadow(this.textRenderer, Text.literal("Coat color"), cx + 5, 26, 0xAAAAAA);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Custom color"), cx + 5, 106, 0xAAAAAA);

        CatEntity preview = CatClientState.catFor(this.client.player);
        if (preview != null) {
            InventoryScreen.drawEntity(context, cx - 160, 22, cx - 5, 104,
                    60, 0.0625f, (float) mouseX, (float) mouseY, preview);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ---- widgets ----
    /** A clickable block of color. */
    private static final class Swatch extends ClickableWidget {
        private final int rgb;
        private final Runnable action;
        boolean selected = false;

        Swatch(int x, int y, int w, int h, int rgb, String name, Runnable action) {
            super(x, y, w, h, Text.literal(name));
            this.rgb = rgb;
            this.action = action;
            this.setTooltip(Tooltip.of(Text.literal(name)));
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            int x1 = this.getX();
            int y1 = this.getY();
            int x2 = x1 + this.getWidth();
            int y2 = y1 + this.getHeight();
            int border = selected ? 0xFFFFFFFF : (this.isHovered() ? 0xFFAAAAAA : 0xFF000000);
            context.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, border);
            context.fill(x1, y1, x2, y2, 0xFF000000 | rgb);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            action.run();
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            this.appendDefaultNarrations(builder);
        }
    }

    /** One 0-255 color channel. Updates the preview while dragging and saves when released. */
    private static final class ColorSlider extends SliderWidget {
        private final String name;
        private final IntConsumer onChange;
        private final Runnable onCommit;

        ColorSlider(int x, int y, int w, String name, int initial, IntConsumer onChange, Runnable onCommit) {
            super(x, y, w, 20, Text.literal(name + ": " + initial), initial / 255.0);
            this.name = name;
            this.onChange = onChange;
            this.onCommit = onCommit;
        }

        void setChannel(int v) {
            this.value = v / 255.0;
            this.updateMessage();
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Text.literal(name + ": " + (int) Math.round(this.value * 255.0)));
        }

        @Override
        protected void applyValue() {
            onChange.accept((int) Math.round(this.value * 255.0));
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            super.onRelease(mouseX, mouseY);
            onCommit.run();
        }
    }
}
