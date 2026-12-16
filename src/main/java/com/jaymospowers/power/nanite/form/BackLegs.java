package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/**
 * The four legs out of your back (Andy's nanite suit picks, 2026-12-16, after the suit-breakdown video): a step of the legs
 * form (pick x1). In the legs form ({@link NanoForm#LEGS}) one key pours four armoured, pointed legs out of your back
 * ({@link #OUT}): four streams of cubes pour out from between your shoulders, each grows, locks into a solid beam and its tip
 * hardens into a point last, in about half a second, and they run back in the same way (x2, drawn by the client's
 * {@code BackLegsLook}). Risen on the six legs ({@link NanoForm#RISEN}) the six do everything the four do (Andy's note on
 * x1: "the six legs should get everything these get").
 * <p>Out, they (the server side is {@code server.BackLegsServer}):
 * <ul>
 * <li>brace you (x3): knockback, blasts, wind, twisters, currents and drags are held, the points stabbing into the ground, for
 * {@link #BRACE_COST} energy each hold;</li>
 * <li>fight beside you (x4): when you hit a foe, two legs strike it a beat later ({@link #STRIKE_DAMAGE} each), never a friend,
 * a villager or the downed;</li>
 * <li>go all out on the wheel's switch, or when you tell Tock (x5, {@link #ALL_OUT}): each leg picks its own hostile in reach
 * and strikes every {@link #ALL_OUT_EVERY} ticks, draining {@link #ALL_OUT_DRAIN} energy a tick;</li>
 * <li>set you down from any fall, and anyone you carry with you (x6; the legs form already takes every fall);</li>
 * <li>hold attack on a foe in their reach: they take hold of what it holds and pull, a tug the stronger side wins, or drag it
 * to you (x7);</li>
 * <li>hold you on a wall or under a ceiling while you sneak there, both hands free (r2);</li>
 * <li>push you up off the ground after a knock-down in half the time (r3).</li>
 * </ul>
 * They never break (Andy's note on x8, pick f3): past {@link #TOUGHNESS} damage they burst into loose cubes that crawl back
 * to you ({@link #SCATTERED}), gone {@link #SCATTER_TICKS} and paid back in with {@link #RETURN_COST} energy, waiting while
 * the pool is short.
 * <p>They aren't yours at first (x9, f1): the first time you're about to be dragged off something, fall into the void or
 * lava, or are knocked down in a fight, they burst out by themselves and save you, and from then on they're yours
 * ({@link NanoFeatures#FOUR_LEGS}); a second, bigger crisis later opens the six ({@link NanoFeatures#SIX_LEGS}). Only a
 * nanite host has them.
 */
public final class BackLegs {
	// ===== the knobs ================================================================================================
	/** How far the legs reach round you (blocks, from your middle): strikes, the all-out, the tug. */
	public static final double REACH = 4.5;
	/** A leg's blow beside yours (x4) and in the all-out (x5) (health). */
	public static final float STRIKE_DAMAGE = 3.0F;
	/** How long after your blow the two legs strike (ticks): the first, then the second. */
	public static final int STRIKE_AFTER = 4, SECOND_AFTER = 7;
	/** The all-out: each leg strikes this often (ticks), and the drain (energy a tick: 2 a second). */
	public static final int ALL_OUT_EVERY = 10;
	public static final float ALL_OUT_DRAIN = 2.0F / 20.0F;
	/** A hold against a push or a pull (x3): what it costs, and how soon another hold costs again (ticks). */
	public static final float BRACE_COST = 2.0F;
	public static final int BRACE_EVERY = 10;
	/** What the legs take before they burst apart (x8: "as much as a big monster's grip can take"), and how fast they mend. */
	public static final float TOUGHNESS = 40.0F;
	public static final float MEND_PER_TICK = 2.0F / 20.0F;
	/** Hit this recently (ticks), they don't mend. */
	public static final int MEND_AFTER = 100;
	/** Burst apart: how long the cubes take to crawl back (ticks), and what pouring them back in costs (f3). */
	public static final int SCATTER_TICKS = 20 * 20;
	public static final float RETURN_COST = 25.0F;
	/** The tug (x7): how often a held tug pulls (ticks), how many pulls a disarm takes at even strength. */
	public static final int TUG_EVERY = 10, TUG_PULLS = 3;
	/** How long the legs take to pour out or run back in (ticks: about half a second). */
	public static final int POUR_TICKS = 10;

	/** The four are out of your back (in the legs form; while you're risen it waits for you to settle again). Synced to all. */
	public static final AttachmentType<Boolean> OUT = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "back_legs_out"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** The all-out switch (x5). Synced to all, so the legs are drawn picking their own foes. */
	public static final AttachmentType<Boolean> ALL_OUT = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "back_legs_all_out"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Burst apart: the game time the cubes are back (the return waits on the energy after it). Synced to all; kept a log-off. */
	public static final AttachmentType<Long> SCATTERED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "back_legs_scattered"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Hanging on a wall or under a ceiling on the legs (r2): your game says so (movement is yours); synced to all to draw it. */
	public static final AttachmentType<Boolean> HANGING = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "back_legs_hanging"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private BackLegs() {
	}

	/** Loads the attachments (called at start-up). */
	public static void init() {
	}

	/** Whether the four are out of {@code player}'s back right now (both sides): the legs form, opened, switched on, not burst apart. */
	public static boolean four(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && state.form() == NanoForm.LEGS && state.feature(NanoFeatures.FOUR_LEGS) && Boolean.TRUE.equals(player.getAttached(OUT))
			&& !scattered(player);
	}

	/** Whether {@code player}'s legs are out to do the legs' work: the four, or up on the six (which do it all too). */
	public static boolean out(final Player player) {
		return four(player) || NanoArms.out(player) && !scattered(player);
	}

	/** How many legs {@code player} has out: four, six, or none. */
	public static int count(final Player player) {
		return NanoArms.out(player) && !scattered(player) ? 6 : four(player) ? 4 : 0;
	}

	/** Whether {@code player}'s legs are burst apart and crawling back. */
	public static boolean scattered(final Player player) {
		return player.getAttached(SCATTERED) != null;
	}

	/** Whether {@code player} hangs on a wall or under a ceiling on the legs (r2). */
	public static boolean hanging(final Player player) {
		return out(player) && Boolean.TRUE.equals(player.getAttached(HANGING));
	}

	/** Whether the all-out is on (and the legs out to do it). */
	public static boolean allOut(final Player player) {
		return out(player) && Boolean.TRUE.equals(player.getAttached(ALL_OUT));
	}
}
