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

/** Test-only photo shoot of a Solmeri's blows in slow motion, from the side and from your own eyes, then a string clicked calmly. Runs only with PUNCH_SHOTS set. */
@SuppressWarnings("UnstableApiUsage")
public class KinStringShots implements FabricClientGameTest {
	private static final int[] BLOWS = {Fists.LEAD_ELBOW, Fists.REAR_ELBOW, Fists.BACKFIST, Fists.KNEE, Fists.AXE_KICK};
	private static int at;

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
			for (final boolean own : new boolean[] {false, true}) {
				for (final int blow : BLOWS) {
					stage(context, server, own);
					server.runOnServer(s -> {
						final var player = s.getPlayerList().getPlayers().getFirst();
						Swing.press(player);
						final Swing swing = Swing.of(player);
						swing.begin(Style.FIST.moves[blow]);
						swing.paced = 48;
						swing.send();
					});
					for (int frame = 0; frame < 22; frame++) {
						context.waitTicks(1);
						SwingShots.clear(context);
						context.takeScreenshot((own ? "own-" : "side-") + Style.FIST.moves[blow].clip().name().toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", frame));
					}
				}
			}
			KinStrings.testReach = KinStrings.ARM;
			stage(context, server, false);
			for (int frame = 0; frame < 24; frame++) {
				if (frame % 3 == 0) {
					context.getInput().pressKey(options -> options.keyAttack);
				}
				context.waitTicks(1);
				SwingShots.clear(context);
				context.takeScreenshot("side-string-" + String.format(Locale.ROOT, "%02d", frame));
				final int now = frame;
				server.runOnServer(s -> {
					final var player = s.getPlayerList().getPlayers().getFirst();
					final Swing swing = Swing.of(player);
					System.out.println("[kin-shots] " + now + " t" + player.level().getGameTime()
						+ (swing == null ? " none" : " " + swing.state + " beat " + swing.beat + " " + (swing.move == null ? "-" : swing.move.clip()) + " paced " + swing.paced + " rush " + swing.rush));
				});
			}
			FixedCamera.active = false;
			KinStrings.testReach = -1;
			System.out.println("[kin-shots] done");
		}
		throw new IllegalStateException("[kin-shots] all taken, stopping here");
	}

	/** Somewhere clean, a husk ahead. */
	private static void stage(final ClientGameTestContext context, final TestServerContext server, final boolean own) {
		at += 14;
		server.runCommand("clear @a");
		server.runCommand("execute as @a at @s run tp @s " + (at + 0.5) + " ~ 0.5 0 10");
		server.runCommand("execute at @a run summon minecraft:husk ~ ~ ~1.5 {NoAI:1b,Silent:1b,Health:900f,Rotation:[180f,0f],attributes:[{id:\"minecraft:max_health\",base:900.0d},{id:\"minecraft:knockback_resistance\",base:1.0d}]}");
		context.waitTicks(10);
		context.runOnClient(client -> {
			client.options.fov().set(own ? 80 : 60);
			client.options.setCameraType(own ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
			if (!FightModeClient.active()) {
				FightModeClient.engage();
			}
			FixedCamera.active = false;
			if (!own) {
				final double dx = -3.4, dz = 0.7;
				FixedCamera.set(client.player.getX() + dx, client.player.getY() + 1.3, client.player.getZ() + dz, (float)Math.toDegrees(Math.atan2(dx, -dz)), 4.0F);
			}
		});
		context.waitTicks(20);
		SwingShots.clear(context);
	}
}
