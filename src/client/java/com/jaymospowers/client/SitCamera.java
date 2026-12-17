package com.jaymospowers.client;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-17): "make it so the camera drops with the level you go to when you sit, or meditate". Sat on the ground or
 * a seat, meditating, or shadowboxing (more in the heavy stance), the view goes down with the body to where its eyes are
 * now ({@link MeditatePose#eyeDrop}: our own poses' sink and lean, Take a Seat's from its animation), eased down as you sit
 * and back up as you stand at about the body's own pace, like the wall sit. In first person and third person alike (there
 * the camera's centre goes down with the body), and riding an earthboard sat. Applied in {@code ProneCameraMixin}.
 */
public final class SitCamera {
	/** How quickly the view follows the body down or up (ticks to come about two thirds of the way). */
	static final float EASE = 3.5F;

	private static float last = -1.0F, drop;
	private static int who = -1;

	private SitCamera() {
	}

	/** How far (blocks) to lower {@code player}'s view this frame for sitting, meditating or shadowboxing (0 when none). */
	public static float drop(Player player, float partialTicks) {
		float now = player.level().getGameTime() + partialTicks;
		if (player.getId() != who) {
			who = player.getId();
			last = -1.0F;
			drop = 0.0F;
		}
		float dt = last < 0.0F ? 0.0F : Mth.clamp(now - last, 0.0F, 5.0F);
		last = now;
		float target = player.isSleeping() || player.isDeadOrDying() ? 0.0F : MeditatePose.eyeDrop(player);
		drop += (target - drop) * (1.0F - (float)Math.exp(-dt / EASE));
		if (Math.abs(drop) < 1.0E-3F && target == 0.0F) {
			drop = 0.0F;
		}
		return drop;
	}
}
