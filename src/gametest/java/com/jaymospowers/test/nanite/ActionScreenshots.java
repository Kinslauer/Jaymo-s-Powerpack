package com.jaymospowers.test.nanite;

import net.minecraft.network.chat.Component;
import com.jaymospowers.client.power.nanite.mixin.HudAccessor;
import java.util.Locale;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.voxel.VoxelLevels;
import com.jaymospowers.client.power.nanite.voxel.VoxelRenderer;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.client.power.nanite.look.ChameleonLook;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Films things that need a camera that stays put: jumping off a tower with and without the
 * glider (with pillars along the way to show the distance), getting hit, and dying.
 * Pictures land in build/run/clientGameTest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class ActionScreenshots implements FabricClientGameTest {
	/** The superflat ground surface. */
	static final int GROUND = -60;
	/** Tower height: you jump off the top. */
	private static final int TOWER = 24;
	private static final String[] COLORS = {"red", "yellow", "lime", "light_blue", "magenta", "orange", "white", "cyan"};

	@Override
	public void runTest(final ClientGameTestContext context) {
		context.getInput().resizeWindow(1280, 720);
		if (!System.getenv().getOrDefault("NANOTECH_ON_SERVER", "").isEmpty()) {
			// the same parts on a real dedicated server, the game joined to it over the network: everything your game
			// learns about you and the world has to come through the connection, and the server checks how you move
			try (net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext server = context.worldBuilder().createServer();
				net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection connection = server.connect()) {
				connection.waitForChunksRender();
				System.out.println("[nanotech-test] on a dedicated server");
				parts(context, server);
			}
			return;
		}
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			parts(context, singleplayer.getServer());
		}
	}

	/** Every part asked for (NANOTECH_ONLY; all but a few if nothing is), in a world just made. */
	private static void parts(final ClientGameTestContext context, final TestServerContext server) {
		{
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			// these check how each power works, so powers are free here (fair-mode energy has its own part: "energy")
			server.runCommand("nanoworld costs off");
			server.runCommand("gamemode survival @a");
			context.runOnClient(client -> {
				setHud(client, false);
				client.options.fov().set(70);
				NanoSettings.cubeMannequins = true;
			});

			server.runOnServer(s -> System.out.println("[nanotech-test] nanites recipe loaded: " + s.getRecipeManager().byKey(
				net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,
					net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymosnanites", "nanites"))).isPresent()
				+ ", its recipe-book unlock loaded: " + (s.getAdvancements().get(net.minecraft.resources.Identifier.fromNamespaceAndPath(
					"jaymosnanites", "recipes/misc/nanites")) != null)));
			TestNanites.asTheOriginal(context, server);
			absorbClip(context, server);
			// NANOTECH_ONLY=climb (for example) runs just that part, for quick checks while building;
			// NANOTECH_SKIP=ball leaves that part out (the full run is split in two, so it fits in memory)
			// (whole names, so "ball2" doesn't also run "ball")
			final java.util.Set<String> only = new java.util.HashSet<>(java.util.Arrays.asList(
				System.getenv().getOrDefault("NANOTECH_ONLY", "").trim().split("[\\s,]+")));
			final java.util.Set<String> skip = new java.util.HashSet<>(java.util.Arrays.asList(
				System.getenv().getOrDefault("NANOTECH_SKIP", "").trim().split("[\\s,]+")));
			only.remove("");
			skip.remove("");
			final java.util.function.Predicate<String> chosen = part -> (only.isEmpty() || only.contains(part)) && !skip.contains(part);
			// each part starts from a body that is up: the pack's players go down instead of dying, and a body left down by
			// one part would spoil the next (said in the log, so a part that downs you still shows)
			final java.util.function.Predicate<String> wants = part -> {
				if (!chosen.test(part)) {
					return false;
				}
				TestNanites.status(context, server, part);
				return true;
			};
			if (wants.test("main")) {
				buildCourse(server);
				context.waitTicks(20);
				gliderJump(context, server, false);
				gliderJump(context, server, true);
				gliderChase(context, server);
				wallCrash(context, server);
				night(context, server);
			}
			if (wants.test("climb")) {
				climb(context, server);
			}
			if (wants.test("ball")) {
				ball(context, server);
			}
			if (wants.test("swarm")) {
				swarm(context, server);
			}
			if (wants.test("wall")) {
				wall(context, server);
			}
			if (wants.test("bridge")) {
				bridge(context, server);
			}
			if (wants.test("labels")) {
				labels(context, server);
			}
			if (wants.test("tools")) {
				tools(context, server);
			}
			if (wants.test("say")) {
				say(context, server);
			}
			if (wants.test("scan")) {
				scan(context, server);
			}
			if (wants.test("suit")) {
				suit(context, server);
			}
			if (wants.test("suitcolors")) {
				suitColors(context, server);
			}
			if (wants.test("thrust")) {
				thrust(context, server);
			}
			if (wants.test("mimic")) {
				mimic(context, server);
			}
			if (wants.test("grapple")) {
				grapple(context, server);
			}
			if (wants.test("play")) {
				play(context, server);
			}
			if (wants.test("stuck")) {
				stuck(context, server);
			}
			if (wants.test("mobcopy")) {
				mobCopy(context, server);
			}
			if (wants.test("chameleon")) {
				chameleon(context, server);
			}
			if (wants.test("landing")) {
				landing(context, server);
			}
			if (wants.test("kinetic")) {
				kinetic(context, server);
			}
			if (wants.test("decoy")) {
				decoy(context, server);
			}
			if (wants.test("size")) {
				size(context, server);
			}
			if (wants.test("poses")) {
				poses(context, server);
			}
			if (wants.test("combos")) {
				combos(context, server);
			}
			if (wants.test("life")) {
				life(context, server);
			}
			if (wants.test("menu")) {
				menu(context, server);
			}
			if (wants.test("stack")) {
				stack(context, server);
			}
			if (wants.test("keys")) {
				keys(context, server);
			}
			if (wants.test("wheel")) {
				wheel(context, server);
			}
			if (wants.test("flow")) {
				flow(context, server);
			}
			if (wants.test("world")) {
				world(context, server);
			}
			if (only.contains("lang")) {
				lang(context, server);
			}
			if (wants.test("energy")) {
				energy(context, server);
			}
			if (wants.test("shaders")) {
				shaders(context, server);
			}
			if (wants.test("costs")) {
				costs(context, server);
			}
			if (wants.test("gallery11")) {
				gallery11(context, server);
			}
			if (only.contains("gallery12")) {
				gallery12(context, server);
			}
			if (wants.test("gallery")) {
				gallery(context, server);
			}
			if (wants.test("reel")) {
				reel(context, server);
			}
			if (wants.test("terrain")) {
				terrain(context, server);
			}
			if (wants.test("flowdiag")) {
				flowDiag(context, server);
			}
			if (wants.test("seamless")) {
				MovementParts.seamless(context, server);
			}
			if (wants.test("slip")) {
				MovementParts.slip(context, server);
			}
			if (wants.test("ball2")) {
				MovementParts.ball2(context, server);
			}
			if (wants.test("bridge2")) {
				MovementParts.bridge2(context, server);
			}
			if (wants.test("seeds")) {
				SeedParts.seeds(context, server);
			}
			if (wants.test("lookslip")) {
				LookParts.slip(context, server);
			}
			if (wants.test("lookhill")) {
				LookParts.hill(context, server);
			}
			if (wants.test("lookstress")) {
				LookParts.stress(context, server);
			}
			if (only.contains("memtest")) {
				LookParts.memtest(context, server);
			}
			if (wants.test("lookboat")) {
				LookParts.boat(context, server);
			}
			if (wants.test("lookswarm")) {
				LookParts.swarmHoles(context, server);
			}
			if (wants.test("lookstep")) {
				LookParts.steps(context, server);
			}
			if (wants.test("grab")) {
				HandParts.grab(context, server);
			}
			if (wants.test("enchants")) {
				EnchantParts.enchants(context, server);
			}
			if (wants.test("enchall")) {
				EnchantAllParts.all(context, server);
			}
			if (only.contains("enchwheel")) {
				EnchantAllParts.wheelPictures(context, server);
			}
			if (wants.test("slipcam")) {
				CameraParts.slipCamera(context, server);
			}
			if (wants.test("seedfall")) {
				SeedMoreParts.fall(context, server);
			}
			if (wants.test("magnet")) {
				SeedMoreParts.magnet(context, server);
			}
			if (wants.test("seedlift")) {
				SeedMoreParts.lift(context, server);
			}
			if (wants.test("thrustjump")) {
				FixParts.thrustJump(context, server);
			}
			if (wants.test("grappleleaves")) {
				FixParts.grappleLeaves(context, server);
			}
			if (wants.test("boatjump")) {
				FixParts.boatJump(context, server);
			}
			if (wants.test("seedthrow")) {
				SeedThrowParts.seedThrow(context, server);
			}
			if (wants.test("seedaim")) {
				SeedThrowParts.seedAim(context, server);
			}
			if (wants.test("gadgets")) {
				GadgetParts.gadgets(context, server);
			}
			if (wants.test("glow")) {
				Gadget2Parts.glow(context, server);
			}
			if (wants.test("digger")) {
				Gadget2Parts.digger(context, server);
			}
			if (wants.test("tracker")) {
				Gadget2Parts.tracker(context, server);
			}
			if (wants.test("brush")) {
				Gadget2Parts.brush(context, server);
			}
			if (wants.test("recall")) {
				Gadget2Parts.recall(context, server);
			}
			if (only.contains("glowshot")) {
				Gadget2Parts.glowShot(context, server);
			}
			if (wants.test("clash")) {
				// a key shared with something else is spotted (here: the game's own chat key moved onto V, the scan key)
				context.runOnClient(client -> {
					System.out.println("[nanotech-test] clash: shared keys as set up: " + com.jaymospowers.client.power.nanite.KeyClash.shared(client));
					final com.mojang.blaze3d.platform.InputConstants.Key chat =
						net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(client.options.keyChat);
					client.options.keyChat.setKey(net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(
						com.jaymospowers.client.power.nanite.NanoInput.SCAN_KEY));
					net.minecraft.client.KeyMapping.resetMapping();
					System.out.println("[nanotech-test] clash: with chat on the scan key: " + com.jaymospowers.client.power.nanite.KeyClash.shared(client));
					client.options.keyChat.setKey(chat);
					net.minecraft.client.KeyMapping.resetMapping();
				});
			}
			if (wants.test("modmenu")) {
				// with Mod Menu in the game: our config screen (the powers screen) opens from it
				if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("modmenu")) {
					context.runOnClient(client -> {
						for (var entry : net.fabricmc.loader.api.FabricLoader.getInstance().getEntrypointContainers("modmenu", Object.class)) {
							if (entry.getProvider().getMetadata().getId().equals("jaymosnanites")) {
								try {
									final Object api = entry.getEntrypoint();
									final Object factory = api.getClass().getMethod("getModConfigScreenFactory").invoke(api);
									final java.lang.reflect.Method create = factory.getClass().getMethod("create", net.minecraft.client.gui.screens.Screen.class);
									create.setAccessible(true);
									final Object screen = create.invoke(factory, (Object) null);
									System.out.println("[nanotech-test] modmenu: config screen " + screen.getClass().getSimpleName());
									client.gui.setScreen((net.minecraft.client.gui.screens.Screen) screen);
								} catch (ReflectiveOperationException e) {
									System.out.println("[nanotech-test] modmenu: failed " + e);
								}
							}
						}
					});
					context.waitTicks(10);
					snap(context, "modmenu-config");
					context.runOnClient(client -> client.gui.setScreen(null));
				} else {
					System.out.println("[nanotech-test] modmenu: not in the game");
				}
			}
			if (wants.test("main")) {
				hits(context, server);
				death(context, server);
				blockHit(context, server);
			}
			if (wants.test("hurt")) {
				playerHurt(context, server);
			}
			if (wants.test("perf")) {
				performance(context, server);
			}
		}
	}

	// ------------------------------------------------------------------ the glider course

	/** A 2x2 stone tower 14 blocks tall at (0..1, 0..1), and colored pillars along +Z (the way the player faces). */
	private static void buildCourse(final TestServerContext server) {
		server.runCommand("fill 0 " + GROUND + " 0 1 " + (GROUND + TOWER - 1) + " 1 minecraft:stone");
		for (int i = 1; i <= 12; i++) {
			final int z = i * 12;
			final String wool = "minecraft:" + COLORS[i % COLORS.length] + "_wool";
			server.runCommand("fill 6 " + GROUND + " " + z + " 6 " + (GROUND + 10) + " " + z + " " + wool);
			if (z >= 48) {
				server.runCommand("fill -5 " + GROUND + " " + z + " -5 " + (GROUND + 10) + " " + z + " " + wool);
			}
		}
	}

	/** Walk off the tower, then jump while falling. Filmed from the side, so the path shows. */
	private static void gliderJump(final ClientGameTestContext context, final TestServerContext server, final boolean glider) {
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Toggle(NanoFeatures.GLIDER, glider)));
		server.runCommand("tp @a 1.0 " + (GROUND + TOWER) + " 1.0 0 8");
		context.waitTicks(10);
		fixedCamera(context, server, -26.0, GROUND + 12.0, 26.0, -90.0F, 4.0F);
		final String name = glider ? "clip-tower-glider" : "clip-tower-no-glider";
		context.getInput().holdKey(options -> options.keyUp);
		final int frames = glider ? 110 : 50;
		for (int frame = 0; frame < frames; frame++) {
			if (frame == 6) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == 9) {
				context.getInput().holdKey(options -> options.keyJump);
			}
			if (frame == 11) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			snap(context, String.format("%s-%02d", name, frame));
			if (glider) {
				flightLog(context, frame);
			}
		}
		context.waitFor(client -> client.player.onGround(), 600);
		context.waitTicks(30);
		report(context, glider ? "landed after gliding" : "landed without the glider");
		playerCamera(context);
	}

	/** The same glide again, from behind, with the pillars rushing past. */
	private static void gliderChase(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("execute as @a run attribute @s minecraft:camera_distance base set 4.0");
		server.runCommand("tp @a 1.0 " + (GROUND + TOWER) + " 1.0 0 8");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 100; frame++) {
			if (frame == 6) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == 9) {
				context.getInput().holdKey(options -> options.keyJump);
			}
			if (frame == 11) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			if (frame >= 50 && frame < 74) {
				// steer right for a moment, to see the wing lean into the turn
				context.runOnClient(client -> client.player.setYRot(client.player.getYRot() + 2.5F));
			}
			snap(context, String.format("clip-glider-chase-%02d", frame));
		}
		context.waitFor(client -> client.player.onGround(), 600);
		context.waitTicks(30);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}

	private static void flightLog(final ClientGameTestContext context, final int frame) {
		context.runOnClient(client -> {
			final LocalPlayer player = client.player;
			final Vec3 v = player.getDeltaMovement();
			System.out.println(String.format(Locale.ROOT,
				"[nanotech-flight] f=%02d form=%s gliding=%s y=%.2f z=%.2f speed=%.2f b/s climb=%.2f b/s pitch=%.1f",
				frame, NanoAttachments.get(player).form(), player.isFallFlying(), player.getY(), player.getZ(),
				Math.sqrt(v.x * v.x + v.z * v.z) * 20.0, v.y * 20.0, player.getXRot()));
		});
	}

	/** Right-click the nanites: they stream out of the hand and cover the body, which then becomes cubes. */
	private static void absorbClip(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("tp @a 0.5 " + GROUND + " -30.5 180 0");
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanites");
		context.waitTicks(10);
		fixedCamera(context, server, 0.5, GROUND + 1.3, -33.6, 0.0F, 6.0F);
		context.waitTicks(4);
		context.takeScreenshot("05-before-absorbing");
		for (int frame = 0; frame < 34; frame++) {
			if (frame == 2) {
				context.getInput().pressKey(options -> options.keyUse);
			}
			snap(context, String.format("clip-absorb-%02d", frame));
		}
		report(context, "after right-clicking the nanites");
		// (the new-player reminder of the power wheel's key is tried in the wheel part; elsewhere it'd be in every picture)
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.wheelUsed = true);
		playerCamera(context);
	}

	/**
	 * A wall across the glide path: fly into it and the cubes splat (no damage with the cushion on).
	 * Once in a slow glide off the tower, once in a steep dive from higher up, each filmed from the
	 * same spot next to where it hits so the splats can be compared, then the dive again from behind.
	 */
	private static void wallCrash(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("fill -10 " + GROUND + " 40 12 " + (GROUND + 30) + " 40 minecraft:white_concrete");
		// the course pillar next to the wall would block the side view
		server.runCommand("fill 6 " + GROUND + " 36 6 " + (GROUND + 10) + " 36 minecraft:air");
		crashRun(context, server, "clip-crash-gentle", -5.0F, false, true, 90);
		crashRun(context, server, "clip-crash-dive", 40.0F, true, true, 70);
		crashRun(context, server, "clip-crash-dive-chase", 40.0F, true, false, 70);
		server.runCommand("fill -10 " + GROUND + " 40 12 " + (GROUND + 30) + " 40 minecraft:air");
	}

	private static void crashRun(
		final ClientGameTestContext context, final TestServerContext server, final String name,
		final float pitch, final boolean fromHigh, final boolean side, final int frames
	) {
		server.runCommand("effect clear @a");
		if (fromHigh) {
			// in the air above the tower: start gliding as soon as you're falling
			server.runCommand("tp @a 1.0 " + (GROUND + 36) + " 1.0 0 " + pitch);
			context.waitTicks(3);
		} else {
			server.runCommand("tp @a 1.0 " + (GROUND + TOWER) + " 1.0 0 " + pitch);
			context.waitTicks(10);
		}
		if (side) {
			// next to where the glider hits, moving down with it until it hits, then holding still
			FixedCamera.set(-4.5, GROUND + 20.0, 35.1, -50.0F, 6.0F);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		} else {
			server.runCommand("execute as @a run attribute @s minecraft:camera_distance base set 4.5");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		}
		// a jump only starts the glider once you've been falling for a moment
		final int jumpAt = fromHigh ? 6 : 9;
		if (!fromHigh) {
			context.getInput().holdKey(options -> options.keyUp);
		}
		final double[] lastSpeed = {0.0};
		final boolean[] hit = {false};
		for (int frame = 0; frame < frames; frame++) {
			if (frame == 6 && !fromHigh) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == jumpAt) {
				context.getInput().holdKey(options -> options.keyJump);
			}
			if (frame == jumpAt + 2) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			context.runOnClient(client -> {
				if (!hit[0] && client.player.getZ() > 39.0) {
					hit[0] = true;
					System.out.printf("[nanotech-test] %s at the wall: speed=%.1f y=%.1f health=%.1f hurtTime=%d%n",
						name, lastSpeed[0], client.player.getY() - GROUND, client.player.getHealth(), client.player.hurtTime);
				}
				if (!hit[0]) {
					final var move = client.player.getDeltaMovement();
					lastSpeed[0] = Math.sqrt(move.x * move.x + move.z * move.z) * 20.0;
				}
				if (side) {
					// level with the glider on the way in; after the hit, slowly following it down the wall
					final double wanted = client.player.getY() + 1.2;
					FixedCamera.y += (wanted - FixedCamera.y) * (hit[0] ? 0.2 : 1.0);
					aimAt(1.0, FixedCamera.y - 0.8, 39.7, 1.0F);
				}
			});
			snap(context, String.format("%s-%02d", name, frame));
		}
		context.waitFor(client -> client.player.onGround(), 600);
		context.waitTicks(20);
		report(context, "after the wall crash (" + name + ")");
		playerCamera(context);
		server.runCommand("execute as @a run attribute @s minecraft:camera_distance base set 4.0");
	}

	/** Keeps the pinned camera at an offset from the player (smoothly), looking at their middle. */
	private static void follow(final LocalPlayer player, final double ox, final double oy, final double oz) {
		FixedCamera.x += (player.getX() + ox - FixedCamera.x) * 0.5;
		FixedCamera.y += (player.getY() + oy - FixedCamera.y) * 0.5;
		FixedCamera.z += (player.getZ() + oz - FixedCamera.z) * 0.5;
		aimAt(player.getX(), player.getY() + 1.0, player.getZ(), 1.0F);
	}

	/** Like {@link #follow}, but aimed at the middle of a ball instead of a standing body. */
	private static void followBall(final LocalPlayer player, final double ox, final double oy, final double oz) {
		FixedCamera.x += (player.getX() + ox - FixedCamera.x) * 0.5;
		FixedCamera.y += (player.getY() + oy - FixedCamera.y) * 0.5;
		FixedCamera.z += (player.getZ() + oz - FixedCamera.z) * 0.5;
		aimAt(player.getX(), player.getY() + 0.45, player.getZ(), 1.0F);
	}

	/** Turns the pinned camera toward a spot (part of the way, so it pans smoothly). */
	private static void aimAt(final double x, final double y, final double z, final float blend) {
		final double dx = x - FixedCamera.x;
		final double dy = y - FixedCamera.y;
		final double dz = z - FixedCamera.z;
		final float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		final float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		float turn = yaw - FixedCamera.yaw;
		while (turn > 180.0F) {
			turn -= 360.0F;
		}
		while (turn < -180.0F) {
			turn += 360.0F;
		}
		FixedCamera.yaw += turn * blend;
		FixedCamera.pitch += (pitch - FixedCamera.pitch) * blend;
	}

	// ------------------------------------------------------------------ hits and death

	/** Mannequins are drawn like players (cubes and all) and can be hurt, so they make good test dummies. */
	private static void hits(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:mannequin]");
		server.runCommand("tp @a 30.5 " + GROUND + " -20.5 0 0");
		server.runCommand("summon minecraft:mannequin 30.5 " + GROUND + " -12.5 {Rotation:[180f,0f]}");
		server.runCommand("summon minecraft:mannequin 33.5 " + GROUND + " -12.5 {Rotation:[180f,0f],"
			+ "equipment:{head:{id:\"minecraft:golden_helmet\"},chest:{id:\"minecraft:netherite_chestplate\"},"
			+ "legs:{id:\"minecraft:diamond_leggings\"},feet:{id:\"minecraft:iron_boots\"}}}");
		context.waitTicks(10);
		fixedCamera(context, server, 32.0, GROUND + 1.6, -17.5, 0.0F, 4.0F);
		context.waitTicks(4);
		context.takeScreenshot("60-mannequins");
		for (int frame = 0; frame < 66; frame++) {
			if (frame == 2) {
				// hit from the camera's left
				server.runCommand("damage @e[type=minecraft:mannequin,limit=1,sort=nearest,x=30.5,y=" + GROUND + ",z=-12.5] 1 minecraft:mob_attack at 27.5 " + (GROUND + 1) + " -12.5");
				server.runCommand("damage @e[type=minecraft:mannequin,limit=1,sort=nearest,x=33.5,y=" + GROUND + ",z=-12.5] 1 minecraft:mob_attack at 36.5 " + (GROUND + 1) + " -12.5");
			}
			if (frame == 32) {
				// both hit from the front (toward the camera)
				server.runCommand("damage @e[type=minecraft:mannequin,limit=1,sort=nearest,x=30.5,y=" + GROUND + ",z=-12.5] 1 minecraft:mob_attack at 30.5 " + (GROUND + 1) + " -15.5");
				server.runCommand("damage @e[type=minecraft:mannequin,limit=1,sort=nearest,x=33.5,y=" + GROUND + ",z=-12.5] 1 minecraft:mob_attack at 33.5 " + (GROUND + 1) + " -15.5");
			}
			snap(context, String.format("clip-hit-%02d", frame));
		}
	}

	private static void death(final ClientGameTestContext context, final TestServerContext server) {
		for (int frame = 0; frame < 30; frame++) {
			if (frame == 2) {
				server.runCommand("kill @e[type=minecraft:mannequin]");
			}
			snap(context, String.format("clip-death-%02d", frame));
		}
		playerCamera(context);
	}

	/** Disguised as a block and hit from the side: cubes chip off the block, then fly back. */
	private static void blockHit(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("setblock 40 " + GROUND + " -14 minecraft:stone_bricks");
		server.runCommand("tp @a 40.5 " + GROUND + " -12.5 180 30");
		context.waitTicks(10);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Disguise(new net.minecraft.core.BlockPos(40, GROUND, -14))));
		context.waitTicks(30);
		fixedCamera(context, server, 40.5, GROUND + 1.4, -9.0, 180.0F, 14.0F);
		context.waitTicks(4);
		context.takeScreenshot("70-disguised-before-hit");
		for (int frame = 0; frame < 40; frame++) {
			if (frame == 2) {
				server.runCommand("damage @p 1 minecraft:mob_attack at 37.5 " + (GROUND + 1) + " -12.5");
			}
			snap(context, String.format("clip-block-hit-%02d", frame));
		}
		report(context, "disguised and hit");
		playerCamera(context);
	}

	// ------------------------------------------------------------------ helpers

	/** Films from a fixed spot (the player keeps their own controls and is drawn as usual). */
	/**
	 * The wall climber: run at a wall holding jump, the nanites grab it; hold forward to climb,
	 * pull over the top; then climb again, move along the wall, and leap off.
	 */
	private static void climb(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("fill 69 " + GROUND + " 30 77 " + (GROUND + 7) + " 33 minecraft:stone_bricks");
		server.runCommand("tp @a 73.5 " + GROUND + " 27.6 0 -10");
		context.waitTicks(10);
		FixedCamera.set(75.8, GROUND + 0.9, 25.4, 60.0F, 0.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);
		final float[] startY = {Float.NaN};
		final boolean[] grabbed = {false};
		final boolean[] onTop = {false};
		boolean stopped = false;
		for (int frame = 0; frame < 64; frame++) {
			if (frame == 8) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			if (onTop[0] && !stopped) {
				stopped = true;
				context.getInput().releaseKey(options -> options.keyUp);
			}
			context.runOnClient(client -> {
				if (grabbed[0] && NanoAttachments.get(client.player).form() != NanoForm.CLIMB) {
					onTop[0] = true; // pulled over the top
				}
				follow(client.player, 1.4, 0.7, -2.7);
				if (Float.isNaN(startY[0])) {
					startY[0] = (float) client.player.getY();
				}
				if (!grabbed[0] && NanoAttachments.get(client.player).form() == NanoForm.CLIMB) {
					grabbed[0] = true;
					System.out.printf("[nanotech-test] grabbed the wall at y=%.2f%n", client.player.getY() - GROUND);
				}
			});
			snap(context, String.format("clip-climb-%02d", frame));
		}
		if (!stopped) {
			context.getInput().releaseKey(options -> options.keyUp);
		}
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] after climbing: form=%s y=%.2f z=%.2f onGround=%s%n",
			NanoAttachments.get(client.player).form(), client.player.getY() - GROUND, client.player.getZ(), client.player.onGround()));

		// again: grab, climb a little, move along the wall, then leap off
		server.runCommand("tp @a 73.5 " + GROUND + " 27.6 0 -10");
		context.waitTicks(10);
		FixedCamera.set(71.5, GROUND + 0.8, 25.0, -30.0F, 6.0F);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);
		final double[] leapFrom = {Double.NaN};
		for (int frame = 0; frame < 48; frame++) {
			if (frame == 8) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			if (frame == 16) {
				context.getInput().releaseKey(options -> options.keyUp);
				context.getInput().holdKey(options -> options.keyLeft);
			}
			if (frame == 22) {
				context.getInput().releaseKey(options -> options.keyLeft);
				context.getInput().holdKey(options -> options.keyRight);
			}
			if (frame == 28) {
				context.getInput().releaseKey(options -> options.keyRight);
			}
			if (frame == 34) {
				context.runOnClient(client -> {
					leapFrom[0] = client.player.getZ();
					System.out.printf("[nanotech-test] before the leap: form=%s y=%.2f x=%.2f%n",
						NanoAttachments.get(client.player).form(), client.player.getY() - GROUND, client.player.getX());
				});
				context.getInput().holdKeyFor(options -> options.keyJump, 2);
			}
			context.runOnClient(client -> follow(client.player, -2.0, 0.8, -2.6));
			snap(context, String.format("clip-climb-leap-%02d", frame));
		}
		context.waitTicks(20);
		context.runOnClient(client -> System.out.printf("[nanotech-test] after the leap: form=%s y=%.2f moved back %.2f%n",
			NanoAttachments.get(client.player).form(), client.player.getY() - GROUND, leapFrom[0] - client.player.getZ()));

		// once more, up close from the side: grab, climb a little, hang still for a while, then climb on out of view
		server.runCommand("tp @a 73.5 " + GROUND + " 27.6 0 -10");
		context.waitTicks(10);
		FixedCamera.set(75.0, GROUND + 3.2, 28.6, 49.0F, -4.0F);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);
		final float[] hungAt = {Float.NaN};
		for (int frame = 0; frame < 60; frame++) {
			if (frame == 8) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			if (frame == 11) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == 20) {
				context.runOnClient(client -> hungAt[0] = (float) client.player.getY());
			}
			if (frame == 36) {
				context.runOnClient(client -> System.out.printf("[nanotech-test] hanging still: form=%s moved %.2f while hanging%n",
					NanoAttachments.get(client.player).form(), client.player.getY() - hungAt[0]));
				context.getInput().holdKey(options -> options.keyUp);
			}
			snap(context, String.format("clip-climb-close-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(30);

		// and in first person: the view eases back off the wall so you can see yourself crawl
		server.runCommand("tp @a 73.5 " + GROUND + " 27.6 0 -10");
		context.waitTicks(10);
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);
		for (int frame = 0; frame < 40; frame++) {
			if (frame == 8) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			if (frame == 16) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == 26) {
				context.getInput().holdKey(options -> options.keyUp);
			}
			snap(context, String.format("clip-climb-first-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(30);
		playerCamera(context);
		server.runCommand("fill 69 " + GROUND + " 30 77 " + (GROUND + 7) + " 33 minecraft:air");
	}

	// ------------------------------------------------------------------ the ball

	/** Where the ball course runs (x), from z = 0 toward +Z: steps up, a platform, a drop, then a wall. */
	private static final int BALL_X = -40;

	/**
	 * The ball: sprint, crouch, and roll. Up a staircase of one-block steps, along a platform, off its edge
	 * (bounce), into a wall (bounce back). Then bouncing on the spot with jump held, a close look at it
	 * rolling past, crouching without sprinting (nothing should happen), and standing back up.
	 */
	private static void ball(final ClientGameTestContext context, final TestServerContext server) {
		final int x0 = BALL_X - 2;
		final int x1 = BALL_X + 2;
		server.runCommand("fill " + x0 + " " + GROUND + " 12 " + x1 + " " + GROUND + " 26 minecraft:smooth_stone");
		server.runCommand("fill " + x0 + " " + (GROUND + 1) + " 13 " + x1 + " " + (GROUND + 1) + " 26 minecraft:smooth_stone");
		server.runCommand("fill " + x0 + " " + (GROUND + 2) + " 14 " + x1 + " " + (GROUND + 2) + " 26 minecraft:smooth_stone");
		server.runCommand("fill " + x0 + " " + (GROUND + 3) + " 15 " + x1 + " " + (GROUND + 3) + " 26 minecraft:polished_andesite");
		server.runCommand("fill " + (x0 - 2) + " " + GROUND + " 44 " + (x1 + 2) + " " + (GROUND + 3) + " 44 minecraft:stone_bricks");
		for (int z = 2; z <= 42; z += 4) {
			final String wool = "minecraft:" + COLORS[(z / 4) % COLORS.length] + "_wool";
			server.runCommand("fill " + (x0 - 2) + " " + GROUND + " " + z + " " + (x0 - 2) + " " + (GROUND + 1) + " " + z + " " + wool);
		}
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN))));
		server.runCommand("effect clear @a");
		server.runCommand("tp @a " + (BALL_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(20);

		// crouching while standing still does nothing
		context.getInput().holdKeyFor(options -> options.keyShift, 3);
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] crouch without sprinting: form=%s%n",
			NanoAttachments.get(client.player).form()));

		// the run: sprint, crouch, roll
		FixedCamera.set(BALL_X + 2.5, GROUND + 1.6, -3.0, 0.0F, 0.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		final double[] top = {0.0};
		final double[] peakAfterDrop = {Double.NaN};
		final double[] wallHitZ = {Double.NaN};
		final boolean[] dropped = {false};
		final double[] lastVz = {0.0};
		for (int frame = 0; frame < 110; frame++) {
			if (frame == 9) {
				context.getInput().holdKeyFor(options -> options.keyShift, 2);
			}
			if (frame == 12) {
				context.getInput().releaseKey(options -> options.keySprint);
			}
			if (frame == 96) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			final int f = frame;
			context.runOnClient(client -> {
				final LocalPlayer player = client.player;
				followBall(player, 1.4, 0.75, -2.5);
				final Vec3 v = player.getDeltaMovement();
				final double speed = Math.sqrt(v.x * v.x + v.z * v.z) * 20.0;
				top[0] = Math.max(top[0], speed);
				if (f == 14) {
					System.out.printf("[nanotech-test] after crouching while sprinting: form=%s%n", NanoAttachments.get(player).form());
				}
				if (player.getZ() > 27.0 && player.getY() < GROUND + 0.05 && !dropped[0]) {
					dropped[0] = true; // just landed off the platform
				}
				if (dropped[0] && player.getZ() < 43.0) {
					peakAfterDrop[0] = Double.isNaN(peakAfterDrop[0]) ? player.getY() - GROUND : Math.max(peakAfterDrop[0], player.getY() - GROUND);
				}
				if (Double.isNaN(wallHitZ[0]) && lastVz[0] > 0.15 && v.z < 0.0) {
					wallHitZ[0] = player.getZ();
					System.out.printf("[nanotech-test] bounced off the wall at z=%.2f: %.1f blocks/s in, %.1f out%n",
						player.getZ(), lastVz[0] * 20.0, v.z * 20.0);
				}
				lastVz[0] = v.z;
				if (f == 40) {
					System.out.printf("[nanotech-test] on the platform: y=%.2f z=%.2f%n", player.getY() - GROUND, player.getZ());
				}
				logRoll(client, player);
			});
			snap(context, String.format("clip-ball-%02d", frame));
		}
		context.runOnClient(client -> System.out.printf(
			"[nanotech-test] ball run: form=%s top speed %.1f blocks/s, highest bounce after the drop %.2f, now z=%.2f%n",
			NanoAttachments.get(client.player).form(), top[0], peakAfterDrop[0], client.player.getZ()));

		// bouncing on the spot: hold jump, and each landing pushes off again
		server.runCommand("tp @a " + (BALL_X + 0.5) + " " + GROUND + " 34.5 0 0");
		context.waitTicks(10);
		FixedCamera.set(BALL_X + 6.4, GROUND + 1.5, 33.6, 81.0F, 0.0F);
		context.runOnClient(client -> client.options.fov().set(45));
		context.getInput().holdKey(options -> options.keyJump);
		final double[] peak = {0.0};
		final double[] lastY = {0.0};
		final boolean[] rising = {false};
		final int[] bounces = {0};
		for (int frame = 0; frame < 70; frame++) {
			if (frame == 50) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			context.runOnClient(client -> {
				final LocalPlayer player = client.player;
				final double y = player.getY() - GROUND;
				if (y > lastY[0]) {
					rising[0] = true;
				} else if (rising[0] && y < lastY[0]) {
					rising[0] = false;
					bounces[0]++;
					peak[0] = Math.max(peak[0], lastY[0]);
					System.out.printf("[nanotech-test] bounce %d peaked at %.2f%n", bounces[0], lastY[0]);
				}
				lastY[0] = y;
				logRoll(client, player);
				// (the camera keeps level with the ball, close, so its squash and stretch show)
				lookFrom(player.getX() + 3.2, player.getY() + 0.6, player.getZ() - 0.5, player.getX(), player.getY() + 0.4, player.getZ());
			});
			snap(context, String.format("clip-ball-bounce-%02d", frame));
		}
		context.waitTicks(20);
		context.runOnClient(client -> {
			client.options.fov().set(70);
			System.out.printf("[nanotech-test] bouncing with jump held: highest %.2f, health %.1f%n", peak[0], client.player.getHealth());
		});

		// up close from the side: rolling past, then into the wall
		server.runCommand("tp @a " + (BALL_X + 0.5) + " " + GROUND + " 30.5 0 0");
		context.waitTicks(10);
		FixedCamera.set(BALL_X + 3.0, GROUND + 0.75, 39.0, 90.0F, 8.0F);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 56; frame++) {
			if (frame == 40) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			context.runOnClient(client -> {
				aimAt(client.player.getX(), client.player.getY() + 0.4, client.player.getZ(), 0.3F);
				logRoll(client, client.player);
			});
			snap(context, String.format("clip-ball-close-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(20);

		// in first person: what rolling looks like from inside the ball
		server.runCommand("tp @a " + (BALL_X + 0.5) + " " + GROUND + " 4.5 0 0");
		context.waitTicks(10);
		playerCamera(context);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 40; frame++) {
			context.runOnClient(client -> logRoll(client, client.player));
			snap(context, String.format("clip-ball-first-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.runOnClient(client -> System.out.printf("[nanotech-test] first person: form=%s eyes %.2f above the feet, y=%.2f%n",
			NanoAttachments.get(client.player).form(), client.player.getEyeHeight(), client.player.getY() - GROUND));
		context.waitTicks(30);

		// and stand back up
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		context.waitTicks(20);
		context.runOnClient(client -> System.out.printf("[nanotech-test] crouched again: form=%s y=%.2f%n",
			NanoAttachments.get(client.player).form(), client.player.getY() - GROUND));
		playerCamera(context);
		server.runCommand("fill " + (x0 - 2) + " " + GROUND + " 0 " + (x1 + 2) + " " + (GROUND + 3) + " 44 minecraft:air");
	}

	// ------------------------------------------------------------------ the scout swarm

	/** Where the swarm course is (x of the hole), with a wall across +Z at z = 12. */
	private static final int SWARM_X = -60;

	/**
	 * The scout swarm: a husk that's spotted you loses track the moment you come apart. Then the swarm flies
	 * where you look, up through a one-block hole in a wall, hovers when you let go, and pulls back together.
	 */
	private static void swarm(final ClientGameTestContext context, final TestServerContext server) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN))));
		server.runCommand("effect clear @a");
		server.runCommand("fill " + (SWARM_X - 4) + " " + GROUND + " 12 " + (SWARM_X + 4) + " " + (GROUND + 5) + " 12 minecraft:stone_bricks");
		server.runCommand("setblock " + SWARM_X + " " + (GROUND + 2) + " 12 minecraft:air");
		for (int z = 2; z <= 22; z += 4) {
			server.runCommand("fill " + (SWARM_X - 5) + " " + GROUND + " " + z + " " + (SWARM_X - 5) + " " + (GROUND + 1) + " " + z
				+ " minecraft:" + COLORS[(z / 4) % COLORS.length] + "_wool");
		}
		// a husk that can see you but can't walk over (it would only get in the way of the pictures)
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("summon minecraft:husk " + (SWARM_X - 3.5) + " " + GROUND + " 7.5 {PersistenceRequired:1b,Rotation:[-120f,0f],"
			+ "attributes:[{id:\"minecraft:movement_speed\",base:0.0d}]}");
		// aim at the middle of the hole: forward flies straight along the look
		final double dy = (GROUND + 2.5) - (GROUND + 0.3);
		final double dz = 12.0 - 4.5;
		final float pitch = (float) -Math.toDegrees(Math.atan2(dy, dz));
		server.runCommand("tp @a " + (SWARM_X + 0.5) + " " + GROUND + " 4.5 0 " + pitch);
		context.waitTicks(60);
		server.runOnServer(s -> System.out.printf("[nanotech-test] husk before the swarm: target=%s%n", huskTarget(s)));

		FixedCamera.set(SWARM_X + 4.6, GROUND + 2.2, 7.2, 70.0F, 8.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		final double[] startY = {Double.NaN};
		final double[] passedAt = {Double.NaN};
		final double[] hoverFrom = {Double.NaN};
		boolean farSide = false;
		int farFrame = 0;
		for (int frame = 0; frame < 96; frame++) {
			if (frame == 6) {
				context.getInput().holdKey(options -> options.keyShift);
			}
			if (frame == 7) {
				context.getInput().holdKeyFor(options -> options.keyJump, 2);
			}
			if (frame == 9) {
				context.getInput().releaseKey(options -> options.keyShift);
			}
			if (frame == 14) {
				server.runOnServer(s -> System.out.printf("[nanotech-test] husk right after: target=%s%n", huskTarget(s)));
				context.getInput().holdKey(options -> options.keyUp);
			}
			if (frame == 37) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			final int f = frame;
			context.runOnClient(client -> {
				final LocalPlayer player = client.player;
				if (f == 13) {
					startY[0] = player.getY();
					System.out.printf("[nanotech-test] after crouch + jump: form=%s box=%.2fx%.2f%n", NanoAttachments.get(player).form(),
						player.getBbWidth(), player.getBbHeight());
				}
				if (Double.isNaN(passedAt[0]) && player.getZ() > 12.6) {
					passedAt[0] = player.getY() - GROUND;
					System.out.printf("[nanotech-test] through the hole: y=%.2f x=%.2f%n", passedAt[0], player.getX());
				}
				if (f == 60) {
					hoverFrom[0] = player.getY();
				}
				if (f == 88) {
					System.out.printf("[nanotech-test] hovering: form=%s moved %.3f up/down in 1.4 s, z=%.2f%n",
						NanoAttachments.get(player).form(), player.getY() - hoverFrom[0], player.getZ());
				}
				aimAt(player.getX(), player.getY() + 0.3, player.getZ(), 0.35F);
				logRoll(client, player);
			});
			if (!farSide && !Double.isNaN(passedAt[0])) {
				// it's through: watch it come out the other side
				farSide = true;
				FixedCamera.set(SWARM_X + 4.2, GROUND + 3.0, 19.8, 140.0F, 6.0F);
			}
			snap(context, farSide ? String.format("clip-swarm-far-%02d", farFrame++) : String.format("clip-swarm-%02d", frame));
		}
		server.runOnServer(s -> System.out.printf("[nanotech-test] husk 4 seconds later: target=%s%n", huskTarget(s)));

		// pull back together in the air, and drop to the ground
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(1);
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(2);
		context.getInput().releaseKey(options -> options.keyShift);
		for (int frame = 0; frame < 30; frame++) {
			context.runOnClient(client -> {
				aimAt(client.player.getX(), client.player.getY() + 0.9, client.player.getZ(), 0.35F);
				logRoll(client, client.player);
			});
			snap(context, String.format("clip-swarm-back-%02d", frame));
		}
		context.runOnClient(client -> System.out.printf("[nanotech-test] after crouch + jump again: form=%s y=%.2f health=%.1f%n",
			NanoAttachments.get(client.player).form(), client.player.getY() - GROUND, client.player.getHealth()));
		playerCamera(context);
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("fill " + (SWARM_X - 5) + " " + GROUND + " 0 " + (SWARM_X + 4) + " " + (GROUND + 5) + " 22 minecraft:air");
	}

	// ------------------------------------------------------------------ the shield wall

	private static final int WALL_X = -80;

	/**
	 * The shield wall: a dispenser fires arrows at you while the wall key is held. They should stick in the
	 * wall, nothing should get through, and walking should do nothing while it's up. Letting go takes the
	 * wall down, and its blocks with it. (A skeleton won't do: once the wall is up it can't see you, so it
	 * stops shooting, which is right, but shows nothing.)
	 */
	private static void wall(final ClientGameTestContext context, final TestServerContext server) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN))));
		server.runCommand("effect clear @a");
		server.runCommand("kill @e[type=minecraft:arrow]");
		for (int z = 0; z <= 16; z += 4) {
			server.runCommand("fill " + (WALL_X - 4) + " " + GROUND + " " + z + " " + (WALL_X - 4) + " " + (GROUND + 1) + " " + z
				+ " minecraft:" + COLORS[(z / 4) % COLORS.length] + "_wool");
		}
		server.runCommand("tp @a " + (WALL_X + 0.5) + " " + GROUND + " 4.5 0 0");
		context.waitTicks(10);
		final float startHealth = server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).getHealth());
		server.runCommand("setblock " + WALL_X + " " + (GROUND + 1) + " 14 minecraft:dispenser[facing=north]"
			+ "{Items:[{Slot:0b,id:\"minecraft:arrow\",count:64}]}");
		server.runCommand("fill " + WALL_X + " " + GROUND + " 14 " + WALL_X + " " + GROUND + " 15 minecraft:stone_bricks");
		context.getInput().holdKey(options -> com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY);
		context.waitTicks(6);
		context.runOnClient(client -> System.out.printf("[nanotech-test] wall key held: form=%s%n", NanoAttachments.get(client.player).form()));
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerLevel level = s.overworld();
			int blocks = 0;
			for (int x = -1; x <= 1; x++) {
				for (int y = 0; y < 2; y++) {
					if (level.getBlockState(new net.minecraft.core.BlockPos(WALL_X + x, GROUND + y, 5)).is(com.jaymospowers.power.nanite.block.NanoBlocks.NANITE)) {
						blocks++;
					}
				}
			}
			System.out.printf("[nanotech-test] wall blocks in front: %d of 6%n", blocks);
		});

		FixedCamera.set(WALL_X + 2.6, GROUND + 1.7, 10.2, 156.0F, 8.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		final double[] startZ = {Double.NaN};
		for (int frame = 0; frame < 84; frame++) {
			if (frame == 30) {
				context.getInput().holdKey(options -> options.keyUp); // walking does nothing behind a wall
			}
			if (frame == 40) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == 56) {
				playerCamera(context); // first person: your own wall is right there in front of you
			}
			if (frame >= 4 && frame <= 58 && frame % 6 == 4) {
				// one shot: a quick pulse on the dispenser
				server.runCommand("setblock " + WALL_X + " " + (GROUND + 1) + " 15 minecraft:redstone_block");
				server.runCommand("setblock " + WALL_X + " " + (GROUND + 1) + " 15 minecraft:air");
			}
			if (frame == 70) {
				context.getInput().releaseKey(options -> com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY);
			}
			final int f = frame;
			context.runOnClient(client -> {
				if (f == 29) {
					startZ[0] = client.player.getZ();
				}
				if (f == 42) {
					System.out.printf("[nanotech-test] tried to walk into the wall: moved %.3f%n", client.player.getZ() - startZ[0]);
				}
			});
			if (frame == 66) {
				server.runOnServer(s -> {
					final int stuck = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.AbstractArrow.class,
						new net.minecraft.world.phys.AABB(WALL_X - 2, GROUND, 5.0, WALL_X + 3, GROUND + 2.5, 7.0)).size();
					System.out.printf("[nanotech-test] arrows stuck in the wall: %d, kinetic charge soaked up %d%n", stuck,
						NanoAttachments.charge(s.getPlayerList().getPlayers().getFirst()));
				});
			}
			snap(context, frame >= 56 && frame < 70 ? String.format("clip-wall-first-%02d", frame - 56) : String.format("clip-wall-%02d", frame));
			if (frame == 69) {
				FixedCamera.set(WALL_X + 2.6, GROUND + 1.7, 10.2, 156.0F, 8.0F);
				context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			}
		}
		context.waitTicks(10);
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerLevel level = s.overworld();
			final net.minecraft.server.level.ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			int left = 0;
			for (int x = -1; x <= 1; x++) {
				for (int y = 0; y < 2; y++) {
					if (!level.getBlockState(new net.minecraft.core.BlockPos(WALL_X + x, GROUND + y, 5)).isAir()) {
						left++;
					}
				}
			}
			System.out.printf("[nanotech-test] wall down: form=%s blocks left %d, health %.1f (was %.1f)%n",
				NanoAttachments.get(player).form(), left, player.getHealth(), startHealth);
		});
		playerCamera(context);
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runCommand("fill " + (WALL_X - 4) + " " + GROUND + " 0 " + (WALL_X + 4) + " " + (GROUND + 3) + " 18 minecraft:air");
	}

	// ------------------------------------------------------------------ the bridge

	private static final int BRIDGE_X = -100;
	/** The two cliffs' tops (the floor you stand on is one below your feet). */
	private static final int CLIFF = GROUND + 4;

	/**
	 * The bridge: two cliffs with a 6-block gap. Crouch at the edge and push forward: the body stretches across.
	 * Then walk over it to the far side, where it pulls in after you. Also: a gap too wide gets a message and
	 * no bridge.
	 */
	private static void bridge(final ClientGameTestContext context, final TestServerContext server) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN))));
		server.runCommand("effect clear @a");
		// near cliff z 0..5, gap z 6..11, far cliff z 12..17
		server.runCommand("fill " + (BRIDGE_X - 2) + " " + GROUND + " 0 " + (BRIDGE_X + 2) + " " + (CLIFF - 1) + " 5 minecraft:stone");
		server.runCommand("fill " + (BRIDGE_X - 2) + " " + GROUND + " 12 " + (BRIDGE_X + 2) + " " + (CLIFF - 1) + " 17 minecraft:stone");
		server.runCommand("fill " + (BRIDGE_X - 2) + " " + (CLIFF - 1) + " 0 " + (BRIDGE_X + 2) + " " + (CLIFF - 1) + " 5 minecraft:grass_block");
		server.runCommand("fill " + (BRIDGE_X - 2) + " " + (CLIFF - 1) + " 12 " + (BRIDGE_X + 2) + " " + (CLIFF - 1) + " 17 minecraft:grass_block");
		server.runCommand("tp @a " + (BRIDGE_X + 0.5) + " " + CLIFF + " 5.6 0 25");
		context.waitTicks(20);

		// right after placing a block at the edge, leaning over doesn't make a bridge: that's someone building their own
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player -> {
			final net.minecraft.core.BlockPos edge = new net.minecraft.core.BlockPos(BRIDGE_X, CLIFF - 1, 5);
			net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(player, player.level(), net.minecraft.world.InteractionHand.MAIN_HAND,
				new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(edge), net.minecraft.core.Direction.UP, edge, false));
		}));
		context.getInput().holdKey(options -> options.keyShift);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(15);
		context.runOnClient(client -> System.out.printf("[nanotech-test] leaning over right after placing a block: form=%s%n",
			NanoAttachments.get(client.player).form()));
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().releaseKey(options -> options.keyUp);
		server.runCommand("tp @a " + (BRIDGE_X + 0.5) + " " + CLIFF + " 5.6 0 25");
		context.waitTicks(25);

		FixedCamera.set(BRIDGE_X + 7.5, CLIFF + 1.6, 8.5, 90.0F, 10.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		final double[] lastZ = {0.0};
		for (int frame = 0; frame < 70; frame++) {
			if (frame == 2) {
				context.getInput().holdKey(options -> options.keyShift);
				context.getInput().holdKey(options -> options.keyUp);
			}
			if (frame == 16) {
				context.getInput().releaseKey(options -> options.keyShift);
				context.getInput().releaseKey(options -> options.keyUp);
			}
			if (frame == 26) {
				context.getInput().holdKey(options -> options.keyUp); // walk across
			}
			if (frame == 46) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			final int f = frame;
			context.runOnClient(client -> {
				if (f == 20) {
					System.out.printf("[nanotech-test] after leaning over the edge: form=%s%n", NanoAttachments.get(client.player).form());
				}
				lastZ[0] = client.player.getZ();
			});
			if (frame == 20) {
				server.runOnServer(s -> {
					int blocks = 0;
					for (int z = 6; z <= 11; z++) {
						if (s.overworld().getBlockState(new net.minecraft.core.BlockPos(BRIDGE_X, CLIFF - 1, z)).is(com.jaymospowers.power.nanite.block.NanoBlocks.NANITE)) {
							blocks++;
						}
					}
					System.out.printf("[nanotech-test] bridge blocks across the gap: %d of 6%n", blocks);
				});
			}
			snap(context, String.format("clip-bridge-%02d", frame));
		}
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] across: form=%s y=%.2f z=%.2f%n",
			NanoAttachments.get(client.player).form(), client.player.getY() - CLIFF, client.player.getZ()));
		server.runOnServer(s -> {
			int left = 0;
			for (int z = 6; z <= 11; z++) {
				if (!s.overworld().getBlockState(new net.minecraft.core.BlockPos(BRIDGE_X, CLIFF - 1, z)).isAir()) {
					left++;
				}
			}
			System.out.printf("[nanotech-test] bridge blocks left after crossing: %d%n", left);
		});

		// in first person: you can see your own bridge under you
		server.runCommand("tp @a " + (BRIDGE_X + 0.5) + " " + CLIFF + " 12.4 180 30");
		context.waitTicks(10);
		playerCamera(context);
		context.getInput().holdKey(options -> options.keyShift);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(16);
		context.getInput().releaseKey(options -> options.keyShift);
		for (int frame = 0; frame < 30; frame++) {
			if (frame == 19) {
				context.getInput().releaseKey(options -> options.keyUp);
			}
			snap(context, String.format("clip-bridge-first-%02d", frame));
		}
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] back across in first person: form=%s z=%.2f%n",
			NanoAttachments.get(client.player).form(), client.player.getZ()));

		// too wide: no bridge, a message
		server.runCommand("fill " + (BRIDGE_X - 2) + " " + GROUND + " 12 " + (BRIDGE_X + 2) + " " + (CLIFF - 1) + " 17 minecraft:air");
		server.runCommand("tp @a " + (BRIDGE_X + 0.5) + " " + CLIFF + " 5.6 0 25");
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyShift);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(16);
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().releaseKey(options -> options.keyUp);
		context.runOnClient(client -> System.out.printf("[nanotech-test] nothing to reach: form=%s%n", NanoAttachments.get(client.player).form()));
		server.runCommand("fill " + (BRIDGE_X - 2) + " " + GROUND + " 0 " + (BRIDGE_X + 2) + " " + (CLIFF + 2) + " 17 minecraft:air");
	}

	private static String huskTarget(final net.minecraft.server.MinecraftServer server) {
		for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
			for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
				if (entity instanceof net.minecraft.world.entity.monster.zombie.Husk husk) {
					return husk.getTarget() == null ? "none" : husk.getTarget().getName().getString();
				}
			}
		}
		return "no husk";
	}

	/** For the video: how loud the rolling sound is this tick. */
	private static void logRoll(final Minecraft client, final LocalPlayer player) {
		final float[] roll = com.jaymospowers.client.power.nanite.LoopSounds.level(player);
		final double distance = Math.sqrt(client.gameRenderer.mainCamera().position().distanceToSqr(player.getX(), player.getY() + 0.2, player.getZ()));
		System.out.printf("[nanotech-roll] %d %.3f %.3f %.2f%n", client.level.getGameTime(), roll[0], roll[1], distance);
	}

	/** At night: the light between the cubes, a band sweeping up now and then, and a hit that shows the glow inside. */
	private static void night(final ClientGameTestContext context, final TestServerContext server) {
		server.runCommand("time set 18000");
		server.runCommand("effect clear @a");
		server.runCommand("tp @a 60.5 " + GROUND + " 20.5 180 0");
		context.waitTicks(10);
		fixedCamera(context, server, 60.5, GROUND + 1.25, 17.3, 0.0F, 5.0F);
		for (int frame = 0; frame < 80; frame++) {
			if (frame == 40) {
				server.runCommand("damage @p 1 minecraft:mob_attack at 60.5 " + (GROUND + 1) + " 18.0");
			}
			snap(context, String.format("clip-night-%02d", frame));
		}
		playerCamera(context);
		server.runCommand("time set noon");
		server.runCommand("effect give @a minecraft:instant_health 1 1 true");
		context.waitTicks(10);
	}

	private static void fixedCamera(
		final ClientGameTestContext context, final TestServerContext server,
		final double x, final double y, final double z, final float yaw, final float pitch
	) {
		FixedCamera.set(x, y, z, yaw, pitch);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(2);
	}

	static void playerCamera(final ClientGameTestContext context) {
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(2);
	}

	/** The player is hit twice, then dies: the hit and power-down sounds, and the death burst, on a real player. */
	private static void playerHurt(final ClientGameTestContext context, final TestServerContext server) {
		// back to the normal body first (the test before this one ends as a block disguise)
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.HUMAN))));
		server.runCommand("effect clear @a");
		server.runCommand("effect give @a minecraft:instant_health 1 1 true");
		server.runCommand("tp @a 30.5 " + GROUND + " -40.5 -34 0");
		// for filming: no knockback, so the player stays in the shot
		server.runCommand("attribute @p minecraft:knockback_resistance base set 1");
		context.waitTicks(40); // let the change back from the block finish
		fixedCamera(context, server, 32.5, GROUND + 1.5, -37.5, 146.0F, 8.0F);
		FixedCamera.hideDeathScreen = true;
		for (int frame = 0; frame < 80; frame++) {
			if (frame == 2) {
				// hit from the camera's left
				server.runCommand("damage @p 2 minecraft:mob_attack at 27.5 " + (GROUND + 1) + " -40.5");
			}
			if (frame == 26) {
				// hit from the front
				server.runCommand("damage @p 2 minecraft:mob_attack at 32.0 " + (GROUND + 1) + " -38.0");
			}
			if (frame == 48) {
				server.runCommand("kill @p");
			}
			snap(context, String.format("clip-player-hurt-%02d", frame));
		}
		context.runOnClient(client -> client.player.respawn());
		context.waitTicks(20);
		context.runOnClient(client -> {
			if (client.gui.screen() instanceof DeathScreen) {
				client.gui.setScreen(null);
			}
		});
		FixedCamera.hideDeathScreen = false;
		context.waitTicks(5);
		report(context, "after dying and respawning");
		context.runOnClient(client -> System.out.println("[nanotech-test] still absorbed after respawning: "
			+ NanoAttachments.get(client.player).absorbed()));
		playerCamera(context);
	}

	/**
	 * What drawing cube bodies costs: six mannequins near, in the middle distance and far away, at the
	 * normal view, drawn the 0.6.0 way (every cube) and at each quality. Prints cubes and time per body and
	 * takes a picture of each; then zooms in on them for close-up pictures of each level of detail.
	 */
	private static void performance(final ClientGameTestContext context, final TestServerContext server) {
		final String[] modes = {"every-cube", "high", "normal", "low"};
		final double[] distances = {8.0, 30.0, 60.0};
		server.runCommand("tp @a 0.5 " + GROUND + " -114.5 180 0"); // behind the camera, out of the picture
		for (final double distance : distances) {
			server.runCommand("tp @e[type=minecraft:mannequin] 0.5 -300 0.5");
			for (int i = 0; i < 6; i++) {
				server.runCommand(String.format(Locale.ROOT, "summon minecraft:mannequin %.1f %d %.1f {Rotation:[180f,0f]}",
					0.5 + (i - 2.5) * 1.2, GROUND, -100.5 + distance));
			}
			context.runOnClient(client -> client.options.fov().set(70));
			fixedCamera(context, server, 0.5, GROUND + 1.2, -100.5, 0.0F, 0.0F);
			context.waitTicks(20);
			for (final String mode : modes) {
				context.runOnClient(client -> {
					VoxelRenderer.everyCube = mode.equals("every-cube");
					NanoSettings.quality = mode.equals("low") ? VoxelLevels.LOW : mode.equals("normal") ? VoxelLevels.NORMAL : VoxelLevels.HIGH;
				});
				context.waitTicks(5);
				context.runOnClient(client -> VoxelRenderer.resetStats());
				context.waitTicks(20);
				context.runOnClient(client -> System.out.printf(Locale.ROOT,
					"[nanotech-perf] distance=%.0f mode=%s bodies drawn=%d cubes per body=%.0f microseconds per body=%.1f%n",
					distance, mode, VoxelRenderer.statCalls,
					VoxelRenderer.statCalls == 0 ? 0.0 : (double) VoxelRenderer.statCubes / VoxelRenderer.statCalls,
					VoxelRenderer.statCalls == 0 ? 0.0 : VoxelRenderer.statNanos / 1000.0 / VoxelRenderer.statCalls));
				context.takeScreenshot(String.format(Locale.ROOT, "perf-%02.0f-%s", distance, mode));
			}
		}
		// zoomed in on the 30-block row: each level up close (what a far player would look like through a zoom,
		// if the zoom didn't bring back every cube, which it does)
		context.runOnClient(client -> {
			VoxelRenderer.everyCube = false;
			NanoSettings.quality = VoxelLevels.NORMAL;
		});
		server.runCommand("tp @e[type=minecraft:mannequin] 0.5 -300 0.5");
		for (int i = 0; i < 3; i++) {
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:mannequin %.1f %d %.1f {Rotation:[180f,0f]}",
				0.5 + (i - 1) * 1.2, GROUND, -100.5 + 30.0));
		}
		context.runOnClient(client -> client.options.fov().set(30));
		context.waitTicks(30);
		for (int level = 0; level <= 2; level++) {
			final int l = level;
			context.runOnClient(client -> VoxelLevels.forced = l);
			context.waitTicks(5);
			context.takeScreenshot("perf-zoom-level" + level);
		}
		context.runOnClient(client -> {
			VoxelLevels.forced = -1;
			client.options.fov().set(70);
		});
		server.runCommand("tp @e[type=minecraft:mannequin] 0.5 -300 0.5");
		playerCamera(context);
	}

	/** Takes one clip frame and notes the game time it was taken at (so the video can play at true speed). */
	// ------------------------------------------------------------------ nano tools

	private static final int TOOLS_X = -140;

	/**
	 * Nano tools: with an empty hand, digging stone turns the forearm into a pickaxe (stone breaks as fast as
	 * with a diamond pickaxe, and drops cobblestone), a log into an axe, dirt into a shovel, and hitting a
	 * zombie into a blade that hits like a diamond sword.
	 */
	private static void tools(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("tp @a " + (TOOLS_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(20);
		server.runCommand("fill " + (TOOLS_X - 3) + " " + GROUND + " -2 " + (TOOLS_X + 3) + " " + (GROUND + 3) + " 6 minecraft:air");
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		FixedCamera.holdAttack = true;
		FixedCamera.set(TOOLS_X - 2.3, GROUND + 1.75, 1.6, -90.0F, 9.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		digClip(context, server, "minecraft:stone", "clip-tools-stone", true);
		digClip(context, server, "minecraft:oak_log", "clip-tools-log", true);
		digClip(context, server, "minecraft:dirt", "clip-tools-dirt", true);

		// first person: the pickaxe in front of you
		server.runCommand("clear @a");
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true); // the hand only shows with the HUD on, like F1
		});
		digClip(context, server, "minecraft:stone", "clip-tools-first", false);
		digClip(context, server, "minecraft:oak_log", "clip-tools-first-log", false);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			setHud(client, false);
		});

		// the blade: hit a zombie that stands still
		server.runCommand("summon minecraft:husk " + (TOOLS_X + 0.5) + " " + GROUND + " 2.5 {NoAI:1b,Silent:1b,Rotation:[180f,0f],Tags:[\"nanotool\"]}");
		server.runCommand("tp @a " + (TOOLS_X + 0.5) + " " + GROUND + " 0.5 0 15");
		FixedCamera.set(TOOLS_X - 2.3, GROUND + 1.75, 1.6, -90.0F, 9.0F);
		context.waitTicks(25);
		final float[] before = {0.0F};
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
			new net.minecraft.world.phys.AABB(TOOLS_X - 2, GROUND - 1, 0, TOOLS_X + 3, GROUND + 3, 5)).forEach(z -> before[0] = z.getHealth()));
		for (int frame = 0; frame < 30; frame++) {
			if (frame == 4) {
				context.getInput().pressKey(options -> options.keyAttack);
			}
			if (frame == 12) {
				server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
					new net.minecraft.world.phys.AABB(TOOLS_X - 2, GROUND - 1, 0, TOOLS_X + 3, GROUND + 3, 5)).forEach(z ->
					System.out.printf("[nanotech-test] blade hit a husk: health %.2f -> %.2f%n", before[0], z.getHealth())));
			}
			snap(context, String.format("clip-tools-blade-%02d", frame));
		}
		server.runCommand("kill @e[tag=nanotool]");
		// holding something: the hand stays a hand (and a fist digs stone as slowly as ever)
		// (put straight into the hand: while the hand is a tool, anything given or picked up goes into another slot)
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:stick");
		context.waitTicks(5);
		server.runCommand("setblock " + TOOLS_X + " " + (GROUND + 1) + " 2 minecraft:stone");
		server.runCommand("tp @a " + (TOOLS_X + 0.5) + " " + GROUND + " 0.5 0 4");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyAttack);
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keyAttack);
		server.runOnServer(s -> System.out.printf("[nanotech-test] holding a stick, stone after 1 s of digging: %s%n",
			s.overworld().getBlockState(new net.minecraft.core.BlockPos(TOOLS_X, GROUND + 1, 2)).getBlock().getName().getString()));
		server.runCommand("clear @a");
		server.runCommand("fill " + (TOOLS_X - 3) + " " + GROUND + " -2 " + (TOOLS_X + 3) + " " + (GROUND + 3) + " 6 minecraft:air");
		FixedCamera.active = false;
		FixedCamera.holdAttack = false;
	}

	/** Puts a block in front of the player, digs it with an empty hand while filming, and logs how long it took and what it dropped. */
	private static void digClip(final ClientGameTestContext context, final TestServerContext server, final String block, final String clip, final boolean third) {
		server.runCommand("tp @a " + (TOOLS_X + 0.5) + " " + GROUND + " 0.5 0 4");
		context.waitTicks(6);
		server.runCommand("setblock " + TOOLS_X + " " + (GROUND + 1) + " 2 " + block);
		context.waitTicks(6);
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
			final net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(TOOLS_X, GROUND + 1, 2);
			final net.minecraft.world.level.block.state.BlockState st = s.overworld().getBlockState(at);
			System.out.printf("[nanotech-test] %s: empty hand, nano tools %s: dig speed %.2f, progress per tick %.4f, gets drops %s%n", clip,
				com.jaymospowers.power.nanite.form.NanoTools.active(p) ? "on" : "off", p.getDestroySpeed(st), st.getDestroyProgress(p, s.overworld(), at), p.hasCorrectToolForDrops(st));
		}));
		final long[] startedAt = {-1};
		final long[] brokeAt = {-1};
		final String[] handWhileDigging = {""};
		for (int frame = 0; frame < 26; frame++) {
			if (frame == 3) {
				context.getInput().holdKey(options -> options.keyAttack);
				context.runOnClient(client -> startedAt[0] = client.level.getGameTime());
			}
			final int f = frame;
			context.runOnClient(client -> {
				if (brokeAt[0] < 0 && startedAt[0] >= 0 && client.level.getBlockState(new net.minecraft.core.BlockPos(TOOLS_X, GROUND + 1, 2)).isAir()) {
					brokeAt[0] = client.level.getGameTime();
				}
				if (f == 6) {
					handWhileDigging[0] = com.jaymospowers.client.power.nanite.look.ToolLook.local().to().name();
				}
			});
			if (brokeAt[0] >= 0) {
				context.getInput().releaseKey(options -> options.keyAttack);
			}
			snap(context, String.format("%s-%02d", clip, frame));
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(4);
		server.runOnServer(s -> {
			final java.util.List<net.minecraft.world.entity.item.ItemEntity> drops = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(TOOLS_X - 3, GROUND - 1, -1, TOOLS_X + 4, GROUND + 3, 6));
			final StringBuilder names = new StringBuilder();
			for (net.minecraft.world.entity.item.ItemEntity drop : drops) {
				names.append(names.isEmpty() ? "" : ", ").append(drop.getItem().getCount()).append(' ').append(drop.getItem().getHoverName().getString());
			}
			System.out.printf("[nanotech-test] %s: the hand became %s and dug %s in %d ticks; it dropped: %s%n", clip, handWhileDigging[0], block,
				brokeAt[0] < 0 ? -1 : brokeAt[0] - startedAt[0], names.isEmpty() ? "nothing" : names);
		});
		server.runCommand("kill @e[type=item]");
		server.runCommand("clear @a");
	}

	// ------------------------------------------------------------------ body text: /nano say and /nano emote

	private static final int SAY_X = -160;

	/** Types a chat command the way a player would. */
	private static void typeCommand(final ClientGameTestContext context, final String command) {
		context.getInput().pressKey(options -> options.keyChat);
		context.waitTicks(3);
		context.getInput().typeChars(command);
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN);
		context.waitTicks(2);
	}

	private static void logForm(final ClientGameTestContext context, final String when) {
		context.runOnClient(client -> {
			final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(client.player);
			System.out.printf("[nanotech-test] %s: form=%s text=\"%s\" pos=(%.2f, %.2f)%n", when, state.form(), state.text(),
				client.player.getX(), client.player.getZ());
		});
	}

	/**
	 * Body text: /nano say spells it out in giant letters above you (facing whoever looks), /nano emote makes a
	 * picture (your own face too), long text goes onto two lines, first person shows it in front of you, moving
	 * ends it early, and the emote key says the last one again.
	 */
	private static void say(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (SAY_X + 0.5) + " " + GROUND + " 0.5 0 0");
		server.runCommand("fill " + (SAY_X - 4) + " " + GROUND + " -4 " + (SAY_X + 4) + " " + (GROUND + 6) + " 8 minecraft:air");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		// in front of the player and a little to the side: the body and the letters above it both in view
		FixedCamera.set(SAY_X + 0.5 + 1.4, GROUND + 2.2, 0.5 + 4.3, 162.0F, -9.0F);
		context.waitTicks(20);

		typeCommand(context, "/nano say GG");
		logForm(context, "right after /nano say GG");
		for (int frame = 0; frame < 52; frame++) {
			snap(context, String.format("clip-say-gg-%02d", frame));
		}
		logForm(context, "about 5 seconds later");

		typeCommand(context, "/nano emote heart");
		for (int frame = 0; frame < 30; frame++) {
			snap(context, String.format("clip-say-heart-%02d", frame));
		}
		context.waitTicks(40);
		typeCommand(context, "/nano emote face");
		for (int frame = 0; frame < 30; frame++) {
			snap(context, String.format("clip-say-face-%02d", frame));
		}
		context.waitTicks(40);
		typeCommand(context, "/nano say hello world <3");
		logForm(context, "two lines");
		context.waitTicks(30);
		snap(context, "say-two-lines");
		// from the side: still facing the camera
		FixedCamera.set(SAY_X + 0.5 + 5.0, GROUND + 2.6, 0.5 - 1.0, 79.0F, -6.0F);
		context.waitTicks(3);
		snap(context, "say-two-lines-side");
		context.waitTicks(60);

		// first person: it stands in front of you
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		server.runCommand("tp @a " + (SAY_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		typeCommand(context, "/nano say HI");
		for (int frame = 0; frame < 20; frame++) {
			snap(context, String.format("clip-say-first-%02d", frame));
		}
		context.waitTicks(60);

		// moving ends it early
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		FixedCamera.set(SAY_X + 0.5 + 1.4, GROUND + 2.2, 0.5 + 4.3, 162.0F, -9.0F);
		typeCommand(context, "/nano say GG");
		context.waitTicks(25);
		logForm(context, "standing still after 1 s");
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(6);
		logForm(context, "a moment after pressing forward");
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(30);

		// the emote key says the last one again
		server.runCommand("tp @a " + (SAY_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.EMOTE_KEY);
		context.waitTicks(4);
		logForm(context, "after pressing the emote key");
		context.waitTicks(100);
		logForm(context, "after it ran out");
		FixedCamera.active = false;
	}

	// ------------------------------------------------------------------ the scan pulse

	private static final int SCAN_X = -200;

	/**
	 * The scan pulse: a wall of stone with ores hidden in it and a husk and a cow shut away behind it.
	 * Pressing the scan key sends a ring out, and they light up through the stone (first person, then from above).
	 */
	private static void scan(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (SCAN_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		server.runCommand("fill " + (SCAN_X - 9) + " " + GROUND + " -3 " + (SCAN_X + 9) + " " + (GROUND + 8) + " 16 minecraft:air");
		server.runCommand("fill " + (SCAN_X - 8) + " " + GROUND + " 2 " + (SCAN_X + 8) + " " + (GROUND + 6) + " 14 minecraft:stone");
		final String[][] ores = {
			{"diamond_ore", "-2 1 6"}, {"diamond_ore", "-1 1 6"}, {"deepslate_diamond_ore", "-2 2 6"},
			{"iron_ore", "2 3 5"}, {"iron_ore", "3 3 5"}, {"iron_ore", "2 4 5"},
			{"gold_ore", "0 4 9"}, {"gold_ore", "1 4 9"},
			{"coal_ore", "5 1 4"}, {"coal_ore", "5 2 4"}, {"coal_ore", "5 1 5"}, {"coal_ore", "6 2 5"},
			{"redstone_ore", "-5 0 7"}, {"redstone_ore", "-5 1 7"}, {"lapis_ore", "-3 4 11"}, {"lapis_ore", "-4 4 11"},
			{"emerald_ore", "1 1 12"}, {"copper_ore", "6 3 10"}, {"copper_ore", "6 4 10"},
		};
		for (String[] ore : ores) {
			final String[] at = ore[1].split(" ");
			server.runCommand("setblock " + (SCAN_X + Integer.parseInt(at[0])) + " " + (GROUND + Integer.parseInt(at[1])) + " "
				+ Integer.parseInt(at[2]) + " minecraft:" + ore[0]);
		}
		// pockets inside the stone with creatures shut in them
		server.runCommand("fill " + (SCAN_X + 3) + " " + GROUND + " 8 " + (SCAN_X + 4) + " " + (GROUND + 2) + " 9 minecraft:air");
		server.runCommand("fill " + (SCAN_X - 5) + " " + GROUND + " 9 " + (SCAN_X - 3) + " " + (GROUND + 1) + " 10 minecraft:air");
		server.runCommand("summon minecraft:husk " + (SCAN_X + 3.5) + " " + GROUND + " 8.5 {NoAI:1b,Silent:1b,Tags:[\"nanoscan\"]}");
		server.runCommand("summon minecraft:cow " + (SCAN_X - 4) + " " + GROUND + " 9.5 {NoAI:1b,Silent:1b,Tags:[\"nanoscan\"]}");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.FIRST_PERSON);
		});
		FixedCamera.active = false;
		server.runCommand("tp @a " + (SCAN_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(30);
		snap(context, "scan-before");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SCAN_KEY);
		for (int frame = 0; frame < 34; frame++) {
			snap(context, String.format("clip-scan-%02d", frame));
			if (frame == 10) {
				context.runOnClient(client -> System.out.printf("[nanotech-test] scan: %d ores lit, husk lit %s%n", com.jaymospowers.client.power.nanite.look.ScanPulse.oreCount(),
					client.level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class, client.player.getBoundingBox().inflate(20))
						.stream().anyMatch(client::shouldEntityAppearGlowing)));
			}
		}
		// from above and behind
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		FixedCamera.set(SCAN_X + 0.5, GROUND + 10.0, -6.0, 0.0F, 42.0F);
		context.waitTicks(40);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SCAN_KEY);
		for (int frame = 0; frame < 30; frame++) {
			snap(context, String.format("clip-scan-above-%02d", frame));
		}
		context.waitTicks(120);
		snap(context, "scan-faded");
		context.runOnClient(client -> System.out.printf("[nanotech-test] scan after 8 s: husk lit %s%n",
			client.level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class, client.player.getBoundingBox().inflate(20))
				.stream().anyMatch(client::shouldEntityAppearGlowing)));
		FixedCamera.active = false;
		server.runCommand("kill @e[tag=nanoscan]");
		server.runCommand("fill " + (SCAN_X - 9) + " " + GROUND + " -3 " + (SCAN_X + 9) + " " + (GROUND + 8) + " 16 minecraft:air");
	}

	// ------------------------------------------------------------------ suit up

	private static final int SUIT_X = -220;

	private static void logSuit(final ClientGameTestContext context, final TestServerContext server, final String when) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] %s: suited=%s armor=%d toughness=%.1f night vision=%s air=%d/%d%n", when, NanoAttachments.get(p).suited(),
			p.getArmorValue(), p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS),
			p.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION), p.getAirSupply(), p.getMaxAirSupply())));
	}

	/**
	 * Suiting up: the plating ripples out from the chest (from the front, then the side), the display in first
	 * person, never running out of air under water, and the suit coming back off.
	 */
	/** The suit's colors as the world and this game see them, and what the powers screen says. */
	private static void logSuitColors(final ClientGameTestContext context, final TestServerContext server, final String when) {
		final int[] world = {-1};
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> world[0] = com.jaymospowers.power.nanite.form.SuitColors.of(p)));
		final int here = context.computeOnClient(client -> com.jaymospowers.power.nanite.form.SuitColors.of(client.player));
		System.out.printf("[nanotech-test] suit colors: %s: the world has plates %d lights %d, this game sees plates %d lights %d,"
				+ " settings plates %d lights %d%n", when, com.jaymospowers.power.nanite.form.SuitColors.plates(world[0]), com.jaymospowers.power.nanite.form.SuitColors.lights(world[0]),
			com.jaymospowers.power.nanite.form.SuitColors.plates(here), com.jaymospowers.power.nanite.form.SuitColors.lights(here),
			context.computeOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.suitPlates), context.computeOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.suitLights));
	}

	/**
	 * Suit colors: the suit in its own colors, then a few picked ones (plates and lights), with the cube look off too, at
	 * night (the lights glow in their own color), in first person (gauntlets and display), and the powers screen's buttons.
	 */
	private static void suitColors(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("time set noon");
		server.runCommand("tp @a " + (SUIT_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		server.runCommand("fill " + (SUIT_X - 4) + " " + GROUND + " -4 " + (SUIT_X + 4) + " " + (GROUND + 5) + " 6 minecraft:air");
		context.runOnClient(client -> {
			com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(0, 0);
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		FixedCamera.set(SUIT_X + 0.5 + 0.8, GROUND + 1.25, 0.5 + 3.1, 165.0F, 4.0F);
		context.waitTicks(10);
		if (!context.computeOnClient(client -> NanoAttachments.get(client.player).suited())) {
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		}
		context.waitTicks(50);
		logSuitColors(context, server, "own colors");
		snap(context, "suitcolor-own");
		final int[][] picks = {{15, 5}, {16, 15}, {1, 4}, {11, 6}, {2, 10}};
		final String[] names = {"red-yellow", "black-red", "white-lightblue", "purple-lime", "orange-cyan"};
		for (int i = 0; i < picks.length; i++) {
			final int plates = picks[i][0];
			final int lights = picks[i][1];
			context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(plates, lights));
			context.waitTicks(8);
			logSuitColors(context, server, names[i]);
			snap(context, "suitcolor-" + names[i]);
		}
		// from the side and the back, red and yellow
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(15, 5));
		FixedCamera.set(SUIT_X + 0.5 + 3.0, GROUND + 1.3, 0.5 + 0.4, 90.0F, 4.0F);
		context.waitTicks(6);
		snap(context, "suitcolor-side");
		FixedCamera.set(SUIT_X + 0.5 - 1.2, GROUND + 1.4, 0.5 - 2.8, -20.0F, 6.0F);
		context.waitTicks(4);
		snap(context, "suitcolor-back");
		// the cube look off: plain armor, painted the same way
		FixedCamera.set(SUIT_X + 0.5 + 0.8, GROUND + 1.25, 0.5 + 3.1, 165.0F, 4.0F);
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.enabled = false);
		context.waitTicks(6);
		snap(context, "suitcolor-plain-red-yellow");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(0, 0));
		context.waitTicks(6);
		snap(context, "suitcolor-plain-own");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.enabled = true);
		// at night, the lights glow in their own color
		server.runCommand("time set midnight");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(16, 15));
		context.waitTicks(10);
		snap(context, "suitcolor-night-black-red");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(0, 0));
		context.waitTicks(6);
		snap(context, "suitcolor-night-own");
		server.runCommand("time set noon");
		// in a form, the armor's cubes go along in their colors (the ball)
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(11, 6));
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(25);
		snap(context, "suitcolor-ball");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(20);
		// first person: the gauntlets and the display, in red and yellow
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(15, 5));
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true);
		});
		server.runCommand("tp @a " + (SUIT_X + 0.5) + " " + GROUND + " 0.5 10 8");
		context.waitTicks(20);
		snap(context, "suitcolor-first");
		// the powers screen: the two buttons, and a click on the plates' one (the suit's own, then the first dye)
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(0, 0));
		context.waitTicks(4);
		context.runOnClient(client -> client.gui.setScreen(new com.jaymospowers.client.power.nanite.NanoScreen(null)));
		context.waitTicks(6);
		context.getInput().setCursorPos(640, 400);
		context.getInput().scroll(-100);
		context.waitTicks(3);
		context.getInput().scroll(3);
		context.waitTicks(5);
		context.takeScreenshot("suitcolor-screen");
		clickWidget(context, "Plates");
		context.waitTicks(10);
		logSuitColors(context, server, "after a click on the plates' button");
		final double[] lightsAt = context.computeOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, "Lights");
			return widget == null ? null : centerOf(client, widget);
		});
		if (lightsAt != null) {
			context.getInput().setCursorPos(lightsAt[0], lightsAt[1]);
			context.waitTicks(25);
		}
		context.takeScreenshot("suitcolor-screen-tip");
		System.out.println("[nanotech-test] suit colors: the buttons say \"" + context.computeOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget plates = findWidget(client, "Plates");
			final net.minecraft.client.gui.components.AbstractWidget lights = findWidget(client, "Lights");
			return (plates == null ? "(none)" : plates.getMessage().getString()) + "\" and \"" + (lights == null ? "(none)" : lights.getMessage().getString());
		}) + "\"");
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(3);
		// back to the suit's own colors, and the suit off
		context.runOnClient(client -> {
			com.jaymospowers.client.power.nanite.NanoSettings.setSuitColors(0, 0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			setHud(client, false);
		});
		context.waitTicks(4);
		logSuitColors(context, server, "back to its own");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(30);
	}

	private static void suit(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (SUIT_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		server.runCommand("fill " + (SUIT_X - 4) + " " + GROUND + " -4 " + (SUIT_X + 4) + " " + (GROUND + 5) + " 6 minecraft:air");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		// in front of the player, looking back at them
		FixedCamera.set(SUIT_X + 0.5 + 0.8, GROUND + 1.25, 0.5 + 3.1, 165.0F, 4.0F);
		context.waitTicks(20);
		logSuit(context, server, "before");
		snap(context, "suit-before");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		for (int frame = 0; frame < 24; frame++) {
			snap(context, String.format("clip-suit-on-%02d", frame));
		}
		logSuit(context, server, "suited up");
		FixedCamera.set(SUIT_X + 0.5 + 3.0, GROUND + 1.3, 0.5 + 0.4, 90.0F, 4.0F);
		context.waitTicks(3);
		snap(context, "suit-side");
		FixedCamera.set(SUIT_X + 0.5 - 1.2, GROUND + 1.4, 0.5 - 2.8, -20.0F, 6.0F);
		context.waitTicks(3);
		snap(context, "suit-back");
		// real armor stays: a diamond chestplate, and the nanites build the rest around it
		server.runCommand("item replace entity @a armor.chest with minecraft:diamond_chestplate");
		context.waitTicks(5);
		logSuit(context, server, "with a diamond chestplate");
		FixedCamera.set(SUIT_X + 0.5 + 0.9, GROUND + 1.35, 0.5 + 2.6, 160.0F, 6.0F);
		context.waitTicks(3);
		snap(context, "suit-diamond");
		server.runCommand("item replace entity @a armor.chest with minecraft:air");
		context.waitTicks(3);
		// (wearing diamonds earns an advancement: its pop-up and chat line would sit in the next shots)
		context.runOnClient(client -> {
			client.gui.toastManager().clear();
			client.gui.hud.getChat().clearMessages(false);
		});
		// in another form, the nanite armor's cubes go along with the body's (here, rolled up into a ball)
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(25);
		snap(context, "suit-ball");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(20);

		// first person, with the display
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true);
		});
		server.runCommand("setblock " + (SUIT_X + 1) + " " + (GROUND + 1) + " 4 minecraft:diamond_ore");
		server.runCommand("tp @a " + (SUIT_X + 0.5) + " " + GROUND + " 0.5 10 8");
		context.waitTicks(20);
		snap(context, "suit-first");
		// a zombie in front: the display reads it out
		server.runCommand("summon minecraft:husk " + (SUIT_X + 0.5) + " " + GROUND + " 3.0 {NoAI:1b,Silent:1b,Rotation:[180f,0f],Tags:[\"nanosuit\"]}");
		server.runCommand("tp @a " + (SUIT_X + 0.5) + " " + GROUND + " 0.5 0 10");
		context.waitTicks(10);
		snap(context, "suit-first-target");
		server.runCommand("kill @e[tag=nanosuit]");

		// under water: the helmet is sealed (a glass tank, with a lid so you can't float up out of it)
		final int tankX = SUIT_X + 30;
		server.runCommand("fill " + (tankX - 2) + " " + GROUND + " -2 " + (tankX + 2) + " " + (GROUND + 2) + " 2 minecraft:glass");
		server.runCommand("fill " + (tankX - 1) + " " + GROUND + " -1 " + (tankX + 1) + " " + (GROUND + 1) + " 1 minecraft:water");
		// (the boat switched off, or the water would just turn you into a boat floating on top)
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> NanoServer.setForm(p,
			NanoAttachments.get(p).withFeatures(NanoAttachments.get(p).features() & ~com.jaymospowers.power.nanite.form.NanoFeatures.BOAT))));
		server.runCommand("tp @a " + (tankX + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(200);
		logSuit(context, server, "10 s under water");
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] head under water: %s (feet y %.2f, eyes y %.2f, block at eyes %s)%n", p.isEyeInFluid(net.minecraft.tags.FluidTags.WATER),
			p.getY(), p.getEyeY(), s.overworld().getBlockState(net.minecraft.core.BlockPos.containing(p.getEyePosition())))));
		snap(context, "suit-underwater");
		server.runCommand("fill " + (tankX - 2) + " " + GROUND + " -2 " + (tankX + 2) + " " + (GROUND + 2) + " 2 minecraft:air");
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> NanoServer.setForm(p,
			NanoAttachments.get(p).withFeatures(NanoAttachments.get(p).features() | com.jaymospowers.power.nanite.form.NanoFeatures.BOAT))));
		context.waitTicks(10);

		// and off again
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			setHud(client, false);
		});
		FixedCamera.set(SUIT_X + 0.5 + 0.8, GROUND + 1.25, 0.5 + 3.1, 165.0F, 4.0F);
		server.runCommand("tp @a " + (SUIT_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-suit-off-%02d", frame));
		}
		logSuit(context, server, "suit off");
		FixedCamera.active = false;
		server.runCommand("fill " + (SUIT_X - 4) + " " + GROUND + " -4 " + (SUIT_X + 4) + " " + (GROUND + 5) + " 6 minecraft:air");
	}

	// ------------------------------------------------------------------ thrusters

	private static final int THRUST_X = -260;

	private static void logThrust(final ClientGameTestContext context, final String when) {
		context.runOnClient(client -> {
			final LocalPlayer p = client.player;
			final Vec3 v = new Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
			System.out.printf("[nanotech-test] %s: form=%s height=%.2f speed=%.1f blocks/s health=%.1f fall=%.2f on ground=%s%n", when,
				NanoAttachments.get(p).form(), p.getY() - GROUND, v.length() * 20.0, p.getHealth(), p.fallDistance, p.onGround());
		});
	}

	/** Keeps the pinned camera at an offset from the player (easing after them), pointed at their middle. */
	private static void followFlyer(final LocalPlayer player, final double ox, final double oy, final double oz, final float ease) {
		FixedCamera.x += (player.getX() + ox - FixedCamera.x) * ease;
		FixedCamera.y += (player.getY() + oy - FixedCamera.y) * ease;
		FixedCamera.z += (player.getZ() + oz - FixedCamera.z) * ease;
		aimAt(player.getX(), player.getY() + 1.0, player.getZ(), 1.0F);
	}

	/** Two quick jump presses. */
	private static void doubleJump(final ClientGameTestContext context) {
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(2);
		// (the second one held a moment: since 1.1.0 that's what lights the thrusters, so two quick hops don't)
		context.getInput().holdKeyFor(options -> options.keyJump, 6);
	}

	/**
	 * Thrusters: jump twice to take off, hover, cruise where you look, fire the boosters, sink and land, cut them
	 * mid-air (the cushion catches you), light them from a glide, and the suit's display while flying.
	 */
	private static void thrust(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("effect clear @a");
		server.runCommand("fill " + (THRUST_X - 7) + " " + GROUND + " -6 " + (THRUST_X + 7) + " " + (GROUND + 14) + " 70 minecraft:air");
		for (int z = 8; z <= 64; z += 8) {
			final String wool = "minecraft:" + COLORS[(z / 8) % COLORS.length] + "_wool";
			server.runCommand("fill " + (THRUST_X - 5) + " " + GROUND + " " + z + " " + (THRUST_X - 5) + " " + (GROUND + 3) + " " + z + " " + wool);
			server.runCommand("fill " + (THRUST_X + 5) + " " + GROUND + " " + z + " " + (THRUST_X + 5) + " " + (GROUND + 3) + " " + z + " " + wool);
		}
		server.runCommand("tp @a " + (THRUST_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		context.waitTicks(20);

		// take off: two quick jumps, then hold jump to climb a little
		FixedCamera.set(THRUST_X + 0.5 + 2.6, GROUND + 1.5, 0.5 + 3.4, 142.0F, -4.0F);
		snap(context, "thrust-before");
		doubleJump(context);
		for (int frame = 0; frame < 36; frame++) {
			if (frame == 6) {
				context.getInput().holdKey(options -> options.keyJump);
			}
			if (frame == 13) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			context.runOnClient(client -> {
				aimAt(client.player.getX(), client.player.getY() + 0.9, client.player.getZ(), 0.5F);
				logRoll(client, client.player);
			});
			snap(context, String.format("clip-thrust-takeoff-%02d", frame));
		}
		logThrust(context, "after taking off");

		// hover: let go of everything; it should stay put, bobbing a little
		final double[] hoverY = new double[2];
		context.runOnClient(client -> hoverY[0] = client.player.getY());
		context.waitTicks(40);
		context.runOnClient(client -> {
			hoverY[1] = client.player.getY();
			System.out.printf("[nanotech-test] hovered 2 s: moved %.2f blocks up or down%n", hoverY[1] - hoverY[0]);
		});
		logThrust(context, "hovering");
		context.runOnClient(client -> {
			FixedCamera.set(client.player.getX() + 0.4, client.player.getY() + 1.1, client.player.getZ() + 2.6, 170.0F, 6.0F);
			aimAt(client.player.getX(), client.player.getY() + 0.9, client.player.getZ(), 1.0F);
		});
		context.waitTicks(2);
		snap(context, "thrust-hover");
		context.runOnClient(client -> {
			FixedCamera.set(client.player.getX() + 3.0, client.player.getY() + 0.6, client.player.getZ() + 0.2, 90.0F, 0.0F);
			aimAt(client.player.getX(), client.player.getY() + 0.8, client.player.getZ(), 1.0F);
		});
		context.waitTicks(2);
		snap(context, "thrust-hover-side");

		// cruise: forward flies where you look; the camera keeps pace off to the side
		final double[] top = {0.0};
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 40; frame++) {
			context.runOnClient(client -> {
				followFlyer(client.player, 2.0, 0.8, -1.0, 0.6F);
				logRoll(client, client.player);
				final LocalPlayer p = client.player;
				top[0] = Math.max(top[0], Math.sqrt(Math.pow(p.getX() - p.xo, 2) + Math.pow(p.getY() - p.yo, 2) + Math.pow(p.getZ() - p.zo, 2)) * 20.0);
			});
			snap(context, String.format("clip-thrust-cruise-%02d", frame));
		}
		context.runOnClient(client -> System.out.printf("[nanotech-test] cruising top speed: %.1f blocks/s%n", top[0]));
		logThrust(context, "cruising");

		// the boosters: sprint while flying forward
		top[0] = 0.0;
		context.getInput().holdKey(options -> options.keySprint);
		for (int frame = 0; frame < 30; frame++) {
			context.runOnClient(client -> {
				followFlyer(client.player, 1.8, 0.9, -1.8, 0.75F);
				logRoll(client, client.player);
				final LocalPlayer p = client.player;
				top[0] = Math.max(top[0], Math.sqrt(Math.pow(p.getX() - p.xo, 2) + Math.pow(p.getY() - p.yo, 2) + Math.pow(p.getZ() - p.zo, 2)) * 20.0);
			});
			snap(context, String.format("clip-thrust-boost-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.runOnClient(client -> System.out.printf("[nanotech-test] boosted top speed: %.1f blocks/s%n", top[0]));
		logThrust(context, "boosting");

		// slow down, then sink with crouch and land
		context.getInput().holdKey(options -> options.keyShift);
		for (int frame = 0; frame < 60; frame++) {
			context.runOnClient(client -> {
				followFlyer(client.player, 2.8, 1.0, 2.8, 0.3F);
				logRoll(client, client.player);
			});
			snap(context, String.format("clip-thrust-land-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(10);
		logThrust(context, "after sinking to the ground");

		// back to the start; this time cut the thrusters up high: you fall, and the cushion catches you
		server.runCommand("tp @a " + (THRUST_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		doubleJump(context);
		context.waitTicks(4);
		context.getInput().holdKeyFor(options -> options.keyJump, 22);
		context.waitTicks(10);
		logThrust(context, "up high");
		doubleJump(context);
		context.waitTicks(4);
		logThrust(context, "just after cutting the thrusters");
		context.waitTicks(50);
		logThrust(context, "after the fall");

		// from a glide: fall, jump (the glider), jump again (thrusters)
		server.runCommand("tp @a " + (THRUST_X + 0.5) + " " + (GROUND + 12) + " 0.5 0 0");
		context.waitTicks(12);
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(6);
		logThrust(context, "jumped while falling");
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(6);
		logThrust(context, "jumped while gliding");
		context.waitTicks(20);

		// first person, suited up: the display shows a thrust gauge
		FixedCamera.active = false;
		server.runCommand("tp @a " + (THRUST_X + 0.5) + " " + (GROUND + 4) + " 0.5 0 0");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true);
		});
		context.waitTicks(40);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(24);
		snap(context, "thrust-first");
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(30);

		// at night, hovering in the suit, the jets light up the dark
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		server.runCommand("time set 18000");
		server.runCommand("tp @a " + (THRUST_X + 0.5) + " " + (GROUND + 3) + " 30.5 180 0");
		context.waitTicks(30);
		context.runOnClient(client -> {
			FixedCamera.set(client.player.getX() - 1.2, client.player.getY() + 1.4, client.player.getZ() - 3.0, -20.0F, 8.0F);
			aimAt(client.player.getX(), client.player.getY() + 0.8, client.player.getZ(), 1.0F);
		});
		context.waitTicks(3);
		snap(context, "thrust-night");
		logThrust(context, "night hover");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		server.runCommand("time set noon");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(30);
		FixedCamera.active = false;
		server.runCommand("fill " + (THRUST_X - 7) + " " + GROUND + " -6 " + (THRUST_X + 7) + " " + (GROUND + 14) + " 70 minecraft:air");
	}

	// ------------------------------------------------------------------ the grapple arm

	private static final int GRAPPLE_X = -340;
	/** The cliff: its near face, its top (the block surface you stand on), and how far it runs. */
	private static final int CLIFF_Z = 14;
	private static final int CLIFF_TOP = GROUND + 9;

	private static void logGrapple(final ClientGameTestContext context, final String when) {
		context.runOnClient(client -> {
			final LocalPlayer p = client.player;
			final Vec3 v = new Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
			System.out.printf("[nanotech-test] %s: form=%s at x=%.2f y=%.2f z=%.2f (height %.2f) speed=%.1f blocks/s health=%.1f fall=%.2f on ground=%s%n",
				when, NanoAttachments.get(p).form(), p.getX(), p.getY(), p.getZ(), p.getY() - GROUND, v.length() * 20.0, p.getHealth(), p.fallDistance,
				p.onGround());
		});
	}

	/** Stands the player at a spot, empty-handed, looking straight at a point (so the crosshair is on it). */
	private static void standLookingAt(final ClientGameTestContext context, final TestServerContext server, final double x, final double y, final double z,
		final double tx, final double ty, final double tz) {
		final double eye = y + 1.62;
		final double dx = tx - x;
		final double dy = ty - eye;
		final double dz = tz - z;
		final float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		final float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(java.util.Locale.ROOT, "tp @a %.3f %.3f %.3f %.2f %.2f", x, y, z, yaw, pitch));
		context.waitTicks(12);
	}

	/**
	 * The grapple arm: an empty hand right-clicked at the top of a cliff 15 blocks away (reeled up and over the
	 * edge), at the middle of the wall (pulled up against it, and the wall climber takes hold), let go of half
	 * way (with a jump), a right-click with a shield in the other hand (the shield goes up, no grapple), at
	 * nothing (nothing happens), in first person, and at night.
	 */
	private static void grapple(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		// go there first: the game only builds where the world is loaded
		server.runCommand("tp @a " + (GRAPPLE_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("effect clear @a");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		server.runCommand("item replace entity @p weapon.offhand with minecraft:air");
		server.runCommand("fill " + (GRAPPLE_X - 8) + " " + GROUND + " -6 " + (GRAPPLE_X + 8) + " " + (GROUND + 16) + " 26 minecraft:air");
		// the cliff: stone, 9 blocks tall, with a grass top
		server.runCommand("fill " + (GRAPPLE_X - 6) + " " + GROUND + " " + CLIFF_Z + " " + (GRAPPLE_X + 6) + " " + (CLIFF_TOP - 2) + " " + (CLIFF_Z + 6)
			+ " minecraft:stone");
		server.runCommand("fill " + (GRAPPLE_X - 6) + " " + (CLIFF_TOP - 1) + " " + CLIFF_Z + " " + (GRAPPLE_X + 6) + " " + (CLIFF_TOP - 1) + " " + (CLIFF_Z + 6)
			+ " minecraft:grass_block");
		// colored posts along the way, so the speed shows
		for (int z = 3; z < CLIFF_Z; z += 3) {
			final String wool = "minecraft:" + COLORS[z % COLORS.length] + "_wool";
			server.runCommand("setblock " + (GRAPPLE_X - 3) + " " + GROUND + " " + z + " " + wool);
		}
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		context.waitTicks(20);

		// up the cliff: aim at the face of the top block, 15 blocks away, and right-click
		final double sx = GRAPPLE_X + 0.5;
		standLookingAt(context, server, sx, GROUND, 0.5, sx, CLIFF_TOP - 0.4, CLIFF_Z);
		FixedCamera.set(sx + 9.5, GROUND + 4.6, 7.0, 90.0F, 8.0F);
		context.waitTicks(3);
		logGrapple(context, "before");
		context.runOnClient(client -> {
			final LocalPlayer p = client.player;
			final net.minecraft.world.phys.Vec3 eye = p.getEyePosition();
			final net.minecraft.world.phys.BlockHitResult far = client.level.clip(new net.minecraft.world.level.ClipContext(eye,
				eye.add(p.getViewVector(1.0F).scale(32.0)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, p));
			System.out.printf("[nanotech-test] aiming: crosshair on %s, 32 blocks out hits %s at %s (%.1f blocks)%n", client.hitResult.getType(),
				far.getType(), far.getBlockPos(), far.getLocation().distanceTo(eye));
		});
		snap(context, "grapple-before");
		context.getInput().pressKey(options -> options.keyUse);
		final int[] arrivedAt = {-1};
		final double[] top = {0.0};
		for (int frame = 0; frame < 40; frame++) {
			final int f = frame;
			context.runOnClient(client -> {
				final LocalPlayer p = client.player;
				aimAt(p.getX(), p.getY() + 2.2, p.getZ() + 3.0, 0.25F);
				logRoll(client, p);
				top[0] = Math.max(top[0], Math.sqrt(Math.pow(p.getX() - p.xo, 2) + Math.pow(p.getY() - p.yo, 2) + Math.pow(p.getZ() - p.zo, 2)) * 20.0);
				if (arrivedAt[0] < 0 && NanoAttachments.get(p).form() != NanoForm.GRAPPLE && f > 4) {
					arrivedAt[0] = f;
				}
			});
			snap(context, String.format("clip-grapple-cliff-%02d", frame));
		}
		context.runOnClient(client -> System.out.printf("[nanotech-test] up the cliff: top speed %.1f blocks/s, the arm let go after %d ticks%n", top[0],
			arrivedAt[0]));
		logGrapple(context, "after grappling the top of the cliff");
		context.runOnClient(client -> {
			final LocalPlayer p = client.player;
			System.out.printf("[nanotech-test] standing on top of the cliff: %s%n", p.onGround() && Math.abs(p.getY() - CLIFF_TOP) < 0.05 && p.getZ() > CLIFF_Z);
		});
		// a close look at the arm halfway up (a second go, with the camera beside the player)
		standLookingAt(context, server, sx, GROUND, 0.5, sx, CLIFF_TOP - 0.4, CLIFF_Z);
		context.runOnClient(client -> {
			FixedCamera.set(client.player.getX() + 2.2, client.player.getY() + 2.0, client.player.getZ() - 1.6, 120.0F, 12.0F);
			aimAt(client.player.getX(), client.player.getY() + 2.5, client.player.getZ() + 4.0, 1.0F);
		});
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 10; frame++) {
			context.runOnClient(client -> {
				final LocalPlayer p = client.player;
				FixedCamera.x += (p.getX() + 2.2 - FixedCamera.x) * 0.6;
				FixedCamera.y += (p.getY() + 1.6 - FixedCamera.y) * 0.6;
				FixedCamera.z += (p.getZ() - 1.4 - FixedCamera.z) * 0.6;
				aimAt(p.getX(), p.getY() + 2.4, p.getZ() + 3.5, 0.6F);
			});
			snap(context, String.format("clip-grapple-close-%02d", frame));
		}
		context.waitTicks(30);

		// the middle of the wall: pulled up against it, and the wall climber takes hold; crouch lets go
		standLookingAt(context, server, sx + 2.0, GROUND, 0.5, sx + 2.0, GROUND + 4.5, CLIFF_Z);
		FixedCamera.set(sx + 10.0, GROUND + 3.5, 6.0, 90.0F, 4.0F);
		context.runOnClient(client -> aimAt(sx + 2.0, GROUND + 3.0, 7.0, 1.0F));
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 30; frame++) {
			context.runOnClient(client -> {
				final LocalPlayer p = client.player;
				aimAt(p.getX(), p.getY() + 1.6, p.getZ() + 2.0, 0.25F);
			});
			snap(context, String.format("clip-grapple-wall-%02d", frame));
		}
		logGrapple(context, "after grappling the middle of the wall");
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		context.waitTicks(40);
		logGrapple(context, "after crouching to let go of the wall");

		// let go half way with a jump: you keep going, up and on
		standLookingAt(context, server, sx - 2.0, GROUND, 0.5, sx - 2.0, CLIFF_TOP - 0.4, CLIFF_Z);
		FixedCamera.set(sx + 9.0, GROUND + 4.0, 7.0, 90.0F, 4.0F);
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 34; frame++) {
			if (frame == 9) {
				context.getInput().holdKeyFor(options -> options.keyJump, 2);
			}
			if (frame == 11) {
				logGrapple(context, "just after jumping to let go");
			}
			context.runOnClient(client -> {
				final LocalPlayer p = client.player;
				aimAt(p.getX(), p.getY() + 1.4, p.getZ() + 2.0, 0.3F);
			});
			snap(context, String.format("clip-grapple-letgo-%02d", frame));
		}
		context.waitTicks(30);
		logGrapple(context, "after letting go half way and landing");

		// a shield in the other hand: right-click raises the shield, the arm stays put
		standLookingAt(context, server, sx, GROUND, 0.5, sx, CLIFF_TOP - 0.4, CLIFF_Z);
		server.runCommand("item replace entity @p weapon.offhand with minecraft:shield");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf("[nanotech-test] right-click with a shield in the other hand: blocking=%s form=%s%n",
			client.player.isUsingItem(), NanoAttachments.get(client.player).form()));
		context.getInput().releaseKey(options -> options.keyUse);
		server.runCommand("item replace entity @p weapon.offhand with minecraft:air");
		context.waitTicks(10);

		// at nothing (the sky): nothing happens
		server.runCommand("tp @a " + sx + " " + GROUND + " 0.5 180 -40");
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		logGrapple(context, "after right-clicking at the sky");

		// first person: the strand runs out from the corner of the screen
		standLookingAt(context, server, sx, GROUND, 0.5, sx, CLIFF_TOP - 0.4, CLIFF_Z);
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-grapple-first-%02d", frame));
		}
		context.waitTicks(30);

		// at night, from the side, partway up: the strand's light
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		server.runCommand("time set 18000");
		standLookingAt(context, server, sx, GROUND, 0.5, sx, CLIFF_TOP - 0.4, CLIFF_Z);
		FixedCamera.set(sx + 7.5, GROUND + 3.4, 5.0, 90.0F, 2.0F);
		context.runOnClient(client -> aimAt(sx, GROUND + 4.0, 7.0, 1.0F));
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 8; frame++) {
			snap(context, String.format("clip-grapple-night-%02d", frame));
		}
		context.waitTicks(30);
		server.runCommand("time set noon");
		setFormEverywhere(server, NanoForm.HUMAN);
		FixedCamera.active = false;
		server.runCommand("fill " + (GRAPPLE_X - 8) + " " + GROUND + " -6 " + (GRAPPLE_X + 8) + " " + (GROUND + 16) + " 26 minecraft:air");
	}

	// ------------------------------------------------------------------ play-style checks

	/**
	 * Checks that play the way a person plays, not just one power at a time: a zombie fight with the nano
	 * blade (timed hits, fast clicking, and a bare fist to compare), picking things up mid-fight, the hotbar
	 * and inventory while suited, tools in mid-air, running up a hill and through a cave without the wall
	 * climber grabbing on (and grabbing on when you mean it), both disguises once they've settled, and the
	 * powers stacked on each other. Every release runs these.
	 */
	private static final int PLAY_X = -420;

	private static void setPower(final TestServerContext server, final int power, final boolean on) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> NanoServer.setForm(p,
			NanoAttachments.get(p).withFeatures(on ? NanoAttachments.get(p).features() | power : NanoAttachments.get(p).features() & ~power))));
	}

	private static void logPlay(final ClientGameTestContext context, final TestServerContext server, final String what) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] play: %s: form=%s tools=%s suited=%s at y=%.2f%n", what, NanoAttachments.get(p).form(), com.jaymospowers.power.nanite.form.NanoTools.active(p),
			NanoAttachments.get(p).suited(), p.getY() - GROUND)));
	}

	/** Hits a zombie standing 2 blocks away, once every {@code every} ticks, until it goes down (or 40 clicks); logs how many it took. */
	private static void zombieFight(final ClientGameTestContext context, final TestServerContext server, final String how, final int every) {
		zombieFight(context, server, how, every, null);
	}

	/** The same, filming a frame after each click when {@code clip} names the frames. */
	private static void zombieFight(final ClientGameTestContext context, final TestServerContext server, final String how, final int every,
		final @org.jspecify.annotations.Nullable String clip) {
		server.runCommand("kill @e[tag=nanoplay]");
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 0.5 0 20");
		server.runCommand("summon minecraft:zombie " + (PLAY_X + 0.5) + " " + GROUND + " 2.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
			+ "Tags:[\"nanoplay\"]}");
		context.waitTicks(20);
		final float[] health = {20.0F};
		int clicks = 0;
		final long[] start = {0};
		context.runOnClient(client -> start[0] = client.level.getGameTime());
		while (clicks < 40 && health[0] > 0.0F) {
			// put it back where it stood (each hit knocks it back a little)
			server.runCommand("tp @e[tag=nanoplay] " + (PLAY_X + 0.5) + " " + GROUND + " 2.5 180 0");
			context.getInput().pressKey(options -> options.keyAttack);
			clicks++;
			if (clip != null) {
				for (int k = 0; k < every; k += 2) {
					snap(context, String.format("%s-%02d", clip, (clicks - 1) * ((every + 1) / 2) + k / 2));
					context.waitTicks(Math.min(2, every - k));
				}
			} else {
				context.waitTicks(every);
			}
			health[0] = 0.0F;
			server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
				new net.minecraft.world.phys.AABB(PLAY_X - 4, GROUND - 1, -2, PLAY_X + 5, GROUND + 4, 8), z -> z.isAlive() && z.entityTags().contains("nanoplay"))
				.forEach(z -> health[0] = z.getHealth()));
		}
		final int taken = clicks;
		context.runOnClient(client -> System.out.printf("[nanotech-test] play: zombie fight, %s: %s after %d clicks (%.1f s)%n", how,
			health[0] <= 0.0F ? "down" : String.format(Locale.ROOT, "still standing (health %.1f)", health[0]), taken,
			(client.level.getGameTime() - start[0]) / 20.0));
		server.runCommand("kill @e[tag=nanoplay]");
	}

	/** Holds forward (and jump, if asked) for a while, counting the times the wall climber grabbed on. */
	private static void runAndCount(final ClientGameTestContext context, final TestServerContext server, final String what, final int ticks,
		final boolean jump) {
		final int[] grabs = {0};
		final NanoForm[] last = {NanoForm.HUMAN};
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		if (jump) {
			context.getInput().holdKey(options -> options.keyJump);
		}
		for (int t = 0; t < ticks; t++) {
			context.waitTick();
			context.runOnClient(client -> {
				final NanoForm form = NanoAttachments.get(client.player).form();
				if (form == NanoForm.CLIMB && last[0] != NanoForm.CLIMB) {
					grabs[0]++;
				}
				last[0] = form;
			});
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		if (jump) {
			context.getInput().releaseKey(options -> options.keyJump);
		}
		context.runOnClient(client -> System.out.printf("[nanotech-test] play: %s: the wall climber grabbed on %d times (ended at x=%.1f y=%.1f z=%.1f)%n",
			what, grabs[0], client.player.getX(), client.player.getY() - GROUND, client.player.getZ()));
		setFormEverywhere(server, NanoForm.HUMAN);
	}

	private static void play(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (PLAY_X - 10) + " " + GROUND + " -8 " + (PLAY_X + 10) + " " + (GROUND + 12) + " 40 minecraft:air");
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("time set midnight");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, false);
		});
		FixedCamera.active = false;
		context.waitTicks(10);

		// --- fighting: the blade should drop a zombie in a few hits, even clicking fast
		zombieFight(context, server, "nano blade, a full swing each time", 11);
		// (filmed in first person, with the hand showing)
		context.runOnClient(client -> {
			setHud(client, true);
			client.gui.toastManager().clear();
			client.gui.hud.getChat().clearMessages(false);
		});
		zombieFight(context, server, "nano blade, clicking fast (5 a second)", 4, "clip-play-fight");
		context.runOnClient(client -> setHud(client, false));
		setPower(server, NanoFeatures.TOOLS, false);
		zombieFight(context, server, "bare fist (tools switched off), clicking fast", 4);
		setPower(server, NanoFeatures.TOOLS, true);
		server.runCommand("time set noon");
		// (whatever the zombies dropped, gone, so the next check starts with empty hands)
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("clear @a");
		context.waitTicks(5);

		// --- picking things up mid-fight: it goes into another slot, and the hand stays a tool
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		server.runCommand("summon minecraft:item " + (PLAY_X + 0.5) + " " + GROUND + " 0.5 {Item:{id:\"minecraft:cobblestone\",count:3},PickupDelay:0s}");
		context.waitTicks(15);
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
			int where = -1;
			for (int i = 0; i < 36; i++) {
				if (p.getInventory().getItem(i).is(net.minecraft.world.item.Items.COBBLESTONE)) {
					where = i;
				}
			}
			System.out.printf("[nanotech-test] play: picked up cobblestone into slot %d; hand slot %d holds %s; tools still on: %s%n", where,
				p.getInventory().getSelectedSlot(), p.getMainHandItem().isEmpty() ? "nothing" : p.getMainHandItem().getHoverName().getString(),
				com.jaymospowers.power.nanite.form.NanoTools.active(p));
		}));
		// every other slot full: the item stays on the ground instead of landing in your hand
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
			for (int i = 1; i < 36; i++) {
				p.getInventory().setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT));
			}
		}));
		server.runCommand("summon minecraft:item " + (PLAY_X + 0.5) + " " + GROUND + " 0.5 {Item:{id:\"minecraft:diamond\",count:1},PickupDelay:0s,"
			+ "Tags:[\"nanoplay\"]}");
		context.waitTicks(15);
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] play: only the hand slot free: hand holds %s, the diamond is still on the ground: %s%n",
			p.getMainHandItem().isEmpty() ? "nothing" : p.getMainHandItem().getHoverName().getString(),
			!s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(3.0)).isEmpty())));
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("clear @a");

		// --- the hotbar and the inventory, suited up: the tool in your hand's slot, the nanite pieces in the armor slots
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(40);
		context.runOnClient(client -> {
			setHud(client, true);
			client.gui.toastManager().clear();
			client.gui.hud.getChat().clearMessages(false);
		});
		context.waitTicks(5);
		snap(context, "play-hotbar");
		context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
		context.waitTicks(5);
		snap(context, "play-inventory");
		context.runOnClient(client -> client.gui.setScreen(null));
		server.runCommand("item replace entity @p armor.head with minecraft:iron_helmet");
		context.waitTicks(5);
		context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
		context.waitTicks(5);
		snap(context, "play-inventory-helmet");
		context.runOnClient(client -> client.gui.setScreen(null));
		server.runCommand("clear @a");
		context.waitTicks(5);

		// --- tools in mid-air: on thrusters, dig a block above you as fast as on the ground
		final int bx = PLAY_X;
		final int by = GROUND + 7;
		server.runCommand("setblock " + bx + " " + by + " 3 minecraft:stone");
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + (GROUND + 5) + " 1.5 0 -32");
		setFormEverywhere(server, NanoForm.THRUST);
		context.waitTicks(15);
		logPlay(context, server, "hovering on thrusters, suited");
		final long[] dig = {-1, -1};
		context.getInput().holdKey(options -> options.keyAttack);
		context.runOnClient(client -> dig[0] = client.level.getGameTime());
		for (int t = 0; t < 60 && dig[1] < 0; t++) {
			context.waitTick();
			context.runOnClient(client -> {
				if (client.level.getBlockState(new net.minecraft.core.BlockPos(bx, by, 3)).isAir()) {
					dig[1] = client.level.getGameTime();
				}
			});
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		context.runOnClient(client -> System.out.printf("[nanotech-test] play: dug stone while hovering on thrusters: %s%n",
			dig[1] >= 0 ? (dig[1] - dig[0]) + " ticks" : "not broken after 3 s"));
		snap(context, "play-thrust-dig");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(30);

		// --- the powers stacked: what each form still lets you do
		for (NanoForm form : new NanoForm[] {NanoForm.HUMAN, NanoForm.THRUST, NanoForm.CLIMB, NanoForm.GLIDER, NanoForm.BALL}) {
			server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
				final com.jaymospowers.power.nanite.form.NanoState st = NanoAttachments.get(p).withForm(form);
				System.out.printf("[nanotech-test] play: in %s: tools %s, suit %s, scan %s, copying a skin %s%n", form,
					com.jaymospowers.power.nanite.form.NanoTools.handsFree(form) ? "yes" : "no", st.feature(NanoFeatures.SUIT) ? "yes" : "no",
					st.feature(NanoFeatures.SCAN) ? "yes" : "no", st.feature(NanoFeatures.MIMIC) ? "yes" : "no");
			}));
		}
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(10);

		// --- the wall climber: up a hillside of 1-block steps (auto-jump, then holding jump), and through a cave
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			setHud(client, false);
		});
		for (int k = 0; k < 7; k++) {
			server.runCommand("fill " + (PLAY_X - 2) + " " + GROUND + " " + (8 + k * 3) + " " + (PLAY_X + 2) + " " + (GROUND + k) + " " + (10 + k * 3)
				+ " minecraft:grass_block");
		}
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 5.5 0 0");
		context.waitTicks(10);
		context.runOnClient(client -> client.options.autoJump().set(true));
		runAndCount(context, server, "running up a hill (auto-jump on)", 70, false);
		context.runOnClient(client -> client.options.autoJump().set(false));
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 5.5 0 0");
		context.waitTicks(10);
		runAndCount(context, server, "running up a hill holding jump", 70, true);
		server.runCommand("fill " + (PLAY_X - 2) + " " + GROUND + " 8 " + (PLAY_X + 2) + " " + (GROUND + 7) + " 30 minecraft:air");

		// a cave: a stone tunnel 3 wide and 3 tall, with 1-block steps up and down along it
		final int cx = PLAY_X + 6;
		server.runCommand("fill " + (cx - 2) + " " + GROUND + " 4 " + (cx + 2) + " " + (GROUND + 6) + " 36 minecraft:stone");
		server.runCommand("fill " + (cx - 1) + " " + GROUND + " 5 " + (cx + 1) + " " + (GROUND + 2) + " 35 minecraft:air");
		for (int z = 10; z < 35; z += 6) {
			server.runCommand("fill " + (cx - 1) + " " + GROUND + " " + z + " " + (cx + 1) + " " + GROUND + " " + (z + 2) + " minecraft:stone");
		}
		server.runCommand("tp @a " + (cx + 0.5) + " " + GROUND + " 5.5 0 0");
		context.waitTicks(10);
		runAndCount(context, server, "running through a cave holding jump", 60, true);
		server.runCommand("tp @a " + (cx + 0.5) + " " + GROUND + " 5.5 0 0");
		context.waitTicks(10);
		context.runOnClient(client -> client.options.autoJump().set(true));
		runAndCount(context, server, "running through a cave (auto-jump on)", 60, false);
		context.runOnClient(client -> client.options.autoJump().set(false));
		server.runCommand("fill " + (cx - 2) + " " + GROUND + " 4 " + (cx + 2) + " " + (GROUND + 6) + " 36 minecraft:air");

		// on purpose: jump at a tall wall and keep pushing: it grabs on
		server.runCommand("fill " + (PLAY_X - 3) + " " + GROUND + " 6 " + (PLAY_X + 3) + " " + (GROUND + 5) + " 7 minecraft:stone");
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 4.5 0 0");
		context.waitTicks(10);
		runAndCount(context, server, "jumping at a tall wall on purpose", 20, true);
		server.runCommand("fill " + (PLAY_X - 3) + " " + GROUND + " 6 " + (PLAY_X + 3) + " " + (GROUND + 5) + " 7 minecraft:air");

		// --- disguises, once settled: a block disguise next to the real block, and a finished copy of someone
		server.runCommand("setblock " + (PLAY_X + 2) + " " + GROUND + " 3 minecraft:oak_planks");
		server.runCommand("setblock " + (PLAY_X - 1) + " " + GROUND + " 3 minecraft:oak_planks");
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 3.5 90 30");
		context.waitTicks(10);
		doubleCrouch(context);
		context.waitTicks(4);
		// a single tap locks it onto the block grid
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		context.waitTicks(40);
		logPlay(context, server, "disguised as a block");
		FixedCamera.set(PLAY_X + 0.6, GROUND + 1.6, -0.2, 0.0F, 22.0F);
		context.waitTicks(3);
		snap(context, "play-block-disguise");
		FixedCamera.set(PLAY_X + 0.6, GROUND + 0.5, 0.6, 0.0F, 0.0F);
		context.waitTicks(3);
		snap(context, "play-block-disguise-close");
		doubleCrouch(context);
		context.waitTicks(30);
		server.runCommand("fill " + (PLAY_X - 1) + " " + GROUND + " 3 " + (PLAY_X + 2) + " " + GROUND + " 3 minecraft:air");

		server.runCommand("summon minecraft:mannequin " + (PLAY_X + 0.5) + " " + GROUND + " 6.5 {profile:{name:\"Alex\","
			+ "texture:\"minecraft:entity/player/slim/alex\",model:\"slim\"},Rotation:[180f,0f],hide_description:1b,Tags:[\"nanoplay\"]}");
		server.runCommand("tp @a " + (PLAY_X + 0.5) + " " + GROUND + " 3.5 0 10");
		context.waitTicks(20);
		context.runOnClient(client -> NanoSettings.cubeMannequins = false);
		doubleCrouch(context);
		context.waitTicks(60);
		context.runOnClient(client -> {
			final LocalPlayer p = client.player;
			System.out.printf("[nanotech-test] play: copying the mannequin: drawn as cubes %s, name over your head would read %s, skin %s%n",
				com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(p), NanoAttachments.get(p).mimic().flatMap(m -> m.name()).orElse("(none)"),
				p.getSkin().body().texturePath());
		});
		FixedCamera.set(PLAY_X + 3.4, GROUND + 1.3, 5.0, 112.0F, 6.0F);
		context.waitTicks(3);
		snap(context, "play-mimic-finished");
		doubleCrouch(context);
		context.waitTicks(30);
		context.runOnClient(client -> NanoSettings.cubeMannequins = true);
		server.runCommand("kill @e[tag=nanoplay]");

		FixedCamera.active = false;
		server.runCommand("gamemode creative @a");
		server.runCommand("clear @a");
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (PLAY_X - 10) + " " + GROUND + " -8 " + (PLAY_X + 10) + " " + (GROUND + 12) + " 40 minecraft:air");
	}

	// ------------------------------------------------------------------ mimic

	private static final int MIMIC_X = -300;

	private static void logMimic(final ClientGameTestContext context, final String when) {
		context.runOnClient(client -> {
			final LocalPlayer p = client.player;
			System.out.printf("[nanotech-test] %s: copying=%s skin=%s arms=%s%n", when, NanoAttachments.get(p).mimic().isPresent(),
				p.getSkin().body().texturePath(), p.getSkin().model());
		});
	}

	private static void doubleCrouch(final ClientGameTestContext context) {
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		context.waitTicks(2);
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		// a double tap counts once no third tap follows (crouch spam does nothing)
		context.waitTicks(9);
	}

	/**
	 * Mimic: face a mannequin wearing Steve's skin and double-tap crouch, and the cubes copy it (the change runs
	 * down the body as a band of light); your own arm in first person too. Look away and do it again: your own skin.
	 */
	private static void mimic(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("effect clear @a");
		server.runCommand("fill " + (MIMIC_X - 6) + " " + GROUND + " -5 " + (MIMIC_X + 6) + " " + (GROUND + 5) + " 9 minecraft:air");
		server.runCommand("summon minecraft:mannequin " + (MIMIC_X + 0.5) + " " + GROUND + " 3.5 {profile:{texture:\"minecraft:entity/player/wide/steve\",model:\"wide\"},"
			+ "Rotation:[180f,0f],hide_description:1b,Tags:[\"nanomimic\"]}");
		server.runCommand("tp @a " + (MIMIC_X + 0.5) + " " + GROUND + " 0.5 0 12");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			// a plain mannequin here, so it's easy to tell which one is you
			NanoSettings.cubeMannequins = false;
		});
		// from the side: the mannequin on the left, you on the right
		FixedCamera.set(MIMIC_X + 0.5 + 4.2, GROUND + 1.3, 2.0, 90.0F, 3.0F);
		context.waitTicks(30);
		logMimic(context, "before");
		snap(context, "mimic-before");

		doubleCrouch(context);
		for (int frame = 0; frame < 26; frame++) {
			snap(context, String.format("clip-mimic-%02d", frame));
		}
		context.waitTicks(10);
		logMimic(context, "after double-tapping crouch at the mannequin");
		snap(context, "mimic-pair");
		// from the front
		FixedCamera.set(MIMIC_X + 0.5 + 0.7, GROUND + 1.35, 0.5 + 2.4, 165.0F, 4.0F);
		context.waitTicks(3);
		snap(context, "mimic-front");
		// the forms are made of the copied colors too
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(25);
		snap(context, "mimic-ball");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(20);

		// your own arm, in first person
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true);
		});
		server.runCommand("tp @a " + (MIMIC_X + 0.5) + " " + GROUND + " 0.5 180 10");
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTicks(10);
		context.runOnClient(client -> client.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.empty(), false));
		snap(context, "mimic-hand");

		// looking away, the same again: your own skin back (the change runs back up)
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		FixedCamera.set(MIMIC_X + 0.5 - 0.8, GROUND + 1.35, 0.5 - 2.6, -15.0F, 4.0F);
		context.waitTicks(5);
		doubleCrouch(context);
		for (int frame = 0; frame < 22; frame++) {
			snap(context, String.format("clip-unmimic-%02d", frame));
		}
		context.waitTicks(10);
		logMimic(context, "after double-tapping crouch looking away");
		FixedCamera.active = false;
		server.runCommand("kill @e[tag=nanomimic]");
		context.runOnClient(client -> NanoSettings.cubeMannequins = true);
	}

	// ------------------------------------------------------------------ changing shape next to walls

	private static final int STUCK_X = -560;

	/** Puts every player at a spot (feet) facing a way, standing still, at full health. */
	private static void placeAt(final TestServerContext server, final double x, final double y, final double z, final float yaw) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
			p.connection.teleport(x, y, z, yaw, 10.0F);
			p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			p.resetFallDistance();
		}));
	}

	/**
	 * Watches for a while after a change of shape: how often the body was inside a block (suffocating), the health it
	 * lost, where it ended up and in what shape and pose.
	 */
	private static void watchStuck(final ClientGameTestContext context, final TestServerContext server, final String what, final int ticks,
		final double startX, final double startZ) {
		final int[] inWall = {0};
		final int[] overlapping = {0};
		final java.util.Set<NanoForm> forms = java.util.EnumSet.noneOf(NanoForm.class);
		for (int t = 0; t < ticks; t++) {
			context.waitTick();
			server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
				if (p.isInWall()) {
					inWall[0]++;
				}
				if (!p.level().noCollision(p, p.getBoundingBox().deflate(1.0E-3))) {
					overlapping[0]++;
				}
				forms.add(NanoAttachments.get(p).form());
			}));
		}
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] stuck: %s: form now=%s (seen %s) pose=%s, inside a block %d of %d ticks, box overlapping blocks %d ticks, health %.1f,"
				+ " moved %.2f sideways, box %.2f x %.2f, speed %.3f%n",
			what, NanoAttachments.get(p).form(), forms, p.getPose(), inWall[0], ticks, overlapping[0], p.getHealth(),
			Math.hypot(p.getX() - startX, p.getZ() - startZ), p.getBbWidth(), p.getBbHeight(),
			p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED))));
	}

	/**
	 * Changing shape right up against walls: rolling into a ball, turning into a block, dropping into water next to a
	 * wall (the boat), all in the open, in a corridor one block wide, and in a water channel one block wide; then
	 * changing back under a low ceiling. The body should never end up inside a block: it steps aside to where the new
	 * shape fits, or (no room anywhere close) doesn't change.
	 */
	private static void stuck(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (STUCK_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (STUCK_X - 14) + " " + GROUND + " -12 " + (STUCK_X + 12) + " " + (GROUND + 8) + " 14 minecraft:air");
		server.runCommand("effect clear @a");
		server.runCommand("gamemode survival @a");
		// a long wall along z = 3
		server.runCommand("fill " + (STUCK_X - 3) + " " + GROUND + " 3 " + (STUCK_X + 3) + " " + (GROUND + 3) + " 3 minecraft:stone_bricks");
		// a corridor one block wide (x = STUCK_X - 6), between two walls
		server.runCommand("fill " + (STUCK_X - 7) + " " + GROUND + " -8 " + (STUCK_X - 7) + " " + (GROUND + 3) + " -2 minecraft:stone_bricks");
		server.runCommand("fill " + (STUCK_X - 5) + " " + GROUND + " -8 " + (STUCK_X - 5) + " " + (GROUND + 3) + " -2 minecraft:stone_bricks");
		// a low ceiling: 1.5 blocks of room under top slabs
		server.runCommand("fill " + (STUCK_X + 4) + " " + (GROUND + 1) + " -8 " + (STUCK_X + 8) + " " + (GROUND + 1) + " -4 minecraft:stone_brick_slab[type=top]");
		// a pool two deep with a wall along one side
		server.runCommand("fill " + (STUCK_X + 4) + " " + (GROUND - 2) + " 6 " + (STUCK_X + 8) + " " + (GROUND - 1) + " 9 minecraft:water");
		server.runCommand("fill " + (STUCK_X + 4) + " " + (GROUND - 2) + " 10 " + (STUCK_X + 8) + " " + (GROUND + 2) + " 10 minecraft:stone_bricks");
		// a water channel one block wide
		server.runCommand("fill " + (STUCK_X - 10) + " " + (GROUND - 2) + " 5 " + (STUCK_X - 10) + " " + (GROUND - 1) + " 11 minecraft:water");
		context.waitTicks(10);
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});

		// 1. rolling into a ball facing a wall, right up against it (the ball is wider than you)
		final double wallZ = 3.0 - 0.3;
		placeAt(server, STUCK_X + 0.5, GROUND, wallZ, 0.0F);
		FixedCamera.set(STUCK_X + 0.5 + 2.6, GROUND + 1.4, wallZ - 1.6, 120.0F, 20.0F);
		context.waitTicks(10);
		setFormEverywhere(server, NanoForm.BALL);
		watchStuck(context, server, "ball, face against a wall", 30, STUCK_X + 0.5, wallZ);
		snap(context, "stuck-ball-wall");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 2. a block disguise right against the wall
		placeAt(server, STUCK_X + 0.5, GROUND, wallZ, 0.0F);
		context.waitTicks(10);
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> NanoServer.setForm(p,
			NanoAttachments.get(p).asBlock(net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), true))));
		watchStuck(context, server, "block disguise, against a wall", 30, STUCK_X + 0.5, wallZ);
		snap(context, "stuck-block-wall");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 3. and 4. the same in a corridor one block wide, pressed against one side
		final double corridorX = STUCK_X - 6 + 0.3;
		placeAt(server, corridorX, GROUND, -5.0, 0.0F);
		FixedCamera.set(STUCK_X - 6 + 0.5, GROUND + 3.2, -7.2, 0.0F, 55.0F);
		context.waitTicks(10);
		setFormEverywhere(server, NanoForm.BALL);
		watchStuck(context, server, "ball, in a corridor one block wide", 30, corridorX, -5.0);
		snap(context, "stuck-ball-corridor");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
		placeAt(server, corridorX, GROUND, -5.0, 0.0F);
		context.waitTicks(10);
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> NanoServer.setForm(p,
			NanoAttachments.get(p).asBlock(net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), true))));
		watchStuck(context, server, "block disguise, in a corridor one block wide", 30, corridorX, -5.0);
		snap(context, "stuck-block-corridor");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 5. dropping into water right next to a wall: the boat (wider still)
		final double poolZ = 10.0 - 0.3;
		placeAt(server, STUCK_X + 6.5, GROUND + 1.5, poolZ, 0.0F);
		FixedCamera.set(STUCK_X + 6.5 + 2.8, GROUND + 2.2, poolZ - 2.4, 130.0F, 25.0F);
		watchStuck(context, server, "dropped into water against a wall (boat)", 60, STUCK_X + 6.5, poolZ);
		snap(context, "stuck-boat-wall");
		setFormEverywhere(server, NanoForm.HUMAN);
		placeAt(server, STUCK_X + 0.5, GROUND, 0.5, 0.0F);
		context.waitTicks(20);

		// 6. dropping into a water channel one block wide: no room for a boat, so you just swim
		placeAt(server, STUCK_X - 10 + 0.5, GROUND + 1.5, 8.5, 0.0F);
		FixedCamera.set(STUCK_X - 10 + 0.5 + 2.6, GROUND + 2.4, 8.5 - 2.0, 125.0F, 30.0F);
		watchStuck(context, server, "dropped into a water channel one block wide", 60, STUCK_X - 10 + 0.5, 8.5);
		snap(context, "stuck-channel");
		setFormEverywhere(server, NanoForm.HUMAN);
		placeAt(server, STUCK_X + 0.5, GROUND, 0.5, 0.0F);
		context.waitTicks(20);

		// 7. a ball rolled under a low ceiling (1.5 blocks), then back to your own shape: crouching, not stuck in the ceiling
		placeAt(server, STUCK_X + 6.5, GROUND, -6.0, 0.0F);
		FixedCamera.set(STUCK_X + 6.5 + 3.0, GROUND + 1.0, -6.0 - 2.2, 125.0F, 5.0F);
		context.waitTicks(10);
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(20);
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] stuck: room to change back under the low ceiling: %s%n", com.jaymospowers.power.nanite.form.FormRules.roomToStand(p))));
		setFormEverywhere(server, NanoForm.HUMAN);
		watchStuck(context, server, "back from a ball under a 1.5-block ceiling", 30, STUCK_X + 6.5, -6.0);
		snap(context, "stuck-ceiling");

		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		placeAt(server, STUCK_X + 0.5, GROUND, 0.5, 0.0F);
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ mob copy

	private static final int COPY_X = -620;

	/** A leather cap: undead mobs in the test wear one so the noon sun doesn't set them on fire. */
	private static final String HELMET = "equipment:{head:{id:\"minecraft:leather_helmet\",count:1}}";

	/** Sends mobs down out of the world (gone, without a death puff or anything dropped). */
	static void vanish(final TestServerContext server, final String selector) {
		server.runCommand("tp " + selector + " ~ -400 ~");
	}

	/** What the world says the body is copying right now (and the box, and health). */
	private static void logCopy(final TestServerContext server, final String what) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
			final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(p);
			System.out.printf("[nanotech-test] mobcopy: %s: form=%s copy=%s baby=%s looks=%s extra=%s, box %.2f x %.2f, eyes at %.2f, health %.1f, at x=%.2f z=%.2f%n",
				what, state.form(),
				state.mob().map(c -> net.minecraft.world.entity.EntityType.getKey(c.type()).toString()).orElse("-"),
				state.mob().map(com.jaymospowers.power.nanite.form.MobCopy::baby).orElse(false),
				state.mob().map(c -> c.looks().toString()).orElse("-"),
				state.mob().map(c -> c.extra().toString()).orElse("-"),
				p.getBbWidth(), p.getBbHeight(), p.getEyeHeight(), p.getHealth(), p.getX() - COPY_X, p.getZ());
		}));
	}

	/**
	 * Summons a mob that stands still {@code ahead} blocks in front of the player (facing them), puts the player
	 * looking at it, and double-taps crouch. {@code clip} names the frames filmed while the body changes (or null).
	 */
	private static void copyAhead(final ClientGameTestContext context, final TestServerContext server, final String mob, final String nbt,
		final double x, final double z, final double ahead, final float mobHeight, final @org.jspecify.annotations.Nullable String clip, final int frames) {
		server.runCommand("summon minecraft:" + mob + " " + x + " " + GROUND + " " + (z + ahead) + " {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
			+ "Tags:[\"nanocopy\"]" + (nbt.isEmpty() ? "" : "," + nbt) + "}");
		final float pitch = (float) Math.toDegrees(Math.atan2(1.62 - mobHeight * 0.5, ahead - 0.3));
		server.runCommand("tp @a " + x + " " + GROUND + " " + z + " 0 " + pitch);
		context.waitTicks(15);
		doubleCrouch(context);
		if (clip != null) {
			for (int frame = 0; frame < frames; frame++) {
				snap(context, String.format("%s-%02d", clip, frame));
			}
		} else {
			context.waitTicks(frames);
		}
	}

	/** Watches a while: how many ticks any mob tagged {@code tag} had the player as its target, and the health the player lost. */
	private static void watchTargets(final ClientGameTestContext context, final TestServerContext server, final String what, final String tag,
		final int ticks, final @org.jspecify.annotations.Nullable String clip) {
		final int[] targeted = {0};
		final int[] most = {0};
		final float[] health = {0.0F, 0.0F};
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> health[0] = p.getHealth()));
		final int[] lastHad = {0};
		final int[] tickNow = {0};
		for (int t = 0; t < ticks; t++) {
			tickNow[0] = t;
			if (clip != null && t % 4 == 0) {
				snap(context, String.format("%s-%02d", clip, t / 4));
			} else {
				context.waitTick();
			}
			server.runOnServer(s -> {
				final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				final java.util.List<net.minecraft.world.entity.Mob> after = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
					p.getBoundingBox().inflate(40.0), m -> m.isAlive() && m.entityTags().contains(tag) && m.getTarget() == p);
				if (!after.isEmpty()) {
					targeted[0]++;
				}
				// say when a mob of this kind starts or stops having you as its target (and why it might have)
				final boolean now = !after.isEmpty();
				if (now != (lastHad[0] == 1)) {
					s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(40.0),
						m -> m.isAlive() && m.entityTags().contains(tag)).forEach(m -> System.out.printf(
						"[nanotech-test]   %s target at tick %d: %.1f blocks away, can attack %s, sees you %s, target now %s%n", now ? "took you as" : "dropped you as",
						tickNow[0], m.distanceTo(p), m.canAttack(p), m.getSensing().hasLineOfSight(p), m.getTarget() == null ? "none" : m.getTarget().getType().toShortString()));
				}
				lastHad[0] = now ? 1 : 0;
				most[0] = Math.max(most[0], after.size());
				health[1] = p.getHealth();
			});
		}
		System.out.printf("[nanotech-test] mobcopy: %s: a %s mob had you as its target for %d of %d ticks (at most %d at once); health %.1f -> %.1f%n",
			what, tag, targeted[0], ticks, most[0], health[0], health[1]);
	}

	/**
	 * Mob copy: double-tap crouch at a mob and the body flows into a copy of it (its kind, size, color and job), drawn as
	 * the real mob once the change is done. Mobs of that kind leave you alone, except one you hit or one that saw you
	 * change; other kinds don't. The hitbox is the mob's (a chicken fits through a gap one block high, a spider won't fit
	 * in a corridor). Sounds are the mob's. No other shape-changing power works while you're a mob, and water doesn't
	 * turn a mob into a boat. Double-tap crouch looking away to change back.
	 */
	private static void mobCopy(final ClientGameTestContext context, final TestServerContext server) {
		final double x = COPY_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (COPY_X - 16) + " " + GROUND + " -16 " + (COPY_X + 16) + " " + (GROUND + 10) + " 26 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set noon");
		server.runCommand("recipe give @a *");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});

		// 1. a cow (a cold one: shaggy and orange), from the side: the cubes flow into a cow, then it's simply a cow
		FixedCamera.set(x + 4.6, GROUND + 1.3, 2.0, 90.0F, 4.0F);
		server.runCommand("summon minecraft:cow " + x + " " + GROUND + " 3.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],variant:\"minecraft:cold\","
			+ "Tags:[\"nanocopy\"]}");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 18");
		context.waitTicks(30);
		snap(context, "mobcopy-before");
		doubleCrouch(context);
		for (int frame = 0; frame < 30; frame++) {
			snap(context, String.format("clip-copy-cow-%02d", frame));
		}
		context.waitTicks(10);
		logCopy(server, "after double-tapping crouch at a cold cow");
		snap(context, "mobcopy-cow-pair");
		FixedCamera.set(x + 0.9, GROUND + 1.2, 6.6, 172.0F, 6.0F);
		context.waitTicks(3);
		snap(context, "mobcopy-cow-front");

		// 2. walking as the cow: its legs move like a cow's
		vanish(server, "@e[tag=nanocopy]");
		server.runCommand("tp @a " + (x - 4.0) + " " + GROUND + " 2.5 -90 10");
		FixedCamera.set(x, GROUND + 1.6, 8.5, 180.0F, 9.0F);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 32; frame++) {
			snap(context, String.format("clip-copy-walk-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);

		// 3. sounds: a hit sounds like a cow, and now and then it moos
		server.runCommand("damage @p 1 minecraft:generic");
		context.waitTicks(10);
		server.runOnServer(s -> System.out.println("[nanotech-test] mobcopy: waiting for the copy to moo by itself"));
		context.waitTicks(400);
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");

		// 4. first person (no arm: a cow has none) and the inventory (the figure is the cow)
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true);
		});
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:wheat");
		context.waitTicks(10);
		snap(context, "mobcopy-firstperson");
		context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
		context.waitTicks(5);
		snap(context, "mobcopy-inventory");
		context.runOnClient(client -> client.gui.setScreen(null));
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});

		// 5. no other shape-changing power works as a mob: thrusters, the ball; and water doesn't make it a boat
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(3);
		doubleJump(context);
		context.waitTicks(10);
		logCopy(server, "after jumping twice (thrusters)");
		context.getInput().holdKey(options -> options.keySprint);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(10);
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		context.waitTicks(5);
		logCopy(server, "after crouching while sprinting (the ball)");
		server.runCommand("fill " + (COPY_X - 12) + " " + (GROUND - 2) + " 14 " + (COPY_X - 8) + " " + (GROUND - 1) + " 18 minecraft:water");
		server.runCommand("tp @a " + (COPY_X - 10 + 0.5) + " " + (GROUND + 0.5) + " 16.5 0 0");
		context.waitTicks(40);
		logCopy(server, "in deep water");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);

		// 6. a zombie (switching straight from the cow), holding your sword and wearing your helmet
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:iron_sword");
		server.runCommand("item replace entity @p armor.head with minecraft:iron_helmet");
		FixedCamera.set(x + 4.6, GROUND + 1.3, 2.0, 90.0F, 4.0F);
		copyAhead(context, server, "zombie", HELMET, x, 0.5, 3.0, 1.95F, "clip-copy-zombie", 30);
		context.waitTicks(10);
		logCopy(server, "after double-tapping crouch at a zombie (as the cow)");
		snap(context, "mobcopy-zombie-pair");
		vanish(server, "@e[tag=nanocopy]");

		// 7. a crowd of zombies arrives: they leave a zombie alone
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		for (int i = 0; i < 3; i++) {
			server.runCommand("summon minecraft:zombie " + (x - 5.0 + i * 5.0) + " " + GROUND + " " + (9.5 + (i % 2) * 2.0)
				+ " {PersistenceRequired:1b,Tags:[\"nanoherd\"]," + HELMET + "}");
		}
		FixedCamera.set(x, GROUND + 9.0, -3.5, 0.0F, 52.0F);
		watchTargets(context, server, "three zombies nearby, copying a zombie", "nanoherd", 200, "clip-copy-herd");
		snap(context, "mobcopy-herd");

		// 8. hit one, and that one knows it's you (the others don't)
		server.runCommand("tag @e[tag=nanoherd,limit=1] add nanohit");
		server.runCommand("tp @e[tag=nanohit] " + x + " " + GROUND + " 2.5 180 0");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 15");
		context.waitTicks(3);
		// (the hit itself on the world side, so a zombie stepping aside can't make it miss)
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(12.0), m -> m.entityTags().contains("nanohit"))
				.forEach(p::attack);
		});
		context.waitTicks(2);
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(COPY_X - 30, GROUND - 5, -30,
			COPY_X + 30, GROUND + 10, 40), m -> m.entityTags().contains("nanohit")).forEach(m -> System.out.printf(
			"[nanotech-test] mobcopy: the zombie you hit: health %.1f of %.1f, hurt by you %s%n", m.getHealth(), m.getMaxHealth(),
			m.getLastHurtByMob() != null && m.getLastHurtByMob() instanceof net.minecraft.world.entity.player.Player)));
		FixedCamera.set(x + 4.6, GROUND + 1.6, 1.5, 90.0F, 8.0F);
		watchTargets(context, server, "after hitting one of them", "nanoherd", 100, "clip-copy-hit");
		vanish(server, "@e[tag=nanoherd]");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(5);

		// 9. another kind isn't fooled: a skeleton shoots a zombie copy as it would you
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		server.runCommand("summon minecraft:skeleton " + x + " " + GROUND + " 11.5 {PersistenceRequired:1b,Tags:[\"nanoskel\"]," + HELMET + "}");
		watchTargets(context, server, "a skeleton, copying a zombie", "nanoskel", 140, null);
		vanish(server, "@e[tag=nanoskel]");
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");

		// 10. a zombie that's after you and watches you change still knows it's you
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(20);
		server.runCommand("summon minecraft:zombie " + (x + 12.0) + " " + GROUND + " 0.5 {PersistenceRequired:1b,Tags:[\"nanowatch\"]," + HELMET + "}");
		server.runCommand("summon minecraft:zombie " + x + " " + GROUND + " 3.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"nanocopy\"]," + HELMET + "}");
		watchTargets(context, server, "a zombie coming for you, before you change", "nanowatch", 30, null);
		// (copied straight on the world side: a zombie coming at you would knock your aim about)
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(8.0), m -> m.entityTags().contains("nanocopy"))
				.forEach(m -> NanoServer.copyMob(p, m.getId()));
		});
		context.waitTicks(2);
		logCopy(server, "copied a zombie while another one watched");
		watchTargets(context, server, "the zombie that watched you change", "nanowatch", 60, null);
		vanish(server, "@e[tag=nanowatch]");
		vanish(server, "@e[tag=nanocopy]");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");

		// 11. a creeper copy: a creeper walks right up and doesn't blow up
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		server.runCommand("item replace entity @p armor.head with minecraft:air");
		copyAhead(context, server, "creeper", "", x, 0.5, 3.0, 1.7F, null, 30);
		logCopy(server, "after double-tapping crouch at a creeper");
		vanish(server, "@e[tag=nanocopy]");
		server.runCommand("summon minecraft:creeper " + x + " " + GROUND + " 6.5 {PersistenceRequired:1b,Tags:[\"nanocreep\"]}");
		FixedCamera.set(x + 5.0, GROUND + 1.5, 3.0, 90.0F, 6.0F);
		final float[] swell = {0.0F};
		final int[] creepers = {0};
		for (int t = 0; t < 120; t++) {
			if (t % 4 == 0) {
				snap(context, String.format("clip-copy-creeper-%02d", t / 4));
			} else {
				context.waitTick();
			}
			server.runOnServer(s -> {
				creepers[0] = 0;
				s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.Creeper.class, new net.minecraft.world.phys.AABB(COPY_X - 20, GROUND - 2, -20, COPY_X + 20, GROUND + 10, 30),
					c -> c.isAlive() && c.entityTags().contains("nanocreep")).forEach(c -> {
						creepers[0]++;
						swell[0] = Math.max(swell[0], c.getSwelling(1.0F));
					});
			});
		}
		server.runOnServer(s -> System.out.printf("[nanotech-test] mobcopy: a creeper beside a creeper copy for 6 s: most swell %.2f, creepers still there %d, health %.1f%n",
			swell[0], creepers[0], s.getPlayerList().getPlayers().getFirst().getHealth()));
		vanish(server, "@e[tag=nanocreep]");

		// 12. a chicken: small enough to walk through a gap one block high
		server.runCommand("fill " + (COPY_X - 1) + " " + GROUND + " 12 " + (COPY_X + 1) + " " + (GROUND + 1) + " 16 minecraft:stone_bricks");
		server.runCommand("fill " + COPY_X + " " + GROUND + " 12 " + COPY_X + " " + GROUND + " 16 minecraft:air");
		copyAhead(context, server, "chicken", "", x, 8.5, 2.0, 0.7F, null, 30);
		logCopy(server, "after double-tapping crouch at a chicken");
		vanish(server, "@e[tag=nanocopy]");
		server.runCommand("tp @a " + x + " " + GROUND + " 9.5 0 10");
		FixedCamera.set(x + 1.6, GROUND + 1.3, 8.2, 16.0F, 12.0F);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 30; frame++) {
			if (frame % 2 == 0) {
				snap(context, String.format("clip-copy-gap-%02d", frame / 2));
			} else {
				context.waitTick();
			}
		}
		context.getInput().releaseKey(options -> options.keyUp);
		logCopy(server, "after walking into the gap one block high");
		// changing back in there: no room
		server.runCommand("tp @a " + x + " " + GROUND + " 14.5 0 -60");
		context.waitTicks(5);
		doubleCrouch(context);
		context.waitTicks(10);
		logCopy(server, "after double-tapping crouch inside the gap (no room to change back)");
		server.runCommand("tp @a " + x + " " + GROUND + " 20.5 0 -60");
		context.waitTicks(5);
		doubleCrouch(context);
		context.waitTicks(30);
		logCopy(server, "after double-tapping crouch looking at the sky, out of the gap");

		// 13. a spider is too wide for a corridor one block wide: no change
		server.runCommand("fill " + (COPY_X + 5) + " " + GROUND + " 12 " + (COPY_X + 5) + " " + (GROUND + 2) + " 18 minecraft:stone_bricks");
		server.runCommand("fill " + (COPY_X + 7) + " " + GROUND + " 12 " + (COPY_X + 7) + " " + (GROUND + 2) + " 18 minecraft:stone_bricks");
		copyAhead(context, server, "spider", "", COPY_X + 6.5, 13.5, 7.0, 0.9F, null, 20);
		logCopy(server, "after double-tapping crouch at a spider from a corridor one block wide");
		// the same spider from out in the open: that works (two blocks away, looking down at it)
		server.runCommand("tp @a " + (COPY_X + 6.5) + " " + GROUND + " 22.5 180 34");
		context.waitTicks(10);
		doubleCrouch(context);
		context.waitTicks(20);
		logCopy(server, "after double-tapping crouch at the spider from out in the open");
		vanish(server, "@e[tag=nanocopy]");

		// 14. a pink sheep and a librarian villager: their color and their job come along
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		FixedCamera.set(x + 4.6, GROUND + 1.3, 2.0, 90.0F, 4.0F);
		context.waitTicks(10);
		copyAhead(context, server, "sheep", "Color:6b", x, 0.5, 3.0, 1.3F, "clip-copy-sheep", 30);
		context.waitTicks(10);
		logCopy(server, "after double-tapping crouch at a pink sheep");
		snap(context, "mobcopy-sheep-pair");
		vanish(server, "@e[tag=nanocopy]");
		copyAhead(context, server, "villager", "VillagerData:{type:\"minecraft:plains\",profession:\"minecraft:librarian\",level:2}", x, 0.5, 3.0, 1.95F,
			"clip-copy-villager", 30);
		context.waitTicks(10);
		logCopy(server, "after double-tapping crouch at a librarian");
		snap(context, "mobcopy-villager-pair");
		FixedCamera.set(x + 0.9, GROUND + 1.4, 6.6, 172.0F, 6.0F);
		context.waitTicks(3);
		snap(context, "mobcopy-villager-front");
		vanish(server, "@e[tag=nanocopy]");

		// 15. back to yourself: double-tap crouch looking away
		FixedCamera.set(x + 4.6, GROUND + 1.3, 2.0, 90.0F, 4.0F);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 -50");
		context.waitTicks(10);
		doubleCrouch(context);
		for (int frame = 0; frame < 24; frame++) {
			snap(context, String.format("clip-copy-back-%02d", frame));
		}
		logCopy(server, "after double-tapping crouch looking at the sky");

		FixedCamera.active = false;
		server.runCommand("clear @a");
		server.runCommand("kill @e[type=!player]");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ everyday play: poses, powers together, life events

	private static final int LIFE_X = -1180;

	/** What the body is up to right now, from the world's side. */
	/**
	 * Press jump once in mid-air, the way a player opens the glider: only after you've been falling for a moment
	 * (the glider needs a real fall, and only the first tick of a press counts).
	 */
	static void jumpOnceFalling(final ClientGameTestContext context) {
		for (int t = 0; t < 40; t++) {
			final double[] fell = {0.0};
			context.runOnClient(client -> fell[0] = client.player.fallDistance);
			if (fell[0] > 1.5) {
				break;
			}
			context.waitTick();
		}
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
	}

	private static void logBody(final TestServerContext server, final String what) {
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			System.out.printf("[nanotech-test] everyday: %s: form %s, pose %s, %s (scale %.2f), health %.1f, in a wall %s, riding %s, sleeping %s,"
					+ " swimming %s, under water %s, fall-flying %s, using an item %s, blocking %s, decoy out %s, charge %d, blending %s,"
					+ " at x=%.2f y=%.2f z=%.2f%n",
				what, NanoAttachments.get(p).form(), p.getPose(), com.jaymospowers.power.nanite.form.SizeRules.name(com.jaymospowers.power.nanite.form.SizeRules.size(p)), p.getScale(),
				p.getHealth(), p.isInWall(), p.getVehicle() == null ? "nothing" : p.getVehicle().getType().toShortString(), p.isSleeping(),
				p.isSwimming(), p.isUnderWater(), p.isFallFlying(), p.isUsingItem(), p.isBlocking(), com.jaymospowers.power.nanite.form.DecoyRules.out(p),
				NanoAttachments.charge(p), NanoAttachments.get(p).blending(), p.getX() - LIFE_X, p.getY() - GROUND, p.getZ());
		});
	}

	private static void everydaySetup(final ClientGameTestContext context, final TestServerContext server, final double x) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (LIFE_X - 16) + " " + (GROUND - 3) + " -16 " + (LIFE_X + 16) + " " + (GROUND - 1) + " 16 minecraft:grass_block");
		server.runCommand("fill " + (LIFE_X - 16) + " " + GROUND + " -16 " + (LIFE_X + 16) + " " + (GROUND + 24) + " 16 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set 6000");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			client.gui.hud.getChat().clearMessages(false);
			client.gui.toastManager().clear();
		});
	}

	/**
	 * Everyday Minecraft as cubes: sleeping in a bed, on a horse, in a boat and a minecart, swimming under water and
	 * diving from the surface boat, crawling, an elytra flight, a raised shield, a drawn bow, eating, a ladder. Each is
	 * pictured and logged: the body should look right in every one, and never get stuck or hurt.
	 */
	private static void poses(final ClientGameTestContext context, final TestServerContext server) {
		final double x = LIFE_X + 0.5;
		everydaySetup(context, server, x);
		final int bx = LIFE_X;
		lookFrom(x + 3.4, GROUND + 1.9, -2.6, x, GROUND + 0.8, 0.5);

		// 1. a bed (at night, as the game wants)
		server.runCommand("setblock " + bx + " " + GROUND + " 1 minecraft:red_bed[facing=south,part=head]");
		server.runCommand("setblock " + bx + " " + GROUND + " 0 minecraft:red_bed[facing=south,part=foot]");
		server.runCommand("time set 18000");
		context.waitTicks(5);
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			System.out.println("[nanotech-test] everyday: getting into bed: " + p.startSleeping(new net.minecraft.core.BlockPos(LIFE_X, GROUND, 1)));
		});
		context.waitTicks(20);
		snap(context, "pose-sleep");
		logBody(server, "in bed");
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().stopSleepInBed(true, true));
		server.runCommand("time set 6000");
		server.runCommand("fill " + bx + " " + GROUND + " 0 " + bx + " " + GROUND + " 1 minecraft:air");
		context.waitTicks(10);

		// 2. on a horse, in a boat, in a minecart
		final String[][] rides = {
			{"horse", "minecraft:horse", "{Tame:1b,NoAI:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}"},
			{"boat", "minecraft:oak_boat", "{}"},
			{"minecart", "minecraft:minecart", "{}"}};
		for (String[] ride : rides) {
			if (ride[0].equals("minecart")) {
				server.runCommand("setblock " + bx + " " + GROUND + " 0 minecraft:rail");
			}
			server.runCommand("summon " + ride[1] + " " + x + " " + GROUND + " 0.5 " + ride[2]);
			context.waitTicks(3);
			server.runCommand("ride @p mount @e[type=" + ride[1] + ",limit=1,sort=nearest]");
			context.waitTicks(15);
			context.runOnClient(client -> client.gui.toastManager().clear());
			snap(context, "pose-" + ride[0]);
			logBody(server, "on a " + ride[0]);
			server.runCommand("ride @p dismount");
			vanish(server, "@e[type=" + ride[1] + "]");
			server.runCommand("setblock " + bx + " " + GROUND + " 0 minecraft:air");
			server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
			context.waitTicks(10);
		}

		// 3. water: a pool four deep. Under the water you swim as yourself; up at the surface you're a boat; crouch to dive
		server.runCommand("fill " + (bx + 4) + " " + (GROUND - 3) + " -3 " + (bx + 12) + " " + (GROUND - 1) + " 3 minecraft:water");
		server.runCommand("tp @a " + (x + 5.0) + " " + (GROUND - 3) + " 0.5 -90 0");
		lookFrom(x + 8.0, GROUND + 1.5, -3.5, x + 7.0, GROUND - 2.0, 0.5);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(12);
		snap(context, "pose-swim");
		logBody(server, "swimming under water");
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		// swim up (hold jump), then let go at the top
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(40);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(20);
		snap(context, "pose-surface");
		logBody(server, "swam up to the surface");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(25);
		snap(context, "pose-dive");
		logBody(server, "holding crouch at the surface");
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(60);
		logBody(server, "let go of crouch under the water");
		server.runCommand("fill " + (bx + 4) + " " + (GROUND - 3) + " -3 " + (bx + 12) + " " + (GROUND - 1) + " 3 minecraft:grass_block");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		lookFrom(x + 3.4, GROUND + 1.9, -2.6, x, GROUND + 0.8, 0.5);
		context.waitTicks(15);

		// 4. crawling (a gap a block high, put straight into it)
		server.runCommand("fill " + (bx - 1) + " " + (GROUND + 1) + " -2 " + (bx + 1) + " " + (GROUND + 1) + " 3 minecraft:glass");
		context.waitTicks(15);
		snap(context, "pose-crawl");
		logBody(server, "in a gap a block high");
		server.runCommand("fill " + (bx - 1) + " " + (GROUND + 1) + " -2 " + (bx + 1) + " " + (GROUND + 1) + " 3 minecraft:air");
		context.waitTicks(15);
		logBody(server, "the gap's gone");

		// 5. an elytra flight (a real elytra: the game's own flight, not the cube glider)
		server.runCommand("item replace entity @p armor.chest with minecraft:elytra");
		server.runCommand("tp @a " + x + " " + (GROUND + 16) + " 0.5 0 20");
		context.waitTicks(6);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(3);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(6);
		final double[] at = new double[3];
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			at[0] = p.getX();
			at[1] = p.getY();
			at[2] = p.getZ();
		});
		lookFrom(at[0] + 4.0, at[1] + 1.5, at[2] - 3.0, at[0], at[1] + 0.3, at[2] + 1.0);
		context.waitTick();
		snap(context, "pose-elytra");
		logBody(server, "flying on an elytra");
		for (int t = 0; t < 120; t++) {
			final boolean[] down = {false};
			server.runOnServer(s -> down[0] = s.getPlayerList().getPlayers().getFirst().onGround());
			if (down[0]) {
				break;
			}
			context.waitTick();
		}
		context.waitTicks(30);
		logBody(server, "landed from the elytra");
		server.runCommand("clear @a");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		lookFrom(x + 3.4, GROUND + 1.9, -2.6, x, GROUND + 0.8, 0.5);
		context.waitTicks(10);

		// 6. a raised shield, a drawn bow, eating
		server.runCommand("item replace entity @p weapon.offhand with minecraft:shield");
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(12);
		snap(context, "pose-shield");
		logBody(server, "holding up a shield");
		context.getInput().releaseKey(options -> options.keyUse);
		server.runCommand("clear @a");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:bow");
		server.runCommand("give @p minecraft:arrow 8");
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(18);
		snap(context, "pose-bow");
		logBody(server, "drawing a bow");
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(5);
		server.runCommand("clear @a");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:bread 4");
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(8));
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(16);
		snap(context, "pose-eat");
		logBody(server, "eating bread");
		context.getInput().releaseKey(options -> options.keyUse);
		server.runCommand("clear @a");
		server.runCommand("kill @e[type=minecraft:arrow]");

		// 7. a ladder up a wall
		server.runCommand("fill " + bx + " " + GROUND + " 3 " + bx + " " + (GROUND + 5) + " 3 minecraft:stone_bricks");
		server.runCommand("fill " + bx + " " + GROUND + " 2 " + bx + " " + (GROUND + 5) + " 2 minecraft:ladder[facing=north]");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(30);
		snap(context, "pose-ladder");
		logBody(server, "going up a ladder");
		context.getInput().releaseKey(options -> options.keyUp);
		server.runCommand("fill " + bx + " " + GROUND + " 2 " + bx + " " + (GROUND + 5) + " 3 minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(20);
		logBody(server, "done");

		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	/** The new powers together, and a giant in water and falls. */
	private static void combos(final ClientGameTestContext context, final TestServerContext server) {
		final double x = LIFE_X + 0.5;
		everydaySetup(context, server, x);
		final int bx = LIFE_X;
		lookFrom(x + 7.0, GROUND + 4.0, -7.0, x, GROUND + 2.0, 2.0);

		// 1. a giant sends out a decoy: a giant decoy
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(16);
		snap(context, "combo-giant-decoy");
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
			new net.minecraft.world.phys.AABB(bx - 60, GROUND - 5, -60, bx + 60, GROUND + 30, 60), m -> true).forEach(m ->
			System.out.printf("[nanotech-test] everyday: a giant's decoy: scale %.2f, box %.2f x %.2f%n", m.getScale(), m.getBbWidth(), m.getBbHeight())));
		logBody(server, "a giant with the decoy out");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(30);
		logBody(server, "a giant, decoy called back");

		// 2. a giant crouching still blends in (the chameleon)
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(50);
		snap(context, "combo-giant-blend");
		logBody(server, "a giant crouching still");
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(10);

		// 3. a giant drops 6 blocks: lands as a giant (the cushion keeps your size)
		server.runCommand("tp @a " + x + " " + (GROUND + 6) + " 0.5 0 0");
		context.waitTicks(40);
		logBody(server, "a giant after dropping 6 blocks");

		// 4. a giant walks into water two deep: wades/swims as a giant, no boat
		server.runCommand("fill " + (bx + 3) + " " + (GROUND - 2) + " -3 " + (bx + 10) + " " + (GROUND - 1) + " 4 minecraft:water");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 -90 0");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(40);
		context.getInput().releaseKey(options -> options.keyUp);
		snap(context, "combo-giant-water");
		logBody(server, "a giant in water two deep");
		server.runCommand("fill " + (bx + 3) + " " + (GROUND - 2) + " -3 " + (bx + 10) + " " + (GROUND - 1) + " 4 minecraft:grass_block");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);

		// 5. a giant charged up lets out the kinetic blast
		server.runCommand("summon minecraft:zombie " + (x + 1.0) + " " + GROUND + " 4.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanocombo\"]," + HELMET + "}");
		// stand your ground while the hits charge you up (otherwise they knock you out of reach); 16 damage in all, so
		// you live through it even after earlier tests have left you hungry (no healing between the hits then)
		server.runCommand("attribute @p minecraft:knockback_resistance base set 1");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		for (int hit = 0; hit < 4; hit++) {
			server.runCommand("damage @p 4 minecraft:mob_attack by @e[tag=nanocombo,limit=1]");
			context.waitTicks(12);
		}
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(8);
		context.getInput().releaseKey(options -> options.keyShift);
		snap(context, "combo-giant-blast");
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
			new net.minecraft.world.phys.AABB(bx - 60, GROUND - 5, -60, bx + 60, GROUND + 30, 60), z -> z.entityTags().contains("nanocombo")).forEach(z ->
			System.out.printf("[nanotech-test] everyday: the zombie a giant blasted: now %.1f blocks away, health %.1f%n",
				z.distanceTo(s.getPlayerList().getPlayers().getFirst()), z.getHealth())));
		logBody(server, "a giant after the blast");
		server.runCommand("attribute @p minecraft:knockback_resistance base reset");
		vanish(server, "@e[tag=nanocombo]");

		// 6. a giant glides (jump while falling): still a giant
		server.runCommand("tp @a " + x + " " + (GROUND + 14) + " 0.5 0 10");
		jumpOnceFalling(context);
		context.waitTicks(8);
		logBody(server, "a giant jumping in the air while falling");
		for (int t = 0; t < 100; t++) {
			final boolean[] down = {false};
			server.runOnServer(s -> down[0] = s.getPlayerList().getPlayers().getFirst().onGround());
			if (down[0]) {
				break;
			}
			context.waitTick();
		}
		context.waitTicks(30);
		logBody(server, "a giant, landed from the glide");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);

		// 7. a giant rolls into a ball (sprint, then crouch): a giant boulder
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);
		logBody(server, "a giant who sprinted and crouched");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
		// back to your own size before the next part
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(30);

		// 8. tiny with the decoy out: a tiny decoy
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(3);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(20);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(16);
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
			new net.minecraft.world.phys.AABB(bx - 60, GROUND - 5, -60, bx + 60, GROUND + 30, 60), m -> true).forEach(m ->
			System.out.printf("[nanotech-test] everyday: a tiny one's decoy: scale %.2f%n", m.getScale())));
		lookFrom(x + 3.0, GROUND + 1.6, -1.5, x, GROUND + 0.3, 2.5);
		context.waitTicks(2);
		snap(context, "combo-tiny-decoy");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(30);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		logBody(server, "back to normal");

		// 9. decoy out, then the shield wall up and down: the decoy keeps running (changing form doesn't bring it back)
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		lookFrom(x - 3.5, GROUND + 2.6, -3.5, x, GROUND + 0.8, 3.0);
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		for (int frame = 0; frame < 5; frame++) {
			snap(context, String.format("clip-combo-wall-%02d", frame));
			context.waitTicks(1);
		}
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY);
		for (int frame = 5; frame < 14; frame++) {
			snap(context, String.format("clip-combo-wall-%02d", frame));
			context.waitTicks(1);
		}
		logBody(server, "decoy out, shield wall up");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY);
		for (int frame = 14; frame < 22; frame++) {
			snap(context, String.format("clip-combo-wall-%02d", frame));
			context.waitTicks(1);
		}
		logBody(server, "decoy out, shield wall down again");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(30);

		// 10. sprint to the edge of a drop and crouch to stop there: you stop at the edge (no rolling off as a ball);
		// the same on open ground still rolls you up
		server.runCommand("fill " + (bx - 3) + " " + (GROUND - 4) + " 6 " + (bx + 3) + " " + (GROUND - 1) + " 14 minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		lookFrom(x + 5.5, GROUND + 2.2, 2.5, x, GROUND + 0.2, 5.5);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		int edgeFrame = 0;
		for (int t = 0; t < 60; t++) {
			final double[] z = {0.0};
			server.runOnServer(srv -> z[0] = srv.getPlayerList().getPlayers().getFirst().getZ());
			if (z[0] > 4.9) {
				break;
			}
			snap(context, String.format("clip-combo-edge-%02d", edgeFrame++));
		}
		context.getInput().holdKey(options -> options.keyShift);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		for (int t = 0; t < 14; t++) {
			snap(context, String.format("clip-combo-edge-%02d", edgeFrame++));
			context.waitTicks(1);
		}
		logBody(server, "sprinted to the edge of a drop and crouched");
		context.getInput().releaseKey(options -> options.keyShift);
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (bx - 3) + " " + (GROUND - 4) + " 6 " + (bx + 3) + " " + (GROUND - 1) + " 14 minecraft:grass_block");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);
		logBody(server, "sprinted on open ground and crouched");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 12. crouch spam at a friend (the Minecraft hello): nothing happens; a clean double tap still copies them
		server.runCommand("summon minecraft:mannequin " + x + " " + GROUND + " 3.5 {profile:{texture:\"minecraft:entity/player/wide/steve\",model:\"wide\"},"
			+ "Rotation:[180f,0f],hide_description:1b,Tags:[\"nanospam\"]}");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 12");
		lookFrom(x + 4.2, GROUND + 1.4, 2.0, x, GROUND + 0.9, 2.0);
		context.waitTicks(10);
		int spamFrame = 0;
		for (int tap = 0; tap < 6; tap++) {
			context.getInput().holdKey(options -> options.keyShift);
			snap(context, String.format("clip-combo-spam-%02d", spamFrame++));
			context.waitTicks(1);
			context.getInput().releaseKey(options -> options.keyShift);
			snap(context, String.format("clip-combo-spam-%02d", spamFrame++));
			context.waitTicks(1);
		}
		for (int t = 0; t < 12; t++) {
			snap(context, String.format("clip-combo-spam-%02d", spamFrame++));
			context.waitTicks(1);
		}
		logMimic(context, "after crouch spam at a mannequin");
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		context.waitTicks(2);
		context.getInput().holdKeyFor(options -> options.keyShift, 2);
		int copyFrame = 0;
		for (int t = 0; t < 30; t++) {
			snap(context, String.format("clip-combo-copy-%02d", copyFrame++));
			context.waitTicks(1);
		}
		logMimic(context, "after a clean double tap at it");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 12");
		context.waitTicks(5);
		doubleCrouch(context);
		context.waitTicks(25);
		logMimic(context, "after a double tap looking away");
		// (gone for good: a mannequin sent below the world just stays there)
		server.runOnServer(srv -> srv.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
			new net.minecraft.world.phys.AABB(LIFE_X - 60, GROUND - 10, -60, LIFE_X + 60, GROUND + 30, 60), m -> m.entityTags().contains("nanospam"))
			.forEach(net.minecraft.world.entity.Entity::discard));

		// 11. crouched, placing blocks: no blending in between blocks; crouched and still long after: it does
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 40");
		server.runCommand("clear @a");
		server.runCommand("give @a minecraft:oak_planks 16");
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		for (int place = 0; place < 3; place++) {
			context.waitTicks(40);
			context.getInput().pressKey(options -> options.keyUse);
		}
		context.waitTicks(40);
		logBody(server, "crouched, placing a block every 2 seconds");
		context.waitTicks(80);
		logBody(server, "crouched and still for 6 seconds after the last block");
		context.getInput().releaseKey(options -> options.keyShift);
		server.runCommand("clear @a");
		context.waitTicks(10);

		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ powers on top of forms

	private static final int STACK_X = -1500;

	private static void logStack(final TestServerContext server, final String what) {
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			System.out.printf("[nanotech-test] stack: %s: form %s, %s, decoy out %s, charge %d, blending %s, tools %s, health %.1f, at x=%.2f y=%.2f z=%.2f%n",
				what, NanoAttachments.get(p).form(), com.jaymospowers.power.nanite.form.SizeRules.name(com.jaymospowers.power.nanite.form.SizeRules.size(p)),
				com.jaymospowers.power.nanite.form.DecoyRules.out(p), NanoAttachments.charge(p), NanoAttachments.get(p).blending(),
				com.jaymospowers.power.nanite.form.NanoTools.active(p), p.getHealth(), p.getX() - STACK_X, p.getY() - GROUND, p.getZ());
		});
	}

	private static void stackReset(final ClientGameTestContext context, final TestServerContext server, final double x, final double z, final float yaw) {
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyAttack);
		context.getInput().releaseKey(options -> options.keyJump);
		context.getInput().releaseKey(options -> options.keySprint);
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " " + z + " " + yaw + " 0");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(10);
	}

	/** Holds attack at a block until it breaks (or 200 ticks go by): how many ticks it took, or -1. */
	private static int digTicks(final ClientGameTestContext context, final TestServerContext server, final net.minecraft.core.BlockPos block,
		final String shot) {
		context.getInput().lookAt(block);
		context.waitTicks(2);
		context.getInput().holdKey(options -> options.keyAttack);
		int ticks = -1;
		for (int t = 0; t < 200; t++) {
			final boolean[] gone = {false};
			server.runOnServer(s -> gone[0] = s.overworld().getBlockState(block).isAir());
			if (gone[0]) {
				ticks = t;
				break;
			}
			if (t == 3 && shot != null) {
				context.takeScreenshot(shot);
			}
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		return ticks;
	}

	/**
	 * Powers on top of forms: the nano tools while squeezed and as a mob copy (and the tool arm in first person on the
	 * wall), the chameleon on a wall, the decoy sent from a glider, thrusters, a wall and a ball, giant and tiny while
	 * gliding and climbing, the kinetic charge soaked up as a ball and let out on thrusters, and the superhero landing
	 * out of the sky on thrusters and the glider.
	 */
	private static void stack(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = STACK_X;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -20 " + (bx + 20) + " " + (GROUND - 1) + " 40 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -20 " + (bx + 20) + " " + (GROUND + 30) + " 40 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set 6000");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			client.gui.hud.getChat().clearMessages(false);
			client.gui.toastManager().clear();
		});
		FixedCamera.active = false;

		// 1. squeezed into a gap a block high, digging on ahead with an empty hand: the nano tools work there now
		server.runCommand("fill " + (bx - 1) + " " + (GROUND + 1) + " 3 " + (bx + 1) + " " + (GROUND + 1) + " 9 minecraft:stone");
		server.runCommand("fill " + (bx - 1) + " " + GROUND + " 3 " + (bx - 1) + " " + GROUND + " 9 minecraft:stone");
		server.runCommand("fill " + (bx + 1) + " " + GROUND + " 3 " + (bx + 1) + " " + GROUND + " 9 minecraft:stone");
		server.runCommand("setblock " + bx + " " + GROUND + " 7 minecraft:stone");
		stackReset(context, server, x, 0.5, 0.0F);
		context.getInput().holdKey(options -> options.keyShift);
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 80; t++) {
			final double[] z = {0.0};
			server.runOnServer(s -> z[0] = s.getPlayerList().getPlayers().getFirst().getZ());
			if (z[0] > 5.6) {
				break;
			}
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(5);
		logStack(server, "squeezed into the gap");
		final int squeezeDig = digTicks(context, server, new net.minecraft.core.BlockPos(bx, GROUND, 7), "stack-squeeze-dig");
		System.out.println("[nanotech-test] stack: squeezed, an empty hand broke stone in " + squeezeDig + " ticks (a bare hand takes 150)");
		context.getInput().releaseKey(options -> options.keyShift);
		server.runCommand("fill " + (bx - 1) + " " + GROUND + " 3 " + (bx + 1) + " " + (GROUND + 1) + " 9 minecraft:air");

		// 2. a mob copy digging: copy a cow, then dig stone
		stackReset(context, server, x, 0.5, 0.0F);
		server.runCommand("summon minecraft:cow " + x + " " + GROUND + " 3.5 {NoAI:1b,Tags:[\"nanostack\"]}");
		server.runCommand("setblock " + (bx + 2) + " " + GROUND + " 2 minecraft:stone");
		context.waitTicks(5);
		context.getInput().lookAt(new net.minecraft.core.BlockPos(bx, GROUND, 3));
		context.waitTicks(3);
		doubleCrouch(context);
		context.waitTicks(30);
		logStack(server, "copied a cow");
		final int mobDig = digTicks(context, server, new net.minecraft.core.BlockPos(bx + 2, GROUND, 2), "stack-mob-dig");
		System.out.println("[nanotech-test] stack: as a cow copy, an empty hand broke stone in " + mobDig + " ticks (a bare hand takes 150)");
		context.getInput().lookAt(new net.minecraft.core.BlockPos(bx - 6, GROUND + 8, -6));
		context.waitTicks(3);
		doubleCrouch(context);
		context.waitTicks(20);
		logStack(server, "changed back from the cow");
		vanish(server, "@e[tag=nanostack]");

		// 3. on a wall: dig the wall in first person (the tool arm shows now), then hold still and blend in
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 8) + " 7 minecraft:stone_bricks");
		stackReset(context, server, x, 5.0, 0.0F);
		// walk up to the wall, then jump at it while still pushing
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(6);
		context.getInput().holdKey(options -> options.keyJump);
		for (int t = 0; t < 40; t++) {
			if (t == 4) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			final boolean[] climbing = {false};
			server.runOnServer(srv -> climbing[0] = NanoAttachments.get(srv.getPlayerList().getPlayers().getFirst()).form() == NanoForm.CLIMB);
			if (climbing[0]) {
				break;
			}
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(5);
		logStack(server, "climbing the wall");
		snap(context, "stack-hints-climb");
		final int climbDig = digTicks(context, server, new net.minecraft.core.BlockPos(bx, GROUND + 1, 6), "stack-climb-dig");
		System.out.println("[nanotech-test] stack: on the wall, an empty hand broke stone bricks in " + climbDig + " ticks");
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 6 minecraft:stone_bricks");
		context.waitTicks(5);
		logStack(server, "still on the wall after digging");
		// hold still on the wall: the chameleon
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		lookFrom(x + 2.6, GROUND + 2.6, 2.4, x, GROUND + 1.6, 5.8);
		context.waitTicks(3);
		snap(context, "stack-wall-before-blend");
		for (int frame = 0; frame < 30; frame++) {
			snap(context, String.format("clip-stack-blend-%02d", frame));
			context.waitTicks(1);
		}
		context.waitTicks(15);
		logStack(server, "still on the wall for 3 seconds");
		snap(context, "stack-wall-blend");
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

		// 4. giant on the wall: press J while climbing
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		logStack(server, "pressed J on the wall");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		lookFrom(x + 5.0, GROUND + 3.5, 0.0, x, GROUND + 2.5, 5.8);
		context.waitTicks(3);
		snap(context, "stack-wall-giant");
		FixedCamera.active = false;
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		logStack(server, "pressed J again on the wall");
		// a decoy sent from the wall drops and runs
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(30);
		logStack(server, "pressed H on the wall");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(20);
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 8) + " 7 minecraft:air");

		// 5. gliding: a decoy dropped from the glider, and growing into a giant glider
		stackReset(context, server, x, -10.5, 0.0F);
		server.runCommand("tp @a " + x + " " + (GROUND + 24) + " -10.5 0 10");
		jumpOnceFalling(context);
		context.waitTicks(6);
		logStack(server, "gliding");
		snap(context, "stack-hints-glider");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(6);
		logStack(server, "pressed H while gliding");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		logStack(server, "pressed J while gliding");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			FixedCamera.set(client.player.getX() + 7.0, client.player.getY() + 2.0, client.player.getZ() - 2.0, 0.0F, 0.0F);
		});
		for (int frame = 0; frame < 8; frame++) {
			context.runOnClient(client -> followFlyer(client.player, 7.0, 2.0, -2.0, 1.0F));
			snap(context, String.format("clip-stack-glide-giant-%02d", frame));
		}
		snap(context, "stack-glide-giant");
		FixedCamera.active = false;
		for (int t = 0; t < 120; t++) {
			final boolean[] down = {false};
			server.runOnServer(s -> down[0] = s.getPlayerList().getPlayers().getFirst().onGround());
			if (down[0]) {
				break;
			}
			context.waitTick();
		}
		context.waitTicks(40);
		logStack(server, "landed from the glide");
		server.runOnServer(s -> {
			for (net.minecraft.world.entity.decoration.Mannequin m : s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
				new net.minecraft.world.phys.AABB(bx - 80, GROUND - 10, -80, bx + 80, GROUND + 40, 80), m -> true)) {
				System.out.printf("[nanotech-test] stack: the decoy from the glider: health %.1f, on the ground %s, %.1f blocks up%n",
					m.getHealth(), m.onGround(), m.getY() - GROUND);
			}
		});
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(20);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		logStack(server, "back to my own size after the glide");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

		// 6. the kinetic charge soaked up as a ball
		stackReset(context, server, x, -15.5, 0.0F);
		server.runCommand("summon minecraft:zombie " + (x + 3) + " " + GROUND + " -14.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanostack\"]}");
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(5);
		for (int hit = 0; hit < 2; hit++) {
			server.runCommand("damage @p 4 minecraft:mob_attack by @e[tag=nanostack,limit=1]");
			context.waitTicks(12);
		}
		logStack(server, "a ball hit twice");
		snap(context, "stack-hints-ball");
		// a decoy sent out by the ball
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		logStack(server, "pressed H as a ball");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(20);
		vanish(server, "@e[tag=nanostack]");

		// 6b. a giant rolls up into a boulder (sprint, crouch) and stays a giant
		stackReset(context, server, x, -15.5, 0.0F);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);
		logStack(server, "a giant who sprinted and crouched");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			FixedCamera.set(client.player.getX() + 5.0, client.player.getY() + 2.5, client.player.getZ() - 3.0, 0.0F, 0.0F);
			aimAt(client.player.getX(), client.player.getY() + 0.8, client.player.getZ(), 1.0F);
		});
		context.waitTicks(2);
		snap(context, "stack-giant-ball");
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		logStack(server, "back to my own size after the boulder");

		// 6c. a giant climbs a tall wall: a giant wall climber
		server.runCommand("fill " + (bx - 4) + " " + GROUND + " -24 " + (bx + 4) + " " + (GROUND + 12) + " -23 minecraft:stone_bricks");
		stackReset(context, server, x, -19.5, 180.0F);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyJump);
		for (int t = 0; t < 40; t++) {
			if (t == 4) {
				context.getInput().releaseKey(options -> options.keyJump);
			}
			final boolean[] climbing = {false};
			server.runOnServer(srv -> climbing[0] = NanoAttachments.get(srv.getPlayerList().getPlayers().getFirst()).form() == NanoForm.CLIMB);
			if (climbing[0]) {
				break;
			}
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);
		logStack(server, "a giant at a tall wall, jumped at it");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			FixedCamera.set(client.player.getX() + 6.0, client.player.getY() + 3.0, client.player.getZ() + 6.0, 0.0F, 0.0F);
			aimAt(client.player.getX(), client.player.getY() + 2.0, client.player.getZ(), 1.0F);
		});
		context.waitTicks(2);
		snap(context, "stack-giant-climb");
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(25);
		server.runCommand("fill " + (bx - 4) + " " + GROUND + " -24 " + (bx + 4) + " " + (GROUND + 12) + " -23 minecraft:air");

		// 7. thrusters: a decoy dropped from them, the charge let out in flight, then the superhero landing out of the sky
		stackReset(context, server, x, -15.5, 0.0F);
		server.runCommand("summon minecraft:zombie " + x + " " + GROUND + " -10.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanostack\"]}");
		for (int hit = 0; hit < 3; hit++) {
			server.runCommand("damage @p 4 minecraft:mob_attack by @e[tag=nanostack,limit=1]");
			context.waitTicks(12);
		}
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(10);
		doubleJump(context);
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(25);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(5);
		logStack(server, "up on thrusters");
		snap(context, "stack-hints-thrust");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		logStack(server, "pressed H on thrusters");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(15);
		// crouch + punch, looking down at the zombie
		context.getInput().lookAt(new net.minecraft.core.BlockPos(bx, GROUND, -10));
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(5);
		logStack(server, "crouched and punched on thrusters");
		// keep holding crouch: sink all the way down and land (filmed from the side)
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			FixedCamera.set(client.player.getX() + 9.0, GROUND + 4.0, client.player.getZ() + 2.0, 0.0F, 0.0F);
		});
		int landFrame = 0;
		for (int t = 0; t < 120; t++) {
			final boolean[] human = {false};
			server.runOnServer(s -> human[0] = NanoAttachments.get(s.getPlayerList().getPlayers().getFirst()).form() == NanoForm.HUMAN);
			if (human[0]) {
				break;
			}
			context.runOnClient(client -> aimAt(client.player.getX(), client.player.getY() + 0.9, client.player.getZ(), 1.0F));
			snap(context, String.format("clip-stack-land-%02d", landFrame++));
		}
		for (int t = 0; t < 16; t++) {
			context.runOnClient(client -> aimAt(client.player.getX(), client.player.getY() + 0.9, client.player.getZ(), 1.0F));
			snap(context, String.format("clip-stack-land-%02d", landFrame++));
			context.waitTicks(1);
		}
		snap(context, "stack-thrust-landing");
		FixedCamera.active = false;
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(20);
		logStack(server, "landed from thrusters holding crouch");
		vanish(server, "@e[tag=nanostack]");

		// 8. the glider: dive into the ground holding crouch
		stackReset(context, server, x, -15.5, 0.0F);
		server.runCommand("tp @a " + x + " " + (GROUND + 26) + " -15.5 0 10");
		jumpOnceFalling(context);
		context.waitTicks(10);
		server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 70");
		context.getInput().holdKey(options -> options.keyShift);
		for (int t = 0; t < 120; t++) {
			final boolean[] human = {false};
			server.runOnServer(s -> human[0] = NanoAttachments.get(s.getPlayerList().getPlayers().getFirst()).form() == NanoForm.HUMAN);
			if (human[0]) {
				break;
			}
			context.waitTick();
		}
		context.waitTicks(3);
		snap(context, "stack-glide-landing");
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(20);
		logStack(server, "dived into the ground on the glider holding crouch");

		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ keys for gestures, and gestures switched off

	private static void bind(final net.minecraft.client.KeyMapping key, final int code) {
		key.setKey(com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(code));
		net.minecraft.client.KeyMapping.resetMapping();
	}

	static NanoForm formNow(final TestServerContext server) {
		final NanoForm[] form = {NanoForm.HUMAN};
		server.runOnServer(s -> form[0] = NanoAttachments.get(s.getPlayerList().getPlayers().getFirst()).form());
		return form[0];
	}

	/**
	 * Every power that starts with a gesture also has its own key (unbound until set), and each gesture can be switched
	 * off: then only the key starts that power (getting back out works the same as ever).
	 */
	private static void keys(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = STACK_X;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -20 " + (bx + 20) + " " + (GROUND - 1) + " 40 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -20 " + (bx + 20) + " " + (GROUND + 30) + " 40 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("time set 6000");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			bind(com.jaymospowers.client.power.nanite.NanoInput.COPY_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_K);
			bind(com.jaymospowers.client.power.nanite.NanoInput.BALL_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_U);
			bind(com.jaymospowers.client.power.nanite.NanoInput.SWARM_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_Y);
			bind(com.jaymospowers.client.power.nanite.NanoInput.THRUST_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_M);
			bind(com.jaymospowers.client.power.nanite.NanoInput.GLIDE_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_COMMA);
			bind(com.jaymospowers.client.power.nanite.NanoInput.BLAST_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_PERIOD);
			bind(com.jaymospowers.client.power.nanite.NanoInput.BRIDGE_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_SEMICOLON);
			bind(com.jaymospowers.client.power.nanite.NanoInput.CLIMB_KEY, com.mojang.blaze3d.platform.InputConstants.KEY_APOSTROPHE);
		});
		context.waitTicks(5);
		// the mod's keys in Controls (at the bottom of the list)
		context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(null, client.options)));
		context.waitTicks(5);
		context.runOnClient(client -> {
			for (net.minecraft.client.gui.components.events.GuiEventListener child : client.gui.screen().children()) {
				if (child instanceof net.minecraft.client.gui.components.AbstractSelectionList<?> list) {
					list.setScrollAmount(list.maxScrollAmount());
				}
			}
		});
		context.waitTicks(5);
		snap(context, "keys-controls");
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(5);

		// the ball from its key, standing still; again to stand up
		lookFrom(x + 3.0, GROUND + 1.8, -2.0, x, GROUND + 0.6, 0.5);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.BALL_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] keys: pressed the ball key standing still: " + formNow(server));
		snap(context, "keys-ball");
		playerCamera(context);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.BALL_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] keys: pressed it again: " + formNow(server));
		// the ball gesture switched off: sprint + crouch does nothing now
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.BALL, false));
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(8);
		System.out.println("[nanotech-test] keys: sprint + crouch with the ball gesture off: " + formNow(server));
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.BALL, true));
		setFormEverywhere(server, NanoForm.HUMAN);

		// the swarm from its key, and back
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SWARM_KEY);
		context.waitTicks(15);
		System.out.println("[nanotech-test] keys: pressed the swarm key: " + formNow(server));
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SWARM_KEY);
		context.waitTicks(25);
		System.out.println("[nanotech-test] keys: pressed it again: " + formNow(server));

		// thrusters from their key, on the ground (a hop, then they light); again to turn them off
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.THRUST_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] keys: pressed the thrusters key on the ground: " + formNow(server));
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.THRUST_KEY);
		context.waitTicks(30);
		System.out.println("[nanotech-test] keys: pressed it again: " + formNow(server));

		// the glider from its key, the moment you're in the air (no fall needed first)
		server.runCommand("tp @a " + x + " " + (GROUND + 12) + " 0.5 0 10");
		lookFrom(x + 7.0, GROUND + 11.0, 4.0, x, GROUND + 9.0, 4.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		snap(context, "clip-keys-glide-00");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.GLIDE_KEY);
		for (int frame = 1; frame < 5; frame++) {
			snap(context, String.format("clip-keys-glide-%02d", frame));
			context.waitTick();
		}
		context.waitTicks(3);
		System.out.println("[nanotech-test] keys: pressed the glider key in the air: " + formNow(server));
		for (int frame = 5; frame < 25; frame++) {
			snap(context, String.format("clip-keys-glide-%02d", frame));
			context.waitTick();
		}
		playerCamera(context);
		for (int t = 0; t < 100 && formNow(server) != NanoForm.HUMAN; t++) {
			context.waitTick();
		}
		// the glider gesture switched off: jumping while falling doesn't open it
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.GLIDE, false));
		server.runCommand("tp @a " + x + " " + (GROUND + 12) + " 0.5 0 10");
		jumpOnceFalling(context);
		context.waitTicks(6);
		System.out.println("[nanotech-test] keys: jumped while falling with the glider gesture off: " + formNow(server));
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.GLIDE, true));
		for (int t = 0; t < 60; t++) {
			context.waitTick();
		}
		setFormEverywhere(server, NanoForm.HUMAN);

		// the wall climber from its key, standing at a wall; then its gesture switched off (checked by the world)
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 8) + " 7 minecraft:stone_bricks");
		server.runCommand("tp @a " + x + " " + GROUND + " 5.6 0 0");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.CLIMB_KEY);
		context.waitTicks(8);
		System.out.println("[nanotech-test] keys: pressed the wall climber key at a wall: " + formNow(server));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.CLIMB, false));
		server.runCommand("tp @a " + x + " " + GROUND + " 5.0 0 0");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(6);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(4);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keyUp);
		System.out.println("[nanotech-test] keys: jumped at the wall with the climber gesture off: " + formNow(server));
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.CLIMB, true));
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 8) + " 7 minecraft:air");
		setFormEverywhere(server, NanoForm.HUMAN);

		// the bridge from its key at an edge (and nothing without a gap)
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 30");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.BRIDGE_KEY);
		context.waitTicks(5);
		System.out.println("[nanotech-test] keys: pressed the bridge key on flat ground: " + formNow(server));
		server.runCommand("fill " + (bx - 3) + " " + (GROUND - 3) + " 2 " + (bx + 3) + " " + (GROUND - 1) + " 6 minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 1.6 0 30");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.BRIDGE_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] keys: pressed the bridge key at the edge of a gap: " + formNow(server));
		lookFrom(x + 7.0, GROUND + 2.5, 4.0, x, GROUND - 0.5, 4.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
		snap(context, "keys-bridge");
		playerCamera(context);
		server.runCommand("tp @a " + x + " " + GROUND + " -3.5 0 0");
		context.waitTicks(30);
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (bx - 3) + " " + (GROUND - 3) + " 2 " + (bx + 3) + " " + (GROUND - 1) + " 6 minecraft:grass_block");

		// the kinetic blast from its key, no crouch
		server.runCommand("tp @a " + x + " " + GROUND + " -5.5 0 0");
		server.runCommand("summon minecraft:zombie " + x + " " + GROUND + " -2.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanokeys\"]}");
		for (int hit = 0; hit < 3; hit++) {
			server.runCommand("damage @p 4 minecraft:mob_attack by @e[tag=nanokeys,limit=1]");
			context.waitTicks(12);
		}
		server.runCommand("tp @a " + x + " " + GROUND + " -5.5 0 0");
		context.waitTicks(5);
		final int[] before = {0};
		server.runOnServer(s -> before[0] = NanoAttachments.charge(s.getPlayerList().getPlayers().getFirst()));
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.BLAST_KEY);
		context.waitTicks(8);
		final int[] after = {0};
		server.runOnServer(s -> after[0] = NanoAttachments.charge(s.getPlayerList().getPlayers().getFirst()));
		System.out.println("[nanotech-test] keys: pressed the blast key, standing: charge " + before[0] + " -> " + after[0]);
		vanish(server, "@e[tag=nanokeys]");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");

		// copying from its key, and the double-tap gesture switched off
		server.runCommand("summon minecraft:mannequin " + x + " " + GROUND + " 3.5 {profile:{texture:\"minecraft:entity/player/wide/steve\",model:\"wide\"},"
			+ "Rotation:[180f,0f],hide_description:1b,Tags:[\"nanokeys\"]}");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 12");
		context.waitTicks(10);
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.TAPS, false));
		doubleCrouch(context);
		context.waitTicks(20);
		logMimic(context, "a double tap at a mannequin with the gesture off");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.COPY_KEY);
		context.waitTicks(25);
		logMimic(context, "pressed the copy key at it");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 12");
		context.waitTicks(5);
		doubleCrouch(context);
		context.waitTicks(20);
		logMimic(context, "a double tap looking away (changing back still works with the gesture off)");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.setGesture(com.jaymospowers.power.nanite.form.Gestures.TAPS, true));
		server.runOnServer(srv -> srv.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
			new net.minecraft.world.phys.AABB(bx - 60, GROUND - 10, -60, bx + 60, GROUND + 30, 60), m -> m.entityTags().contains("nanokeys"))
			.forEach(net.minecraft.world.entity.Entity::discard));

		context.runOnClient(client -> {
			for (net.minecraft.client.KeyMapping key : com.jaymospowers.client.power.nanite.NanoInput.GESTURE_KEYS) {
				key.setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
			}
			net.minecraft.client.KeyMapping.resetMapping();
			setHud(client, false);
		});
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	private static final int FLOW_X = -1700;

	/**
	 * Powers switched off for a whole world (/nanoworld, ops only): nobody can use them, the powers screen shows them
	 * as the world's, the wheel leaves them out; switched back on, they work again.
	 */
	private static void world(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = FLOW_X;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " -10.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -30 " + (bx + 20) + " " + (GROUND - 1) + " -2 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -30 " + (bx + 20) + " " + (GROUND + 10) + " -2 minecraft:air");
		server.runCommand("gamemode survival @a");
		context.runOnClient(client -> setHud(client, true));
		final java.util.function.Supplier<String> decoy = () -> {
			final boolean out = context.computeOnClient(client -> com.jaymospowers.power.nanite.form.DecoyRules.out(client.player));
			return Boolean.toString(out);
		};

		// 1. the decoy switched off for the whole world
		server.runCommand("nanoworld decoy off");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] world: pressed H with the decoy off for the world: decoy out " + decoy.get()
			+ ", my game thinks it's allowed: " + context.computeOnClient(client -> com.jaymospowers.power.nanite.form.WorldPowers.allows(NanoFeatures.DECOY)));
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] world: the wheel with the decoy off for the world: " + wheelNow(context));
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
		}
		// the powers screen: the decoy's switch says it's the world's, and can't be flipped
		context.runOnClient(client -> client.gui.setScreen(new com.jaymospowers.client.power.nanite.NanoScreen(null)));
		context.waitTicks(5);
		context.runOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, "Decoy");
			System.out.println("[nanotech-test] world: the decoy's switch: " + (widget == null ? "(not there)"
				: "\"" + widget.getMessage().getString() + "\", can be clicked " + widget.active));
		});
		context.runOnClient(client -> {
			for (net.minecraft.client.gui.components.events.GuiEventListener child : client.gui.screen().children()) {
				if (child instanceof net.minecraft.client.gui.components.OptionsList list) {
					for (Object item : list.children()) {
						final net.minecraft.client.gui.components.ContainerObjectSelectionList.Entry<?> entry =
							(net.minecraft.client.gui.components.ContainerObjectSelectionList.Entry<?>) item;
						for (net.minecraft.client.gui.components.events.GuiEventListener widget : entry.children()) {
							if (widget instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().startsWith("Decoy")) {
								list.setScrollAmount(list.scrollAmount() + entry.getY() - list.getY() - 60);
							}
						}
					}
				}
			}
		});
		context.waitTicks(3);
		final double[] at = context.computeOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, "Decoy");
			return widget == null ? null : centerOf(client, widget);
		});
		if (at != null) {
			context.getInput().setCursorPos(at[0], at[1]);
			context.waitTicks(25);
		}
		snap(context, "world-screen");
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(5);

		// 2. allowed again: it works
		server.runCommand("nanoworld decoy on");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] world: pressed H with the decoy allowed again: decoy out " + decoy.get());
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(20);

		// 3. every power off for the world: sprint + crouch is just a crouch, and the wheel has nothing to show
		server.runCommand("nanoworld all off");
		server.runCommand("nanoworld");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(8);
		System.out.println("[nanotech-test] world: sprint + crouch with every power off for the world: " + formNow(server));
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] world: the wheel with every power off for the world: " + wheelNow(context));
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		server.runCommand("nanoworld all on");
		server.runCommand("nanoworld");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(8);
		System.out.println("[nanotech-test] world: sprint + crouch with every power allowed again: " + formNow(server));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.runOnClient(client -> setHud(client, false));
		context.waitTicks(10);
	}

	private static final int ENERGY_X = -1800;

	private static float energyNow(final TestServerContext server) {
		final float[] energy = {0.0F};
		server.runOnServer(s -> energy[0] = NanoAttachments.energy(s.getPlayerList().getPlayers().getFirst()));
		return energy[0];
	}

	private static void setEnergy(final TestServerContext server, final float energy) {
		server.runOnServer(s -> NanoAttachments.setEnergy(s.getPlayerList().getPlayers().getFirst(), energy));
	}

	static String overlayNow(final ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			final Component message = ((HudAccessor) client.gui.hud).nanotech$getOverlayMessage();
			return message == null ? "" : message.getString();
		});
	}

	private static float exhaustionNow(final TestServerContext server) {
		final float[] level = {0.0F};
		server.runOnServer(s -> {
			try {
				final java.lang.reflect.Field field = net.minecraft.world.food.FoodData.class.getDeclaredField("exhaustionLevel");
				field.setAccessible(true);
				level[0] = field.getFloat(s.getPlayerList().getPlayers().getFirst().getFoodData());
			} catch (ReflectiveOperationException e) {
				level[0] = -1.0F;
			}
		});
		return level[0];
	}

	private static String healthNow(final TestServerContext server) {
		final float[] health = {0.0F};
		server.runOnServer(s -> health[0] = s.getPlayerList().getPlayers().getFirst().getHealth());
		return String.format("%.1f", health[0]);
	}

	/** Waits until the player is on the ground (or the ticks run out); how many ticks it took. */
	private static int waitLanded(final ClientGameTestContext context, final TestServerContext server, final int most) {
		for (int t = 0; t < most; t++) {
			final boolean[] ground = {false};
			server.runOnServer(s -> ground[0] = s.getPlayerList().getPlayers().getFirst().onGround());
			if (ground[0] && t > 2) {
				return t;
			}
			context.waitTick();
		}
		return most;
	}

	/**
	 * Fair play, the default in survival: powers cost energy. One pool of 100, shown as a bar above the hunger bar.
	 * Thrusters take 5 to light and 4 a second (9 boosting); out of energy in the air they turn into the glider; with
	 * too little, a power doesn't start (and says why). Energy refills at 5 a second a second after it was last spent,
	 * only on solid footing, and makes you hungry (slower when hungry, none when starving). The cushion soaks falls at
	 * 2 energy a point. The blade and the tools copy the best sword and tool you carry, which take the wear. The suit
	 * plates like gold, the scan costs 30 and finds rare ores only close by, a giant shrinks when it runs out, and
	 * /nanoworld costs off makes everything free again.
	 */
	private static void energy(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = ENERGY_X;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -20 " + (bx + 20) + " " + (GROUND - 1) + " 60 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -20 " + (bx + 20) + " " + (GROUND + 40) + " 60 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("nanoworld costs on");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(10);
		setEnergy(server, com.jaymospowers.power.nanite.form.EnergyRules.MAX);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Toggle(NanoFeatures.CUSHION, true)));
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(5);
		System.out.println("[nanotech-test] energy: costs on: fair on the world side " + server.computeOnServer(s ->
			com.jaymospowers.power.nanite.form.EnergyRules.fair(s.getPlayerList().getPlayers().getFirst())) + ", my game thinks fair "
			+ context.computeOnClient(client -> com.jaymospowers.power.nanite.form.EnergyRules.fair(client.player)) + ", energy " + energyNow(server));

		// 1. thrusters: 5 to light, then 4 a second (9 on the boosters)
		context.runOnClient(client -> setHud(client, true));
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(3);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(2);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.THRUST)));
		context.waitTicks(2);
		System.out.printf("[nanotech-test] energy: lit the thrusters: form %s, energy %.1f (100 - 1 to light)%n", formNow(server), energyNow(server));
		context.waitTicks(40);
		System.out.printf("[nanotech-test] energy: hovering 2 s: energy %.1f (about 2 less), client sees %.1f%n", energyNow(server),
			context.computeOnClient(client -> NanoAttachments.energy(client.player)));
		snap(context, "energy-hud-thrust");
		final float beforeBoost = energyNow(server);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keySprint);
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyUp);
		System.out.printf("[nanotech-test] energy: 1 s on the boosters: %.1f -> %.1f (about 2.5 less)%n", beforeBoost, energyNow(server));
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.UNTHRUST)));
		waitLanded(context, server, 100);
		context.waitTicks(5);

		// 2. running out up in the air: the jets cut out and the glider takes over
		server.runCommand("tp @a " + x + " " + (GROUND + 26) + " 0.5 0 0");
		context.waitTicks(3);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.THRUST)));
		context.waitTicks(4);
		setEnergy(server, 6.0F);
		NanoForm was = formNow(server);
		System.out.printf("[nanotech-test] energy: high up on thrusters with 6 energy left: form %s%n", was);
		for (int t = 0; t < 60; t++) {
			final NanoForm now = formNow(server);
			if (now != was) {
				System.out.printf("[nanotech-test] energy: after %d ticks: %s -> %s, energy %.1f, message \"%s\"%n", t, was, now, energyNow(server),
					overlayNow(context));
				was = now;
			}
			if (t >= 26 && t < 40 && t % 2 == 0) {
				snap(context, String.format("energy-out-%02d", (t - 26) / 2));
			} else {
				context.waitTick();
			}
		}
		final int landed = waitLanded(context, server, 300);
		System.out.printf("[nanotech-test] energy: glided down in %d ticks: health %s, form %s%n", landed, healthNow(server), formNow(server));
		context.waitTicks(10);

		// 3. too little to start: it doesn't, and says why (lighting takes 1)
		setEnergy(server, 0.5F);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(3);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(2);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.THRUST)));
		context.waitTicks(3);
		System.out.printf("[nanotech-test] energy: thrusters with 0.5 energy: form %s, message \"%s\"%n", formNow(server), overlayNow(context));
		waitLanded(context, server, 40);
		// the wheel shows the costs, and what's out of reach
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] energy: the wheel's thrusters with 0.5 energy: " + context.computeOnClient(client ->
			client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel ? wheel.describe("Thrusters") : "(closed)"));
		System.out.println("[nanotech-test] energy: the wheel's glider: " + context.computeOnClient(client ->
			client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel ? wheel.describe("Glider") : "(closed)"));
		snap(context, "energy-wheel-low");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
		}

		// 4. refilling: 20 a second on the ground, and it makes you hungry; slower when hungry, not at all when starving or up in the air
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(5);
		setEnergy(server, 50.0F);
		float exhaustion = exhaustionNow(server);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] energy: refill on the ground for 2 s: 50 -> %.1f, exhaustion +%.2f (20 a second after half a second, so full; 0.01 a point)%n", energyNow(server),
			exhaustionNow(server) - exhaustion);
		snap(context, "energy-hud-refill");
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(5));
		setEnergy(server, 50.0F);
		context.waitTicks(30);
		System.out.printf("[nanotech-test] energy: hungry (food 5), 1.5 s: 50 -> %.1f (half as fast: about 60)%n", energyNow(server));
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getFoodData().setFoodLevel(0));
		setEnergy(server, 50.0F);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] energy: starving (food 0), 2 s: 50 -> %.1f (no refill)%n", energyNow(server));
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		server.runCommand("tp @a " + x + " " + (GROUND + 30) + " 0.5 0 0");
		server.runCommand("effect give @a minecraft:slow_falling 10 0 true");
		context.waitTicks(3);
		setEnergy(server, 50.0F);
		context.waitTicks(60);
		System.out.printf("[nanotech-test] energy: falling slowly through the air, 3 s: 50 -> %.1f (no refill up there)%n", energyNow(server));
		waitLanded(context, server, 400);
		server.runCommand("effect clear @a minecraft:slow_falling");
		context.waitTicks(5);

		// 5. the cushion: 2 energy a point of fall damage, and what it can't pay for hurts
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		setEnergy(server, com.jaymospowers.power.nanite.form.EnergyRules.MAX);
		context.waitTicks(5);
		server.runCommand("tp @a " + x + " " + (GROUND + 21) + " 0.5 0 0");
		waitLanded(context, server, 100);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] energy: fell 21 blocks with 100 energy: health %s, energy %.1f (each point soaked takes 0.5)%n",
			healthNow(server), energyNow(server));
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(3);
		setEnergy(server, 10.0F);
		server.runCommand("tp @a " + x + " " + (GROUND + 21) + " 0.5 0 0");
		waitLanded(context, server, 100);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] energy: fell 21 blocks with 10 energy: health %s (5 soaked, 13 hurt), energy %.1f, message \"%s\"%n",
			healthNow(server), energyNow(server), overlayNow(context));
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(5);

		// 6. the blade: a stone sword's with no sword along; the best sword carried (enchantments and all), which takes the wear
		final java.util.function.Supplier<String> blade = () -> server.computeOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			return String.format("damage %.1f, speed %.2f", p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE),
				p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED));
		});
		server.runCommand("clear @a");
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		waitOutOf(context, server, NanoForm.CUSHION, 40, null); // (the cushion's splat after a fall has no hands)
		context.waitTicks(5);
		System.out.println("[nanotech-test] energy: the blade with no sword along: " + blade.get() + " (a stone sword: 5, 1.6)");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:diamond_sword");
		server.runCommand("enchant @p minecraft:sharpness 5");
		server.runCommand("item replace entity @p inventory.0 from entity @p weapon.mainhand");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		context.waitTicks(5);
		System.out.println("[nanotech-test] energy: the blade carrying a diamond sword (Sharpness V): " + blade.get() + " (7, 1.6)");
		server.runCommand("summon minecraft:zombie " + x + " " + GROUND + " 2.2 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"energyblade\"],"
			+ "attributes:[{id:\"minecraft:max_health\",base:60.0}],Health:60.0f}");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 20");
		context.waitTicks(30);
		final float[] zombie = {0.0F};
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
			new net.minecraft.world.phys.AABB(bx - 3, GROUND - 1, -1, bx + 4, GROUND + 3, 5)).forEach(z -> zombie[0] = z.getHealth()));
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(5);
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
				new net.minecraft.world.phys.AABB(bx - 3, GROUND - 1, -1, bx + 4, GROUND + 3, 5)).forEach(z ->
				System.out.printf("[nanotech-test] energy: one blade hit on a zombie: health %.1f -> %.1f; the carried sword's wear: %d%n",
					zombie[0], z.getHealth(), p.getInventory().getItem(9).getDamageValue()));
		});
		server.runCommand("kill @e[tag=energyblade]");
		server.runCommand("clear @a");
		context.waitTicks(5);

		// 7. the tools: the best tool carried (it takes the wear and decides the drops); stone-level with none
		server.runCommand("item replace entity @p inventory.1 with minecraft:iron_pickaxe");
		context.waitTicks(3);
		digAhead(context, server, bx, "minecraft:stone", "carrying an iron pickaxe");
		digAhead(context, server, bx, "minecraft:diamond_ore", "carrying an iron pickaxe");
		server.runOnServer(s -> System.out.printf("[nanotech-test] energy: the iron pickaxe's wear after two blocks: %d%n",
			s.getPlayerList().getPlayers().getFirst().getInventory().getItem(10).getDamageValue()));
		server.runCommand("clear @a");
		context.waitTicks(3);
		digAhead(context, server, bx, "minecraft:diamond_ore", "with no tool along (stone-level)");
		digAhead(context, server, bx, "minecraft:iron_ore", "with no tool along (stone-level)");

		// 8. the suit plates like gold (11) here
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		context.waitTicks(10);
		System.out.println("[nanotech-test] energy: suited up with no armor on: armor " + server.computeOnServer(s ->
			s.getPlayerList().getPlayers().getFirst().getArmorValue()) + " (gold: 11)");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		context.waitTicks(10);

		// 9. the scan: 30 energy; rare ores only within 8 blocks, common ones within 16
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 6 minecraft:diamond_ore");
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 13 minecraft:diamond_ore");
		server.runCommand("setblock " + (bx + 3) + " " + (GROUND + 1) + " 11 minecraft:iron_ore");
		server.runCommand("setblock " + bx + " " + (GROUND + 1) + " 20 minecraft:iron_ore");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		setEnergy(server, com.jaymospowers.power.nanite.form.EnergyRules.MAX);
		context.waitTicks(10);
		final boolean scanned = context.computeOnClient(client -> com.jaymospowers.client.power.nanite.look.ScanPulse.start(client));
		context.waitTicks(5);
		System.out.printf("[nanotech-test] energy: scan with 100: went out %s, energy %.1f, ores lit %d (diamond at 5, iron at 11: 2)%n", scanned,
			energyNow(server), context.computeOnClient(client -> com.jaymospowers.client.power.nanite.look.ScanPulse.oreCount()));
		setEnergy(server, 20.0F);
		context.waitTicks(3);
		final boolean scannedLow = context.computeOnClient(client -> com.jaymospowers.client.power.nanite.look.ScanPulse.start(client));
		System.out.printf("[nanotech-test] energy: scan with 20: went out %s, message \"%s\"%n", scannedLow, overlayNow(context));
		server.runCommand("fill " + (bx - 5) + " " + (GROUND + 1) + " 0 " + (bx + 5) + " " + (GROUND + 1) + " 25 minecraft:air");

		// 10. a giant shrinks back when the energy runs out
		setEnergy(server, 30.0F);
		context.waitTicks(3);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SIZE_GIANT)));
		context.waitTicks(10);
		System.out.printf("[nanotech-test] energy: grew into a giant with 30: size %s, energy %.1f%n", server.computeOnServer(s ->
			com.jaymospowers.power.nanite.form.SizeRules.name(com.jaymospowers.power.nanite.form.SizeRules.size(s.getPlayerList().getPlayers().getFirst()))), energyNow(server));
		setEnergy(server, 0.03F);
		context.waitTicks(30);
		System.out.printf("[nanotech-test] energy: the giant ran out: size %s, message \"%s\"%n", server.computeOnServer(s ->
			com.jaymospowers.power.nanite.form.SizeRules.name(com.jaymospowers.power.nanite.form.SizeRules.size(s.getPlayerList().getPlayers().getFirst()))), overlayNow(context));
		context.waitTicks(30);

		// 11. the world's rules: costs off (everything free again, the bar gone)
		// (no starter nanites in the pack, so there is no starter switch to try)
		server.runCommand("nanoworld");
		setEnergy(server, 40.0F);
		server.runCommand("nanoworld costs off");
		context.waitTicks(5);
		System.out.printf("[nanotech-test] energy: costs off: fair %s, energy %.1f (full), my game thinks fair %s%n", server.computeOnServer(s ->
			com.jaymospowers.power.nanite.form.EnergyRules.fair(s.getPlayerList().getPlayers().getFirst())), energyNow(server),
			context.computeOnClient(client -> com.jaymospowers.power.nanite.form.EnergyRules.fair(client.player)));
		System.out.println("[nanotech-test] energy: the blade with costs off: " + blade.get() + " (8, 4.0)");
		context.runOnClient(client -> setHud(client, false));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	private static final int TERRAIN_X = -2600;
	/**
	 * The course's ground height (blocks above the plain) at each step along it: a forest floor, a mountain (mostly
	 * one-block rises, with a few two-block ones), and the way down (drops of one to four blocks, and a six-block cliff).
	 */
	private static final int[] TERRAIN = {
		0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0,
		1, 1, 2, 2, 3, 4, 4, 6, 6, 7, 8, 8, 9, 11, 11, 12, 13, 13, 14, 15, 15, 16, 18, 18, 19, 19, 20, 20, 20, 20,
		20, 19, 19, 17, 17, 16, 13, 13, 13, 9, 9, 8, 8, 2, 2, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0};
	/** Where the course ends (a player past here has made it). */
	private static final double TERRAIN_END = 82.0;

	/**
	 * A forest and a mountain, run the way people really play: a player who jumps at each step, one who mashes jump
	 * (two quick taps at each step), one who holds jump the whole way, and one with the game's auto-jump on. For each:
	 * how long it took, every change of form on the way (none is wanted: running should just be running), how often
	 * they got held up, and any damage. NANOTECH_ONLY=terrain.
	 */
	private static void terrain(final ClientGameTestContext context, final TestServerContext server) {
		final int x0 = TERRAIN_X;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (x0 + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		for (int z = -4; z < 96; z += 25) {
			server.runCommand("fill " + (x0 - 12) + " " + GROUND + " " + z + " " + (x0 + 12) + " " + (GROUND + 30) + " " + (z + 24) + " minecraft:air");
		}
		for (int z = 0; z < TERRAIN.length; z++) {
			final int h = TERRAIN[z];
			if (h > 0) {
				final String block = z == 14 ? "minecraft:oak_log[axis=x]" : "minecraft:stone";
				server.runCommand("fill " + (x0 - 3) + " " + GROUND + " " + z + " " + (x0 + 3) + " " + (GROUND + h - 1) + " " + z + " " + block);
				if (z != 14) {
					server.runCommand("fill " + (x0 - 3) + " " + (GROUND + h - 1) + " " + z + " " + (x0 + 3) + " " + (GROUND + h - 1) + " " + z
						+ " minecraft:grass_block");
				}
			}
		}
		// the forest: trees beside the path, a bush on it, and low branches over it (over the mound at 18, so a jump
		// up onto it hits its head)
		final String[][] trees = {{"oak", "-3", "8"}, {"birch", "3", "12"}, {"fancy_oak", "-4", "22"}, {"oak", "3", "27"}, {"spruce", "-4", "40"},
			{"spruce", "4", "48"}};
		for (String[] tree : trees) {
			final int z = Integer.parseInt(tree[2]);
			server.runCommand("place feature minecraft:" + tree[0] + " " + (x0 + Integer.parseInt(tree[1])) + " " + (GROUND + TERRAIN[z]) + " " + z);
		}
		server.runCommand("setblock " + x0 + " " + GROUND + " 10 minecraft:oak_leaves[persistent=true]");
		server.runCommand("fill " + (x0 - 1) + " " + (GROUND + 3) + " 16 " + (x0 + 1) + " " + (GROUND + 3) + " 20 minecraft:oak_leaves[persistent=true]");
		server.runCommand("fill " + (x0 - 1) + " " + (GROUND + 2) + " 23 " + (x0 + 1) + " " + (GROUND + 2) + " 24 minecraft:oak_leaves[persistent=true]");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty peaceful");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			client.options.autoJump().set(false);
		});
		FixedCamera.active = false;
		terrainRun(context, server, "just runs (no jumping)", 0);
		terrainRun(context, server, "just walks (no sprint, no jumping)", 5);
		terrainRun(context, server, "jumps at each step", 1);
		terrainRun(context, server, "mashes jump", 2);
		terrainRun(context, server, "holds jump", 3);
		terrainRun(context, server, "auto-jump on", 4);
		context.runOnClient(client -> client.options.autoJump().set(false));
		setFormEverywhere(server, NanoForm.HUMAN);
	}

	/**
	 * One run down the course. Style 0 just sprints (never jumps); 5 just walks; 1 taps jump at each step ahead (and when
	 * held up); 2 taps it twice quickly; 3 holds it; 4 leaves it to the game's auto-jump. Logs the time, the forms on the
	 * way, hold-ups, steps poured up (and the tallest), and damage.
	 */
	private static void terrainRun(final ClientGameTestContext context, final TestServerContext server, final String style, final int how) {
		final int x0 = TERRAIN_X;
		server.runCommand("tp @a " + (x0 + 0.5) + " " + GROUND + " 0.5 0 0");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.runOnClient(client -> client.options.autoJump().set(how == 4));
		context.waitTicks(20);
		final float[] health = new float[1];
		context.runOnClient(client -> health[0] = client.player.getHealth());
		final StringBuilder forms = new StringBuilder();
		final NanoForm[] last = {NanoForm.HUMAN};
		final int[] changes = {0};
		final int[] held = {0, 0};
		final double[] lastZ = {0.5};
		final int[] finished = {-1};
		final int[] nextTap = {0};
		final int[] tapRelease = {-1, -1};
		final double[] maxFall = {0.0};
		final int[] fallHurt = {0};
		// steps poured up (on the ground before and after, and higher), and the tallest one
		final int[] pours = {0};
		final double[] tallest = {0.0};
		final double[] lastY = {Double.NaN};
		final boolean[] lastGround = {true};
		// (filmed for a video, from behind, when asked: NANOTECH_FILM_TERRAIN set; the plain run isn't, so its timing stays the same)
		final boolean film = how == 0 && System.getenv("NANOTECH_FILM_TERRAIN") != null;
		if (film) {
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		}
		context.getInput().holdKey(options -> options.keyUp);
		if (how != 5) {
			context.getInput().holdKey(options -> options.keySprint);
		}
		if (how == 3) {
			context.getInput().holdKey(options -> options.keyJump);
		}
		final int limit = 900;
		for (int t = 0; t < limit && finished[0] < 0; t++) {
			final int tick = t;
			final boolean[] tap = {false};
			context.runOnClient(client -> {
				final net.minecraft.client.player.LocalPlayer p = client.player;
				p.setYRot(0.0F);
				p.setXRot(10.0F);
				final NanoForm form = NanoAttachments.get(p).form();
				if (form != last[0]) {
					changes[0]++;
					forms.append(String.format(" %s@z%.0f", form, p.getZ()));
					last[0] = form;
				}
				maxFall[0] = Math.max(maxFall[0], p.fallDistance);
				if (p.hurtTime == 9) {
					fallHurt[0]++;
				}
				if (!Double.isNaN(lastY[0]) && lastGround[0] && p.onGround() && p.getY() - lastY[0] > 0.7) {
					pours[0]++;
					tallest[0] = Math.max(tallest[0], p.getY() - lastY[0]);
				}
				lastY[0] = p.getY();
				lastGround[0] = p.onGround();
				final double z = p.getZ();
				if (z - lastZ[0] < 0.02) {
					held[0]++;
				} else {
					if (held[0] >= 10) {
						held[1]++;
					}
					held[0] = 0;
				}
				lastZ[0] = z;
				if (z > TERRAIN_END) {
					finished[0] = tick;
				}
				// a step ahead (or held up): a player would jump here
				final int ahead = (int) Math.floor(z + 0.9);
				final int feet = (int) Math.floor(p.getY() - GROUND + 0.01);
				final boolean step = ahead >= 0 && ahead < TERRAIN.length && TERRAIN[ahead] > feet || p.horizontalCollision;
				if ((how == 1 || how == 2) && step && p.onGround() && tick >= nextTap[0]) {
					tap[0] = true;
				}
			});
			if (tap[0]) {
				context.getInput().holdKey(options -> options.keyJump);
				tapRelease[0] = t + 2;
				if (how == 2) {
					tapRelease[1] = t + 4; // the second tap
				}
				nextTap[0] = t + 8;
			}
			if (t == tapRelease[0]) {
				context.getInput().releaseKey(options -> options.keyJump);
				tapRelease[0] = -1;
			}
			if (t == tapRelease[1]) {
				context.getInput().holdKey(options -> options.keyJump);
				tapRelease[0] = t + 2;
				tapRelease[1] = -1;
			}
			if (film && t % 2 == 0) {
				snap(context, String.format("clip-terrain-%03d", t / 2));
			} else {
				context.waitTick();
			}
		}
		if (film) {
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		}
		if (held[0] >= 10) {
			held[1]++; // (stuck at the end too)
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keySprint);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(10);
		context.runOnClient(client -> System.out.printf(
			"[nanotech-test] terrain: %s: %s (ended at z=%.1f y=%.1f), %d changes of form:%s; held up %d times; poured up %d steps (tallest %.2f);"
				+ " biggest fall %.1f; hurt %d times, health %.1f of %.1f%n", style,
			finished[0] >= 0 ? String.format("made it in %.1f s", finished[0] / 20.0) : "didn't make it in 45 s",
			client.player.getZ(), client.player.getY() - GROUND, changes[0], forms.length() == 0 ? " none" : forms, held[1], pours[0], tallest[0],
			maxFall[0], fallHurt[0], client.player.getHealth(), health[0]));
	}

	/** A quick look at why flowing or slipping isn't happening: what the player's game thinks. NANOTECH_ONLY=flowdiag (not in the full run). */
	private static void flowDiag(final ClientGameTestContext context, final TestServerContext server) {
		final int x0 = -2900;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (x0 + 0.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(30);
		server.runCommand("fill " + (x0 - 3) + " " + GROUND + " -2 " + (x0 + 3) + " " + (GROUND + 6) + " 20 minecraft:air");
		server.runCommand("setblock " + x0 + " " + GROUND + " 6 minecraft:oak_leaves[persistent=true]");
		server.runCommand("setblock " + (x0 + 2) + " " + GROUND + " 4 minecraft:stone");
		context.waitTicks(10);
		context.runOnClient(client -> {
			final net.minecraft.client.player.LocalPlayer p = client.player;
			final com.jaymospowers.power.nanite.form.NanoState st = NanoAttachments.get(p);
			final net.minecraft.core.BlockPos leaf = new net.minecraft.core.BlockPos(x0, GROUND, 6);
			final net.minecraft.world.level.block.state.BlockState ls = client.level.getBlockState(leaf);
			System.out.println("[nanotech-test] flowdiag: features=" + Integer.toBinaryString(st.features()) + " absorbed=" + st.absorbed()
				+ " flow=" + st.feature(com.jaymospowers.power.nanite.form.NanoFeatures.FLOW) + " slip=" + st.feature(com.jaymospowers.power.nanite.form.NanoFeatures.SLIP)
				+ " hasPowers=" + com.jaymospowers.power.nanite.form.FormRules.clientHasPowers.getAsBoolean() + " step=" + p.maxUpStep()
				+ " canSlip=" + com.jaymospowers.power.nanite.form.SlipRules.canSlip(p) + " local=" + p.isLocalPlayer()
				+ " leaf=" + ls + " inThrough=" + ls.is(com.jaymospowers.power.nanite.form.SlipRules.THROUGH) + " inSoft=" + ls.is(com.jaymospowers.power.nanite.form.SlipRules.SOFT)
				+ " inLeaves=" + ls.is(net.minecraft.tags.BlockTags.LEAVES)
				+ " shapeForPlayer=" + ls.getCollisionShape(client.level, leaf, net.minecraft.world.phys.shapes.CollisionContext.of(p)));
		});
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 50; t++) {
			context.runOnClient(client -> {
				client.player.setYRot(0.0F);
				final net.minecraft.client.player.LocalPlayer p = client.player;
				if (p.getZ() > 5.0) {
					System.out.println(String.format("[nanotech-test] flowdiag walk: z=%.4f y=%.4f v=(%.3f,%.3f,%.3f) ground=%s hcol=%s vcol=%s form=%s pose=%s",
						p.getZ(), p.getY() - GROUND, p.getDeltaMovement().x, p.getDeltaMovement().y, p.getDeltaMovement().z, p.onGround(),
						p.horizontalCollision, p.verticalCollision, NanoAttachments.get(p).form(), p.getPose()));
				}
			});
			server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(sp -> {
				if (sp.getZ() > 5.0) {
					System.out.println(String.format("[nanotech-test] flowdiag server: z=%.4f y=%.4f form=%s", sp.getZ(), sp.getY() - GROUND,
						NanoAttachments.get(sp).form()));
				}
			}));
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyUp);
		server.runCommand("tp @a " + (x0 + 2.5) + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 30; t++) {
			context.runOnClient(client -> {
				client.player.setYRot(0.0F);
				if (client.player.tickCount % 3 == 0) {
					System.out.println(String.format("[nanotech-test] flowdiag step: z=%.2f y=%.2f ground=%s hcol=%s step=%.2f", client.player.getZ(),
						client.player.getY() - GROUND, client.player.onGround(), client.player.horizontalCollision, client.player.maxUpStep()));
				}
			});
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyUp);
	}

	private static final int REEL_X = -2300;

	/**
	 * Takes for the trailer, in daylight with the HUD hidden: the kinetic blast, the decoy, and giant and tiny. (The kinetic
	 * and decoy parts film at dusk with the HUD on, since they check its hints.) Not in the full run: NANOTECH_ONLY=reel.
	 */
	private static void reel(final ClientGameTestContext context, final TestServerContext server) {
		final double x = REEL_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (REEL_X - 30) + " " + GROUND + " -30 " + (REEL_X + 30) + " " + (GROUND + 12) + " 30 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set 3000");
		server.runCommand("weather clear");
		server.runCommand("effect give @a minecraft:resistance 600 4 true");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			client.gui.hud.getChat().clearMessages(false);
			client.gui.toastManager().clear();
			// a giant's (and a tiny you's) walking speed would otherwise widen (narrow) the view, like sprinting does
			client.options.fovEffectScale().set(0.0);
		});

		// 1. the kinetic blast, fully charged: three zombies and a cow in front (two takes: wide, and over the shoulder)
		for (int take = 0; take < 2; take++) {
			server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
			server.runOnServer(s -> NanoAttachments.setCharge(s.getPlayerList().getPlayers().getFirst(), com.jaymospowers.power.nanite.form.KineticRules.MAX));
			final double[][] front = {{0.3, 2.5}, {-1.4, 4.5}, {1.0, 6.5}};
			for (double[] at : front) {
				server.runCommand("summon minecraft:zombie " + (x + at[0]) + " " + GROUND + " " + (0.5 + at[1])
					+ " {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"nanoreel\"]," + HELMET + "}");
			}
			server.runCommand("summon minecraft:cow " + (x + 1.6) + " " + GROUND + " 4.0 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoreel\"]}");
			if (take == 0) {
				FixedCamera.set(x + 5.0, GROUND + 2.6, -3.5, 32.0F, 12.0F);
			} else {
				lookFrom(x + 1.8, GROUND + 2.3, -2.6, x - 0.4, GROUND + 0.9, 4.0);
			}
			context.waitTicks(20);
			server.runCommand("execute as @e[tag=nanoreel] run data merge entity @s {NoAI:0b}");
			context.getInput().holdKey(options -> options.keyShift);
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyAttack);
			for (int frame = 0; frame < 24; frame++) {
				if (frame == 3) {
					context.getInput().releaseKey(options -> options.keyShift);
				}
				snap(context, String.format(take == 0 ? "clip-reel-kinetic-%02d" : "clip-reel-kinetic2-%02d", frame));
				context.waitTick();
			}
			context.waitTicks(20);
			vanish(server, "@e[tag=nanoreel]");
			server.runCommand("kill @e[type=!player]");
			context.waitTicks(10);
		}

		// 2. the decoy: out it goes, and the zombies go after it instead of you
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		final double[][] side = {{-8.0, 3.5}, {-9.0, -1.5}, {-7.0, 7.5}};
		for (double[] at : side) {
			server.runCommand("summon minecraft:zombie " + (x + at[0]) + " " + GROUND + " " + (0.5 + at[1])
				+ " {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoreel\"]," + HELMET + "}");
		}
		lookFrom(x + 3.6, GROUND + 1.8, -1.6, x - 0.6, GROUND + 0.9, 2.6);
		context.waitTicks(10);
		server.runCommand("execute as @e[tag=nanoreel] run data merge entity @s {NoAI:0b}");
		context.waitTicks(20);
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-reel-decoy-%02d", frame));
			context.waitTick();
		}
		// the chase, from farther back and to one side
		for (int frame = 0; frame < 16; frame++) {
			final double[] at = reelDecoyAt(server);
			if (at != null) {
				lookFrom(at[0] + 4.5, at[1] + 2.6, at[2] + 5.0, at[0] - 1.0, at[1] + 0.8, at[2] - 1.0);
			}
			snap(context, String.format("clip-reel-decoy-run-%02d", frame));
			context.waitTicks(2);
		}
		// and wide, from up high
		lookFrom(x + 9.0, GROUND + 6.0, -7.0, x - 2.0, GROUND, 8.0);
		for (int frame = 0; frame < 12; frame++) {
			snap(context, String.format("clip-reel-decoy-wide-%02d", frame));
			context.waitTicks(3);
		}
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(40);
		vanish(server, "@e[tag=nanoreel]");
		server.runCommand("kill @e[type=!player]");

		// 3. a giant, next to a villager and a cow for size; then back, and tiny (crouch and press)
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 200 0");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		server.runCommand("summon minecraft:villager " + (x - 1.9) + " " + GROUND + " 1.2 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[170f,0f],Tags:[\"nanoreel\"]}");
		server.runCommand("summon minecraft:cow " + (x + 2.4) + " " + GROUND + " 1.8 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[150f,0f],Tags:[\"nanoreel\"]}");
		// (two takes: wide, and close and low)
		for (int take = 0; take < 2; take++) {
			if (take == 0) {
				lookFrom(x + 1.6, GROUND + 1.1, -6.4, x, GROUND + 2.1, 0.5);
			} else {
				lookFrom(x + 1.2, GROUND + 0.5, -4.2, x - 0.2, GROUND + 2.3, 0.8);
			}
			context.waitTicks(20);
			for (int frame = 0; frame < 36; frame++) {
				if (frame == 4) {
					context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
				}
				snap(context, String.format(take == 0 ? "clip-reel-giant-%02d" : "clip-reel-giant2-%02d", frame));
				context.waitTick();
			}
			context.waitTicks(10);
			logSize(server, "reel: a giant");
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
			context.waitTicks(30);
		}
		lookFrom(x + 0.9, GROUND + 0.55, -2.6, x - 0.3, GROUND + 0.6, 0.8);
		context.waitTicks(5);
		for (int frame = 0; frame < 30; frame++) {
			if (frame == 4) {
				context.getInput().holdKey(options -> options.keyShift);
			}
			if (frame == 6) {
				context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
			}
			if (frame == 8) {
				context.getInput().releaseKey(options -> options.keyShift);
			}
			snap(context, String.format("clip-reel-tiny-%02d", frame));
			context.waitTick();
		}
		context.waitTicks(10);
		logSize(server, "reel: tiny");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(30);
		context.runOnClient(client -> client.options.fovEffectScale().set(1.0));
		FixedCamera.active = false;
		vanish(server, "@e[tag=nanoreel]");
		server.runCommand("kill @e[type=!player]");
	}

	/** Where the reel's decoy is right now (x, y, z), or null if none is out. */
	private static double[] reelDecoyAt(final TestServerContext server) {
		final double[][] at = new double[1][];
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
			new net.minecraft.world.phys.AABB(REEL_X - 120, GROUND - 10, -120, REEL_X + 120, GROUND + 30, 120),
			m -> m.entityTags().contains(com.jaymospowers.power.nanite.form.DecoyRules.TAG)).forEach(m -> at[0] = new double[] {m.getX(), m.getY(), m.getZ()}));
		return at[0];
	}

	private static final int GX = -2000;

	/** Points the fixed camera from (cx, cy, cz) at (tx, ty, tz). */
	private static void aim(final double cx, final double cy, final double cz, final double tx, final double ty, final double tz) {
		final double dx = tx - cx;
		final double dy = ty - cy;
		final double dz = tz - cz;
		final float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		final float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		FixedCamera.set(cx, cy, cz, yaw, pitch);
	}

	/** Lets the picture settle (shader packs blend a few frames together) and takes it. */
	private static void still(final ClientGameTestContext context, final String name) {
		context.waitTicks(30);
		snap(context, "gallery-" + name);
	}

	/** Where the player is right now (the world's side). */
	private static Vec3 playerAt(final TestServerContext server) {
		return server.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().position());
	}

	/** Puts the camera at an offset from the player and points it at them (call every tick to follow). */
	private static void follow(final TestServerContext server, final double ox, final double oy, final double oz, final double lookUp) {
		final Vec3 at = playerAt(server);
		aim(at.x + ox, at.y + oy, at.z + oz, at.x, at.y + lookUp, at.z);
	}

	/** The same, a couple of ticks ahead of where a fast-moving player is now (the picture is drawn a moment later). */
	private static void followAhead(final TestServerContext server, final double ox, final double oy, final double oz, final double lookUp) {
		final Vec3 at = server.computeOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			return p.position().add(p.getDeltaMovement().scale(2.0));
		});
		aim(at.x + ox, at.y + oy, at.z + oz, at.x, at.y + lookUp, at.z);
	}

	/**
	 * Pictures for the mod's page: a little landscape (a rocky hill with a cliff face, cherry, oak and birch trees, a pond,
	 * a gap, flowers, cows), and the body in its main shapes, at 1920 x 1080, the camera close in. Meant to run with a
	 * shader pack on (see shaders), but works without.
	 */
	/** The gallery's scenery: grass, a rocky hill with a cliff, a pond, a stream in a gap, cherry and oak trees, flowers. */
	private static void galleryScene(final ClientGameTestContext context, final TestServerContext server) {
		final double x = GX + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("nanoworld costs off");
		server.runCommand("gamemode creative @a");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("kill @e[type=!player]");
		// the ground
		server.runCommand("fill " + (GX - 48) + " " + (GROUND - 4) + " -48 " + (GX + 48) + " " + (GROUND - 1) + " 72 minecraft:grass_block");
		server.runCommand("fill " + (GX - 48) + " " + GROUND + " -48 " + (GX + 48) + " " + (GROUND + 30) + " 72 minecraft:air");
		// a rocky hill off to the right, rising toward the back, with a steep cliff face on its near-left side
		for (int hx = 14; hx <= 44; hx++) {
			for (int hz = 18; hz <= 60; hz++) {
				final double rise = Math.min(1.0, (hz - 18) / 10.0) * Math.min(1.0, (hx - 14) / 3.0 + 0.6);
				int h = (int) Math.round((9.0 + 3.0 * Math.sin(hx * 0.37) + 2.0 * Math.cos(hz * 0.29 + hx * 0.11)) * Math.max(rise, hx <= 15 ? 1.0 : rise));
				if (hx <= 16 && hz >= 21 && hz <= 33) {
					h = Math.max(h, 11 + (hz % 3 == 0 ? 1 : 0)); // the cliff face: tall enough to climb
				}
				if (h <= 0) {
					continue;
				}
				final String rock = (hx * 7 + hz * 3) % 5 == 0 ? "andesite" : (hx + hz * 5) % 7 == 0 ? "cobblestone" : "stone";
				server.runCommand("fill " + (GX + hx) + " " + GROUND + " " + hz + " " + (GX + hx) + " " + (GROUND + h - 2) + " " + hz + " minecraft:" + rock);
				server.runCommand("setblock " + (GX + hx) + " " + (GROUND + h - 1) + " " + hz + " minecraft:dirt");
				server.runCommand("setblock " + (GX + hx) + " " + (GROUND + h) + " " + hz + " minecraft:grass_block");
			}
		}
		// a pond, and a gap for the bridge
		server.runCommand("fill " + (GX - 22) + " " + (GROUND - 3) + " 14 " + (GX - 12) + " " + (GROUND - 1) + " 22 minecraft:water");
		// (a stream at the bottom of the gap)
		server.runCommand("fill " + (GX - 6) + " " + (GROUND - 3) + " 8 " + (GX + 6) + " " + (GROUND - 3) + " 13 minecraft:water");
		server.runCommand("fill " + (GX - 6) + " " + (GROUND - 2) + " 8 " + (GX + 6) + " " + (GROUND - 1) + " 13 minecraft:air");
		// trees: cherry, oak, birch
		final String[] trees = {"cherry", "fancy_oak", "birch", "cherry", "oak", "fancy_oak", "cherry", "birch", "oak", "cherry", "fancy_oak"};
		final int[][] spots = {{-9, 20}, {-16, 30}, {-4, 34}, {6, 28}, {-26, 8}, {-28, 26}, {9, 40}, {-12, 44}, {-30, 40}, {22, 4}, {-20, -6}};
		for (int i = 0; i < trees.length; i++) {
			server.runCommand("place feature minecraft:" + trees[i] + " " + (GX + spots[i][0]) + " " + GROUND + " " + spots[i][1]);
		}
		server.runCommand("place feature minecraft:cherry " + (GX + 26) + " " + (GROUND + 12) + " 44");
		final java.util.Random random = new java.util.Random(7);
		final String[] flowers = {"poppy", "dandelion", "cornflower", "oxeye_daisy", "azure_bluet", "short_grass", "short_grass", "short_grass", "pink_petals"};
		for (int i = 0; i < 260; i++) {
			final int fx = GX - 40 + random.nextInt(54);
			final int fz = -30 + random.nextInt(80);
			if (Math.abs(fx - GX) < 4 && fz > -8 && fz < 15 || fx > GX - 23 && fx < GX - 11 && fz > 13 && fz < 23) {
				continue; // keep the middle and the pond clear
			}
			server.runCommand("setblock " + fx + " " + GROUND + " " + fz + " minecraft:" + flowers[random.nextInt(flowers.length)] + " keep");
		}
		server.runCommand("time set 2500");
		server.runCommand("weather clear");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			client.options.fov().set(70);
		});
		context.waitTicks(80);

	}

	/**
	 * Pictures of what's new in 1.1.0 for the listing (NANOTECH_ONLY=gallery11, best with shaders: NANOTECH_SHADER), in
	 * the gallery's scenery: lifting nanite blocks, a ball of nanite water over the pond, standing on the pond, and
	 * streaming through iron bars.
	 */
	private static void gallery11(final ClientGameTestContext context, final TestServerContext server) {
		if (!System.getenv().getOrDefault("NANOTECH_SHADER", "").isEmpty()) {
			shaderOn(context);
		}
		context.getInput().resizeWindow(1920, 1080);
		galleryScene(context, server);
		final int g = GROUND;
		// a little ruin by the path, and nanites in it and in the pond
		server.runCommand("fill " + (GX - 8) + " " + g + " 10 " + (GX - 6) + " " + (g + 1) + " 10 minecraft:mossy_stone_bricks");
		server.runCommand("setblock " + (GX - 7) + " " + (g + 1) + " 10 minecraft:cracked_stone_bricks");
		server.runCommand("setblock " + (GX - 6) + " " + g + " 10 minecraft:mossy_cobblestone");
		context.waitTicks(5);
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			for (int bx = -8; bx <= -6; bx++) {
				for (int by = 0; by <= 1; by++) {
					com.jaymospowers.power.nanite.seed.SeedServer.seedBlock(p, new net.minecraft.core.BlockPos(GX + bx, g + by, 10), net.minecraft.core.Direction.UP,
						new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
				}
			}
			com.jaymospowers.power.nanite.seed.SeedServer.seedWater(p, new net.minecraft.core.BlockPos(GX - 17, g - 1, 18),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
		});
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");
		context.waitTicks(20);

		// 16. lifting the ruin: it floats where you look
		server.runCommand("tp @a " + (GX - 6.5) + " " + g + " 6.5 0 10");
		context.waitTicks(10);
		lookTowards(context, GX - 6.5, g + 1.0, 10.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		// held up in front, seen from the side
		lookTowards(context, GX - 6.5, g + 2.7, 10.5);
		context.waitTicks(12);
		aim(GX - 1.2, g + 2.3, 8.9, GX - 6.6, g + 2.0, 8.4);
		still(context, "16-seed-blocks");
		FixedCamera.active = false;
		// (back where it came from)
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(4);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(4);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(40);

		// 17. a ball of nanite water over the pond
		server.runCommand("tp @a " + (GX - 10.5) + " " + g + " 18.5 90 30");
		context.waitTicks(10);
		lookTowards(context, GX - 13.5, g - 0.1, 18.5);
		for (int k = 0; k < 6; k++) {
			context.getInput().scroll(1.0);
			context.waitTick();
		}
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		lookTowards(context, GX - 15.5, g + 2.6, 17.5);
		context.waitTicks(14);
		aim(GX - 9.0, g + 2.2, 13.0, GX - 14.0, g + 1.8, 18.0);
		still(context, "17-seed-water");
		FixedCamera.active = false;
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(4);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(4);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(50);

		// 18. standing on the pond
		server.runCommand("tp @a " + (GX - 16.5) + " " + (g - 0.05) + " 17.5 200 0");
		context.waitTicks(30);
		aim(GX - 13.0, g + 1.0, 21.0, GX - 16.5, g + 0.6, 17.5);
		still(context, "18-seed-walk-on-water");
		context.runOnClient(client -> System.out.printf("[nanotech-test] gallery11: standing on the pond: y=%.2f in water %s%n",
			client.player.getY() - GROUND, client.player.isInWater()));
		FixedCamera.active = false;

		// 19. streaming through iron bars
		server.runCommand("fill " + (GX - 3) + " " + g + " -4 " + (GX + 3) + " " + (g + 2) + " -4 minecraft:iron_bars");
		server.runCommand("tp @a " + (GX + 0.5) + " " + g + " -8.5 0 0");
		context.waitTicks(20);
		aim(GX + 3.2, g + 1.6, -2.2, GX + 0.5, g + 1.0, -4.0);
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 80; t++) {
			final double[] z = {0.0};
			context.runOnClient(client -> {
				client.player.setYRot(0.0F);
				z[0] = client.player.getZ();
			});
			if (z[0] > -3.6) {
				break;
			}
			context.waitTick();
		}
		snap(context, "gallery-19-slip-bars");
		context.getInput().releaseKey(options -> options.keyUp);
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	/**
	 * Pictures of what's new in 1.2.0 for the listing (NANOTECH_ONLY=gallery12, best with shaders: NANOTECH_SHADER), in
	 * the gallery's scenery, each a short burst to pick the best from: the legs pouring up a step, the body pinched
	 * through iron bars, a lifted ruin as a swarm of its own grains, water held up as drops, the scan's ring of nanites,
	 * the glider shedding wisps, the other hand grabbing what you dig, a book soaked into the suit, and the Nanite Magnet
	 * at work. (With shaders on, it's also the check that the new nanite bits draw right.)
	 */
	private static void gallery12(final ClientGameTestContext context, final TestServerContext server) {
		if (!System.getenv().getOrDefault("NANOTECH_SHADER", "").isEmpty()) {
			shaderOn(context);
		}
		context.getInput().resizeWindow(1920, 1080);
		galleryScene(context, server);
		final int g = GROUND;
		server.runCommand("gamemode survival @a");
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");
		// (NANOTECH_GALLERY picks some of the pictures, by number: "20 25", say)
		final java.util.Set<String> pick = new java.util.HashSet<>(java.util.Arrays.asList(
			System.getenv().getOrDefault("NANOTECH_GALLERY", "").trim().split("[\\s,]+")));
		pick.remove("");
		final java.util.function.Predicate<String> wanted = number -> pick.isEmpty() || pick.contains(number);

		// 20. up a grassy rise, one block at a time: the legs pour up each step, the front foot first
		for (int k = 0; k < 4; k++) {
			server.runCommand("fill " + (GX + 3 + k * 2) + " " + g + " -12 " + (GX + 14) + " " + (g + k) + " -8 minecraft:dirt");
			server.runCommand("fill " + (GX + 3 + k * 2) + " " + (g + k) + " -12 " + (GX + 14) + " " + (g + k) + " -8 minecraft:grass_block");
		}
		if (wanted.test("20")) {
		// (walking along the near edge, the camera keeping alongside a little above, so the feet show on each step)
		server.runCommand("tp @a " + (GX - 1.5) + " " + g + " -11.3 -90 0");
		context.waitTicks(30);
		aim(GX - 0.7, g + 2.2, -15.3, GX - 1.5, g + 0.5, -11.3);
		context.waitTicks(20);
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 34; t++) {
			context.runOnClient(client -> {
				final LocalPlayer p = client.player;
				p.setYRot(-90.0F);
				aim(p.getX() + 0.8, p.getY() + 2.2, p.getZ() - 4.0, p.getX(), p.getY() + 0.5, p.getZ());
			});
			snap(context, String.format("gallery-20-flow-%02d", t));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		FixedCamera.active = false;
		context.waitTicks(10);
		}

		// 21. halfway through iron bars: the body pinched through the gaps
		server.runCommand("fill " + (GX - 3) + " " + g + " -4 " + (GX + 3) + " " + (g + 2) + " -4 minecraft:iron_bars");
		if (wanted.test("21")) {
		server.runCommand("tp @a " + (GX + 0.5) + " " + g + " -8.5 0 0");
		context.waitTicks(20);
		aim(GX + 3.4, g + 1.5, -2.0, GX + 0.5, g + 1.0, -4.0);
		context.waitTicks(20);
		context.getInput().holdKey(options -> options.keyUp);
		for (int t = 0; t < 40; t++) {
			context.runOnClient(client -> client.player.setYRot(0.0F));
			snap(context, String.format("gallery-21-bars-%02d", t));
		}
		context.getInput().releaseKey(options -> options.keyUp);
		FixedCamera.active = false;
		context.waitTicks(10);
		}

		// 22. a mossy ruin lifted as a swarm of its own grains; 23. pond water held up as drops
		server.runCommand("fill " + (GX - 8) + " " + g + " 10 " + (GX - 6) + " " + (g + 1) + " 10 minecraft:mossy_stone_bricks");
		server.runCommand("setblock " + (GX - 7) + " " + (g + 1) + " 10 minecraft:cracked_stone_bricks");
		server.runCommand("setblock " + (GX - 6) + " " + g + " 10 minecraft:mossy_cobblestone");
		context.waitTicks(5);
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			for (int bx = -8; bx <= -6; bx++) {
				for (int by = 0; by <= 1; by++) {
					com.jaymospowers.power.nanite.seed.SeedServer.seedBlock(p, new net.minecraft.core.BlockPos(GX + bx, g + by, 10), net.minecraft.core.Direction.UP,
						new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
				}
			}
			com.jaymospowers.power.nanite.seed.SeedServer.seedWater(p, new net.minecraft.core.BlockPos(GX - 17, g - 1, 18),
				new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
		});
		context.waitTicks(20);
		if (wanted.test("22") || wanted.test("23")) {
		server.runCommand("tp @a " + (GX - 6.5) + " " + g + " 6.5 0 10");
		context.waitTicks(10);
		lookTowards(context, GX - 6.5, g + 1.0, 10.5);
		aim(GX - 1.4, g + 1.9, 7.6, GX - 6.8, g + 1.2, 10.2);
		context.waitTicks(20);
		context.getInput().pressKey(options -> options.keyUse);
		for (int t = 0; t < 16; t++) {
			snap(context, String.format("gallery-22-lift-%02d", t));
		}
		lookTowards(context, GX - 6.5, g + 2.7, 10.5);
		context.waitTicks(12);
		aim(GX - 1.2, g + 2.3, 8.9, GX - 6.6, g + 2.0, 8.4);
		for (int t = 0; t < 6; t++) {
			snap(context, String.format("gallery-22-held-%02d", t));
		}
		FixedCamera.active = false;
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(4);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(4);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(40);
		server.runCommand("tp @a " + (GX - 10.5) + " " + g + " 18.5 90 30");
		context.waitTicks(10);
		lookTowards(context, GX - 13.5, g - 0.1, 18.5);
		for (int k = 0; k < 6; k++) {
			context.getInput().scroll(1.0);
			context.waitTick();
		}
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
		lookTowards(context, GX - 15.5, g + 2.6, 17.5);
		context.waitTicks(14);
		aim(GX - 9.0, g + 2.2, 13.0, GX - 14.0, g + 1.8, 18.0);
		for (int t = 0; t < 6; t++) {
			snap(context, String.format("gallery-23-water-%02d", t));
		}
		FixedCamera.active = false;
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(4);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(4);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(50);
		}

		// 24. the scan: a ring of nanites racing out over the meadow
		if (wanted.test("24")) {
		server.runCommand("tp @a " + (GX + 0.5) + " " + g + " -16.5 0 0");
		context.waitTicks(20);
		aim(GX + 0.5, g + 7.0, -25.0, GX + 0.5, g + 0.5, -16.5);
		context.waitTicks(40);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SCAN_KEY);
		for (int t = 0; t < 12; t++) {
			snap(context, String.format("gallery-24-scan-%02d", t));
		}
		FixedCamera.active = false;
		context.waitTicks(60);
		}

		// 25. gliding off the hill's cliff over the meadow, wisps peeling off the wingtips
		if (wanted.test("25")) {
		server.runCommand("tp @a " + (GX + 13.5) + " " + (g + 15) + " 27.5 90 10");
		context.waitTicks(3);
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(8);
		for (int t = 0; t < 24; t++) {
			context.runOnClient(client -> {
				final LocalPlayer p = client.player;
				p.setYRot(90.0F);
				aim(p.getX() + 3.4, p.getY() + 1.3, p.getZ() - 2.6, p.getX(), p.getY() + 0.3, p.getZ());
			});
			snap(context, String.format("gallery-25-glide-%02d", t));
		}
		FixedCamera.active = false;
		context.waitTicks(60);
		}

		// (the bars from 21 out of the way, and the hands empty)
		server.runCommand("fill " + (GX - 3) + " " + g + " -4 " + (GX + 3) + " " + (g + 2) + " -4 minecraft:air");
		server.runCommand("gamemode survival @a");
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");

		// 26. a log dug with a bare hand: the other arm darts out as a chain of cubes and catches it as it drops
		//     (side on, from a little below, so the arm and the log show against the sky)
		if (wanted.test("26")) {
		server.runCommand("setblock " + GX + " " + g + " 2 minecraft:oak_log");
		server.runCommand("setblock " + GX + " " + (g + 1) + " 2 minecraft:oak_log");
		server.runCommand("tp @a " + (GX + 0.5) + " " + g + " 0.5 0 20");
		context.waitTicks(20);
		aim(GX + 4.4, g + 1.2, 0.0, GX + 0.4, g + 1.55, 1.3);
		context.waitTicks(20);
		final net.minecraft.core.BlockPos log = new net.minecraft.core.BlockPos(GX, g + 1, 2);
		FixedCamera.holdAttack = true;
		context.getInput().holdKey(options -> options.keyAttack);
		boolean dug = false;
		for (int t = 0; t < 30; t++) {
			if (!dug && context.computeOnClient(client -> client.level.getBlockState(log).isAir())) {
				dug = true;
				context.getInput().releaseKey(options -> options.keyAttack);
			}
			snap(context, String.format("gallery-26-grab-%02d", t));
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		FixedCamera.holdAttack = false;
		FixedCamera.active = false;
		server.runCommand("clear @a");
		context.waitTicks(10);
		}
		server.runCommand("fill " + GX + " " + g + " 2 " + GX + " " + (g + 1) + " 2 minecraft:air");
		server.runCommand("kill @e[type=item]");

		// 27. an enchanted book soaked into the suit: violet motes stream from the book into the chest, and the suit flashes
		if (wanted.test("27")) {
		server.runCommand("tp @a " + (GX - 1.5) + " " + g + " 1.5 -90 0");
		context.waitTicks(15);
		server.runOnServer(s -> com.jaymospowers.power.nanite.form.SuitEnchants.set(s.getPlayerList().getPlayers().getFirst(),
			net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY));
		if (!context.computeOnClient(client -> com.jaymospowers.power.nanite.form.NanoAttachments.get(client.player).suited())) {
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
			context.waitTicks(30);
		}
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
			EnchantParts.book(s, net.minecraft.world.item.enchantment.Enchantments.PROTECTION, 4)));
		aim(GX + 0.2, g + 1.25, 3.4, GX - 1.5, g + 1.1, 1.45);
		context.waitTicks(20);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		for (int t = 0; t < 18; t++) {
			snap(context, String.format("gallery-27-soak-%02d", t));
		}
		FixedCamera.active = false;
		// (the suit off again)
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(30);
		}

		// 29. stepping stones of Nanite Foam across a lava pool: standing on the first lump, throwing the next one
		//     (from the north, looking south past the pool to the trees and the hill, in the late afternoon)
		if (wanted.test("29")) {
		// (the steps from picture 20 would be in the way here)
		server.runCommand("fill " + (GX + 3) + " " + g + " -12 " + (GX + 14) + " " + (g + 4) + " -8 minecraft:air");
		server.runCommand("fill " + (GX - 13) + " " + g + " -11 " + (GX + 2) + " " + g + " -3 minecraft:air");
		server.runCommand("fill " + (GX - 12) + " " + (g - 2) + " -9 " + GX + " " + (g - 1) + " -5 minecraft:lava");
		server.runCommand("time set 11300");
		context.waitTicks(5);
		server.runOnServer(s -> com.jaymospowers.power.nanite.gadget.NaniteFoam.burst(s.overworld(), new Vec3(GX - 1.5, g - 0.5, -6.5), null));
		server.runCommand("item replace entity @p hotbar.8 with jaymosnanites:nanite_foam 4");
		server.runCommand("tp @a " + (GX - 1.5) + " " + (g + 1) + " -6.5 90 30");
		context.waitTicks(25);
		lookTowards(context, GX - 6.5, g - 0.3, -6.5);
		aim(GX - 3.2, g + 2.1, -11.8, GX - 3.6, g + 0.5, -6.4);
		context.waitTicks(30);
		context.getInput().pressKey(options -> options.keyUse);
		for (int t = 0; t < 16; t++) {
			snap(context, String.format("gallery-29-foam-%02d", t));
		}
		FixedCamera.active = false;
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");
		server.runCommand("tp @a " + (GX + 0.5) + " " + g + " 0.5 0 0");
		server.runCommand("fill " + (GX - 13) + " " + (g - 2) + " -11 " + (GX + 2) + " " + (g + 2) + " -3 minecraft:air");
		server.runCommand("fill " + (GX - 13) + " " + (g - 2) + " -11 " + (GX + 2) + " " + (g - 1) + " -3 minecraft:grass_block");
		server.runCommand("time set 2500");
		context.waitTicks(10);
		}

		// 30. the Nanite Digger eating along a rocky ridge: stone turning into nanites in a wave, dissolving into the air
		//     behind it, what it was made of lying in the grass (from the side, the morning sun on it)
		if (wanted.test("30")) {
		server.runCommand("fill " + (GX - 12) + " " + g + " -18 " + GX + " " + (g + 1) + " -16 minecraft:stone");
		server.runCommand("fill " + (GX - 12) + " " + (g + 2) + " -18 " + GX + " " + (g + 2) + " -16 minecraft:grass_block");
		server.runCommand("fill " + (GX - 9) + " " + g + " -18 " + (GX - 7) + " " + (g + 1) + " -16 minecraft:andesite");
		server.runCommand("setblock " + (GX - 4) + " " + (g + 1) + " -16 minecraft:coal_ore");
		server.runCommand("setblock " + (GX - 10) + " " + g + " -16 minecraft:copper_ore");
		server.runCommand("setblock " + (GX - 2) + " " + g + " -16 minecraft:iron_ore");
		server.runCommand("setblock " + (GX - 13) + " " + (g + 1) + " -17 jaymosnanites:nanite_digger[facing=east]");
		context.waitTicks(5);
		server.runOnServer(s -> {
			if (s.overworld().getBlockEntity(new net.minecraft.core.BlockPos(GX - 13, g + 1, -17)) instanceof com.jaymospowers.power.nanite.gadget.NaniteDiggerBlockEntity digger) {
				digger.fillForTest(4);
			}
		});
		server.runCommand("tp @a " + (GX - 15.5) + " " + g + " -16.5 -90 10");
		context.waitTicks(20);
		aim(GX - 7.0, g + 3.4, -9.4, GX - 7.0, g + 0.9, -17.0);
		context.waitTicks(20);
		server.runCommand("setblock " + (GX - 14) + " " + (g + 1) + " -17 minecraft:redstone_block");
		for (int t = 0; t < 22; t++) {
			snap(context, String.format("gallery-30-digger-%02d", t));
			context.waitTicks(2);
		}
		FixedCamera.active = false;
		context.waitTicks(30);
		server.runCommand("fill " + (GX - 15) + " " + g + " -19 " + (GX + 1) + " " + (g + 3) + " -15 minecraft:air");
		server.runCommand("kill @e[type=item]");
		server.runCommand("kill @e[type=experience_orb]");
		context.waitTicks(10);
		}

		// 31. a Tracker Dart's mark: a zombie behind a wall at dusk, its outline cyan through the stones (only you see it)
		if (wanted.test("31")) {
		server.runCommand("time set 12600");
		server.runCommand("fill " + (GX - 23) + " " + g + " -20 " + (GX - 17) + " " + (g + 2) + " -20 minecraft:mossy_cobblestone");
		server.runCommand("fill " + (GX - 23) + " " + (g + 2) + " -20 " + (GX - 17) + " " + (g + 2) + " -20 minecraft:cobblestone_wall");
		server.runCommand("summon minecraft:zombie " + (GX - 19.5) + " " + g + " -22.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"gallerymark\"],Rotation:[20f,0f]}");
		server.runCommand("tp @a " + (GX - 19.5) + " " + g + " -15.5 180 0");
		context.waitTicks(20);
		server.runOnServer(s -> s.overworld().getEntities((net.minecraft.world.entity.Entity) null,
			new net.minecraft.world.phys.AABB(GX - 30, g - 2, -30, GX - 10, g + 6, -10), e -> e.entityTags().contains("gallerymark"))
			.forEach(e -> com.jaymospowers.power.nanite.gadget.Trackers.tag(s.overworld(), (net.minecraft.world.entity.LivingEntity) e,
				s.getPlayerList().getPlayers().getFirst(), com.jaymospowers.power.nanite.gadget.Trackers.TIMED)));
		lookTowards(context, GX - 19.5, g + 1.2, -22.5);
		aim(GX - 17.2, g + 1.9, -14.2, GX - 20.0, g + 1.1, -21.0);
		context.waitTicks(30);
		for (int t = 0; t < 6; t++) {
			snap(context, String.format("gallery-31-tracker-%02d", t));
			context.waitTicks(3);
		}
		FixedCamera.active = false;
		server.runCommand("kill @e[type=minecraft:zombie]");
		server.runCommand("fill " + (GX - 23) + " " + g + " -20 " + (GX - 17) + " " + (g + 2) + " -20 minecraft:air");
		server.runCommand("time set 2500");
		context.waitTicks(10);
		}

		// 32. the Nanite Brush: a white wall with stripes already painted, a new patch going blue as you brush it
		if (wanted.test("32")) {
		server.runCommand("fill " + (GX - 9) + " " + g + " -24 " + (GX - 1) + " " + (g + 3) + " -24 minecraft:white_concrete");
		server.runCommand("fill " + (GX - 9) + " " + g + " -24 " + (GX - 9) + " " + (g + 3) + " -24 minecraft:orange_concrete");
		server.runCommand("fill " + (GX - 8) + " " + g + " -24 " + (GX - 8) + " " + (g + 3) + " -24 minecraft:yellow_concrete");
		server.runCommand("fill " + (GX - 7) + " " + g + " -24 " + (GX - 7) + " " + (g + 3) + " -24 minecraft:lime_concrete");
		server.runCommand("fill " + (GX - 6) + " " + g + " -24 " + (GX - 6) + " " + (g + 3) + " -24 minecraft:cyan_concrete");
		server.runCommand("tp @a " + (GX - 3.5) + " " + g + " -21.3 180 0");
		server.runCommand("item replace entity @p hotbar.8 with jaymosnanites:nanite_brush");
		server.runCommand("item replace entity @p weapon.offhand with minecraft:blue_dye 16");
		context.waitTicks(20);
		lookTowards(context, GX - 3.5, g + 1.6, -23.9);
		aim(GX - 0.8, g + 2.6, -15.4, GX - 5.0, g + 1.8, -24.0);
		context.waitTicks(20);
		context.getInput().holdKey(options -> options.keyUse);
		for (int t = 0; t < 14; t++) {
			snap(context, String.format("gallery-32-brush-%02d", t));
			context.waitTicks(1);
		}
		context.getInput().releaseKey(options -> options.keyUse);
		FixedCamera.active = false;
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");
		server.runCommand("item replace entity @p weapon.offhand with minecraft:air");
		server.runCommand("fill " + (GX - 9) + " " + g + " -24 " + (GX - 1) + " " + (g + 3) + " -24 minecraft:air");
		context.waitTicks(10);
		}

		// 28. the Nanite Magnet pulling the nanites back out of an old seeded pillar, a bit of what they were made of
		//     dropping out (side on, the morning sun on it)
		if (wanted.test("28")) {
		server.runCommand("setblock " + (GX + 1) + " " + g + " -3 minecraft:mossy_stone_bricks");
		server.runCommand("setblock " + (GX + 1) + " " + (g + 1) + " -3 minecraft:cracked_stone_bricks");
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			for (int by = 0; by <= 1; by++) {
				com.jaymospowers.power.nanite.seed.SeedServer.seedBlock(p, new net.minecraft.core.BlockPos(GX + 1, g + by, -3), net.minecraft.core.Direction.UP,
					new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
			}
		});
		server.runCommand("item replace entity @p hotbar.8 with jaymosnanites:nanite_magnet");
		server.runCommand("tp @a " + (GX + 1.5) + " " + g + " -0.7 180 0");
		context.waitTicks(15);
		lookTowards(context, GX + 1.5, g + 1.5, -2.0);
		aim(GX + 4.6, g + 1.3, -1.4, GX + 1.2, g + 1.45, -1.5);
		context.waitTicks(30);
		context.getInput().pressKey(options -> options.keyUse);
		for (int t = 0; t < 16; t++) {
			snap(context, String.format("gallery-28-magnet-%02d", t));
		}
		FixedCamera.active = false;
		server.runCommand("item replace entity @p hotbar.8 with minecraft:air");
		context.waitTicks(10);
		}
	}

	/** Turns the player to look at this point (from their eyes). */
	private static void lookTowards(final ClientGameTestContext context, final double x, final double y, final double z) {
		final float[] angles = new float[2];
		context.runOnClient(client -> {
			final Vec3 eye = client.player.getEyePosition();
			final double dx = x - eye.x;
			final double dy = y - eye.y;
			final double dz = z - eye.z;
			angles[0] = (float) Math.toDegrees(Math.atan2(-dx, dz));
			angles[1] = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		});
		context.getInput().lookAt(angles[0], angles[1]);
		context.waitTicks(2);
	}

	private static void gallery(final ClientGameTestContext context, final TestServerContext server) {
		if (!System.getenv().getOrDefault("NANOTECH_SHADER", "").isEmpty()) {
			shaderOn(context);
		}
		context.getInput().resizeWindow(1920, 1080);
		final double x = GX + 0.5;
		galleryScene(context, server);

		// 1. you, in cubes
		server.runCommand("tp @a " + x + " " + GROUND + " 2.5 155 0");
		aim(x + 1.5, GROUND + 1.45, -0.2, x, GROUND + 1.05, 2.5);
		context.waitTicks(40);
		still(context, "01-body");

		// 2. the glider, over the landscape (the camera flies alongside)
		server.runCommand("tp @a " + x + " " + (GROUND + 18) + " -34.5 0 20");
		context.waitTicks(3);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.GLIDE)));
		for (int t = 0; t < 16; t++) {
			followAhead(server, -1.8, 2.2, -2.8, 0.0);
			context.waitTick();
		}
		followAhead(server, -1.8, 2.2, -2.8, 0.0);
		snap(context, "gallery-02-glider");
		waitLanded(context, server, 400);
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 3. thrusters: hovering
		server.runCommand("tp @a " + x + " " + (GROUND + 4) + " 2.5 200 -5");
		context.waitTicks(3);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.THRUST)));
		context.waitTicks(10);
		follow(server, 1.8, 0.4, -2.6, 0.9);
		still(context, "03-thrusters");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.UNTHRUST)));
		FixedCamera.active = false;
		waitLanded(context, server, 100);

		// 4. the wall climber, up the cliff
		server.runCommand("tp @a " + (GX + 13.69) + " " + GROUND + " 26.5 -90 -10");
		context.waitTicks(10);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.CLIMB)));
		context.waitTicks(4);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(12);
		context.getInput().releaseKey(options -> options.keyUp);
		follow(server, -3.2, 0.4, -2.6, 0.9);
		still(context, "04-climber");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.UNCLIMB)));
		FixedCamera.active = false;
		waitLanded(context, server, 100);
		setFormEverywhere(server, NanoForm.HUMAN);

		// 5. the ball, in the flowers
		server.runCommand("tp @a " + (x - 6) + " " + GROUND + " 4.5 0 0");
		context.waitTicks(5);
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(5);
		follow(server, 1.6, 0.5, -1.9, 0.45);
		still(context, "05-ball");
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 6. the shield wall, a zombie on the other side
		server.runCommand("tp @a " + x + " " + GROUND + " -4.5 0 0");
		server.runCommand("summon minecraft:husk " + x + " " + GROUND + " -0.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"gallery\"]}");
		context.waitTicks(10);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.WALL)));
		aim(x + 3.8, GROUND + 1.9, -0.6, x, GROUND + 1.1, -2.6);
		still(context, "06-shield-wall");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.UNWALL)));
		server.runCommand("kill @e[tag=gallery]");
		FixedCamera.active = false;
		context.waitTicks(10);

		// 7. the bridge across the gap
		server.runCommand("tp @a " + x + " " + GROUND + " 7.3 0 20");
		context.waitTicks(10);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.BRIDGE)));
		aim(x - 4.2, GROUND + 1.1, 9.0, x, GROUND - 0.1, 10.2);
		context.waitTicks(16);
		snap(context, "gallery-07-bridge");
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(20);

		// 8. the scout swarm
		server.runCommand("tp @a " + x + " " + GROUND + " -2.5 0 0");
		context.waitTicks(5);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SWARM)));
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(12);
		context.getInput().releaseKey(options -> options.keyJump);
		follow(server, 1.9, 0.3, -2.4, 0.5);
		still(context, "08-swarm");
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(20);

		// 9. the suit
		server.runCommand("tp @a " + x + " " + GROUND + " 2.5 155 0");
		context.waitTicks(5);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		aim(x + 1.5, GROUND + 1.45, -0.2, x, GROUND + 1.05, 2.5);
		context.waitTicks(40);
		still(context, "09-suit");
		// ...and its display, from inside
		FixedCamera.active = false;
		server.runCommand("tp @a " + x + " " + GROUND + " 2.5 10 -6");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			setHud(client, true);
		});
		still(context, "10-suit-display");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			setHud(client, false);
		});
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		context.waitTicks(20);

		// 11. a mob copy, in with the cows
		for (int i = 0; i < 4; i++) {
			server.runCommand("summon minecraft:cow " + (x - 2.6 + i * 1.9) + " " + GROUND + " " + (3.4 + (i % 2) * 1.5)
				+ " {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[" + (150 + i * 25) + "f,0f],Tags:[\"gallery\"]}");
		}
		server.runCommand("tp @a " + (x + 0.3) + " " + GROUND + " 0.8 165 0");
		context.waitTicks(10);
		final int cow = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class,
			new net.minecraft.world.phys.AABB(GX - 6, GROUND - 1, 0, GX + 7, GROUND + 3, 7)).stream().findFirst().map(c -> c.getId()).orElse(-1));
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.CopyMob(cow)));
		aim(x + 1.2, GROUND + 2.0, -3.6, x, GROUND + 0.7, 2.6);
		context.waitTicks(20);
		still(context, "11-mob-copy");
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("kill @e[tag=gallery]");
		server.runCommand("kill @e[type=item]");
		server.runCommand("clear @a");
		FixedCamera.active = false;
		context.waitTicks(10);

		// 12. a giant among the trees
		server.runCommand("tp @a " + (x - 10) + " " + GROUND + " 3.5 220 0");
		context.waitTicks(5);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SIZE_GIANT)));
		aim(x - 7.2, GROUND + 0.8, -1.6, x - 10, GROUND + 3.0, 3.5);
		context.waitTicks(40);
		still(context, "12-giant");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SIZE)));
		FixedCamera.active = false;
		context.waitTicks(30);

		// 13. the power wheel
		server.runCommand("kill @e[type=item]");
		server.runCommand("clear @a");
		server.runCommand("tp @a " + x + " " + GROUND + " -2.5 0 5");
		context.runOnClient(client -> setHud(client, true));
		context.waitTicks(10);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(4);
		pointAt(context, "Thrusters");
		still(context, "13-power-wheel");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
		}
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);

		// 14. survival: thrusters on energy, the bar over the hunger
		server.runCommand("gamemode survival @a");
		server.runCommand("nanoworld costs on");
		server.runCommand("tp @a " + x + " " + (GROUND + 5) + " -8.5 0 8");
		context.waitTicks(3);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.THRUST)));
		context.runOnClient(client -> {
			NanoSettings.hints = false;
			client.gui.hud.getChat().clearMessages(false);
		});
		context.waitTicks(60);
		still(context, "14-energy");
		context.runOnClient(client -> NanoSettings.hints = true);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.UNTHRUST)));
		waitLanded(context, server, 100);
		server.runCommand("nanoworld costs off");
		context.runOnClient(client -> setHud(client, false));

		// 15. night: the glow between the cubes
		server.runCommand("time set 14500");
		server.runCommand("tp @a " + x + " " + GROUND + " 2.5 155 0");
		aim(x + 1.5, GROUND + 1.45, -0.2, x, GROUND + 1.05, 2.5);
		context.waitTicks(60);
		still(context, "15-night");
		server.runCommand("time set 2500");
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.getInput().resizeWindow(1280, 720);
		context.waitTicks(10);
	}

	/**
	 * More of fair play: what the swarm, the shield wall, a mob copy, the decoy, the bridge and the grapple cost, how the
	 * swarm, the wall and a mob copy end when the energy runs out, a ball's bounce and a superhero landing paid like the
	 * cushion, and the suit's air lasting twice as long.
	 */
	private static void costs(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = ENERGY_X - 50;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -20 " + (bx + 20) + " " + (GROUND - 1) + " 40 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -20 " + (bx + 20) + " " + (GROUND + 40) + " 40 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("nanoworld costs on");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(10);
		final java.util.function.Consumer<String> line = text -> System.out.println("[nanotech-test] costs: " + text);

		// the swarm: 1 to start, 0.5 a second; out of energy on the ground it pulls together
		setEnergy(server, 100.0F);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SWARM)));
		context.waitTicks(21);
		line.accept(String.format("swarm for a second: form %s, energy %.1f (100 - 1 - 0.5)", formNow(server), energyNow(server)));
		setEnergy(server, 0.05F);
		context.waitTicks(10);
		line.accept(String.format("the swarm ran out on the ground: form %s, message \"%s\"", formNow(server), overlayNow(context)));
		// ...and up in the air it turns into the glider
		server.runCommand("tp @a " + x + " " + (GROUND + 20) + " 0.5 0 0");
		setEnergy(server, 100.0F);
		context.waitTicks(2);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SWARM)));
		context.waitTicks(5);
		setEnergy(server, 0.05F);
		context.waitTicks(6);
		line.accept(String.format("the swarm ran out up high: form %s", formNow(server)));
		waitLanded(context, server, 300);
		context.waitTicks(10);
		line.accept("landed from that: health " + healthNow(server));

		// the shield wall: 1 to raise, then 1 every 4 seconds; out of energy it drops
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		setEnergy(server, 100.0F);
		context.waitTicks(5);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY);
		context.waitTicks(21);
		line.accept(String.format("holding the wall a second: form %s, energy %.1f (100 - 1 - 0.25)", formNow(server), energyNow(server)));
		setEnergy(server, 0.03F);
		context.waitTicks(10);
		line.accept(String.format("the wall ran out: form %s, nanite blocks left %d", formNow(server), server.computeOnServer(s -> {
			int count = 0;
			for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(bx - 3, GROUND, -1, bx + 3, GROUND + 3, 4)) {
				if (s.overworld().getBlockState(pos).is(com.jaymospowers.power.nanite.block.NanoBlocks.NANITE)) {
					count++;
				}
			}
			return count;
		})));
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WALL_KEY);
		context.waitTicks(10);

		// a mob copy: 2, then 1 every 20 seconds; out of energy you change back
		server.runCommand("summon minecraft:cow " + x + " " + GROUND + " 3.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"energycow\"]}");
		context.waitTicks(10);
		setEnergy(server, 100.0F);
		final int cow = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class,
			new net.minecraft.world.phys.AABB(bx - 3, GROUND - 1, 0, bx + 4, GROUND + 3, 6)).stream().findFirst().map(c -> c.getId()).orElse(-1));
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.CopyMob(cow)));
		context.waitTicks(40);
		line.accept(String.format("copied a cow, 2 seconds: form %s, energy %.1f (100 - 2 - 0.1)", formNow(server), energyNow(server)));
		setEnergy(server, 0.02F);
		context.waitTicks(10);
		line.accept(String.format("the copy ran out: form %s", formNow(server)));
		server.runCommand("kill @e[tag=energycow]");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(5);

		// the decoy: 25 (calling it back is free)
		setEnergy(server, 100.0F);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.DECOY)));
		context.waitTicks(5);
		line.accept(String.format("sent a decoy: out %s, energy %.1f (92)", context.computeOnClient(client ->
			com.jaymospowers.power.nanite.form.DecoyRules.out(client.player)), energyNow(server)));
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.DECOY)));
		context.waitTicks(30);
		line.accept(String.format("called it back: energy %.1f (no more spent)", energyNow(server)));
		setEnergy(server, 20.0F);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.DECOY)));
		context.waitTicks(5);
		line.accept(String.format("a decoy with 20: out %s, message \"%s\"", context.computeOnClient(client ->
			com.jaymospowers.power.nanite.form.DecoyRules.out(client.player)), overlayNow(context)));
		context.waitTicks(10);

		// the bridge: 2 a block (a 6-block gap: 12)
		server.runCommand("fill " + (bx - 2) + " " + (GROUND - 3) + " 2 " + (bx + 2) + " " + (GROUND - 1) + " 7 minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 1.3 0 20");
		setEnergy(server, 100.0F);
		context.waitTicks(10);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.BRIDGE)));
		context.waitTicks(5);
		line.accept(String.format("bridged a 6-block gap: form %s, energy %.1f (98.5)", formNow(server), energyNow(server)));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
		server.runCommand("fill " + (bx - 2) + " " + (GROUND - 3) + " 2 " + (bx + 2) + " " + (GROUND - 1) + " 7 minecraft:grass_block");

		// the grapple: 6 a shot
		server.runCommand("fill " + (bx - 1) + " " + GROUND + " 14 " + (bx + 1) + " " + (GROUND + 8) + " 14 minecraft:stone");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 -8");
		setEnergy(server, 100.0F);
		context.waitTicks(10);
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Grapple(new Vec3(x, GROUND + 6.0, 14.0))));
		context.waitTicks(3);
		line.accept(String.format("grapple shot: form %s, energy %.1f (99)", formNow(server), energyNow(server)));
		waitOutOf(context, server, NanoForm.GRAPPLE, 120, null);
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (bx - 1) + " " + GROUND + " 14 " + (bx + 1) + " " + (GROUND + 8) + " 14 minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		waitLanded(context, server, 200);
		context.waitTicks(10);

		// a ball's bounce: paid for like the cushion
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		setEnergy(server, 100.0F);
		context.waitTicks(5);
		server.runCommand("tp @a " + x + " " + (GROUND + 12) + " 0.5 0 0");
		setFormEverywhere(server, NanoForm.BALL);
		waitLanded(context, server, 100);
		context.waitTicks(5);
		line.accept(String.format("a ball dropped 12 blocks: health %s, energy %.1f (9 soaked: 4.5)", healthNow(server), energyNow(server)));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(30);

		// a superhero landing: the shockwave is free, the fall is paid for
		setEnergy(server, 100.0F);
		server.runCommand("tp @a " + x + " " + (GROUND + 12) + " 0.5 0 0");
		context.getInput().holdKey(options -> options.keyShift);
		waitLanded(context, server, 100);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		line.accept(String.format("superhero landing from 12 blocks: health %s, energy %.1f (9 soaked: 4.5)", healthNow(server), energyNow(server)));
		context.waitTicks(20);

		// the suit's air: twice as long (15 seconds of air becomes 30)
		server.runCommand("fill " + (bx - 2) + " " + (GROUND - 3) + " 18 " + (bx + 2) + " " + (GROUND + 3) + " 22 minecraft:water");
		server.runCommand("tp @a " + x + " " + (GROUND - 2) + " 20.5 0 0");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		context.waitTicks(5);
		server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().setAirSupply(300));
		context.waitTicks(100);
		line.accept("suited, 5 seconds under water: air " + server.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().getAirSupply())
			+ " of 300 (250 with the suit, 200 without)");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		server.runCommand("fill " + (bx - 2) + " " + (GROUND - 3) + " 18 " + (bx + 2) + " " + (GROUND + 3) + " 22 minecraft:grass_block");
		server.runCommand("fill " + (bx - 2) + " " + GROUND + " 18 " + (bx + 2) + " " + (GROUND + 3) + " 22 minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		server.runCommand("nanoworld costs off");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	/**
	 * Compatibility: with the Iris shader mod in the game and a shader pack named in NANOTECH_SHADER (a zip), turns the
	 * pack on through Iris and photographs the body in its main shapes (a compatibility run only: without Iris it says so
	 * and skips). Uses Iris through reflection so the tests build without it.
	 */
	private static void shaders(final ClientGameTestContext context, final TestServerContext server) {
		if (!shaderOn(context)) {
			return;
		}
		final int bx = ENERGY_X - 100;
		shaderShots(context, server, bx);
	}

	/** Turns on the shader pack named in NANOTECH_SHADER through Iris, if both are there (false if not). */
	private static boolean shaderOn(final ClientGameTestContext context) {
		final String pack = System.getenv().getOrDefault("NANOTECH_SHADER", "");
		if (pack.isEmpty() || !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
			System.out.println("[nanotech-test] shaders: skipped (no Iris, or no pack named)");
			return false;
		}
		final String name = java.nio.file.Path.of(pack).getFileName().toString();
		final String[] result = {"?"};
		context.runOnClient(client -> {
			try {
				final Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
				final java.nio.file.Path dir = (java.nio.file.Path) iris.getMethod("getShaderpacksDirectory").invoke(null);
				java.nio.file.Files.createDirectories(dir);
				java.nio.file.Files.copy(java.nio.file.Path.of(pack), dir.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				final Object config = iris.getMethod("getIrisConfig").invoke(null);
				config.getClass().getMethod("setShaderPackName", String.class).invoke(config, name);
				config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, true);
				config.getClass().getMethod("save").invoke(config);
				iris.getMethod("reload").invoke(null);
				result[0] = "on: " + name;
			} catch (ReflectiveOperationException | java.io.IOException e) {
				result[0] = "failed: " + e;
			}
		});
		System.out.println("[nanotech-test] shaders: " + result[0]);
		context.waitTicks(60);
		return result[0].startsWith("on");
	}

	private static void shaderShots(final ClientGameTestContext context, final TestServerContext server, final int bx) {
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 12) + " " + (GROUND - 3) + " -12 " + (bx + 12) + " " + (GROUND - 1) + " 12 minecraft:grass_block");
		server.runCommand("fill " + (bx - 12) + " " + GROUND + " -12 " + (bx + 12) + " " + (GROUND + 20) + " 12 minecraft:air");
		server.runCommand("time set 1000");
		server.runCommand("nanoworld costs off");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(60);
		snap(context, "shaders-body");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		context.waitTicks(50);
		snap(context, "shaders-suit");
		context.runOnClient(client -> ClientPlayNetworking.send(new NanoPayloads.Action(NanoPayloads.Action.SUIT)));
		context.waitTicks(30);
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(30);
		snap(context, "shaders-ball");
		setFormEverywhere(server, NanoForm.SWARM);
		context.waitTicks(30);
		snap(context, "shaders-swarm");
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("time set 14000");
		context.waitTicks(60);
		snap(context, "shaders-night");
		server.runCommand("time set 1000");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.runOnClient(client -> setHud(client, true));
		context.waitTicks(20);
		snap(context, "shaders-first-person");
		context.runOnClient(client -> setHud(client, false));
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
	}

	/** Digs the block just ahead with an empty hand (up to 6 seconds), and logs how long it took and what it dropped. */
	private static void digAhead(final ClientGameTestContext context, final TestServerContext server, final int bx, final String block, final String how) {
		server.runCommand("kill @e[type=item]");
		server.runCommand("tp @a " + (bx + 0.5) + " " + GROUND + " 0.5 0 30");
		server.runCommand("setblock " + bx + " " + GROUND + " 2 " + block);
		context.waitTicks(6);
		final net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(bx, GROUND, 2);
		context.getInput().holdKey(options -> options.keyAttack);
		int ticks = 0;
		for (; ticks < 120; ticks++) {
			final boolean gone = server.computeOnServer(s -> s.overworld().getBlockState(at).isAir());
			if (gone) {
				break;
			}
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(10);
		final int took = ticks;
		server.runOnServer(s -> {
			final StringBuilder names = new StringBuilder();
			for (net.minecraft.world.entity.item.ItemEntity drop : s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(bx - 3, GROUND - 1, -2, bx + 4, GROUND + 3, 6))) {
				names.append(names.isEmpty() ? "" : ", ").append(drop.getItem().getCount()).append(' ').append(drop.getItem().getHoverName().getString());
			}
			// (or picked straight up)
			for (int slot = 0; slot < 36; slot++) {
				final net.minecraft.world.item.ItemStack stack = s.getPlayerList().getPlayers().getFirst().getInventory().getItem(slot);
				if (!stack.isEmpty() && !stack.isDamageableItem()) {
					names.append(names.isEmpty() ? "" : ", ").append(stack.getCount()).append(' ').append(stack.getHoverName().getString()).append(" (picked up)");
				}
			}
			System.out.printf("[nanotech-test] energy: dug %s %s: %s in %d ticks, dropped %s%n", block, how,
				s.overworld().getBlockState(at).isAir() ? "broke" : "still there", took, names.isEmpty() ? "nothing" : names);
		});
		server.runCommand("setblock " + bx + " " + GROUND + " 2 minecraft:air");
		server.runCommand("kill @e[type=item]");
		// what was picked up goes (tools stay)
		server.runCommand("clear @a minecraft:cobblestone");
		server.runCommand("clear @a minecraft:diamond");
		server.runCommand("clear @a minecraft:raw_iron");
	}

	/** Waits until the form is no longer this one (or the ticks run out), filming every other tick if a clip is named. */
	static NanoForm waitOutOf(final ClientGameTestContext context, final TestServerContext server, final NanoForm form, final int ticks,
		final @org.jspecify.annotations.Nullable String clip) {
		for (int t = 0; t < ticks; t++) {
			final NanoForm now = formNow(server);
			if (now != form) {
				return now;
			}
			if (clip != null && t % 2 == 0 && t / 2 < 60) {
				snap(context, String.format("%s-%02d", clip, t / 2));
			} else {
				context.waitTick();
			}
		}
		return formNow(server);
	}

	/**
	 * Moves that flow into each other: glide into a tall wall pushing toward it and you catch hold and climb (without
	 * pushing, you slide down it as before); leap off the wall and jump again to glide away.
	 */
	private static void flow(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = FLOW_X;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -20 " + (bx + 20) + " " + (GROUND - 1) + " 60 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -20 " + (bx + 20) + " " + (GROUND + 30) + " 60 minecraft:air");
		server.runCommand("fill " + (bx - 8) + " " + GROUND + " 22 " + (bx + 8) + " " + (GROUND + 24) + " 23 minecraft:stone_bricks");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("time set 6000");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(5);

		// 1. glide at the wall holding forward: catch hold
		server.runCommand("tp @a " + x + " " + (GROUND + 16) + " 0.5 0 8");
		lookFrom(x + 8.0, GROUND + 11.0, 12.0, x, GROUND + 9.0, 19.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		jumpOnceFalling(context);
		context.waitTicks(4);
		System.out.println("[nanotech-test] flow: jumped while falling: " + formNow(server));
		context.getInput().holdKey(options -> options.keyUp);
		final NanoForm caught = waitOutOf(context, server, NanoForm.GLIDER, 160, "clip-flow-catch");
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyUp);
		final double[] at = {0.0, 0.0};
		server.runOnServer(s -> {
			at[0] = s.getPlayerList().getPlayers().getFirst().getY() - GROUND;
			at[1] = s.getPlayerList().getPlayers().getFirst().getZ();
		});
		System.out.printf("[nanotech-test] flow: glided into the wall holding forward: %s, %.1f blocks up at z=%.2f (now %s)%n", caught, at[0], at[1], formNow(server));
		snap(context, "flow-caught");

		// 2. leap off and jump again: glide away
		context.getInput().holdKeyFor(options -> options.keyJump, 2);
		context.waitTicks(6);
		System.out.println("[nanotech-test] flow: leapt off the wall: " + formNow(server));
		jumpOnceFalling(context);
		context.waitTicks(6);
		System.out.println("[nanotech-test] flow: jumped while falling after the leap: " + formNow(server));
		waitOutOf(context, server, NanoForm.GLIDER, 200, null);
		setFormEverywhere(server, NanoForm.HUMAN);
		playerCamera(context);

		// 3. glide at the wall without pushing: no grab, you slide down it
		server.runCommand("tp @a " + x + " " + (GROUND + 16) + " 0.5 0 8");
		context.waitTicks(2);
		jumpOnceFalling(context);
		context.waitTicks(4);
		final NanoForm slid = waitOutOf(context, server, NanoForm.GLIDER, 200, null);
		server.runOnServer(s -> at[1] = s.getPlayerList().getPlayers().getFirst().getZ());
		System.out.printf("[nanotech-test] flow: glided into the wall without pushing: %s at z=%.2f%n", slid, at[1]);
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (bx - 8) + " " + GROUND + " 22 " + (bx + 8) + " " + (GROUND + 24) + " 23 minecraft:air");
		context.waitTicks(10);

		// 4. bowling: a charged ball rolling hard into a zombie lets the charge out into it
		server.runCommand("summon minecraft:zombie " + x + " " + GROUND + " 16.5 {PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"nanobowl\"],"
			+ "equipment:{head:{id:\"minecraft:leather_helmet\",count:1}}}");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 10");
		context.waitTicks(5);
		server.runOnServer(s2 -> NanoAttachments.setCharge(s2.getPlayerList().getPlayers().getFirst(), 14));
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(10);
		lookFrom(x + 7.0, GROUND + 2.5, 6.5, x, GROUND + 0.8, 8.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.getInput().holdKey(options -> options.keyUp);
		int bowled = -1;
		for (int t = 0; t < 120; t++) {
			final int[] charge = {0};
			server.runOnServer(s2 -> charge[0] = NanoAttachments.charge(s2.getPlayerList().getPlayers().getFirst()));
			if (charge[0] == 0) {
				bowled = t;
				break;
			}
			if (t % 2 == 0 && t / 2 < 50) {
				snap(context, String.format("clip-flow-bowl-%02d", t / 2));
			} else {
				context.waitTick();
			}
		}
		for (int frame = 0; frame < 10; frame++) {
			snap(context, String.format("clip-flow-bowl-after-%02d", frame));
			context.waitTick();
		}
		context.getInput().releaseKey(options -> options.keyUp);
		final int when = bowled;
		server.runOnServer(s2 -> s2.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
			new net.minecraft.world.phys.AABB(bx - 40, GROUND - 5, -20, bx + 40, GROUND + 20, 80), z -> z.entityTags().contains("nanobowl")).forEach(z ->
			System.out.printf("[nanotech-test] flow: rolled a charged ball at a zombie: charge used after %d ticks, zombie now %.1f blocks from me, health %.1f%n",
				when, Math.sqrt(s2.getPlayerList().getPlayers().getFirst().distanceToSqr(z)), z.getHealth())));
		vanish(server, "@e[tag=nanobowl]");
		playerCamera(context);
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	/** What the wheel shows right now (or that it's closed). */
	private static String wheelNow(final ClientGameTestContext context) {
		return context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel
			? "open: " + String.join(", ", wheel.names()) : "closed");
	}

	/** Points the mouse at a slot on the open wheel (false if it isn't there). */
	private static boolean pointAt(final ClientGameTestContext context, final String name) {
		final double[] at = context.computeOnClient(client -> {
			if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
				final int[] center = wheel.slotCenter(name);
				if (center != null) {
					final double scale = client.getWindow().getGuiScale();
					return new double[] {center[0] * scale, center[1] * scale};
				}
			}
			return null;
		});
		if (at == null) {
			return false;
		}
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		return true;
	}

	/** Holds the wheel's key, points at a slot and lets go: what you'd do in the game. */
	private static void useWheel(final ClientGameTestContext context, final String name, final @org.jspecify.annotations.Nullable String shot) {
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		final boolean found = pointAt(context, name);
		if (shot != null) {
			snap(context, shot);
		}
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(4);
		if (!found) {
			System.out.println("[nanotech-test] wheel: no \"" + name + "\" on the wheel");
		}
	}

	/**
	 * The power wheel: hold Left Alt, point, let go. What's on it follows the form you're in, things that can't
	 * work right now are greyed out (and say why), a quick tap leaves it open for a click, and you keep moving
	 * while it's open.
	 */
	private static void wheel(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = STACK_X;
		final double x = bx + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (bx - 20) + " " + (GROUND - 3) + " -20 " + (bx + 20) + " " + (GROUND - 1) + " 40 minecraft:grass_block");
		server.runCommand("fill " + (bx - 20) + " " + GROUND + " -20 " + (bx + 20) + " " + (GROUND + 30) + " 40 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("time set 6000");
		server.runCommand("effect give @a minecraft:saturation 1 20 true");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.FIRST_PERSON);
		});
		context.waitTicks(5);

		// 0. new to the powers: your own body shows where to find them, until the wheel's been opened once
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.wheelUsed = false);
		context.waitTicks(2);
		snap(context, "wheel-reminder");

		// 1. hold the key: the wheel, with what you can do in your own body
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] wheel: holding the key on the ground: " + wheelNow(context) + " (opened before: "
			+ context.computeOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.wheelUsed) + ")");
		snap(context, "wheel-open");
		// pointing at the glider on the ground: greyed out, and it says why
		pointAt(context, "Glider");
		snap(context, "wheel-glider-ground");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(4);
		System.out.println("[nanotech-test] wheel: let go on the glider, on the ground: " + formNow(server) + ", wheel " + wheelNow(context));

		// 2. the ball, and standing up again
		lookFrom(x + 3.0, GROUND + 1.8, -2.0, x, GROUND + 0.6, 0.5);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		useWheel(context, "Ball", "wheel-ball");
		context.waitTicks(6);
		System.out.println("[nanotech-test] wheel: picked the ball: " + formNow(server));
		snap(context, "wheel-ball-done");
		context.waitTicks(10);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] wheel: as a ball: " + wheelNow(context));
		pointAt(context, "Stand up");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] wheel: picked stand up: " + formNow(server));
		playerCamera(context);

		// 3. in the air: the glider opens
		server.runCommand("tp @a " + x + " " + (GROUND + 14) + " 0.5 0 10");
		context.waitTicks(2);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(2);
		System.out.println("[nanotech-test] wheel: holding the key in the air: " + wheelNow(context));
		pointAt(context, "Glider");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(6);
		System.out.println("[nanotech-test] wheel: picked the glider in the air: " + formNow(server));
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(2);
		System.out.println("[nanotech-test] wheel: gliding: " + wheelNow(context));
		snap(context, "wheel-gliding");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(2);
		// (let go that quickly, pointing at nothing, it stays open as if tapped: Esc closes it)
		System.out.println("[nanotech-test] wheel: let go at once, pointing at nothing: " + wheelNow(context));
		if (context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
		}
		System.out.println("[nanotech-test] wheel: after Esc: " + wheelNow(context));
		for (int t = 0; t < 120 && formNow(server) != NanoForm.HUMAN; t++) {
			context.waitTick();
		}
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);

		// 4. giant from the wheel (no crouch needed for tiny either), then back
		useWheel(context, "Giant", null);
		context.waitTicks(20);
		logBody(server, "wheel: picked giant");
		useWheel(context, "Your own size", null);
		context.waitTicks(20);
		logBody(server, "wheel: picked your own size");
		useWheel(context, "Tiny", null);
		context.waitTicks(20);
		logBody(server, "wheel: picked tiny");
		useWheel(context, "Your own size", null);
		context.waitTicks(20);

		// 5. a quick tap leaves it open: then a click picks one
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(12);
		System.out.println("[nanotech-test] wheel: after a quick tap of the key: " + wheelNow(context));
		if (pointAt(context, "Scout swarm")) {
			context.getInput().pressMouse(1); // (in 26.x the left mouse button is button 1)
		}
		context.waitTicks(10);
		System.out.println("[nanotech-test] wheel: clicked the scout swarm: " + formNow(server) + ", wheel " + wheelNow(context));
		useWheel(context, "Pull together", null);
		context.waitTicks(20);
		System.out.println("[nanotech-test] wheel: picked pull together: " + formNow(server));

		// 6. walking on while the wheel is open
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(5);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		final double[] from = {0.0};
		server.runOnServer(s -> from[0] = s.getPlayerList().getPlayers().getFirst().getZ());
		context.waitTicks(20);
		final double[] to = {0.0};
		server.runOnServer(s -> to[0] = s.getPlayerList().getPlayers().getFirst().getZ());
		System.out.printf("[nanotech-test] wheel: walked %.2f blocks in a second with the wheel open (%s)%n", to[0] - from[0], wheelNow(context));
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(5);

		// 7. the shield wall stays up from the wheel until you pick it again
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(5);
		useWheel(context, "Shield wall", null);
		context.waitTicks(30);
		System.out.println("[nanotech-test] wheel: picked the shield wall, 1.5 s later: " + formNow(server));
		useWheel(context, "Pull the wall in", null);
		context.waitTicks(10);
		System.out.println("[nanotech-test] wheel: picked pull the wall in: " + formNow(server));

		// 8. at a wall: the climber; on it, let go
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 8) + " 7 minecraft:stone_bricks");
		server.runCommand("tp @a " + x + " " + GROUND + " 5.6 0 0");
		context.waitTicks(5);
		useWheel(context, "Wall climber", null);
		context.waitTicks(10);
		System.out.println("[nanotech-test] wheel: picked the wall climber at a wall: " + formNow(server));
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] wheel: on the wall: " + wheelNow(context));
		snap(context, "wheel-climbing");
		pointAt(context, "Let go");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(10);
		System.out.println("[nanotech-test] wheel: picked let go: " + formNow(server));
		server.runCommand("fill " + (bx - 3) + " " + GROUND + " 6 " + (bx + 3) + " " + (GROUND + 8) + " 7 minecraft:air");

		// 9. copying a cow from the wheel, and changing back
		server.runCommand("summon minecraft:cow " + x + " " + GROUND + " 3.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"nanowheel\"]}");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 25");
		context.waitTicks(10);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		System.out.println("[nanotech-test] wheel: looking at a cow: " + wheelNow(context));
		pointAt(context, "Copy the cow");
		snap(context, "wheel-cow");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(30);
		System.out.println("[nanotech-test] wheel: picked copy the cow: " + formNow(server));
		useWheel(context, "Change back", null);
		context.waitTicks(30);
		System.out.println("[nanotech-test] wheel: picked change back: " + formNow(server));
		vanish(server, "@e[tag=nanowheel]");

		context.runOnClient(client -> {
			if (client.gui.screen() != null) {
				client.gui.setScreen(null);
			}
			setHud(client, false);
		});
		FixedCamera.active = false;
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
	}

	/** The middle of a widget on screen, in window pixels (what the test mouse uses). */
	private static double[] centerOf(final Minecraft client, final net.minecraft.client.gui.components.AbstractWidget widget) {
		final double scale = client.getWindow().getGuiScale();
		return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
	}

	/** The first widget on the current screen (or inside its list) whose text starts with this. */
	private static net.minecraft.client.gui.components.AbstractWidget findWidget(final Minecraft client, final String start) {
		final java.util.List<net.minecraft.client.gui.components.AbstractWidget> found = new java.util.ArrayList<>();
		final java.util.function.Consumer<net.minecraft.client.gui.components.events.GuiEventListener> visit = new java.util.function.Consumer<>() {
			@Override
			public void accept(final net.minecraft.client.gui.components.events.GuiEventListener listener) {
				if (listener instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.getMessage().getString().startsWith(start)) {
					found.add(widget);
				}
				if (listener instanceof net.minecraft.client.gui.components.events.ContainerEventHandler container) {
					container.children().forEach(this);
				}
			}
		};
		client.gui.screen().children().forEach(visit);
		return found.isEmpty() ? null : found.getFirst();
	}

	/** Clicks the widget whose text starts with this with the mouse: moves the pointer to its middle and left-clicks. */
	private static void clickWidget(final ClientGameTestContext context, final String start) {
		final double[] at = context.computeOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, start);
			return widget == null ? null : centerOf(client, widget);
		});
		if (at == null) {
			System.out.println("[nanotech-test] menu: no button starting \"" + start + "\" on screen");
			return;
		}
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		// (in 26.x the left mouse button is button 1)
		context.getInput().pressMouse(1);
		context.waitTicks(2);
	}

	private static void logPowers(final TestServerContext server, final String what) {
		server.runOnServer(s -> {
			final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(s.getPlayerList().getPlayers().getFirst());
			System.out.printf("[nanotech-test] menu: %s: all powers %s, ball %s, glider %s%n", what, state.feature(com.jaymospowers.power.nanite.form.NanoFeatures.MASTER),
				state.feature(com.jaymospowers.power.nanite.form.NanoFeatures.BALL), state.feature(com.jaymospowers.power.nanite.form.NanoFeatures.GLIDER));
		});
	}

	/**
	 * The powers screen: a button on the pause menu opens it; every power has a switch that says how to use it when you
	 * point at it; clicking one switches the power off in the world, and on again; its key opens it in the game.
	 */
	private static void menu(final ClientGameTestContext context, final TestServerContext server) {
		final double x = LIFE_X + 0.5;
		everydaySetup(context, server, x);
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(5);
		logPowers(server, "before");
		context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
		context.waitTicks(5);
		context.runOnClient(client -> System.out.println("[nanotech-test] menu: pause menu has the Nanites button: "
			+ (findWidget(client, "Nanites") != null)));
		context.takeScreenshot("menu-pause");
		clickWidget(context, "Nanites");
		context.waitTicks(5);
		context.runOnClient(client -> System.out.println("[nanotech-test] menu: after clicking it: " + client.gui.screen().getClass().getSimpleName()
			+ " \"" + client.gui.screen().getTitle().getString() + "\""));
		context.takeScreenshot("menu-screen");
		// point at the ball's switch: how to use it shows up
		final double[] ball = context.computeOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, "Ball");
			return widget == null ? null : centerOf(client, widget);
		});
		if (ball != null) {
			context.getInput().setCursorPos(ball[0], ball[1]);
			context.waitTicks(25);
			context.takeScreenshot("menu-tooltip");
		}
		clickWidget(context, "Ball");
		context.waitTicks(10);
		logPowers(server, "clicked the ball's switch");
		context.runOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, "Ball");
			System.out.println("[nanotech-test] menu: the switch now says: " + (widget == null ? "(not there)" : widget.getMessage().getString()));
		});
		clickWidget(context, "Ball");
		context.waitTicks(10);
		logPowers(server, "clicked it again");
		// the gestures, further down: point at one to see what it does and its key
		context.runOnClient(client -> {
			for (net.minecraft.client.gui.components.events.GuiEventListener child : client.gui.screen().children()) {
				if (child instanceof net.minecraft.client.gui.components.OptionsList list) {
					for (Object item : list.children()) {
						final net.minecraft.client.gui.components.ContainerObjectSelectionList.Entry<?> entry =
							(net.minecraft.client.gui.components.ContainerObjectSelectionList.Entry<?>) item;
						for (net.minecraft.client.gui.components.events.GuiEventListener widget : entry.children()) {
							if (widget instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().startsWith("Sprint + crouch")) {
								list.setScrollAmount(list.scrollAmount() + entry.getY() - list.getY() - 60);
							}
						}
					}
				}
			}
		});
		context.waitTicks(5);
		final double[] gesture = context.computeOnClient(client -> {
			final net.minecraft.client.gui.components.AbstractWidget widget = findWidget(client, "Sprint + crouch");
			return widget == null ? null : centerOf(client, widget);
		});
		if (gesture != null) {
			context.getInput().setCursorPos(gesture[0], gesture[1]);
			context.waitTicks(25);
		}
		context.takeScreenshot("menu-gestures");
		// the look settings, further down
		context.getInput().setCursorPos(640, 400);
		context.getInput().scroll(-100);
		context.waitTicks(5);
		context.takeScreenshot("menu-look");
		context.runOnClient(client -> client.gui.screen().onClose());
		context.waitTicks(5);
		context.runOnClient(client -> System.out.println("[nanotech-test] menu: after Done: " + (client.gui.screen() == null ? "no screen"
			: client.gui.screen().getClass().getSimpleName())));
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(5);
		// its key, in the game
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.MENU_KEY);
		context.waitTicks(5);
		context.runOnClient(client -> System.out.println("[nanotech-test] menu: after pressing its key: "
			+ (client.gui.screen() == null ? "no screen" : client.gui.screen().getClass().getSimpleName())));
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(5);
		logPowers(server, "after");
		context.runOnClient(client -> setHud(client, false));
		context.waitTicks(5);
	}

	/** Dying, spectating, the Nether and switching powers off, with powers in use: everything should come undone cleanly. */
	private static void life(final ClientGameTestContext context, final TestServerContext server) {
		final double x = LIFE_X + 0.5;
		everydaySetup(context, server, x);
		final int bx = LIFE_X;
		final Runnable mannequins = () -> server.runOnServer(s -> {
			int count = 0;
			for (net.minecraft.server.level.ServerLevel level : s.getAllLevels()) {
				for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
					if (e instanceof net.minecraft.world.entity.decoration.Mannequin) {
						count++;
					}
				}
			}
			System.out.println("[nanotech-test] everyday: mannequins anywhere: " + count);
		});

		// 1. die with everything going: a giant, decoy out, charged up
		server.runCommand("summon minecraft:zombie " + (x + 1.0) + " " + GROUND + " 4.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanolife\"]," + HELMET + "}");
		for (int hit = 0; hit < 3; hit++) {
			server.runCommand("damage @p 4 minecraft:mob_attack by @e[tag=nanolife,limit=1]");
			context.waitTicks(12);
		}
		vanish(server, "@e[tag=nanolife]");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		logBody(server, "before dying");
		server.runCommand("kill @p");
		context.waitTicks(40);
		context.runOnClient(client -> {
			if (client.player.isDeadOrDying()) {
				client.player.respawn();
			}
		});
		context.waitTicks(40);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(10);
		logBody(server, "after dying and coming back");
		mannequins.run();
		context.runOnClient(client -> System.out.println("[nanotech-test] everyday: after dying, my side: decoy out "
			+ com.jaymospowers.power.nanite.form.DecoyRules.out(client.player) + ", " + com.jaymospowers.power.nanite.form.SizeRules.name(com.jaymospowers.power.nanite.form.SizeRules.size(client.player))
			+ ", charge " + NanoAttachments.charge(client.player) + ", cloud " + com.jaymospowers.client.power.nanite.cloud.CloudRegistry.describe(client.player.getId())));

		// 2. spectator while a giant, then back
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		server.runCommand("gamemode spectator @a");
		context.waitTicks(10);
		logBody(server, "a giant gone spectator");
		server.runCommand("gamemode survival @a");
		context.waitTicks(10);
		logBody(server, "back in survival");

		// 3. to the Nether as a giant with the decoy out (a safe room there)
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		// (the Nether there has to be loaded first, or the room isn't made and you fall into the lava sea)
		server.runCommand("execute in minecraft:the_nether run forceload add 0 0");
		context.waitTicks(20);
		server.runCommand("execute in minecraft:the_nether run fill 0 70 0 8 77 8 minecraft:air");
		server.runCommand("execute in minecraft:the_nether run fill 0 69 0 8 69 8 minecraft:netherrack");
		server.runCommand("execute in minecraft:the_nether run tp @p 4.5 70 4.5");
		context.waitTicks(60);
		logBody(server, "a giant who went to the Nether with the decoy out");
		mannequins.run();
		server.runCommand("execute in minecraft:overworld run tp @p " + x + " " + GROUND + " 0.5");
		context.waitTicks(60);
		logBody(server, "back from the Nether");
		server.runCommand("execute in minecraft:the_nether run forceload remove 0 0");

		// 4. switching powers off while they're in use
		final java.util.function.IntConsumer off = bit -> context.runOnClient(client ->
			com.jaymospowers.client.power.nanite.NanoInput.send(new com.jaymospowers.power.nanite.net.NanoPayloads.Toggle(bit, false)));
		final java.util.function.IntConsumer on = bit -> context.runOnClient(client ->
			com.jaymospowers.client.power.nanite.NanoInput.send(new com.jaymospowers.power.nanite.net.NanoPayloads.Toggle(bit, true)));
		if (!isGiant(server)) {
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
			context.waitTicks(20);
		}
		off.accept(com.jaymospowers.power.nanite.form.NanoFeatures.SIZE);
		context.waitTicks(20);
		logBody(server, "a giant who switched giant and tiny off");
		on.accept(com.jaymospowers.power.nanite.form.NanoFeatures.SIZE);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(10);
		off.accept(com.jaymospowers.power.nanite.form.NanoFeatures.DECOY);
		context.waitTicks(10);
		logBody(server, "decoy out, decoy switched off");
		mannequins.run();
		on.accept(com.jaymospowers.power.nanite.form.NanoFeatures.DECOY);
		context.waitTicks(10);
		logBody(server, "done");

		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	private static boolean isGiant(final TestServerContext server) {
		final boolean[] giant = {false};
		server.runOnServer(s -> giant[0] = com.jaymospowers.power.nanite.form.SizeRules.size(s.getPlayerList().getPlayers().getFirst()) == com.jaymospowers.power.nanite.form.SizeRules.GIANT);
		return giant[0];
	}

	// ------------------------------------------------------------------ giant and tiny

	private static final int SIZE_X = -1020;

	private static void logSize(final TestServerContext server, final String what) {
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			System.out.printf("[nanotech-test] size: %s: %s, scale %.2f, box %.2f x %.2f, eyes %.2f, step %.2f, speed %.3f, jump %.2f, reach %.1f/%.1f,"
					+ " safe fall %.1f, at x=%.2f y=%.2f z=%.2f, form %s%n",
				what, com.jaymospowers.power.nanite.form.SizeRules.name(com.jaymospowers.power.nanite.form.SizeRules.size(p)), p.getScale(), p.getBbWidth(), p.getBbHeight(),
				p.getEyeHeight(), p.maxUpStep(), p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED),
				p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH), p.blockInteractionRange(),
				p.entityInteractionRange(), p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE),
				p.getX() - SIZE_X, p.getY() - GROUND, p.getZ(), NanoAttachments.get(p).form());
		});
	}

	/**
	 * Giant and tiny: the size key grows you into a see-through giant (it walks straight up a block), again brings you
	 * back, crouch + key packs you into a mini you (that walks through a hole a block high); no room, no growing; any
	 * other form brings you back to your own size first.
	 */
	private static void size(final ClientGameTestContext context, final TestServerContext server) {
		final double x = SIZE_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 -90 0");
		context.waitTicks(40);
		server.runCommand("fill " + (SIZE_X - 12) + " " + GROUND + " -12 " + (SIZE_X + 20) + " " + (GROUND + 12) + " 12 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("time set 6000");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		// a step a block high, and past it a wall with a hole a block high
		server.runCommand("fill " + (SIZE_X + 4) + " " + GROUND + " -3 " + (SIZE_X + 5) + " " + GROUND + " 3 minecraft:stone_bricks");
		server.runCommand("fill " + (SIZE_X + 10) + " " + GROUND + " -3 " + (SIZE_X + 10) + " " + (GROUND + 2) + " 3 minecraft:stone_bricks");
		server.runCommand("setblock " + (SIZE_X + 10) + " " + GROUND + " 0 minecraft:air");
		// a villager for size
		server.runCommand("summon minecraft:villager " + (x + 2.0) + " " + GROUND + " 3.0 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			client.gui.hud.getChat().clearMessages(false);
		});
		lookFrom(x + 4.0, GROUND + 3.4, -11.0, x + 3.0, GROUND + 2.2, 0.5);
		context.waitTicks(10);
		snap(context, "size-0");
		logSize(server, "to start with");

		// 1. a giant
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-size-grow-%02d", frame));
			context.waitTick();
		}
		context.waitTicks(5);
		logSize(server, "a giant");
		snap(context, "size-giant");
		lookFrom(x + 4.2, GROUND + 3.4, -3.6, x, GROUND + 2.6, 0.5);
		context.waitTicks(3);
		snap(context, "size-giant-close");
		// it walks straight up the step
		lookFrom(x + 4.0, GROUND + 3.4, -11.0, x + 3.0, GROUND + 2.2, 0.5);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 12; frame++) {
			snap(context, String.format("clip-size-walk-%02d", frame));
			context.waitTicks(2);
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(5);
		logSize(server, "after walking at the step as a giant (no jumping)");
		// first person, as a giant
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		FixedCamera.active = false;
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 -90 10");
		context.waitTicks(10);
		snap(context, "size-giant-fp");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));

		// 2. back to your own size
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 -90 0");
		lookFrom(x + 4.0, GROUND + 3.4, -11.0, x + 3.0, GROUND + 2.2, 0.5);
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-size-back-%02d", frame));
			context.waitTick();
		}
		context.waitTicks(5);
		logSize(server, "back to my own size");

		// 3. tiny (crouch and press), through the hole in the wall
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(2);
		context.getInput().releaseKey(options -> options.keyShift);
		lookFrom(x + 2.0, GROUND + 1.0, -3.0, x, GROUND + 0.3, 0.5);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-size-tiny-%02d", frame));
			context.waitTick();
		}
		context.waitTicks(5);
		logSize(server, "tiny");
		lookFrom(x + 1.2, GROUND + 0.6, 1.6, x, GROUND + 0.3, 0.5);
		context.waitTicks(3);
		snap(context, "size-tiny-close");
		server.runCommand("tp @a " + (x + 7.0) + " " + GROUND + " 0.5 -90 0");
		// from the far side of the wall, looking back at the hole
		lookFrom(x + 13.5, GROUND + 1.3, -2.2, x + 10.0, GROUND + 0.5, 0.5);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyUp);
		for (int frame = 0; frame < 14; frame++) {
			snap(context, String.format("clip-size-hole-%02d", frame));
			context.waitTicks(3);
		}
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(5);
		logSize(server, "after walking at the hole in the wall as a tiny");
		// no room to grow back in there? (out in the open first)
		server.runCommand("tp @a " + (x + 13.0) + " " + GROUND + " 0.5 -90 0");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		logSize(server, "back from tiny");

		// 4. no room to grow: a ceiling 3 blocks up
		server.runCommand("fill " + (SIZE_X + 14) + " " + (GROUND + 3) + " -2 " + (SIZE_X + 18) + " " + (GROUND + 3) + " 2 minecraft:glass");
		server.runCommand("tp @a " + (x + 16.0) + " " + GROUND + " 0.5 -90 0");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		logSize(server, "pressed under a ceiling 3 blocks up");
		lookFrom(x + 19.0, GROUND + 2.0, -3.0, x + 16.0, GROUND + 1.0, 0.5);
		context.waitTicks(2);
		snap(context, "size-no-room");

		// 5. another form brings you back to your own size first
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 -90 0");
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SIZE_KEY);
		context.waitTicks(20);
		logSize(server, "a giant again");
		setFormEverywhere(server, NanoForm.BALL);
		context.waitTicks(5);
		logSize(server, "rolled up as a ball");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(10);
		logSize(server, "back in my own shape");

		server.runCommand("kill @e[type=minecraft:villager]");
		server.runCommand("fill " + (SIZE_X - 12) + " " + GROUND + " -12 " + (SIZE_X + 20) + " " + (GROUND + 12) + " 12 minecraft:air");
		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ the decoy

	private static final int DEC_X = -940;

	/** Points the fixed camera from one spot at another. */
	static void lookFrom(final double cx, final double cy, final double cz, final double tx, final double ty, final double tz) {
		final double dx = tx - cx;
		final double dy = ty - cy;
		final double dz = tz - cz;
		final float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		final float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		FixedCamera.set(cx, cy, cz, yaw, pitch);
	}

	/** Where the decoy is right now (x, y, z), or null if none is out. */
	private static double[] decoyAt(final TestServerContext server) {
		final double[][] at = new double[1][];
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
			new net.minecraft.world.phys.AABB(DEC_X - 120, GROUND - 10, -120, DEC_X + 120, GROUND + 30, 120),
			m -> m.entityTags().contains(com.jaymospowers.power.nanite.form.DecoyRules.TAG)).forEach(m -> at[0] = new double[] {m.getX(), m.getY(), m.getZ()}));
		return at[0];
	}

	/** What the world and both bodies say about the decoy right now. */
	private static void logDecoy(final ClientGameTestContext context, final TestServerContext server, final String what) {
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			final StringBuilder targets = new StringBuilder();
			s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
				new net.minecraft.world.phys.AABB(DEC_X - 60, GROUND - 5, -60, DEC_X + 60, GROUND + 20, 90), z -> z.entityTags().contains("nanodecoy"))
				.forEach(z -> targets.append(String.format(" [%.1f from you -> %s]", z.distanceTo(p),
					z.getTarget() == null ? "nobody" : z.getTarget() == p ? "you" : z.getTarget().getType().toShortString())));
			final int mannequins = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
				new net.minecraft.world.phys.AABB(DEC_X - 120, GROUND - 10, -120, DEC_X + 120, GROUND + 30, 120), m -> true).size();
			final int items = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(DEC_X - 120, GROUND - 10, -120, DEC_X + 120, GROUND + 30, 120), e -> true).size();
			System.out.printf("[nanotech-test] decoy: %s: out=%s, mannequins %d, dropped items %d, zombies:%s%n", what,
				com.jaymospowers.power.nanite.form.DecoyRules.out(p), mannequins, items, targets);
		});
		context.runOnClient(client -> {
			System.out.println("[nanotech-test] decoy: " + what + ": you: " + com.jaymospowers.client.power.nanite.cloud.CloudRegistry.describe(client.player.getId()));
			final int id = NanoAttachments.decoy(client.player);
			if (id != 0) {
				System.out.println("[nanotech-test] decoy: " + what + ": it: " + com.jaymospowers.client.power.nanite.cloud.CloudRegistry.describe(id));
			}
		});
	}

	/**
	 * The decoy: press the key and half your cubes step off as a copy of you that runs off; zombies after you go after
	 * it, you're see-through, and only a mob right next to you still makes you out. It comes back when its time is up,
	 * when called back, or when torn apart (nothing it held is dropped).
	 */
	private static void decoy(final ClientGameTestContext context, final TestServerContext server) {
		final double x = DEC_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (DEC_X - 24) + " " + GROUND + " -24 " + (DEC_X + 24) + " " + (GROUND + 10) + " 70 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set 13000");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		server.runCommand("effect give @a minecraft:resistance 60 4 true");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:iron_sword");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			client.gui.hud.getChat().clearMessages(false);
		});
		// three zombies coming for you from the side
		final double[][] spots = {{-8.0, 3.5}, {-9.0, -1.5}, {-7.0, 7.5}};
		for (double[] spot : spots) {
			server.runCommand("summon minecraft:zombie " + (x + spot[0]) + " " + GROUND + " " + (0.5 + spot[1])
				+ " {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanodecoy\"]," + HELMET + "}");
		}
		lookFrom(x + 3.6, GROUND + 1.8, -1.6, x - 0.6, GROUND + 0.9, 2.6);
		context.waitTicks(10);
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.waitTicks(2);
		snap(context, "decoy-0");
		server.runCommand("execute as @e[tag=nanodecoy] run data merge entity @s {NoAI:0b}");
		context.waitTicks(20);
		logDecoy(context, server, "zombies coming");

		// 1. out it goes: the split, filmed every other tick
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		for (int frame = 0; frame < 14; frame++) {
			snap(context, String.format("clip-decoy-%02d", frame));
			context.waitTick();
		}
		logDecoy(context, server, "just out");
		// a chase camera, just ahead of it and to one side
		for (int frame = 0; frame < 10; frame++) {
			final double[] at = decoyAt(server);
			if (at != null) {
				lookFrom(at[0] + 2.4, at[1] + 1.5, at[2] + 2.8, at[0], at[1] + 1.0, at[2]);
			}
			snap(context, String.format("clip-decoy-run-%02d", frame));
			context.waitTick();
		}
		// you, see-through
		lookFrom(x + 2.6, GROUND + 1.4, 3.4, x, GROUND + 1.0, 0.5);
		context.waitTicks(4);
		snap(context, "decoy-thin");
		// the zombies go after it: a wide shot from up high
		lookFrom(x + 10.0, GROUND + 9.0, -8.0, x - 2.0, GROUND, 9.0);
		for (int frame = 0; frame < 12; frame++) {
			snap(context, String.format("clip-decoy-chase-%02d", frame));
			context.waitTicks(4);
		}
		logDecoy(context, server, "two and a half seconds out");
		// a mob right next to you still makes you out; one farther off goes after the decoy instead
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			for (double away : new double[] {3.0, 10.0}) {
				final net.minecraft.world.entity.monster.zombie.Zombie zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(s.overworld(),
					net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				zombie.snapTo(p.getX() - away, p.getY(), p.getZ(), 0.0F, 0.0F);
				zombie.setNoAi(true);
				zombie.addTag("nanoprobe");
				s.overworld().addFreshEntity(zombie);
				zombie.setTarget(p);
				System.out.printf("[nanotech-test] decoy: a zombie %.0f blocks from you told to go after you goes after %s%n", away,
					zombie.getTarget() == null ? "nobody" : zombie.getTarget() == p ? "you" : zombie.getTarget().getType().toShortString());
			}
		});
		vanish(server, "@e[tag=nanoprobe]");
		// 2. its time runs out: its cubes fly back from wherever it got to (filmed from where both can be seen)
		System.out.println("[nanotech-test] decoy: waiting for it to come back");
		for (int wait = 0; wait < 400; wait++) {
			final double[] at = decoyAt(server);
			if (at == null) {
				break;
			}
			if (decoyTicksLeft(server) <= 6) {
				// from behind you, looking out toward it: its cubes come back at you out of the distance
				final double far = Math.max(1.0, Math.hypot(at[0] - x, at[2] - 0.5));
				final double ux = (at[0] - x) / far;
				final double uz = (at[2] - 0.5) / far;
				lookFrom(x - ux * 6.0 - uz * 2.5, GROUND + 3.2, 0.5 - uz * 6.0 + ux * 2.5, x + ux * 10.0, GROUND + 1.0, 0.5 + uz * 10.0);
				break;
			}
			context.waitTick();
		}
		for (int frame = 0; frame < 30; frame++) {
			snap(context, String.format("clip-decoy-back-%02d", frame));
			context.waitTick();
		}
		logDecoy(context, server, "after its time ran out");

		// 3. called back early (press the key again)
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		vanish(server, "@e[tag=nanodecoy]");
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(50);
		final double[] called = decoyAt(server);
		if (called != null) {
			final double mx = (x + called[0]) / 2.0;
			final double mz = (0.5 + called[2]) / 2.0;
			lookFrom(mx + 9.0, GROUND + 6.0, mz - 4.0, mx, GROUND + 1.0, mz);
		}
		context.waitTicks(2);
		snap(context, "decoy-called-before");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		for (int frame = 0; frame < 24; frame++) {
			snap(context, String.format("clip-decoy-called-%02d", frame));
			context.waitTick();
		}
		logDecoy(context, server, "after calling it back");

		// 4. torn apart: gone, nothing dropped (it held a copy of your sword)
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		context.waitTicks(30);
		server.runCommand("damage @e[type=minecraft:mannequin,tag=" + com.jaymospowers.power.nanite.form.DecoyRules.TAG + ",limit=1] 40 minecraft:mob_attack");
		context.waitTicks(10);
		logDecoy(context, server, "after it was torn apart");

		// 5. in first person: it steps off ahead of you, your arm goes see-through, and its cubes fly back at you
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 5");
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(30);
		snap(context, "decoy-fp-0");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		for (int frame = 0; frame < 12; frame++) {
			snap(context, String.format("clip-decoy-fp-%02d", frame));
			context.waitTicks(2);
		}
		context.waitTicks(10);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.DECOY_KEY);
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-decoy-fp-back-%02d", frame));
			context.waitTick();
		}
		logDecoy(context, server, "after the first-person one came back");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));

		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	/** How many ticks the decoy that's out has left (a big number if none). */
	private static int decoyTicksLeft(final TestServerContext server) {
		final int[] left = {Integer.MAX_VALUE};
		server.runOnServer(s -> left[0] = com.jaymospowers.power.nanite.server.DecoyPower.ticksLeft(s.getPlayerList().getPlayers().getFirst()));
		return left[0];
	}

	// ------------------------------------------------------------------ the kinetic charge

	private static final int KIN_X = -860;

	private static void logCharge(final TestServerContext server, final String what) {
		server.runOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
			System.out.printf("[nanotech-test] kinetic: %s: charge %d of %d, health %.1f%n", what, NanoAttachments.charge(p), com.jaymospowers.power.nanite.form.KineticRules.MAX,
				p.getHealth());
		});
	}

	/**
	 * The kinetic charge: hits charge the nanites (a burn doesn't); the glow turns violet and brighter as it fills; crouch
	 * and punch lets it out as a blast in front of you that throws mobs back (monsters are hurt, a cow isn't, one behind
	 * you isn't touched); punching a block while crouched doesn't let it out.
	 */
	private static void kinetic(final ClientGameTestContext context, final TestServerContext server) {
		final double x = KIN_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		context.waitTicks(40);
		server.runCommand("fill " + (KIN_X - 16) + " " + GROUND + " -16 " + (KIN_X + 16) + " " + (GROUND + 10) + " 24 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set 13000");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		server.runOnServer(s -> NanoAttachments.setCharge(s.getPlayerList().getPlayers().getFirst(), 0));
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			client.gui.hud.getChat().clearMessages(false);
		});
		// something to be hit by (it doesn't move)
		server.runCommand("summon minecraft:zombie " + (x - 6.0) + " " + GROUND + " -6.0 {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"nanohitter\"]," + HELMET + "}");
		FixedCamera.set(x + 2.6, GROUND + 1.4, 3.4, 142.0F, 8.0F);
		context.waitTicks(10);
		snap(context, "kinetic-0");
		logCharge(server, "to start with");

		// 1. hits charge it up (a burn doesn't); no knockback here, so the player stays in the shot
		server.runCommand("attribute @p minecraft:knockback_resistance base set 1");
		server.runCommand("damage @p 2 minecraft:on_fire");
		context.waitTicks(12);
		logCharge(server, "after burning for 2");
		final int[] steps = {4, 4, 6, 6};
		for (int k = 0; k < steps.length; k++) {
			server.runCommand("damage @p " + steps[k] + " minecraft:mob_attack by @e[tag=nanohitter,limit=1]");
			context.waitTicks(12);
			server.runCommand("effect give @a minecraft:instant_health 1 5 true");
			context.waitTicks(8);
			logCharge(server, "after a hit for " + steps[k]);
			snap(context, "kinetic-" + (k + 1));
		}
		server.runCommand("damage @p 4 minecraft:mob_attack by @e[tag=nanohitter,limit=1]");
		context.waitTicks(12);
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(8);
		logCharge(server, "after one more hit when full");
		server.runCommand("attribute @p minecraft:knockback_resistance base reset");
		vanish(server, "@e[tag=nanohitter]");

		// 2. punching a block while crouched doesn't let it out
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 75");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(8);
		context.getInput().releaseKey(options -> options.keyShift);
		logCharge(server, "after crouching and punching the ground");

		// 3. crouch and punch at the air: the blast (three zombies and a cow in front, a zombie behind)
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 0 0");
		server.runCommand("summon minecraft:zombie " + (x + 0.3) + " " + GROUND + " 2.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoblast\"]," + HELMET + "}");
		server.runCommand("summon minecraft:zombie " + (x - 1.4) + " " + GROUND + " 4.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoblast\"]," + HELMET + "}");
		server.runCommand("summon minecraft:zombie " + (x + 1.0) + " " + GROUND + " 6.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoblast\"]," + HELMET + "}");
		server.runCommand("summon minecraft:cow " + (x + 1.6) + " " + GROUND + " 3.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoblast\"]}");
		server.runCommand("summon minecraft:zombie " + x + " " + GROUND + " -2.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoblast\"]," + HELMET + "}");
		// from behind and to one side, so the mobs fly off away from the camera
		FixedCamera.set(x + 5.0, GROUND + 2.6, -3.5, 32.0F, 12.0F);
		context.waitTicks(10);
		final java.util.Map<java.util.UUID, double[]> before = new java.util.HashMap<>();
		server.runOnServer(s -> {
			s.overworld().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(KIN_X - 20, GROUND - 5, -20, KIN_X + 20,
				GROUND + 10, 30), m -> m.entityTags().contains("nanoblast")).forEach(m -> before.put(m.getUUID(), new double[] {m.getX(), m.getZ(), m.getHealth()}));
			s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "execute as @e[tag=nanoblast] run data merge entity @s {NoAI:0b}");
		});
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		snap(context, "kinetic-blast-before");
		context.getInput().pressKey(options -> options.keyAttack);
		final java.util.Map<java.util.UUID, Double> farthest = new java.util.HashMap<>();
		for (int frame = 0; frame < 16; frame++) {
			if (frame == 3) {
				context.getInput().releaseKey(options -> options.keyShift);
			}
			snap(context, String.format("clip-kinetic-%02d", frame));
			context.waitTick();
			server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(KIN_X - 30, GROUND - 5,
				-30, KIN_X + 30, GROUND + 10, 40), m -> m.entityTags().contains("nanoblast")).forEach(m -> farthest.merge(m.getUUID(),
				Math.hypot(m.getX() - x, m.getZ() - 0.5), Math::max)));
		}
		logCharge(server, "after crouching and punching the air");
		server.runOnServer(s -> {
			for (java.util.Map.Entry<java.util.UUID, double[]> entry : before.entrySet()) {
				final net.minecraft.world.entity.Entity mob = s.overworld().getEntity(entry.getKey());
				final double[] was = entry.getValue();
				System.out.printf("[nanotech-test] kinetic:   %s %.1f blocks %s: got out to %.1f blocks, health %.1f -> %.1f%n",
					mob == null ? "?" : mob.getType().toShortString(), Math.hypot(was[0] - x, was[1] - 0.5), was[1] > 0.5 ? "in front" : "behind",
					farthest.getOrDefault(entry.getKey(), 0.0), was[2], mob instanceof net.minecraft.world.entity.LivingEntity living ? living.getHealth() : 0.0F);
			}
		});
		vanish(server, "@e[tag=nanoblast]");
		context.runOnClient(client -> setHud(client, false));
		FixedCamera.active = false;
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ the superhero landing

	private static final int LAND_X = -780;

	/** Where each mob with this tag is (x, z, y, health), by its UUID. */
	private static java.util.Map<java.util.UUID, double[]> mobsAt(final net.minecraft.server.MinecraftServer s, final String tag) {
		final java.util.Map<java.util.UUID, double[]> out = new java.util.LinkedHashMap<>();
		s.overworld().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			new net.minecraft.world.phys.AABB(LAND_X - 30, GROUND - 5, -30, LAND_X + 30, GROUND + 20, 30), m -> m.entityTags().contains(tag))
			.forEach(m -> out.put(m.getUUID(), new double[] {m.getX(), m.getZ(), m.getY(), m.getHealth()}));
		return out;
	}

	/**
	 * The superhero landing: fall 14 blocks holding crouch, next to three zombies, a cow and a villager. You take no
	 * damage; everything near is thrown back (the zombies are hurt, the cow and villager aren't); your legs burst out
	 * across the ground and come back. Without crouch it's the cushion's splash; a short fall with crouch is just a fall.
	 */
	private static void landing(final ClientGameTestContext context, final TestServerContext server) {
		final double x = LAND_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 0");
		context.waitTicks(40);
		server.runCommand("fill " + (LAND_X - 16) + " " + GROUND + " -16 " + (LAND_X + 16) + " " + (GROUND + 20) + " 16 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set noon");
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});

		// 1. a big fall, holding crouch
		FixedCamera.set(x + 4.6, GROUND + 2.2, -4.6, 45.0F, 10.0F);
		// (they stand still until you're nearly down, so they're where they were put when you land)
		server.runCommand("summon minecraft:zombie " + (x + 1.8) + " " + GROUND + " 0.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoslam\"]," + HELMET + "}");
		server.runCommand("summon minecraft:zombie " + (x - 3.0) + " " + GROUND + " 1.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoslam\"]," + HELMET + "}");
		server.runCommand("summon minecraft:zombie " + (x + 0.5) + " " + GROUND + " -4.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoslam\"]," + HELMET + "}");
		server.runCommand("summon minecraft:cow " + (x - 1.0) + " " + GROUND + " -2.0 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoslam\"]}");
		server.runCommand("summon minecraft:sheep " + (x + 2.5) + " " + GROUND + " 3.0 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoslam\"]}");
		server.runCommand("summon minecraft:zombie " + (x + 9.0) + " " + GROUND + " 0.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"nanoslamfar\"]," + HELMET + "}");
		context.waitTicks(4);
		final float[] health = {0.0F, 0.0F};
		server.runOnServer(s -> health[0] = s.getPlayerList().getPlayers().getFirst().getHealth());
		context.getInput().holdKey(options -> options.keyShift);
		server.runCommand("tp @a " + x + " " + (GROUND + 14) + " 0.5 180 30");
		final java.util.Map<java.util.UUID, double[]> atLanding = new java.util.HashMap<>();
		final java.util.Map<java.util.UUID, double[]> farthest = new java.util.HashMap<>();
		final int[] landedAt = {-1};
		for (int frame = 0; frame < 34; frame++) {
			snap(context, String.format("clip-land-%02d", frame));
			context.waitTick();
			if (landedAt[0] >= 0 && frame == landedAt[0] + 8) {
				// stand up again (holding crouch still for long would blend you in)
				context.getInput().releaseKey(options -> options.keyShift);
			}
			final int f = frame;
			context.runOnClient(client -> {
				if (client.player != null) {
					System.out.printf("[nanotech-test] landing:     frame %d: you're at y=%.2f, landing pose %.2f%n", f, client.player.getY() - GROUND,
						com.jaymospowers.client.power.nanite.look.LandingLook.of(client.player.getId(), false).amount());
				}
			});
			server.runOnServer(s -> {
				final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				if (landedAt[0] < 0 && !p.onGround() && p.getY() < GROUND + 5.0 && atLanding.isEmpty()) {
					// nearly down: where everything is, and the mobs wake up
					atLanding.putAll(mobsAt(s, "nanoslam"));
					atLanding.putAll(mobsAt(s, "nanoslamfar"));
					s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "execute as @e[tag=nanoslam] run data merge entity @s {NoAI:0b}");
					s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), "execute as @e[tag=nanoslamfar] run data merge entity @s {NoAI:0b}");
				}
				if (landedAt[0] < 0 && p.onGround() && f > 1) {
					landedAt[0] = f;
				}
				if (landedAt[0] >= 0) {
					// how far out each one got, how high, and its health now
					mobsAt(s, "nanoslam").forEach((id, at) -> {
						final double[] most = farthest.computeIfAbsent(id, k -> new double[] {0.0, -1.0E9, 0.0});
						most[0] = Math.max(most[0], Math.hypot(at[0] - x, at[1] - 0.5));
						most[1] = Math.max(most[1], at[2]);
						most[2] = at[3];
					});
				}
			});
		}
		context.getInput().releaseKey(options -> options.keyShift);
		server.runOnServer(s -> {
			health[1] = s.getPlayerList().getPlayers().getFirst().getHealth();
			System.out.printf("[nanotech-test] landing: fell 14 blocks holding crouch: landed at frame %d, health %.1f -> %.1f%n", landedAt[0], health[0], health[1]);
			final java.util.Map<java.util.UUID, double[]> now = mobsAt(s, "nanoslam");
			now.putAll(mobsAt(s, "nanoslamfar"));
			for (java.util.Map.Entry<java.util.UUID, double[]> entry : atLanding.entrySet()) {
				final net.minecraft.world.entity.Entity mob = s.overworld().getEntity(entry.getKey());
				final double[] before = entry.getValue();
				final double[] after = now.getOrDefault(entry.getKey(), before);
				final double[] most = farthest.getOrDefault(entry.getKey(), new double[] {Math.hypot(after[0] - x, after[1] - 0.5), after[2], after[3]});
				System.out.printf("[nanotech-test] landing:   %s %.1f blocks away when you landed: got out to %.1f blocks, up to %.2f blocks off the ground, health %.1f -> %.1f%n",
					mob == null ? "?" : mob.getType().toShortString(), Math.hypot(before[0] - x, before[1] - 0.5), most[0], Math.max(0.0, most[1] - GROUND),
					before[3], after[3]);
			}
		});
		vanish(server, "@e[tag=nanoslam]");
		vanish(server, "@e[tag=nanoslamfar]");
		context.waitTicks(10);
		snap(context, "landing-after");

		// 2. the same fall without crouch: the cushion's splash, no shockwave
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(5);
		server.runCommand("tp @a " + x + " " + (GROUND + 14) + " 0.5 180 30");
		for (int frame = 0; frame < 16; frame++) {
			snap(context, String.format("clip-land-cushion-%02d", frame));
			context.waitTick();
		}
		server.runOnServer(s -> System.out.printf("[nanotech-test] landing: fell 14 blocks without crouch: form %s, health %.1f%n",
			NanoAttachments.get(s.getPlayerList().getPlayers().getFirst()).form(), s.getPlayerList().getPlayers().getFirst().getHealth()));
		context.waitTicks(30);

		// 3. a short fall holding crouch: just a fall
		server.runCommand("summon minecraft:zombie " + (x + 1.5) + " " + GROUND + " 0.5 {PersistenceRequired:1b,Tags:[\"nanoslam\"]," + HELMET + "}");
		context.getInput().holdKey(options -> options.keyShift);
		server.runCommand("tp @a " + x + " " + (GROUND + 3) + " 0.5 180 30");
		context.waitTicks(14);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(16);
		server.runOnServer(s -> mobsAt(s, "nanoslam").values().forEach(at -> System.out.printf(
			"[nanotech-test] landing: fell 3 blocks holding crouch: the zombie next to you is %.1f blocks away, health %.1f%n",
			Math.hypot(at[0] - x, at[1] - 0.5), at[3])));
		vanish(server, "@e[tag=nanoslam]");
		context.waitTicks(15);

		// 4. the pose up close: from the side, then the front
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		FixedCamera.set(x + 3.2, GROUND + 0.9, 0.5, 90.0F, 6.0F);
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		server.runCommand("tp @a " + x + " " + (GROUND + 12) + " 0.5 180 0");
		// wait to be in the air, then down again
		final int[] phase = {0};
		for (int t = 0; t < 80 && phase[0] < 2; t++) {
			context.waitTick();
			server.runOnServer(s -> {
				final boolean ground = s.getPlayerList().getPlayers().getFirst().onGround();
				if (phase[0] == 0 && !ground) {
					phase[0] = 1;
				} else if (phase[0] == 1 && ground) {
					phase[0] = 2;
				}
			});
		}
		for (int t = 0; t < 4; t++) {
			final int tick = t;
			context.runOnClient(client -> System.out.printf("[nanotech-test] landing:     close-up tick %d: y=%.2f %s%n", tick,
				client.player.getY() - GROUND, com.jaymospowers.client.power.nanite.cloud.CloudRegistry.describe(client.player.getId())));
			if (t == 1) {
				snap(context, "landing-pose-burst");
			} else {
				context.waitTick();
			}
		}
		context.waitTicks(9);
		snap(context, "landing-pose-side");
		FixedCamera.set(x, GROUND + 0.9, 0.5 - 3.2, 0.0F, 6.0F);
		context.waitTicks(1);
		snap(context, "landing-pose-front");
		FixedCamera.set(x + 2.3, GROUND + 0.9, 0.5 - 2.3, 45.0F, 6.0F);
		context.waitTicks(1);
		snap(context, "landing-pose-corner");
		context.waitTicks(2);
		snap(context, "landing-pose-look-up");
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(30);

		// 5. in first person: the view dips as you land
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.getInput().holdKey(options -> options.keyShift);
		server.runCommand("tp @a " + x + " " + (GROUND + 10) + " 0.5 0 10");
		final double[] lowest = {0.0, 0.0};
		for (int t = 0; t < 40; t++) {
			context.waitTick();
			context.runOnClient(client -> {
				if (client.player == null) {
					return;
				}
				if (!client.player.onGround() && client.player.getY() < GROUND + 8.0) {
					// falling (so the teleport up is behind us)
					lowest[0] = 1.0;
				} else if (lowest[0] > 0.0 && client.player.onGround()) {
					final double dip = client.player.getEyePosition().y - client.gameRenderer.mainCamera().position().y;
					lowest[1] = Math.max(lowest[1], dip);
				}
			});
			if (t == 22) {
				snap(context, "landing-first-person");
			}
		}
		context.getInput().releaseKey(options -> options.keyShift);
		System.out.printf("[nanotech-test] landing: in first person the view dipped by up to %.2f blocks%n", lowest[1]);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ the chameleon

	private static final int CHAM_X = -700;

	static void lookFrom(final double[] view) {
		FixedCamera.set(view[0], view[1], view[2], (float) view[3], (float) view[4]);
	}

	private static void logBlend(final TestServerContext server, final String what) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> System.out.printf(
			"[nanotech-test] chameleon: %s: blending=%s form=%s crouching=%s health %.1f at x=%.2f z=%.2f%n", what, NanoAttachments.get(p).blending(),
			NanoAttachments.get(p).form(), p.isShiftKeyDown(), p.getHealth(), p.getX() - CHAM_X, p.getZ())));
	}

	/**
	 * The chameleon: crouch and hold still, and the cubes take on what's behind them (seen from three sides, a colorful
	 * wall, the ground and the sky behind). A zombie far away loses you, even one already coming for you; one close by
	 * doesn't. Moving brings you back; crouching while building never starts it.
	 */
	private static void chameleon(final ClientGameTestContext context, final TestServerContext server) {
		final double x = CHAM_X + 0.5;
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 0");
		context.waitTicks(40);
		server.runCommand("fill " + (CHAM_X - 16) + " " + GROUND + " -24 " + (CHAM_X + 16) + " " + (GROUND + 10) + " 16 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("effect clear @a");
		server.runCommand("clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("difficulty normal");
		server.runCommand("time set noon");
		// a colorful wall behind you: bricks, planks, gold, red and blue wool, a glass window
		server.runCommand("fill " + (CHAM_X - 3) + " " + GROUND + " 3 " + (CHAM_X + 3) + " " + (GROUND + 3) + " 3 minecraft:bricks");
		server.runCommand("fill " + (CHAM_X - 3) + " " + GROUND + " 3 " + (CHAM_X - 1) + " " + (GROUND + 1) + " 3 minecraft:oak_planks");
		server.runCommand("fill " + (CHAM_X + 1) + " " + GROUND + " 3 " + (CHAM_X + 3) + " " + (GROUND + 1) + " 3 minecraft:red_wool");
		server.runCommand("fill " + CHAM_X + " " + (GROUND + 2) + " 3 " + CHAM_X + " " + (GROUND + 3) + " 3 minecraft:gold_block");
		server.runCommand("fill " + (CHAM_X - 2) + " " + (GROUND + 2) + " 3 " + (CHAM_X - 1) + " " + (GROUND + 3) + " 3 minecraft:glass");
		server.runCommand("fill " + (CHAM_X + 1) + " " + (GROUND + 2) + " 3 " + (CHAM_X + 2) + " " + (GROUND + 3) + " 3 minecraft:blue_wool");
		context.runOnClient(client -> {
			setHud(client, false);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});

		// where the camera looks from: in front, front left, the side, above and below
		final double[][] views = {
			{x, GROUND + 1.1, -4.0, 0.0, 3.0},
			{x - 2.2, GROUND + 0.9, -2.6, -35.0, 2.0},
			{x + 4.0, GROUND + 1.0, 0.5, 90.0, 2.0},
			{x, GROUND + 5.0, -2.0, 0.0, 60.0},
			{x - 0.4, GROUND + 0.3, -3.0, 0.0, -18.0}
		};
		final String[] names = {"front", "front-left", "side", "above", "below"};

		// 1. the scene with nobody in it, then you crouching in it (not still for long yet), then blended in, from each
		// spot (so the pictures can be compared: how much of you still shows)
		server.runCommand("tp @a " + (x + 30.0) + " " + GROUND + " 0.5 180 0");
		context.waitTicks(30);
		for (int v = 0; v < views.length; v++) {
			lookFrom(views[v]);
			context.waitTicks(3);
			snap(context, "cham-empty-" + names[v]);
		}
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 0");
		lookFrom(views[0]);
		context.waitTicks(20);
		snap(context, "chameleon-before");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(5);
		for (int v = 0; v < views.length; v++) {
			lookFrom(views[v]);
			context.waitTicks(2);
			snap(context, "cham-normal-" + names[v]);
		}
		lookFrom(views[0]);
		for (int frame = 0; frame < 40; frame++) {
			snap(context, String.format("clip-cham-in-%02d", frame));
			context.waitTick();
		}
		context.waitTicks(5);
		logBlend(server, "after crouching still for 3 seconds");
		for (int v = 0; v < views.length; v++) {
			lookFrom(views[v]);
			context.waitTicks(3);
			snap(context, "cham-blended-" + names[v]);
		}

		// walking round you: the colors keep up with the camera
		context.runOnClient(client -> System.out.printf("[nanotech-test] chameleon: before walking round: %s%n", ChameleonLook.stats()));
		for (int frame = 0; frame < 48; frame++) {
			final double angle = Math.toRadians(-70.0 + 140.0 * frame / 47.0);
			FixedCamera.set(x + 3.6 * Math.sin(angle), GROUND + 1.1, 0.5 - 3.6 * Math.cos(angle), (float) Math.toDegrees(angle), 5.0F);
			context.waitTick();
			snap(context, String.format("clip-cham-orbit-%02d", frame));
		}
		context.runOnClient(client -> System.out.printf("[nanotech-test] chameleon: walking round (48 frames): %s%n", ChameleonLook.stats()));
		FixedCamera.active = false;

		// 2. a zombie far away doesn't notice you; one close by does
		FixedCamera.set(x + 5.0, GROUND + 3.0, -6.0, 40.0F, 18.0F);
		server.runCommand("summon minecraft:zombie " + (x + 10.0) + " " + GROUND + " -6.5 {PersistenceRequired:1b,Tags:[\"nanofar\"]," + HELMET + "}");
		watchTargets(context, server, "a zombie 12 blocks away, while you blend in", "nanofar", 100, null);
		logBlend(server, "with a zombie 12 blocks away");
		vanish(server, "@e[tag=nanofar]");
		FixedCamera.set(x + 4.5, GROUND + 2.2, -4.0, 45.0F, 12.0F);
		server.runCommand("summon minecraft:zombie " + (x + 2.5) + " " + GROUND + " -0.5 {PersistenceRequired:1b,Tags:[\"nanonear\"]," + HELMET + "}");
		watchTargets(context, server, "a zombie 3 blocks away, while you blend in", "nanonear", 40, "clip-cham-near");
		logBlend(server, "with a zombie 3 blocks away");
		vanish(server, "@e[tag=nanonear]");
		context.getInput().releaseKey(options -> options.keyShift);
		server.runCommand("effect give @a minecraft:instant_health 1 5 true");
		context.waitTicks(10);

		// 3. a zombie already coming for you from far away loses you when you blend in (filmed from the side)
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 0");
		FixedCamera.set(x + 9.0, GROUND + 2.5, -9.0, 0.0F, 8.0F);
		server.runCommand("summon minecraft:zombie " + (x + 20.0) + " " + GROUND + " 0.5 {PersistenceRequired:1b,Tags:[\"nanochase\"]," + HELMET + "}");
		// wait for it to notice you
		final int[] noticedAfter = {-1};
		for (int t = 0; t < 120 && noticedAfter[0] < 0; t++) {
			context.waitTick();
			final int tick = t;
			server.runOnServer(s -> {
				final net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				if (!s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(40.0),
					m -> m.entityTags().contains("nanochase") && m.getTarget() == p).isEmpty()) {
					noticedAfter[0] = tick;
				}
			});
		}
		final Runnable howFar = () -> server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
			new net.minecraft.world.phys.AABB(CHAM_X - 40, GROUND - 5, -40, CHAM_X + 40, GROUND + 10, 40), m -> m.entityTags().contains("nanochase"))
			.forEach(m -> System.out.printf("[nanotech-test] chameleon:   the zombie is %.1f blocks away%n", m.distanceTo(s.getPlayerList().getPlayers().getFirst()))));
		server.runOnServer(s -> System.out.printf("[nanotech-test] chameleon: the zombie 20 blocks away noticed you after %d ticks%n", noticedAfter[0]));
		howFar.run();
		watchTargets(context, server, "a zombie coming for you from 20 blocks away, before you blend in", "nanochase", 16, "clip-cham-chase-a");
		howFar.run();
		context.getInput().holdKey(options -> options.keyShift);
		for (int frame = 0; frame < 12; frame++) {
			snap(context, String.format("clip-cham-chase-b-%02d", frame));
			context.waitTick();
		}
		logBlend(server, "blended in while a zombie came");
		howFar.run();
		watchTargets(context, server, "the zombie that was coming, once you've blended in", "nanochase", 80, "clip-cham-chase-c");
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(CHAM_X - 40, GROUND - 5, -40,
			CHAM_X + 40, GROUND + 10, 40), m -> m.entityTags().contains("nanochase")).forEach(m -> System.out.printf(
			"[nanotech-test] chameleon: the zombie that lost you ended %.1f blocks away%n", m.distanceTo(s.getPlayerList().getPlayers().getFirst()))));
		vanish(server, "@e[tag=nanochase]");

		// 4. moving brings you back into view
		FixedCamera.set(x, GROUND + 1.1, -4.0, 0.0F, 3.0F);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyShift);
		context.getInput().holdKeyFor(options -> options.keyLeft, 6);
		for (int frame = 0; frame < 12; frame++) {
			snap(context, String.format("clip-cham-out-%02d", frame));
			context.waitTick();
		}
		logBlend(server, "after standing up and stepping aside");

		// 5. crouching while building (placing a block now and then) never blends you in
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 60");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:cobblestone 64");
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		boolean[] ever = {false};
		int[] placed = {0};
		for (int i = 0; i < 8; i++) {
			context.getInput().pressKey(options -> options.keyUse);
			for (int t = 0; t < 12; t++) {
				context.waitTick();
				server.runOnServer(s -> ever[0] |= NanoAttachments.get(s.getPlayerList().getPlayers().getFirst()).blending());
			}
			// the block goes again, so the next one goes in the same place
			server.runOnServer(s -> {
				final net.minecraft.core.BlockPos spot = new net.minecraft.core.BlockPos(CHAM_X, GROUND, -1);
				if (!s.overworld().getBlockState(spot).isAir()) {
					placed[0]++;
					s.overworld().setBlockAndUpdate(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
				}
			});
		}
		context.getInput().releaseKey(options -> options.keyShift);
		server.runOnServer(s -> System.out.printf("[nanotech-test] chameleon: crouched for 5 s placing a block every 0.6 s (%d placed): blended in at any point: %s%n",
			placed[0], ever[0]));
		server.runCommand("clear @a");

		// 6. at dusk
		server.runCommand("time set 12800");
		server.runCommand("tp @a " + x + " " + GROUND + " 0.5 180 0");
		FixedCamera.set(x, GROUND + 1.1, -4.0, 0.0F, 3.0F);
		context.waitTicks(10);
		snap(context, "chameleon-dusk-before");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(60);
		snap(context, "chameleon-dusk");
		context.getInput().releaseKey(options -> options.keyShift);
		server.runCommand("time set noon");

		FixedCamera.active = false;
		context.waitTicks(10);
	}

	// ------------------------------------------------------------------ form labels and /nano help

	private static final int LABELS_X = -120;

	/**
	 * With the HUD on: changing form puts the form's name above the hotbar for a moment, and changing back clears
	 * it (but never someone else's message). Then /nano help lists how to get into every form.
	 */
	private static void labels(final ClientGameTestContext context, final TestServerContext server) {
		setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("tp @a " + (LABELS_X + 0.5) + " " + GROUND + " 0.5 0 0");
		context.runOnClient(client -> {
			setHud(client, true);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		context.waitTicks(20);
		setFormEverywhere(server, NanoForm.SWARM);
		context.waitTicks(8);
		context.runOnClient(client -> System.out.printf("[nanotech-test] label after changing into the swarm: \"%s\"%n", overlay(client)));
		context.takeScreenshot("80-label-swarm");
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(4);
		context.runOnClient(client -> System.out.printf("[nanotech-test] label after changing back: \"%s\"%n", overlay(client)));
		context.takeScreenshot("80b-label-cube-form");
		// with labels off, changing form leaves the message alone
		context.waitTicks(60);
		context.runOnClient(client -> {
			NanoSettings.labels = false;
			client.gui.hud.setOverlayMessage(Component.literal("Someone else's message"), false);
		});
		setFormEverywhere(server, NanoForm.SWARM);
		context.waitTicks(4);
		context.runOnClient(client -> System.out.printf("[nanotech-test] labels off, changed into the swarm: \"%s\"%n", overlay(client)));
		setFormEverywhere(server, NanoForm.HUMAN);
		context.waitTicks(4);
		context.runOnClient(client -> NanoSettings.labels = true);
		context.waitTicks(60);
		// the controls for every form, in chat: typed the way a player would
		context.getInput().pressKey(options -> options.keyChat);
		context.waitTicks(3);
		context.getInput().typeChars("/nano help");
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN);
		context.waitTicks(5);
		context.takeScreenshot("81-nano-help");
		// chat open again, pointing at the bridge line shows more about it
		context.getInput().pressKey(options -> options.keyChat);
		context.waitTicks(3);
		context.getInput().setCursorPos(150, 587);
		context.waitTicks(3);
		context.takeScreenshot("82-nano-help-more");
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		context.runOnClient(client -> setHud(client, false));
	}

	private static String overlay(final Minecraft client) {
		final Component message = ((HudAccessor) client.gui.hud).nanotech$getOverlayMessage();
		return message == null ? "" : message.getString();
	}

	static void setFormEverywhere(final TestServerContext server, final NanoForm form) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(player ->
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(form))));
	}

	static void snap(final ClientGameTestContext context, final String name) {
		context.takeScreenshot(name);
		context.runOnClient(client -> System.out.println("[nanotech-frame] " + name + " " + client.level.getGameTime()));
		if (++snaps % 50 == 0) {
			memory(name);
		}
	}

	private static int snaps;

	/** How much memory the game is using: the Java heap, buffers outside it, and all of it as the system sees it (MB). */
	static void memory(final String when) {
		final Runtime runtime = Runtime.getRuntime();
		long direct = 0L;
		for (java.lang.management.BufferPoolMXBean pool : java.lang.management.ManagementFactory.getPlatformMXBeans(
			java.lang.management.BufferPoolMXBean.class)) {
			direct += pool.getMemoryUsed();
		}
		String rss = "?";
		try {
			for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of("/proc/self/status"))) {
				if (line.startsWith("VmRSS:")) {
					rss = String.valueOf(Long.parseLong(line.replaceAll("[^0-9]", "")) / 1024L);
				}
			}
		} catch (java.io.IOException | RuntimeException e) {
			// (not on Linux)
		}
		System.out.printf("[nanotech-mem] %s: heap %d of %d MB (max %d), buffers %d MB, whole game %s MB%n", when,
			(runtime.totalMemory() - runtime.freeMemory()) >> 20, runtime.totalMemory() >> 20, runtime.maxMemory() >> 20, direct >> 20, rss);
	}

	static void report(final ClientGameTestContext context, final String when) {
		context.runOnClient(client -> System.out.println("[nanotech-test] " + when + ": form="
			+ NanoAttachments.get(client.player).form() + " pos=" + client.player.position()
			+ " health=" + client.player.getHealth()));
	}

	/**
	 * The mod in other languages (NANOTECH_ONLY=lang, not in the full run): for each one, the power wheel, the powers
	 * screen, the glider's control hints and /nano help, and whether any of the mod's words came out as a raw key.
	 */
	private static void lang(final ClientGameTestContext context, final TestServerContext server) {
		context.runOnClient(client -> setHud(client, true));
		final String[] codes = System.getenv().getOrDefault("NANOTECH_LANGS", "es_es pt_br de_de fr_fr ru_ru zh_cn").trim().split("\\s+");
		for (String code : java.util.stream.Stream.concat(java.util.Arrays.stream(codes), java.util.stream.Stream.of("en_us")).toList()) {
			context.runOnClient(client -> {
				client.options.languageCode = code;
				client.getLanguageManager().setSelected(code);
				client.reloadResourcePacks();
			});
			context.waitTicks(5);
			context.waitFor(client -> client.gui.overlay() == null, 2400);
			context.waitTicks(20);
			final String title = context.computeOnClient(client -> net.minecraft.locale.Language.getInstance().getOrDefault("jaymosnanites.wheel.title", "(missing)"));
			System.out.println("[nanotech-test] lang " + code + ": wheel title \"" + title + "\", guide: "
				+ context.computeOnClient(client -> com.jaymospowers.client.power.nanite.PowerGuide.powers().get(0).name() + " / " + com.jaymospowers.client.power.nanite.PowerGuide.powers().get(0).how()));
			if ("en_us".equals(code)) {
				break;
			}
			// the power wheel
			context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
			context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
			context.waitTicks(8);
			context.takeScreenshot("lang-" + code + "-1-wheel");
			context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
			context.waitTicks(3);
			if (context.computeOnClient(client -> client.gui.screen() != null)) {
				context.runOnClient(client -> client.gui.setScreen(null));
				context.waitTicks(2);
			}
			// the powers screen
			context.runOnClient(client -> client.gui.setScreen(new com.jaymospowers.client.power.nanite.NanoScreen(null)));
			context.waitTicks(8);
			context.takeScreenshot("lang-" + code + "-2-screen");
			// every button on the powers screen whose words are wider than the button (they would scroll)
			final String tooWide = context.computeOnClient(client -> {
				final java.util.List<String> wide = new java.util.ArrayList<>();
				final java.util.ArrayDeque<net.minecraft.client.gui.components.events.GuiEventListener> todo = new java.util.ArrayDeque<>(client.gui.screen().children());
				int seen = 0;
				while (!todo.isEmpty()) {
					final net.minecraft.client.gui.components.events.GuiEventListener next = todo.pop();
					if (next instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
						seen++;
						final int words = client.font.width(widget.getMessage());
						if (words > widget.getWidth() - 8) {
							wide.add("\"" + widget.getMessage().getString() + "\" " + words + "/" + (widget.getWidth() - 8));
						}
					}
					if (next instanceof net.minecraft.client.gui.components.events.ContainerEventHandler container) {
						todo.addAll(container.children());
					}
				}
				return seen + " buttons, too wide: " + (wide.isEmpty() ? "none" : String.join(", ", wide));
			});
			System.out.println("[nanotech-test] lang " + code + " screen: " + tooWide);
			// the suit color buttons, with every color they can show (the widest names decide)
			System.out.println("[nanotech-test] lang " + code + " suit colors: " + context.computeOnClient(client -> {
				int widest = 0;
				String which = "";
				for (int i = 0; i < com.jaymospowers.power.nanite.form.SuitColors.COUNT; i++) {
					final net.minecraft.world.item.DyeColor dye = com.jaymospowers.power.nanite.form.SuitColors.dye(i);
					for (boolean plates : new boolean[] {true, false}) {
						final net.minecraft.network.chat.Component word = dye != null
							? net.minecraft.network.chat.Component.translatable("color.minecraft." + dye.getName())
							: plates ? com.jaymospowers.power.nanite.Txt.t("screen.suit_color.graphite", "Graphite") : com.jaymospowers.power.nanite.Txt.t("screen.suit_color.nanite_cyan", "Nanite cyan");
						final net.minecraft.network.chat.Component label = net.minecraft.network.chat.CommonComponents.optionNameValue(
							plates ? com.jaymospowers.power.nanite.Txt.t("screen.suit_plates", "Plates") : com.jaymospowers.power.nanite.Txt.t("screen.suit_lights", "Lights"),
							net.minecraft.network.chat.Component.literal("■ ").append(word));
						final int width = client.font.width(label);
						if (width > widest) {
							widest = width;
							which = label.getString();
						}
					}
				}
				return "widest \"" + which + "\" " + widest + " (a button fits 142)";
			}));
			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTicks(3);
			// /nano help in chat
			context.runOnClient(client -> client.player.connection.sendCommand("nano help"));
			context.waitTicks(6);
			context.takeScreenshot("lang-" + code + "-3-help");
			// the glider, with its control hints
			final net.minecraft.world.phys.Vec3 at = context.computeOnClient(client -> client.player.position());
			context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
			server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", at.x, at.y + 30.0, at.z));
			context.waitTicks(3);
			jumpOnceFalling(context);
			context.waitTicks(14);
			System.out.println("[nanotech-test] lang " + code + " glider: " + formNow(server) + ", "
				+ context.computeOnClient(client -> String.format(Locale.ROOT, "%.1f blocks above where it started", client.player.getY() - at.y)));
			context.takeScreenshot("lang-" + code + "-4-glider");
			server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", at.x, at.y, at.z));
			context.waitTicks(30);
		}
	}

	static void setHud(final Minecraft client, final boolean visible) {
		if (client.gui.hud.isHidden() == visible) {
			client.gui.hud.toggle();
		}
	}
}
