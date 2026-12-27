package com.jaymospowers.client;

import com.jaymospowers.mortal.gravitas.Hands;
import com.jaymospowers.mortal.gravitas.NeckGrab;
import com.jaymospowers.mortal.gravitas.Pursuit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Attack, while someone this Solmeri sent flying is still in the air and out of arm's reach: after them ({@link Pursuit}), and no swing. With somebody
 * held by the throat ({@link NeckGrab}) it is the other hand's punch, and here the body is kept in the hand between the server's words. */
public final class PursuitClient {
	private PursuitClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, PursuitClient::tick);
		ClientTickEvents.END_CLIENT_TICK.register(PursuitClient::hold);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player != null && minecraft.gui.screen() == null && player.hasAttached(NeckGrab.HELD)) {
			go(minecraft);
			return;
		}
		Integer id = player == null || minecraft.gui.screen() != null ? null : player.getAttached(Pursuit.QUARRY);
		if (id == null) {
			return;
		}
		Entity quarry = player.level().getEntity(id);
		if (quarry == null || quarry.onGround() || quarry.distanceTo(player) < Pursuit.NEAR || quarry.distanceTo(player) > Pursuit.FAR
			|| !ClientPlayNetworking.canSend(Pursuit.Go.TYPE)) {
			return;
		}
		go(minecraft);
	}

	/** Whoever hangs from somebody's hand hangs there every frame, however far behind the server's word is. */
	private static void hold(Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused()) {
			return;
		}
		for (AbstractClientPlayer holder : minecraft.level.players()) {
			Entity body = holder.hasAttached(NeckGrab.HELD) ? NeckGrab.body(holder) : null;
			if (body == null || body == minecraft.player) {
				continue;
			}
			Hands hands = holder.getAttached(Hands.HANDS);
			Vec3 at = NeckGrab.place(holder, body, hands == null ? Hands.NECK : hands.doing());
			body.setPos(at.x, at.y, at.z);
			body.setDeltaMovement(Vec3.ZERO);
			float yaw = holder.getYRot() + 180.0F;
			body.setYRot(yaw);
			body.setYHeadRot(yaw);
			body.setYBodyRot(yaw);
		}
	}

	private static void go(Minecraft minecraft) {
		boolean pressed = false;
		while (minecraft.options.keyAttack.consumeClick()) {
			pressed = true;
		}
		if (pressed) {
			ClientPlayNetworking.send(new Pursuit.Go());
		}
	}
}
