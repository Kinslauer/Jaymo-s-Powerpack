package com.jaymoskitchen.client.snow.frost;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import com.jaymoskitchen.client.snow.frost.FrostSkin;
import com.jaymoskitchen.client.snow.render.SnowRenderData;

public class MobFrostFeature<S extends LivingEntityRenderState, M extends EntityModel<? super S>>
extends RenderLayer<S, M> {
    private static final float MIN_COLD = 0.03f;
    private static final float ICE_INFLATE = 1.05f;
    private static final float SNOW_INFLATE = 1.1f;

    public MobFrostFeature(RenderLayerParent<S, M> context) {
        super(context);
    }

    public void submit(PoseStack matrices, SubmitNodeCollector queue, int light, S state, float limbAngle, float limbDistance) {
        if (state instanceof AvatarRenderState || ((LivingEntityRenderState)state).isInvisible) {
            return;
        }
        ColdLook cold = SnowRenderData.MOB_COLD.get(state);
        if (cold == null) {
            return;
        }
        if (cold.ice() >= MIN_COLD) {
            this.layer(matrices, queue, light, state, RenderTypes.entityTranslucent(FrostSkin.mobIceFor(cold.ice())), -1, ICE_INFLATE);
        }
        if (cold.snow() >= MIN_COLD) {
            this.layer(matrices, queue, light, state, RenderTypes.entityTranslucent(FrostSkin.mobSnowFor(cold.snow())), -1, SNOW_INFLATE);
        }
    }

    private void layer(PoseStack matrices, SubmitNodeCollector queue, int light, S state, RenderType layer, int color, float inflate) {
        matrices.pushPose();
        float midY = 1.5f - ((LivingEntityRenderState)state).boundingBoxHeight / (2.0f * Math.max(0.01f, ((LivingEntityRenderState)state).scale));
        matrices.translate(0.0f, midY, 0.0f);
        matrices.scale(inflate, inflate, inflate);
        matrices.translate(0.0f, -midY, 0.0f);
        queue.submitModel((Model)this.getParentModel(), state, matrices, layer, light, OverlayTexture.NO_OVERLAY, color, null, 0);
        matrices.popPose();
    }
}

