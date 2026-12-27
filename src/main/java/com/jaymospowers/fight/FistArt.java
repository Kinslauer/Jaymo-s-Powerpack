package com.jaymospowers.fight;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * A power's own way of fighting with bare hands: which of {@link Style#FIST}'s strokes its holder throws, and what they do
 * as they land. The core throws them, sweeps them, guards against them and deals their damage, as anyone's.
 */
public interface FistArt {
	/** The stroke {@code player} throws at {@code number} in the string (1 to 4, the last the finisher), steered by {@code direction}; null if this art isn't theirs. */
	@Nullable Move choose(ServerPlayer player, int number, int direction);

	/**
	 * A stroke of {@code player}'s string has begun, chosen for {@code number} and {@code direction} as {@link #choose} was asked.
	 * That may be asked many times and thrown never, so whatever moves an art's string on belongs here.
	 */
	default void thrown(ServerPlayer player, int number, int direction, Move move) {
	}

	/** {@code player}'s {@code move} has hurt {@code target} by {@code damage}. */
	default void landed(ServerPlayer player, LivingEntity target, Move move, float damage, boolean finisher) {
	}

	/** The strokes this art has {@code player} throwing so far ({@link Style#FIST}'s places), for them to set in a string of their own; none if it isn't theirs. */
	default int[] strokes(ServerPlayer player) {
		return new int[0];
	}

	/** {@code player} lets go {@code move}, held past a click ({@link Hold}): how many times its damage it does for this art (1: no difference). */
	default float held(ServerPlayer player, Move move, boolean finisher) {
		return 1.0F;
	}

	List<FistArt> ARTS = new ArrayList<>();

	static void register(FistArt art) {
		ARTS.add(art);
	}

	/** {@link Style#FIST}'s stroke of that place ({@link Fists#ROUNDHOUSE} and the rest; the first six are the punches). */
	static Move stroke(int index) {
		return Style.FIST.moves[index];
	}

	/**
	 * The blows {@code player} may set in their bare hands' string at the Within rack: the three punches, the kicks if they've learnt
	 * Branching, a Solmeri's own, and what their powers' arts throw. {@link Style#FIST}'s places, a punch by its main hand's.
	 */
	static List<Integer> offers(ServerPlayer player) {
		java.util.LinkedHashSet<Integer> all = new java.util.LinkedHashSet<>();
		for (int shape : new int[] {Fists.STRAIGHT, Fists.HOOK, Fists.UPPERCUT}) {
			all.add(Fists.punch(shape, true).index());
		}
		if (FightModules.BOXING && com.jaymospowers.boxing.Boxing.known(player, com.jaymospowers.boxing.Boxing.Style.BRANCHING)) {
			for (int kick : new int[] {Fists.ROUNDHOUSE, Fists.REAR_ROUNDHOUSE, Fists.FRONT_KICK, Fists.SIDE_KICK, Fists.BACK_KICK, Fists.FLYING_SIDE_KICK, Fists.TORNADO_KICK}) {
				all.add(kick);
			}
		}
		for (int stroke : KinStrings.strokes(player)) {
			all.add(stroke);
		}
		for (FistArt art : ARTS) {
			for (int stroke : art.strokes(player)) {
				all.add(stroke < Fists.PUNCHES ? Fists.punch(Fists.shape(stroke), true).index() : stroke);
			}
		}
		return List.copyOf(all);
	}

	static @Nullable Move pick(ServerPlayer player, int number, int direction) {
		for (FistArt art : ARTS) {
			Move move = art.choose(player, number, FightModules.STEERING ? direction : Strings.NONE);
			if (move != null) {
				return move;
			}
		}
		return null;
	}

	static void begun(ServerPlayer player, int number, int direction, Move move) {
		for (FistArt art : ARTS) {
			art.thrown(player, number, FightModules.STEERING ? direction : Strings.NONE, move);
		}
	}

	static float charged(ServerPlayer player, Move move, boolean finisher) {
		float share = 1.0F;
		for (FistArt art : ARTS) {
			share *= art.held(player, move, finisher);
		}
		return share;
	}

	static void land(Swing swing, LivingEntity target, float damage) {
		if (swing.owner instanceof ServerPlayer player && swing.move != null) {
			for (FistArt art : ARTS) {
				art.landed(player, target, swing.move, damage, swing.finisher());
			}
		}
	}
}
