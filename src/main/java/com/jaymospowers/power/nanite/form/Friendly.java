package com.jaymospowers.power.nanite.form;

import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.TeamTime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

/**
 * Who the nanites' own shots leave alone, so a fight in a town doesn't turn on the town: townsfolk and traders, golems (iron,
 * snow, copper), allays, happy ghasts, anyone's tamed animals, players you can't hurt and players on your side (your party or
 * team, {@link TeamTime}). Any of them you're fighting ({@link StrayBlows#fighting}: after you, or trading blows with you just
 * now) isn't spared, nor is one you've locked on to for a fight. Only the world knows most of that, so a player's own game
 * leaves them all alone and the world has the last word. Your own hands and weapons still hit whatever you hit.
 */
public final class Friendly {
	private Friendly() {
	}

	public static boolean spared(final Entity entity, final Player by) {
		if (entity instanceof Player other) {
			return other != by && (!by.canHarmPlayer(other)
				|| by instanceof ServerPlayer mine && other instanceof ServerPlayer theirs && TeamTime.allied(mine, theirs));
		}
		if (entity instanceof OwnableEntity pet && pet.getOwner() == by) {
			return true;
		}
		if (!(entity instanceof AbstractVillager || entity instanceof Allay || entity instanceof HappyGhast
			|| entity instanceof AbstractGolem && !(entity instanceof Enemy) || entity instanceof OwnableEntity pet && pet.getOwnerReference() != null)) {
			return false;
		}
		return !(entity instanceof LivingEntity living && com.jaymospowers.core.damage.Foes.fighting(by, living)) && !(by instanceof ServerPlayer player && LockOn.target(player) == entity);
	}

	/** Is this out to hurt you or the town: a monster, or someone you're fighting? */
	public static boolean hostile(final Entity entity, final Player by) {
		return entity instanceof LivingEntity living && com.jaymospowers.core.damage.Foes.fighting(by, living);
	}

	/**
	 * Does this fight you without being asked to: a monster (not a neutral one minding its own business, like an enderman, a
	 * zombified piglin or a piglin), or anyone you're fighting? It's all a swarm may pick for itself.
	 */
	public static boolean fights(final Entity entity, final Player by) {
		if (!hostile(entity, by)) {
			return false;
		}
		final boolean neutral = entity instanceof NeutralMob || entity instanceof AbstractPiglin;
		return !neutral || entity instanceof Mob mob && (mob.getTarget() == by || mob.isAggressive()) || by.getLastHurtByMob() == entity;
	}
}
