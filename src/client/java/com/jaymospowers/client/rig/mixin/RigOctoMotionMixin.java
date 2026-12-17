package com.jaymospowers.client.rig.mixin;

import com.jaymospowers.rig.RigOctoArms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Octo Core's arms hold you (Andy's nanite suit pick f2): while they're out and planted (on the ground, or hanging on a
 * wall or ceiling) a shove the world sends your game (a twister's pull, a gust, a drag) is not taken. Knockback is held on
 * the world's side ({@code RigOctoBraceMixin}).
 */
@Mixin(ClientPacketListener.class)
abstract class RigOctoMotionMixin {
	/** A shove smaller than this (blocks a tick) is let through. */
	private static final double SMALL = 0.05;

	@Inject(method = "handleSetEntityMotion", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
	private void jaymospowers$octoHold(final ClientboundSetEntityMotionPacket packet, final CallbackInfo ci) {
		final LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || packet.id() != player.getId() || player.isPassenger()) {
			return;
		}
		if (RigOctoArms.bracing(player) && (player.onGround() || RigOctoArms.hanging(player))
			&& packet.movement().subtract(player.getDeltaMovement()).lengthSqr() > SMALL * SMALL) {
			ci.cancel();
		}
	}
}
