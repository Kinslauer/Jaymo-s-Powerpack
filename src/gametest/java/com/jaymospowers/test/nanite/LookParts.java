package com.jaymospowers.test.nanite;

import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;

/**
 * Close-up filming for the 1.2 look work: every tick, from the side and from three-quarters, so each frame can be checked
 * by eye. (NANOTECH_ONLY=lookslip, lookstep.)
 */
@SuppressWarnings("UnstableApiUsage")
final class LookParts {
	private LookParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int SLIP_X = -5000;
	private static final int STEP_X = -5300;
	private static final int HILL_X = -5600;
	private static final int HOLE_X = -5900;
	private static final int BOAT_X = -6200;
	private static final int STRESS_X = -6500;

	private static void clearGround(final TestServerContext server, final int x0, final int r, final int length) {
		for (int z = -10; z <= length; z += 25) {
			final int z1 = Math.min(length, z + 24);
			server.runCommand("fill " + (x0 - r) + " " + (GROUND - 3) + " " + z + " " + (x0 + r) + " " + (GROUND - 1) + " " + z1 + " minecraft:grass_block");
			server.runCommand("fill " + (x0 - r) + " " + GROUND + " " + z + " " + (x0 + r) + " " + (GROUND + 30) + " " + z1 + " minecraft:air");
		}
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("time set 6000");
		server.runCommand("gamerule doDaylightCycle false");
	}

	private static void tp(final TestServerContext server, final double x, final double y, final double z, final float yaw, final float pitch) {
		server.runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
	}

	/** Walks straight on (holding forward, facing {@code yaw}) for {@code ticks}, a frame every tick. */
	private static void walkFilming(final ClientGameTestContext context, final String clip, final float yaw, final int ticks, final boolean sprint) {
		walkFilming(context, clip, yaw, ticks, sprint, null);
	}

	/**
	 * The same, the camera keeping alongside at {@code chase} (x, y, z from the player's feet), looking at the middle of the
	 * body (null: wherever the camera was put).
	 */
	private static void walkFilming(final ClientGameTestContext context, final String clip, final float yaw, final int ticks, final boolean sprint,
		final double[] chase) {
		context.getInput().holdKey(options -> options.keyUp);
		if (sprint) {
			context.getInput().holdKey(options -> options.keySprint);
		}
		for (int t = 0; t < ticks; t++) {
			context.runOnClient(client -> {
				client.player.setYRot(yaw);
				if (chase != null) {
					final double px = client.player.getX();
					final double py = client.player.getY();
					final double pz = client.player.getZ();
					ActionScreenshots.lookFrom(px + chase[0], py + chase[1], pz + chase[2], px, py + 0.9, pz);
				}
			});
			ActionScreenshots.snap(context, String.format("clip-%s-%02d", clip, t));
			if (t % 5 == 0) {
				final int tick = t;
				context.runOnClient(client -> {
					System.out.printf("[nanotech-test] %s %d: pos=%.2f %.2f %.2f %s gaps=%s%n", clip, tick,
						client.player.getX(), client.player.getY() - GROUND, client.player.getZ(),
						com.jaymospowers.client.power.nanite.cloud.CloudRegistry.describe(client.player.getId()),
						gapsInfo(client.player.getId()));
					final long calls = com.jaymospowers.client.power.nanite.cloud.CubeCloud.statCalls;
					if (calls > 0) {
						System.out.printf("[nanotech-perf] %s: a cloud's move took %.0f microseconds on average (%d moves)%n", clip,
							com.jaymospowers.client.power.nanite.cloud.CubeCloud.statNanos / 1000.0 / calls, calls);
					}
					com.jaymospowers.client.power.nanite.cloud.CubeCloud.statNanos = 0;
					com.jaymospowers.client.power.nanite.cloud.CubeCloud.statCalls = 0;
				});
			}
		}
		context.getInput().releaseKey(options -> options.keyUp);
		if (sprint) {
			context.getInput().releaseKey(options -> options.keySprint);
		}
	}

	private static String gapsInfo(final int id) {
		final com.jaymospowers.client.power.nanite.world.GapMap map = com.jaymospowers.client.power.nanite.world.FlowEvents.gaps(id);
		return map == null ? "none" : String.format("axis %d slab %.3f-%.3f open %.2f", map.axis, map.lo, map.hi, map.openShare());
	}

	// ------------------------------------------------------------------ streaming through bars, a fence, a door

	static void slip(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = SLIP_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, bx, 10, 40);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		final String[][] things = {
			{"bars", "minecraft:iron_bars", "3"},
			{"fence", "minecraft:oak_fence", "1"},
			{"door", "door", "2"},
			{"grate", "minecraft:copper_grate", "2"},
		};
		for (String[] thing : things) {
			// one obstacle across z = 6, in a stone wall where it needs one (the door)
			server.runCommand("fill " + (bx - 4) + " " + GROUND + " 0 " + (bx + 4) + " " + (GROUND + 4) + " 12 minecraft:air");
			if (thing[1].equals("door")) {
				server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 2) + " 6 minecraft:stone_bricks");
				server.runCommand("setblock " + bx + " " + GROUND + " 6 minecraft:oak_door[half=lower,facing=south]");
				server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 6 minecraft:oak_door[half=upper,facing=south]");
			} else {
				server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + Integer.parseInt(thing[2]) - 1) + " 6 " + thing[1]);
			}
			context.waitTicks(5);
			// from the side, at the height of the body
			tp(server, x, GROUND, 3.6, 0.0F, 0.0F);
			ActionScreenshots.lookFrom(x + 2.4, GROUND + 1.3, 5.2, x, GROUND + 0.9, 6.3);
			context.waitTicks(15);
			walkFilming(context, "lslip-" + thing[0] + "-side", 0.0F, 40, false);
			// from in front and to one side (the far side of the obstacle), to see the gaps
			tp(server, x, GROUND, 3.6, 0.0F, 0.0F);
			ActionScreenshots.lookFrom(x + 1.9, GROUND + 1.6, 8.9, x, GROUND + 0.9, 6.2);
			context.waitTicks(15);
			walkFilming(context, "lslip-" + thing[0] + "-front", 0.0F, 40, false);
		}
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	// ------------------------------------------------------------------ up steps, up a ledge, off edges

	static void steps(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = STEP_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, bx, 10, 60);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		// a staircase of one-block steps, two blocks deep each (z 6.., up to 4 high), then a flat top, then steps down
		for (int s = 0; s < 4; s++) {
			server.runCommand("fill " + (bx - 2) + " " + GROUND + " " + (6 + 2 * s) + " " + (bx + 2) + " " + (GROUND + s) + " " + 30 + " minecraft:grass_block");
		}
		for (int s = 0; s < 4; s++) {
			server.runCommand("fill " + (bx - 2) + " " + (GROUND + 3 - s) + " " + (24 + 2 * s) + " " + (bx + 2) + " " + (GROUND + 3) + " 30 minecraft:air");
		}
		// (only one block wide, so the side of the stairs doesn't hide the body from the side)
		server.runCommand("fill " + (bx + 1) + " " + GROUND + " 0 " + (bx + 2) + " " + (GROUND + 4) + " 40 minecraft:air");
		server.runCommand("fill " + (bx - 2) + " " + GROUND + " 0 " + (bx - 1) + " " + (GROUND + 4) + " 40 minecraft:air");
		context.waitTicks(5);
		// walking up, from the side and a little above, keeping alongside
		tp(server, x, GROUND, 3.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 3.4, GROUND + 2.0, 4.0, x, GROUND + 0.9, 3.5);
		context.waitTicks(15);
		walkFilming(context, "lstep-up-side", 0.0F, 60, false, new double[] {3.4, 1.5, 0.5});
		// walking up, from behind and above (how you'd see it playing)
		tp(server, x, GROUND, 3.5, 0.0F, 0.0F);
		context.waitTicks(10);
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		walkFilming(context, "lstep-up-back", 0.0F, 60, false);
		// walking up, from the front and to one side: coming up the stairs toward you, keeping ahead
		tp(server, x, GROUND, 3.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 2.0, GROUND + 2.2, 6.2, x, GROUND + 0.9, 3.5);
		context.waitTicks(15);
		walkFilming(context, "lstep-up-front", 0.0F, 45, false, new double[] {2.0, 1.7, 2.7});
		// walking down, from the side and a little above
		tp(server, x, GROUND + 4, 20.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 3.4, GROUND + 5.5, 21.0, x, GROUND + 4.9, 20.5);
		context.waitTicks(15);
		walkFilming(context, "lstep-down-side", 0.0F, 45, false, new double[] {3.4, 1.5, 0.5});
		// running up two-block ledges
		server.runCommand("fill " + (bx - 2) + " " + GROUND + " 0 " + (bx + 2) + " " + (GROUND + 8) + " 60 minecraft:air");
		server.runCommand("fill " + (bx - 2) + " " + GROUND + " 8 " + (bx + 2) + " " + (GROUND + 1) + " 30 minecraft:stone");
		server.runCommand("fill " + (bx - 2) + " " + (GROUND + 2) + " 16 " + (bx + 2) + " " + (GROUND + 3) + " 30 minecraft:stone");
		context.waitTicks(5);
		tp(server, x, GROUND, 2.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 4.6, GROUND + 4.2, 10.0, x, GROUND + 1.8, 12.0);
		context.waitTicks(15);
		walkFilming(context, "lstep-ledge-side", 0.0F, 50, true, new double[] {3.6, 1.6, 0.4});
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	// ------------------------------------------------------------------ up a hill

	/** A hill that rises a block every one to three blocks (how the ground usually goes), walked up and run up. */
	static void hill(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = HILL_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, bx, 10, 70);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		final java.util.Random random = new java.util.Random(7);
		int z = 6;
		int h = 0;
		while (z < 44) {
			final int length = 1 + random.nextInt(3);
			server.runCommand("fill " + (bx - 1) + " " + GROUND + " " + z + " " + (bx + 1) + " " + (GROUND + h) + " " + (z + length - 1)
				+ " minecraft:grass_block");
			z += length;
			h++;
		}
		server.runCommand("fill " + (bx - 1) + " " + GROUND + " " + z + " " + (bx + 1) + " " + (GROUND + h - 1) + " 60 minecraft:grass_block");
		context.waitTicks(5);
		// walking up it, from behind (how you'd see it playing)
		tp(server, x, GROUND, 2.5, 0.0F, 10.0F);
		context.waitTicks(15);
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		walkFilming(context, "lhill-back", 0.0F, 70, false);
		// running up it, from the side and a little above, keeping alongside
		tp(server, x, GROUND, 2.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 4.2, GROUND + 2.6, 2.5, x, GROUND + 0.9, 2.5);
		context.waitTicks(15);
		walkFilming(context, "lhill-side", 0.0F, 50, true, new double[] {4.2, 2.2, 0.0});
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	// ------------------------------------------------------------------ the scout swarm through a hole and through bars

	static void swarmHoles(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = HOLE_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, bx, 8, 40);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		// a stone wall across z = 8 with a one-block hole a block up, and iron bars across z = 18
		server.runCommand("fill " + (bx - 4) + " " + GROUND + " 8 " + (bx + 4) + " " + (GROUND + 4) + " 8 minecraft:stone_bricks");
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 8 minecraft:air");
		server.runCommand("fill " + (bx - 4) + " " + GROUND + " 18 " + (bx + 4) + " " + (GROUND + 3) + " 18 minecraft:iron_bars");
		ActionScreenshots.setFormEverywhere(server, NanoForm.SWARM);
		// each one twice: from in front and above (going in), then from the far side (coming out)
		final String[][] runs = {
			{"hole-in", "5.6", "8", "2.6", "3.4", "-2.2"}, {"hole-out", "5.6", "8", "2.4", "2.3", "2.6"},
			{"bars-in", "15.6", "18", "2.6", "3.4", "-2.2"}, {"bars-out", "15.6", "18", "2.4", "2.3", "2.6"},
		};
		for (String[] run : runs) {
			final double z0 = Double.parseDouble(run[1]);
			final double wall = Double.parseDouble(run[2]);
			tp(server, x, GROUND + 1.2, z0, 0.0F, 0.0F);
			context.waitTicks(20);
			ActionScreenshots.lookFrom(x + Double.parseDouble(run[3]), GROUND + Double.parseDouble(run[4]), wall + 0.5 + Double.parseDouble(run[5]),
				x, GROUND + 1.5, wall + 0.5);
			context.getInput().holdKey(options -> options.keyUp);
			for (int t = 0; t < 24; t++) {
				ActionScreenshots.snap(context, String.format("clip-lswarm-%s-%02d", run[0], t));
				if (t % 5 == 0) {
					final int tick = t;
					context.runOnClient(client -> System.out.printf("[nanotech-test] lswarm-%s %d: pos=%.2f %.2f %.2f %s gaps=%s%n", run[0], tick,
						client.player.getX(), client.player.getY() - GROUND, client.player.getZ(),
						com.jaymospowers.client.power.nanite.cloud.CloudRegistry.describe(client.player.getId()),
						gapsInfo(client.player.getId())));
				}
			}
			context.getInput().releaseKey(options -> options.keyUp);
		}
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	// ------------------------------------------------------------------ the boat on the water

	/** The body as a boat: rowing across a pool, from the side and from behind (the foam it leaves, how it rides the water). */
	static void boat(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = BOAT_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND + 2, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, bx, 12, 50);
		server.runCommand("fill " + (bx - 10) + " " + (GROUND - 3) + " -8 " + (bx + 10) + " " + (GROUND - 1) + " 48 minecraft:water");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		tp(server, x, GROUND - 0.6, 2.5, 0.0F, 15.0F);
		context.waitTicks(60);
		context.runOnClient(client -> System.out.printf("[nanotech-test] lboat: form=%s inWater=%s%n",
			com.jaymospowers.power.nanite.form.NanoAttachments.get(client.player).form(), client.player.isInWater()));
		// rowing along, from the side and a little above, keeping alongside
		walkFilming(context, "lboat-side", 0.0F, 40, false, new double[] {4.0, 1.8, 1.0});
		// rowing on, from behind (how you'd see it)
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		walkFilming(context, "lboat-back", 0.0F, 30, false);
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
	}

	// ------------------------------------------------------------------ the new looks out in the rest of the world

	/** A command in another dimension ("the_nether", "the_end", "overworld"). */
	private static void in(final TestServerContext server, final String dimension, final String command) {
		server.runCommand("execute in minecraft:" + dimension + " run " + command);
	}

	/**
	 * A few steps up and a drop, built of {@code block} in {@code dimension} around (x, y, 0): walked up and off, from
	 * the side; then a block dug with the nano hand and a hard landing on it.
	 */
	private static void course(final ClientGameTestContext context, final TestServerContext server, final String dimension, final String name,
		final int x0, final int y0, final String block) {
		final double x = x0 + 0.5;
		// (load the spot first: building in chunks that aren't there yet does nothing, and you'd fall into the lava)
		in(server, dimension, "forceload add " + (x0 - 8) + " -8 " + (x0 + 8) + " 26");
		context.waitTicks(60);
		in(server, dimension, "fill " + (x0 - 6) + " " + (y0 - 2) + " -6 " + (x0 + 6) + " " + (y0 + 12) + " 24 minecraft:air");
		in(server, dimension, "fill " + (x0 - 6) + " " + (y0 - 2) + " -6 " + (x0 + 6) + " " + (y0 - 1) + " 24 " + block);
		for (int k = 0; k < 3; k++) {
			in(server, dimension, "fill " + (x0 - 1) + " " + y0 + " " + (6 + 2 * k) + " " + (x0 + 1) + " " + (y0 + k) + " 24 " + block);
		}
		in(server, dimension, "tp @a " + x + " " + y0 + " 2.5 0 0");
		context.waitTicks(40);
		server.runCommand("kill @e[type=minecraft:ender_dragon]");
		walkFilming(context, "lstress-" + name + "-steps", 0.0F, 34, false, new double[] {4.0, 2.0, 0.0});
		// dig the block in front with the nano hand
		in(server, dimension, "setblock " + x0 + " " + (y0 + 3) + " 15 " + block);
		in(server, dimension, "tp @a " + x + " " + (y0 + 3) + " 13.6 0 25");
		context.waitTicks(10);
		ActionScreenshots.lookFrom(x + 2.6, y0 + 4.6, 12.4, x, y0 + 3.4, 14.6);
		context.getInput().holdKey(options -> options.keyAttack);
		for (int t = 0; t < 24; t++) {
			ActionScreenshots.snap(context, String.format("clip-lstress-%s-dig-%02d", name, t));
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		// off the top, down the drop on the far side, crouching for a superhero landing
		in(server, dimension, "tp @a " + x + " " + (y0 + 8) + " 20.5 0 0");
		ActionScreenshots.lookFrom(x + 5.0, y0 + 5.5, 20.5, x, y0 + 3.8, 20.5);
		context.getInput().holdKey(options -> options.keyShift);
		for (int t = 0; t < 26; t++) {
			ActionScreenshots.snap(context, String.format("clip-lstress-%s-land-%02d", name, t));
		}
		context.getInput().releaseKey(options -> options.keyShift);
		in(server, dimension, "forceload remove all");
	}

	/** The new looks in the Nether, the End, a dark cave and a forest of leaves. */
	static void stress(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
		server.runCommand("effect give @a minecraft:fire_resistance 600 0 true");
		course(context, server, "the_nether", "nether", 0, 100, "minecraft:netherrack");
		course(context, server, "the_end", "end", 100, 70, "minecraft:end_stone");
		in(server, "overworld", "tp @a " + (STRESS_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		// a dark cave: a stone tunnel with a step up and a step down, lit by two torches
		final int bx = STRESS_X;
		// (above the ground: the world's floor is only a few blocks under it)
		final int y = GROUND + 12;
		server.runCommand("fill " + (bx - 4) + " " + (y - 2) + " -4 " + (bx + 4) + " " + (y + 5) + " 26 minecraft:stone");
		server.runCommand("fill " + (bx - 1) + " " + y + " -2 " + (bx + 1) + " " + (y + 2) + " 24 minecraft:air");
		server.runCommand("fill " + (bx - 1) + " " + y + " 8 " + (bx + 1) + " " + y + " 15 minecraft:stone");
		server.runCommand("fill " + (bx - 1) + " " + (y + 3) + " 8 " + (bx + 1) + " " + (y + 3) + " 15 minecraft:air");
		server.runCommand("setblock " + (bx - 1) + " " + (y + 1) + " 4 minecraft:torch");
		server.runCommand("setblock " + (bx + 1) + " " + (y + 2) + " 12 minecraft:torch");
		server.runCommand("tp @a " + (bx + 0.5) + " " + y + " 0.5 0 0");
		context.waitTicks(40);
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		walkFilming(context, "lstress-cave", 0.0F, 40, false);
		// a forest edge: a hedge of leaves to push through, and a log
		server.runCommand("fill " + (bx - 6) + " " + GROUND + " -4 " + (bx + 6) + " " + (GROUND + 6) + " 30 minecraft:air");
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 1) + " 7 minecraft:oak_leaves[persistent=true]");
		server.runCommand("setblock " + (bx + 2) + " " + GROUND + " 12 minecraft:oak_log");
		server.runCommand("tp @a " + (bx + 0.5) + " " + GROUND + " 2.5 0 0");
		context.waitTicks(30);
		// (the camera behind and above, looking over the hedge: in and out the other side)
		walkFilming(context, "lstress-hedge", 0.0F, 30, false, new double[] {1.4, 2.7, -3.4});
		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	/**
	 * Where the game's memory goes over a long run (not in the full run: NANOTECH_ONLY=memtest): pictures with the
	 * nanite body, the same with the plain look, then a while with no pictures at all, then after a clean-up.
	 */
	static void memtest(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		in(server, "overworld", "tp @a " + (STRESS_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ActionScreenshots.memory("start");
		for (int t = 0; t < 100; t++) {
			ActionScreenshots.snap(context, String.format("mem-nano-%03d", t));
		}
		for (int t = 100; t < 200; t++) {
			ActionScreenshots.snap(context, String.format("mem-nano-%03d", t));
		}
		ActionScreenshots.memory("after 200 pictures with the nanite body");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.enabled = false);
		for (int t = 0; t < 200; t++) {
			ActionScreenshots.snap(context, String.format("mem-plain-%03d", t));
		}
		ActionScreenshots.memory("after 200 pictures with the plain look");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.enabled = true);
		for (int k = 0; k < 6; k++) {
			context.waitTicks(100);
			ActionScreenshots.memory("no pictures, " + (k + 1) * 100 + " ticks");
		}
		context.runOnClient(client -> System.gc());
		context.waitTicks(20);
		ActionScreenshots.memory("after a clean-up");
	}
}
