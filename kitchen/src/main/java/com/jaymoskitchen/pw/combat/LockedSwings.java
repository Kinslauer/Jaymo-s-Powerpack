package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.armory.Lash;
import com.jaymoskitchen.pw.core.LockOn;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-11-27): "i no longer want attacks that are locked on to hit anyone but who is locked on. With the exception
 * of flails and chain axe, as they swing in a wide area regardless. The point of the lock on is to be precise and the
 * swings cover the same arc they do now otherwise."
 *
 * <p>While a player is locked on ({@link LockOn}), a weapon swing only strikes the locked foe: Better Combat's swing,
 * which attacks each thing in its arc one by one, skips everyone else ({@code mixin.LockedSwingMixin} on
 * {@code Player.attack}), and anything else the swing would hurt while it lasts (vanilla's sweep, a cleave off the blow,
 * a spear's stab along its line) is turned away ({@link #allowDamage}). A flail or the chain axe ({@link Lash#isFlail})
 * still hits all it sweeps through. Not locked on, nothing changes. Powers and thrown or shot things are not swings and
 * aren't touched; Kingdoms' Weapon Forms keep to the locked foe on their side ({@code CombatArts.strike}).
 * <p>Andy (Vanilla+, 2026-12-12): "there still seems to be a problem hitting enemies i am not locked onto. I made the change
 * to avoid aggroing your allies in dense combat, but maybe there should be an override for vanilla+". In Vanilla+ (Kitchen's
 * combat only runs there) a locked-on swing also lands on anyone else in its arc that you're fighting ({@link #foe}): a
 * monster, a mob after you, or one you struck or were struck by lately ({@link StrayBlows#fighting}). Everyone else the
 * swing passes through is still spared, as before: villagers, golems and other neutral mobs not after you, pets, mounts and
 * other players.
 */
public final class LockedSwings {
	private LockedSwings() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(LockedSwings::allowDamage);
	}

	/** Whether {@code player}'s swing may strike {@code target}: always when not locked on, else only the locked foe (or any, with a flail). */
	public static boolean strikes(Player player, Entity target) {
		if (!(player instanceof ServerPlayer server)) {
			return true;
		}
		LivingEntity lock = LockOn.target(server);
		// (Vanilla+) out of combat mode the lock is the camera's only: a swing hits as vanilla's does
		if (lock == null || target == lock || wide(player) || !Fights.ours(player)) {
			return true;
		}
		// (the dragon is struck through its parts)
		if (target instanceof EnderDragonPart part) {
			return part.parentMob == lock || part.parentMob != null && foe(server, part.parentMob);
		}
		return target instanceof LivingEntity living && foe(server, living);
	}

	/**
	 * (Vanilla+) Someone besides the locked foe a locked-on swing still lands on: one {@code player} is fighting
	 * ({@link StrayBlows#fighting}), never another player, their own pet or what they ride.
	 */
	static boolean foe(ServerPlayer player, LivingEntity target) {
		if (target instanceof Player || target == player.getVehicle()
			|| target instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwner() == player) {
			return false;
		}
		return StrayBlows.fighting(player, target);
	}

	/** A weapon that sweeps wide whatever the lock: a flail or the chain axe. */
	static boolean wide(Player player) {
		return Lash.isFlail(player.getMainHandItem().getItem());
	}

	/** Anyone but the locked foe hurt by a locked-on player's own swing while it lasts goes unhurt. */
	private static boolean allowDamage(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float amount) {
		return !(source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player && entity != player
			&& Blows.swinging(player) && !strikes(player, entity));
	}
}
