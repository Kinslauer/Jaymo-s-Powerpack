package com.jaymospowers.test.nanite;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;

/**
 * The 1.1 movement changes, tested and filmed: form changes that flow (no burst), the soft landing, streaming through
 * bars, fences, doors and leaves, the faster ball and its big bounces, and the freer bridge.
 * (Each is its own part: NANOTECH_ONLY=seamless, slip, ball2, bridge2.)
 */
@SuppressWarnings("UnstableApiUsage")
final class MovementParts {
	private MovementParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int SEAM_X = -3200;
	private static final int SLIP_X = -3500;
	private static final int BALL2_X = -3800;
	private static final int BRIDGE2_X = -4100;

	/** A flat, empty, lit stretch of ground: x from x0-r to x0+r, z from -10 to {@code length}. */
	private static void clearGround(final TestServerContext server, final int x0, final int r, final int length) {
		for (int z = -10; z <= length; z += 25) {
			final int z1 = Math.min(length, z + 24);
			server.runCommand("fill " + (x0 - r) + " " + (GROUND - 3) + " " + z + " " + (x0 + r) + " " + (GROUND - 1) + " " + z1 + " minecraft:grass_block");
			server.runCommand("fill " + (x0 - r) + " " + GROUND + " " + z + " " + (x0 + r) + " " + (GROUND + 30) + " " + z1 + " minecraft:air");
		}
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("time set 6000");
	}

	private static void tp(final TestServerContext server, final double x, final double y, final double z, final float yaw, final float pitch) {
		server.runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
	}

	// ------------------------------------------------------------------ form changes that flow, and the soft landing

	static void seamless(final ClientGameTestContext context, final TestServerContext server) {
		final double x = SEAM_X + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, SEAM_X, 12, 40);
		context.waitTicks(10);
		ActionScreenshots.lookFrom(x + 4.5, GROUND + 1.6, 3.5, x, GROUND + 0.9, 0.5);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
		// each change, every tick for 14 ticks: there should be no burst, the body flows into the next shape
		final NanoForm[][] changes = {{NanoForm.BALL, NanoForm.HUMAN}, {NanoForm.SWARM, NanoForm.HUMAN}, {NanoForm.SQUEEZE, NanoForm.HUMAN}};
		for (NanoForm[] change : changes) {
			for (NanoForm to : change) {
				// (squeezing only lasts while you hold crouch: with room to stand, letting go stands you back up)
				if (to == NanoForm.SQUEEZE) {
					context.getInput().holdKey(options -> options.keyShift);
					context.waitTicks(2);
				} else {
					context.getInput().releaseKey(options -> options.keyShift);
				}
				ActionScreenshots.setFormEverywhere(server, to);
				for (int frame = 0; frame < 14; frame++) {
					ActionScreenshots.snap(context, String.format("clip-seam-%s-%02d", to.name().toLowerCase(java.util.Locale.ROOT), frame));
				}
				context.waitTicks(12);
			}
		}
		context.getInput().releaseKey(options -> options.keyShift);
		// the climber: a wall to grab
		server.runCommand("fill " + (SEAM_X - 3) + " " + GROUND + " 2 " + (SEAM_X + 3) + " " + (GROUND + 6) + " 2 minecraft:stone_bricks");
		// (right up against the wall: the climber needs a wall to hold on to, or it lets go at once)
		tp(server, x, GROUND, 1.68, 0.0F, 0.0F);
		// (from the open side of the wall, where the climber is: the other side only shows the wall)
		ActionScreenshots.lookFrom(x + 3.2, GROUND + 1.8, -2.4, x, GROUND + 1.0, 1.6);
		context.waitTicks(10);
		ActionScreenshots.setFormEverywhere(server, NanoForm.CLIMB);
		for (int frame = 0; frame < 14; frame++) {
			ActionScreenshots.snap(context, String.format("clip-seam-climb-%02d", frame));
		}
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		for (int frame = 0; frame < 14; frame++) {
			ActionScreenshots.snap(context, String.format("clip-seam-unclimb-%02d", frame));
		}
		server.runCommand("fill " + (SEAM_X - 3) + " " + GROUND + " 2 " + (SEAM_X + 3) + " " + (GROUND + 6) + " 2 minecraft:air");

		// the soft landing: a 9-block drop, filmed from the side; the form should stay the same all the way
		tp(server, x, GROUND + 9, 0.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 5.5, GROUND + 2.0, 0.5, x, GROUND + 1.0, 0.5);
		final StringBuilder forms = new StringBuilder();
		final float[] health = {0.0F};
		boolean landed = false;
		for (int t = 0; t < 70; t++) {
			final NanoForm now = ActionScreenshots.formNow(server);
			if (forms.length() == 0 || !forms.toString().endsWith(now.name())) {
				forms.append(forms.length() == 0 ? "" : " > ").append(now.name());
			}
			final boolean[] onGround = {false};
			context.runOnClient(client -> {
				onGround[0] = client.player.onGround();
				health[0] = client.player.getHealth();
			});
			if (onGround[0] && t > 3) {
				landed = true;
			}
			if (landed || t % 3 == 0) {
				ActionScreenshots.snap(context, String.format("clip-seam-land-%02d", t));
			} else {
				context.waitTick();
			}
		}
		System.out.printf("[nanotech-test] seamless: a 9-block drop with the cushion: forms %s, health %.1f%n", forms, health[0]);

		// the soft landing while running on: a 6-block drop off a ledge, holding forward the whole time
		server.runCommand("fill " + (SEAM_X - 2) + " " + GROUND + " 0 " + (SEAM_X + 2) + " " + (GROUND + 5) + " 8 minecraft:stone");
		tp(server, x, GROUND + 6, 1.5, 0.0F, 10.0F);
		ActionScreenshots.lookFrom(x + 7.0, GROUND + 3.0, 10.0, x, GROUND + 2.0, 10.0);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		final double[] speedAfter = {0.0};
		final double[] zAt = {0.0, 0.0};
		for (int t = 0; t < 45; t++) {
			final int tick = t;
			context.runOnClient(client -> {
				if (tick == 20) {
					zAt[0] = client.player.getZ();
				}
				if (tick == 40) {
					zAt[1] = client.player.getZ();
				}
				speedAfter[0] = client.player.getDeltaMovement().horizontalDistance() * 20.0;
			});
			ActionScreenshots.snap(context, String.format("clip-seam-runoff-%02d", t));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		System.out.printf("[nanotech-test] seamless: ran off a 6-block ledge: kept running at %.1f blocks a second after landing"
			+ " (covered %.1f blocks in the second after), form %s%n", speedAfter[0], zAt[1] - zAt[0], ActionScreenshots.formNow(server));
		ActionScreenshots.playerCamera(context);
	}

	// ------------------------------------------------------------------ streaming through bars, fences, doors, leaves

	static void slip(final ClientGameTestContext context, final TestServerContext server) {
		final double x = SLIP_X + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, SLIP_X, 10, 60);
		// a course straight down z: bars, a fence, an oak door (holes) in a wall, a bush, a spruce door (no holes) in a wall
		final int bx = SLIP_X;
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 5 " + (bx + 3) + " " + (GROUND + 2) + " 5 minecraft:iron_bars");
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 10 " + (bx + 3) + " " + GROUND + " 10 minecraft:oak_fence");
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 15 " + (bx + 3) + " " + (GROUND + 3) + " 15 minecraft:stone_bricks");
		server.runCommand("setblock " + bx + " " + GROUND + " 15 minecraft:oak_door[half=lower,facing=south]");
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 15 minecraft:oak_door[half=upper,facing=south]");
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 20 " + (bx + 3) + " " + (GROUND + 1) + " 21 minecraft:oak_leaves[persistent=true]");
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 26 " + (bx + 3) + " " + (GROUND + 3) + " 26 minecraft:stone_bricks");
		server.runCommand("setblock " + bx + " " + GROUND + " 26 minecraft:spruce_door[half=lower,facing=south]");
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 26 minecraft:spruce_door[half=upper,facing=south]");
		context.waitTicks(10);
		ActionScreenshots.lookFrom(x + 6.0, GROUND + 2.2, 9.0, x, GROUND + 1.0, 11.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		final String[] names = {"iron bars (z=5)", "an oak fence (z=10)", "an oak door, holes in it (z=15)", "leaves (z=20-21)",
			"a spruce door, no holes (z=26)"};
		final double[] at = {5.0, 10.0, 15.0, 21.5, 26.0};
		final int[] passed = {-1, -1, -1, -1, -1};
		context.getInput().holdKey(options -> options.keyUp);
		double lastZ = 0.0;
		for (int t = 0; t < 260; t++) {
			final double[] z = {0.0};
			context.runOnClient(client -> {
				client.player.setYRot(0.0F);
				z[0] = client.player.getZ();
			});
			for (int k = 0; k < at.length; k++) {
				if (passed[k] < 0 && z[0] - 0.3 > at[k] + 0.2) {
					passed[k] = t;
				}
			}
			lastZ = z[0];
			if (t % 2 == 0 && t < 200) {
				ActionScreenshots.snap(context, String.format("clip-slip-%03d", t / 2));
			} else {
				context.waitTick();
			}
		}
		context.getInput().releaseKey(options -> options.keyUp);
		for (int k = 0; k < at.length; k++) {
			System.out.printf("[nanotech-test] slip: walking straight on: %s: %s%n", names[k],
				passed[k] >= 0 ? String.format("through after %.1f s", passed[k] / 20.0) : "stopped there");
		}
		System.out.printf("[nanotech-test] slip: ended at z=%.2f%n", lastZ);

		// brushing along a fence at an angle doesn't take you through it
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 0 " + (bx + 3) + " " + (GROUND + 3) + " 60 minecraft:air");
		server.runCommand("fill " + (bx + 2) + " " + GROUND + " 0 " + (bx + 2) + " " + GROUND + " 20 minecraft:oak_fence");
		tp(server, x, GROUND, 1.5, -20.0F, 0.0F);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 60; t++) {
			context.runOnClient(client -> client.player.setYRot(-20.0F));
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.runOnClient(client -> System.out.printf("[nanotech-test] slip: walking along a fence at an angle: still on this side? %s (x=%.2f, fence at %d)%n",
			client.player.getX() < bx + 2.4, client.player.getX(), bx + 2));

		// sinking: crouch still on a trapdoor over a pit, then on a floor of leaves
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 0 " + (bx + 3) + " " + (GROUND + 3) + " 60 minecraft:air");
		server.runCommand("fill " + (bx - 1) + " " + (GROUND - 3) + " 30 " + (bx + 1) + " " + (GROUND - 1) + " 32 minecraft:air");
		server.runCommand("setblock " + bx + " " + (GROUND - 1) + " 31 minecraft:oak_trapdoor[half=top,open=false]");
		tp(server, x, GROUND, 31.5, 0.0F, 30.0F);
		context.waitTicks(20);
		final double[] y = {0.0};
		context.runOnClient(client -> y[0] = client.player.getY() - GROUND);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(30);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] slip: crouched still on a trapdoor over a pit: from y=%.2f to y=%.2f%n",
			y[0], client.player.getY() - GROUND));
		// standing on it without crouching holds you up
		tp(server, x, GROUND, 31.5, 0.0F, 30.0F);
		context.waitTicks(30);
		context.runOnClient(client -> System.out.printf("[nanotech-test] slip: just standing on the trapdoor: y=%.2f%n", client.player.getY() - GROUND));
		// a floor of leaves
		server.runCommand("fill " + (bx - 1) + " " + (GROUND - 1) + " 30 " + (bx + 1) + " " + (GROUND - 1) + " 32 minecraft:oak_leaves[persistent=true]");
		tp(server, x, GROUND, 31.5, 0.0F, 30.0F);
		context.waitTicks(20);
		context.runOnClient(client -> y[0] = client.player.getY() - GROUND);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(30);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] slip: crouched still on leaves over a pit: from y=%.2f to y=%.2f%n",
			y[0], client.player.getY() - GROUND));

		// a close look at going through bars, for the video
		server.runCommand("fill " + (bx - 3) + " " + (GROUND - 3) + " 28 " + (bx + 3) + " " + (GROUND - 1) + " 34 minecraft:grass_block");
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 2) + " 6 minecraft:iron_bars");
		tp(server, x, GROUND, 3.5, 0.0F, 0.0F);
		ActionScreenshots.lookFrom(x + 2.6, GROUND + 1.5, 6.0, x, GROUND + 1.0, 6.0);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 40; frame++) {
			context.runOnClient(client -> client.player.setYRot(0.0F));
			ActionScreenshots.snap(context, String.format("clip-slip-bars-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		ActionScreenshots.playerCamera(context);
	}

	// ------------------------------------------------------------------ the ball: faster, steers, big bounces

	static void ball2(final ClientGameTestContext context, final TestServerContext server) {
		final double x = BALL2_X + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, BALL2_X, 25, 120);
		context.waitTicks(10);
		ActionScreenshots.setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(15);
		// top speed on the flat, and how quickly it gets there
		context.getInput().holdKey(options -> options.keyUp);
		double top = 0.0;
		int toEight = -1;
		for (int t = 0; t < 80; t++) {
			final double[] speed = {0.0};
			context.runOnClient(client -> {
				client.player.setYRot(0.0F);
				speed[0] = client.player.getDeltaMovement().horizontalDistance() * 20.0;
			});
			top = Math.max(top, speed[0]);
			if (toEight < 0 && speed[0] >= 8.0) {
				toEight = t;
			}
			context.waitTick();
		}
		// steering: turn the camera 90 degrees and see how long the roll takes to follow
		int turned = -1;
		for (int t = 0; t < 60; t++) {
			final double[] heading = {0.0};
			context.runOnClient(client -> {
				client.player.setYRot(90.0F);
				heading[0] = Math.toDegrees(Math.atan2(-client.player.getDeltaMovement().x, client.player.getDeltaMovement().z));
			});
			if (turned < 0 && Math.abs(net.minecraft.util.Mth.wrapDegrees(heading[0] - 90.0)) < 15.0) {
				turned = t;
			}
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyUp);
		System.out.printf("[nanotech-test] ball2: top speed %.1f blocks a second (8 a second after %.2f s); a quarter turn followed in %s%n",
			top, toEight / 20.0, turned >= 0 ? String.format("%.2f s", turned / 20.0) : "more than 3 s");

		// pumped bounces: hold jump and log the top of each bounce
		tp(server, x, GROUND, 60.5, 0.0F, 0.0F);
		context.waitTicks(20);
		ActionScreenshots.lookFrom(x + 26.0, GROUND + 10.0, 60.5, x, GROUND + 10.0, 60.5);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.getInput().holdKey(options -> options.keyJump);
		final StringBuilder tops = new StringBuilder();
		double best = 0.0;
		double rising = 0.0;
		double lastY = 0.0;
		boolean up = false;
		for (int t = 0; t < 320; t++) {
			final double[] y = {0.0};
			context.runOnClient(client -> y[0] = client.player.getY() - GROUND);
			if (y[0] > lastY) {
				up = true;
				rising = y[0];
			} else if (up && y[0] < lastY) {
				up = false;
				tops.append(String.format(" %.1f", rising));
				best = Math.max(best, rising);
			}
			lastY = y[0];
			if (t % 3 == 0) {
				ActionScreenshots.snap(context, String.format("clip-ball2-bounce-%03d", t / 3));
			} else {
				context.waitTick();
			}
		}
		context.getInput().releaseKey(options -> options.keyJump);
		System.out.printf("[nanotech-test] ball2: holding jump, the tops of the bounces (blocks):%s; highest %.1f%n", tops, best);
		// let it settle (no more pumping): bounces die down
		context.waitTicks(160);
		context.runOnClient(client -> System.out.printf("[nanotech-test] ball2: let go of jump: after 8 s at y=%.2f, on the ground %s, health %.1f%n",
			client.player.getY() - GROUND, client.player.onGround(), client.player.getHealth()));
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		ActionScreenshots.playerCamera(context);
	}

	// ------------------------------------------------------------------ the bridge: aimed, sloped, over water, shared

	private static int naniteBlocks(final TestServerContext server, final int x0, final int r) {
		final int[] count = {0};
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(x0 - r, GROUND - 4, -10, x0 + r, GROUND + 20, 60)) {
				if (s.overworld().getBlockState(pos).is(com.jaymospowers.power.nanite.block.NanoBlocks.NANITE)) {
					count[0]++;
				}
			}
		});
		return count[0];
	}

	private static int waterBlocks(final TestServerContext server, final int x0, final int r) {
		final int[] count = {0};
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(x0 - r, GROUND - 4, -10, x0 + r, GROUND + 2, 60)) {
				if (s.overworld().getFluidState(pos).isSource()) {
					count[0]++;
				}
			}
		});
		return count[0];
	}

	private static void pressBridge(final ClientGameTestContext context) {
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.BRIDGE)));
	}

	static void bridge2(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = BRIDGE2_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		clearGround(server, bx, 14, 60);
		context.waitTicks(10);

		// 1. up to a ledge: a platform 5 blocks up, starting 8 blocks away; look at its top and press the key
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 9 " + (bx + 3) + " " + (GROUND + 4) + " 14 minecraft:stone");
		server.runCommand("fill " + (bx - 3) + " " + (GROUND + 4) + " 9 " + (bx + 3) + " " + (GROUND + 4) + " 14 minecraft:grass_block");
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(10);
		context.runOnClient(client -> {
			final double dx = 0.0;
			final double dy = GROUND + 5.0 - (client.player.getEyeY());
			final double dz = 10.5 - client.player.getZ();
			client.player.setYRot(0.0F);
			client.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
		});
		context.waitTicks(2);
		pressBridge(context);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] bridge2: aimed at a ledge 5 up and 9 away: form %s, %d bridge blocks%n",
			ActionScreenshots.formNow(server), naniteBlocks(server, bx, 14));
		ActionScreenshots.lookFrom(x + 8.0, GROUND + 4.0, 4.0, x, GROUND + 2.0, 5.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ActionScreenshots.snap(context, "bridge2-ramp");
		// walk up it
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 50; frame++) {
			context.runOnClient(client -> client.player.setYRot(0.0F));
			ActionScreenshots.snap(context, String.format("clip-bridge2-ramp-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);
		context.runOnClient(client -> System.out.printf("[nanotech-test] bridge2: walked up the ramp: y=%.2f z=%.2f%n",
			client.player.getY() - GROUND, client.player.getZ()));
		System.out.printf("[nanotech-test] bridge2: after stepping off at the top: form %s, %d bridge blocks left%n",
			ActionScreenshots.formNow(server), naniteBlocks(server, bx, 14));
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 9 " + (bx + 3) + " " + (GROUND + 4) + " 14 minecraft:air");

		// 2. over water: a pond 9 blocks across, level with the ground
		server.runCommand("fill " + (bx - 4) + " " + (GROUND - 2) + " 4 " + (bx + 4) + " " + (GROUND - 1) + " 12 minecraft:water");
		context.waitTicks(10);
		final int water = waterBlocks(server, bx, 14);
		tp(server, x, GROUND, 2.5, 0.0F, 20.0F);
		context.waitTicks(10);
		pressBridge(context);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] bridge2: over a pond (%d water blocks): form %s, %d bridge blocks, water now %d%n", water,
			ActionScreenshots.formNow(server), naniteBlocks(server, bx, 14), waterBlocks(server, bx, 14));
		ActionScreenshots.lookFrom(x + 7.0, GROUND + 3.0, 8.0, x, GROUND, 8.0);
		ActionScreenshots.snap(context, "bridge2-pond");
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 40; frame++) {
			context.runOnClient(client -> client.player.setYRot(0.0F));
			ActionScreenshots.snap(context, String.format("clip-bridge2-pond-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);
		System.out.printf("[nanotech-test] bridge2: across the pond: z=%s, form %s, %d bridge blocks left, water back to %d%n",
			context.computeOnClient(client -> String.format("%.2f", client.player.getZ())), ActionScreenshots.formNow(server),
			naniteBlocks(server, bx, 14), waterBlocks(server, bx, 14));

		// 3. shared: a pig left standing on it keeps it up after you've stepped off; once it's gone, the bridge follows
		tp(server, x, GROUND, 2.5, 0.0F, 20.0F);
		context.waitTicks(10);
		pressBridge(context);
		context.waitTicks(10);
		server.runCommand("summon minecraft:pig " + x + " " + GROUND + " 8.5 {NoAI:1b,Tags:[\"nanopig\"]}");
		context.waitTicks(5);
		tp(server, x, GROUND, -3.5, 0.0F, 0.0F); // (you step back off your end)
		context.waitTicks(40);
		System.out.printf("[nanotech-test] bridge2: 2 s after stepping off with a pig still on it: form %s, %d bridge blocks%n",
			ActionScreenshots.formNow(server), naniteBlocks(server, bx, 14));
		ActionScreenshots.vanish(server, "@e[tag=nanopig]");
		int gone = -1;
		for (int t = 0; t < 100; t++) {
			if (naniteBlocks(server, bx, 14) == 0) {
				gone = t;
				break;
			}
			context.waitTick();
		}
		System.out.printf("[nanotech-test] bridge2: pig gone: the bridge pulled in after %s; water %d%n",
			gone >= 0 ? String.format("%.2f s", gone / 20.0) : "more than 5 s", waterBlocks(server, bx, 14));

		// 4. nothing to reach: looking out over a drop, a level pier
		server.runCommand("fill " + (bx - 14) + " " + (GROUND - 3) + " 14 " + (bx + 14) + " " + (GROUND - 1) + " 60 minecraft:air");
		tp(server, x, GROUND, 13.5, 0.0F, -5.0F);
		context.waitTicks(10);
		pressBridge(context);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] bridge2: out over a drop with nothing to reach: form %s, %d bridge blocks%n",
			ActionScreenshots.formNow(server), naniteBlocks(server, bx, 14));
		// the key again pulls it in
		pressBridge(context);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] bridge2: pressed the key again: form %s, %d bridge blocks%n", ActionScreenshots.formNow(server),
			naniteBlocks(server, bx, 14));

		// 5. on a slant: at 30 degrees across a gap
		server.runCommand("fill " + (bx - 14) + " " + (GROUND - 3) + " 14 " + (bx + 14) + " " + (GROUND - 1) + " 60 minecraft:grass_block");
		server.runCommand("fill " + (bx - 14) + " " + (GROUND - 3) + " 16 " + (bx + 14) + " " + (GROUND - 1) + " 24 minecraft:air");
		tp(server, x, GROUND, 15.0, -30.0F, 15.0F);
		context.waitTicks(10);
		pressBridge(context);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] bridge2: at an angle across a gap: form %s, %d bridge blocks%n", ActionScreenshots.formNow(server),
			naniteBlocks(server, bx, 14));
		ActionScreenshots.lookFrom(x + 2.0, GROUND + 7.0, 13.0, x + 4.0, GROUND, 20.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
		ActionScreenshots.snap(context, "bridge2-slant");
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 40; frame++) {
			context.runOnClient(client -> client.player.setYRot(-30.0F));
			ActionScreenshots.snap(context, String.format("clip-bridge2-slant-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);
		context.runOnClient(client -> System.out.printf("[nanotech-test] bridge2: walked the slanted bridge: x=%.2f y=%.2f z=%.2f (far side from z=25)%n",
			client.player.getX() - bx, client.player.getY() - GROUND, client.player.getZ()));
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		ActionScreenshots.playerCamera(context);
	}
}
