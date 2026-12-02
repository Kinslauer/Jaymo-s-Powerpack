package com.jaymospowers.client.power.smoke;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.smoke.SmokeParticles;
import com.jaymospowers.power.smoke.SmokeSmother;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The Smother's coil as everyone sees it ({@link SmokeSmother#TARGET}, Andy's pick, 2026-12-02): two strands of smoke
 * twist from the user's hand to the target's head and wind round their head and neck, turning as they go.
 */
final class SmokeCoilClient {
	/** Curls along the strands a tick, curls round the head and neck a tick, the strands' width and the ring round the head. */
	static final int ALONG = 6, ROUND = 4;
	static final double STRAND = 0.22, HEAD = 0.45;
	/** How many turns the strands make between hand and head, and how fast they turn. */
	static final float TWISTS = 2.0F, TURN = 0.35F;

	private SmokeCoilClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				draw(minecraft);
			}
		});
	}

	private static void draw(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		RandomSource random = level.getRandom();
		int along = LowEndMode.on() ? ALONG / 2 : ALONG;
		for (Player player : level.players()) {
			Integer id = player.getAttached(SmokeSmother.TARGET);
			if (id == null || !(level.getEntity(id) instanceof LivingEntity target) || !target.isAlive()) {
				continue;
			}
			Vec3 look = player.getLookAngle();
			Vec3 side = new Vec3(-look.z, 0.0, look.x).normalize();
			Vec3 hand = player.getEyePosition().add(look.scale(0.6)).add(side.scale(-0.35)).add(0.0, -0.35, 0.0);
			Vec3 head = target.getEyePosition();
			Vec3 span = head.subtract(hand);
			double length = span.length();
			if (length < 0.3) {
				continue;
			}
			Vec3 dir = span.scale(1.0 / length);
			Vec3 u = Math.abs(dir.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : dir.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			Vec3 w = dir.cross(u);
			float time = (player.tickCount + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) * TURN;
			// two strands twisting from hand to head
			for (int i = 0; i < along; i++) {
				double t = random.nextDouble();
				int strand = i & 1;
				double angle = t * TWISTS * Mth.TWO_PI + time + strand * Math.PI;
				double radius = STRAND * (0.6 + 0.4 * Math.sin(t * Math.PI));
				Vec3 at = hand.add(span.scale(t)).add(u.scale(Math.cos(angle) * radius)).add(w.scale(Math.sin(angle) * radius));
				Vec3 drift = dir.scale(0.06);
				level.addParticle(i % 3 == 0 ? SmokeParticles.puff(player, ParticleTypes.SMOKE) : SmokeParticles.WISP, at.x, at.y, at.z, drift.x, drift.y, drift.z);
			}
			// winding round the head
			for (int k = 0; k < ROUND; k++) {
				double angle = time * 1.3 + k * Mth.TWO_PI / ROUND;
				double x = head.x + Math.cos(angle) * HEAD;
				double z = head.z + Math.sin(angle) * HEAD;
				// round the head and, every other curl, the neck
				double y = head.y - (k % 2) * 0.3 + Math.sin(time * 0.7 + k) * 0.1;
				level.addParticle(SmokeParticles.WISP, x, y, z, -Math.sin(angle) * 0.05, 0.0, Math.cos(angle) * 0.05);
			}
		}
	}
}
