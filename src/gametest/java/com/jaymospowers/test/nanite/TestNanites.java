package com.jaymospowers.test.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

/** Shared test steps: every nanite power starts with absorbing nanites (right-click the item). */
@SuppressWarnings("UnstableApiUsage")
final class TestNanites {
	private TestNanites() {
	}

	/**
	 * The pack ships the nanites differently from Nanotech Body: its keys unbound, most gestures off, and powers opening one
	 * by one with use. These tests film the original's every power, so they set things up as it had them: its keys on its
	 * letters, every gesture on, and every power open.
	 */
	static void asTheOriginal(final ClientGameTestContext context, final TestServerContext server) {
		context.runOnClient(client -> {
			bind(com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_Z);
			bind(com.jaymospowers.client.power.nanite.NanoInput.EMOTE_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_Y);
			bind(com.jaymospowers.client.power.nanite.NanoInput.SCAN_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_K);
			bind(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_N);
			bind(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_M);
			bind(com.jaymospowers.client.power.nanite.NanoInput.MENU_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_I);
			bind(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_LALT);
			bind(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_U);
			net.minecraft.client.KeyMapping.resetMapping();
			for (int bit = 1; bit <= com.jaymospowers.power.nanite.form.Gestures.ALL; bit <<= 1) {
				com.jaymospowers.client.power.nanite.NanoSettings.setGesture(bit, true);
			}
		});
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			player.setAttached(com.jaymospowers.power.nanite.form.NanoOpening.OPENED, com.jaymospowers.power.nanite.form.NanoFeatures.ALL)));
		context.waitTicks(3);
		System.out.println("[nanotech-test] set up as the original: its keys bound, every gesture on, every power open");
	}

	/**
	 * Logs how the body stands as {@code part} starts, then gets it ready: in the pack a player goes down rather than
	 * dying, and a death ends the character, so a part that left the tester down or dead would spoil every part after it.
	 * A dead tester takes a new life (and absorbs nanites again, as a new life has none); a downed one is roused; either
	 * way the part starts at full health.
	 */
	static void status(final ClientGameTestContext context, final TestServerContext server, final String part) {
		final boolean dead = server.computeOnServer(s -> s.getPlayerList().getPlayers().stream().anyMatch(net.minecraft.world.entity.LivingEntity::isDeadOrDying));
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player -> {
			final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
			System.out.printf("[nanotech-test] part %s starts: health %.1f of %.1f, dead %s, downed %s, form %s, absorbed %s, features %s, opened %s%n", part,
				player.getHealth(), player.getMaxHealth(), player.isDeadOrDying(), com.jaymospowers.core.wounds.Downed.isDowned(player), state.form(),
				state.absorbed(), Integer.toBinaryString(state.features()), Integer.toBinaryString(com.jaymospowers.power.nanite.form.NanoOpening.opened(player)));
		}));
		if (dead) {
			context.runOnClient(client -> client.player.respawn());
			context.waitTicks(40);
			context.setScreen(() -> null);
			context.waitTicks(5);
			System.out.println("[nanotech-test] part " + part + ": the tester had died: took a new life");
		}
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player -> {
			if (com.jaymospowers.core.wounds.Downed.isDowned(player) && player.level() instanceof net.minecraft.server.level.ServerLevel level) {
				com.jaymospowers.core.wounds.Downed.rouse(level, player, player.getMaxHealth());
				System.out.println("[nanotech-test] part " + part + ": the tester was down: roused");
			}
			player.setHealth(player.getMaxHealth());
		}));
		final boolean absorbed = server.computeOnServer(s -> s.getPlayerList().getPlayers().stream().allMatch(p -> NanoAttachments.get(p).absorbed()));
		if (!absorbed) {
			absorb(context, server, 40);
			asTheOriginal(context, server);
		}
	}

	private static void bind(final net.minecraft.client.KeyMapping key, final int code) {
		key.setKey(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(code));
	}

	/** Right-clicks them like a player would. */
	static void absorb(final ClientGameTestContext context, final TestServerContext server, final int waitAfter) {
		// (the pack gives no starter nanites, so none are looked for)
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanites");
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(waitAfter);
		final boolean absorbed = context.computeOnClient(client -> NanoAttachments.get(client.player).absorbed());
		System.out.println("[nanotech-test] absorbed after right-click: " + absorbed);
		if (!absorbed) {
			throw new AssertionError("right-clicking the nanites didn't absorb them");
		}
	}
}
