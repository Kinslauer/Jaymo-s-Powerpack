package com.jaymospowers.compat.mixin;

import com.jaymospowers.combat.IncomingBlows;
import com.jaymospowers.stamina.Exertion;
import net.bettercombat.network.Packets;
import net.bettercombat.network.ServerNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player's Better Combat swing starts (its attack animation, sent by the swinger's client before the upswing): the one
 * it's aimed at is warned ({@link IncomingBlows#swing}), and the swing tires the swinger in armour whether it lands or
 * not ({@link Exertion#swung}). Its stop signal (a cancelled swing) warns nobody.
 */
@Mixin(value = ServerNetwork.class, remap = false)
abstract class IncomingSwingMixin {
	@Inject(method = "handleAttackAnimation", at = @At("HEAD"))
	private static void jaymospowers$warn(Packets.AttackAnimation packet, MinecraftServer server, ServerPlayer player, CallbackInfo ci) {
		if (packet.animationName() == null) {
			return;
		}
		if (packet.animationName().equals(Packets.AttackAnimation.StopSymbol)) {
			server.execute(() -> com.jaymospowers.combat.Grounded.end(player));
			return;
		}
		if (packet.length() <= 0.0F) {
			return;
		}
		int upswing = packet.upswingTicks();
		double range = packet.weaponRange();
		String animation = packet.animationName();
		boolean mirrored = packet.animatedHand() != null && packet.animatedHand().isOffHand();
		server.execute(() -> {
			// the line this swing will cut across a body
			com.jaymospowers.core.wounds.SwingCuts.note(player, animation, player.level().getGameTime());
			IncomingBlows.swing(player, upswing, range, animation, mirrored);
			Exertion.swung(player, true);
			com.jaymospowers.combat.Grounded.begin(player, Math.max(1, Math.round(packet.length())));
		});
	}
}
