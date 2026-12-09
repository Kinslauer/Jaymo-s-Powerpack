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
		NanoSounds.init();
		NanoPayloads.register();
		NanoServer.init();
		com.jaymospowers.power.nanite.seed.SeedServer.init();
		com.jaymospowers.power.nanite.compat.SkinDeep.init(); // (only does anything with Skin Deep installed too)
		LOG.info("Nanites loaded");
	}
}
