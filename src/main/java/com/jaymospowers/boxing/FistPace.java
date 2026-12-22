package com.jaymospowers.boxing;

import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * How fast fists go (Andy, 2026-12-18: "i need unarmed combat to be a bit quicker overall and scale with stat ... unarmed
 * punches should swing closer to vanilla's cadence, increasing or decreasing respectively from there"). His picks:
 * <ul>
 * <li>One punch every {@link #SLOWEST} ticks at Finesse 0 down to {@link #QUICKEST} at Finesse 100 (never quicker than
 * two ticks: one to land, one to come home). Finesse alone: a boxing style's level no longer changes the pace. (Andy,
 * 2026-12-22: "can you double the base fist attack speed?": twice the pace of his 12-18 picks, which went seven ticks at
 * Finesse 0 to three at 100, six at 25 and vanilla's five at 50; now three and a half at 25, two and a half at 50.)</li>
 * <li>"armor also decreases speed without might, so boxers have to stay light or be strong": every point of armour and
 * toughness worn past {@link #FREE_ARMOUR} (a full set of leather) makes each punch {@link #PER_ARMOUR} slower, and each
 * point of Might carries {@link #MIGHT_CARRIES} of those points.</li>
 * <li>A punch lands {@link #LAND} of the way through its turn, and the rest is its recovery; a whiff's recovery is
 * {@link #MISS} times that (still no guard or dodge in it, combat.Tempo).</li>
 * <li>Branching's kicks stay {@link Boxing#KICK_PACE} slower (heavy boots slower again), and a gassed fighter goes at
 * half pace ({@link #GASSED}).</li>
 * <li>Each punch's wind is cut by the share the pace went up ({@link #windShare}), so a second of punching costs about what
 * it did; its damage is the same.</li>
 * <li>NPC fist fighters punch at {@link #NPC}, twice vanilla's pace as players' fists are twice theirs (Kingdoms'
 * MobCombat keeps its own FIST_UPSWING and FIST_REST to match).</li>
 * </ul>
 * Who it's for ({@link #fists}): bare fists in combat mode with or without a style, boxing's wrist pieces, and fighting
 * knuckles. A Z Fighter's bare hands are his own art's and keep their pace.
 */
public final class FistPace {
	/** Ticks a punch takes at Finesse 0 and at Finesse 100 (Andy, 2026-12-22: twice as quick as the 7 and 3 of 12-18). */
	public static final float SLOWEST = 3.5F, QUICKEST = 1.5F;
	/** The Finesse taken without Kingdoms (no attributes): three ticks a punch. */
	static final int NO_ATTRIBUTES = 25;
	/** NPCs' punch, start to the next (ticks): twice vanilla's full-strength punch every five (Andy, 2026-12-22). */
	public static final float NPC = 2.5F;
	/** Where in its turn a punch lands (the rest is its recovery). */
	public static final float LAND = 0.4F;
	/** A whiff's recovery, as a share of a landed punch's. */
	public static final float MISS = 2.0F;
	/** Gassed: this many times slower. */
	public static final float GASSED = 2.0F;
	/** Armour and toughness points worn free of any slowing (a full set of leather is seven). */
	public static final int FREE_ARMOUR = 7;
	/** How much slower each armour point past {@link #FREE_ARMOUR} makes a punch (a share of its ticks). */
	public static final float PER_ARMOUR = 0.02F;
	/** The armour points each point of Might carries without slowing. */
	public static final float MIGHT_CARRIES = 0.5F;
	/**
	 * A landed jab's turn in the string before this (ticks, Long Guard level 1): the pace a punch's wind cost
	 * ({@link Boxing#costAt}) was set for.
	 */
	static final float WIND_REFERENCE = 11.0F;

	private FistPace() {
	}

	/** Whether {@code player} fights with fists just now: bare or in fighting knuckles (in combat mode), or in boxing's gear. */
	public static boolean fists(Player player) {
		return Boxing.fists(player);
	}

	/** Ticks one of {@code body}'s punches takes, start to the next: by Finesse, armour, kicks and wind; vanilla's for NPCs. */
	public static float cycle(LivingEntity body) {
		if (!(body instanceof Player player)) {
			return NPC;
		}
		int finesse = KingdomsCompat.finesse(player);
		float ticks = Mth.lerp(Mth.clamp((finesse < 0 ? NO_ATTRIBUTES : finesse) / 100.0F, 0.0F, 1.0F), SLOWEST, QUICKEST);
		ticks *= armour(player);
		if (Boxing.style(player) == Boxing.Style.BRANCHING && Boxing.boxing(player)) {
			// (Branching) kicks recover slower, and slower again in heavy boots
			ticks *= Boxing.KICK_PACE * (Boxing.heavyBoots(player) ? Boxing.BOOTS_PACE : 1.0F);
		}
		return Boxing.gassed(player) ? ticks * GASSED : ticks;
	}

	/** How much slower {@code player}'s armour makes a punch (1: not at all): what's worn past the free share and their Might. */
	public static float armour(Player player) {
		if (player.isCreative()) {
			return 1.0F;
		}
		int might = Math.max(0, KingdomsCompat.might(player));
		float over = com.jaymospowers.core.Carry.armourWeight(player) - FREE_ARMOUR - might * MIGHT_CARRIES;
		return 1.0F + Math.max(0.0F, over) * PER_ARMOUR;
	}

	/** Ticks from a punch's start to its landing, of a turn {@code ticks} long (the rest, at least one, is its recovery). */
	public static int impact(int ticks) {
		return Mth.clamp(Math.round(ticks * LAND), 1, Math.max(1, ticks - 1));
	}

	/** The share of a punch's wind it costs at {@code player}'s pace, so a second of punching costs about what it did. */
	public static float windShare(Player player) {
		return Math.min(1.0F, cycle(player) / WIND_REFERENCE);
	}

	/** A bare-handed NPC's punch, start to the next (ticks; Kingdoms' MobCombat keeps its own to match). */
	public static float npcTicks() {
		return NPC;
	}
}
