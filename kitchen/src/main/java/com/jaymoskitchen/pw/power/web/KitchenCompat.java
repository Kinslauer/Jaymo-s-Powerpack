package com.jaymoskitchen.pw.power.web;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.ragdoll.BodyBlocks;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Powers' bridge to Kitchen, here as direct calls (the freerunning lives in Kitchen itself now). */
public final class KitchenCompat {
	private KitchenCompat() {
	}

	public static boolean vaultableBody(Level level, Entity mover, AABB box) {
		return BodyBlocks.vaultable(level, mover, box);
	}

	public static boolean isCarryingCorpse(Player player) {
		return CorpseEntity.carriedBy(player) != null;
	}

	public static boolean isLimp(Entity entity) {
		return LivingRagdolls.isLimp(entity);
	}
}
