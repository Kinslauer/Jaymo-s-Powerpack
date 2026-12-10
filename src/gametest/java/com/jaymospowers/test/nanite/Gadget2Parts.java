package com.jaymospowers.test.nanite;

import java.util.Locale;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.GlowNanitesBlock;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The second set of nanite gadgets: Glow Nanites (NANOTECH_ONLY=glow), the Nanite Digger (digger), the trackers
 * (tracker), the Nanite Brush (brush) and the recall vials (recall).
 */
@SuppressWarnings("UnstableApiUsage")
final class Gadget2Parts {
	private Gadget2Parts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;

	static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	static void look(final ClientGameTestContext context, final double x, final double y, final double z) {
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
		context.waitTicks(3);
	}

	static void recipes(final TestServerContext server, final String part, final String... names) {
		server.runOnServer(s -> {
			for (String name : names) {
				final String[] split = name.split("/");
				final boolean recipe = s.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,
					net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymosnanites", split[1]))).isPresent();
				final boolean unlock = s.getAdvancements().get(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymosnanites",
					"recipes/" + name)) != null;
				System.out.printf("[nanotech-test] %s: %s recipe loaded: %s, its unlock: %s%n", part, split[1], recipe, unlock);
			}
		});
	}

	/** What's at a spot, plainly. */
	static String at(final TestServerContext server, final BlockPos pos) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final BlockState state = s.overworld().getBlockState(pos);
			out[0] = state.getBlock().getName().getString();
		});
		return out[0];
	}

	static int count(final TestServerContext server, final net.minecraft.world.item.Item item) {
		final int[] n = {0};
		server.runOnServer(s -> n[0] = player(s).getInventory().countItem(item));
		return n[0];
	}

	// ---------------------------------------------------------------- Glow Nanites

	private static final int GLOW_X = -8300;

	/** A closed stone room around (rx, 3..9), its light on the back wall (z 9) at eye height. */
	private static void room(final TestServerContext server, final int rx, final String light) {
		server.runCommand("fill " + (rx - 4) + " " + (GROUND - 1) + " 2 " + (rx + 4) + " " + (GROUND + 5) + " 10 minecraft:stone_bricks");
		server.runCommand("fill " + (rx - 3) + " " + GROUND + " 3 " + (rx + 3) + " " + (GROUND + 4) + " 9 minecraft:air");
		server.runCommand("fill " + (rx - 3) + " " + (GROUND - 1) + " 3 " + (rx + 3) + " " + (GROUND - 1) + " 9 minecraft:oak_planks");
		server.runCommand("fill " + (rx - 3) + " " + GROUND + " 10 " + (rx + 3) + " " + (GROUND + 4) + " 10 minecraft:smooth_quartz");
		server.runCommand("fill " + (rx - 3) + " " + GROUND + " 9 " + (rx + 3) + " " + (GROUND + 4) + " 9 minecraft:air");
		server.runCommand("setblock " + (rx + 2) + " " + GROUND + " 8 minecraft:white_wool");
		server.runCommand("setblock " + (rx - 2) + " " + GROUND + " 8 minecraft:cobblestone");
		server.runCommand("setblock " + rx + " " + (GROUND + 2) + " 9 " + light);
	}

	private static String light(final TestServerContext server, final BlockPos pos) {
		final String[] out = {""};
		server.runOnServer(s -> out[0] = "light " + s.overworld().getBrightness(LightLayer.BLOCK, pos));
		return out[0];
	}

	static void glow(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", GLOW_X + 0.5, GROUND, -4.5));
		context.waitTicks(30);
		server.runCommand("fill " + (GLOW_X - 24) + " " + (GROUND - 4) + " -10 " + (GLOW_X + 24) + " " + (GROUND - 1) + " 24 minecraft:grass_block");
		server.runCommand("fill " + (GLOW_X - 24) + " " + GROUND + " -10 " + (GLOW_X + 24) + " " + (GROUND + 10) + " 24 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("time set midnight");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, false);
		});
		recipes(server, "glow", "misc/glow_nanites", "misc/glow_nanites_from_glow_ink");

		// two rooms the same: one lit by a torch, one by Glow Nanites, both on the back wall at eye height
		final int torchRoom = GLOW_X - 12;
		final int glowRoom = GLOW_X + 12;
		room(server, torchRoom, "minecraft:wall_torch[facing=north]");
		room(server, glowRoom, "jaymosnanites:glow_nanites[south=true]");
		context.waitTicks(40);
		System.out.printf("[nanotech-test] glow: two blocks out from each: torch %s, glow nanites %s; at the patch %s%n",
			light(server, new BlockPos(torchRoom, GROUND + 2, 7)), light(server, new BlockPos(glowRoom, GROUND + 2, 7)),
			light(server, new BlockPos(glowRoom, GROUND + 2, 9)));
		System.out.printf("[nanotech-test] glow: across the room (6 blocks): torch %s, glow nanites %s%n",
			light(server, new BlockPos(torchRoom, GROUND, 3)), light(server, new BlockPos(glowRoom, GROUND, 3)));
		context.runOnClient(client -> {
			System.out.printf("[nanotech-test] glow: faces given the cool light: %d%n", com.jaymospowers.client.power.nanite.gadget.CoolLight.faceCount());
			System.out.printf("[nanotech-test] glow: the wall behind it: %s%n", com.jaymospowers.client.power.nanite.gadget.CoolLight.describe(glowRoom, GROUND + 2, 10));
			System.out.printf("[nanotech-test] glow: the wall low down: %s%n", com.jaymospowers.client.power.nanite.gadget.CoolLight.describe(glowRoom - 2, GROUND, 10));
			System.out.printf("[nanotech-test] glow: the wool: %s%n", com.jaymospowers.client.power.nanite.gadget.CoolLight.describe(glowRoom + 2, GROUND, 8));
			System.out.printf("[nanotech-test] glow: the side wall: %s%n", com.jaymospowers.client.power.nanite.gadget.CoolLight.describe(glowRoom - 4, GROUND + 1, 6));
		});
		ActionScreenshots.lookFrom(torchRoom + 0.5, GROUND + 1.9, 3.3, torchRoom + 0.5, GROUND + 1.4, 9.5);
		context.waitTicks(5);
		ActionScreenshots.snap(context, "glow-torch-room");
		ActionScreenshots.lookFrom(glowRoom + 0.5, GROUND + 1.9, 3.3, glowRoom + 0.5, GROUND + 1.4, 9.5);
		context.waitTicks(5);
		ActionScreenshots.snap(context, "glow-nanite-room");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.gadget.CoolLight.enabled = false);
		context.waitTicks(2);
		ActionScreenshots.snap(context, "glow-nanite-room-plain");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.gadget.CoolLight.enabled = true);
		// close up on the patch
		ActionScreenshots.lookFrom(glowRoom + 1.8, GROUND + 2.2, 7.2, glowRoom + 0.5, GROUND + 2.5, 9.9);
		context.waitTicks(3);
		ActionScreenshots.snap(context, "glow-patch-close");
		FixedCamera.active = false;

		// dimming: right-click it with an empty hand
		final BlockPos patch = new BlockPos(glowRoom, GROUND + 2, 9);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", glowRoom + 0.5, GROUND, 6.5));
		context.waitTicks(10);
		for (int press = 0; press < 4; press++) {
			look(context, glowRoom + 0.5, GROUND + 2.5, 9.9);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(6);
			final int[] level = {-1};
			server.runOnServer(s -> {
				final BlockState state = s.overworld().getBlockState(patch);
				level[0] = state.hasProperty(GlowNanitesBlock.LEVEL) ? state.getValue(GlowNanitesBlock.LEVEL) : -1;
			});
			System.out.printf("[nanotech-test] glow: right-clicked it (%d): level %d, %s, message \"%s\"%n", press + 1, level[0],
				light(server, patch), ActionScreenshots.overlayNow(context));
			if (press == 1) {
				ActionScreenshots.snap(context, "glow-dim");
			}
		}

		// holding a block instead: right-clicking it puts the block in front of the patch (no dimming, no wiping it out)
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:cobblestone 4");
		context.waitTicks(3);
		look(context, glowRoom + 0.5, GROUND + 2.5, 9.9);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		final int[] kept = {-1};
		server.runOnServer(s -> {
			final BlockState state = s.overworld().getBlockState(patch);
			kept[0] = state.hasProperty(GlowNanitesBlock.LEVEL) ? state.getValue(GlowNanitesBlock.LEVEL) : -1;
		});
		System.out.printf("[nanotech-test] glow: right-clicked it holding cobblestone: there now %s (level %d); in front of it %s; cobblestone left %d%n",
			at(server, patch), kept[0], at(server, patch.north()), count(server, net.minecraft.world.item.Items.COBBLESTONE));
		server.runCommand("setblock " + glowRoom + " " + (GROUND + 2) + " 8 minecraft:air");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		context.waitTicks(3);

		// putting a patch on the side wall from your hand, then a second one on the floor of the same spot
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:glow_nanites 8");
		context.waitTicks(3);
		look(context, glowRoom + 3.95, GROUND + 1.5, 6.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		final BlockPos side = new BlockPos(glowRoom + 3, GROUND + 1, 6);
		final String[] faces = {""};
		server.runOnServer(s -> faces[0] = MultifaceBlock.availableFaces(s.overworld().getBlockState(side)).toString());
		System.out.printf("[nanotech-test] glow: put one on the side wall: %s, on its faces %s, %s; 7 left: %d%n", at(server, side),
			faces[0], light(server, side), count(server, Gadgets.GLOW_NANITES));

		// underwater: a patch at the bottom of a pool stays lit, and the water stays
		server.runCommand("fill " + (GLOW_X - 1) + " " + (GROUND - 3) + " 14 " + (GLOW_X + 1) + " " + (GROUND - 1) + " 16 minecraft:water");
		server.runCommand("setblock " + GLOW_X + " " + (GROUND - 3) + " 15 jaymosnanites:glow_nanites[down=true,waterlogged=true]");
		context.waitTicks(10);
		final BlockPos under = new BlockPos(GLOW_X, GROUND - 3, 15);
		final boolean[] wet = {false};
		server.runOnServer(s -> wet[0] = s.overworld().getFluidState(under).isSource());
		System.out.printf("[nanotech-test] glow: at the bottom of a pool: %s, still in water %s, %s%n", at(server, under), wet[0], light(server, under));

		// broken by hand: it drops itself (into your hand, with the grab)
		server.runCommand("clear @a");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", glowRoom + 0.5, GROUND, 6.5));
		context.waitTicks(5);
		look(context, glowRoom + 3.95, GROUND + 1.5, 6.5);
		context.getInput().holdKeyFor(options -> options.keyAttack, 10);
		context.waitTicks(20);
		System.out.printf("[nanotech-test] glow: broke the side-wall patch: there now %s; Glow Nanites got back: %d%n", at(server, side),
			count(server, Gadgets.GLOW_NANITES));
		server.runCommand("kill @e[type=item]");
		server.runCommand("time set noon");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	/**
	 * A picture for the listing (NANOTECH_ONLY=glowshot, no shader pack: the cool light only shows without one): a
	 * cave, a torch's warm light on the left, Glow Nanites' cool white on the right and the ceiling.
	 */
	static void glowShot(final ClientGameTestContext context, final TestServerContext server) {
		context.getInput().resizeWindow(1920, 1080);
		final int x0 = GLOW_X + 50;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", x0 + 0.5, GROUND, 14.5));
		context.waitTicks(40);
		server.runCommand("fill " + (x0 - 12) + " " + (GROUND - 3) + " 4 " + (x0 + 12) + " " + (GROUND + 9) + " 28 minecraft:deepslate");
		server.runCommand("fill " + (x0 - 8) + " " + GROUND + " 8 " + (x0 + 8) + " " + (GROUND + 5) + " 22 minecraft:air");
		// bumps and dents so it looks like a cave, some ore, a little moss
		final java.util.Random random = new java.util.Random(4);
		for (int i = 0; i < 40; i++) {
			final int bx = x0 - 8 + random.nextInt(17);
			final int bz = 8 + random.nextInt(15);
			final int by = random.nextBoolean() ? GROUND + 5 : GROUND;
			server.runCommand("setblock " + bx + " " + by + " " + bz + " minecraft:" + (random.nextInt(4) == 0 ? "tuff" : "deepslate"));
		}
		for (int i = 0; i < 14; i++) {
			final int bz = 9 + random.nextInt(13);
			final int by = GROUND + random.nextInt(5);
			final boolean left = random.nextBoolean();
			server.runCommand("setblock " + (left ? x0 - 9 : x0 + 9) + " " + by + " " + bz + " minecraft:"
				+ new String[] {"deepslate_copper_ore", "deepslate_iron_ore", "tuff", "cobbled_deepslate", "deepslate_diamond_ore"}[random.nextInt(5)]);
		}
		server.runCommand("fill " + (x0 - 3) + " " + (GROUND - 1) + " 15 " + (x0 + 2) + " " + (GROUND - 1) + " 19 minecraft:moss_block");
		server.runCommand("setblock " + (x0 - 1) + " " + GROUND + " 17 minecraft:azalea");
		server.runCommand("setblock " + (x0 + 1) + " " + GROUND + " 16 minecraft:moss_carpet");
		// the torch on the left wall; Glow Nanites on the right wall and the ceiling
		server.runCommand("setblock " + (x0 - 8) + " " + (GROUND + 2) + " 14 minecraft:wall_torch[facing=east]");
		server.runCommand("setblock " + (x0 + 8) + " " + (GROUND + 2) + " 15 jaymosnanites:glow_nanites[east=true]");
		server.runCommand("setblock " + (x0 + 4) + " " + (GROUND + 5) + " 18 jaymosnanites:glow_nanites[up=true]");
		server.runCommand("setblock " + (x0 + 1) + " " + (GROUND + 5) + " 13 jaymosnanites:glow_nanites[up=true]");
		server.runCommand("kill @e[type=item]");
		server.runCommand("time set midnight");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 160 0", x0 + 2.5, GROUND, 16.5));
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		context.waitTicks(60);
		ActionScreenshots.lookFrom(x0 + 0.5, GROUND + 2.6, 8.4, x0 + 1.5, GROUND + 1.6, 19.0);
		context.waitTicks(5);
		ActionScreenshots.snap(context, "glow-gallery");
		ActionScreenshots.lookFrom(x0 - 4.5, GROUND + 3.0, 8.6, x0 + 3.0, GROUND + 1.5, 18.0);
		context.waitTicks(5);
		ActionScreenshots.snap(context, "glow-gallery-b");
		FixedCamera.active = false;
		server.runCommand("time set noon");
	}

	// ---------------------------------------------------------------- the Nanite Digger

	private static final int DIG_X = -8600;

	/** What's lying on the ground in a box, by item. */
	static String drops(final TestServerContext server, final net.minecraft.world.phys.AABB box) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
			for (net.minecraft.world.entity.item.ItemEntity item : s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
				counts.merge(item.getItem().getHoverName().getString(), item.getItem().getCount(), Integer::sum);
			}
			out[0] = counts.isEmpty() ? "nothing" : counts.toString();
		});
		return out[0];
	}

	/** What's left in a 3 by 3 tunnel's blocks (z from z0 to z1, centered on x, y): how many are still solid, and which. */
	static String left(final TestServerContext server, final int x, final int y, final int z0, final int z1) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
			for (BlockPos pos : BlockPos.betweenClosed(x - 1, y - 1, z0, x + 1, y + 1, z1)) {
				final BlockState state = s.overworld().getBlockState(pos);
				if (!state.isAir()) {
					counts.merge(state.getBlock().getName().getString(), 1, Integer::sum);
				}
			}
			out[0] = counts.isEmpty() ? "all dug" : "left " + counts;
		});
		return out[0];
	}

	private static String digger(final TestServerContext server, final BlockPos pos) {
		final String[] out = {""};
		server.runOnServer(s -> {
			if (s.overworld().getBlockEntity(pos) instanceof com.jaymospowers.power.nanite.gadget.NaniteDiggerBlockEntity digger) {
				out[0] = "facing " + s.overworld().getBlockState(pos).getValue(com.jaymospowers.power.nanite.gadget.NaniteDiggerBlock.FACING) + ", " + digger.seeds()
					+ " Seed Nanites, digging " + digger.running();
			} else {
				out[0] = "no digger: " + s.overworld().getBlockState(pos).getBlock().getName().getString();
			}
		});
		return out[0];
	}

	static void digger(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", DIG_X + 0.5, GROUND, 2.5));
		context.waitTicks(30);
		server.runCommand("fill " + (DIG_X - 20) + " " + (GROUND - 8) + " -10 " + (DIG_X + 20) + " " + (GROUND - 1) + " 40 minecraft:grass_block");
		server.runCommand("fill " + (DIG_X - 20) + " " + GROUND + " -10 " + (DIG_X + 20) + " " + (GROUND + 12) + " 40 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, false);
		});
		recipes(server, "digger", "misc/nanite_digger");

		// a hill of stone ahead (z 6 on), with ore, dirt and gravel in it, a chest and obsidian in the tunnel's way
		server.runCommand("fill " + (DIG_X - 4) + " " + GROUND + " 6 " + (DIG_X + 4) + " " + (GROUND + 6) + " 24 minecraft:stone");
		server.runCommand("setblock " + DIG_X + " " + (GROUND + 1) + " 8 minecraft:coal_ore");
		server.runCommand("setblock " + (DIG_X + 1) + " " + GROUND + " 9 minecraft:iron_ore");
		server.runCommand("fill " + (DIG_X - 1) + " " + (GROUND + 2) + " 10 " + (DIG_X + 1) + " " + (GROUND + 2) + " 11 minecraft:dirt");
		server.runCommand("setblock " + (DIG_X - 1) + " " + GROUND + " 12 minecraft:gravel");
		server.runCommand("setblock " + DIG_X + " " + (GROUND + 1) + " 14 minecraft:chest");
		server.runCommand("setblock " + (DIG_X + 1) + " " + (GROUND + 1) + " 15 minecraft:obsidian");
		context.waitTicks(5);

		// placed against the hill's face, looking at it: it faces the hill
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanite_digger");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", DIG_X + 0.5, GROUND, 3.3));
		context.waitTicks(5);
		look(context, DIG_X + 0.5, GROUND + 1.5, 6.0);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		final BlockPos at = new BlockPos(DIG_X, GROUND + 1, 5);
		System.out.printf("[nanotech-test] digger: placed: %s%n", digger(server, at));

		// filling it: one Seed Nanite, then (crouching) three more at once
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:seed_nanites 1");
		context.waitTicks(3);
		look(context, DIG_X + 0.5, GROUND + 1.5, 5.0);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] digger: one Seed Nanite in: %s; message \"%s\"%n", digger(server, at), ActionScreenshots.overlayNow(context));
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:seed_nanites 3");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		System.out.printf("[nanotech-test] digger: three more, crouching: %s; Seed Nanites left in hand %d; message \"%s\"%n", digger(server, at),
			count(server, com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES), ActionScreenshots.overlayNow(context));

		// holding a block instead: right-clicking it puts the block against it, and it doesn't start
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:cobblestone 4");
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		System.out.printf("[nanotech-test] digger: right-clicked holding cobblestone: %s; in front of it now %s%n", digger(server, at),
			at(server, at.north()));
		server.runCommand("setblock " + DIG_X + " " + (GROUND + 1) + " 4 minecraft:air");

		// started with an empty hand: 4 Seed Nanites, a tunnel 12 long (z 6 to 17)
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		System.out.printf("[nanotech-test] digger: started: %s%n", digger(server, at));
		ActionScreenshots.lookFrom(DIG_X + 0.5, GROUND + 1.6, 3.2, DIG_X + 0.5, GROUND + 1.2, 12.0);
		for (int frame = 0; frame < 20; frame++) {
			ActionScreenshots.snap(context, String.format("clip-digger-in-%02d", frame));
			context.waitTicks(2);
		}
		FixedCamera.active = false;
		context.waitTicks(40);
		System.out.printf("[nanotech-test] digger: done: %s; the tunnel (z 6 to 17): %s; beyond it (z 18 to 19): %s%n", digger(server, at),
			left(server, DIG_X, GROUND + 1, 6, 17), left(server, DIG_X, GROUND + 1, 18, 19));
		System.out.printf("[nanotech-test] digger: dropped in the tunnel: %s%n",
			drops(server, new net.minecraft.world.phys.AABB(DIG_X - 2, GROUND - 1, 5, DIG_X + 3, GROUND + 4, 19)));
		server.runCommand("kill @e[type=item]");
		server.runCommand("kill @e[type=experience_orb]");

		// from the side: a beam of stone three by three, dug along its length, so the wave shows as it goes
		final int beamZ = 30;
		server.runCommand("fill " + (DIG_X - 1) + " " + GROUND + " " + beamZ + " " + (DIG_X + 1) + " " + (GROUND + 2) + " " + (beamZ + 11) + " minecraft:stone");
		server.runCommand("fill " + (DIG_X - 1) + " " + (GROUND + 1) + " " + (beamZ + 4) + " " + (DIG_X + 1) + " " + (GROUND + 1) + " " + (beamZ + 6)
			+ " minecraft:granite");
		server.runCommand("setblock " + DIG_X + " " + (GROUND + 1) + " " + (beamZ - 1) + " jaymosnanites:nanite_digger[facing=south]");
		context.waitTicks(3);
		final BlockPos beamDigger = new BlockPos(DIG_X, GROUND + 1, beamZ - 1);
		server.runOnServer(s -> {
			if (s.overworld().getBlockEntity(beamDigger) instanceof com.jaymospowers.power.nanite.gadget.NaniteDiggerBlockEntity d) {
				d.fillForTest(4);
			}
		});
		ActionScreenshots.lookFrom(DIG_X + 7.5, GROUND + 3.5, beamZ + 3.0, DIG_X + 0.5, GROUND + 1.0, beamZ + 5.5);
		context.waitTicks(10);
		// a redstone block beside it: started by redstone
		server.runCommand("setblock " + (DIG_X - 1) + " " + (GROUND + 1) + " " + (beamZ - 1) + " minecraft:redstone_block");
		for (int frame = 0; frame < 36; frame++) {
			ActionScreenshots.snap(context, String.format("clip-digger-side-%02d", frame));
			context.waitTicks(1);
		}
		FixedCamera.active = false;
		context.waitTicks(40);
		System.out.printf("[nanotech-test] digger: the beam, started by redstone: %s; the beam now: %s%n", digger(server, beamDigger),
			left(server, DIG_X, GROUND + 1, beamZ, beamZ + 11));

		// broken while it still holds Seed Nanites: they drop out with it
		server.runCommand("kill @e[type=item]");
		server.runCommand("setblock " + DIG_X + " " + (GROUND + 1) + " 26 jaymosnanites:nanite_digger[facing=up]");
		context.waitTicks(2);
		final BlockPos loaded = new BlockPos(DIG_X, GROUND + 1, 26);
		server.runOnServer(s -> {
			if (s.overworld().getBlockEntity(loaded) instanceof com.jaymospowers.power.nanite.gadget.NaniteDiggerBlockEntity d) {
				d.fillForTest(5);
			}
		});
		server.runCommand("setblock " + DIG_X + " " + (GROUND + 1) + " 26 minecraft:air destroy");
		context.waitTicks(5);
		System.out.printf("[nanotech-test] digger: broken with 5 Seed Nanites in it: dropped %s%n",
			drops(server, new net.minecraft.world.phys.AABB(DIG_X - 2, GROUND - 1, 24, DIG_X + 3, GROUND + 4, 28)));
		server.runCommand("kill @e[type=item]");
		server.runCommand("kill @e[type=experience_orb]");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	// ---------------------------------------------------------------- the trackers

	private static final int TRACK_X = -8900;

	/** Is this creature tagged by the player, and does it glow on their screen (and in what color)? */
	private static String tagState(final ClientGameTestContext context, final TestServerContext server, final String tag) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			for (net.minecraft.world.entity.Entity e : s.overworld().getEntities((net.minecraft.world.entity.Entity) null,
				new net.minecraft.world.phys.AABB(TRACK_X - 30, GROUND - 5, -30, TRACK_X + 30, GROUND + 20, 40), e -> e.entityTags().contains(tag))) {
				final long until = com.jaymospowers.power.nanite.gadget.Trackers.until(e, p.getUUID());
				final long left = until == com.jaymospowers.power.nanite.gadget.Trackers.FOREVER ? -1 : until - s.overworld().getGameTime();
				out[0] = "tagged " + (until > s.overworld().getGameTime()) + (until == 0 || left < -1 ? "" : left == -1 ? " for good" : " for " + left / 20 + " s more")
					+ (e instanceof net.minecraft.world.entity.Mob mob ? ", stays " + mob.isPersistenceRequired() : "");
			}
		});
		final String[] glow = {""};
		context.runOnClient(client -> {
			for (net.minecraft.world.entity.Entity e : client.level.entitiesForRendering()) {
				if (e.entityTags().contains(tag) || e.getType().toShortString().equals(tag)) {
					glow[0] = ", glows on my screen " + client.shouldEntityAppearGlowing(e) + " (" + (com.jaymospowers.client.power.nanite.gadget.TrackerClient.tagged(e)
						? "cyan" : "-") + ")";
				}
			}
		});
		return out[0] + glow[0];
	}

	static void tracker(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", TRACK_X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		server.runCommand("fill " + (TRACK_X - 24) + " " + (GROUND - 4) + " -12 " + (TRACK_X + 24) + " " + (GROUND - 1) + " 36 minecraft:grass_block");
		server.runCommand("fill " + (TRACK_X - 24) + " " + GROUND + " -12 " + (TRACK_X + 24) + " " + (GROUND + 12) + " 36 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, false);
		});
		recipes(server, "tracker", "misc/tracker_dart", "misc/tracker_arrow", "misc/nanite_tag");

		// a dart thrown at a husk: it shows through a wall afterwards
		server.runCommand("summon minecraft:husk " + (TRACK_X + 0.5) + " " + GROUND + " 9.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"darted\"],Rotation:[180f,0f]}");
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:tracker_dart 4");
		context.waitTicks(10);
		look(context, TRACK_X + 0.5, GROUND + 1.2, 9.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(20);
		System.out.printf("[nanotech-test] tracker: threw a dart at a husk: %s; darts left %d%n", tagState(context, server, "darted"),
			count(server, Gadgets.TRACKER_DART));
		server.runCommand("fill " + (TRACK_X - 3) + " " + GROUND + " 6 " + (TRACK_X + 3) + " " + (GROUND + 3) + " 6 minecraft:stone_bricks");
		context.waitTicks(5);
		ActionScreenshots.lookFrom(TRACK_X + 0.5, GROUND + 1.8, 1.0, TRACK_X + 0.5, GROUND + 1.0, 9.5);
		context.waitTicks(3);
		ActionScreenshots.snap(context, "tracker-through-wall");
		FixedCamera.active = false;

		// darts from other distances (a thrown thing could fly through a creature at some distances: see ThrownHits)
		for (int distance : new int[] {3, 5, 7, 12, 16}) {
			final String tag = "dart" + distance;
			server.runCommand("summon minecraft:zombie " + (TRACK_X + 4.5) + " " + GROUND + " " + (0.5 + distance)
				+ " {NoAI:1b,PersistenceRequired:1b,Tags:[\"" + tag + "\"]}");
			server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", TRACK_X + 4.5, GROUND, 0.5));
			server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:tracker_dart 4");
			context.waitTicks(8);
			look(context, TRACK_X + 4.5, GROUND + 1.2, 0.5 + distance);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(15);
			System.out.printf("[nanotech-test] tracker: a dart from %d blocks: %s%n", distance, tagState(context, server, tag));
			server.runCommand("kill @e[tag=" + tag + "]");
		}

		// a tracker arrow from a bow, at a zombie
		server.runCommand("summon minecraft:zombie " + (TRACK_X + 8.5) + " " + GROUND + " 14.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"shot\"],"
			+ "attributes:[{id:\"minecraft:max_health\",base:60.0}],Health:60.0f}");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:bow");
		server.runCommand("item replace entity @p hotbar.1 with jaymosnanites:tracker_arrow 4");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", TRACK_X + 8.5, GROUND, 3.5));
		context.waitTicks(10);
		look(context, TRACK_X + 8.5, GROUND + 1.4, 14.5);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(22);
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(25);
		System.out.printf("[nanotech-test] tracker: shot a tracker arrow at a zombie: %s; arrows left %d%n", tagState(context, server, "shot"),
			count(server, Gadgets.TRACKER_ARROW));

		// a Nanite Tag on a cow: for good; then taken back off
		server.runCommand("summon minecraft:cow " + (TRACK_X - 6.5) + " " + GROUND + " 4.5 {NoAI:1b,Tags:[\"pet\"]}");
		server.runCommand("clear @a");
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanite_tag 2");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", TRACK_X - 6.5, GROUND, 2.0));
		context.waitTicks(10);
		look(context, TRACK_X - 6.5, GROUND + 0.9, 4.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] tracker: put a Nanite Tag on a cow: %s; tags left %d; message \"%s\"%n", tagState(context, server, "pet"),
			count(server, Gadgets.NANITE_TAG), ActionScreenshots.overlayNow(context));
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		look(context, TRACK_X - 6.5, GROUND + 0.9, 4.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		System.out.printf("[nanotech-test] tracker: crouched and right-clicked the cow with an empty hand: %s; tags now %d; message \"%s\"%n",
			tagState(context, server, "pet"), count(server, Gadgets.NANITE_TAG), ActionScreenshots.overlayNow(context));

		// a dart's tag wears off (a short one here: 2 seconds)
		server.runOnServer(s -> s.overworld().getEntities((net.minecraft.world.entity.Entity) null,
			new net.minecraft.world.phys.AABB(TRACK_X - 30, GROUND - 5, -30, TRACK_X + 30, GROUND + 20, 40), e -> e.entityTags().contains("darted"))
			.forEach(e -> com.jaymospowers.power.nanite.gadget.Trackers.tag(s.overworld(), (net.minecraft.world.entity.LivingEntity) e, player(s), 40)));
		server.runOnServer(s -> s.overworld().getEntities((net.minecraft.world.entity.Entity) null,
			new net.minecraft.world.phys.AABB(TRACK_X - 30, GROUND - 5, -30, TRACK_X + 30, GROUND + 20, 40), e -> e.entityTags().contains("darted"))
			.forEach(e -> com.jaymospowers.power.nanite.gadget.Trackers.untag(e, player(s).getUUID())));
		server.runOnServer(s -> s.overworld().getEntities((net.minecraft.world.entity.Entity) null,
			new net.minecraft.world.phys.AABB(TRACK_X - 30, GROUND - 5, -30, TRACK_X + 30, GROUND + 20, 40), e -> e.entityTags().contains("darted"))
			.forEach(e -> com.jaymospowers.power.nanite.gadget.Trackers.tag(s.overworld(), (net.minecraft.world.entity.LivingEntity) e, player(s), 40)));
		context.waitTicks(60);
		System.out.printf("[nanotech-test] tracker: a 2-second tag, 3 seconds later: %s%n", tagState(context, server, "darted"));
		server.runCommand("kill @e[type=!player]");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	// ---------------------------------------------------------------- the Nanite Brush

	private static final int BRUSH_X = -9200;

	private static String blocks(final TestServerContext server, final int x0, final int y0, final int z, final int x1, final int y1) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
			for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z, x1, y1, z)) {
				counts.merge(s.overworld().getBlockState(pos).getBlock().getName().getString(), 1, Integer::sum);
			}
			out[0] = counts.toString();
		});
		return out[0];
	}

	static void brush(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", BRUSH_X + 0.5, GROUND, 2.5));
		context.waitTicks(30);
		server.runCommand("fill " + (BRUSH_X - 12) + " " + (GROUND - 4) + " -8 " + (BRUSH_X + 12) + " " + (GROUND - 1) + " 20 minecraft:grass_block");
		server.runCommand("fill " + (BRUSH_X - 12) + " " + GROUND + " -8 " + (BRUSH_X + 12) + " " + (GROUND + 10) + " 20 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, false);
		});
		recipes(server, "brush", "equipment/nanite_brush");
		// a wall of white wool, 5 by 5; beside it, white concrete with glass in it
		server.runCommand("fill " + (BRUSH_X - 2) + " " + GROUND + " 6 " + (BRUSH_X + 2) + " " + (GROUND + 4) + " 6 minecraft:white_wool");
		server.runCommand("fill " + (BRUSH_X + 5) + " " + GROUND + " 6 " + (BRUSH_X + 7) + " " + (GROUND + 2) + " 6 minecraft:white_concrete");
		server.runCommand("setblock " + (BRUSH_X + 6) + " " + (GROUND + 2) + " 6 minecraft:glass");
		server.runCommand("setblock " + (BRUSH_X + 7) + " " + GROUND + " 6 minecraft:glass");

		// no dye in the other hand
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanite_brush");
		context.waitTicks(5);
		look(context, BRUSH_X + 0.5, GROUND + 2.5, 6.0);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] brush: brushed with no dye: message \"%s\"%n", ActionScreenshots.overlayNow(context));

		// red dye in the other hand: brush the middle of the wool for a moment
		server.runCommand("item replace entity @p weapon.offhand with minecraft:red_dye 4");
		context.waitTicks(3);
		ActionScreenshots.lookFrom(BRUSH_X + 3.2, GROUND + 2.6, 1.4, BRUSH_X + 0.5, GROUND + 2.2, 6.0);
		context.getInput().holdKey(options -> options.keyUse);
		for (int frame = 0; frame < 16; frame++) {
			ActionScreenshots.snap(context, String.format("clip-brush-%02d", frame));
			context.waitTicks(1);
		}
		context.getInput().releaseKey(options -> options.keyUse);
		FixedCamera.active = false;
		context.waitTicks(8);
		final int[] worn = {0};
		server.runOnServer(s -> worn[0] = player(s).getMainHandItem().getDamageValue());
		System.out.printf("[nanotech-test] brush: brushed the wool wall with red dye: %s; red dye left %d; the brush worn %d%n",
			blocks(server, BRUSH_X - 2, GROUND, 6, BRUSH_X + 2, GROUND + 4), count(server, net.minecraft.world.item.Items.DYE.pick(net.minecraft.world.item.DyeColor.RED)), worn[0]);

		// blue on the concrete: the glass in it stays as it is
		server.runCommand("item replace entity @p weapon.offhand with minecraft:blue_dye 4");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", BRUSH_X + 6.5, GROUND, 2.5));
		context.waitTicks(5);
		look(context, BRUSH_X + 6.5, GROUND + 1.5, 6.0);
		context.getInput().holdKeyFor(options -> options.keyUse, 12);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] brush: blue on the concrete with glass in it: %s%n", blocks(server, BRUSH_X + 5, GROUND, 6, BRUSH_X + 7, GROUND + 2));
		ActionScreenshots.lookFrom(BRUSH_X + 2.5, GROUND + 2.0, -1.5, BRUSH_X + 2.5, GROUND + 1.6, 6.0);
		context.waitTicks(3);
		ActionScreenshots.snap(context, "brush-done");
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	// ---------------------------------------------------------------- recall

	private static final int RECALL_X = -9500;

	private static String where(final TestServerContext server) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			out[0] = String.format(Locale.ROOT, "%s at %.1f %.1f %.1f", p.level().dimension().identifier().getPath(), p.getX() - RECALL_X, p.getY() - GROUND,
				p.getZ());
		});
		return out[0];
	}

	static void recall(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		server.runCommand("fill " + (RECALL_X - 16) + " " + (GROUND - 4) + " -16 " + (RECALL_X + 70) + " " + (GROUND - 1) + " 50 minecraft:grass_block");
		server.runCommand("fill " + (RECALL_X - 16) + " " + GROUND + " -16 " + (RECALL_X + 70) + " " + (GROUND + 10) + " 50 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		recipes(server, "recall", "misc/recall_tonic", "misc/recall_vial_and_hub");

		// home: a bed, the respawn point there
		server.runCommand("setblock " + RECALL_X + " " + GROUND + " -4 minecraft:red_bed[facing=south,part=head]");
		server.runCommand("setblock " + RECALL_X + " " + GROUND + " -5 minecraft:red_bed[facing=south,part=foot]");
		server.runCommand("spawnpoint @p " + RECALL_X + " " + GROUND + " -4");
		context.waitTicks(5);

		// a Recall Tonic, drunk standing still, far from home
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 40.5, GROUND, 20.5));
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:recall_tonic 2");
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(30);
		ActionScreenshots.snap(context, "recall-tonic-drinking");
		context.waitTicks(40);
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] recall: drank a Recall Tonic standing still 40 blocks off: now %s; tonics left %d, bottles %d%n", where(server),
			count(server, Gadgets.RECALL_TONIC), count(server, net.minecraft.world.item.Items.GLASS_BOTTLE));

		// the other one, walking while drinking: it stops, and the tonic's kept
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 40.5, GROUND, 20.5));
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyUse);
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(70);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] recall: drank one walking: now %s; tonics left %d; message \"%s\"%n", where(server),
			count(server, Gadgets.RECALL_TONIC), ActionScreenshots.overlayNow(context));

		// the Recall Vial and Hub: the hub goes into a crafting table
		server.runCommand("clear @a");
		server.runCommand("setblock " + (RECALL_X + 3) + " " + GROUND + " 3 minecraft:crafting_table");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 3.5, GROUND, 0.5));
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:recall_vial_and_hub");
		context.waitTicks(10);
		look(context, RECALL_X + 3.5, GROUND + 0.9, 3.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		ActionScreenshots.snap(context, "recall-hub-set");
		context.waitTicks(6);
		final String[] held = {""};
		server.runOnServer(s -> {
			final net.minecraft.world.item.ItemStack stack = player(s).getMainHandItem();
			final net.minecraft.core.GlobalPos hub = stack.get(com.jaymospowers.power.nanite.gadget.Recall.HUB);
			held[0] = stack.getHoverName().getString() + ", hub " + (hub == null ? "none" : (hub.pos().getX() - RECALL_X) + " " + (hub.pos().getY() - GROUND)
				+ " " + hub.pos().getZ());
		});
		System.out.printf("[nanotech-test] recall: put the hub into a crafting table: holding %s; message \"%s\"%n", held[0], ActionScreenshots.overlayNow(context));

		// far off: to the hub at once, and back within ten seconds
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 60.5, GROUND, 40.5));
		context.waitTicks(10);
		look(context, RECALL_X + 60.5, GROUND + 6.0, 50.0);
		ActionScreenshots.lookFrom(RECALL_X + 7.5, GROUND + 2.5, 0.5, RECALL_X + 3.5, GROUND + 0.8, 2.5);
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 12; frame++) {
			ActionScreenshots.snap(context, String.format("clip-recall-arrive-%02d", frame));
			context.waitTicks(1);
		}
		FixedCamera.active = false;
		System.out.printf("[nanotech-test] recall: used the vial 60 blocks off: now %s; message \"%s\"%n", where(server), ActionScreenshots.overlayNow(context));
		context.waitTicks(40);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		final boolean[] waiting = {false};
		server.runOnServer(s -> waiting[0] = player(s).getCooldowns().isOnCooldown(player(s).getMainHandItem()));
		System.out.printf("[nanotech-test] recall: used it again 2 s later: now %s, the vial waiting before it works again %s%n", where(server), waiting[0]);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] recall: and again at once: now %s%n", where(server));

		// at the hub after the ten seconds: it says you're there; with the table gone, it says so
		server.runOnServer(s -> player(s).getCooldowns().removeCooldown(player(s).getMainHandItem().getItem().components().get(
			net.minecraft.core.component.DataComponents.USE_COOLDOWN) != null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(
			player(s).getMainHandItem().getItem())));
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 4.5, GROUND, 1.5));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] recall: used it beside the hub: message \"%s\"%n", ActionScreenshots.overlayNow(context));
		server.runCommand("setblock " + (RECALL_X + 3) + " " + GROUND + " 3 minecraft:air");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", RECALL_X + 30.5, GROUND, 30.5));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] recall: used it with the table gone: now %s; message \"%s\"%n", where(server), ActionScreenshots.overlayNow(context));

		// from the Nether: the hub (now in the bed) in the overworld
		server.runCommand("setblock " + (RECALL_X + 3) + " " + GROUND + " 3 minecraft:crafting_table");
		server.runOnServer(s -> player(s).getMainHandItem().set(com.jaymospowers.power.nanite.gadget.Recall.HUB,
			net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new BlockPos(RECALL_X + 3, GROUND, 3))));
		server.runCommand("effect give @p minecraft:fire_resistance 60 0 true");
		server.runCommand("effect give @p minecraft:slow_falling 10 0 true");
		server.runCommand("execute in minecraft:the_nether run tp @p 2.5 101 2.5");
		context.waitTicks(40);
		server.runCommand("execute in minecraft:the_nether run fill 0 100 0 4 100 4 minecraft:netherrack");
		server.runCommand("execute in minecraft:the_nether run fill 0 101 0 4 103 4 minecraft:air");
		server.runCommand("execute in minecraft:the_nether run tp @p 2.5 101 2.5");
		context.waitTicks(20);
		System.out.printf("[nanotech-test] recall: in the Nether: %s%n", where(server));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] recall: used the vial in the Nether: now %s%n", where(server));
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}
}
