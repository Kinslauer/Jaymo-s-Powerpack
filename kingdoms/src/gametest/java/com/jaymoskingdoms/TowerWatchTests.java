package com.jaymoskingdoms;

import java.util.List;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The lookout in a Blossom village's watch tower ({@link TowerWatch}), and the straw hats on its farmers. */
public final class TowerWatchTests {
	/** The tower's middle on the plot, and how far out from its (imagined) village's bell that is. */
	private static final BlockPos MIDDLE = new BlockPos(4, 1, 4);
	private static final int OUT = BlossomVillages.WATCH_MIN + 3;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Faction village(final MinecraftServer server, final BlockPos bell, final Direction front) {
		final Faction village = Faction.create(Factions.nextId(server), FactionType.VILLAGE, "Lookout Test", DyeColor.RED, bell, List.of());
		Factions.put(server, village);
		WalledTowns.front(server, village.id(), front);
		return village;
	}

	/** Raises a tower as {@code BlossomVillages.watchTower} does; its village's bell would be {@link #OUT} the other way. */
	private static BlockPos raise(final GameTestHelper helper, final Faction village, final Direction front) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
			}
		}
		final BlockPos middle = helper.absolutePos(MIDDLE);
		final BlockPos corner = new CampBuildings.Placer(middle, front, 0).at(0, -1, -2);
		CampBuildings.place(level, Blossom.watchTower(Buildings.Kit.of(level, village, 7L, 7L)), new CampBuildings.Placer(corner, front, Blossom.WATCH_SIZE));
		return middle;
	}

	private static void clear(final GameTestHelper helper, final Faction village) {
		for (final BlockPos p : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(7, 14, 7)))) {
			helper.getLevel().setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		}
		final ServerLevel over = Factions.level(helper.getLevel().getServer());
		over.setAttached(Factions.ALL, over.getAttachedOrElse(Factions.ALL, List.<Faction>of()).stream().filter(f -> f.id() != village.id()).toList());
	}

	// (apart from everyone else's tests: it passes alone, and failed twice in a row among fifty others)
	@GameTest(environment = "jaymoskingdoms-test:tower_watch", skyAccess = true, maxTicks = 700)
	public void aLookoutKeepsTheTowerWithALamp(final GameTestHelper helper) {
		OpenSky.over(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Direction front = Direction.EAST;
		final BlockPos bell = helper.absolutePos(MIDDLE).relative(front.getOpposite(), OUT);
		final Faction village = village(server, bell, front);
		final BlockPos middle = raise(helper, village, front);
		final BlockPos deck = TowerWatch.find(level, bell, front);
		check(helper, middle.above(5).equals(deck), "the deck is five up the tower at %s, not %s", middle, deck);
		check(helper, TowerWatch.find(level, bell, front.getOpposite()) == null, "there is no tower the other way");

		final Worker w = TowerWatch.enlist(level, village);
		check(helper, w != null, "somebody takes the watch");
		final PathfinderMob mob = w.mob();
		check(helper, mob.blockPosition().equals(deck) && WallArchers.onPost(mob), "the lookout is posted on the deck, not %s", mob.blockPosition());
		check(helper, Factions.get(server, village.id()).holdings().count(Folk.ARCHER) == 1, "and counted once in the village");
		TowerWatch.lamp(mob, true);
		check(helper, mob.getItemBySlot(EquipmentSlot.OFFHAND).is(Items.LANTERN), "a lantern by night");
		TowerWatch.lamp(mob, false);
		check(helper, mob.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty(), "and none by day");

		helper.startSequence().thenExecuteAfter(100, () -> {
			check(helper, mob.isAlive() && mob.position().closerThan(Vec3.atBottomCenterOf(deck), WallArchers.LEASH + 1.0), "still on the deck, not %s from it",
				mob.position().subtract(Vec3.atBottomCenterOf(deck)));
			// down on the ground, out in front of the tower: they go round to the ladder and climb back up
			final Vec3 foot = Vec3.atBottomCenterOf(middle.relative(front, 3));
			mob.snapTo(foot.x, foot.y, foot.z);
		}).thenExecuteAfter(2, () -> check(helper, mob.getY() < deck.getY() - 3.0, "down on the ground, not at %s", mob.getY() - deck.getY()))
			.thenWaitUntil(() -> {
				check(helper, mob.onGround() && mob.getY() > deck.getY() - 0.6, "back up on the deck, not %s from it, path %s",
				mob.position().subtract(Vec3.atBottomCenterOf(deck)), mob.getNavigation().getPath());
			}).thenSucceed();
		helper.runBeforeTestEnd(() -> {
			mob.discard();
			clear(helper, village);
		});
	}

	@GameTest
	public void aFarmersHatIsPutOnOnce(final GameTestHelper helper) {
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(2, 1, 2));
		BlossomVillages.hat(v);
		check(helper, v.getItemBySlot(EquipmentSlot.HEAD).is(com.jaymoskingdoms.blossomland.BlossomDress.STRAW_HAT), "a straw hat");
		v.setItemSlot(EquipmentSlot.HEAD, net.minecraft.world.item.ItemStack.EMPTY);
		BlossomVillages.hat(v);
		check(helper, v.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "one that was taken stays taken");
		v.discard();
		helper.succeed();
	}
}
