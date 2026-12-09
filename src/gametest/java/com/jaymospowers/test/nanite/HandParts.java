package com.jaymospowers.test.nanite;

import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;

/**
 * The nano tool's other hand (NANOTECH_ONLY=grab): digging with an empty hand, the drop goes straight into the inventory
 * and the other arm darts out for it. Filmed every tick from the side and in first person; checks that digging takes as
 * long as it always did, what ends up where, and what happens with a full inventory.
 */
@SuppressWarnings("UnstableApiUsage")
final class HandParts {
	private HandParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	static final int HAND_X = -6800;

	private static void clear(final TestServerContext server) {
		server.runCommand("fill " + (HAND_X - 8) + " " + (GROUND - 3) + " -8 " + (HAND_X + 8) + " " + (GROUND - 1) + " 12 minecraft:grass_block");
		server.runCommand("fill " + (HAND_X - 8) + " " + GROUND + " -8 " + (HAND_X + 8) + " " + (GROUND + 8) + " 12 minecraft:air");
		server.runCommand("kill @e[type=!player]");
	}

	private static void tp(final TestServerContext server, final double x, final double y, final double z, final float yaw, final float pitch) {
		server.runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
	}

	/** What the player has (everything but empty slots), and what's lying on the ground around here. */
	private static void inventory(final TestServerContext server, final String when) {
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> {
			final StringBuilder have = new StringBuilder();
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
				final net.minecraft.world.item.ItemStack stack = p.getInventory().getItem(i);
				if (!stack.isEmpty()) {
					have.append(have.isEmpty() ? "" : ", ").append(i).append(':').append(stack.getCount()).append(' ')
						.append(stack.getHoverName().getString());
				}
			}
			final StringBuilder ground = new StringBuilder();
			for (net.minecraft.world.entity.item.ItemEntity drop : p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(HAND_X - 9, GROUND - 2, -9, HAND_X + 9, GROUND + 9, 13))) {
				ground.append(ground.isEmpty() ? "" : ", ").append(drop.getItem().getCount()).append(' ').append(drop.getItem().getHoverName().getString());
			}
			System.out.printf("[nanotech-test] grab: %s: inventory [%s]; on the ground [%s]; picked-up stat for cobblestone %d%n", when,
				have.length() > 400 ? have.substring(0, 400) + "..." : have, ground,
				p.getStats().getValue(net.minecraft.stats.Stats.ITEM_PICKED_UP.get(net.minecraft.world.item.Items.COBBLESTONE)));
		}));
	}

	/** Digs the block at {@code pos} holding attack, filming every tick; logs how many ticks it took. */
	private static int dig(final ClientGameTestContext context, final BlockPos pos, final String clip, final int frames) {
		final long[] started = {-1};
		final long[] broke = {-1};
		for (int frame = 0; frame < frames; frame++) {
			if (frame == 2) {
				context.getInput().holdKey(options -> options.keyAttack);
				context.runOnClient(client -> started[0] = client.level.getGameTime());
			}
			context.runOnClient(client -> {
				if (broke[0] < 0 && started[0] >= 0 && client.level.getBlockState(pos).isAir()) {
					broke[0] = client.level.getGameTime();
				}
			});
			if (broke[0] >= 0) {
				context.getInput().releaseKey(options -> options.keyAttack);
			}
			ActionScreenshots.snap(context, String.format("clip-%s-%02d", clip, frame));
			if (frame % 2 == 0) {
				final int f = frame;
				context.runOnClient(client -> {
					final com.jaymospowers.client.power.nanite.look.GrabLook.Pose grab = com.jaymospowers.client.power.nanite.look.GrabLook.update(client.player, 0.0F);
					if (grab.on()) {
						System.out.printf("[nanotech-test] grab: %s frame %d: arm out %.2f, %s, holding it %s, size %.2f%n", clip, f, grab.reach(),
							grab.items(), grab.held(), grab.size());
					}
				});
			}
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		final int ticks = broke[0] < 0 ? -1 : (int) (broke[0] - started[0]);
		System.out.printf("[nanotech-test] grab: %s: dug in %d ticks%n", clip, ticks);
		return ticks;
	}

	static void grab(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		clear(server);
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		FixedCamera.holdAttack = true;
		final BlockPos block = new BlockPos(HAND_X, GROUND + 1, 2);

		// 1. from the side (the grabbing arm's side: the left, for a right-handed player facing south)
		tp(server, HAND_X + 0.5, GROUND, 0.5, 0.0F, 10.0F);
		context.waitTicks(10);
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:stone");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		FixedCamera.set(HAND_X + 3.6, GROUND + 1.7, 1.3, 90.0F, 10.0F);
		context.waitTicks(5);
		final int side = dig(context, block, "grab-side", 30);
		inventory(server, "after digging stone");

		// 1b. from behind, the game's own third-person camera
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:stone");
		FixedCamera.active = false;
		context.waitTicks(5);
		dig(context, block, "grab-behind", 26);

		// 2. three-quarters from the front, a log this time
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:oak_log");
		FixedCamera.set(HAND_X + 2.2, GROUND + 1.9, 3.3, 149.0F, 12.0F);
		context.waitTicks(5);
		dig(context, block, "grab-front", 30);
		inventory(server, "after digging a log");

		// 3. a torch in the other hand: it goes along with the hand
		server.runCommand("item replace entity @p weapon.offhand with minecraft:torch");
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:dirt");
		FixedCamera.set(HAND_X + 3.6, GROUND + 1.7, 1.3, 90.0F, 10.0F);
		context.waitTicks(5);
		dig(context, block, "grab-torch", 26);
		server.runCommand("item replace entity @p weapon.offhand with minecraft:air");

		// 4. two different drops from one block (a potted flower: the pot and the flower)
		server.runCommand("setblock " + block.getX() + " " + GROUND + " " + block.getZ() + " minecraft:potted_poppy");
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:air");
		tp(server, HAND_X + 0.5, GROUND, 0.5, 0.0F, 35.0F);
		context.waitTicks(5);
		dig(context, new BlockPos(block.getX(), GROUND, block.getZ()), "grab-pot", 22);
		inventory(server, "after the potted flower");

		// 5. first person: the arm shoots out from the other bottom corner, the tool hand keeps digging
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, true);
		});
		tp(server, HAND_X + 0.5, GROUND, 0.5, 0.0F, 15.0F);
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:stone");
		context.waitTicks(8);
		final int first = dig(context, block, "grab-first", 30);
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:oak_log");
		tp(server, HAND_X + 0.5, GROUND, 0.5, -10.0F, 15.0F);
		context.waitTicks(5);
		dig(context, block, "grab-first-log", 30);

		// 6. digging faster than the arm can go and come back: six blocks, one every two ticks (the world breaks them for the
		//    player, the same way digging does), the arm going straight on from one to the next
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		tp(server, HAND_X + 0.5, GROUND, 0.5, 0.0F, 20.0F);
		server.runCommand("fill " + (HAND_X - 1) + " " + GROUND + " 2 " + (HAND_X + 1) + " " + (GROUND + 1) + " 2 minecraft:cobblestone");
		FixedCamera.set(HAND_X + 3.5, GROUND + 2.0, -1.2, 56.0F, 13.0F);
		context.waitTicks(8);
		final int[][] row = {{-1, 0}, {0, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};
		for (int frame = 0; frame < 30; frame++) {
			if (frame >= 2 && frame < 14 && frame % 2 == 0) {
				final int[] at = row[(frame - 2) / 2];
				server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p ->
					p.gameMode.destroyBlock(new BlockPos(HAND_X + at[0], GROUND + at[1], 2))));
			}
			ActionScreenshots.snap(context, String.format("clip-grab-fast-%02d", frame));
		}
		inventory(server, "after six blocks in twelve ticks");

		// 7. first person, the same
		server.runCommand("fill " + (HAND_X - 1) + " " + GROUND + " 2 " + (HAND_X + 1) + " " + (GROUND + 1) + " 2 minecraft:cobblestone");
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, true);
		});
		tp(server, HAND_X + 0.5, GROUND, 0.5, 0.0F, 30.0F);
		context.waitTicks(8);
		for (int frame = 0; frame < 26; frame++) {
			if (frame >= 2 && frame < 14 && frame % 2 == 0) {
				final int[] at = row[(frame - 2) / 2];
				server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p ->
					p.gameMode.destroyBlock(new BlockPos(HAND_X + at[0], GROUND + at[1], 2))));
			}
			ActionScreenshots.snap(context, String.format("clip-grab-fast-first-%02d", frame));
		}
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});

		// 8. a full inventory: no room, so it drops the usual way (and the arm stays put)
		server.runCommand("clear @a");
		for (int slot = 0; slot < 36; slot++) {
			server.runCommand("item replace entity @p container." + slot + " with minecraft:dirt 64");
		}
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:stone");
		tp(server, HAND_X + 0.5, GROUND, 0.5, 0.0F, 10.0F);
		FixedCamera.set(HAND_X + 3.6, GROUND + 1.7, 1.3, 90.0F, 10.0F);
		context.waitTicks(8);
		dig(context, block, "grab-full", 24);
		inventory(server, "full inventory (one slot left empty for the hand)");

		// 9. holding something: the hand isn't a nano tool, nothing is grabbed (it drops)
		server.runCommand("clear @a");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:stone_pickaxe");
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:stone");
		context.waitTicks(5);
		dig(context, block, "grab-pickaxe", 30);
		inventory(server, "dug with a real pickaxe in hand");

		// 10. a seeded block with a torch on its side: the block, the Seed Nanites that drop out of it and the torch all come in
		server.runCommand("clear @a");
		server.runCommand("kill @e[type=item]");
		server.runCommand("setblock " + block.getX() + " " + block.getY() + " " + block.getZ() + " minecraft:dirt");
		server.runCommand("setblock " + (block.getX() + 1) + " " + block.getY() + " " + block.getZ() + " minecraft:wall_torch[facing=east]");
		server.runOnServer(s -> com.jaymospowers.power.nanite.seed.SeedServer.seedBlock(s.getPlayerList().getPlayers().get(0), block, net.minecraft.core.Direction.UP,
			new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES, 16)));
		context.waitTicks(5);
		dig(context, block, "grab-seeded", 26);
		inventory(server, "after a seeded dirt block with a torch on its side");

		server.runCommand("clear @a");
		server.runCommand("kill @e[type=item]");
		FixedCamera.active = false;
		FixedCamera.holdAttack = false;
		System.out.printf("[nanotech-test] grab: digging stone took %d ticks from the side, %d in first person%n", side, first);
	}
}
