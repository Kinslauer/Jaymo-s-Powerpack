package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.SnowAngelClient;
import com.jaymoskitchen.client.snow.anim.HoldPose;
import com.jaymoskitchen.client.snow.anim.SnowAnimations;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.client.snow.render.SnowRenderData;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;

@Mixin(value={AvatarRenderer.class})
public class PlayerEntityRendererMixin {
    @Inject(method={"extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V"}, at={@At(value="TAIL")})
    private void snow$storeOverheadSnowball(Avatar player, AvatarRenderState state, float tickProgress, CallbackInfo ci) {
        SnowAngelClient.Pose angel;
        Player pl;
        boolean cradling;
        ItemStack main = player.getMainHandItem();
        SnowRenderData.OVERHEAD_SIZE.set((EntityRenderState)state, SnowballChunkItem.isTwoHanded(main) && !SnowAnimations.isThrowingBig(player) ? Float.valueOf(SnowballChunkItem.getSize(main)) : null);
        SnowRenderData.OVERHEAD_LIFT.set((EntityRenderState)state, Float.valueOf(SnowAnimations.liftProgress(player, tickProgress)));
        HoldPose.Pose hold = HoldPose.compute(player, tickProgress, state.walkAnimationPos, state.walkAnimationSpeed);
        SnowRenderData.HOLD_POSE.set((EntityRenderState)state, hold);
        boolean bl = cradling = hold != null && !hold.overhead();
        if (cradling) {
            state.getMainHandItemState().clear();
        }
        Float throwBall = SnowAnimations.throwingHandBall(player);
        SnowRenderData.THROW_BALL.set((EntityRenderState)state, throwBall);
        if (throwBall != null) {
            state.getMainHandItemState().clear();
        }
        SnowRenderData.OVERHEAD_PACKED.set((EntityRenderState)state, (cradling || throwBall != null || SnowballChunkItem.isTwoHanded(main)) && SnowballChunkItem.isPacked(main));
        FrostClient.Shown shown = FrostClient.shown(player.getId());
        SnowRenderData.FROST.set((EntityRenderState)state, shown);
        float ladder = shown == null ? 0.0f : Math.min(1.0f, shown.body() / 6.0f);
        SnowRenderData.COLD.set((EntityRenderState)state, Float.valueOf(Math.max(ladder, player.getPercentFrozen())));
        int handBalls = SnowAnimations.handBalls(player);
        SnowRenderData.HAND_BALLS.set((EntityRenderState)state, handBalls);
        if (handBalls != 0 && main.is(ModItems.SNOWBALL_CHUNK)) {
            state.getMainHandItemState().clear();
        }
        angel = player instanceof Player ? SnowAngelClient.pose(player.getId()) : null;
        if (angel == null) {
            SnowRenderData.ANGEL.set((EntityRenderState)state, null);
        } else {
            pl = (Player)player;
            float lie = SnowAngelClient.lie(angel, tickProgress);
            float[] limbs = SnowAngelClient.limbs(angel, tickProgress);
            SnowRenderData.ANGEL.set((EntityRenderState)state, new float[]{limbs[0], limbs[1], lie, SnowAngelClient.isFirstPersonSelf(pl) ? 1.0f : 0.0f, SnowAngelClient.snow(angel, tickProgress)});
            float[] head = SnowAngelClient.head(pl, angel, tickProgress);
            state.xRot = Mth.lerp((float)lie, (float)state.xRot, (float)head[0]);
            state.yRot = Mth.lerp((float)lie, (float)state.yRot, (float)head[1]);
            state.walkAnimationSpeed *= 1.0f - lie;
        }
    }
}

