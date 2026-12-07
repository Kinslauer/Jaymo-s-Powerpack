package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FarmerWash;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Client-side visual dirt signs on farmers who have accumulated field mud ({@link FarmerWash#DIRT}):
 * light dust flecks at stage 1, mud specks at stage 2, and heavier caked dirt shedding at stage 3 until they wash at a
 * water cauldron.
 */
public final class FarmerDirtLook {
	static final int EVERY = 6;
	private static final DustParticleOptions DUST = new DustParticleOptions(0x7A5C3A, 0.55F);
	private static final DustParticleOptions MUD = new DustParticleOptions(0x4E341C, 0.75F);

	private FarmerDirtLook() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(FarmerDirtLook::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused() || level.getGameTime() % EVERY != 0) {
			return;
		}
		Entity cam = minecraft.getCameraEntity();
		if (cam == null) {
			return;
		}
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living) || living.isInvisible() || living.distanceToSqr(cam) > 40.0 * 40.0) {
				continue;
			}
			Integer stage = living.getAttached(FarmerWash.DIRT);
			if (stage == null || stage <= FarmerWash.CLEAN) {
				continue;
			}
			RandomSource r = living.getRandom();
			int count = stage >= FarmerWash.CAKED ? 3 : stage == FarmerWash.MUDDY ? 2 : 1;
			DustParticleOptions opt = stage >= FarmerWash.MUDDY ? MUD : DUST;
			for (int i = 0; i < count; i++) {
				if (stage == FarmerWash.DUSTY && r.nextInt(2) != 0) {
					continue;
				}
				level.addParticle(opt,
					living.getX() + (r.nextDouble() - 0.5) * 0.65,
					living.getY() + 0.15 + r.nextDouble() * 1.15,
					living.getZ() + (r.nextDouble() - 0.5) * 0.65,
					0.0, -0.02, 0.0);
			}
		}
	}
}
