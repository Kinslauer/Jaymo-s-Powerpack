package com.jaymospowers.power.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared (both sides) entry point: the synced form state, messages, and the world-side rules. */
public class NaniteBody implements ModInitializer {
	public static final String MOD_ID = "jaymosnanites";
	public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);
	/** Developing and testing (or -Dnanotech.debug=true): gameplay events go in the log plainly. */
	private static final boolean LOUD = net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()
		|| Boolean.getBoolean("nanotech.debug");

	/**
	 * A gameplay event (someone changed size, ran out of energy, sent out a decoy): in the log while developing and
	 * testing, and only at debug level in normal play, so a busy server's log isn't filled with them.
	 */
	public static void event(final String message, final Object... args) {
		if (LOUD) {
			LOG.info(message, args);
		} else {
			LOG.debug(message, args);
		}
	}

	@Override
	public void onInitialize() {
		NanoAttachments.init();
		NanoItems.init();
		com.jaymospowers.power.nanite.block.NanoBlocks.init();
		com.jaymospowers.power.nanite.gadget.ThrownNaniteFoam.init();
		com.jaymospowers.power.nanite.gadget.Gadgets.init();
		com.jaymospowers.power.nanite.chamber.Chambers.init();
		NanoSounds.init();
		NanoPayloads.register();
		NanoServer.init();
		com.jaymospowers.power.nanite.server.BackLegsServer.init();
		com.jaymospowers.power.nanite.server.NaniteDeeds.init();
		com.jaymospowers.power.nanite.server.NanitePairing.init();
		com.jaymospowers.power.nanite.form.Minerals.init();
		com.jaymospowers.power.nanite.form.HeldRules.init();
		com.jaymospowers.power.nanite.form.FlowRules.init();
		com.jaymospowers.power.nanite.seed.SeedServer.init();
		com.jaymospowers.power.nanite.tock.TockMind.init();
		com.jaymospowers.power.nanite.tock.TockWorks.init();
		TockGift.init();
		// nanite mobs (Nanotech Body's): their tricks, nanites jumping mob to mob, eggs, loot and the Nanite Swarm
		com.jaymospowers.power.nanite.mob.NaniteMobs.init();
		com.jaymospowers.power.nanite.camp.NaniteCamps.init();
		// wild nanites: out of falling stars, hunting, taking players and mobs, starving out, rivals of the symbiotes
		com.jaymospowers.power.nanite.wild.WildNanites.init();
		// The Unbound, the scout swarm's ultimate
		com.jaymospowers.power.nanite.unbound.Unbound.init();
		LOG.info("Nanites loaded");
	}

	/**
	 * Nanites at work on {@code player}'s body right now: in a form, suited up, or a nano tool out. A Tinkerer watching (or
	 * working their own swarm) studies the nanite gadgets from it (Kingdoms' MimicStudy, through its PowersCompat).
	 */
	public static boolean atWork(final net.minecraft.world.entity.player.Player player) {
		final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
		return state.absorbed() && (state.form() != com.jaymospowers.power.nanite.form.NanoForm.HUMAN || state.suited()
			|| com.jaymospowers.power.nanite.form.NanoTools.active(player));
	}

	/**
	 * Tock, living in {@code player}, remarks on what they're doing ({@code key}: "bench.build", "bench.study"), now and then.
	 * Jaymo's Kingdoms calls this (its PowersCompat) at the Tinkerer's bench and while studying.
	 */
	public static void tockRemark(final net.minecraft.world.entity.player.Player player, final String key) {
		if (player instanceof net.minecraft.server.level.ServerPlayer server) {
			com.jaymospowers.power.nanite.tock.TockMind.remark(server, key);
		}
	}

	/** Whether every nanite power is open to {@code player} (Andy's pick B4: it wakes the Swarm heritage; Kingdoms reads it). */
	public static boolean mastered(final net.minecraft.world.entity.player.Player player) {
		return NanoAttachments.get(player).absorbed() && com.jaymospowers.power.nanite.form.NanoOpening.mastered(player);
	}

	/**
	 * Whether nanites that came in wild (out of a falling star) are in {@code player}, still wild or settled by the Mad
	 * Tinkerer since (Andy's pick f7: the Swarm way stays): one who dies with them in wakes the Swarm, as a Tinkerer does
	 * (Kingdoms' Swarms, Andy's nanite mob pick s4).
	 */
	public static boolean wild(final net.minecraft.world.entity.player.Player player) {
		return NanoAttachments.get(player).absorbed() && com.jaymospowers.power.nanite.wild.WildNanites.cameWild(player);
	}

	/** Whether Tock (the nanites) lives in {@code player}: they absorbed them. */
	public static boolean hosts(final net.minecraft.world.entity.player.Player player) {
		return NanoAttachments.get(player).absorbed();
	}
}
