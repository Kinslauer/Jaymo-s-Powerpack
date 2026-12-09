package com.jaymospowers.test.nanite;

import java.util.Locale;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.phys.Vec3;

/**
 * The view while slipping through bars, fences, doors, grates and leaves (NANOTECH_ONLY=slipcam): walking through each
 * with the game's own camera, in first person, from behind and from the front, a frame every two ticks, logging where
 * the camera is against your eyes (a third-person camera that suddenly jumps in close shows as a short distance).
 */
@SuppressWarnings("UnstableApiUsage")
final class CameraParts {
	private CameraParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = -7100;

	static void slipCamera(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (X - 8) + " " + (GROUND - 3) + " -4 " + (X + 8) + " " + (GROUND - 1) + " 16 minecraft:grass_block");
		server.runCommand("fill " + (X - 8) + " " + GROUND + " -4 " + (X + 8) + " " + (GROUND + 6) + " 16 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("time set noon");
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, false));
		final String[][] things = {
			{"bars", "minecraft:iron_bars", "3"},
			{"fence", "minecraft:oak_fence", "1"},
			{"door", "door", "2"},
			{"leaves", "minecraft:oak_leaves[persistent=true]", "3"},
			{"grate", "minecraft:copper_grate", "2"},
		};
		final CameraType[] views = {CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT};
		final String[] viewNames = {"first", "back", "front"};
		for (String[] thing : things) {
			server.runCommand("fill " + (X - 4) + " " + GROUND + " 0 " + (X + 4) + " " + (GROUND + 4) + " 12 minecraft:air");
			if (thing[1].equals("door")) {
				server.runCommand("fill " + (X - 3) + " " + GROUND + " 6 " + (X + 3) + " " + (GROUND + 2) + " 6 minecraft:stone_bricks");
				server.runCommand("setblock " + X + " " + GROUND + " 6 minecraft:oak_door[half=lower,facing=south]");
				server.runCommand("setblock " + X + " " + (GROUND + 1) + " 6 minecraft:oak_door[half=upper,facing=south]");
			} else {
				server.runCommand("fill " + (X - 3) + " " + GROUND + " 6 " + (X + 3) + " " + (GROUND + Integer.parseInt(thing[2]) - 1) + " 6 " + thing[1]);
			}
			for (int v = 0; v < views.length; v++) {
				final CameraType view = views[v];
				server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %d %.2f 0 8", X + 0.5, GROUND, 3.4));
				context.runOnClient(client -> client.options.setCameraType(view));
				context.waitTicks(12);
				final String clip = "clip-slipcam-" + thing[0] + "-" + viewNames[v];
				context.getInput().holdKey(options -> options.keyUp);
				for (int frame = 0; frame < 24; frame++) {
					context.runOnClient(client -> client.player.setYRot(0.0F));
					ActionScreenshots.snap(context, String.format("%s-%02d", clip, frame));
					final int f = frame;
					context.runOnClient(client -> {
						final Vec3 camera = client.gameRenderer.mainCamera().position();
						final Vec3 eye = client.player.getEyePosition(1.0F);
						System.out.printf(Locale.ROOT, "[nanotech-test] slipcam: %s %d: player z %.2f, camera %.2f from the eyes (z %.2f, y %.2f), "
								+ "through %s%n", clip, f, client.player.getZ(), camera.distanceTo(eye), camera.z, camera.y - GROUND,
							com.jaymospowers.power.nanite.form.SlipRules.clientThrough());
					});
				}
				context.getInput().releaseKey(options -> options.keyUp);
				context.waitTicks(5);
			}
		}
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, true);
		});
	}
}
