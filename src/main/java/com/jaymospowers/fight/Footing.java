package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * How well a body keeps its feet, and what the Solmeri's plates add to a raised guard.
 *
 * <p>Andy (2026-12-27): "i'd also like player knockdowns to happen 80% less", "I was playing as a max rank solmeri and
 * couldnt not get knocked down". Whatever would put a player on the ground asks {@link #falls} once: it does so one time in
 * five of what it did, less for one with Might, and hardly ever for a Solmeri whose plates reach the shoulder. Kitchen's own
 * knocks ask {@link #share} (its {@code LivingRagdolls.addFooting}). Not asked: what isn't a knock (a start's own fall, an
 * execution, passing out, being thrown out of someone's hands).
 */
public final class Footing {
	/** Of the knocks that would floor a player, the share that still do. */
	public static final float FALLS = 0.2F;
	/** What full Might (100) takes off that. */
	static final float MIGHT = 0.5F;
	/** The share of those falls left to a Solmeri, by how far up the arm their plates reach (hands to shoulder). */
	private static final float[] SOLMERI_FALLS = {0.7F, 0.5F, 0.35F, 0.2F, 0.05F};
	/** The share of a blow's strain (stance and stamina) a Solmeri's guard feels, by reach. */
	private static final float[] SOLMERI_STRAIN = {0.75F, 0.65F, 0.55F, 0.45F, 0.35F};
	/** How much further (blocks) a Solmeri's bare forearms meet a blow, by reach. */
	private static final double[] SOLMERI_COVER = {0.08, 0.11, 0.14, 0.17, 0.2};
	/** How much of a blast from the front a raised guard with no shield takes: anyone's, and a Solmeri's by reach. */
	static final float BLAST = 0.2F;
	private static final float[] SOLMERI_BLAST = {0.4F, 0.48F, 0.56F, 0.64F, 0.75F};
	/** A player who kept their feet is only thrown off their stride this long (ticks). */
	public static final int STUMBLE = 8;

	/** Tests: everyone's plates reach this far (set and put back within one tick). */
	static @Nullable Integer testReach;
	/** Tests: every roll floors them, or none does (set and put back within one tick). */
	static @Nullable Boolean testFalls;

	private Footing() {
	}

	/** Whether a knock that would have floored {@code player} every time does now. */
	public static boolean falls(Player player) {
		return falls(player, 1.0F);
	}

	/** Whether a knock that would have floored {@code player} {@code chance} of the time does now. */
	public static boolean falls(Player player, float chance) {
		return testFalls != null ? testFalls : player.getRandom().nextFloat() < chance * FALLS * share(player);
	}

	/** The share of falls left to {@code player} by what they are (1 for an ordinary body). Works on both sides. */
	public static float share(Player player) {
		int reach = reach(player);
		if (com.jaymospowers.mortal.gravitas.WholeGold.on(player)) {
			// (the Solmeri's gold over the whole body: nothing throws them)
			return 0.0F;
		}
		return share(KingdomsCompat.might(player), reach);
	}

	static float share(int might, int reach) {
		return (1.0F - MIGHT * Math.clamp(might, 0, 100) / 100.0F) * (reach < 0 ? 1.0F : SOLMERI_FALLS[reach]);
	}

	/**
	 * How far up the arm {@code body}'s Solmeri plates reach (0 to 4), what a fight has cracked off counted as still there, so
	 * a hard fight doesn't take their footing too; -1 for anyone else.
	 */
	static int reach(LivingEntity body) {
		if (testReach != null) {
			return testReach;
		}
		if (!(KingdomsCompat.call("Gravitas", "steady", new Class<?>[] {LivingEntity.class}, null, body) instanceof Integer steady) || steady < 0) {
			return -1;
		}
		// (in full flow a player's plates run past what is theirs for good: "left" has that)
		int now = KingdomsCompat.call("Gravitas", "left", new Class<?>[] {LivingEntity.class}, null, body) instanceof Integer left ? left : -1;
		return Math.min(Math.max(steady, now), SOLMERI_FALLS.length - 1);
	}

	static float strain(int reach) {
		return reach < 0 ? 1.0F : SOLMERI_STRAIN[reach];
	}

	static double cover(int reach) {
		return reach < 0 ? 0.0 : SOLMERI_COVER[reach];
	}

	static float blast(int reach) {
		return reach < 0 ? BLAST : SOLMERI_BLAST[reach];
	}
}
