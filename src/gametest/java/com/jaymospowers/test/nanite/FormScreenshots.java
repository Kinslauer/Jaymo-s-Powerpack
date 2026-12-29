package com.jaymospowers.test.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Plays through every form in a real game, using the real controls where possible
 * (double-tap crouch, jumping mid-fall, crouch-walking into a gap), and photographs
 * each change frame by frame. Pictures land in build/run/clientGameTest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class FormScreenshots implements FabricClientGameTest {
	@Override
	public void runTest(final ClientGameTestContext context) {
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			// these check how each power works, so powers are free here (fair-mode energy has its own part: "energy")
			server.runCommand("nanoworld costs off");
			server.runCommand("gamemode survival @a");
			TestNanites.absorb(context, server, 40);
			TestNanites.asTheOriginal(context, server);
			server.runCommand("clear @a");
			context.runOnClient(client -> setHud(client, false));
			camera(context, server, CameraType.THIRD_PERSON_BACK, 3.2);

			blockForms(context, server);
			boat(context, server);
			glider(context, server);
			cushion(context, server);
			squeeze(context, server);
		}
	}

	// ------------------------------------------------------------------ block disguise

	private static void blockForms(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 30 0");
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:netherite_sword");
		context.waitTicks(5);
		// A crafting table two blocks to the player's left, then look at it.
		final BlockPos table = context.computeOnClient(client -> {
			final Vec3 feet = client.player.position();
			final Vec3 left = new Vec3(Math.cos(Math.toRadians(30)), 0, Math.sin(Math.toRadians(30)));
			return BlockPos.containing(feet.add(left.scale(2.0)));
		});
		server.runCommand("setblock " + table.getX() + " " + table.getY() + " " + table.getZ() + " minecraft:crafting_table");
		context.waitTicks(3);
		context.getInput().lookAt(table);
		context.waitTicks(4);
		context.takeScreenshot("10-before-disguise");

		doubleTapCrouch(context);
		clip(context, "clip-block-in", 26);
		context.takeScreenshot("11-disguised-crafting-table");
		report(context, "after double tap at crafting table");

		// Your own view while disguised (no arm; the camera sits low), and the inventory screen.
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.FIRST_PERSON);
		});
		context.waitTicks(4);
		context.takeScreenshot("11b-first-person-as-block");
		context.setScreen(() -> new InventoryScreen(context.computeOnClient(client -> client.player)));
		context.waitTicks(6);
		context.takeScreenshot("11c-inventory-as-block");
		context.setScreen(() -> null);
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		context.waitTicks(4);

		// One quick tap: lock onto the grid.
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(14);
		context.takeScreenshot("12-snapped");

		doubleTapCrouch(context);
		clip(context, "clip-block-out", 26);
		report(context, "after double tap to change back");

		// Now turn away from the table, look down at open grass a couple of blocks ahead, and copy it.
		server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 200 40");
		context.waitTicks(4);
		doubleTapCrouch(context);
		context.waitTicks(25);
		context.takeScreenshot("13-disguised-grass");
		report(context, "after double tap at grass");
		doubleTapCrouch(context);
		context.waitTicks(25);
		server.runCommand("clear @a");
	}

	private static void doubleTapCrouch(final ClientGameTestContext context) {
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyShift);
		// a double tap counts once no third tap follows (crouch spam does nothing)
		context.waitTicks(9);
	}

	// ------------------------------------------------------------------ boat

	private static void boat(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("item replace entity @a armor.head with minecraft:golden_helmet");
		server.runCommand("item replace entity @a armor.chest with minecraft:netherite_chestplate");
		server.runCommand("item replace entity @a armor.legs with minecraft:diamond_leggings");
		server.runCommand("item replace entity @a armor.feet with minecraft:iron_boots");
		server.runCommand("execute as @a at @s run tp @s ~12 ~ ~ 30 22");
		context.waitTicks(5);
		server.runCommand("execute as @a at @s run fill ~-12 ~-2 ~-12 ~12 ~-1 ~12 minecraft:water");
		clip(context, "clip-boat-in", 36);
		context.takeScreenshot("20-boat");
		report(context, "in the pool");

		camera(context, server, CameraType.THIRD_PERSON_FRONT, 3.6);
		server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 30 -24");
		context.waitTicks(6);
		context.takeScreenshot("21-boat-front");
		camera(context, server, CameraType.THIRD_PERSON_BACK, 3.2);
		server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 30 24");
		context.waitTicks(4);
		context.getInput().holdKey(options -> options.keyUp);
		clip(context, "clip-boat-row", 16);
		context.takeScreenshot("22-boat-rowing");
		context.getInput().releaseKey(options -> options.keyUp);
		report(context, "rowing");
		server.runCommand("execute as @a at @s run tp @s ~30 ~ ~");
		context.waitTicks(20);
		server.runCommand("clear @a");
	}

	// ------------------------------------------------------------------ glider

	private static void glider(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("execute as @a at @s run tp @s ~25 ~30 ~ 30 18");
		context.waitTicks(7);
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		clip(context, "clip-glider", 30);
		context.takeScreenshot("30-glider");
		report(context, "gliding");
		camera(context, server, CameraType.THIRD_PERSON_FRONT, 4.0);
		context.takeScreenshot("31-glider-front");
		camera(context, server, CameraType.THIRD_PERSON_BACK, 3.2);
		context.waitFor(client -> client.player.onGround(), 400);
		context.waitTicks(30);
	}

	// ------------------------------------------------------------------ cushion

	private static void cushion(final ClientGameTestContext context, final TestServerContext server) {
		camera(context, server, CameraType.THIRD_PERSON_FRONT, 3.6);
		server.runCommand("execute as @a at @s run tp @s ~ ~9 ~ 30 -28");
		context.waitTicks(3);
		context.waitFor(client -> client.player.onGround(), 200);
		context.takeScreenshot("40-landing");
		clip(context, "clip-cushion", 30);
		report(context, "after landing");
		context.takeScreenshot("41-after-cushion");
		camera(context, server, CameraType.THIRD_PERSON_BACK, 3.2);
	}

	// ------------------------------------------------------------------ squeeze

	private static void squeeze(final ClientGameTestContext context, final TestServerContext server) {
		// Face south, put a glass ceiling one block up in front: a gap too low to crouch through.
		server.runCommand("execute as @a at @s run tp @s ~6 ~ ~ 0 38");
		context.waitTicks(2);
		server.runCommand("execute as @a at @s align xz run tp @s ~0.5 ~ ~0.5 0 38");
		context.waitTicks(4);
		server.runCommand("execute as @a at @s run fill ~-1 ~1 ~1 ~1 ~1 ~5 minecraft:glass");
		context.waitTicks(4);
		context.takeScreenshot("50-gap");
		context.getInput().holdKey(options -> options.keyShift);
		context.getInput().holdKey(options -> options.keyUp);
		clip(context, "clip-squeeze", 50);
		report(context, "crouch-walking into the gap");
		context.getInput().releaseKey(options -> options.keyUp);
		context.takeScreenshot("51-squeezed");
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(40);
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().releaseKey(options -> options.keyUp);
		clip(context, "clip-squeeze-out", 26);
		report(context, "out the other side");
	}

	// ------------------------------------------------------------------ helpers

	private static void clip(final ClientGameTestContext context, final String name, final int frames) {
		for (int frame = 0; frame < frames; frame++) {
			// taking a picture already waits at least one game tick; the log notes exactly when
			ActionScreenshots.snap(context, String.format("%s-%02d", name, frame));
		}
	}

	private static void report(final ClientGameTestContext context, final String when) {
		context.runOnClient(client -> {
			final NanoForm form = NanoAttachments.get(client.player).form();
			System.out.println("[nanotech-test] " + when + ": form=" + form
				+ (form == NanoForm.BLOCK ? " (" + NanoAttachments.get(client.player).block().getBlock().getName().getString() + ")" : "")
				+ " box=" + client.player.getBbWidth() + "x" + client.player.getBbHeight()
				+ " pos=" + client.player.position());
		});
	}

	private static void camera(final ClientGameTestContext context, final TestServerContext server, final CameraType type, final double distance) {
		server.runCommand("execute as @a run attribute @s minecraft:camera_distance base set " + distance);
		context.runOnClient(client -> {
			client.options.fov().set(60);
			client.options.setCameraType(type);
		});
		context.waitTicks(4);
	}

	private static void setHud(final Minecraft client, final boolean visible) {
		if (client.gui.hud.isHidden() == visible) {
			client.gui.hud.toggle();
		}
	}
}
