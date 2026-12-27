package com.jaymospowers.fight;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * How a Solmeri's bare hands string their blows together as the gold climbs (Andy's Solmeri picks, 2026-12-26): from the forearms on
 * the third blow is an elbow and the last a knee, and steered to a side they throw a backfist or an elbow; with the whole arm gold the
 * last is an axe kick, or, stepping back, five straight ones at once. Someone who boxes in a style ({@link Boxing}) keeps that style's
 * string.
 *
 * <p>The blows are the core's own: swept along the elbow, the knee or the leg as they are drawn, stopped by a guard, a wall or a
 * dodge like any punch. They hit as hard as plain fists do for the time they take, so the gold brings reach and choice, not harm.
 */
public final class KinStrings {
	/** How far up the arm the gold must be ({@link GravitasKit#reach}) for the elbows, backfist and knee, and for the axe kick and the rush. */
	static final int FOREARM = 1, ARM = 3;
	/** Their places in {@link Style#kin}. */
	static final int ELBOW_OFF = 0, ELBOW_MAIN = 1, BACKFIST = 2, KNEE = 3, AXE = 4;
	/** A rush: this many punches, each this share of one. */
	static final int RUSH = 5;
	static final float RUSH_HARM = 0.5F;
	/** How much longer than a punch each takes, in {@link Style#kin}'s order. */
	private static final float[] SLOWER = {1.3F, 1.3F, 1.15F, 1.6F, 2.8F};
	/** How much less than a fist's reach past itself an axe kick carries, a leg being long enough, and how much more a knee, a thigh being short (blocks). */
	private static final float FOOT_SHORTER = 0.15F, KNEE_LONGER = 0.25F;
	/** The kicks: the move's tick, how far up the thigh is (90 level ahead) and how far the knee folds back (degrees). */
	private static final float[][] KNEE_KEYS = {{0, 0, 0}, {1.2F, 25, 95}, {2, 62, 118}, {3, 98, 120}, {4, 104, 118}, {5.4F, 45, 70}, {7, 0, 0}},
		AXE_KEYS = {{0, 0, 0}, {1.6F, 60, 70}, {3, 122, 34}, {4.4F, 156, 6}, {5, 138, 2}, {6, 92, 0}, {7, 74, 0}, {8, 64, 0}, {9.4F, 22, 8}, {12, 0, 0}};

	/** (For the tests.) As if the gold came this far on everyone; -1 for how far it really comes. */
	static int testReach = -1;

	private KinStrings() {
	}

	/** The blows, the first of them numbered {@code from}. */
	static Move[] blows(int from) {
		return new Move[] {
			new Move(from + ELBOW_OFF, Motion.ATTACK_07, Motion.RECOVERY_03, 7, 3, 4, 1, 1, 1.3F, 35.0F, 0.45F, true),
			new Move(from + ELBOW_MAIN, Motion.ATTACK_08, Motion.RECOVERY_06, 7, 3, 4, 1, 1, 1.3F, -35.0F, 0.45F, false),
			new Move(from + BACKFIST, Motion.ATTACK_09, Motion.RECOVERY_01, 7, 3, 4, 1, 1, 1.15F, -45.0F, 0.35F, true),
			new Move(from + KNEE, Motion.ATTACK_10, Motion.RECOVERY_02, 7, 3, 4, 1, 1, 1.6F, 0.0F, 0.7F, false),
			new Move(from + AXE, Motion.ATTACK_11, Motion.RECOVERY_02, 12, 6, 4, 1, 1, 2.4F, 0.0F, 0.9F, false)};
	}

	private static int at(@Nullable Move move) {
		Move[] kin = Style.FIST.kin;
		return move == null || kin.length == 0 || move.index() < kin[0].index() || move.index() > kin[kin.length - 1].index() ? -1 : move.index() - kin[0].index();
	}

	/** How far {@code body}'s gold comes, for its string: -1 for anyone who fights some other way. */
	private static int reach(LivingEntity body) {
		if (!(body instanceof Player player) || player.isPassenger() || FightModules.BOXING && Boxing.boxing(player) != null) {
			return -1;
		}
		return testReach >= 0 ? testReach : GravitasKit.has(player) ? GravitasKit.reach(player) : -1;
	}

	/** The blow at {@code number} of a Solmeri's string, steered {@code direction}; null for the plain one ({@link Fists#choose}). */
	static @Nullable Move choose(LivingEntity body, int number, int direction) {
		int reach = reach(body);
		if (reach < FOREARM) {
			return null;
		}
		Move[] kin = Style.FIST.kin;
		if (number == Strings.FINISH) {
			return reach < ARM ? kin[KNEE] : rush(body, number, direction) > 0 ? Fists.punch(Fists.STRAIGHT, false) : kin[AXE];
		}
		boolean steered = FightModules.STEERING;
		if (steered && direction == Strings.A) {
			return kin[BACKFIST];
		}
		if (steered && direction == Strings.D) {
			return kin[number % 2 == 0 ? ELBOW_MAIN : ELBOW_OFF];
		}
		return number == 3 ? kin[ELBOW_OFF] : null;
	}

	/** How many punches the blow at {@code number}, steered {@code direction}, is the first of: {@link #RUSH}, or 0 for no rush. */
	static int rush(LivingEntity body, int number, int direction) {
		return number == Strings.FINISH && FightModules.STEERING && direction == Strings.S && reach(body) >= ARM ? RUSH : 0;
	}

	/** How many times as long as a punch {@code move} takes. */
	static float slower(Move move) {
		int at = at(move);
		return at < 0 ? 1.0F : SLOWER[at];
	}

	static float shorter(Move move) {
		int at = at(move);
		return at == AXE ? FOOT_SHORTER : at == KNEE ? -KNEE_LONGER : 0.0F;
	}

	/** Where the leg of {@code move} is {@code tick} of its own ticks in: how far up the thigh is and how far the knee folds back (degrees); null for a blow of the arms. */
	public static float @Nullable [] kick(Move move, float tick) {
		int at = at(move);
		float[][] keys = at == KNEE ? KNEE_KEYS : at == AXE ? AXE_KEYS : null;
		if (keys == null) {
			return null;
		}
		int i = 0;
		while (i < keys.length - 2 && tick > keys[i + 1][0]) {
			i++;
		}
		float t = Mth.clamp((tick - keys[i][0]) / (keys[i + 1][0] - keys[i][0]), 0.0F, 1.0F);
		return new float[] {Mth.lerp(t, keys[i][1], keys[i + 1][1]), Mth.lerp(t, keys[i][2], keys[i + 1][2])};
	}

	/** After the rig is posed: what {@code move} strikes with, if not a fist, is what the next edge is asked of. */
	static void strike(BodyRig rig, Move move, float tick, int hand) {
		int at = at(move);
		if (at == ELBOW_OFF || at == ELBOW_MAIN) {
			rig.strikeWithElbow(move.off());
		}
		float[] kick = kick(move, tick);
		if (kick != null) {
			rig.kick(move.off() ? hand : -hand, kick[0], kick[1], at == AXE);
		}
	}
}
