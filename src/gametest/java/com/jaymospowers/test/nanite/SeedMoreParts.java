package com.jaymospowers.test.nanite;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.item.NanoItems;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Seed Nanites that move and come out (NANOTECH_ONLY=seedfall, magnet): seeded gravel, sand and concrete powder keep
 * their nanites as they fall (set down in the air, undermined, into water), a falling one that breaks drops them, a
 * piston carries them along; and the Nanite Magnet pulls them back out of a block or a pond, with what it gives back.
 */
@SuppressWarnings("UnstableApiUsage")
final class SeedMoreParts {
	private SeedMoreParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = -7400;

	private static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	private static void clear(final TestServerContext server) {
		server.runCommand("fill " + (X - 10) + " " + (GROUND - 4) + " -6 " + (X + 10) + " " + (GROUND - 1) + " 24 minecraft:grass_block");
		server.runCommand("fill " + (X - 10) + " " + GROUND + " -6 " + (X + 10) + " " + (GROUND + 10) + " 24 minecraft:air");
		server.runCommand("kill @e[type=!player]");
	}

	private static void seed(final TestServerContext server, final BlockPos pos) {
		server.runOnServer(s -> SeedServer.seedBlock(player(s), pos, Direction.UP, new ItemStack(NanoItems.SEED_NANITES, 16)));
	}

	/** What's at this spot, and whether it's seeded. */
	private static String at(final TestServerContext server, final BlockPos pos) {
		final String[] out = {""};
		server.runOnServer(s -> out[0] = s.overworld().getBlockState(pos).getBlock().getName().getString()
			+ (SeedData.of(s.overworld()).get(pos.asLong()) != null ? " (seeded)" : " (no nanites)"));
		return out[0];
	}

	/** Every seeded spot in the area, x relative to it, y to the ground. */
	private static String seeded(final TestServerContext server) {
		final StringBuilder out = new StringBuilder();
		server.runOnServer(s -> {
			final ServerLevel level = s.overworld();
			for (BlockPos pos : BlockPos.betweenClosed(X - 10, GROUND - 4, -6, X + 10, GROUND + 10, 24)) {
				if (SeedData.of(level).get(pos.asLong()) != null) {
					out.append(String.format(Locale.ROOT, " %s@(%d,%d,%d)", level.getBlockState(pos).getBlock().getName().getString(), pos.getX() - X,
						pos.getY() - GROUND, pos.getZ()));
				}
			}
		});
		return out.isEmpty() ? " none" : out.toString();
	}

	private static String items(final TestServerContext server) {
		final StringBuilder out = new StringBuilder();
		server.runOnServer(s -> {
			for (ItemEntity item : s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(X - 12, GROUND - 5, -8, X + 12, GROUND + 12, 26))) {
				out.append(out.isEmpty() ? "" : ", ").append(item.getItem().getCount()).append(' ').append(item.getItem().getHoverName().getString());
			}
		});
		return out.isEmpty() ? "none" : out.toString();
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

	/** Forgets every seeded spot around here (left over from the parts before). */
	private static void forgetSeeds(final TestServerContext server) {
		server.runOnServer(s -> {
			final ServerLevel level = s.overworld();
			final SeedData seeds = SeedData.of(level);
			for (BlockPos pos : BlockPos.betweenClosed(X - 10, GROUND - 4, -6, X + 10, GROUND + 10, 24)) {
				if (seeds.get(pos.asLong()) != null) {
					seeds.remove(level, pos.asLong());
				}
			}
		});
	}

	/** What the player's carrying (or "nothing"). */
	private static String carried(final TestServerContext server) {
		final String[] out = {"nothing"};
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(com.jaymospowers.power.nanite.seed.NaniteMass.class,
			new AABB(X - 30, GROUND - 10, -30, X + 30, GROUND + 30, 50)).forEach(m -> out[0] = m.blocks().count() + " blocks, "
				+ (m.mode() == com.jaymospowers.power.nanite.seed.NaniteMass.CARRIED ? "carried" : "mode " + m.mode())));
		return out[0];
	}

	/** Lifts what's here (looking at this point, empty hand), then sets it down on the grass at the other point. */
	private static void liftAndSet(final ClientGameTestContext context, final TestServerContext server, final String what, final BlockPos low,
		final double lookX, final double lookY, final double lookZ, final double setX, final double setZ) {
		server.runCommand("kill @e[type=item]");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", low.getX() + 0.5, GROUND, 3.5));
		context.waitTicks(10);
		lookAtPoint(context, lookX, lookY, lookZ);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(12);
		System.out.printf("[nanotech-test] seedlift: lifted %s: carrying %s; on the ground: %s; left there: %s, %s%n", what, carried(server),
			items(server), at(server, low), at(server, low.above()));
		lookAtPoint(context, setX, GROUND, setZ);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] seedlift: set %s down: carrying %s; on the ground: %s; seeded now:%s%n", what, carried(server),
			items(server), seeded(server));
	}

	/**
	 * Lifting and setting down seeded things that rest on each other (NANOTECH_ONLY=seedlift): a seeded poppy on its
	 * seeded dirt, lifted by the dirt (the dirt goes first), a rose bush with both halves seeded, and a poppy that isn't
	 * seeded on seeded dirt (that one falls off, the usual way). Nothing may drop that is also carried.
	 */
	static void lift(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		// (go there first: the world only builds where it's loaded)
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		clear(server);
		forgetSeeds(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, false);
		});
		// 1. a seeded poppy on seeded dirt
		final BlockPos dirt = new BlockPos(X, GROUND, 6);
		server.runCommand("setblock " + X + " " + GROUND + " 6 minecraft:dirt");
		server.runCommand("setblock " + X + " " + (GROUND + 1) + " 6 minecraft:poppy");
		seed(server, dirt);
		seed(server, dirt.above());
		liftAndSet(context, server, "a seeded poppy with its seeded dirt", dirt, X + 0.5, GROUND + 0.5, 6.0, X + 0.5, 9.5);
		// 2. a seeded torch on the side of seeded stone, lifted by the stone
		final BlockPos stone = new BlockPos(X - 4, GROUND, 6);
		server.runCommand("setblock " + stone.getX() + " " + GROUND + " 6 minecraft:stone");
		server.runCommand("setblock " + stone.getX() + " " + GROUND + " 5 minecraft:wall_torch[facing=north]");
		seed(server, stone);
		seed(server, stone.north());
		liftAndSet(context, server, "seeded stone with a seeded torch on its side", stone, X - 3.5, GROUND + 0.9, 6.0, X - 3.5, 9.5);
		// 3. a poppy that isn't seeded, on seeded dirt: it falls off as an item, the usual way
		final BlockPos under = new BlockPos(X + 4, GROUND, 6);
		server.runCommand("setblock " + under.getX() + " " + GROUND + " 6 minecraft:dirt");
		server.runCommand("setblock " + under.getX() + " " + (GROUND + 1) + " 6 minecraft:poppy");
		seed(server, under);
		liftAndSet(context, server, "seeded dirt under a poppy that isn't", under, X + 4.5, GROUND + 0.5, 6.0, X + 4.5, 9.5);
		// 4. a seeded poppy on its own (its dirt isn't seeded), set down on stone: it can't stay there, so you keep it;
		// then on grass, where it can
		final BlockPos lone = new BlockPos(X + 8, GROUND, 6);
		server.runCommand("setblock " + lone.getX() + " " + GROUND + " 6 minecraft:poppy");
		server.runCommand("setblock " + lone.getX() + " " + (GROUND - 1) + " 9 minecraft:stone");
		seed(server, lone);
		server.runCommand("kill @e[type=item]");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", lone.getX() + 0.5, GROUND, 3.5));
		context.waitTicks(10);
		lookAtPoint(context, lone.getX() + 0.5, GROUND + 0.3, 6.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(12);
		System.out.printf("[nanotech-test] seedlift: lifted a seeded poppy on its own: carrying %s; on the ground: %s; left there: %s%n", carried(server),
			items(server), at(server, lone));
		lookAtPoint(context, lone.getX() + 0.5, GROUND, 9.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		final String said = ActionScreenshots.overlayNow(context);
		context.waitTicks(36);
		System.out.printf("[nanotech-test] seedlift: tried to set it down on stone: carrying %s; message \"%s\"; on the stone %s; on the ground: %s%n",
			carried(server), said, at(server, new BlockPos(lone.getX(), GROUND, 9)), items(server));
		lookAtPoint(context, lone.getX() + 0.5, GROUND, 11.5);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(40);
		System.out.printf("[nanotech-test] seedlift: set it down on grass instead: carrying %s; on the grass %s; on the ground: %s%n",
			carried(server), at(server, new BlockPos(lone.getX(), GROUND, 11)), items(server));
		server.runCommand("kill @e[type=item]");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	static void fall(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		clear(server);
		forgetSeeds(server);
		server.runCommand("gamemode survival @a");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.waitTicks(10);

		// 1. seeded gravel on a dirt post: take the post away and it falls, nanites and all
		final BlockPos gravel = new BlockPos(X, GROUND + 3, 6);
		server.runCommand("fill " + X + " " + GROUND + " 6 " + X + " " + (GROUND + 2) + " 6 minecraft:dirt");
		server.runCommand("setblock " + X + " " + (GROUND + 3) + " 6 minecraft:gravel");
		seed(server, gravel);
		context.waitTicks(3);
		System.out.printf("[nanotech-test] seedfall: gravel on a post: %s%n", at(server, gravel));
		ActionScreenshots.lookFrom(X + 4.5, GROUND + 2.0, 3.0, X + 0.5, GROUND + 1.5, 6.5);
		server.runCommand("fill " + X + " " + GROUND + " 6 " + X + " " + (GROUND + 2) + " 6 minecraft:air");
		for (int frame = 0; frame < 16; frame++) {
			ActionScreenshots.snap(context, String.format("clip-seedfall-gravel-%02d", frame));
		}
		System.out.printf("[nanotech-test] seedfall: post taken away: up there %s; on the ground %s; seeded spots:%s%n", at(server, gravel),
			at(server, new BlockPos(X, GROUND, 6)), seeded(server));

		// 2. seeded concrete powder dropping into water: concrete, with the nanites in it
		server.runCommand("fill " + (X + 3) + " " + (GROUND - 1) + " 6 " + (X + 3) + " " + (GROUND - 1) + " 6 minecraft:water");
		server.runCommand("setblock " + (X + 3) + " " + (GROUND + 2) + " 6 minecraft:dirt");
		server.runCommand("setblock " + (X + 3) + " " + (GROUND + 3) + " 6 minecraft:cyan_concrete_powder");
		seed(server, new BlockPos(X + 3, GROUND + 3, 6));
		context.waitTicks(3);
		server.runCommand("setblock " + (X + 3) + " " + (GROUND + 2) + " 6 minecraft:air");
		context.waitTicks(40);
		System.out.printf("[nanotech-test] seedfall: concrete powder into water: in the water now %s; seeded spots:%s%n",
			at(server, new BlockPos(X + 3, GROUND - 1, 6)), seeded(server));

		// 3. seeded sand landing on a torch: it breaks, and drops its nanites with it
		server.runCommand("kill @e[type=item]");
		server.runCommand("setblock " + (X - 3) + " " + GROUND + " 6 minecraft:torch");
		server.runCommand("setblock " + (X - 3) + " " + (GROUND + 2) + " 6 minecraft:dirt");
		server.runCommand("setblock " + (X - 3) + " " + (GROUND + 3) + " 6 minecraft:sand");
		seed(server, new BlockPos(X - 3, GROUND + 3, 6));
		context.waitTicks(3);
		server.runCommand("setblock " + (X - 3) + " " + (GROUND + 2) + " 6 minecraft:air");
		context.waitTicks(40);
		System.out.printf("[nanotech-test] seedfall: sand onto a torch: on the ground there %s; dropped: %s%n",
			at(server, new BlockPos(X - 3, GROUND, 6)), items(server));
		server.runCommand("kill @e[type=item]");

		// 4. a piston pushes a seeded block along, and a sticky piston pulls it back
		final BlockPos piston = new BlockPos(X + 6, GROUND, 12);
		server.runCommand("setblock " + piston.getX() + " " + piston.getY() + " " + piston.getZ() + " minecraft:sticky_piston[facing=west]");
		server.runCommand("setblock " + (X + 5) + " " + GROUND + " 12 minecraft:stone_bricks");
		seed(server, new BlockPos(X + 5, GROUND, 12));
		context.waitTicks(3);
		server.runCommand("setblock " + (X + 7) + " " + GROUND + " 12 minecraft:redstone_block");
		context.waitTicks(10);
		System.out.printf("[nanotech-test] seedfall: pushed by a piston: where it was %s; one along %s%n", at(server, new BlockPos(X + 5, GROUND, 12)),
			at(server, new BlockPos(X + 4, GROUND, 12)));
		server.runCommand("setblock " + (X + 7) + " " + GROUND + " 12 minecraft:air");
		context.waitTicks(10);
		System.out.printf("[nanotech-test] seedfall: pulled back: where it is %s; where it was pushed %s%n", at(server, new BlockPos(X + 5, GROUND, 12)),
			at(server, new BlockPos(X + 4, GROUND, 12)));

		// 5. your scenario: lift seeded gravel and set it down in mid-air against a pillar: it drops, and keeps them
		server.runCommand("fill " + (X - 6) + " " + GROUND + " 12 " + (X - 6) + " " + (GROUND + 4) + " 12 minecraft:stone");
		server.runCommand("setblock " + (X - 2) + " " + GROUND + " 6 minecraft:gravel");
		seed(server, new BlockPos(X - 2, GROUND, 6));
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X - 1.5, GROUND, 3.5));
		context.waitTicks(5);
		lookAtPoint(context, X - 1.5, GROUND + 0.5, 6.0);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(12);
		// the side of the pillar, three blocks up: set it down there, in the air
		lookAtPoint(context, X - 5.0, GROUND + 3.5, 12.5);
		context.waitTicks(5);
		ActionScreenshots.lookFrom(X + 1.0, GROUND + 3.0, 7.0, X - 5.0, GROUND + 2.0, 12.5);
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 30; frame++) {
			ActionScreenshots.snap(context, String.format("clip-seedfall-place-%02d", frame));
		}
		System.out.printf("[nanotech-test] seedfall: lifted gravel set down in the air: seeded spots:%s%n", seeded(server));

		ActionScreenshots.playerCamera(context);
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	static void magnet(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		// (go there first: the world only builds where it's loaded)
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		clear(server);
		forgetSeeds(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});

		// the odds, from a lot of pulls
		server.runOnServer(s -> {
			final var table = s.reloadableRegistries().getLootTable(com.jaymospowers.power.nanite.seed.SeedMagnet.PULLED);
			final Map<String, Integer> outcomes = new TreeMap<>();
			final Map<String, Integer> totals = new TreeMap<>();
			final int pulls = 20000;
			for (int i = 0; i < pulls; i++) {
				final StringBuilder outcome = new StringBuilder();
				for (ItemStack drop : table.getRandomItems(new net.minecraft.world.level.storage.loot.LootParams.Builder(s.overworld())
					.create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.EMPTY))) {
					outcome.append(outcome.isEmpty() ? "" : " + ").append(drop.getCount()).append(' ').append(drop.getHoverName().getString());
					totals.merge(drop.getHoverName().getString(), drop.getCount(), Integer::sum);
				}
				outcomes.merge(outcome.isEmpty() ? "nothing" : outcome.toString(), 1, Integer::sum);
			}
			for (Map.Entry<String, Integer> entry : outcomes.entrySet()) {
				System.out.printf(Locale.ROOT, "[nanotech-test] magnet: odds: %s: %.2f%%%n", entry.getKey(), entry.getValue() * 100.0 / pulls);
			}
			for (Map.Entry<String, Integer> entry : totals.entrySet()) {
				System.out.printf(Locale.ROOT, "[nanotech-test] magnet: on average a pull gives %.3f %s%n", entry.getValue() / (double) pulls, entry.getKey());
			}
		});

		// 1. pull the nanites out of a seeded block: from the side
		final BlockPos block = new BlockPos(X, GROUND, 6);
		server.runCommand("setblock " + X + " " + GROUND + " 6 minecraft:mossy_cobblestone");
		seed(server, block);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 3.6));
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NanoItems.NANITE_MAGNET)));
		context.waitTicks(30);
		lookAtPoint(context, X + 0.5, GROUND + 0.5, 6.0);
		ActionScreenshots.lookFrom(X + 3.2, GROUND + 1.7, 3.6, X + 0.5, GROUND + 0.8, 5.2);
		context.waitTicks(3);
		ActionScreenshots.snap(context, "magnet-before");
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 16; frame++) {
			ActionScreenshots.snap(context, String.format("clip-magnet-pull-%02d", frame));
		}
		context.waitTicks(10);
		server.runOnServer(s -> {
			final ItemStack magnet = player(s).getMainHandItem();
			System.out.printf("[nanotech-test] magnet: pulled a block's nanites: the block %s; the magnet %s (worn %d of %d); dropped: %s%n",
				at(server, block), magnet.getHoverName().getString(), magnet.getDamageValue(), magnet.getMaxDamage(), items(server));
		});
		ActionScreenshots.playerCamera(context);

		// 2. first person, another block
		server.runCommand("kill @e[type=item]");
		server.runCommand("setblock " + (X + 1) + " " + GROUND + " 6 minecraft:oak_planks");
		seed(server, new BlockPos(X + 1, GROUND, 6));
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, true);
		});
		context.waitTicks(25);
		lookAtPoint(context, X + 1.5, GROUND + 0.5, 6.0);
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < 12; frame++) {
			ActionScreenshots.snap(context, String.format("clip-magnet-first-%02d", frame));
		}
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});

		// 3. not seeded, and someone else's
		server.runCommand("setblock " + (X - 1) + " " + GROUND + " 6 minecraft:stone");
		lookAtPoint(context, X - 0.5, GROUND + 0.5, 6.0);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		logMessage(context, "plain stone");
		server.runOnServer(s -> SeedData.of(s.overworld()).put(s.overworld(), new BlockPos(X - 1, GROUND, 6).asLong(),
			new SeedData.Seed(UUID.randomUUID(), false, Optional.empty())));
		context.waitTicks(4);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(4);
		logMessage(context, "someone else's nanites");
		System.out.printf("[nanotech-test] magnet: someone else's are still in: %s%n", at(server, new BlockPos(X - 1, GROUND, 6)));

		// 4. a seeded pond: the magnet takes them out of all of it at once
		server.runCommand("fill " + (X - 4) + " " + (GROUND - 1) + " 10 " + (X - 2) + " " + (GROUND - 1) + " 12 minecraft:water");
		server.runOnServer(s -> com.jaymospowers.power.nanite.seed.SeedServer.seedWater(player(s), new BlockPos(X - 3, GROUND - 1, 11),
			new ItemStack(NanoItems.SEED_NANITES, 4)));
		context.waitTicks(4);
		System.out.printf("[nanotech-test] magnet: a seeded pond:%s%n", seeded(server).replaceAll("Mossy Cobblestone@\\S+|Oak Planks@\\S+|Stone@\\S+", ""));
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X - 2.5, GROUND, 8.5));
		context.waitTicks(5);
		lookAtPoint(context, X - 2.5, GROUND - 0.1, 11.0);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		System.out.printf("[nanotech-test] magnet: after pulling from the pond, still seeded:%s%n", seeded(server));

		server.runCommand("clear @a");
		server.runCommand("kill @e[type=item]");
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
	}

	private static void logMessage(final ClientGameTestContext context, final String what) {
		context.runOnClient(client -> {
			final net.minecraft.network.chat.Component shown = ((com.jaymospowers.client.power.nanite.mixin.HudAccessor) client.gui.hud).nanotech$getOverlayMessage();
			System.out.printf("[nanotech-test] magnet: on %s it says: %s%n", what, shown == null ? "-" : shown.getString());
		});
	}
}
