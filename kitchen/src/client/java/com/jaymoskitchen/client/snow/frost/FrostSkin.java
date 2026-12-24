package com.jaymoskitchen.client.snow.frost;

import com.jaymoskitchen.snow.Snow;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import com.jaymoskitchen.snow.Compat;

public final class FrostSkin {
    public static final int STAGES = 8;
    private static final Identifier[] ICE = new Identifier[8];
    private static final Identifier[] SNOW = new Identifier[8];
    private static final Identifier[] MOB_ICE = new Identifier[8];
    private static final Identifier[] MOB_SNOW = new Identifier[8];
    private static final float MIN_COLD = 0.03f;
    private static final float ICE_INFLATE = 1.07f;
    private static final float SNOW_INFLATE = 1.13f;
    private static final float ON_SKIN_INFLATE = 1.02f;

    private static int stage(float cold) {
        return Compat.clamp((int)(cold * 8.0f), 0, 7);
    }

    public static Identifier iceFor(float cold) {
        return ICE[FrostSkin.stage(cold)];
    }

    public static Identifier snowFor(float cold) {
        return SNOW[FrostSkin.stage(cold)];
    }

    public static Identifier mobIceFor(float cold) {
        return MOB_ICE[FrostSkin.stage(cold)];
    }

    public static Identifier mobSnowFor(float cold) {
        return MOB_SNOW[FrostSkin.stage(cold)];
    }

    private FrostSkin() {
    }

    public static void render(PoseStack matrices, SubmitNodeCollector queue, int light, PlayerModel model, ColdLook cold, boolean firstPerson) {
        ModelPart root = model.root();
        if (cold.ice() >= MIN_COLD) {
            FrostSkin.layer(matrices, queue, light, model, root, RenderTypes.entityTranslucent(FrostSkin.iceFor(cold.ice())), -1, ICE_INFLATE, firstPerson);
        }
        if (cold.snow() >= MIN_COLD) {
            FrostSkin.layer(matrices, queue, light, model, root, RenderTypes.entityTranslucent(FrostSkin.snowFor(cold.snow())), -1, SNOW_INFLATE, firstPerson);
        }
    }

    public static void renderSnow(PoseStack matrices, SubmitNodeCollector queue, int light, PlayerModel model, float amount, boolean firstPerson) {
        if (amount < 0.03f) {
            return;
        }
        FrostSkin.layer(matrices, queue, light, model, model.root(), RenderTypes.entityTranslucent((Identifier)FrostSkin.snowFor(amount)), -1, 1.02f, firstPerson);
    }

    private static void layer(PoseStack matrices, SubmitNodeCollector queue, int light, PlayerModel model, ModelPart root, RenderType layer, int color, float inflate, boolean firstPerson) {
        FrostSkin.part(matrices, queue, light, root, model.leftArm, model.leftSleeve, layer, color, 1.0f, 4.0f, inflate);
        FrostSkin.part(matrices, queue, light, root, model.rightArm, model.rightSleeve, layer, color, -1.0f, 4.0f, inflate);
        if (firstPerson) {
            return;
        }
        FrostSkin.part(matrices, queue, light, root, model.head, model.hat, layer, color, 0.0f, -4.0f, inflate);
        FrostSkin.part(matrices, queue, light, root, model.body, model.jacket, layer, color, 0.0f, 6.0f, inflate);
        FrostSkin.part(matrices, queue, light, root, model.leftLeg, model.leftPants, layer, color, 0.0f, 6.0f, inflate);
        FrostSkin.part(matrices, queue, light, root, model.rightLeg, model.rightPants, layer, color, 0.0f, 6.0f, inflate);
    }

    private static void part(PoseStack matrices, SubmitNodeCollector queue, int light, ModelPart root, ModelPart parent, ModelPart outer, RenderType layer, int color, float centerX, float centerY, float inflate) {
        if (!parent.visible || !outer.visible) {
            return;
        }
        matrices.pushPose();
        root.translateAndRotate(matrices);
        parent.translateAndRotate(matrices);
        matrices.translate(centerX / 16.0f, centerY / 16.0f, 0.0f);
        matrices.scale(inflate, inflate, inflate);
        matrices.translate(-centerX / 16.0f, -centerY / 16.0f, 0.0f);
        queue.submitModelPart(outer, matrices, layer, light, OverlayTexture.NO_OVERLAY, null, color);
        matrices.popPose();
    }

    static {
        for (int i = 0; i < 8; ++i) {
            FrostSkin.ICE[i] = Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)("textures/entity/ice_skin_" + i + ".png"));
            FrostSkin.SNOW[i] = Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)("textures/entity/snow_skin_" + i + ".png"));
            FrostSkin.MOB_ICE[i] = Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)("textures/entity/mob_ice_skin_" + i + ".png"));
            FrostSkin.MOB_SNOW[i] = Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)("textures/entity/mob_snow_skin_" + i + ".png"));
        }
    }
}

