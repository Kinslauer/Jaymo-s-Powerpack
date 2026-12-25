package com.jaymoskitchen.client.snow.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.anim.SnowAnimations;
import com.jaymoskitchen.client.snow.render.SnowballStyle;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;

@Mixin(value={FirstPersonHandsAndItemsRenderer.class})
public class HeldItemRendererMixin {
    @Unique
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();

    @Inject(method={"submitArmWithItem"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$renderSnowball(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands, float tickProgress, float pitch, InteractionHand hand, float swingProgress, ItemStack item, float equipProgress, PoseStack matrices, SubmitNodeCollector queue, int light, CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (!item.is(ModItems.SNOWBALL_CHUNK)) {
            return;
        }
        if (hand == InteractionHand.MAIN_HAND && (SnowAnimations.holdsInBothArms((Avatar)player) && SnowAnimations.isPlaying((Avatar)player) || SnowAnimations.isThrowingSmall((Avatar)player) && SnowAnimations.isThrowLayerPlaying((Avatar)player))) {
            ci.cancel();
            return;
        }
        boolean charging = player.isUsingItem() && player.getUsedItemHand() == hand;
        float charge = 0.0f;
        float useTicks = 0.0f;
        if (charging) {
            useTicks = (float)item.getUseDuration((LivingEntity)player) - ((float)player.getUseItemRemainingTicks() - tickProgress + 1.0f);
            charge = Compat.clamp(useTicks / (float)SnowballChunkItem.fullChargeTicks(SnowballChunkItem.getSize(item)), 0.0f, 1.0f);
        }
        float e = 1.0f - (1.0f - charge) * (1.0f - charge);
        if (SnowballChunkItem.isTwoHanded(item)) {
            if (hand != InteractionHand.MAIN_HAND) {
                return;
            }
            if (SnowAnimations.isPlaying((Avatar)player)) {
                ci.cancel();
                return;
            }
            float s = SnowballChunkItem.getSize(item);
            matrices.pushPose();
            float y = 0.55f + s / 2.0f + 0.2f * e - equipProgress * (s + 0.8f);
            float z = -(0.6f + s / 2.0f) + 0.45f * e;
            matrices.translate(0.0f, y, z);
            if (charge >= 1.0f) {
                float shake = 0.01f * Math.max(1.0f, s * 0.5f);
                matrices.translate(Mth.sin((double)(useTicks * 2.1f)) * shake, Mth.cos((double)(useTicks * 2.7f)) * shake, 0.0f);
            }
            SnowballStyle.renderCentered(matrices, queue, light, 0, s, SnowballChunkItem.isPacked(item));
            matrices.popPose();
            ci.cancel();
            return;
        }
        if (!charging) {
            return;
        }
        if (hand == InteractionHand.MAIN_HAND && SnowAnimations.isPlaying((Avatar)player)) {
            ci.cancel();
            return;
        }
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1.0f : -1.0f;
        matrices.pushPose();
        matrices.translate(side * 0.56f, -0.52f + equipProgress * -0.6f, -0.72f);
        matrices.translate(side * 0.18f * e, 0.06f * e, 0.28f * e);
        matrices.rotate((Quaternionfc)Axis.XP.rotationDegrees(25.0f * e));
        matrices.rotate((Quaternionfc)Axis.ZP.rotationDegrees(side * -12.0f * e));
        if (charge >= 1.0f) {
            float shake = 0.006f;
            matrices.translate(Mth.sin((double)(useTicks * 2.1f)) * shake, Mth.cos((double)(useTicks * 2.7f)) * shake, 0.0f);
        }
        (hand == InteractionHand.MAIN_HAND ? hands.mainHandRenderState : hands.offHandRenderState).submit(matrices, queue, light, OverlayTexture.NO_OVERLAY, 0);
        matrices.popPose();
        ci.cancel();
    }
}

