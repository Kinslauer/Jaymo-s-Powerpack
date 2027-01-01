package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The realms' guns and arrows in the hands of someone down: Jaymo's Powers (its {@code DownedFight}, by reflection) has a
 * downed shooter aim from the floor and asks here for what's Kingdoms' own, the shot itself. Andy (2026-12-27): "downed
 * marksmen or ranged guards should ready their rifle bow or crossbow and fire still, after anywhere from 3 to 8s spent
 * aiming." The same balls, spread, jams, wet powder and pouches as on their feet. Runs only when asked.
 */
public final class DownedGuns {
	/** {@link #fire}'s answers short of a shot: nothing left to shoot, and not yet (a friend in the way, or the glint just given). */
	private static final int NONE_LEFT = -1, NOT_YET = 0;

	private DownedGuns() {
	}

	/** Whether {@code mob} has one of the realms' guns in hand (a crossbow standing in for one is Powers' to shoot). */
	public static boolean holds(Mob mob) {
		ItemStack held = mob.getMainHandItem();
		return !held.isEmpty() && !held.is(Items.CROSSBOW) && mob instanceof PathfinderMob
			&& (Musketoon.is(held) || EarlyGuns.holds(mob) || Pirates.isPistol(held) || Muskets.isMusket(held));
	}

	/** Whether {@code mob} has an arrow for its bow or crossbow: one is spent if so. */
	public static boolean arrow(Mob mob) {
		return MobAmmo.spend(mob, MobAmmo.Kind.ARROWS);
	}

	/** Whether one of {@code mob}'s own stands between it and {@code foe}. */
	public static boolean blocked(ServerLevel level, Mob mob, LivingEntity foe) {
		return ShotSense.friendInLine(level, mob, foe);
	}

	/**
	 * {@code mob}'s aim is good: the red glint of any gun about to go off ({@link MobCombat#aimed}), then the shot. Ticks to
	 * reload if it went, {@link #NOT_YET} or {@link #NONE_LEFT}.
	 */
	public static int fire(ServerLevel level, Mob mob, LivingEntity foe) {
		if (!(mob instanceof PathfinderMob folk)) {
			return NONE_LEFT;
		}
		ItemStack held = mob.getMainHandItem();
		if (!MobAmmo.has(mob, Musketoon.is(held) ? MobAmmo.Kind.BALLS : MobAmmo.Kind.SHOT)) {
			return NONE_LEFT;
		}
		if (ShotSense.friendInLine(level, mob, foe) || !MobCombat.aimed(level, mob, foe)) {
			return NOT_YET;
		}
		if (Musketoon.is(held)) {
			return Musketoon.shoot(level, folk, foe);
		}
		if (EarlyGuns.holds(mob)) {
			return EarlyGuns.shoot(level, folk, foe);
		}
		if (Pirates.isPistol(held)) {
			Pirates.shoot(level, folk, foe);
		} else {
			Muskets.fire(level, folk, foe);
		}
		return FrontierPerks.reload(folk, Muskets.RELOAD) + level.getRandom().nextInt(Muskets.JITTER);
	}
}
