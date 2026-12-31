package com.jaymoskingdoms;

import com.jaymoskingdoms.Temperaments.Temperament;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What folk make of the ] wheel's gestures from Jaymo's Powers (Andy's picks, 2026-12-03), from {@link Hearing#emote}:
 * <ul>
 * <li><b>Snap</b> ({@link #snapped}): your tamed animals within {@link #SNAP_RANGE} that aren't sitting come to you.</li>
 * <li><b>Cheer</b> ({@link #cheered}): heads turn; townsfolk at a festival ({@link Festivals#going}) warm to you, once a
 * day, and may cheer back.</li>
 * <li><b>Bow</b> ({@link #bowed}): to whoever you face within {@link #BOW_RANGE}. A ruler thinks better of you (their realm's
 * reputation {@link #BOW_REP} and respect), anyone else a little; once a day for each. The proud like it most.</li>
 * <li><b>Laugh</b> ({@link #laughed}): a hothead near who sees it ({@link #LAUGH_RANGE}) may take it as aimed at them and
 * pick a fight ({@link Retaliation#provoked}), one in {@link #HOTHEAD_ODDS}. Your companions don't.</li>
 * </ul>
 */
public final class Manners {
	static final double SNAP_RANGE = 24.0, CHEER_RANGE = 16.0, BOW_RANGE = 6.0, LAUGH_RANGE = 10.0;
	/** How square on you must face someone to bow to them (the cosine of the angle off your look). */
	static final double BOW_FACING = 0.85;
	static final int BOW_REP = 2, BOW_RESPECT = 4, BOW_PROUD_RESPECT = 3, CHEER_WARMTH = 2, HOTHEAD_ODDS = 4;
	static final int LOOK_TICKS = 60, SAY_ODDS = 3, BOW_LINES = 4, RULER_LINES = 4, CHEER_LINES = 4, HOTHEAD_LINES = 4;
	static final int SAY_COLOUR = 0xE8DCC0;
	static final double SAY_RANGE = 14.0;
	static final long DAY = 24000L;

	/** "player|who|what" → the day it last counted. */
	private static final Map<String, Long> COUNTED = new HashMap<>();

	private Manners() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> COUNTED.clear());
	}

	/** Once a day for each pair and gesture: true the first time today. */
	private static boolean firstToday(ServerPlayer player, LivingEntity who, String what) {
		long day = player.level().getGameTime() / DAY;
		Long was = COUNTED.put(player.getUUID() + "|" + who.getUUID() + "|" + what, day);
		if (COUNTED.size() > 4096) {
			COUNTED.entrySet().removeIf(e -> e.getValue() < day);
		}
		return was == null || was != day;
	}

	private static void say(ServerLevel level, LivingEntity who, String key, int lines) {
		Speech.say(level, who, Component.translatable(key + "." + level.getRandom().nextInt(lines)), SAY_COLOUR, SAY_RANGE);
	}

	/** Snap: your pets come. */
	public static void snapped(ServerPlayer player) {
		callPets(player, SNAP_RANGE);
	}

	/** {@code player}'s own tamed animals within {@code range} that aren't sitting, leashed or ridden come to them. */
	static void callPets(ServerPlayer player, double range) {
		for (TamableAnimal pet : player.level().getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(range),
			p -> p.isAlive() && p.isTame() && p.isOwnedBy(player) && !p.isOrderedToSit() && !p.isLeashed() && !p.isPassenger()
				&& p.distanceToSqr(player) < range * range)) {
			pet.getNavigation().moveTo(player, 1.2);
		}
	}

	/** Cheer: heads turn; festival-goers warm to you. */
	public static void cheered(ServerPlayer player) {
		ServerLevel level = player.level();
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CHEER_RANGE),
			v -> v.isAlive() && !v.isSleeping() && v.distanceToSqr(player) <= CHEER_RANGE * CHEER_RANGE && v.hasLineOfSight(player))) {
			v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), LOOK_TICKS);
			if (Festivals.going(v) && firstToday(player, v, "cheer")) {
				Bearings.move(v, player, 0, 0, CHEER_WARMTH);
				McaCompat.hearts(v, player, 1);
				if (level.getRandom().nextInt(SAY_ODDS) == 0) {
					say(level, v, "gesture.jaymoskingdoms.cheer", CHEER_LINES);
				}
			}
		}
	}

	/** Bow: to whoever {@code player} faces. */
	public static void bowed(ServerPlayer player) {
		ServerLevel level = player.level();
		Mob to = faced(player);
		if (to == null) {
			return;
		}
		to.getLookControl().setLookAt(player);
		if (to instanceof Villager v) {
			v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), LOOK_TICKS);
		}
		if (!firstToday(player, to, "bow")) {
			return;
		}
		boolean proud = Temperaments.of(to) == Temperament.PROUD;
		if (Rulers.is(to)) {
			Faction f = Theft.lawAt(level, to.blockPosition());
			if (f != null) {
				Reputation.change(player, f, BOW_REP);
			}
			Bearings.move(to, player, 0, BOW_RESPECT + (proud ? BOW_PROUD_RESPECT : 0), 1);
			say(level, to, "gesture.jaymoskingdoms.bow.ruler", RULER_LINES);
		} else {
			Bearings.move(to, player, 0, 1 + (proud ? BOW_PROUD_RESPECT : 0), 1);
			if (level.getRandom().nextInt(SAY_ODDS) == 0 || proud) {
				say(level, to, "gesture.jaymoskingdoms.bow", BOW_LINES);
			}
		}
	}

	/** The humanoid {@code player} faces most squarely within {@link #BOW_RANGE}, in sight; or null. */
	private static @Nullable Mob faced(ServerPlayer player) {
		Vec3 eyes = player.getEyePosition(), look = player.getLookAngle();
		Mob best = null;
		double bestDot = BOW_FACING;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(BOW_RANGE),
			m -> m.isAlive() && !m.isNoAi() && Temperaments.humanoid(m) && m.distanceToSqr(player) <= BOW_RANGE * BOW_RANGE)) {
			Vec3 to = m.getEyePosition().subtract(eyes).normalize();
			double dot = to.dot(look);
			if (dot > bestDot && player.hasLineOfSight(m)) {
				bestDot = dot;
				best = m;
			}
		}
		return best;
	}

	/** Laugh: a hothead near may take it badly. */
	public static void laughed(ServerPlayer player) {
		ServerLevel level = player.level();
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LAUGH_RANGE),
			m -> m.isAlive() && !m.isNoAi() && m.distanceToSqr(player) <= LAUGH_RANGE * LAUGH_RANGE && Temperaments.of(m) == Temperament.HOTHEADED
				&& !Followers.takesOrders(m, player) && m.hasLineOfSight(player) && !Downed.isDowned(m))) {
			if (level.getRandom().nextInt(HOTHEAD_ODDS) != 0) {
				continue;
			}
			if (Retaliation.provoked(player, level, m)) {
				say(level, m, "gesture.jaymoskingdoms.laugh.hothead", HOTHEAD_LINES);
				// (one at a time)
				return;
			}
		}
	}
}
