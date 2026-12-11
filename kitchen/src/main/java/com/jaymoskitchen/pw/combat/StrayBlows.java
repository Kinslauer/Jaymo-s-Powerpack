package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.LockOn;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, clip 21-31-06): "i did NOT hit him, i was locked on the gnawer, and he still finished me". A blow of
 * Combo Clash's string strikes everyone in a box in front of you, friend or foe: a villager stood beside the grave gnawer
 * Andy was locked on, each blow caught him too, MCA counted every one as Andy's (a guard's warnings, then the guard set on
 * him) and the guard cut him down.
 * <p>
 * So a player's swing lands only on the one they aim at and on those they are fighting. The one aimed at is the lock's
 * (fight or social), else whoever the crosshair is on. Those being fought: a monster, anything after the player, or that
 * the player struck or was struck by in the last {@link #FIGHTING_TICKS}. Anyone else in the swing's way (a villager, a
 * horse, a pet, a friend) is passed over, so nobody is wronged by a blow you never threw at them. Hitting one on purpose
 * still works: lock on to them, or put the crosshair on them. A wild fish is never passed over: nobody is wronged by it,
 * and it's too small to aim at.
 */
public final class StrayBlows {
	/** How long after the player last struck someone they still count as in the fight with them (ticks). */
	public static final int FIGHTING_TICKS = 200;
	/** How far the crosshair looks for the one aimed at when nothing is locked (blocks). */
	public static final double AIM_REACH = 6.0;

	private StrayBlows() {
	}

	/** Whether {@code player}'s swing should pass over {@code target}: not the one aimed at, and not someone in the fight. */
	public static boolean spared(ServerPlayer player, LivingEntity target) {
		if (target == player || fighting(player, target)) {
			return false;
		}
		if (com.jaymoskitchen.pw.fishing.LiveFish.isFish(target) && !com.jaymoskitchen.pw.core.Carry.isCarried(target)) {
			// (Andy, 2026-12-09: "the catfish is visible but i was unable to hurt it ... the hitbox while it is flopping
			// needs to be hittable") a wild fish or crab wrongs nobody when it's struck, and it's too small and quick to
			// keep under the crosshair: any blow whose swing takes it in lands, swimming or flopping on the bank
			return false;
		}
		return aimed(player) != target;
	}

	/** Whether {@code player} is fighting {@code e}: a monster, anything after them, or that they struck or were struck by lately. */
	public static boolean fighting(Player player, LivingEntity e) {
		if (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player || player.getLastHurtByMob() == e) {
			return true;
		}
		return player.getLastHurtMob() == e && player.tickCount - player.getLastHurtMobTimestamp() < FIGHTING_TICKS;
	}

	/** The one {@code player} aims at: whoever they're locked on, else the first one along the crosshair in reach, or null. */
	public static @Nullable Entity aimed(ServerPlayer player) {
		LivingEntity locked = LockOn.focus(player);
		if (locked != null) {
			return locked;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		// never through a wall: the reach stops at the first block in the way
		double reach = Math.min(AIM_REACH, player.level().clip(new ClipContext(eye, eye.add(look.scale(AIM_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player)).getLocation().distanceTo(eye));
		Vec3 end = eye.add(look.scale(reach));
		AABB box = player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e != player && !e.isSpectator() && e.isPickable() && !(e instanceof OwnableEntity pet && pet.getOwner() == player && !player.isShiftKeyDown()),
			reach * reach);
		return hit == null ? null : hit.getEntity();
	}
}
