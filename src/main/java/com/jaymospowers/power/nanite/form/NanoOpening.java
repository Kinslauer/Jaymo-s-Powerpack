package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The nanite powers open bit by bit (Andy's nanite pick B5): a new host starts with the easy ones ({@link #STARTER}: the
 * scout swarm, the glider, the soft landing, flowing up steps, bare-hand tools, the suit and the legs form; the swarm is the first form,
 * Andy 2026-12-10; the legs form, its rising up and the long punch from the start, Andy's pick u1) and the rest open one at a time, in
 * {@link #ORDER}, after days of use: three days of using the nanites for each, fewer as a Tinkerer's level grows (two from
 * level 10, one from 20). Tock says when one opens and shows how it works ({@link NanoPayloads.TockOrder#OPENED}). Anyone in
 * creative has them all. A power that isn't open yet can't be switched on (see {@code NanoServer.toggle}).
 * Opening every one is "mastering" them: it wakes the Swarm heritage in a Tinkerer (Kingdoms) and lets you upload your stack.
 * <p>Two never open by days of use ({@link #CRISIS}, Andy's nanite suit picks x9 and f1): the four back legs burst out by
 * themselves the first time you're in real danger, and the six-leg rise the second, bigger time ({@link #openByCrisis}).
 */
public final class NanoOpening {
	/** What a new host starts with; and the switches that aren't powers of their own (always open). */
	public static final long STARTER = NanoFeatures.SWARM | NanoFeatures.GLIDER | NanoFeatures.CUSHION | NanoFeatures.FLOW | NanoFeatures.TOOLS | NanoFeatures.SUIT
		| NanoFeatures.LEGS | NanoFeatures.PUNCH;
	public static final long ALWAYS = NanoFeatures.MASTER | NanoFeatures.COPY_NAME | NanoFeatures.LIGHTNING;
	/** Open to every host, but switched off until you switch it on: eating junk (Andy's nanite pick h3). */
	public static final long OFF_AT_FIRST = NanoFeatures.JUNK;
	/** The powers only a crisis opens (never {@link #ORDER}'s days of use). */
	public static final long CRISIS = NanoFeatures.FOUR_LEGS | NanoFeatures.SIX_LEGS;
	/** The rest, in the order they open (the barrage first, where the wall climber was: Andy's pick u1). */
	public static final long[] ORDER = {NanoFeatures.BARRAGE, NanoFeatures.PULL, NanoFeatures.SQUEEZE, NanoFeatures.SLIP, NanoFeatures.ARROWS, NanoFeatures.BRIDGE, NanoFeatures.PLATFORM,
		NanoFeatures.REACH, NanoFeatures.SCAN, NanoFeatures.WALL, NanoFeatures.SWARM_SHOT, NanoFeatures.BLOCK, NanoFeatures.BOAT, NanoFeatures.LAVA_SHELL, NanoFeatures.COCOON, NanoFeatures.LANDING, NanoFeatures.THRUST, NanoFeatures.GRAPPLE,
		NanoFeatures.SAY, NanoFeatures.CHAMELEON, NanoFeatures.KINETIC, NanoFeatures.DECOY, NanoFeatures.MIMIC,
		NanoFeatures.MOB_COPY, NanoFeatures.SIZE, NanoFeatures.SEEDS};
	/** Days of use for each power to open: at most, and at least. */
	static final int DAYS = 3, FEWEST = 1;
	/** A Tinkerer's levels that take a day off. */
	static final int LEVELS_A_DAY = 10;
	static final long DAY_TICKS = 24000L;

	/** The powers open to you (bits); synced to you (the powers page shows which are still to come). Kept through death. */
	public static final AttachmentType<Long> OPENED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "opened"),
		builder -> builder.initializer(() -> STARTER | ALWAYS).persistent(Codec.LONG).copyOnDeath()
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** Days you've used the nanites since the last power opened, and the last day counted. */
	static final AttachmentType<Integer> USED_DAYS = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "used_days"),
		builder -> builder.initializer(() -> 0).persistent(Codec.INT).copyOnDeath());
	static final AttachmentType<Long> LAST_DAY = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "last_used_day"),
		builder -> builder.initializer(() -> -1L).persistent(Codec.LONG).copyOnDeath());

	private NanoOpening() {
	}

	/** The powers open to {@code player} (all of them in creative). */
	public static long opened(final Player player) {
		if (player.isCreative()) {
			return NanoFeatures.ALL | OFF_AT_FIRST;
		}
		// (the starters are always open, also to a host from before one joined them)
		return player.getAttachedOrElse(OPENED, STARTER | ALWAYS) | ALWAYS | STARTER | OFF_AT_FIRST;
	}

	public static boolean open(final Player player, final long bit) {
		return (opened(player) & bit) == bit;
	}

	/** Whether every power is open to {@code player} (their own, not creative's). */
	public static boolean mastered(final Player player) {
		return ((player.getAttachedOrElse(OPENED, STARTER | ALWAYS) | STARTER | ALWAYS) & NanoFeatures.ALL) == NanoFeatures.ALL;
	}

	/** A new host: the starter powers, switched on; everything else waits. */
	public static NanoState fresh(final ServerPlayer player, final NanoState state) {
		player.setAttached(OPENED, STARTER | ALWAYS);
		player.setAttached(USED_DAYS, 0);
		player.removeAttached(LAST_DAY);
		Minerals.fresh(player);
		player.removeAttached(NanoAttachments.UPGRADES); // (a new swarm: what the last one grew went with it)
		return state.withFeatures(STARTER | ALWAYS);
	}

	/** {@code player} used the nanites (a power, a form): a day of use counted, once a day; and maybe a power opens. */
	public static void used(final ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		final long day = player.level().getGameTime() / DAY_TICKS;
		if (player.getAttachedOrElse(LAST_DAY, -1L) == day) {
			return;
		}
		player.setAttached(LAST_DAY, day);
		final int days = player.getAttachedOrElse(USED_DAYS, 0) + 1;
		if (days < daysFor(player)) {
			player.setAttached(USED_DAYS, days);
			return;
		}
		player.setAttached(USED_DAYS, 0);
		openNext(player);
	}

	/** Days of use a power takes to open for {@code player}: fewer for a Tinkerer of higher level. */
	static int daysFor(final ServerPlayer player) {
		int level = 0;
		if (com.jaymospowers.compat.KingdomsCompat.tinkerer(player)) {
			level = com.jaymospowers.compat.KingdomsCompat.call("tinker.MimicBench", "tinkererLevel", new Class<?>[] {ServerPlayer.class}, 0, player)
				instanceof Integer n ? n : 0;
		}
		return Math.max(FEWEST, DAYS - level / LEVELS_A_DAY);
	}

	/**
	 * (Test command {@code /nanites max}) Every power open and switched on, as if mastered: no days of use left to wait, and
	 * the energy pool and mineral store full. A Tinkerer so is "mastered" (Kingdoms then wakes the Swarm heritage in them).
	 */
	public static NanoState openAll(final ServerPlayer player, final NanoState state) {
		player.setAttached(OPENED, NanoFeatures.ALL | ALWAYS);
		player.setAttached(USED_DAYS, 0);
		player.setAttached(Minerals.STORE, Minerals.MOST);
		NanoAttachments.setEnergy(player, EnergyRules.max(player));
		return state.withFeatures(NanoFeatures.ALL);
	}

	/**
	 * A crisis opened {@code bit} ({@link #CRISIS}): it's {@code player}'s from now on, switched on, and Tock shows it as it
	 * shows any power that opens. False if it was open already.
	 */
	public static boolean openByCrisis(final ServerPlayer player, final long bit) {
		final long opened = player.getAttachedOrElse(OPENED, STARTER | ALWAYS) | STARTER;
		if ((opened & bit) == bit) {
			return false;
		}
		player.setAttached(OPENED, opened | bit);
		final NanoState state = NanoAttachments.get(player);
		com.jaymospowers.power.nanite.server.NanoServer.setForm(player, state.withFeatures(state.features() | bit));
		if (player.connection != null) {
			com.jaymospowers.power.nanite.tock.TockMind.opened(player, bit); // (not joined yet: nobody to tell)
		}
		return true;
	}

	/** Opens the next power in {@link #ORDER} for {@code player}, switches it on, and has Tock show them; false if all are open. */
	public static boolean openNext(final ServerPlayer player) {
		final long opened = player.getAttachedOrElse(OPENED, STARTER | ALWAYS) | STARTER;
		for (long bit : ORDER) {
			if ((opened & bit) == 0) {
				player.setAttached(OPENED, opened | bit);
				final NanoState state = NanoAttachments.get(player);
				com.jaymospowers.power.nanite.server.NanoServer.setForm(player, state.withFeatures(state.features() | bit));
				com.jaymospowers.power.nanite.tock.TockMind.opened(player, bit);
				return true;
			}
		}
		return false;
	}
}
