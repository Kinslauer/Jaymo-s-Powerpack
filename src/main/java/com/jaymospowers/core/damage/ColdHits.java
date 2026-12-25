package com.jaymospowers.core.damage;

import com.jaymospowers.core.Powers;
import com.jaymospowers.power.cryo.CryoPower;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Which hits are cold, for the creatures and bloods that take cold better or worse than others (Jaymo's Kingdoms'
 * {@code DamageKinds}, asked by reflection). Freezing damage always is. Our own frost powers hurt through the ordinary
 * damage sources (a player's attack, ki, magic), so this says which of those are the cold: any hit from one with the Cryo
 * power that isn't a swing of theirs (a melee blow straight from their hand is the weapon's; their spikes, picks, javelins and kicks; a punch or a blade's
 * blow is the weapon's), and a frost beam's strike ({@link #strike}).
 */
public final class ColdHits {
	/** Inside a frost strike (nested calls count). */
	private static int striking;

	private ColdHits() {
	}

	/** Whether {@code source}'s hit on {@code victim} is a cold one. */
	public static boolean cold(LivingEntity victim, DamageSource source) {
		if (source.is(DamageTypeTags.IS_FREEZING) || striking > 0) {
			return true;
		}
		return source.getEntity() instanceof Player player && player != victim && !(source.getDirectEntity() == player && source.is(DamageTypes.PLAYER_ATTACK)) && Powers.has(player, CryoPower.INSTANCE)
			&& !source.is(DamageTypeTags.IS_FIRE) && !source.is(DamageTypeTags.IS_EXPLOSION) && !source.is(DamageTypeTags.IS_FALL);
	}

	/** Runs {@code hit} as a cold strike: whatever it hurts is hurt by cold. */
	public static void strike(Runnable hit) {
		striking++;
		try {
			hit.run();
		} finally {
			striking--;
		}
	}
}
