package com.jaymoskitchen.pw.client.fishing.mixin;

import com.jaymoskitchen.pw.client.fishing.HookBaitState;
import com.jaymoskitchen.pw.client.fishing.RodTip;
import com.jaymoskitchen.pw.fishing.FishTackle;
import com.jaymoskitchen.pw.fishing.HookBait;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.FishingHookRenderer;
import net.minecraft.client.renderer.entity.state.FishingHookRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.21.61, Andy: "you should have to manually and visually bait the hook") The bait on a hook ({@link HookBait}) hangs
 * just under the bobber, small, turned to the camera like a dropped item. The line starts at the rod's real tip
 * ({@link RodTip}).
 */
@Mixin(FishingHookRenderer.class)
public abstract class FishingHookRendererMixin {
    /** How big the bait is drawn, and how far under the bobber. */
    private static final float BAIT_SCALE = 0.35F, BAIT_DROP = 0.3F;
    /** How big the float's bead is drawn, and how far over the bobber. */
    private static final float BEAD_SCALE = 0.3F, BEAD_RISE = 0.25F;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/projectile/FishingHook;Lnet/minecraft/client/renderer/entity/state/FishingHookRenderState;F)V",
            at = @At("TAIL"))
    private void jaymoskitchen$fish_extractBait(FishingHook hook, FishingHookRenderState state, float partialTicks, CallbackInfo ci) {
        // the line starts at the rod's real tip, not vanilla's fixed guess beside the eyes
        Vec3 tip = hook.getPlayerOwner() == null ? null : RodTip.tip(hook.getPlayerOwner(), partialTicks);
        if (tip != null) {
            state.lineOriginOffset = tip.subtract(hook.getPosition(partialTicks).add(0.0D, 0.25D, 0.0D));
        }
        // (F6) the line hangs like rope: sags when slack, lies over what it crosses, straight when a fish pulls
        ((HookBaitState) state).jaymoskitchen$fish_setLine(state.lineOriginOffset == null ? null
                : com.jaymoskitchen.pw.client.fishing.HangingLine.points(hook, state.lineOriginOffset, partialTicks));
        ItemStackRenderState bead = ((HookBaitState) state).jaymoskitchen$fish_bead();
        Item beadItem = hook.getPlayerOwner() == null ? null
                : FishTackle.bead(FishTackle.fit(HookBait.rod(hook.getPlayerOwner())));
        if (beadItem == null) {
            bead.clear();
        } else {
            Minecraft.getInstance().getItemModelResolver().updateForNonLiving(bead, new ItemStack(beadItem), ItemDisplayContext.GROUND, hook);
        }
        ItemStackRenderState bait = ((HookBaitState) state).jaymoskitchen$fish_bait();
        Player owner = hook.getPlayerOwner();
        Item item = owner == null ? null : HookBait.bait(owner);
        if (item == null) {
            bait.clear();
            return;
        }
        Minecraft.getInstance().getItemModelResolver().updateForNonLiving(bait, new ItemStack(item), ItemDisplayContext.GROUND, hook);
    }

    /** (F6) The line drawn through the hanging line's points instead of vanilla's fixed curve. */
    @org.spongepowered.asm.mixin.injection.Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/FishingHookRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitCustomGeometry(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;Lnet/minecraft/client/renderer/SubmitNodeCollector$CustomGeometryRenderer;)V",
                    ordinal = 1))
    private void jaymoskitchen$fish_hangingLine(SubmitNodeCollector collector, PoseStack poseStack, net.minecraft.client.renderer.rendertype.RenderType type,
            SubmitNodeCollector.CustomGeometryRenderer vanilla, FishingHookRenderState state, PoseStack sameStack, SubmitNodeCollector sameCollector,
            CameraRenderState camera) {
        float[] line = ((HookBaitState) state).jaymoskitchen$fish_line();
        if (!com.jaymoskitchen.pw.client.fishing.HangingLine.drawn(line)) {
            collector.submitCustomGeometry(poseStack, type, vanilla);
            return;
        }
        float width = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
        collector.submitCustomGeometry(poseStack, type, (pose, consumer) -> {
            for (int i = 0; i < com.jaymoskitchen.pw.client.fishing.HangingLine.SEGMENTS; i++) {
                jaymoskitchen$fish_vertex(consumer, pose, line, i, i + 1, width);
                jaymoskitchen$fish_vertex(consumer, pose, line, i + 1, i, width);
            }
        });
    }

    /** One end of a piece of line, at point {@code a}, its normal toward point {@code b} (as vanilla's stringVertex). */
    private static void jaymoskitchen$fish_vertex(com.mojang.blaze3d.vertex.VertexConsumer consumer, PoseStack.Pose pose, float[] line, int a, int b,
            float width) {
        float x = line[a * 3], y = line[a * 3 + 1], z = line[a * 3 + 2];
        float nx = line[b * 3] - x, ny = line[b * 3 + 1] - y, nz = line[b * 3 + 2] - z;
        float n = net.minecraft.util.Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (n < 1.0E-5F) {
            nx = 0.0F;
            ny = 1.0F;
            nz = 0.0F;
            n = 1.0F;
        }
        consumer.addVertex(pose, x, y, z).setColor(0xFF000000).setNormal(pose, nx / n, ny / n, nz / n).setLineWidth(width);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/FishingHookRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"))
    private void jaymoskitchen$fish_submitBait(FishingHookRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera,
            CallbackInfo ci) {
        ItemStackRenderState bead = ((HookBaitState) state).jaymoskitchen$fish_bead();
        if (!bead.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.0F, BEAD_RISE, 0.0F);
            poseStack.scale(BEAD_SCALE, BEAD_SCALE, BEAD_SCALE);
            poseStack.rotate(camera.orientation);
            bead.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            poseStack.popPose();
        }
        ItemStackRenderState bait = ((HookBaitState) state).jaymoskitchen$fish_bait();
        if (bait.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.0F, -BAIT_DROP, 0.0F);
        poseStack.scale(BAIT_SCALE, BAIT_SCALE, BAIT_SCALE);
        poseStack.rotate(camera.orientation);
        bait.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }
}
