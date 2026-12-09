package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.look.Dust;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Digging with the nano hand: the block comes apart into its own tiny grains (each a pixel of it, the size of a nanite)
 * instead of the game's big flat chips, as you dig at it and when it goes.
 */
@Mixin(ClientLevel.class)
public abstract class NanoDigMixin {
	/** Chips while you dig (only ever your own digging). */
	@Inject(method = "addBreakingBlockEffects", at = @At("HEAD"), cancellable = true)
	private void nanotech$digGrains(final BlockPos pos, final Direction face, final boolean hit, final CallbackInfo ci) {
		final Player player = Minecraft.getInstance().player;
		if (player == null || !nanotech$digsWithNanites(player)) {
			return;
		}
		final BlockState state = ((ClientLevel) (Object) this).getBlockState(pos);
		Dust.dissolve(pos, state, 0.04F, face);
		ci.cancel();
	}

	/** The block going: whoever dug it with a nano hand (you, or someone near it looking right at it). */
	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
	private void nanotech$dissolve(final BlockPos pos, final BlockState state, final CallbackInfo ci) {
		final ClientLevel level = (ClientLevel) (Object) this;
		final Vec3 middle = Vec3.atCenterOf(pos);
		for (Player player : level.players()) {
			if (player.getEyePosition().distanceToSqr(middle) > 6.5 * 6.5 || !nanotech$digsWithNanites(player)) {
				continue;
			}
			final Vec3 toward = middle.subtract(player.getEyePosition());
			if (toward.normalize().dot(player.getLookAngle()) < 0.8 || !player.isSwinging() && player != Minecraft.getInstance().player) {
				continue;
			}
			Dust.dissolve(pos, state, 1.0F, null);
			ci.cancel();
			return;
		}
	}

	private static boolean nanotech$digsWithNanites(final Player player) {
		return NanoTools.active(player) && NanoLook.drawsCubes(player);
	}
}
