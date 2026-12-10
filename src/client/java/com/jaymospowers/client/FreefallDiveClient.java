package com.jaymospowers.client;

import com.jaymospowers.core.FreefallDive;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/**
 * The freefall dive on this side ({@link FreefallDive}): fallen {@link FreefallDive#MIN_FALL} blocks or more and still
 * falling, Sneak held alone a moment dives (where nothing else has Sneak in the air: {@link FreefallPose#canDive}, and not
 * Sneak with an attack, use or power key, which is that move's), let go comes out. The
 * server is told each change; while diving this side pulls the body down faster and steers it by the movement keys.
 */
final class FreefallDiveClient {
	private static boolean diving;
	/** Ticks Sneak has been held in this fall; and whether another key went with it (a Sneak combo, not a dive). */
	private static int held;
	private static boolean combo;
	/** Sneak must be held this long (ticks) alone before the dive starts, so Sneak combos in the air (a tail sweep, a slam, a zip's dive) keep it. */
	static final int ALONE_TICKS = 3;

	private FreefallDiveClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(FreefallDiveClient::tick);
	}

	/** Whether your own body is diving now (before the server has said so). */
	static boolean diving() {
		return diving;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.getConnection() == null) {
			diving = false;
			return;
		}
		boolean sneak = minecraft.gui.screen() == null && minecraft.options.keyShift.isDown();
		if (!sneak) {
			held = 0;
			combo = false;
		} else {
			held++;
			// (Andy's pick: moves that use Sneak in the air keep it) Sneak with an attack, use or power key is that move
			combo |= minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown() || powerKeyDown();
		}
		boolean falling = -player.getDeltaMovement().y >= FreefallPose.FALL_KEEP;
		boolean want = sneak && !combo && held >= ALONE_TICKS && falling && FreefallDive.free(player) && FreefallPose.canDive(player)
			&& (diving || player.fallDistance >= FreefallDive.MIN_FALL);
		if (want != diving) {
			diving = want;
			if (ClientPlayNetworking.canSend(FreefallDive.Dive.TYPE)) {
				ClientPlayNetworking.send(new FreefallDive.Dive(want));
			}
		}
		if (diving) {
			dive(player);
		}
	}

	/** Any power key held (R, G, V, B, Z, C, X). */
	private static boolean powerKeyDown() {
		for (int i = 0; i < ReadyMove.AVATAR; i++) {
			net.minecraft.client.KeyMapping key = ReadyMove.mapping(i);
			if (key != null && key.isDown()) {
				return true;
			}
		}
		return false;
	}

	/** Head first: a faster fall, and the movement keys steer. */
	private static void dive(LocalPlayer player) {
		Vec3 v = player.getDeltaMovement();
		Input input = player.input.keyPresses;
		float forward = (input.forward() ? 1.0F : 0.0F) - (input.backward() ? 1.0F : 0.0F);
		float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
		double x = v.x, z = v.z;
		if (forward != 0.0F || strafe != 0.0F) {
			float yaw = player.getYRot() * Mth.DEG_TO_RAD;
			float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
			Vec3 dir = new Vec3(strafe * cos - forward * sin, 0.0, forward * cos + strafe * sin).normalize();
			x += dir.x * FreefallDive.STEER;
			z += dir.z * FreefallDive.STEER;
		}
		double drift = Math.sqrt(x * x + z * z);
		if (drift > FreefallDive.MAX_DRIFT) {
			x *= FreefallDive.MAX_DRIFT / drift;
			z *= FreefallDive.MAX_DRIFT / drift;
		}
		player.setDeltaMovement(x, v.y - FreefallDive.PULL, z);
	}
}
