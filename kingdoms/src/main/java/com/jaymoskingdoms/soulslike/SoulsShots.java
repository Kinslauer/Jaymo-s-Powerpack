package com.jaymoskingdoms.soulslike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The magic Powers' Soulslike arms loose (their moonlight swords' blades), made of the bosses' own: one door for Powers,
 * which reaches it by reflection ({@code com.jaymospowers.soulslike.SoulsMagic}) and has already paid the shot's mana.
 */
public final class SoulsShots {
	/** How long the small blade flies (ticks) and the sparks it bursts into, as the old mod's swords had it. */
	static final int SMALL_LIFE = 15, SMALL_BURST = 30;
	/** The sparks the swords' big blade bursts into (more than the bosses' own). */
	static final int SWORD_BURST = 150;
	/** How far below the eyes the blade starts. */
	static final double BELOW_EYES = 0.1;

	private SoulsShots() {
	}

	/**
	 * Looses {@code shot} ("moonlight_small", "moonlight" or "moonlight_wave") from {@code player}'s eyes, {@code yawOffset}
	 * degrees off where they look, at {@code speed} blocks a tick, dealing {@code damage}; whether it flew.
	 */
	public static boolean shoot(ServerPlayer player, String shot, float damage, float yawOffset, float speed) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Moonlight blade = switch (shot) {
			case "moonlight_small" -> new Moonlight(Souls.MOONLIGHT_SMALL, level, player, damage, SMALL_LIFE, SMALL_BURST);
			case "moonlight" -> new Moonlight(Souls.MOONLIGHT, level, player, damage, Moonlight.BIG_LIFE, SWORD_BURST);
			case "moonlight_wave" -> new Moonlight(Souls.MOONLIGHT_WAVE, level, player, damage, Moonlight.WAVE_LIFE, Moonlight.WAVE_BURST);
			default -> null;
		};
		if (blade == null) {
			return false;
		}
		Vec3 dir = Vec3.directionFromRotation(player.getXRot(), player.getYRot() + yawOffset);
		blade.setPos(player.getX(), player.getEyeY() - BELOW_EYES, player.getZ());
		blade.shoot(dir, speed);
		if (!level.addFreshEntity(blade)) {
			return false;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), shot.equals("moonlight_small") ? Souls.MOONLIGHT_SMALL_SOUND
			: Souls.MOONLIGHT_BIG, SoundSource.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	/**
	 * (Powers' Empowered Daybringer's Chaos Storm) a flame pillar of the Day Stalker's, raised from the ground at
	 * {@code x, y, z} by {@code player} after {@code warmup} ticks: it burns everything there but {@code player} and their
	 * allies. Whether it rose.
	 */
	public static boolean flamePillar(ServerPlayer player, double x, double y, double z, float damage, float radius, int warmup) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		FlamePillar pillar = FlamePillar.of(level, player, damage, radius, warmup);
		pillar.snapTo(x, y, z, 0.0F, 0.0F);
		return level.addFreshEntity(pillar);
	}
}
