package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * Cold on a nanite body (Andy's pick s3, from Nanotech Body): a snowball (anyone's), a freezing hit, a Stray's arrow or being
 * in powder snow chills it for a moment, and cold nanites can't reshape in a big way: the powers in
 * {@link NanoFeatures#CHILL_STOPS} stop (disguises drop, the arm shield comes down, the thrusters and the swarm cut out to the
 * glider, a tiny body goes back to its own size where there's room), steps up two blocks go back to one, and the soft landing
 * takes in only half a fall. Just being somewhere snowy does nothing: it takes a hit, or the snow.
 *
 * Chills right after another are shorter (so a stack of snowballs can't hold you for ever), and warmth and a jolt end one
 * early: lava or catching fire, Medical Nanites, letting off a kinetic charge, a big fall; water leaves a little. Wild nanites
 * have the same weakness (see wild.NaniteCold).
 */
public final class ChillRules {
	private ChillRules() {
	}

	/** How long a chill lasts (ticks): the first, then each one right after another (back to the first after a while unhit). */
	public static final int[] CHAIN = {50, 30, 20};
	/** How long without a chill before the next one is a full one again (ticks). */
	public static final int CHAIN_RESET = 200;
	/** In powder snow, the chill is kept at least this long (it lasts as long as you're in it, and this long after). */
	public static final int POWDER_SNOW = 20;
	/** Going into water leaves at most this much of a chill (ticks). */
	public static final int WATER_LEFT = 10;
	/** A fall at least this high warms you up altogether; one at least this high takes this much off (ticks). */
	public static final double FALL_CLEARS = 8.0;
	public static final double FALL_SHORTENS = 4.0;
	public static final int FALL_TAKES_OFF = 20;
	/** How much of a fall the soft landing takes in while you're chilled (all of it, otherwise). */
	public static final float CUSHION_SHARE = 0.5F;

	/**
	 * Is this player doing something the cold would stop (in a shape other than their own, other than the glider, the boat and
	 * the legs; tiny; in someone else's skin; blended in; with a decoy out)? Nanite mobs throw snowballs at that.
	 */
	public static boolean reshaped(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed()) {
			return false;
		}
		return switch (state.form()) {
			case HUMAN, GLIDER, BOAT, SAY, LEGS, RISEN -> SizeRules.size(player) != SizeRules.NORMAL || state.mimic().isPresent() || state.blending()
				|| DecoyRules.out(player);
			default -> true;
		};
	}

	/** How long a chill lasts that comes {@code chain} chills into a run (0: the first). */
	public static int length(final int chain) {
		return CHAIN[Math.min(Math.max(chain, 0), CHAIN.length - 1)];
	}

	/** How much of a chill is left after a fall this high (ticks; 0: none). */
	public static int afterFall(final int left, final double fallDistance) {
		if (fallDistance >= FALL_CLEARS) {
			return 0;
		}
		return fallDistance >= FALL_SHORTENS ? Math.max(0, left - FALL_TAKES_OFF) : left;
	}
}
