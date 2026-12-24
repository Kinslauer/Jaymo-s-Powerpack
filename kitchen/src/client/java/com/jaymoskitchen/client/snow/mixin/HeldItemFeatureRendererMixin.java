package com.jaymoskitchen.client.snow.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymoskitchen.client.snow.anim.PalFirstPerson;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.anim.HoldPose;
import com.jaymoskitchen.client.snow.frost.ColdLook;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.client.snow.frost.FrostClumps;
import com.jaymoskitchen.client.snow.frost.FrostSkin;
import com.jaymoskitchen.client.snow.render.OverheadSnowball;
import com.jaymoskitchen.client.snow.render.SnowRenderData;
import com.jaymoskitchen.client.snow.render.SnowballStyle;

@Mixin(value={ItemInHandLayer.class})
public class HeldItemFeatureRendererMixin {
    @Inject(method={"submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;FF)V"}, at={@At(value="HEAD")})
    private void snow$renderOverheadSnowball(PoseStack matrices, SubmitNodeCollector queue, int light, ArmedEntityRenderState state, float limbAngle, float limbDistance, CallbackInfo ci) {
        Float size;
        HoldPose.Pose hold;
        EntityModel entityModel;
        Float throwBall;
        Integer hands;
        EntityModel pal;
        FrostClient.Shown frost;
        EntityModel pal2;
        float[] angel;
        EntityModel pal3;
        EntityModel entityModel2;
        if (!(state instanceof AvatarRenderState)) {
            return;
        }
        AvatarRenderState player = (AvatarRenderState)state;
        ColdLook cold = SnowRenderData.COLD.get((EntityRenderState)player);
        if (cold != null && cold.most() > 0.0f && (entityModel2 = ((RenderLayer)(Object)this).getParentModel()) instanceof PlayerModel) {
            PlayerModel playerModel = (PlayerModel)entityModel2;
            boolean firstPerson = PalFirstPerson.pass(player);
            FrostSkin.render(matrices, queue, light, playerModel, cold, firstPerson);
        }
        if ((angel = SnowRenderData.ANGEL.get((EntityRenderState)player)) != null && angel[4] > 0.0f && (cold == null || cold.snow() < angel[4]) && (pal3 = ((RenderLayer)(Object)this).getParentModel()) instanceof PlayerModel) {
            PlayerModel playerModel = (PlayerModel)pal3;
            boolean firstPerson = PalFirstPerson.pass(player);
            FrostSkin.renderSnow(matrices, queue, light, playerModel, angel[4], firstPerson);
        }
        if ((frost = SnowRenderData.FROST.get((EntityRenderState)player)) != null && (pal2 = ((RenderLayer)(Object)this).getParentModel()) instanceof HumanoidModel) {
            HumanoidModel model = (HumanoidModel)pal2;
            boolean firstPerson = PalFirstPerson.pass(player);
            FrostClumps.render(matrices, queue, light, model, frost, firstPerson);
        }
        if ((hands = SnowRenderData.HAND_BALLS.get((EntityRenderState)player)) != null && hands != 0 && (pal = ((RenderLayer)(Object)this).getParentModel()) instanceof HumanoidModel) {
            HumanoidModel model = (HumanoidModel)pal;
            for (int side = 0; side < 2; ++side) {
                if ((hands & 1 << side) == 0) continue;
                matrices.pushPose();
                model.root().translateAndRotate(matrices);
                (side == 0 ? model.leftArm : model.rightArm).translateAndRotate(matrices);
                matrices.translate((side == 0 ? 1.0f : -1.0f) / 16.0f, 0.6875f, -0.0625f);
                matrices.scale(-1.0f, -1.0f, 1.0f);
                SnowballStyle.renderCentered(matrices, queue, light, 0, 0.3f);
                matrices.popPose();
            }
        }
        if ((throwBall = SnowRenderData.THROW_BALL.get((EntityRenderState)player)) != null && (entityModel = ((RenderLayer)(Object)this).getParentModel()) instanceof HumanoidModel) {
            HumanoidModel model = (HumanoidModel)entityModel;
            matrices.pushPose();
            model.root().translateAndRotate(matrices);
            model.leftArm.translateAndRotate(matrices);
            matrices.translate(0.0625f, 0.6875f, -0.0625f);
            matrices.scale(-1.0f, -1.0f, 1.0f);
            SnowballStyle.renderCentered(matrices, queue, light, player.outlineColor, throwBall.floatValue(), Boolean.TRUE.equals(SnowRenderData.OVERHEAD_PACKED.get((EntityRenderState)player)));
            matrices.popPose();
        }
        if ((hold = SnowRenderData.HOLD_POSE.get((EntityRenderState)player)) != null && !hold.overhead() && hold.ball() != null) {
            matrices.pushPose();
            matrices.translate(hold.ball().x / 16.0f, hold.ball().y / 16.0f, hold.ball().z / 16.0f);
            matrices.scale(-1.0f, -1.0f, 1.0f);
            SnowballStyle.renderCentered(matrices, queue, light, player.outlineColor, hold.size(), Boolean.TRUE.equals(SnowRenderData.OVERHEAD_PACKED.get((EntityRenderState)player)));
            matrices.popPose();
        }
        if ((size = SnowRenderData.OVERHEAD_SIZE.get((EntityRenderState)player)) == null) {
            return;
        }
        Float lift = SnowRenderData.OVERHEAD_LIFT.get((EntityRenderState)player);
        OverheadSnowball.render(matrices, queue, light, player.outlineColor, size.floatValue(), lift == null ? 1.0f : lift.floatValue(), player.isUsingItem, player.ticksUsingItem, Boolean.TRUE.equals(SnowRenderData.OVERHEAD_PACKED.get((EntityRenderState)player)), hold != null && hold.overhead() ? hold.ball() : null);
    }
}

