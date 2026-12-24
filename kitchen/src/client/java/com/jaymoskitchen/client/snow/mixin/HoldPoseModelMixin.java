package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.anim.HoldPose;
import com.jaymoskitchen.client.snow.render.SnowRenderData;

@Mixin(value={PlayerModel.class}, priority=3000)
public abstract class HoldPoseModelMixin {
    @Inject(method={"setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V"}, at={@At(value="TAIL")})
    private void snow$holdPoseArms(AvatarRenderState state, CallbackInfo ci) {
        HoldPose.Pose hold = SnowRenderData.HOLD_POSE.get((EntityRenderState)state);
        if (hold == null) {
            return;
        }
        HumanoidModel model = (HumanoidModel)(Object)this;
        HoldPose.apply(model.rightArm, hold.right(), hold.weight(), true);
        HoldPose.apply(model.leftArm, hold.left(), hold.weight(), false);
    }
}

