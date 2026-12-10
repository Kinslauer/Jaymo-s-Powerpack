package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * Giant and tiny: spread your cubes out into a see-through giant two and a half times as tall, or pack them into a mini
 * you not half as tall. You stay that size while gliding, splashing down, climbing, on thrusters and on the grapple;
 * any other form brings you back to your own size first (see keepsSize). A giant or a tiny you swims rather than
 * turning into a boat.
 *
 * A giant takes longer strides, steps straight up a block, jumps higher, reaches farther, lands bigger falls safely and
 * hits harder. A tiny you is slower, and fits where you couldn't.
 */
public final class SizeRules {
	private SizeRules() {
	}

	public static final int NORMAL = 0;
	public static final int GIANT = 1;
	public static final int TINY = 2;

	/** How big each size is (times your height). */
	public static float scale(final int size) {
		return switch (size) {
			case GIANT -> 2.5F;
			case TINY -> 0.4F;
			default -> 1.0F;
		};
	}

	/**
	 * The forms you can be a giant (or tiny) in: the ones that keep your own box (gliding, the cushion's splash,
	 * climbing, thrusters, the grapple), and the ball (a giant rolls up into a boulder, a tiny you into a marble).
	 * Any other form has a shape of its own (or builds something a set number of blocks across) and brings you back
	 * to your own size first.
	 */
	public static boolean keepsSize(final NanoForm form) {
		return switch (form) {
			case HUMAN, GLIDER, CUSHION, LEGS, RISEN, THRUST, GRAPPLE -> true;
			default -> false;
		};
	}

	/** Ticks to grow or shrink all the way. */
	public static final int CHANGE_TICKS = 12;

	/** The size this player is (or is changing to). */
	public static int size(final Player player) {
		return NanoAttachments.size(player);
	}

	/** The size's name in the player's language (on their computer). */
	public static String label(final int size) {
		return switch (size) {
			case GIANT -> com.jaymospowers.power.nanite.Txt.s("size.giant", "Giant");
			case TINY -> com.jaymospowers.power.nanite.Txt.s("size.tiny", "Tiny");
			default -> com.jaymospowers.power.nanite.Txt.s("size.own", "Your own size");
		};
	}

	public static String name(final int size) {
		return switch (size) {
			case GIANT -> "Giant";
			case TINY -> "Tiny";
			default -> "Your own size";
		};
	}
}
