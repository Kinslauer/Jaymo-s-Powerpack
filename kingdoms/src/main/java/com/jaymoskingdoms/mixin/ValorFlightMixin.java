package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.ValorWings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (0.7.410) Flying on a Skyward Valor's wings (or, Andy 2026-11-01, Thessaly's mana wings) isn't floating where you shouldn't: no flying kick. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ValorFlightMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "getMaximumFlyingTicks", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$valorWings(Entity entity, CallbackInfoReturnable<Integer> cir) {
		if (entity == this.player && (com.jaymoskingdoms.OpalineFlight.flying(this.player) || ValorWings.flying(this.player) || com.jaymoskingdoms.GravitasPlayers.flying(this.player))) {
			cir.setReturnValue(Integer.MAX_VALUE);
		}
		// (Andy, 2026-11-01) nor hovering on Thessaly's mana wings
		if (entity == this.player && com.jaymoskingdoms.spirits.ThessalyWings.spread(com.jaymoskingdoms.spirits.Spirits.state(this.player))) {
			cir.setReturnValue(Integer.MAX_VALUE);
		}
	}

	/** Cruising or at sonic speed on Solmeri flight ({@code SolmeriFlight}), far faster than a player may move: not moving wrongly. */
	@Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$solmeriCruise(boolean isFallFlying, CallbackInfoReturnable<Boolean> cir) {
		if (com.jaymoskingdoms.GravitasPlayers.flying(this.player) && com.jaymoskingdoms.SolmeriFlight.throttle(this.player) > 0.0F) {
			cir.setReturnValue(false);
		}
	}
}
