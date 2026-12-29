package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * What's in the air round a suit as it forms ({@link WreathSuit}), each wreath by its element, and how it sounds. The suit itself is
 * drawn by the client ({@code client/wreaths}). At most {@link #MOTES} loose particles every {@link #EVERY} ticks, for the two and a half
 * seconds it takes.
 */
final class WreathFx {
	static final int MOTES = 4, EVERY = 2;
	/** The ticks lightning strikes on (body, right arm, left leg, left arm, right leg), as the client draws those limbs in. */
	static final int[] STRIKES = {0, 7, 14, 21, 28};

	private WreathFx() {
	}

	/** Over the breastbone, a little in front. */
	private static Vec3 chest(LivingEntity player) {
		return player.position().add(0.0, player.getBbHeight() * 0.7, 0.0).add(front(player).scale(0.35));
	}

	private static Vec3 front(LivingEntity player) {
		return Vec3.directionFromRotation(0.0F, player.yBodyRot);
	}

	static void called(ServerLevel level, LivingEntity player, SigilWreath wreath) {
		MagicFx.ring(level, chest(player), front(player), 1.4F, wreath.color, 10);
		sound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.8F);
		sound(level, player, switch (wreath) {
			case RESOLVE -> SoundEvents.DEEPSLATE_BREAK;
			case HOPE -> SoundEvents.PLAYER_SPLASH;
			case WRATH -> SoundEvents.FIRECHARGE_USE;
			case DREAD -> SoundEvents.TRIDENT_THUNDER.value();
			case AVARICE -> SoundEvents.SCULK_BLOCK_SPREAD;
			case MERCY -> SoundEvents.BREEZE_WIND_CHARGE_BURST.value();
			case DEVOTION -> SoundEvents.AMETHYST_CLUSTER_PLACE;
			case ECLIPSE -> SoundEvents.SOUL_ESCAPE.value();
			case DAWN -> SoundEvents.BEACON_POWER_SELECT;
		}, wreath == SigilWreath.DREAD ? 0.25F : 0.7F, 1.0F);
	}

	static void closed(ServerLevel level, LivingEntity player, SigilWreath wreath) {
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.8F, wreath.color);
		sound(level, player, SoundEvents.BEACON_ACTIVATE, 0.5F, 1.6F);
	}

	static void gone(ServerLevel level, LivingEntity player, SigilWreath wreath) {
		motes(level, MagicFx.wisp(wreath.color, 0.8F), chest(player), 6, 0.3);
		sound(level, player, SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.6F);
	}

	/** {@code tick} ticks into the forming. */
	static void forming(ServerLevel level, LivingEntity player, SigilWreath wreath, int tick) {
		RandomSource random = level.getRandom();
		Vec3 feet = player.position();
		int color = wreath.color;
		if (wreath == SigilWreath.DREAD) {
			for (int i = 0; i < STRIKES.length; i++) {
				if (tick == STRIKES[i]) {
					strike(level, player, i, color);
				}
			}
		}
		if (wreath == SigilWreath.RESOLVE && (tick == 8 || tick == 20)) {
			MagicFx.ring(level, feet.add(0.0, 0.1, 0.0), 1.6F, color);
		}
		if (wreath == SigilWreath.DEVOTION && tick == 41) {
			// it cracks clean into plates
			MagicFx.shardBurst(level, chest(player), 6, 1.4F, 0.35F, color, 14);
			sound(level, player, SoundEvents.GLASS_BREAK, 0.5F, 1.3F);
		}
		if (tick % EVERY != 0 || tick > 40) {
			return;
		}
		switch (wreath) {
			case RESOLVE -> {
				if (tick % 6 == 0) {
					Vec3 from = feet.add(random.nextGaussian() * 0.6, 0.1, random.nextGaussian() * 0.6);
					MagicFx.shard(level, from, from.add(0.0, 0.6 + random.nextDouble() * 0.8, 0.0), 0.35F, color, 12);
				}
			}
			case HOPE -> motes(level, MagicFx.mote(color, 0.7F), feet.add(0.0, 1.3 - tick * 0.03, 0.0), MOTES, 0.35);
			case WRATH -> motes(level, MagicFx.mote(color, 0.9F), feet.add(0.0, 1.0, 0.0), MOTES, 0.5);
			case DREAD -> motes(level, MagicFx.spark(color, 0.8F), feet.add(0.0, 1.0, 0.0), 2, 0.55);
			case AVARICE -> motes(level, MagicFx.miasma(color, 0.6F), feet.add(0.0, 0.8, 0.0), 2, 0.4);
			case MERCY -> {
				// a wind winding down round them
				double turn = tick * 0.55, high = 1.9 - tick * 0.04;
				Vec3 a = new Vec3(Mth.cos((float) turn), 0.0, Mth.sin((float) turn)), b = new Vec3(Mth.cos((float) turn + 1.6F), 0.0, Mth.sin((float) turn + 1.6F));
				MagicFx.slash(level, feet.add(0.0, high, 0.0), feet.add(a.x, high, a.z), feet.add(b.x, high - 0.15, b.z), 0.12F, color, 8);
			}
			case DEVOTION -> motes(level, MagicFx.mote(color, 0.5F), feet.add(0.0, 1.0, 0.0), 2, 0.5);
			case ECLIPSE -> motes(level, MagicFx.miasma(color, 0.8F), feet.add(0.0, 1.0, 0.0), MOTES, 0.9);
			case DAWN -> {
				// the line of light climbing them
				if (tick <= 32 && tick % 4 == 0) {
					MagicFx.ring(level, feet.add(0.0, 0.05 + tick / 32.0 * 1.5, 0.0), null, 0.9F, color, 6);
				}
			}
		}
	}

	/** Lightning from the wreath to the {@code i}th place it strikes. */
	private static void strike(ServerLevel level, LivingEntity player, int i, int color) {
		Vec3 front = front(player), side = new Vec3(-front.z, 0.0, front.x), feet = player.position();
		Vec3 to = switch (i) {
			case 0 -> feet.add(0.0, 0.8, 0.0);
			case 1 -> feet.add(side.scale(0.45)).add(0.0, 0.9, 0.0);
			case 2 -> feet.add(side.scale(-0.15)).add(0.0, 0.2, 0.0);
			case 3 -> feet.add(side.scale(-0.45)).add(0.0, 0.9, 0.0);
			default -> feet.add(side.scale(0.15)).add(0.0, 0.2, 0.0);
		};
		MagicFx.bolt(level, chest(player), to, 0.15F, color, 5);
		sound(level, player, SoundEvents.FIREWORK_ROCKET_BLAST, 0.5F, 1.5F + 0.1F * i);
	}

	private static void motes(ServerLevel level, ParticleOptions what, Vec3 at, int count, double spread) {
		level.sendParticles(what, at.x, at.y, at.z, count, spread, spread * 0.8, spread, 0.02);
	}

	private static void sound(ServerLevel level, LivingEntity player, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}
}
