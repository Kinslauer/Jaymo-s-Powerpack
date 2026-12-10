package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' body plans: only whether a mob is built like a person (for mobs climbing like people). */
public enum BodyPlan {
	HUMANOID, OTHER;

	public static BodyPlan of(LivingEntity entity) {
		return entity instanceof Player || entity instanceof Zombie || entity instanceof AbstractSkeleton || entity instanceof AbstractIllager
			|| entity instanceof AbstractVillager ? HUMANOID : OTHER;
	}
}
