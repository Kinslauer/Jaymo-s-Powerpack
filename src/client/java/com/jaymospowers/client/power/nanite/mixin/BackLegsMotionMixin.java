package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.BackLegs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The four back legs hold you (Andy's nanite suit pick x3): while they're out and planted (on the ground, or hanging on a
 * wall or under a ceiling) a shove the world sends your game (a twister's pull, a gust, a drag, anything that sets how you
 * move from outside) is not taken; the points have stabbed into the ground. Knockback and blasts are already held on the
 * world's side ({@code BackLegsBraceMixin}, the blast-knockback hold in {@code BackLegsServer}); this catches the rest.
 */
@Mixin(ClientPacketListener.class)
abstract class BackLegsMotionMixin {
	/** A shove smaller than this (blocks a tick) is let through: it's not one to brace against. */
	private static final double SMALL = 0.05;

	@Inject(method = "handleSetEntityMotion", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
	private void jaymospowers$legsHold(final ClientboundSetEntityMotionPacket packet, final CallbackInfo ci) {
		final LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || packet.id() != player.getId() || player.isPassenger()) {
			return;
		}
		if (BackLegs.out(player) && (player.onGround() || BackLegs.hanging(player))
			&& packet.movement().subtract(player.getDeltaMovement()).lengthSqr() > SMALL * SMALL) {
			ci.cancel();
		}
	}
}
