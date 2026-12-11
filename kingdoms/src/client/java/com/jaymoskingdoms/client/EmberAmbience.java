package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.VillagerHeritage;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * Andy (2026-12-11, heritage faces): the Emberborn's ember patches "snap crackle pop and bubble; ashen just falls off
 * particles periodically". His picks: an Emberborn or a Soulflame gives a soft fire crackle now and then and a small pop
 * or lava bubble every so often, heard a few blocks away (the Ashen none); an Ashen sheds a few flakes of ash every few
 * seconds, more when they run or get hit. Players and villagers alike, all on this side, near the camera only.
 */
public final class EmberAmbience {
	/** Looked at every this many ticks, within this many blocks. */
	static final int EVERY = 5;
	static final double NEAR = 16.0;
	/** Chances a look: a crackle (about every four seconds), a pop (about every fifteen). */
	static final int CRACKLE_ONE_IN = 16, POP_ONE_IN = 60;
	static final float CRACKLE_VOLUME = 0.3F, POP_VOLUME = 0.25F;
	/** Ash: a few flakes about every three seconds, about every second while running, a shower when hit. */
	static final int ASH_ONE_IN = 12, ASH_RUNNING_ONE_IN = 4, ASH_FLAKES = 3, ASH_HIT_FLAKES = 8;

	private EmberAmbience() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(EmberAmbience::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null || minecraft.isPaused() || level.getGameTime() % EVERY != 0) {
			return;
		}
		RandomSource random = level.getRandom();
		AABB near = minecraft.player.getBoundingBox().inflate(NEAR);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, near, e -> e.isAlive() && !e.isInvisible() && !e.isSpectator()
			&& VillagerHeritage.of(e) == Heritage.Kind.EMBERBORN)) {
			if (HeritageVariants.of(e) == HeritageVariants.Variant.ASHEN) {
				ash(level, e, random);
			} else if (!e.isInWaterOrRain()) {
				sounds(level, e, random);
			}
		}
	}

	private static void sounds(ClientLevel level, LivingEntity e, RandomSource random) {
		double y = e.getY() + e.getBbHeight() * 0.6;
		if (random.nextInt(CRACKLE_ONE_IN) == 0) {
			level.playLocalSound(e.getX(), y, e.getZ(), SoundEvents.CAMPFIRE_CRACKLE, SoundSource.NEUTRAL, CRACKLE_VOLUME,
				0.9F + random.nextFloat() * 0.3F, false);
		}
		if (random.nextInt(POP_ONE_IN) == 0) {
			level.playLocalSound(e.getX(), y, e.getZ(), random.nextBoolean() ? SoundEvents.LAVA_POP : SoundEvents.FIRE_AMBIENT, SoundSource.NEUTRAL,
				POP_VOLUME, 0.9F + random.nextFloat() * 0.4F, false);
		}
	}

	private static void ash(ClientLevel level, LivingEntity e, RandomSource random) {
		int flakes = 0;
		if (e.hurtTime > 0 && e.hurtTime >= e.hurtDuration - EVERY) {
			flakes = ASH_HIT_FLAKES;
		} else if (random.nextInt(e.isSprinting() || e.getDeltaMovement().horizontalDistanceSqr() > 0.02 ? ASH_RUNNING_ONE_IN : ASH_ONE_IN) == 0) {
			flakes = ASH_FLAKES;
		}
		for (int i = 0; i < flakes; i++) {
			double x = e.getX() + (random.nextDouble() - 0.5) * e.getBbWidth() * 1.4;
			double y = e.getY() + e.getBbHeight() * (0.3 + random.nextDouble() * 0.6);
			double z = e.getZ() + (random.nextDouble() - 0.5) * e.getBbWidth() * 1.4;
			level.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0.0, -0.03, 0.0);
		}
	}
}
