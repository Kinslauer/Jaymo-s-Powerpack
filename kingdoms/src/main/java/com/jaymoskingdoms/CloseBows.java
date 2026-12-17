package com.jaymoskingdoms;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

/**
 * Andy (2026-12-17), sparring a realm's archer who fought him with the bow in hand: "an archer should switch to a secondary
 * weapon if fighting close like this, only one or two bow swipes for distance. as it's primary effective range is medium
 * to far."
 * <p>
 * {@link WeaponSense} already draws a shooter's blade when a foe rushes it, but only on its own step, with a foe it has
 * targeted: a training partner's spar has none, and a fighter whose step another plan takes over never got there, so they
 * clubbed with the bow. This is the rule at the blow itself ({@link MobCombat#plainBlow}, {@link MobCombat#attackTick}),
 * whoever throws it and whatever started the fight:
 * <ul>
 * <li>A person ({@link #person}) with a bow or crossbow in hand (a gun keeps its own rule) swipes with it {@link #FEWEST} to
 * {@link #MOST} times in a close fight, each swipe that lands shoving the foe back ({@link #SHOVE}) to make room.</li>
 * <li>Then its sidearm comes out ({@link WeaponSense#drawBlade}): the best blade it carries, else the belt's; one never given a
 * sidearm (and not a player's recruit) is given its kit's now ({@link Sidearms#issue}). The blow waits for the draw.</li>
 * <li>A close fight is over once it has thrown no blow up close for {@link #CLOSE_TICKS}: the bow goes back to hand when it
 * has no foe ({@link WeaponSense#putBack}); with a foe, {@link WeaponSense} decides as ever.</li>
 * </ul>
 */
public final class CloseBows {
	/** Bow swipes in one close fight before the sidearm comes out: one or two, rolled for each fight. */
	static final int FEWEST = 1, MOST = 2;
	/** How hard a bow swipe that lands shoves its foe back (on top of the blow's own knockback). */
	static final double SHOVE = 0.7;
	/** No blow thrown up close for this long (ticks), the close fight is over. */
	static final int CLOSE_TICKS = 100;
	/** How often (ticks) finished close fights are looked for. */
	static final int LOOK_EVERY = 10;

	private static final class Close {
		int swipes, allowed;
		long last;
	}

	private static final Map<Mob, Close> CLOSE = new WeakHashMap<>();

	private CloseBows() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CloseBows::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> CLOSE.clear());
	}

	/** A bow or a crossbow that is no gun (a musket is a crossbow in the code). */
	static boolean bow(ItemStack stack) {
		return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem && !Sidearms.gun(stack);
	}

	/** One of the people: our folk, MCA's villagers, a pillager (which has its belt axe, {@link Sidearms}). */
	static boolean person(Mob mob) {
		return mob instanceof Folk || mob instanceof Villager || mob instanceof Pillager;
	}

	/**
	 * Called as {@code mob} is about to start a blow at {@code target} in reach: true if it draws its sidearm instead (the
	 * blow waits), false to swing (a bow swipe it has left, or nothing else to fight with).
	 */
	static boolean drawsInstead(ServerLevel level, Mob mob, LivingEntity target, long now) {
		if (!person(mob) || !bow(mob.getMainHandItem())) {
			return false;
		}
		Close close = CLOSE.computeIfAbsent(mob, m -> new Close());
		if (now - close.last > CLOSE_TICKS) {
			close.swipes = 0;
			close.allowed = FEWEST + mob.getRandom().nextInt(MOST - FEWEST + 1);
		}
		close.last = now;
		if (close.swipes < close.allowed) {
			close.swipes++;
			return false;
		}
		return WeaponSense.drawBlade(level, mob, now);
	}

	/** {@code mob}'s blow landed on {@code target}: a bow swipe shoves it back, for room to shoot. */
	static void landed(ServerLevel level, Mob mob, LivingEntity target) {
		if (!person(mob) || !bow(mob.getMainHandItem()) || !target.isAlive()) {
			return;
		}
		target.knockback(SHOVE, mob.getX() - target.getX(), mob.getZ() - target.getZ(), level.damageSources().mobAttack(mob), 0.0F);
		target.needsSync = true;
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.8F, 0.9F);
	}

	/** Whether {@code mob} is in a close fight just now (a blow thrown up close within {@link #CLOSE_TICKS}). */
	static boolean engaged(Mob mob) {
		Close close = CLOSE.get(mob);
		return close != null && mob.level().getGameTime() - close.last <= CLOSE_TICKS;
	}

	private static void tick(MinecraftServer server) {
		if (CLOSE.isEmpty() || server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		Iterator<Map.Entry<Mob, Close>> it = CLOSE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Mob, Close> entry = it.next();
			Mob mob = entry.getKey();
			if (mob.isRemoved() || !mob.isAlive()) {
				it.remove();
				continue;
			}
			if (mob.level().getGameTime() - entry.getValue().last <= CLOSE_TICKS) {
				continue;
			}
			it.remove();
			// (the close fight is over: with no foe the bow goes back to hand; with one, WeaponSense's own step decides)
			if (mob.level() instanceof ServerLevel level && Rulers.target(mob) == null && !Downed.isDowned(mob)) {
				WeaponSense.putBack(level, mob);
			}
		}
	}
}
