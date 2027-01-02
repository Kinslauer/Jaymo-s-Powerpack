package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.FightStances;
import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * A top speed for each fight step. Andy (2026-12-18), of a starter foe darting about: "that movement speed should be reserved for
 * the absolute fastest buffed statted npc". His pick r5: no NPC's own moves (running, lunges, rolls, sidesteps, step-in blows,
 * archers' leaps) carry it faster than its {@link FightSkill} step allows: from a green fighter's walk to a master's sprint
 * ({@link #TOP}). A Speed potion or a power raises the cap by the same share ({@link #buff}). Being knocked back,
 * thrown or blown away doesn't count.
 * <ul>
 * <li><b>Where</b> ({@code EntityTopSpeedMixin}): each of a person's ({@link FightStances#person}) own moves on the server, as the
 * game moves it ({@link MoverType#SELF}). The horizontal part of the move is cut to the cap, and its momentum with it.</li>
 * <li><b>Its own moves</b> all start on the ground: a roll, a sidestep, a lunge, a leap or a sprint-jump is cut on the tick it
 * takes off, so it carries no more than the cap through the air.</li>
 * <li><b>Not its own</b> (never cut): anything while it is airborne without having pushed off (thrown, launched, a leap over a gap
 * that the path finder sends it on, already off the ground), struck within its hurt time (knockback, a blast), heaved upward
 * harder than {@link #FLUNG_UP}, riding, in water or lava, or gliding.</li>
 * </ul>
 */
public final class TopSpeeds {
	/** The most a person's own move carries it, by {@link FightSkill} step (blocks a tick): 4, 4.6, 5 and 5.6 blocks a second. */
	static final double[] TOP = {0.2, 0.23, 0.25, 0.28};
	/** The highest step's. */
	public static final double HIGHEST = TOP[TOP.length - 1];
	/** An upward heave past this (blocks a tick) is a launch from outside, never its own (its own hops and jumps stay under). */
	static final double FLUNG_UP = 0.5;
	/** The game's sprint and our NPC sprint top-up ({@link NpcStamina}): a run is what the cap holds back, never a buff. */
	private static final Identifier SPRINT_ID = Identifier.withDefaultNamespace("sprinting"), NPC_SPRINT_ID = JaymosKingdoms.id("npc_sprint");

	private TopSpeeds() {
	}

	/** ({@code EntityTopSpeedMixin}) {@code movement} as {@code entity} may take it this tick: cut to its step's top speed if it's its own. */
	public static Vec3 capped(Entity entity, MoverType type, Vec3 movement) {
		if (type != MoverType.SELF || !(entity instanceof Mob mob) || mob.level().isClientSide() || !mob.onGround() || !FightStances.person(mob)) {
			return movement;
		}
		double h2 = movement.x * movement.x + movement.z * movement.z;
		double least = TOP[0];
		if (h2 <= least * least) {
			return movement;
		}
		if (!mob.isAlive() || mob.hurtTime > 0 || movement.y > FLUNG_UP || mob.isPassenger() || mob.isVehicle() || mob.isInWater()
			|| mob.isInLava() || mob.isFallFlying()) {
			return movement;
		}
		double top = top(mob);
		if (h2 <= top * top) {
			return movement;
		}
		double k = top / Math.sqrt(h2);
		Vec3 v = mob.getDeltaMovement();
		mob.setDeltaMovement(v.x * k, v.y, v.z * k);
		return new Vec3(movement.x * k, movement.y, movement.z * k);
	}

	/** The most {@code mob}'s own move carries it (blocks a tick): its step's, raised by what buffs it; no end to it for one who isn't a person. */
	public static double top(Mob mob) {
		return FightStances.person(mob) ? TOP[Math.clamp(FightSkill.of(mob), 0, TOP.length - 1)] * buff(mob) : Double.MAX_VALUE;
	}

	/**
	 * The share its speed is raised by things that buff it (a Speed potion, a power, a stat), never below 1: each raise on its
	 * movement speed but the sprint's own ({@link #SPRINT_ID}, {@link #NPC_SPRINT_ID}); slows don't lower the cap.
	 */
	static double buff(Mob mob) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return 1.0;
		}
		double base = speed.getBaseValue(), added = 0.0, times = 1.0;
		for (AttributeModifier m : speed.getModifiers()) {
			if (m.amount() <= 0.0 || m.id().equals(SPRINT_ID) || m.id().equals(NPC_SPRINT_ID)) {
				continue;
			}
			switch (m.operation()) {
				case ADD_VALUE -> added += base > 1.0E-6 ? m.amount() / base : 0.0;
				case ADD_MULTIPLIED_BASE -> added += m.amount();
				case ADD_MULTIPLIED_TOTAL -> times *= 1.0 + m.amount();
			}
		}
		return Math.max(1.0, (1.0 + added) * times);
	}
}
