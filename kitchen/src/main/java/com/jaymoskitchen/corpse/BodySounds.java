package com.jaymoskitchen.corpse;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A body landing is heard (Ragdoll Deaths' Impacts, Frostfleee, MIT): the trunk or a head striking the ground thuds with
 * the sound of the block it hits, a limb only taps it, a hard landing throws up a puff of that block's dust, a body
 * coming down into water splashes, and a skeleton's bones clatter. Sounds and particles only, heard by everyone near
 * (no text, nothing on screen). Judged by the physics, part by part ({@code RagdollBody#impacts}).
 */
final class BodySounds {
	private BodySounds() {
	}

	/** A part landing this fast (blocks a second) is heard as loud as it gets; a hard landing this fast throws dust. */
	private static final double LOUDEST = 14.0, DUST = 7.0;
	/** How loud a limb's tap is against the trunk's thud, and the quietest any landing is. */
	private static final float LIMB_SHARE = 0.35F, QUIETEST = 0.15F;

	static void play(ServerLevel level, Entity corpse, double[] impacts, boolean skeleton) {
		for (int o = 0; o + 5 < impacts.length; o += 6) {
			boolean splash = impacts[o] == 1.0, heavy = impacts[o + 1] == 1.0;
			double x = impacts[o + 2], y = impacts[o + 3], z = impacts[o + 4], speed = impacts[o + 5];
			float loud = (float) Math.min(1.0, speed / LOUDEST);
			if (splash) {
				level.playSound(null, x, y, z, heavy ? SoundEvents.GENERIC_SPLASH : SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL,
					Math.max(QUIETEST, loud * (heavy ? 0.6F : 0.3F)), 0.9F + level.getRandom().nextFloat() * 0.3F);
				level.sendParticles(ParticleTypes.SPLASH, x, y + 0.1, z, heavy ? 12 : 5, 0.25, 0.05, 0.25, 0.1);
				continue;
			}
			BlockPos under = BlockPos.containing(x, y - 0.05, z);
			BlockState block = level.getBlockState(under);
			if (block.isAir()) {
				block = level.getBlockState(under.below());
				under = under.below();
			}
			float volume = Math.max(QUIETEST, loud * (heavy ? 1.0F : LIMB_SHARE));
			float pitch = (heavy ? 0.75F : 1.0F) + level.getRandom().nextFloat() * 0.15F;
			if (!block.isAir()) {
				net.minecraft.world.level.block.sounds.BlockSoundSet sound = block.getSounds(level);
				level.playSound(null, x, y, z, com.jaymoskitchen.BlockSfx.get(heavy ? sound.fallSound() : sound.stepSound()), SoundSource.NEUTRAL,
					volume * sound.volume(), pitch * sound.pitch());
				if (heavy && speed >= DUST) {
					int count = (int) Math.min(16, 4 + speed);
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block), x, y + 0.05, z, count, 0.2, 0.02, 0.2, 0.15);
				}
			}
			if (skeleton) {
				level.playSound(null, x, y, z, SoundEvents.SKELETON_STEP, SoundSource.NEUTRAL, volume * 0.6F,
					1.2F + level.getRandom().nextFloat() * 0.3F);
			}
		}
	}
}
