package com.jaymospowers.client.mixin.carryon;

import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.core.CarryOnCompat;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy: "when you pick blocks up you should be able to see the block that you picked up, from first and third person".
 * Carry On (LGPL-3.0, Tschipp; optional, shipped unchanged, nothing of it copied) draws nothing at all, in either view,
 * when First-person Model ({@code firstperson}) is loaded, which we ship. Its draw goes ahead here, except in your own
 * first-person hands while First-person Model is drawing your body (the body's layer already holds the block then, so
 * it isn't drawn twice).
 * <p>
 * It draws a block as its item, and throws partway on one that has none (the firepit), leaving its pose pushed, which
 * crashes the game. Those are drawn here as the block itself, and every block is drawn on a pose of its own, so nothing
 * that fails in there can unbalance the game's. Skipped when Carry On isn't there.
 */
@Pseudo
@Mixin(targets = "tschipp.carryon.client.render.CarriedObjectRender", remap = false)
abstract class CarryOnDrawMixin {
	@ModifyExpressionValue(method = "draw", at = @At(value = "INVOKE",
		target = "Ltschipp/carryon/platform/services/IPlatformHelper;isModLoaded(Ljava/lang/String;)Z"), require = 0)
	private static boolean jaymospowers$drawAnyway(boolean loaded, @Local(argsOnly = true) boolean firstPersonHands) {
		return loaded && firstPersonHands && FirstPersonCompat.bodyShown();
	}

	@ModifyVariable(method = "drawBlock", at = @At("HEAD"), argsOnly = true, require = 0)
	private static PoseStack jaymospowers$ownPose(PoseStack pose) {
		PoseStack own = new PoseStack();
		own.last().set(pose.last());
		return own;
	}

	@Inject(method = "drawBlock", at = @At(value = "INVOKE",
		target = "Ltschipp/carryon/client/render/CarryRenderHelper;getRenderItemStack(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStackTemplate;"),
		cancellable = true, require = 0)
	private static void jaymospowers$drawItemless(Player player, PoseStack pose, int light, SubmitNodeCollector collector, boolean firstPersonHands,
		float partialTicks, CallbackInfo ci, @Local(ordinal = 1) PoseStack placed) {
		BlockState state = CarryOnCompat.carriedBlock(player);
		if (state == null || state.getBlock().asItem() != Items.AIR) {
			return;
		}
		// its own pose (ownPose), so nothing needs popping on the way out
		ci.cancel();
		if (state.getRenderShape() != RenderShape.MODEL || !(player.level() instanceof ClientLevel level)) {
			return;
		}
		BlockPos at = BlockPos.containing(player.getEyePosition());
		MovingBlockRenderState moving = new MovingBlockRenderState();
		moving.blockState = state;
		moving.blockPos = at;
		moving.randomSeedPos = at;
		moving.biome = level.getBiome(at);
		moving.cardinalLighting = level.cardinalLighting();
		moving.lightEngine = level.getLightEngine();
		// an item is drawn about its middle, a block from its corner
		placed.translate(-0.5F, -0.5F, -0.5F);
		collector.submitMovingBlock(placed, moving, 0);
	}
}
