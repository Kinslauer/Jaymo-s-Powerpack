package com.jaymospowers.mixin;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets powers keep players airborne / moving fast on dedicated servers without being kicked or rubber-banded. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
	/** Below this gravity (vanilla 0.08), a player isn't kicked for floating. */
	private static final double LOW_GRAVITY = 0.02;

	@Shadow
	public ServerPlayer player;

	@Shadow
	public abstract void resetFlyingTicks();

	@Inject(method = "getMaximumFlyingTicks", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$powerFloating(Entity entity, CallbackInfoReturnable<Integer> cir) {
		Power power = Powers.of(this.player);
		if (entity == this.player && power != null && power.allowsFloating(this.player)) {
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && com.jaymospowers.core.SwallowedPower.allowsFloating(this.player)) {
			// (0.17.108) a swallowed power's flight
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && com.jaymospowers.power.web.WebSymbiote.allowsFloating(this.player)) {
			// (0.15.52) a symbiote's Wall Crawl, in a host who isn't a web slinger
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && com.jaymospowers.rig.Rig.hovering(this.player)) {
			// (0.11.82) hovering on the Rig's thrusters
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && com.jaymospowers.power.ember.AvatarFire.airborne(this.player)) {
			// a Flame Avatar on their fire boosters, or just off them or a fire jump
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && com.jaymospowers.armory.Lash.hooked(this.player)) {
			// (0.16.24) hanging off a whip hooked over a wall
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && com.jaymospowers.wreaths.WreathFlight.flying(this.player)) {
			// flying on a sigil wreath
			cir.setReturnValue(Integer.MAX_VALUE);
		} else if (entity == this.player && this.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY) < LOW_GRAVITY) {
			// someone else took their weight (Gravity's Lift): floating isn't their doing
			cir.setReturnValue(Integer.MAX_VALUE);
		}
	}

	/**
	 * While something holds the player up, the seconds the game counts against them start again: it went on counting under the
	 * longer limit, so whoever had hovered for more than four seconds was kicked the moment their flight ended.
	 */
	@WrapMethod(method = "getMaximumFlyingTicks")
	private int jaymospowers$flightOver(Entity entity, Operation<Integer> original) {
		int most = original.call(entity);
		if (entity == this.player && most == Integer.MAX_VALUE) {
			this.resetFlyingTicks();
		}
		return most;
	}

	/** (0.16.24) A left-click: a flail or whip swipes (before the swing's charge is spent). */
	@Inject(method = "handlePunch", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"))
	private void jaymospowers$lashSwipe(net.minecraft.network.protocol.game.ServerboundPunchPacket packet, CallbackInfo ci) {
		com.jaymospowers.armory.Lash.swipe(this.player, null);
	}

	@Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$powerMovement(boolean isFallFlying, CallbackInfoReturnable<Boolean> cir) {
		Power power = Powers.of(this.player);
		if (power != null && power.skipsMovementCheck(this.player) || com.jaymospowers.core.SwallowedPower.skipsMovementCheck(this.player)
			|| com.jaymospowers.power.ember.AvatarFire.airborne(this.player) || com.jaymospowers.power.web.WebPower.hostMoving(this.player)
			|| com.jaymospowers.wreaths.WreathFlight.flying(this.player)) {
			cir.setReturnValue(false);
		}
	}
}
