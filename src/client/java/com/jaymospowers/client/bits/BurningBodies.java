package com.jaymospowers.client.bits;

import com.jaymospowers.bits.FireLooks;
import com.jaymospowers.bits.SoulBurn;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.ember.EmberKindle;
import com.jaymospowers.power.ember.FlameAvatar;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Burning creatures really burn (Andy's smoke picks, 2026-12-02, after Physics Mod's fire look; our own code): anything
 * alight within {@link #RANGE} blocks (a mob, a player, a body, a ragdoll, a severed part) has tongues of flame
 * ({@link FlameLick}) licking up off its whole body, carried along as it moves, with smoke and sparks trailing as it runs,
 * until it's out or burnt flat. That replaces vanilla's flat sheet of fire on it ({@link #extract}). Left as they were: the
 * Flame Avatar's and Emberborn's own looks, soul fire's blue sheet, anything further off, low-end mode, and your own body
 * in first person.
 */
public final class BurningBodies {
	static final double RANGE = 32.0;
	/** Tongues a tick for a body, more for a bigger one (per cubic block), and the most a tick for all of them (low-end: none). */
	static final float LICKS = 2.0F, LICKS_PER_VOLUME = 1.5F;
	static final int MOST_LICKS = 8, BUDGET = 70;
	/** How much of the body's own motion its flames and smoke keep, and how often (ticks) smoke and a spark come off it. */
	static final double CARRY = 0.85;
	static final int SMOKE_EVERY = 3, SPARK_EVERY = 4;

	private BurningBodies() {
	}

	public static void init() {
		FlameLick.register();
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
	}

	/** Whether {@code entity} burns with our flames, not vanilla's sheet. */
	static boolean ours(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!entity.displayFireAnimation() || entity.isInvisible() || LowEndMode.on() || minecraft.player == null || SoulBurn.blue(entity)) {
			return false;
		}
		if (entity instanceof Player player && (FlameAvatar.is(player) || EmberKindle.ember(player))) {
			return false;
		}
		if (entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson()) {
			return false;
		}
		return entity.distanceToSqr(minecraft.gameRenderer.mainCamera().position()) <= RANGE * RANGE;
	}

	/** From the entity renderer's extraction: our flames take the place of the sheet. */
	public static void extract(Entity entity, EntityRenderState state) {
		if (state.displayFireAnimation && ours(entity)) {
			state.displayFireAnimation = false;
		}
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null || LowEndMode.on()) {
			return;
		}
		RandomSource random = level.getRandom();
		int left = BUDGET;
		for (Entity entity : level.entitiesForRendering()) {
			if (left <= 0) {
				break;
			}
			if (!ours(entity)) {
				continue;
			}
			AABB body = entity.getBoundingBox();
			Vec3 motion = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo).scale(CARRY);
			double volume = body.getXsize() * body.getYsize() * body.getZsize();
			int licks = Math.min(Math.min(MOST_LICKS, left), Math.max(1, (int)(LICKS + volume * LICKS_PER_VOLUME + random.nextFloat())));
			left -= licks;
			for (int i = 0; i < licks; i++) {
				// anywhere over the body, mostly toward its skin, rising from the lower part
				double x = body.minX + body.getXsize() * edge(random);
				double y = body.minY + body.getYsize() * Math.pow(random.nextDouble(), 1.3);
				double z = body.minZ + body.getZsize() * edge(random);
				level.addParticle(FireLooks.FLAME_LICK, x, y, z, motion.x + (random.nextDouble() - 0.5) * 0.02, motion.y * 0.5 + 0.05 + random.nextDouble() * 0.04,
					motion.z + (random.nextDouble() - 0.5) * 0.02);
			}
			int age = entity.tickCount + entity.getId();
			if (age % SMOKE_EVERY == 0) {
				double x = body.minX + body.getXsize() * random.nextDouble();
				double z = body.minZ + body.getZsize() * random.nextDouble();
				level.addParticle(ParticleTypes.LARGE_SMOKE, x, body.maxY, z, motion.x * 0.4, 0.04, motion.z * 0.4);
			}
			if (age % SPARK_EVERY == 0) {
				double x = body.minX + body.getXsize() * random.nextDouble();
				double z = body.minZ + body.getZsize() * random.nextDouble();
				level.addParticle(ParticleTypes.SMALL_FLAME, x, body.minY + body.getYsize() * random.nextDouble(), z,
					motion.x * 0.5 + (random.nextDouble() - 0.5) * 0.06, 0.06 + random.nextDouble() * 0.06, motion.z * 0.5 + (random.nextDouble() - 0.5) * 0.06);
			}
		}
	}

	/** A spot across the body, more often near its sides than its middle. */
	private static double edge(RandomSource random) {
		double u = random.nextDouble();
		return u < 0.5 ? 0.5 - 0.5 * Math.sqrt(1.0 - 2.0 * u) : 0.5 + 0.5 * Math.sqrt(2.0 * u - 1.0);
	}
}
