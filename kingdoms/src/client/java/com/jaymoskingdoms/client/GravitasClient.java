package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Gravitas;
import com.jaymoskingdoms.GravitasPlayers;
import com.jaymoskingdoms.HeritagePaths;
import com.jaymoskingdoms.Valor;
import com.jaymoskingdoms.ValorWings;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Flying by {@link Gravitas}, on your own client: jump double-tapped in the air starts or stops it; you go where you look, jump
 * climbs, sneak drops, sprint is faster. The server says whether you fly, and for how long ({@link GravitasPlayers}).
 */
final class GravitasClient {
	private static boolean jumpWas;
	private static int lastTap = -100;

	private GravitasClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(GravitasClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused() || Gravitas.of(player) == null) {
			return;
		}
		Valor.Data valor = Valor.of(player);
		boolean flying = GravitasPlayers.flying(player), jump = player.input.keyPresses.jump();
		if (lastTap > player.tickCount) {
			lastTap = -100;
		}
		if (jump && !jumpWas && minecraft.gui.screen() == null && !(valor != null && ValorWings.canFly(valor))) {
			if ((flying || !player.onGround()) && !player.getAbilities().mayfly && !player.isPassenger() && player.tickCount - lastTap <= ValorClient.DOUBLE_TAP) {
				if (ClientPlayNetworking.canSend(GravitasPlayers.Fly.TYPE)) {
					ClientPlayNetworking.send(new GravitasPlayers.Fly());
				}
				lastTap = -100;
			} else {
				lastTap = player.tickCount;
			}
		}
		jumpWas = jump;
		if (!flying || player.isPassenger()) {
			return;
		}
		player.resetFallDistance();
		if (player.onGround() && !jump) {
			return;
		}
		Vec2 move = player.input.getMoveVector();
		float speed = GravitasPlayers.SPEED[Mth.clamp(Gravitas.steady(player), 0, GravitasPlayers.SPEED.length - 1)] * (player.isSprinting() ? GravitasPlayers.SPRINT : 1.0F)
			* HeritagePaths.sails(player);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 want = player.getLookAngle().scale(move.y).add(new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw)).scale(move.x));
		if (want.lengthSqr() > 1.0) {
			want = want.normalize();
		}
		want = want.scale(speed).add(0.0, jump ? GravitasPlayers.CLIMB : player.input.keyPresses.shift() ? -GravitasPlayers.CLIMB : 0.0, 0.0);
		player.setDeltaMovement(player.getDeltaMovement().lerp(want, ValorClient.FLY_EASE));
	}
}
