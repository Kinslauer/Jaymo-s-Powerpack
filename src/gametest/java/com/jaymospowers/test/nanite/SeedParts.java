package com.jaymospowers.test.nanite;

import java.util.Locale;
import java.util.Set;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.seed.NaniteMass;
import com.jaymospowers.power.nanite.seed.SeedData;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Seed Nanites, tested and filmed (NANOTECH_ONLY=seeds; NANOTECH_SEEDS picks steps, all by default): putting them into
 * blocks and ponds (real clicks), lifting, carrying, setting down, throwing, sending back, picking how much water and
 * pouring it, your own seeded wall opening for you (and someone else's not), and walking on your own seeded water.
 * Each step has its own patch of ground, so one going wrong doesn't spoil the next.
 */
@SuppressWarnings("UnstableApiUsage")
final class SeedParts {
	private SeedParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int SEED_X = -4400;

	private static void tp(final TestServerContext server, final double x, final double y, final double z, final float yaw, final float pitch) {
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
	}

	private static ServerPlayer player(final net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	/** Seeds this block straight from the world's side (as a right-click on it would). */
	private static void seed(final TestServerContext server, final BlockPos pos) {
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			SeedServer.seedBlock(p, pos, Direction.UP, new ItemStack(NanoItems.SEED_NANITES, 16));
		});
	}

	private static int seeds(final TestServerContext server) {
		final int[] count = {0};
		server.runOnServer(s -> count[0] = SeedData.of(s.overworld()).size());
		return count[0];
	}

	private static String massNow(final TestServerContext server) {
		final String[] out = {"none"};
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(NaniteMass.class, new AABB(SEED_X - 60, GROUND - 20, -60, SEED_X + 60, GROUND + 60, 120))
			.forEach(m -> out[0] = String.format(Locale.ROOT, "%d blocks%s, %s, at %.1f %.1f %.1f", m.blocks().count(), m.blocks().water() ? " of water" : "",
				m.mode() == NaniteMass.CARRIED ? "carried" : m.mode() == NaniteMass.THROWN ? "thrown" : m.mode() == NaniteMass.PLACING ? "settling in"
					: m.mode() == NaniteMass.LANDED ? "landed" : "going home", m.getX() - SEED_X, m.getY() - GROUND, m.getZ())));
		return out[0];
	}

	private static String blockAt(final TestServerContext server, final int x, final int y, final int z) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final BlockPos pos = new BlockPos(SEED_X + x, GROUND + y, z);
			out[0] = s.overworld().getBlockState(pos).getBlock().getName().getString() + (SeedData.of(s.overworld()).get(pos.asLong()) != null ? " (seeded)" : "");
		});
		return out[0];
	}

	/** Where these kinds of block are now in the test area (x relative to the area, y to the ground). */
	private static String whereAre(final TestServerContext server, final net.minecraft.world.level.block.Block... kinds) {
		final StringBuilder out = new StringBuilder();
		final Set<net.minecraft.world.level.block.Block> set = Set.of(kinds);
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(SEED_X - 16, GROUND - 3, -10, SEED_X + 16, GROUND + 8, 70)) {
				if (set.contains(s.overworld().getBlockState(pos).getBlock())) {
					out.append(String.format(Locale.ROOT, " %s@(%d,%d,%d)%s", s.overworld().getBlockState(pos).getBlock().getName().getString(),
						pos.getX() - SEED_X, pos.getY() - GROUND, pos.getZ(), SeedData.of(s.overworld()).get(pos.asLong()) != null ? "*" : ""));
				}
			}
		});
		return out.length() == 0 ? " none" : out.toString();
	}

	private static void hand(final ClientGameTestContext context, final TestServerContext server, final ItemStack stack) {
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, stack));
		context.waitTicks(3);
	}

	/** Turns the player's view onto this point in the world (from where their eyes are). */
	private static void lookAtPoint(final ClientGameTestContext context, final double x, final double y, final double z) {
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

	private static void rightClick(final ClientGameTestContext context) {
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
	}

	private static void leftClick(final ClientGameTestContext context) {
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(4);
	}

	private static boolean wants(final String step) {
		final String only = System.getenv("NANOTECH_SEEDS");
		if (only == null || only.isBlank()) {
			return true;
		}
		for (String part : only.split("[\\s,]+")) {
			if (part.equals(step)) {
				return true;
			}
		}
		return false;
	}

	static void seeds(final ClientGameTestContext context, final TestServerContext server) {
		final int bx = SEED_X;
		final double x = bx + 0.5;
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		tp(server, x, GROUND, 0.5, 0.0F, 0.0F);
		context.waitTicks(30);
		for (int z = -10; z <= 75; z += 25) {
			server.runCommand("fill " + (bx - 16) + " " + (GROUND - 4) + " " + z + " " + (bx + 16) + " " + (GROUND - 1) + " " + (z + 24) + " minecraft:grass_block");
			server.runCommand("fill " + (bx - 16) + " " + GROUND + " " + z + " " + (bx + 16) + " " + (GROUND + 20) + " " + (z + 24) + " minecraft:air");
		}
		server.runCommand("kill @e[type=!player]");
		server.runCommand("difficulty normal");
		server.runCommand("time set 6000");
		context.waitTicks(10);

		// ---- 1. putting them in: real clicks on a block and a pond; the rest straight from the world's side
		server.runCommand("setblock " + bx + " " + GROUND + " 6 minecraft:stone");
		server.runCommand("setblock " + (bx + 1) + " " + GROUND + " 6 minecraft:mossy_cobblestone");
		server.runCommand("setblock " + (bx - 4) + " " + GROUND + " 6 minecraft:oak_planks");
		server.runCommand("setblock " + (bx - 7) + " " + GROUND + " 6 minecraft:chest");
		// a pond to lift water from, and a longer one to walk on
		server.runCommand("fill " + (bx + 4) + " " + (GROUND - 2) + " 10 " + (bx + 8) + " " + (GROUND - 1) + " 14 minecraft:water");
		server.runCommand("fill " + (bx + 10) + " " + (GROUND - 2) + " 10 " + (bx + 14) + " " + (GROUND - 1) + " 20 minecraft:water");
		context.waitTicks(5);
		hand(context, server, new ItemStack(NanoItems.SEED_NANITES, 16));
		tp(server, x, GROUND, 3.5, 0.0F, 0.0F);
		context.waitTicks(5);
		lookAtPoint(context, bx + 0.5, GROUND + 1.0, 6.5);
		rightClick(context);
		lookAtPoint(context, bx + 1.5, GROUND + 1.0, 6.5);
		rightClick(context);
		System.out.printf("[nanotech-test] seeds: right-clicked stone and mossy cobblestone with the item: %s, %s%n", blockAt(server, 0, 0, 6),
			blockAt(server, 1, 0, 6));
		tp(server, bx + 6.5, GROUND, 8.5, 0.0F, 0.0F);
		context.waitTicks(5);
		lookAtPoint(context, bx + 6.5, GROUND - 0.11, 11.0);
		rightClick(context);
		System.out.printf("[nanotech-test] seeds: right-clicked the pond with the item: %s%n", blockAt(server, 6, -1, 12));
		seed(server, new BlockPos(bx - 4, GROUND, 6));
		seed(server, new BlockPos(bx - 7, GROUND, 6)); // a chest: refused
		server.runOnServer(s -> SeedServer.seedWater(player(s), new BlockPos(bx + 12, GROUND - 1, 15), new ItemStack(NanoItems.SEED_NANITES)));
		context.waitTicks(10);
		System.out.printf("[nanotech-test] seeds: seeded spots: %d (2 joined blocks + 1 lone + 50 + 110 of water = 163; the chest was refused: %s)%n",
			seeds(server), blockAt(server, -7, 0, 6));
		hand(context, server, ItemStack.EMPTY);
		ActionScreenshots.lookFrom(x - 1.5, GROUND + 2.5, 1.0, x, GROUND + 0.5, 7.0);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(20);
		ActionScreenshots.snap(context, "seeds-seeded");
		ActionScreenshots.playerCamera(context);

		// ---- 2. lift the pair: look at it, empty hand, right-click
		if (wants("lift") || wants("place") || wants("throw")) {
			tp(server, x, GROUND, 2.5, 0.0F, 0.0F);
			context.waitTicks(5);
			lookAtPoint(context, bx + 0.5, GROUND + 0.5, 6.0);
			context.waitTicks(3);
			ActionScreenshots.snap(context, "seeds-aim");
			context.runOnClient(client -> ActionScreenshots.setHud(client, true));
			context.waitTicks(2);
			ActionScreenshots.snap(context, "seeds-hud-aim");
			context.runOnClient(client -> ActionScreenshots.setHud(client, false));
			// the lift itself, close and from the side: the blocks crumbling into nanites and streaming up
			ActionScreenshots.lookFrom(x + 2.6, GROUND + 1.6, 4.2, x + 0.6, GROUND + 0.9, 6.2);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyUse);
			for (int frame = 0; frame < 24; frame++) {
				ActionScreenshots.snap(context, String.format("clip-seeds-lift-%02d", frame));
			}
			context.runOnClient(client -> System.out.println("[nanotech-test] seeds: lift swarm: " + com.jaymospowers.client.power.nanite.seed.MassSwarms.describe()));
			ActionScreenshots.playerCamera(context);
			context.runOnClient(client -> ActionScreenshots.setHud(client, true));
			context.waitTicks(2);
			ActionScreenshots.snap(context, "seeds-hud-carry");
			context.runOnClient(client -> ActionScreenshots.setHud(client, false));
			System.out.printf("[nanotech-test] seeds: right-clicked the pair: mass %s; where they were: %s, %s%n", massNow(server),
				blockAt(server, 0, 0, 6), blockAt(server, 1, 0, 6));
			for (int frame = 0; frame < 20; frame++) {
				final int f = frame;
				context.runOnClient(client -> client.player.setYRot(-f * 4.5F));
				ActionScreenshots.snap(context, String.format("clip-seeds-carry-%02d", frame));
			}
			ActionScreenshots.lookFrom(x + 4.0, GROUND + 3.0, -1.0, x, GROUND + 1.5, 4.0);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(10);
			ActionScreenshots.snap(context, "seeds-carry-side");
			System.out.printf("[nanotech-test] seeds: carrying after turning 90 degrees: %s%n", massNow(server));
			ActionScreenshots.playerCamera(context);

			// ---- 3. set it down on the ground over there (the top of the grass at x-3, z10)
			context.runOnClient(client -> client.player.setYRot(0.0F));
			lookAtPoint(context, bx - 2.5, GROUND, 10.5);
			context.waitTicks(5);
			ActionScreenshots.lookFrom(x + 3.0, GROUND + 3.0, 2.0, bx - 2.0, GROUND + 0.5, 9.0);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyUse);
			for (int frame = 0; frame < 16; frame++) {
				ActionScreenshots.snap(context, String.format("clip-seeds-place-%02d", frame));
			}
			ActionScreenshots.playerCamera(context);
			System.out.printf("[nanotech-test] seeds: set it down looking at the top of the ground at x-3 z10: mass %s; stone/mossy now:%s%n", massNow(server),
				whereAre(server, Blocks.STONE, Blocks.MOSSY_COBBLESTONE));
		}

		// ---- 4. lift it again and throw it at a husk
		if (wants("throw")) {
			server.runCommand("summon minecraft:husk " + (bx - 3) + " " + GROUND + " 18 {NoAI:1b,PersistenceRequired:1b,Tags:[\"seedhusk\"]}");
			tp(server, bx - 2.0, GROUND, 6.5, 0.0F, 0.0F);
			context.waitTicks(5);
			lookAtPoint(context, bx - 2.0, GROUND + 0.5, 10.0);
			rightClick(context);
			context.waitTicks(6);
			System.out.printf("[nanotech-test] seeds: lifted it again: mass %s%n", massNow(server));
			lookAtPoint(context, bx - 2.5, GROUND + 1.2, 18.5);
			context.waitTicks(8);
			ActionScreenshots.lookFrom(x + 5.0, GROUND + 3.0, 9.0, bx - 3.0, GROUND + 1.0, 15.0);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(3);
			ActionScreenshots.snap(context, "clip-seeds-throw-00");
			context.getInput().pressKey(options -> options.keyAttack);
			for (int frame = 1; frame < 30; frame++) {
				ActionScreenshots.snap(context, String.format("clip-seeds-throw-%02d", frame));
			}
			context.waitTicks(20);
			final float[] husk = {-1.0F};
			server.runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
				new AABB(bx - 30, GROUND - 5, -10, bx + 30, GROUND + 20, 70), z -> z.entityTags().contains("seedhusk")).forEach(z -> husk[0] = z.getHealth()));
			System.out.printf("[nanotech-test] seeds: threw it at a husk: husk health %.1f (of 20), mass now %s; stone/mossy now:%s%n", husk[0],
				massNow(server), whereAre(server, Blocks.STONE, Blocks.MOSSY_COBBLESTONE));
			ActionScreenshots.vanish(server, "@e[tag=seedhusk]");
			ActionScreenshots.playerCamera(context);
		}

		// ---- 5. send it back: lift the lone planks, walk off with it, crouch + left-click
		if (wants("back")) {
			tp(server, bx - 3.5, GROUND, 3.5, 0.0F, 0.0F);
			context.waitTicks(5);
			lookAtPoint(context, bx - 3.5, GROUND + 0.5, 6.0);
			rightClick(context);
			context.waitTicks(4);
			tp(server, bx - 3.5, GROUND, 14.5, 180.0F, 10.0F);
			context.waitTicks(20);
			System.out.printf("[nanotech-test] seeds: carrying the planks off: mass %s; their home now: %s%n", massNow(server), blockAt(server, -4, 0, 6));
			context.getInput().holdKey(options -> options.keyShift);
			context.waitTicks(4);
			leftClick(context);
			context.getInput().releaseKey(options -> options.keyShift);
			for (int t = 0; t < 60 && !"none".equals(massNow(server)); t += 5) {
				context.waitTicks(5);
			}
			System.out.printf("[nanotech-test] seeds: sent the planks back: their home now: %s; mass now %s%n", blockAt(server, -4, 0, 6), massNow(server));
		}

		// ---- 6. water: pick 4 blocks of the small pond with the wheel, lift them, pour them into a hole
		if (wants("water")) {
			server.runCommand("fill " + (bx - 10) + " " + (GROUND - 2) + " 18 " + (bx - 8) + " " + (GROUND - 1) + " 20 minecraft:air");
			tp(server, bx + 6.5, GROUND, 8.5, 0.0F, 0.0F);
			context.waitTicks(10);
			lookAtPoint(context, bx + 6.5, GROUND - 0.11, 11.5);
			for (int k = 0; k < 4; k++) {
				context.getInput().scroll(-1.0);
				context.waitTick();
			}
			context.waitTicks(4);
			ActionScreenshots.snap(context, "seeds-water-aim");
			context.runOnClient(client -> ActionScreenshots.setHud(client, true));
			context.waitTicks(2);
			ActionScreenshots.snap(context, "seeds-hud-water");
			context.runOnClient(client -> ActionScreenshots.setHud(client, false));
			rightClick(context);
			context.waitTicks(6);
			System.out.printf("[nanotech-test] seeds: scrolled down 4 and lifted water: mass %s%n", massNow(server));
			ActionScreenshots.lookFrom(bx + 9.5, GROUND + 3.0, 5.0, bx + 6.5, GROUND + 1.5, 10.0);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(10);
			ActionScreenshots.snap(context, "seeds-water-carry");
			ActionScreenshots.playerCamera(context);
			tp(server, bx - 10.7, GROUND, 19.5, -90.0F, 30.0F);
			context.waitTicks(15);
			lookAtPoint(context, bx - 8.5, GROUND - 2.0, 19.5);
			context.waitTicks(4);
			ActionScreenshots.lookFrom(bx - 12.5, GROUND + 3.5, 15.5, bx - 8.5, GROUND - 1.0, 19.5);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyUse);
			for (int frame = 0; frame < 24; frame++) {
				ActionScreenshots.snap(context, String.format("clip-seeds-pour-%02d", frame));
			}
			final int[] poured = {0};
			server.runOnServer(s -> {
				for (BlockPos pos : BlockPos.betweenClosed(bx - 10, GROUND - 2, 18, bx - 8, GROUND - 1, 20)) {
					if (s.overworld().getFluidState(pos).isSource()) {
						poured[0]++;
					}
				}
			});
			System.out.printf("[nanotech-test] seeds: poured it into a 3x3x2 hole: %d source blocks in it; mass now %s%n", poured[0], massNow(server));
			ActionScreenshots.playerCamera(context);
		}

		// ---- 7. your own seeded wall opens for you: a stone brick wall with a seeded doorway
		if (wants("door")) {
			server.runCommand("fill " + (bx - 3) + " " + GROUND + " 30 " + (bx + 3) + " " + (GROUND + 3) + " 30 minecraft:stone_bricks");
			seed(server, new BlockPos(bx, GROUND, 30));
			seed(server, new BlockPos(bx, GROUND + 1, 30));
			System.out.printf("[nanotech-test] seeds: the doorway: %s, %s%n", blockAt(server, 0, 0, 30), blockAt(server, 0, 1, 30));
			tp(server, x, GROUND, 27.5, 0.0F, 0.0F);
			ActionScreenshots.lookFrom(x + 4.0, GROUND + 2.0, 27.0, x, GROUND + 1.0, 30.5);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(10);
			context.getInput().holdKey(options -> options.keyUp);
			double through = -1.0;
			for (int t = 0; t < 80; t++) {
				final double[] z = {0.0};
				context.runOnClient(client -> {
					client.player.setYRot(0.0F);
					z[0] = client.player.getZ();
				});
				if (through < 0.0 && z[0] > 31.4) {
					through = t / 20.0;
				}
				if (t % 2 == 0) {
					ActionScreenshots.snap(context, String.format("clip-seeds-door-%02d", t / 2));
				} else {
					context.waitTick();
				}
			}
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(30);
			System.out.printf("[nanotech-test] seeds: walked into my own seeded doorway: %s; the doorway a moment later: %s, %s%n",
				through >= 0.0 ? String.format(Locale.ROOT, "through after %.2f s", through) : "stopped", blockAt(server, 0, 0, 30), blockAt(server, 0, 1, 30));
			// someone else's seeded wall doesn't
			server.runOnServer(s -> {
				final SeedData data = SeedData.of(s.overworld());
				final java.util.UUID other = java.util.UUID.randomUUID();
				data.put(s.overworld(), new BlockPos(bx + 2, GROUND, 30).asLong(), new SeedData.Seed(other, false, java.util.Optional.empty()));
				data.put(s.overworld(), new BlockPos(bx + 2, GROUND + 1, 30).asLong(), new SeedData.Seed(other, false, java.util.Optional.empty()));
			});
			tp(server, bx + 2.5, GROUND, 27.5, 0.0F, 0.0F);
			context.waitTicks(10);
			context.getInput().holdKey(options -> options.keyUp);
			context.waitTicks(40);
			context.getInput().releaseKey(options -> options.keyUp);
			context.runOnClient(client -> System.out.printf("[nanotech-test] seeds: walked into someone else's seeded wall: z=%.2f (the wall is at 30)%n",
				client.player.getZ()));
			ActionScreenshots.playerCamera(context);
		}

		// ---- 8. walking on my own seeded water (the long pond)
		if (wants("walk")) {
			tp(server, bx + 12.5, GROUND, 8.0, 0.0F, 0.0F);
			context.waitTicks(10);
			context.runOnClient(client -> {
				final BlockPos under = new BlockPos(bx + 12, GROUND - 1, 12);
				final net.minecraft.world.phys.shapes.VoxelShape shape = com.jaymospowers.power.nanite.seed.SeedWalk.shape(client.level, under,
					net.minecraft.world.phys.shapes.CollisionContext.of(client.player), client.player, net.minecraft.world.phys.shapes.Shapes.empty());
				System.out.printf("[nanotech-test] seeds: before walking: mine=%s canControl=%s form=%s, surface there: %s%n",
					com.jaymospowers.client.power.nanite.seed.SeedClient.isMine(under, true), com.jaymospowers.power.nanite.seed.SeedRules.canControl(client.player),
					NanoAttachments.get(client.player).form(), shape.isEmpty() ? "none" : String.format(Locale.ROOT, "up to %.2f", shape.max(Direction.Axis.Y)));
			});
			ActionScreenshots.lookFrom(bx + 17.5, GROUND + 2.0, 12.0, bx + 12.5, GROUND, 13.0);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			context.getInput().holdKey(options -> options.keyUp);
			double lowest = 10.0;
			boolean wet = false;
			for (int t = 0; t < 28; t++) {
				final double[] y = {0.0};
				final boolean[] inWater = {false};
				context.runOnClient(client -> {
					client.player.setYRot(0.0F);
					y[0] = client.player.getY() - GROUND;
					inWater[0] = client.player.isInWater();
				});
				final double[] z = {0.0};
				context.runOnClient(client -> z[0] = client.player.getZ());
				if (z[0] > 10.3) {
					lowest = Math.min(lowest, y[0]);
					wet |= inWater[0];
				}
				if (t % 2 == 0) {
					ActionScreenshots.snap(context, String.format("clip-seeds-walk-%02d", t / 2));
				} else {
					context.waitTick();
				}
			}
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(5);
			final double low = lowest;
			final boolean anyWet = wet;
			context.runOnClient(client -> System.out.printf("[nanotech-test] seeds: walked out over my own seeded pond: lowest y over it %.2f (its top is"
				+ " at about -0.11), in the water at any point: %s; now z=%.2f y=%.2f%n", low, anyWet, client.player.getZ(), client.player.getY() - GROUND));
			// crouch: sink in
			context.getInput().holdKey(options -> options.keyShift);
			for (int t = 0; t < 20; t++) {
				if (t % 2 == 0) {
					ActionScreenshots.snap(context, String.format("clip-seeds-sink-%02d", t / 2));
				} else {
					context.waitTick();
				}
			}
			context.getInput().releaseKey(options -> options.keyShift);
			context.runOnClient(client -> System.out.printf("[nanotech-test] seeds: crouched on it: in water %s, y=%.2f%n", client.player.isInWater(),
				client.player.getY() - GROUND));
			ActionScreenshots.playerCamera(context);
		}
	}
}
