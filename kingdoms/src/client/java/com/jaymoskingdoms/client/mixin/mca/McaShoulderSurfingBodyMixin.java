package com.jaymoskingdoms.client.mixin.mca;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.conczin.mca.client.render.VillagerStateHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Suppress the base player pass after camera mods choose their render type, even while MCA data is arriving.
 * MCA draws the body in layers. Keep those layers and the separate equipment submissions.
 * <p>
 * Only for a body MCA draws: one it has villager data for now, or a player who just came into view (whose data may be on
 * its way). The server never answers for a player who hasn't made a villager look, so after {@link #WAIT_TICKS} the
 * plain body is drawn: without that, only their hair, sleeves and blood showed, with nobody under them.
 * <p>
 * A player-shaped figure that isn't in the world and that MCA knows nothing of (the Within editor's wooden stands, drawn
 * by Jaymo's Powers in its String, Stance and Executions boxes) keeps its own body, or nothing draws it at all.
 */
@Mixin(LivingEntityRenderer.class)
abstract class McaShoulderSurfingBodyMixin {
	/** How long a player who just came into view goes undrawn while MCA's answer may still come. */
	@Unique
	private static final int WAIT_TICKS = 20;

	@ModifyExpressionValue(
		method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private @Nullable RenderType jaymoskingdoms$noBodyUnderMca(@Nullable RenderType type, LivingEntityRenderState state) {
		return state.entityType == EntityTypes.PLAYER && jaymoskingdoms$mcaDraws(state) ? null : type;
	}

	private static boolean jaymoskingdoms$mcaDraws(LivingEntityRenderState state) {
		if (state instanceof VillagerStateHolder holder && (holder.mca$isVillagerRendererActive() || holder.mca$isGeneticsRendererActive())) {
			return true;
		}
		ClientLevel level = Minecraft.getInstance().level;
		return !(state instanceof AvatarRenderState avatar) || level == null || level.getEntity(avatar.id) instanceof Player player && player.tickCount < WAIT_TICKS;
	}
}
