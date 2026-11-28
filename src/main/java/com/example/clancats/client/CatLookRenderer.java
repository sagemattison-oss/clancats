package com.example.clancats.client;

import com.example.clancats.data.CatLook;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.CatEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.CatEntityModel;
import net.minecraft.client.render.entity.model.OcelotEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.passive.CatEntity;

/**
 * The vanilla cat renderer plus the cat creator's options, using only the vanilla cat texture and model:
 * <ul>
 *   <li>color: every vertex is multiplied by a tint (see {@link TintedConsumer});</li>
 *   <li>ears and tails: extra cuboids are added to the vanilla model (children of the head and tail parts,
 *       so they follow every animation) and shown or hidden per cat. The vanilla parts are never edited.</li>
 * </ul>
 * Cats with no entry in {@link CatClientState} (vanilla and wild cats) render exactly like vanilla.
 * If the vanilla model doesn't have the parts we expect, the extras are skipped and only the tint works.
 */
public class CatLookRenderer extends CatEntityRenderer {
    // The extra cuboids borrow plain fur pixels from the side of the body on the cat texture.
    private static final int FUR_U = 20;
    private static final int FUR_V = 6;

    private boolean custom = false;
    private ModelPart[][] earParts = new ModelPart[0][];
    private ModelPart tail1;
    private ModelPart tail2;
    private ModelPart stub;
    private ModelPart fluff1;
    private ModelPart fluff2;
    private ModelPart longExt;

    public CatLookRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        try {
            ModelData data = OcelotEntityModel.getModelData(Dilation.NONE);
            ModelPartData root = data.getRoot();
            ModelPartData head = root.getChild("head");
            ModelPartData t1 = root.getChild("tail1");
            ModelPartData t2 = root.getChild("tail2");
            if (head == null || t1 == null || t2 == null) return;

            addEars(head);
            addTails(t1, t2);
            ModelPart baked = TexturedModelData.of(data, 64, 32).createModel();

            ModelPart bakedHead = baked.getChild("head");
            earParts = new ModelPart[][] {
                    {},
                    {bakedHead.getChild("ear_tall_l"), bakedHead.getChild("ear_tall_r")},
                    {bakedHead.getChild("ear_wide_l"), bakedHead.getChild("ear_wide_r")},
                    {bakedHead.getChild("ear_tuft_l"), bakedHead.getChild("ear_tuft_r")}
            };
            tail1 = baked.getChild("tail1");
            tail2 = baked.getChild("tail2");
            stub = tail1.getChild("tail_stub");
            fluff1 = tail1.getChild("tail_fluff");
            fluff2 = tail2.getChild("tail_fluff");
            longExt = tail2.getChild("tail_long");

            this.model = new CatEntityModel<>(baked);
            custom = true;
            applyShapes(null);
        } catch (RuntimeException e) {
            custom = false;
        }
    }

    // ---- model additions (pixel units, head/tail-local, same as the vanilla model) ----
    private static void addEars(ModelPartData head) {
        // Vanilla ears are 1x1x2 stubs on top of the head at x -2..-1 and 1..2.
        float[] xs = {-2.0f, 1.0f};
        String[] sides = {"l", "r"};
        for (int i = 0; i < 2; i++) {
            float x = xs[i];
            head.addChild("ear_tall_" + sides[i], ModelPartBuilder.create().uv(FUR_U, FUR_V)
                    .cuboid(x, -5.5f, 0.0f, 1.0f, 2.5f, 2.0f), ModelTransform.NONE);
            head.addChild("ear_wide_" + sides[i], ModelPartBuilder.create().uv(FUR_U, FUR_V)
                    .cuboid(x - 0.5f, -4.0f, -0.5f, 2.0f, 1.5f, 3.0f), ModelTransform.NONE);
            head.addChild("ear_tuft_" + sides[i], ModelPartBuilder.create().uv(FUR_U, FUR_V)
                    .cuboid(x, -5.5f, 0.0f, 1.0f, 2.5f, 2.0f)
                    .uv(FUR_U, FUR_V)
                    .cuboid(x + 0.25f, -7.5f, 0.5f, 0.5f, 2.0f, 1.0f), ModelTransform.NONE);
        }
    }

    private static void addTails(ModelPartData t1, ModelPartData t2) {
        // Vanilla tail pieces are 1x8x1 and hang from their pivots along +y.
        t1.addChild("tail_stub", ModelPartBuilder.create().uv(FUR_U, FUR_V)
                .cuboid(-0.5f, 0.0f, 0.0f, 1.0f, 3.0f, 1.0f), ModelTransform.NONE);
        t1.addChild("tail_fluff", ModelPartBuilder.create().uv(FUR_U, FUR_V)
                .cuboid(-1.5f, 0.0f, -1.0f, 3.0f, 8.0f, 3.0f), ModelTransform.NONE);
        t2.addChild("tail_fluff", ModelPartBuilder.create().uv(FUR_U, FUR_V)
                .cuboid(-1.5f, 0.0f, -1.0f, 3.0f, 8.0f, 3.0f), ModelTransform.NONE);
        t2.addChild("tail_long", ModelPartBuilder.create().uv(FUR_U, FUR_V)
                .cuboid(-0.5f, 8.0f, 0.0f, 1.0f, 5.0f, 1.0f), ModelTransform.NONE);
    }

    /** Shows the right extra parts for this look (null = vanilla). */
    private void applyShapes(CatLook look) {
        if (!custom) return;
        int ears = look == null ? 0 : look.ears();
        int tail = look == null ? 0 : look.tail();
        for (int i = 1; i < earParts.length; i++) {
            for (ModelPart part : earParts[i]) part.visible = (i == ears);
        }
        boolean bob = tail == 1;
        tail1.hidden = bob;   // hidden = skip this part's own cuboids but still draw its children
        tail2.hidden = bob;
        stub.visible = bob;
        fluff1.visible = tail == 2;
        fluff2.visible = tail == 2;
        longExt.visible = tail == 3;
    }

    // ---- rendering ----
    @Override
    public void render(CatEntity cat, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        CatLook look = CatClientState.lookFor(cat);
        applyShapes(look);
        VertexConsumerProvider provider = vertexConsumers;
        if (look != null && look.tint() != 0xFFFFFF) provider = tinted(vertexConsumers, look.tint());
        super.render(cat, yaw, tickDelta, matrices, provider, light);
    }

    /** Tints the entity model's layers only, so name tags and other text keep their colors. */
    private static VertexConsumerProvider tinted(VertexConsumerProvider base, int rgb) {
        return layer -> {
            VertexConsumer consumer = base.getBuffer(layer);
            if (layer.getVertexFormat() == VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL) {
                return new TintedConsumer(consumer, rgb);
            }
            return consumer;
        };
    }
}
