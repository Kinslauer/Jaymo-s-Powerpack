package com.jaymoskitchen.client.snow.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.frost.EngulfClient;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.client.snow.render.SnowRenderData;
import com.jaymoskitchen.snow.entity.SnowmanEntity;

@Mixin(value={LivingEntityRenderer.class})
public class LivingEntityRendererMixin {
    private static final float SHIVER_FROM = 0.25f;

    @Inject(method={"extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V"}, at={@At(value="TAIL")})
    private void snow$storeMobFrost(LivingEntity entity, LivingEntityRenderState state, float tickProgress, CallbackInfo ci) {
        Entity entity2;
        Quaternionf tilt;
        float cold;
        FrostClient.Shown shown = entity instanceof Avatar ? null : FrostClient.shown(entity.getId());
        SnowRenderData.MOB_FROST.set((EntityRenderState)state, shown);
        float ladder = shown == null ? 0.0f : Math.min(1.0f, shown.body() / 6.0f);
        SnowRenderData.MOB_COLD.set((EntityRenderState)state, entity instanceof Avatar ? null : Float.valueOf(Math.max(ladder, entity.getPercentFrozen())));
        cold = entity instanceof Avatar ? Math.max(FrostClient.shown(entity.getId()) == null ? 0.0f : Math.min(1.0f, FrostClient.shown(entity.getId()).body() / 6.0f), entity.getPercentFrozen()) : Math.max(ladder, entity.getPercentFrozen());
        if (cold >= 0.25f) {
            state.isFullyFrozen = true;
        }
        if ((tilt = EngulfClient.orientation(entity.level(), entity.getId(), tickProgress)) == null && (entity2 = entity.getVehicle()) instanceof SnowmanEntity) {
            SnowmanEntity snowman = (SnowmanEntity)entity2;
            float yaw = Mth.rotLerp((float)tickProgress, (float)snowman.yBodyRotO, (float)snowman.yBodyRot) * ((float)Math.PI / 180);
            float sway = snowman.swayDegrees(tickProgress) * ((float)Math.PI / 180);
            if (Math.abs(sway) > 0.001f) {
                tilt = new Quaternionf().rotateY(-yaw).rotateZ(sway).rotateY(yaw);
            }
        }
        SnowRenderData.ENGULF_TILT.set((EntityRenderState)state, tilt);
    }

    @Inject(method={"submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"}, at={@At(value="HEAD")})
    private void snow$renderMobFrost(LivingEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState cameraState, CallbackInfo ci) {
        Quaternionf tilt = SnowRenderData.ENGULF_TILT.get((EntityRenderState)state);
        if (tilt != null) {
            matrices.pushPose();
            matrices.translate(0.0f, state.boundingBoxHeight / 2.0f, 0.0f);
            matrices.rotate((Quaternionfc)tilt);
            matrices.translate(0.0f, -state.boundingBoxHeight / 2.0f, 0.0f);
        }
    }

    @Inject(method={"submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"}, at={@At(value="RETURN")})
    private void snow$endEngulfTilt(LivingEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState cameraState, CallbackInfo ci) {
        if (SnowRenderData.ENGULF_TILT.get((EntityRenderState)state) != null) {
            matrices.popPose();
        }
    }
}

