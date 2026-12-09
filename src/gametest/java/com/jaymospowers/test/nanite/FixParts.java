package com.jaymospowers.test.nanite;

import java.util.Locale;
import com.jaymospowers.power.nanite.form.GrappleHold;
import com.jaymospowers.power.nanite.form.GrappleRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.phys.Vec3;

/**
 * Checks for things that went wrong in play: the thrusters' double jump in survival, at every pace a player might jump
 * (NANOTECH_ONLY=thrustjump), and the grapple arm grabbing leaves, which you can slip through (NANOTECH_ONLY=grappleleaves).
 */
@SuppressWarnings("UnstableApiUsage")
final class FixParts {
	private FixParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = -7700;

	private static void clear(final TestServerContext server) {
		server.runCommand("fill " + (X - 10) + " " + (GROUND - 4) + " -6 " + (X + 10) + " " + (GROUND - 1) + " 24 minecraft:grass_block");
		server.runCommand("fill " + (X - 10) + " " + GROUND + " -6 " + (X + 10) + " " + (GROUND + 12) + " 24 minecraft:air");
		server.runCommand("kill @e[type=!player]");
	}

	private static NanoForm form(final ClientGameTestContext context) {
		return context.computeOnClient(client -> NanoAttachments.get(client.player).form());
	}

	/** Back on the ground as yourself, standing still. */
	private static void reset(final ClientGameTestContext context, final TestServerContext server, final double x, final double y, final double z) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f 0 0", x, y, z));
		context.waitTicks(25);
	}

	/**
	 * One jump, then (after {@code gap} ticks with the key up) a second press held {@code hold} ticks; logs whether the
	 * thrusters lit, when, and how high you were at the second press.
	 */
	private static void doubleJump(final ClientGameTestContext context, final TestServerContext server, final String how, final int first,
		final int gap, final int hold, final boolean expect) {
		reset(context, server, X + 0.5, GROUND, 0.5);
		final double ground = context.computeOnClient(client -> client.player.getY());
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(first);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(gap);
		final double height = context.computeOnClient(client -> client.player.getY()) - ground;
		context.getInput().holdKey(options -> options.keyJump);
		int litAt = -1;
		for (int t = 0; t < 16; t++) {
			if (t == hold) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			context.waitTick();
			if (litAt < 0 && form(context) == NanoForm.THRUST) {
				litAt = t + 1;
			}
		}
		context.getInput().releaseKey(options -> options.keyJump);
		System.out.printf(Locale.ROOT, "[nanotech-test] thrustjump: %s (second press %.2f blocks up, %d ticks after the first, held %d): %s%s%n", how, height,
			first + gap, hold, litAt > 0 ? "lit " + litAt + " ticks after the second press" : "didn't light",
			(litAt > 0) == expect ? "" : " <-- NOT WHAT IT SHOULD DO");
	}

	static void thrustJump(final ClientGameTestContext context, final TestServerContext server) {
		clear(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		// (survival, with energy costs on, as in a normal world)
		server.runCommand("nanoworld costs on");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		// quick taps, at different points of the jump
		doubleJump(context, server, "two quick taps, the second on the way up", 2, 2, 2, true);
		doubleJump(context, server, "two quick taps, the second at the top", 2, 4, 2, true);
		doubleJump(context, server, "two taps, the second just past the top", 2, 5, 2, true);
		doubleJump(context, server, "the first held, then a tap at the top", 5, 1, 2, true);
		doubleJump(context, server, "a tap, then the second held", 2, 3, 8, true);
		// hops: the next press on the way down, near the ground, is a hop, not thrusters (unless it's held there a moment and
		// you're still up)
		doubleJump(context, server, "a tap on the way down, near the ground", 2, 7, 2, false);
		doubleJump(context, server, "a hop pressed just before landing", 2, 9, 2, false);
		doubleJump(context, server, "a hop pressed just before landing, held into the next jump", 2, 9, 6, false);
		// bounding along with jump held down the whole time
		reset(context, server, X + 0.5, GROUND, 0.5);
		context.getInput().holdKey(options -> options.keyJump);
		context.getInput().holdKey(options -> options.keyUp);
		boolean lit = false;
		for (int t = 0; t < 60; t++) {
			context.waitTick();
			lit |= form(context) == NanoForm.THRUST;
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyJump);
		System.out.printf("[nanotech-test] thrustjump: three seconds of hopping along with jump held down: %s%s%n", lit ? "lit" : "didn't light",
			lit ? " <-- NOT WHAT IT SHOULD DO" : "");
		// walking off a ledge and tapping twice on the way down
		server.runCommand("fill " + (X - 1) + " " + GROUND + " -4 " + (X + 1) + " " + (GROUND + 5) + " 0 minecraft:stone");
		reset(context, server, X + 0.5, GROUND + 6, -0.5);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(8);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(2);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(2);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(2);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(4);
		final NanoForm off = form(context);
		System.out.printf("[nanotech-test] thrustjump: walked off a ledge and tapped twice falling: %s%s%n", off == NanoForm.THRUST ? "lit" : "didn't light",
			off == NanoForm.THRUST ? "" : " <-- NOT WHAT IT SHOULD DO");
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("nanoworld costs off");
		context.waitTicks(30);
	}

	/**
	 * A tree whose leaves you could slip through: right-click the side of its leaves from the ground, beyond reach. The
	 * arm has to grab the leaves (not reach through them to the trunk) and pull you up over the edge onto them.
	 */
	static void grappleLeaves(final ClientGameTestContext context, final TestServerContext server) {
		clear(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		// the trunk, and a canopy two thick with a smaller layer on top
		server.runCommand("fill " + X + " " + GROUND + " 12 " + X + " " + (GROUND + 5) + " 12 minecraft:oak_log");
		server.runCommand("fill " + (X - 2) + " " + (GROUND + 4) + " 10 " + (X + 2) + " " + (GROUND + 5) + " 14 minecraft:oak_leaves[persistent=true]");
		server.runCommand("fill " + (X - 1) + " " + (GROUND + 6) + " 11 " + (X + 1) + " " + (GROUND + 6) + " 13 minecraft:oak_leaves[persistent=true]");
		server.runCommand("setblock " + X + " " + (GROUND + 5) + " 12 minecraft:oak_log");
		reset(context, server, X - 1.5, GROUND, 2.5);
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		// look at the side of the leaves at the canopy's corner, away from the trunk
		final float[] angles = new float[2];
		context.runOnClient(client -> {
			final Vec3 eye = client.player.getEyePosition();
			final double dx = X - 1.5 - eye.x;
			final double dy = GROUND + 5.5 - eye.y;
			final double dz = 10.0 - eye.z;
			angles[0] = (float) Math.toDegrees(Math.atan2(-dx, dz));
			angles[1] = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		});
		context.getInput().lookAt(angles[0], angles[1]);
		context.waitTicks(5);
		ActionScreenshots.lookFrom(X + 4.5, GROUND + 3.0, 4.0, X - 1.5, GROUND + 4.0, 9.0);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		final String[] grabbed = {"nothing"};
		for (int t = 0; t < 40; t++) {
			context.runOnClient(client -> {
				final GrappleHold hold = GrappleRules.hold(client.player);
				if (hold != null && "nothing".equals(grabbed[0])) {
					grabbed[0] = client.level.getBlockState(hold.block()).getBlock().getName().getString() + " at "
						+ (hold.block().getX() - X) + "," + (hold.block().getY() - GROUND) + "," + hold.block().getZ() + ", its " + hold.face() + " side";
				}
			});
			ActionScreenshots.snap(context, String.format("clip-grappleleaves-%02d", t));
		}
		context.waitTicks(10);
		context.runOnClient(client -> {
			final net.minecraft.client.player.LocalPlayer p = client.player;
			final net.minecraft.world.level.block.state.BlockState under = client.level.getBlockState(p.blockPosition().below());
			System.out.printf(Locale.ROOT, "[nanotech-test] grappleleaves: the arm grabbed %s; now at %.2f, %.2f, %.2f (feet %.2f up), on the ground %s, standing on %s%s%n",
				grabbed[0], p.getX() - X, p.getY() - GROUND, p.getZ(), p.getY() - GROUND, p.onGround(), under.getBlock().getName().getString(),
				grabbed[0].startsWith("Oak Leaves") ? "" : " <-- NOT WHAT IT SHOULD DO");
		});
		ActionScreenshots.playerCamera(context);
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	/** The form now, with the overlay message (if any), for the boat lines. */
	private static String boatNow(final ClientGameTestContext context, final TestServerContext server) {
		final String[] onServer = {""};
		server.runOnServer(s -> onServer[0] = NanoAttachments.get(s.getPlayerList().getPlayers().getFirst()).form().toString());
		return context.computeOnClient(client -> String.format(Locale.ROOT, "%s (on the server %s), %s, eyes %s the water, %.2f below the top",
			NanoAttachments.get(client.player).form(), onServer[0], client.player.isInWater() ? "in the water" : "out of the water",
			client.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) ? "under" : "above", GROUND - client.player.getY()));
	}

	/**
	 * The boat and the jump key: it comes by itself at the top of the water; pressing jump gets you out of it (and it
	 * stays off while you swim, even holding jump to stay up); a quick tap of jump brings it back; crouching dives as
	 * before; out of the water and back in, it comes by itself again. Then dying and coming back: the boat still comes
	 * (it used to stay away for as long as you'd played before).
	 */
	static void boatJump(final ClientGameTestContext context, final TestServerContext server) {
		// there first (so the ground there is loaded), then the pool
		reset(context, server, X + 0.5, GROUND, 20.5);
		context.waitTicks(20);
		clear(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		// a pool 3 deep
		server.runCommand("fill " + (X - 6) + " " + (GROUND - 3) + " 2 " + (X + 6) + " " + (GROUND - 1) + " 16 minecraft:water");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		reset(context, server, X + 0.5, GROUND - 0.6, 8.5);
		context.waitTicks(30);
		System.out.printf("[nanotech-test] boatjump: at the top of the water: %s%n", boatNow(context, server));

		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(8);
		System.out.printf("[nanotech-test] boatjump: pressed jump in the boat: %s; message \"%s\"%n", boatNow(context, server),
			ActionScreenshots.overlayNow(context));

		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(30);
		System.out.printf("[nanotech-test] boatjump: holding jump to stay up: %s%n", boatNow(context, server));
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(4);
		System.out.printf("[nanotech-test] boatjump: let go of jump: %s%n", boatNow(context, server));

		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(15);
		System.out.printf("[nanotech-test] boatjump: tapped jump: %s%n", boatNow(context, server));

		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(12);
		System.out.printf("[nanotech-test] boatjump: crouched to dive: %s%n", boatNow(context, server));
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(30);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] boatjump: swam back up: %s%n", boatNow(context, server));

		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(8);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %d %.2f", X + 0.5, GROUND, 20.5));
		context.waitTicks(25);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", X + 0.5, GROUND - 0.6, 8.5));
		context.waitTicks(30);
		System.out.printf("[nanotech-test] boatjump: jumped out, onto land and back in the water: %s%n", boatNow(context, server));

		// dive out of it (so the boat waits a moment before coming back), then die, and come back
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keyShift);
		final int lived = context.computeOnClient(client -> client.player.tickCount);
		server.runCommand("kill @p");
		context.waitTicks(10);
		context.runOnClient(client -> client.player.respawn());
		context.waitTicks(20);
		context.runOnClient(client -> {
			if (client.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen) {
				client.gui.setScreen(null);
			}
		});
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", X + 0.5, GROUND - 0.6, 8.5));
		context.waitTicks(40);
		System.out.printf("[nanotech-test] boatjump: died (after %d ticks alive) and came back, into the water: %s%n", lived, boatNow(context, server));

		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %d %.2f", X + 0.5, GROUND, 20.5));
		server.runCommand("fill " + (X - 6) + " " + (GROUND - 3) + " 2 " + (X + 6) + " " + (GROUND - 1) + " 16 minecraft:grass_block");
		server.runCommand("gamemode creative @a");
		context.waitTicks(10);
	}
}
