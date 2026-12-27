package com.jaymospowers.fight;

import com.jaymospowers.client.fight.FightModeClient;
import com.jaymospowers.test.SwingShots;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/** Test-only photo shoot of a Solmeri's strings, from the side and from your own eyes. Runs only with PUNCH_SHOTS set. */
@SuppressWarnings("UnstableApiUsage")
public class KinStringShots implements FabricClientGameTest {
	@Override
	public void runTest(final ClientGameTestContext context) {
		if (System.getenv("PUNCH_SHOTS") == null) {
			return;
		}
		context.getInput().resizeWindow(480, 360);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("gamemode survival @a");
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
			});
			take(context, server, "side-axe", KinStrings.ARM, false, false);
			take(context, server, "side-knee", KinStrings.FOREARM, false, false);
			take(context, server, "side-left", KinStrings.FOREARM, false, true);
			back = true;
			take(context, server, "side-rush", KinStrings.ARM, false, false);
			back = false;
			take(context, server, "own-axe", KinStrings.ARM, true, false);
			take(context, server, "own-knee", KinStrings.FOREARM, true, false);
			FixedCamera.active = false;
			KinStrings.testReach = -1;
			System.out.println("[kin-shots] done");
		}
	}

	private static boolean back;

	private static void take(final ClientGameTestContext context, final TestServerContext server, final String name, final int reach, final boolean own, final boolean left) {
		KinStrings.testReach = reach;
		server.runCommand("kill @e[type=minecraft:husk]");
		context.waitTicks(25);
		server.runCommand("clear @a");
		server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 10");
		server.runCommand("execute at @a run summon minecraft:husk ~ ~ ~1.6 {NoAI:1b,Silent:1b,Health:900f,Rotation:[180f,0f],attributes:[{id:\"minecraft:max_health\",base:900.0d},{id:\"minecraft:knockback_resistance\",base:1.0d}]}");
		context.runOnClient(client -> {
			client.options.fov().set(own ? 80 : 60);
			client.options.setCameraType(own ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
			if (!FightModeClient.active()) {
				FightModeClient.engage();
			}
			FixedCamera.active = false;
			if (!own) {
				final double dx = -4.0, dz = 0.8;
				FixedCamera.set(client.player.getX() + dx, client.player.getY() + 1.4, client.player.getZ() + dz, (float)Math.toDegrees(Math.atan2(dx, -dz)), 4.0F);
			}
		});
		context.waitTicks(20);
		SwingShots.clear(context);
		if (left) {
			context.getInput().holdKey(options -> options.keyLeft);
		}
		if (back) {
			context.getInput().holdKey(options -> options.keyDown);
		}
		for (int tick = 0; tick < 48; tick++) {
			if (tick % 2 == 0 && tick < 40) {
				context.getInput().pressKey(options -> options.keyAttack);
			}
			context.waitTicks(1);
			SwingShots.clear(context);
			context.takeScreenshot(name + "-" + String.format(Locale.ROOT, "%02d", tick));
			final int frame = tick;
			server.runOnServer(s -> {
				final var player = s.getPlayerList().getPlayers().getFirst();
				final Swing swing = Swing.of(player);
				System.out.println("[kin-shots] " + name + " " + frame + " t" + player.level().getGameTime() + " style " + Fists.style(player) + " hand " + player.getMainHandItem()
					+ (swing == null ? " none" : " " + swing.state + " beat " + swing.beat + " " + (swing.move == null ? "-" : swing.move.clip()) + " paced " + swing.paced + " rush " + swing.rush));
			});
		}
		final String said = server.computeOnServer(s -> {
			final Swing swing = Swing.of(s.getPlayerList().getPlayers().getFirst());
			return swing == null ? "no swing" : swing.state + " " + swing.beat + " " + swing.move;
		});
		System.out.println("[kin-shots] " + name + " " + said);
		if (left) {
			context.getInput().releaseKey(options -> options.keyLeft);
		}
		if (back) {
			context.getInput().releaseKey(options -> options.keyDown);
		}
		context.waitTicks(20);
	}
}
