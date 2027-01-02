package com.jaymoskingdoms;

import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.beasts.WildBoar;
import com.jaymoskingdoms.blossomland.BlossomAnimals;
import com.jaymoskingdoms.blossomland.CraneNest;
import com.jaymoskingdoms.blossomland.SnowMonkey;
import java.util.List;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;

/** The snow monkeys at the stall ({@link StallRaids}), and the boar in the paddy and the folk who plant it again ({@link Paddies}). */
public final class MohkneeAnimalTests {
	private static final String DAY = "jaymoskingdoms-test:mohknee_animals_day", NIGHT = "jaymoskingdoms-test:mohknee_animals_night";
	private static int nextId = 950000;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A walled plot, solid a good way down, by a blossom village of its own ({@code claims}: on its land). A village, as a realm has a ruler who would see to a boar. */
	private static Faction town(final GameTestHelper helper, final String name, final boolean claims) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = -8; y <= 0; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
				if (x == 0 || x == 7 || z == 0 || z == 7) {
					for (int y = 1; y <= 4; y++) {
						helper.setBlock(new BlockPos(x, y, z), Blocks.GLASS);
					}
				}
			}
		}
		final BlockPos a = helper.absolutePos(new BlockPos(0, 1, 0)), b = helper.absolutePos(new BlockPos(7, 1, 7));
		final List<Long> land = !claims ? List.of() : BlockPos.betweenClosedStream(a, b).map(p -> ChunkPos.containing(p).pack()).distinct().toList();
		final Faction f = Faction.create(nextId++, FactionType.VILLAGE, name, DyeColor.RED, helper.absolutePos(new BlockPos(3, 1, 3)), land);
		Factions.put(helper.getLevel().getServer(), f);
		BlossomVillages.CLIMATES.put(f.id(), Climate.CHERRY);
		return f;
	}

	private static void forget(final GameTestHelper helper, final Faction f) {
		final MinecraftServer server = helper.getLevel().getServer();
		BlossomVillages.CLIMATES.remove(f.id());
		final ServerLevel over = Factions.level(server);
		over.setAttached(Factions.ALL, over.getAttachedOrElse(Factions.ALL, List.<Faction>of()).stream().filter(x -> x.id() != f.id()).toList());
	}

	/** A bed of mud under water with rice standing in it, x and z from 2 to 4, and its bank round it. */
	private static Block paddy(final GameTestHelper helper) {
		final Block rice = KitchenCompat.riceCrop();
		check(helper, rice != null, "Kitchen's rice is here");
		for (int x = 1; x <= 5; x++) {
			for (int z = 1; z <= 5; z++) {
				final boolean bank = x == 1 || x == 5 || z == 1 || z == 5;
				helper.setBlock(new BlockPos(x, 0, z), bank ? Blocks.PACKED_MUD : Blocks.MUD);
				helper.setBlock(new BlockPos(x, 1, z), bank ? Blocks.PACKED_MUD : rice);
			}
		}
		return rice;
	}

	private static int plants(final GameTestHelper helper) {
		int n = 0;
		for (int x = 2; x <= 4; x++) {
			for (int z = 2; z <= 4; z++) {
				n += helper.getBlockState(new BlockPos(x, 1, z)).getBlock() instanceof CropBlock ? 1 : 0;
			}
		}
		return n;
	}

	@GameTest(skyAccess = true, environment = DAY, maxTicks = 900)
	public void aMonkeyRobsTheStall(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = town(helper, "Monkey Stall Test", true);
		final BlockPos shelf = new BlockPos(5, 1, 5), spare = new BlockPos(1, 1, 5);
		helper.setBlock(shelf, Blocks.BARREL);
		helper.setBlock(spare, Blocks.BARREL);
		final BlockPos a = helper.absolutePos(shelf);
		Works.update(level.getServer(), f.id(), s -> s.withBuilt(List.of(new Works.Built("stall", a.below(), a.above(2)))));
		final Container wares = (Container)level.getBlockEntity(a);
		wares.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
		wares.setItem(1, new ItemStack(Items.APPLE, 2));
		check(helper, StallRaids.wares(level, a, level.getBlockState(a)), "the stall's barrel is its wares");
		final BlockPos other = helper.absolutePos(spare);
		check(helper, !StallRaids.wares(level, other, level.getBlockState(other)), "a barrel that's no stall's isn't");
		final SnowMonkey monkey = (SnowMonkey)helper.spawn(BlossomAnimals.SNOW_MONKEY, new BlockPos(2, 1, 2));
		monkey.setAge(0);
		helper.runBeforeTestEnd(() -> forget(helper, f));
		helper.startSequence().thenWaitUntil(() -> check(helper, monkey.getMainHandItem().is(Items.APPLE), "it has an apple in its hand, not %s", monkey.getMainHandItem()))
			.thenExecute(() -> {
				check(helper, wares.getItem(1).getCount() == 1 && wares.getItem(0).getCount() == 4, "one apple is gone from the barrel, and nothing else");
				monkey.hurtServer(level, level.damageSources().generic(), 1.0F);
				check(helper, monkey.getMainHandItem().isEmpty(), "hit, it lets go");
				check(helper, !level.getEntitiesOfClass(ItemEntity.class, new AABB(a).inflate(12.0), i -> i.getItem().is(Items.APPLE)).isEmpty(), "and the apple is on the ground");
				monkey.discard();
				forget(helper, f);
			}).thenSucceed();
	}

	@GameTest(skyAccess = true, environment = NIGHT, maxTicks = 1200)
	public void boarDigUpThePaddy(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = town(helper, "Boar Paddy Test", false);
		paddy(helper);
		final BlockPos mid = helper.absolutePos(new BlockPos(3, 1, 3));
		helper.runBeforeTestEnd(() -> {
			level.setAttached(Paddies.DUG, List.of());
			forget(helper, f);
		});
		check(helper, mid.equals(Paddies.nearest(level, mid, 3)), "the field is found");
		// (a village's own folk come to it in time, and would drive the boar off)
		helper.onEachTick(() -> level.getEntitiesOfClass(Villager.class, new AABB(mid).inflate(12.0)).forEach(Villager::discard));
		helper.setBlock(new BlockPos(3, 3, 3), Blocks.LANTERN);
		// (the light is worked out beside the server's own thread, and gets there when it gets there)
		helper.startSequence().thenWaitUntil(() -> check(helper, Paddies.nearest(level, mid, 3) == null, "a lamp over it keeps it")).thenExecute(() -> {
			helper.setBlock(new BlockPos(3, 3, 3), Blocks.AIR);
		}).thenExecuteAfter(5, () -> {
			final WildBoar boar = (WildBoar)helper.spawn(Beasts.WILD_BOAR, new BlockPos(5, 2, 5));
			boar.setAge(0);
		}).thenWaitUntil(() -> {
			check(helper, plants(helper) == 5, "it has had its fill of four, %s of nine left", plants(helper));
			check(helper, level.getAttachedOrElse(Paddies.DUG, List.of()).size() == 4, "and they're remembered");
		}).thenExecuteAfter(300, () -> check(helper, plants(helper) == 5, "and it leaves the rest, %s", plants(helper))).thenExecute(() -> {
			level.setAttached(Paddies.DUG, List.of());
			forget(helper, f);
		}).thenSucceed();
	}

	@GameTest(skyAccess = true, environment = DAY, maxTicks = 1200)
	public void theFolkPlantItAgain(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = town(helper, "Replant Test", false);
		final Block rice = paddy(helper);
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(6, 1, 6));
		v.setAge(0);
		Paddies.dig(level, helper.absolutePos(new BlockPos(2, 1, 2)));
		Paddies.dig(level, helper.absolutePos(new BlockPos(4, 1, 3)));
		check(helper, plants(helper) == 7, "two are dug up");
		check(helper, helper.getBlockState(new BlockPos(2, 1, 2)).is(Blocks.WATER), "and the water stays in the paddy");
		helper.runBeforeTestEnd(() -> {
			v.discard();
			forget(helper, f);
		});
		helper.succeedWhen(() -> {
			check(helper, plants(helper) == 9, "all nine stand again, not %s", plants(helper));
			check(helper, helper.getBlockState(new BlockPos(2, 1, 2)).is(rice), "in rice");
			check(helper, level.getAttachedOrElse(Paddies.DUG, List.of()).isEmpty(), "and nothing is left to do");
			v.discard();
			forget(helper, f);
		});
	}
}
