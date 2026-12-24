package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.render.SnowRenderData;

@Mixin(value={PlayerModel.class})
public abstract class PlayerEntityModelMixin {
    @Inject(method={"setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V"}, at={@At(value="TAIL")})
    private void snow$angelLimbs(AvatarRenderState state, CallbackInfo ci) {
        float[] angel = SnowRenderData.ANGEL.get((EntityRenderState)state);
        HumanoidModel model = (HumanoidModel)(Object)this;
        boolean bl = model.head.visible = angel == null || angel[3] == 0.0f;
        if (angel == null) {
            return;
        }
        float lie = angel[2];
        float arm = angel[0] * ((float)Math.PI / 180);
        float leg = angel[1] * ((float)Math.PI / 180);
        PlayerEntityModelMixin.pose(model.rightArm, lie, arm + 0.08f);
        PlayerEntityModelMixin.pose(model.leftArm, lie, -arm - 0.08f);
        PlayerEntityModelMixin.pose(model.rightLeg, lie, leg + 0.03f);
        PlayerEntityModelMixin.pose(model.leftLeg, lie, -leg - 0.03f);
    }

    private static void pose(ModelPart part, float lie, float roll) {
        part.xRot *= 1.0f - lie;
        part.yRot *= 1.0f - lie;
        part.zRot = part.zRot * (1.0f - lie) + roll * lie;
    }
}

