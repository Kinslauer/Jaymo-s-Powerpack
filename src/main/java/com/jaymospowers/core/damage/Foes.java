package com.jaymospowers.core.damage;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * Who a player is fighting: a monster, a mob that has them as its target, whoever hit them last, or whoever they hit in the
 * last {@link #FIGHTING_TICKS} ticks. Powers that pick their own targets (a nanite swarm, the back legs, the octo arms) leave
 * everyone else alone. (It was the old fight's; it stays for them while the fight is rebuilt.)
 */
public final class Foes {
	/** How long a blow of yours keeps whoever it hit counted as someone you're fighting. */
	public static final int FIGHTING_TICKS = 200;

	private Foes() {
	}

	/** Whether {@code player} is fighting {@code e}. */
	public static boolean fighting(Player player, LivingEntity e) {
		if (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player || player.getLastHurtByMob() == e) {
			return true;
		}
		return player.getLastHurtMob() == e && player.tickCount - player.getLastHurtMobTimestamp() < FIGHTING_TICKS;
	}
}
