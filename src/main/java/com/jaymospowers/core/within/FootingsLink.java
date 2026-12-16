package com.jaymospowers.core.within;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * What the Within's editor needs of the Footings stance (Andy's picks, 2026-12-14: four footings, each move ends in one
 * and the next starts from it), which the new string engine keeps. The editor reads and writes it only through this, so
 * it builds without the engine; the engine hands over its side with {@link #connect} as it starts
 * ({@code combat.strings.Footings#init}). Were it ever missing, the editor's Footings page would say the stance is still to come.
 * <p>
 * A footing is a number, in this order (the engine's own): {@link #LEFT_SQUARE}, {@link #LEFT_TURNED},
 * {@link #RIGHT_SQUARE}, {@link #RIGHT_TURNED}. A move's footing change (the move data's {@code footing}: same, switch,
 * turn, both) leads from one to another as {@link #after} says. Moves are picks as {@code combat.StringPicks} keeps them.
 */
public interface FootingsLink {
	int LEFT_SQUARE = 0, LEFT_TURNED = 1, RIGHT_SQUARE = 2, RIGHT_TURNED = 3;
	/** How many footings there are, and the one a fighter starts in. */
	int COUNT = 4, START = RIGHT_SQUARE;
	/** The most moves the editor sends for one footing (the engine keeps at most {@link #maxMoves} of them). */
	int MOST = 4;

	/** Whether {@code player} fights in the Footings stance. Either side. */
	boolean uses(Player player);

	/** {@code player}'s moves for {@code footing} in the string kept as {@code kind}, in order. Either side. */
	List<Integer> moves(Player player, String kind, int footing);

	/** The footing {@code player} stands in. Either side. */
	int current(Player player);

	/** The most moves one footing holds. */
	int maxMoves();

	/** Server: puts {@code player} in the stance, or takes them out of it. */
	void setUses(ServerPlayer player, boolean on);

	/** Server: sets {@code player}'s moves for {@code footing} of {@code kind} (those they may pick, the first {@link #maxMoves}). */
	void setMoves(ServerPlayer player, String kind, int footing, List<Integer> moves);

	/** Server: a step to {@code footing} without a blow; whether they stepped. */
	boolean step(ServerPlayer player, int footing);

	/** Whether {@code footing} has the left foot leading. */
	static boolean leftLead(int footing) {
		return footing == LEFT_SQUARE || footing == LEFT_TURNED;
	}

	/** Whether {@code footing} is turned side-on. */
	static boolean turned(int footing) {
		return footing == LEFT_TURNED || footing == RIGHT_TURNED;
	}

	/** The footing with {@code leftLead} and {@code turned}. */
	static int of(boolean leftLead, boolean turned) {
		return leftLead ? turned ? LEFT_TURNED : LEFT_SQUARE : turned ? RIGHT_TURNED : RIGHT_SQUARE;
	}

	/** The footing a move with the footing change {@code change} leaves you in from {@code footing} (anything unknown: the same). */
	static int after(int footing, String change) {
		return switch (change) {
			case "switch" -> of(!leftLead(footing), turned(footing));
			case "turn" -> of(leftLead(footing), !turned(footing));
			case "both" -> of(!leftLead(footing), !turned(footing));
			default -> footing;
		};
	}

	/** The engine's side, once it has handed it over ({@link #connect}); null until then. */
	static @Nullable FootingsLink get() {
		return Holder.link;
	}

	/** The engine hands over its side of the stance (once, as it starts). */
	static void connect(FootingsLink link) {
		Holder.link = link;
	}

	/** (where the connected side is kept) */
	final class Holder {
		static @Nullable FootingsLink link;

		private Holder() {
		}
	}
}
