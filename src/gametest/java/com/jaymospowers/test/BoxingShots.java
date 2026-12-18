package com.jaymospowers.test;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.test.nanite.FixedCamera;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Test-only photo shoot of a boxer in third person (Andy's pick, 2026-12-18: "cloud test shots" of the unarmed stance,
 * each punch, the walk and the sprint), for a PR's before and after. Runs only with BOXING_SHOTS set in the environment
 * (any value), in the client game test run: {@code BOXING_SHOTS=1 gradlew runClientGametest}. Screenshots land in
 * build/clientgametest/screenshots, named boxing-[style]-[what]. Fists with no style, then each style of the three:
 * the stance from the side and from ahead, the string's four blows a frame a tick from the side, ten ticks of the walk and
 * of the sprint from the side, the camera keeping pace. The shots for the unarmed animation PR were taken with
 * {@code gametestMods "maven.modrinth:better-combat:8Vyq1h9a"} added to build.gradle for the run only (the server game
 * tests in CI don't want it), a Kitchen jar built from kitchen/, and in the cloud under xvfb-run with mesa's Vulkan
 * drivers (docs/ai-bundle/memory/cloud-playtest-setup.md).
 */
@SuppressWarnings("UnstableApiUsage")
public class BoxingShots implements FabricClientGameTest {
	/** The styles shot, by name ("none": fists with no style); BOXING_SHOTS_STYLES (comma separated) picks some. */
	private static final String[] STYLES = {"none", "ARROW_SLIT", "LONG_GUARD", "BASTION"};
	/** The side camera: this far off to the boxer's left, at this height over the feet. */
	private static final double SIDE = 3.0, HEIGHT = 1.0;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("BOXING_SHOTS") == null) {
			return;
		}
		String picked = System.getenv("BOXING_SHOTS_STYLES");
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("effect give @a minecraft:saturation infinite 10 true");
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				player.setAttached(CombatStance.MODE, true);
				Boxing.grantAll(player);
			});
			// combat mode on as its key turns it on (the client sends it; the server's string throws the punches)
			context.runOnClient(client -> com.jaymospowers.client.combat.FightingClient.toggle());
			context.waitTicks(5);
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.fov().set(60);
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			FixedCamera.holdAttack = true;
			for (String name : STYLES) {
				if (picked != null && !java.util.Arrays.asList(picked.split(",")).contains(name)) {
					continue;
				}
				Boxing.@Nullable Style style = name.equals("none") ? null : Boxing.Style.valueOf(name);
				String tag = "boxing-" + name.toLowerCase(java.util.Locale.ROOT);
				server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 0");
				server.runOnServer(s -> Boxing.use(s.getPlayerList().getPlayers().get(0), style));
				context.waitTicks(20);
				debug(context, tag + " ready");
				side(context);
				context.waitTicks(2);
				context.takeScreenshot(tag + "-stance-side");
				ahead(context);
				context.waitTicks(2);
				context.takeScreenshot(tag + "-stance-ahead");
				side(context);
				context.waitTicks(10);
				for (int blow = 1; blow <= 4; blow++) {
					context.getInput().pressKey(options -> options.keyAttack);
					for (int tick = 1; tick <= 7; tick++) {
						context.waitTick();
						debug(context, tag + " blow" + blow + " t" + tick);
						context.takeScreenshot(tag + "-blow" + blow + "-t" + tick);
					}
					context.waitTicks(3);
				}
				context.waitTicks(10);
				move(context, tag + "-walk", false);
				server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 0");
				context.waitTicks(10);
				move(context, tag + "-sprint", true);
			}
			FixedCamera.active = false;
			FixedCamera.holdAttack = false;
		}
	}

	/** Walks (or sprints) ahead for 20 ticks, the side camera keeping pace, a frame a tick over the last 10. */
	private static void move(ClientGameTestContext context, String tag, boolean sprint) {
		if (sprint) {
			context.getInput().holdKey(options -> options.keySprint);
		}
		context.getInput().holdKey(options -> options.keyUp);
		for (int tick = 1; tick <= 20; tick++) {
			side(context);
			context.waitTick();
			if (tick > 10) {
				context.takeScreenshot(tag + "-t" + (tick - 10));
			}
		}
		context.getInput().releaseKey(options -> options.keyUp);
		if (sprint) {
			context.getInput().releaseKey(options -> options.keySprint);
		}
		context.waitTicks(10);
	}

	/** A line in the log: what the client knows of the boxer now. */
	private static void debug(ClientGameTestContext context, String what) {
		context.runOnClient(client -> {
			var player = player(client);
			System.out.println("[boxing-shots] " + what + ": mode " + CombatStance.on(player) + " style " + Boxing.style(player) + " fists "
				+ Boxing.fists(player) + " look " + player.getAttached(Boxing.LOOK) + " bc " + com.jaymospowers.client.power.wind.CombatAnimCompat.attack(player)
				+ " fiery " + com.jaymospowers.client.combat.FieryCombatClient.clip(player) + " swinging " + player.isSwinging() + " pose " + player.getPose()
				+ " crouch " + player.isCrouching());
		});
	}

	/** The camera off the boxer's left side, level with his chest, looking at him (he faces south, +z). */
	private static void side(ClientGameTestContext context) {
		context.runOnClient(client -> {
			var player = player(client);
			FixedCamera.set(player.getX() + SIDE, player.getY() + HEIGHT, player.getZ(), 90.0F, 5.0F);
		});
	}

	/** The camera ahead of him and off to his left, a three-quarter view of the front. */
	private static void ahead(ClientGameTestContext context) {
		context.runOnClient(client -> {
			var player = player(client);
			FixedCamera.set(player.getX() + 2.1, player.getY() + HEIGHT + 0.2, player.getZ() + 2.1, 135.0F, 8.0F);
		});
	}

	private static net.minecraft.client.player.LocalPlayer player(Minecraft client) {
		return java.util.Objects.requireNonNull(client.player);
	}
}
