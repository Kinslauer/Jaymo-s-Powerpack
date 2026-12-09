package com.jaymospowers.test.nanite;

import com.jaymospowers.client.power.nanite.NanoSettings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/**
 * Boots the real game, makes a test world and photographs the cube body from
 * a few angles, with and without armor, plus a vanilla shot to compare against.
 * Screenshots land in build/run/clientGameTest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class CubeBodyScreenshots implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			// these check how each power works, so powers are free here (fair-mode energy has its own part: "energy")
			server.runCommand("nanoworld costs off");
			server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 30 0");
			TestNanites.absorb(context, server, 40);
			TestNanites.asTheOriginal(context, server);
			server.runCommand("clear @a");

			context.runOnClient(client -> setHud(client, false));
			overview(context, server, CameraType.THIRD_PERSON_FRONT);
			context.takeScreenshot("01-front-skin");
			overview(context, server, CameraType.THIRD_PERSON_BACK);
			context.takeScreenshot("02-back-skin");

			closeup(context, server);
			context.takeScreenshot("03-closeup-face");

			server.runCommand("item replace entity @a armor.head with minecraft:golden_helmet");
			server.runCommand("item replace entity @a armor.chest with minecraft:netherite_chestplate");
			server.runCommand("item replace entity @a armor.legs with minecraft:diamond_leggings");
			server.runCommand("item replace entity @a armor.feet with minecraft:iron_boots");
			overview(context, server, CameraType.THIRD_PERSON_FRONT);
			context.takeScreenshot("04-front-armor");
			overview(context, server, CameraType.THIRD_PERSON_BACK);
			context.takeScreenshot("05-back-armor");

			context.runOnClient(client -> NanoSettings.enabled = false);
			overview(context, server, CameraType.THIRD_PERSON_FRONT);
			context.takeScreenshot("06-front-armor-vanilla");
			context.runOnClient(client -> NanoSettings.enabled = true);

			// Walk forward for a moment and photograph mid-stride from behind.
			overview(context, server, CameraType.THIRD_PERSON_BACK);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitTicks(9);
			context.takeScreenshot("07-walking");

			// Short clips for a preview video: walking toward the camera, then standing still up close.
			overview(context, server, CameraType.THIRD_PERSON_FRONT);
			for (int frame = 0; frame < 40; frame++) {
				context.waitTicks(1);
				context.takeScreenshot(String.format("clip-walk-%02d", frame));
			}
			context.getInput().releaseKey(options -> options.keyUp);
			closeup(context, server);
			for (int frame = 0; frame < 40; frame++) {
				context.waitTicks(1);
				context.takeScreenshot(String.format("clip-idle-%02d", frame));
			}

			server.runCommand("clear @a");
			context.runOnClient(client -> {
				setHud(client, true); // the first-person hand is hidden along with the HUD
				client.options.fov().set(70);
				client.options.setCameraType(CameraType.FIRST_PERSON);
			});
			context.waitTicks(10);
			context.takeScreenshot("08-first-person-arm");
		}
	}

	private static void overview(ClientGameTestContext context, TestServerContext server, CameraType camera) {
		server.runCommand("execute as @a run attribute @s minecraft:camera_distance base set 3.2");
		context.runOnClient(client -> {
			client.options.fov().set(60);
			client.options.setCameraType(camera);
		});
		context.waitTicks(8);
	}

	private static void closeup(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("execute as @a run attribute @s minecraft:camera_distance base set 1.6");
		context.runOnClient(client -> {
			client.options.fov().set(40);
			client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		});
		context.waitTicks(8);
	}

	private static void setHud(Minecraft client, boolean visible) {
		if (client.gui.hud.isHidden() == visible) {
			client.gui.hud.toggle();
		}
	}
}
