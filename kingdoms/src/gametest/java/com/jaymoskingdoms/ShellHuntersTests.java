package com.jaymoskingdoms;

import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Bellwardens ({@link ShellHunters}): their hall, who's in it, and somebody they've brought home. Each in one tick, high over the plot, and cleared away. */
public final class ShellHuntersTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void clear(final ServerLevel level, final BlockPos hall) {
		for (final Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(hall).inflate(40.0, 12.0, 40.0), m -> m.entityTags().stream().anyMatch(t -> t.startsWith(ShellHunters.TAG)))) {
			mob.discard();
		}
		for (final BlockPos pos : BlockPos.betweenClosed(hall.offset(-2, -1, -2), hall.offset(17, 20, 28))) {
			if (!level.getBlockState(pos).isAir()) {
				level.removeBlockEntity(pos);
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
		ShellHunters.set(level.getServer(), ShellHunters.Hunt.NONE);
	}

	@GameTest
	public void theyBringYouHomeOnAChain(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos hall = helper.absolutePos(new BlockPos(0, 120, 0));
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		try {
			player.setGameMode(GameType.SURVIVAL);
			ShellHunters.build(level, hall);
			ShellHunters.set(level.getServer(), new ShellHunters.Hunt(Long.MAX_VALUE / 2, Long.MAX_VALUE / 2, Optional.of(hall), true, false, List.of(), List.of()));
			for (int i = 0; i < 3; i++) {
				check(helper, level.getBlockState(ShellHunters.cell(hall, i).offset(-1, 0, 2)).getBlock() instanceof DoorBlock, "cell %s should have its door", i);
				check(helper, level.getBlockState(ShellHunters.cell(hall, i).offset(0, 0, 2)).is(Blocks.IRON_BARS), "and its bars");
			}
			final int held = ShellHunters.people(level, hall);
			check(helper, held >= 2 && held <= 3 || !McaCompat.LOADED, "two or three should be locked up (%s)", held);
			final List<PathfinderMob> watch = level.getEntitiesOfClass(PathfinderMob.class, new AABB(hall).inflate(20.0), ShellHunters::warden);
			check(helper, watch.size() == 3 || !McaCompat.LOADED, "and three on watch (%s)", watch.size());

			player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
			player.getInventory().setItem(1, new ItemStack(Items.BREAD, 3));
			ShellHunters.locksUp(level, player, hall);
			check(helper, ShellHunters.held(player) && StoryHard.shackled(player) && Shackles.tethered(player), "they should be on the chain");
			check(helper, player.distanceToSqr(Vec3.atBottomCenterOf(ShellHunters.cell(hall, 2))) < 1.0, "in the far cell");
			check(helper, CaptiveConduct.reach(player) == ShellHunters.CHAIN, "on a short one (%s)", CaptiveConduct.reach(player));
			check(helper, level.getBlockEntity(hall.offset(ShellHunters.STORE)) instanceof Container barrel && barrel.getItem(0).is(Items.IRON_SWORD)
				&& player.getInventory().getItem(0).isEmpty(), "with their sword in the barrel");
			check(helper, player.getInventory().getItem(1).is(Items.BREAD), "and their bread still on them");
			for (final PathfinderMob warden : watch) {
				check(helper, CaptiveConduct.spares(warden, player), "those on watch leave them be there");
			}
			check(helper, !ShellHunters.wanted(player), "nobody's after them while they're held");
			ShellHunters.prisoners(level, level.getGameTime());
			StoryHard.free(player, "post");
			ShellHunters.prisoners(level, level.getGameTime());
			check(helper, !ShellHunters.held(player) && ShellHunters.wanted(player), "off the chain, they're theirs to catch again");
		} finally {
			StoryHard.release(player);
			player.discard();
			clear(level, hall);
		}
		helper.succeed();
	}

	/** The watch at work: somebody they want lies there, is bound, lifted, and comes to on the chain. */
	@GameTest(environment = "jaymoskingdoms-test:shell_capture", maxTicks = 700)
	public void theWatchTakesInWhoeverStruckThem(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos hall = helper.absolutePos(new BlockPos(0, 240, 0));
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(0.5, 2.0, 0.5));
		ShellHunters.build(level, hall);
		ShellHunters.people(level, hall);
		final BlockPos at = hall.offset(7, 1, 7);
		player.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		final PathfinderMob warden = level.getEntitiesOfClass(PathfinderMob.class, new AABB(hall).inflate(20.0), ShellHunters::warden).getFirst();
		warden.hurtServer(level, level.damageSources().playerAttack(player), 1.0F);
		final boolean out = PowersCompat.knockOut(level, player, 600);
		final boolean[] carried = new boolean[1], rose = new boolean[1];
		helper.onEachTick(() -> carried[0] |= PowersCompat.isCarried(player));
		helper.onEachTick(() -> rose[0] |= !Downed.isDowned(player) && !StoryHard.shackled(player));
		// (once the others, all in their first tick, have put away what they remembered)
		helper.runAfterDelay(5, () -> ShellHunters.set(level.getServer(), new ShellHunters.Hunt(Long.MAX_VALUE / 2, Long.MAX_VALUE / 2, Optional.of(hall), true, false, List.of(), List.of())));
		helper.runAfterDelay(1, () -> check(helper, out && ShellHunters.wanted(player), "whoever strikes one of them is wanted (out cold: %s)", out));
		helper.runAfterDelay(600, () -> {
			final boolean held = StoryHard.shackled(player) && StoryHard.shackleCamp(player) == ShellHunters.CAMP, lifted = carried[0], up = rose[0], alive = player.isAlive();
			final String how = "downed %s at %s, hunt %s, on watch %s".formatted(Downed.isDowned(player), player.position().subtract(Vec3.atLowerCornerOf(hall)), ShellHunters.hunt(level.getServer()).hall(),
				level.getEntitiesOfClass(PathfinderMob.class, new AABB(hall).inflate(20.0), ShellHunters::warden).stream().map(w -> w.position().subtract(Vec3.atLowerCornerOf(hall)) + (Downed.isDowned(w) ? " down" : "")).toList());
			StoryHard.release(player);
			level.getServer().getPlayerList().remove(player);
			clear(level, hall);
			check(helper, alive, "they should be alive");
			check(helper, lifted, "carried over a shoulder (%s)", how);
			check(helper, !up, "with nobody getting them up on the way (%s)", how);
			check(helper, held, "and on the chain (%s)", how);
			helper.succeed();
		});
	}

	@GameTest
	public void aTownspersonIsKeptForTheCellsAndKnowsTheWayBack(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos hall = helper.absolutePos(new BlockPos(0, 160, 0));
		// (one of MCA's, as anybody in a town is: it makes its own of a plain villager, somebody new)
		final Villager taken = McaCompat.talePerson(level, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))), null, true, "", false);
		final BlockPos from = taken.blockPosition();
		final var who = taken.getUUID();
		try {
			ShellHunters.holds(level, taken);
			check(helper, taken.isRemoved() && ShellHunters.hunt(level.getServer()).held().size() == 1, "they're carried off");
			ShellHunters.build(level, hall);
			ShellHunters.set(level.getServer(), ShellHunters.hunt(level.getServer()).hall(hall, true));
			ShellHunters.cells(level);
			check(helper, ShellHunters.hunt(level.getServer()).held().isEmpty(), "and into a cell once there is one");
			check(helper, level.getEntity(who) instanceof Villager v && v.isAlive() && v.blockPosition().closerThan(ShellHunters.cell(hall, 0), 8.0), "the same person");
			check(helper, from.equals(level.getEntity(who).getAttached(ShellHunters.FROM_HOME)), "who remembers where home is");
		} finally {
			if (level.getEntity(who) != null) {
				level.getEntity(who).discard();
			}
			clear(level, hall);
		}
		helper.succeed();
	}

	/** Powers' side: a host is rung free into a canister, which goes in a tank; and one who's gone bad turns on whoever's near, and can be brought back. */
	@GameTest
	public void whatTheyAskOfPowersIsThere(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos hall = helper.absolutePos(new BlockPos(0, 200, 0));
		final Villager host = helper.spawn(EntityTypes.VILLAGER, new BlockPos(2, 2, 2));
		try {
			check(helper, !ShellHunters.hunted(host), "nobody's after a plain villager");
			ShellHunters.powers("turnsBad", new Class<?>[] {ServerLevel.class, LivingEntity.class}, level, host);
			check(helper, ShellHunters.hunted(host), "one who's gone bad wears it");
			final Object canister = ShellHunters.powers("ringsOff", new Class<?>[] {LivingEntity.class}, host);
			check(helper, canister instanceof ItemStack stack && !stack.isEmpty(), "it's rung off into a canister (%s)", canister);
			check(helper, host.isAlive() && !ShellHunters.hunted(host), "and they're themselves again");
			final Object note = ShellHunters.powers("note", new Class<?>[] {ItemStack.class}, canister);
			check(helper, note instanceof String line && line.split(",", 4).length == 4, "which is remembered (%s)", note);
			ShellHunters.build(level, hall);
			ShellHunters.set(level.getServer(), ShellHunters.Hunt.NONE.hall(hall, true).canisters(List.of((String) note)));
			ShellHunters.stock(level, ShellHunters.hunt(level.getServer()), 0);
			check(helper, ShellHunters.hunt(level.getServer()).canisters().isEmpty(), "till it's in a tank");
		} finally {
			host.discard();
			clear(level, hall);
		}
		helper.succeed();
	}
}
