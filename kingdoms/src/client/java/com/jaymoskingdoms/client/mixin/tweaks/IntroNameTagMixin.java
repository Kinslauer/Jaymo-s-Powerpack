package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.Withholding;
import com.jaymoskingdoms.client.JobTitles;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.7.180) No name over the head of a villager or player you haven't been told the name of ({@link Introductions});
 * once you know it, a ruler's carries their title ("Queen Elsa"), and (0.7.220) a player's job shows under it ("Master
 * Woodcutter", {@link JobTitles}) where nothing else does. Before Jaymo's Powers puts a costume's name on
 * the avatar's state, which still shows to everyone.
 * <p>
 * (2026-12-23) Andy: "This guy told me to call him guard, so that should really show above him". One who kept their
 * name but told you what to call them ({@link Withholding#standIn}: "The Guard", "The Smith", a made-up name) wears
 * that over their head, to you alone, until you learn their real one.
 */
@Mixin(EntityRenderer.class)
abstract class IntroNameTagMixin {
	@Inject(method = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V", at = @At("RETURN"))
	private void jaymoskingdoms$introduced(Entity entity, EntityRenderState state, float partialTicks, double a, double b, CallbackInfo ci) {
		if (state.nameTag == null) {
			return;
		}
		if (!Introductions.knownHere(entity)) {
			Component standIn = Withholding.standIn(Introductions.viewer.get(), entity);
			if (standIn != null) {
				state.nameTag = standIn;
				state.scoreText = null;
				return;
			}
			state.nameTag = null;
			state.scoreText = null;
			return;
		}
		Component title = entity.getAttached(Introductions.TITLE);
		if (title != null) {
			state.nameTag = title.copy().append(" ").append(state.nameTag);
		}
		Component job = entity instanceof Player ? JobTitles.of(entity.getUUID()) : null;
		if (job != null && state.scoreText == null) {
			// (0.7.220) a player's job, under their name
			state.scoreText = job;
		}
	}
}
