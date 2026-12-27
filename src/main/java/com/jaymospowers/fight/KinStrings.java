package com.jaymospowers.fight;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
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
	/** A rush: this many punches, each this share of one. */
	static final int RUSH = 5;
	static final float RUSH_HARM = 0.5F;
	/** What an elbow and a backfist hit with, in punches, and how many times a punch's ticks they take: the same, so neither beats plain fists. */
	static final float ELBOW_DAMAGE = 1.3F, BACKFIST_DAMAGE = 1.15F;

	/** How long after a blow's rest a Solmeri's string is still going (ticks): a punch is over in three or four, and a calm hand clicks slower. */
	private static final int WAITS = 8;
	/** Whose string is waiting for the next click: how many blows into it, and since when. */
	private static final Map<Player, int[]> KEPT = new WeakHashMap<>();

	/** (For the tests.) As if the gold came this far on everyone; -1 for how far it really comes. */
	static int testReach = -1;

	private KinStrings() {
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
		if (number == Strings.FINISH) {
			return reach < ARM ? stroke(Fists.KNEE) : rush(body, number, direction) > 0 ? Fists.punch(Fists.STRAIGHT, false) : stroke(Fists.AXE_KICK);
		}
		boolean steered = FightModules.STEERING;
		if (steered && direction == Strings.A) {
			return stroke(Fists.BACKFIST);
		}
		if (steered && direction == Strings.D) {
			return stroke(number % 2 == 0 ? Fists.REAR_ELBOW : Fists.LEAD_ELBOW);
		}
		return number == 3 ? stroke(Fists.LEAD_ELBOW) : null;
	}

	/** {@code swing}'s rest is over with no click: a Solmeri's string waits a moment for one. */
	static void keep(Swing swing) {
		if (swing.owner instanceof Player player && swing.style == Style.FIST && !swing.recoil && swing.beat > 0 && swing.beat < Strings.last(player)
			&& FightModules.STRINGS && reach(player) >= FOREARM) {
			KEPT.put(player, new int[] {swing.beat, player.tickCount});
		}
	}

	/** How many blows into a string {@code body} still is as it begins to strike, 0 for a new one. */
	static int kept(LivingEntity body) {
		int[] kept = body instanceof Player player ? KEPT.remove(player) : null;
		return kept != null && body.tickCount - kept[1] <= WAITS && body.tickCount >= kept[1] && reach(body) >= FOREARM ? kept[0] : 0;
	}

	/** The blows {@code body}'s gold gives them, to set in a string of their own. */
	static int[] strokes(LivingEntity body) {
		int reach = reach(body);
		return reach < FOREARM ? new int[0] : reach < ARM ? new int[] {Fists.LEAD_ELBOW, Fists.REAR_ELBOW, Fists.BACKFIST, Fists.KNEE}
			: new int[] {Fists.LEAD_ELBOW, Fists.REAR_ELBOW, Fists.BACKFIST, Fists.KNEE, Fists.AXE_KICK};
	}

	private static Move stroke(int index) {
		return FistArt.stroke(index);
	}

	/** How many punches the blow at {@code number}, steered {@code direction}, is the first of: {@link #RUSH}, or 0 for no rush. */
	static int rush(LivingEntity body, int number, int direction) {
		return number == Strings.FINISH && FightModules.STEERING && FightModules.STRINGS && direction == Strings.S && reach(body) >= ARM
			&& (!(body instanceof ServerPlayer player) || Fists.picked(player, number, direction) == null && FistArt.pick(player, number, direction) == null) ? RUSH : 0;
	}

	/** Whether {@code move} strikes with the elbow. */
	static boolean elbow(Move move) {
		return move.index() == Fists.LEAD_ELBOW || move.index() == Fists.REAR_ELBOW;
	}

	/** How many times a punch's ticks {@code move}, not a kick, takes. */
	static float slowness(Move move) {
		return elbow(move) ? ELBOW_DAMAGE : move.index() == Fists.BACKFIST ? BACKFIST_DAMAGE : 1.0F;
	}
}
