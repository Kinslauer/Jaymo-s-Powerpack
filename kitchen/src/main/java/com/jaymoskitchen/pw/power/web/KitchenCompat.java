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

	public static boolean isRising(Entity entity) {
		return com.jaymoskitchen.ragdoll.GetUp.rising(entity);
	}

	/** A player lying limp (a living ragdoll). */
	public static boolean limp(Entity entity) {
		return entity instanceof Player && LivingRagdolls.isLimp(entity);
	}

	/** A mob lying limp. */
	public static boolean limpMob(Entity entity) {
		return entity instanceof net.minecraft.world.entity.Mob && com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(entity);
	}

	public static void letGoLimp(net.minecraft.world.entity.Mob mob) {
		com.jaymoskitchen.ragdoll.MobRagdolls.letGo(mob);
	}

	public static boolean throwLimp(net.minecraft.world.entity.Mob mob, double vx, double vy, double vz) {
		return com.jaymoskitchen.ragdoll.MobRagdolls.thrown(mob, vx, vy, vz);
	}

	public static void knockLimp(net.minecraft.server.level.ServerPlayer player, double vx, double vy, double vz) {
		LivingRagdolls.knock(player, vx, vy, vz);
	}

	public static boolean knockBackLimp(net.minecraft.world.entity.Mob mob, double vx, double vy, double vz) {
		return com.jaymoskitchen.ragdoll.MobRagdolls.knockedBack(mob, vx, vy, vz);
	}

	public static boolean gripLimp(net.minecraft.world.entity.Mob mob, boolean both, net.minecraft.world.phys.Vec3 right,
		net.minecraft.world.phys.Vec3 left) {
		return com.jaymoskitchen.ragdoll.MobRagdolls.grip(mob, both, right.x, right.y, right.z, left.x, left.y, left.z);
	}

	public static int brawn(Player player) {
		return com.jaymoskitchen.corpse.Hauling.brawn(player);
	}
}
