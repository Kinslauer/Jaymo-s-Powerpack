package com.jaymospowers.test.nanite;

import java.util.Locale;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Seed Nanites, two things that went wrong in play. Thrown blocks and water come to rest on the ground (they often
 * stopped a block or two up in the air), also thrown at a wall and onto flowers (NANOTECH_ONLY=seedthrow). And using
 * Seed Nanites on a block, or lifting one, works from in the water and from inside leaves (NANOTECH_ONLY=seedaim).
 */
@SuppressWarnings("UnstableApiUsage")
final class SeedThrowParts {
	private SeedThrowParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = -9800;

	private static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	private static void clear(final TestServerContext server) {
		server.runCommand("fill " + (X - 12) + " " + (GROUND - 5) + " -6 " + (X + 12) + " " + (GROUND - 1) + " 44 minecraft:grass_block");
		server.runCommand("fill " + (X - 12) + " " + GROUND + " -6 " + (X + 12) + " " + (GROUND + 12) + " 44 minecraft:air");
		server.runCommand("kill @e[type=!player]");
		server.runOnServer(s -> {
			final ServerLevel level = s.overworld();
			final SeedData seeds = SeedData.of(level);
			for (BlockPos pos : BlockPos.betweenClosed(X - 12, GROUND - 5, -6, X + 12, GROUND + 12, 44)) {
				if (seeds.get(pos.asLong()) != null) {
					seeds.remove(level, pos.asLong());
				}
			}
		});
	}

	private static void setup(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		// (there first: the world only builds where it's loaded)
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		clear(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, false);
		});
	}

	private static void seed(final TestServerContext server, final BlockPos pos) {
		server.runOnServer(s -> SeedServer.seedBlock(player(s), pos, Direction.UP, new ItemStack(NanoItems.SEED_NANITES, 16)));
	}

	private static void tp(final ClientGameTestContext context, final TestServerContext server, final double x, final double y, final double z) {
		server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f 0 0", x, y, z));
		context.waitTicks(10);
	}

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

	/** What's at this spot (x relative to the area, y to the ground), and whether it's seeded. */
	private static String at(final TestServerContext server, final int x, final int y, final int z) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final BlockPos pos = new BlockPos(X + x, GROUND + y, z);
			out[0] = s.overworld().getBlockState(pos).getBlock().getName().getString() + (SeedData.of(s.overworld()).get(pos.asLong()) != null
				? " (seeded)" : "");
		});
		return out[0];
	}

	/** The mass in the air (or "none"): how many blocks, and what it's doing. */
	private static String mass(final TestServerContext server) {
		final String[] out = {"none"};
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(NaniteMass.class, new AABB(X - 40, GROUND - 20, -40, X + 40, GROUND + 40, 90))
			.forEach(m -> out[0] = m.blocks().count() + (m.blocks().water() ? " of water" : " blocks") + ", " + switch (m.mode()) {
				case NaniteMass.CARRIED -> "carried";
				case NaniteMass.THROWN -> "flying";
				case NaniteMass.LANDED -> "landed";
				case NaniteMass.PLACING -> "settling in";
				default -> "going home";
			}));
		return out[0];
	}

	/**
	 * Where every block of this kind in the area is (x relative to it, y to the ground), and how many hang in the air:
	 * nothing under them but air (or another one of them that hangs).
	 */
	private static String landed(final TestServerContext server, final Block kind, final int fromZ) {
		final StringBuilder out = new StringBuilder();
		final int[] hanging = {0};
		final int[] count = {0};
		server.runOnServer(s -> {
			final ServerLevel level = s.overworld();
			for (BlockPos pos : BlockPos.betweenClosed(X - 12, GROUND - 5, fromZ, X + 12, GROUND + 12, 44)) {
				if (level.getBlockState(pos).is(kind) && (kind != Blocks.WATER || level.getFluidState(pos).isSource())) {
					count[0]++;
					if (count[0] <= 12) {
						out.append(String.format(Locale.ROOT, " (%d,%d,%d)", pos.getX() - X, pos.getY() - GROUND, pos.getZ()));
					}
					BlockPos below = pos.below();
					if (kind == Blocks.WATER) {
						// (water: a source over nothing but air or falling water hangs, even with water pouring down from it)
						while (level.getFluidState(below).isSource()) {
							below = below.below();
						}
						if (level.getBlockState(below).isAir() || !level.getFluidState(below).isEmpty()) {
							hanging[0]++;
						}
					} else {
						while (level.getBlockState(below).is(kind)) {
							below = below.below();
						}
						if (level.getBlockState(below).isAir()) {
							hanging[0]++;
						}
					}
				}
			}
		});
		return count[0] + " of them:" + out + (count[0] > 12 ? " ..." : "") + "; hanging in the air: " + hanging[0]
			+ (hanging[0] > 0 ? " <-- NOT WHAT IT SHOULD DO" : "");
	}

	/** Lifts your seeded thing you're looking at (empty hand, right-click). */
	private static void lift(final ClientGameTestContext context, final double x, final double y, final double z) {
		lookAtPoint(context, x, y, z);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(12);
	}

	/** Throws what you're carrying, looking at this point. */
	private static void throwAt(final ClientGameTestContext context, final double x, final double y, final double z) {
		lookAtPoint(context, x, y, z);
		context.waitTicks(8);
		context.getInput().pressKey(options -> options.keyAttack);
		context.waitTicks(60);
	}

	/**
	 * Throwing: a block in an arc onto the grass; a flat 3 by 3 of stone bricks (a wide, flat piece is what used to hang
	 * highest); a block straight at a wall (it should drop down the wall to the ground); a block onto a patch of
	 * flowers (they pop off; it sits on the ground); and water at a wall (it should pour out on the ground, not hang).
	 */
	static void seedThrow(final ClientGameTestContext context, final TestServerContext server) {
		setup(context, server);

		// 1. one block of stone, thrown in an arc onto the grass
		server.runCommand("setblock " + X + " " + GROUND + " 4 minecraft:stone");
		seed(server, new BlockPos(X, GROUND, 4));
		tp(context, server, X + 0.5, GROUND, 1.5);
		lift(context, X + 0.5, GROUND + 0.5, 4.0);
		System.out.printf("[nanotech-test] seedthrow: lifted the stone: %s%n", mass(server));
		throwAt(context, X + 0.5, GROUND + 3.0, 14.0);
		System.out.printf("[nanotech-test] seedthrow: threw it in an arc: %s; the stone: %s%n", mass(server), landed(server, Blocks.STONE, -6));

		// 2. a flat 3 by 3 of stone bricks, thrown down onto the grass ahead
		server.runCommand("fill " + (X - 1) + " " + GROUND + " 5 " + (X + 1) + " " + GROUND + " 7 minecraft:stone_bricks");
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = 5; dz <= 7; dz++) {
				seed(server, new BlockPos(X + dx, GROUND, dz));
			}
		}
		tp(context, server, X + 0.5, GROUND, 1.5);
		lift(context, X + 0.5, GROUND + 0.5, 5.0);
		System.out.printf("[nanotech-test] seedthrow: lifted the 3 by 3 of stone bricks: %s%n", mass(server));
		throwAt(context, X + 0.5, GROUND + 1.0, 12.0);
		System.out.printf("[nanotech-test] seedthrow: threw the 3 by 3: %s; the bricks: %s%n", mass(server), landed(server, Blocks.STONE_BRICKS, -6));

		// 3. a block of planks thrown straight at a wall, head high
		server.runCommand("fill " + (X - 4) + " " + GROUND + " 16 " + (X + 4) + " " + (GROUND + 5) + " 16 minecraft:cobblestone");
		server.runCommand("setblock " + (X + 6) + " " + GROUND + " 4 minecraft:oak_planks");
		seed(server, new BlockPos(X + 6, GROUND, 4));
		tp(context, server, X + 6.5, GROUND, 1.5);
		lift(context, X + 6.5, GROUND + 0.5, 4.0);
		tp(context, server, X + 0.5, GROUND, 9.5);
		throwAt(context, X + 0.5, GROUND + 2.5, 16.0);
		final StringBuilder wall = new StringBuilder();
		for (int y = 0; y <= 5; y++) {
			if (at(server, 0, y, 15).startsWith("Oak Planks")) {
				wall.append(" against the wall, ").append(y).append(" up");
			}
		}
		System.out.printf("[nanotech-test] seedthrow: threw planks at a wall head high: %s; the planks:%s%s%n", mass(server),
			wall.isEmpty() ? " not against the wall" : wall, wall.toString().contains(" 0 up") || wall.isEmpty() ? " <-- NOT WHAT IT SHOULD DO" : "");

		// 4. a block of stone onto a patch of flowers
		server.runCommand("fill " + (X + 4) + " " + GROUND + " 20 " + (X + 10) + " " + GROUND + " 30 minecraft:poppy");
		server.runCommand("setblock " + (X + 7) + " " + GROUND + " 4 minecraft:mossy_cobblestone");
		seed(server, new BlockPos(X + 7, GROUND, 4));
		tp(context, server, X + 7.5, GROUND, 1.5);
		lift(context, X + 7.5, GROUND + 0.5, 4.0);
		tp(context, server, X + 7.5, GROUND, 14.5);
		throwAt(context, X + 7.5, GROUND + 0.2, 24.0);
		System.out.printf("[nanotech-test] seedthrow: threw mossy cobblestone onto flowers: %s; it: %s; poppies left %s%n", mass(server),
			landed(server, Blocks.MOSSY_COBBLESTONE, -6), landed(server, Blocks.POPPY, -6).split(" of them")[0]);

		// 5. water, thrown at the wall
		server.runCommand("fill " + (X - 8) + " " + (GROUND - 2) + " 2 " + (X - 6) + " " + (GROUND - 1) + " 4 minecraft:water");
		server.runOnServer(s -> SeedServer.seedWater(player(s), new BlockPos(X - 7, GROUND - 1, 3), new ItemStack(NanoItems.SEED_NANITES, 4)));
		tp(context, server, X - 6.5, GROUND, 0.5);
		lookAtPoint(context, X - 6.5, GROUND - 0.11, 3.0);
		for (int k = 0; k < 6; k++) {
			context.getInput().scroll(1.0);
			context.waitTick();
		}
		context.waitTicks(3);
		lift(context, X - 6.5, GROUND - 0.11, 3.0);
		System.out.printf("[nanotech-test] seedthrow: lifted some of the pond: %s%n", mass(server));
		tp(context, server, X - 2.5, GROUND, 11.5);
		throwAt(context, X - 2.5, GROUND + 3.5, 16.0);
		System.out.printf("[nanotech-test] seedthrow: threw the water at the wall up high: %s; water by the wall: %s%n", mass(server),
			landed(server, Blocks.WATER, 8));

		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
		clear(server);
		server.runCommand("gamemode creative @a");
	}

	/** What the crosshair is on (x relative to the area, y to the ground), from the game's own aim. */
	private static String crosshair(final ClientGameTestContext context) {
		return context.computeOnClient(client -> client.hitResult instanceof BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
			? client.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString() + String.format(Locale.ROOT, " at (%d,%d,%d)",
				hit.getBlockPos().getX() - X, hit.getBlockPos().getY() - GROUND, hit.getBlockPos().getZ())
			: "nothing");
	}

	/**
	 * Aiming from inside things: under water, Seed Nanites go into the block you look at (not the water you're in), and
	 * you can lift your own block from there; standing in a pond up to your waist, the same; from the shore, aiming at
	 * a pond's bottom still seeds the pond. Inside leaves (slipping through a tree), the crosshair, Seed Nanites, lifting
	 * and setting down all go past the leaves around your head.
	 */
	static void seedAim(final ClientGameTestContext context, final TestServerContext server) {
		setup(context, server);
		// a pool 3 deep, with a block of stone on its bottom and one beside it
		server.runCommand("fill " + (X - 3) + " " + (GROUND - 3) + " 4 " + (X + 3) + " " + (GROUND - 1) + " 12 minecraft:water");
		server.runCommand("setblock " + X + " " + (GROUND - 3) + " 9 minecraft:stone");
		server.runCommand("setblock " + (X + 2) + " " + (GROUND - 3) + " 9 minecraft:andesite");
		server.runCommand("setblock " + (X - 2) + " " + (GROUND - 3) + " 4 minecraft:diorite");

		// 1. under the water: Seed Nanites on the stone on the bottom
		tp(context, server, X + 0.5, GROUND - 3.0, 6.5);
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:seed_nanites 8");
		context.waitTicks(3);
		lookAtPoint(context, X + 0.5, GROUND - 2.5, 9.0);
		final boolean under = context.computeOnClient(client -> client.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] seedaim: under water (eyes under: %s), Seed Nanites on the stone on the bottom: the stone %s; the water %s; message \"%s\"%n",
			under, at(server, 0, -3, 9), at(server, 0, -1, 6), ActionScreenshots.overlayNow(context));

		// 2. still under: lift it with an empty hand, set it down on the bottom further on
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		tp(context, server, X + 0.5, GROUND - 3.0, 6.5);
		lift(context, X + 0.5, GROUND - 2.5, 9.0);
		System.out.printf("[nanotech-test] seedaim: under water, lifted it: %s; where it was: %s%n", mass(server), at(server, 0, -3, 9));
		lookAtPoint(context, X - 1.5, GROUND - 2.99, 11.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] seedaim: set it down on the bottom: %s; stone at (-2,-3,11): %s%n", mass(server), at(server, -2, -3, 11));

		// 3. in the pond up to the waist (eyes above the water), Seed Nanites on the andesite under the water beside you:
		// the block you're in the water with
		server.runCommand("fill " + (X + 1) + " " + (GROUND - 3) + " 7 " + (X + 3) + " " + (GROUND - 2) + " 7 minecraft:dirt");
		tp(context, server, X + 2.5, GROUND - 1.0, 7.5);
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:seed_nanites 8");
		context.waitTicks(3);
		lookAtPoint(context, X + 2.5, GROUND - 2.0, 9.5);
		final boolean eyesOut = context.computeOnClient(client -> !client.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) && client.player.isInWater());
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] seedaim: in the water up to the waist (%s), Seed Nanites on the andesite: the andesite %s; the water %s%n",
			eyesOut ? "eyes out, in the water" : "not as meant", at(server, 2, -3, 9), at(server, 0, -1, 11));

		// 4. from the shore, looking at the pond's bottom (the diorite): that still seeds the pond
		tp(context, server, X - 1.5, GROUND, 3.7);
		lookAtPoint(context, X - 1.5, GROUND - 2.0, 4.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] seedaim: from the shore at the pond's bottom: the diorite %s; the water %s; the shore %s%n", at(server, -2, -3, 4),
			at(server, -2, -1, 8), at(server, -2, -1, 3));

		// 5. inside leaves: your head in a block of leaves (slipping through a tree), a block of stone just beyond
		server.runCommand("fill " + (X - 3) + " " + (GROUND - 3) + " 4 " + (X + 3) + " " + (GROUND - 1) + " 12 minecraft:grass_block");
		server.runCommand("fill " + (X - 9) + " " + (GROUND + 1) + " 5 " + (X - 7) + " " + (GROUND + 2) + " 6 minecraft:oak_leaves[persistent=true]");
		server.runCommand("setblock " + (X - 8) + " " + (GROUND + 1) + " 9 minecraft:stone");
		tp(context, server, X - 7.5, GROUND, 6.5);
		context.waitTicks(5);
		lookAtPoint(context, X - 7.5, GROUND + 1.5, 9.0);
		final String inLeaves = context.computeOnClient(client -> client.level.getBlockState(BlockPos.containing(client.player.getEyePosition()))
			.getBlock().getName().getString());
		System.out.printf("[nanotech-test] seedaim: head in %s; the crosshair is on %s%n", inLeaves, crosshair(context));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		System.out.printf("[nanotech-test] seedaim: in the leaves, Seed Nanites on the stone past them: the stone %s; the leaves around your head %s; message \"%s\"%n",
			at(server, -8, 1, 9), at(server, -8, 1, 6), ActionScreenshots.overlayNow(context));

		// 6. still in the leaves: lift the stone, and set it down on the grass past the leaves
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		context.waitTicks(3);
		lift(context, X - 7.5, GROUND + 1.5, 9.0);
		System.out.printf("[nanotech-test] seedaim: in the leaves, lifted the stone: %s; where it was: %s%n", mass(server), at(server, -8, 1, 9));
		lookAtPoint(context, X - 7.5, GROUND, 11.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] seedaim: set it down past the leaves: %s; stone at (-8,0,11): %s%n", mass(server), at(server, -8, 0, 11));

		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
		clear(server);
		server.runCommand("gamemode creative @a");
	}
}
