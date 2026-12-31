package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/** The joined land: every world has its share of it. */
public class PangaeaTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(java.util.Locale.ROOT, what, args));
		}
	}

	@GameTest
	public void everyWorldHasItsShare(final GameTestHelper helper) {
		for (long seed = 1; seed < 9; seed++) {
			for (List<World> joined : List.of(List.of(World.NETHER, World.AETHER, World.FELL), List.of(World.NETHER, World.AETHER, World.FELL, World.MOON, World.GLACIA),
				List.of(World.values()))) {
				PangaeaPlan plan = new PangaeaPlan(seed * 7919L, 500, -900, joined);
				Map<World, Integer> count = new EnumMap<>(World.class);
				plan.pieces().values().forEach(world -> count.merge(world, 1, Integer::sum));
				int all = plan.pieces().size();
				check(helper, all >= 35 && all <= 80, "seed %s: %s pieces", seed, all);
				check(helper, count.get(World.OVERWORLD) >= all * 0.25 && count.get(World.OVERWORLD) <= all * 0.45, "seed %s: the Overworld keeps about a third, not %s of %s",
					seed, count.get(World.OVERWORLD), all);
				for (World world : joined) {
					check(helper, count.getOrDefault(world, 0) >= 1, "seed %s: %s should have a piece: %s", seed, world, count);
				}
				check(helper, count.get(World.FELL) == 1, "seed %s: the world that fell has one piece", seed);
				check(helper, count.keySet().stream().allMatch(world -> world == World.OVERWORLD || joined.contains(world)), "seed %s: no world that wasn't lost: %s", seed, count);
				Spot middle = plan.at(500, -900), same = new PangaeaPlan(seed * 7919L, 500, -900, joined).at(500, -900);
				check(helper, middle.equals(same), "seed %s: it should be the same land every time it's worked out", seed);
				check(helper, middle.land() && !plan.at(6500, -900).land(), "seed %s: land in the middle and sea far out", seed);
			}
		}
		helper.succeed();
	}

	/** A world that comes down later takes one piece nobody has been on, inland or out in the sea, and nothing else about the land changes. */
	@GameTest
	public void aWorldComesDownWhereNobodyHasBeen(final GameTestHelper helper) {
		List<World> joined = List.of(World.NETHER, World.AETHER, World.FELL);
		for (long seed = 1; seed < 5; seed++) {
			PangaeaPlan plan = new PangaeaPlan(seed * 7919L, 0, 0, joined);
			it.unimi.dsi.fastutil.longs.LongArrayList made = new it.unimi.dsi.fastutil.longs.LongArrayList();
			for (int x = -20; x <= 20; x++) {
				for (int z = -20; z <= 20; z++) {
					made.add(net.minecraft.world.level.ChunkPos.pack(x, z));
				}
			}
			int[] cell = PangaeaLanding.where(plan, made, World.CULLET);
			check(helper, cell != null && plan.pieces().get(PangaeaPlan.key(cell[0], cell[1])) == World.OVERWORLD, "seed %s: it should come down on a piece of the old land", seed);
			// (and with all of the land walked over, in the sea)
			for (int x = -300; x <= 300; x += 3) {
				for (int z = -300; z <= 300; z += 3) {
					if (plan.at(x << 4, z << 4).land()) {
						made.add(net.minecraft.world.level.ChunkPos.pack(x, z));
					}
				}
			}
			int[] sea = PangaeaLanding.where(plan, made, World.CULLET);
			check(helper, sea != null && !plan.pieces().containsKey(PangaeaPlan.key(sea[0], sea[1])), "seed %s: with no land left it should make its own", seed);
			PangaeaPlan after = new PangaeaPlan(seed * 7919L, 0, 0, joined, List.of(new PangaeaPlan.Landed(World.CULLET, cell[0], cell[1]), new PangaeaPlan.Landed(World.WORKS, sea[0], sea[1])));
			int dry = 0;
			for (int x = -5200; x <= 5200; x += 80) {
				for (int z = -5200; z <= 5200; z += 80) {
					Spot was = plan.at(x, z), is = after.at(x, z);
					if (is.world() == World.WORKS) {
						dry += is.land() ? 1 : 0;
					} else if (is.world() != World.CULLET) {
						check(helper, was.equals(is), "seed %s: %s %s shouldn't have changed", seed, x, z);
					}
				}
			}
			check(helper, dry > 20, "seed %s: there should be land where it came down in the sea, not %s", seed, dry);
		}
		helper.succeed();
	}

	/** The Maw's ruins and Los Perrito have a piece each, side by side, and lands that joined without them are as they were. */
	@GameTest
	public void theMawAndItsCityLieSideBySide(final GameTestHelper helper) {
		List<World> before = List.of(World.NETHER, World.AETHER, World.FELL, World.MOON), after = List.of(World.NETHER, World.AETHER, World.FELL, World.MOON, World.MAW, World.PERRITO);
		check(helper, World.WORKS.ordinal() == 16 && World.WORKS.shore() != null && World.MAW.shore() == null && !World.PERRITO.peopled(), "the Maw's two come after every world there was, and nobody lives on them");
		for (long seed = 1; seed < 9; seed++) {
			PangaeaPlan with = new PangaeaPlan(seed * 7919L, 0, 0, after);
			int[] maw = piece(with, World.MAW), city = piece(with, World.PERRITO);
			check(helper, maw != null && city != null && Math.abs(maw[0] - city[0]) + Math.abs(maw[1] - city[1]) == 1, "seed %s: they should lie side by side", seed);
			for (int[] cell : new int[][] {maw, city}) {
				double[] heart = with.heart(cell[0], cell[1]);
				check(helper, with.shore((int) heart[0], (int) heart[1]) > 400.0, "seed %s: a city needs land round it", seed);
			}
			// (on lands that joined before there were any, one comes down and then the other by it)
			PangaeaPlan without = new PangaeaPlan(seed * 7919L, 0, 0, before);
			it.unimi.dsi.fastutil.longs.LongArrayList made = new it.unimi.dsi.fastutil.longs.LongArrayList();
			made.add(net.minecraft.world.level.ChunkPos.pack(0, 0));
			int[] first = PangaeaLanding.where(without, made, World.MAW);
			PangaeaPlan one = new PangaeaPlan(seed * 7919L, 0, 0, before, List.of(new PangaeaPlan.Landed(World.MAW, first[0], first[1])));
			int[] second = PangaeaLanding.where(one, made, World.PERRITO);
			PangaeaPlan both = new PangaeaPlan(seed * 7919L, 0, 0, before, List.of(new PangaeaPlan.Landed(World.MAW, first[0], first[1]), new PangaeaPlan.Landed(World.PERRITO, second[0], second[1])));
			int changed = 0;
			for (Map.Entry<Long, World> piece : without.pieces().entrySet()) {
				changed += both.pieces().get(piece.getKey()) == piece.getValue() ? 0 : 1;
			}
			check(helper, changed <= 2, "seed %s: %s pieces changed when two came down", seed, changed);
		}
		helper.succeed();
	}

	/** The joined land is a fifth heavier than its pieces' own worlds: a jump that cleared a block still does, falls hurt by the weight, and the heavy pieces train. */
	@GameTest
	public void heavyLandWeighsOnEverything(final GameTestHelper helper) {
		check(helper, climbs(PangaeaRules.HEAVIER, 0.0) > 1.02, "an ordinary jump should still clear a block, climbs %s", climbs(PangaeaRules.HEAVIER, 0.0));
		double solmere = climbs(PangaeaRules.HEAVIER * Solmere.GRAVITY, Solmere.JUMP);
		check(helper, solmere > 1.01, "and on Solmere's piece, climbs %s", solmere);
		check(helper, ZFighterSpace.fallHurts(PangaeaRules.HEAVIER) == PangaeaRules.HEAVIER && ZFighterSpace.fallHurts(9.0) == ZFighterSpace.MOST_FALL && ZFighterSpace.fallHurts(0.4) == 1.0,
			"a fall should hurt by the weight, up to a most, and never less for light ground");
		double rustfall = ZFighterSpace.weight(ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL].level());
		check(helper, ZFighterSpace.training(rustfall, 1.0) == ZFighterSpace.RUSTFALL_TRAINING && ZFighterSpace.training(rustfall, 0.0) == 1.0F, "Rustfall's piece should train as Rustfall does");
		float solmeri = ZFighterSpace.training(ZFighterSpace.weight(Solmere.LEVEL), 1.0);
		check(helper, solmeri > 1.2F && solmeri < ZFighterSpace.RUSTFALL_TRAINING, "Solmere's piece should train less than Rustfall's, trains %s", solmeri);
		check(helper, ZFighterSpace.training(ZFighterSpace.weight(ZFighterSpace.DESTS[ZFighterSpace.MOON].level()), 1.0) == 1.0F, "light ground should take nothing away");
		helper.succeed();
	}

	/** How high a player's jump goes under {@code weight} times home's pull, their jump this much stronger. */
	private static double climbs(final double weight, final double stronger) {
		double up = 0.42 * (1.0 + stronger), y = 0.0;
		while (up > 0.0) {
			y += up;
			up = (up - 0.08 * weight) * 0.98;
		}
		return y;
	}

	/** The Spared's two halves lie either side of a seam, the east of it to the east, and each comes for the other first. */
	@GameTest
	public void theSparedComesInTwoHalves(final GameTestHelper helper) {
		List<World> before = List.of(World.NETHER, World.AETHER, World.FELL, World.MAW, World.PERRITO), after = new java.util.ArrayList<>(before);
		after.add(World.SPARED_WEST);
		after.add(World.SPARED_EAST);
		check(helper, World.SPARED_EAST.peopled() && World.SPARED_WEST.peopled() && World.SPARED_EAST.shore() == null && World.SPARED_EAST.other() == World.SPARED_WEST, "both halves have people");
		for (long seed = 1; seed < 9; seed++) {
			PangaeaPlan with = new PangaeaPlan(seed * 7919L, 0, 0, after);
			int[] east = piece(with, World.SPARED_EAST), west = piece(with, World.SPARED_WEST);
			check(helper, east != null && west != null && east[0] == west[0] + 1 && east[1] == west[1], "seed %s: the east of it should lie just to the east", seed);
			check(helper, with.pieces().values().stream().filter(World::half).count() == 2, "seed %s: there are only the two", seed);
			PangaeaHolds.Hold hold = new PangaeaHolds.Hold(World.SPARED_EAST, east[0], east[1], BlockPos.ZERO, "", false, new net.minecraft.nbt.CompoundTag(), false, 8, "", List.of(), 0L, Map.of());
			PangaeaHolds.Hold first = PangaeaHolds.across(helper.getLevel(), with, hold);
			check(helper, first != null && first.world() == World.SPARED_WEST && first.cellX() == west[0], "seed %s: the other half comes first", seed);
			check(helper, PangaeaHolds.across(helper.getLevel(), with, hold.under("SPARED_WEST")) == null, "seed %s: not once they've got it", seed);
			// (lost after the lands had joined: they come down together)
			PangaeaPlan without = new PangaeaPlan(seed * 7919L, 0, 0, before);
			it.unimi.dsi.fastutil.longs.LongArrayList made = new it.unimi.dsi.fastutil.longs.LongArrayList();
			made.add(net.minecraft.world.level.ChunkPos.pack(0, 0));
			int[] one = PangaeaLanding.where(without, made, World.SPARED_EAST);
			int[] two = PangaeaLanding.where(new PangaeaPlan(seed * 7919L, 0, 0, before, List.of(new PangaeaPlan.Landed(World.SPARED_EAST, one[0], one[1]))), made, World.SPARED_WEST);
			check(helper, two[0] == one[0] - 1 && two[1] == one[1], "seed %s: the west of it came down somewhere else", seed);
		}
		helper.succeed();
	}

	private static int[] piece(final PangaeaPlan plan, final World world) {
		return plan.pieces().entrySet().stream().filter(piece -> piece.getValue() == world).map(piece -> new int[] {(int) (piece.getKey() >> 32), piece.getKey().intValue()})
			.findFirst().orElse(null);
	}

	@GameTest
	public void aHoldIsOfBlocksThereAre(final GameTestHelper helper) {
		for (String block : PangaeaCamps.blocks()) {
			check(helper, !com.jaymospowers.power.zfighter.wroth.WrothPlan.state(block).isAir(), "there's no block called %s", block);
		}
		helper.succeed();
	}

	/** What a hold's people think of you outlasts being paid for it. */
	@GameTest
	public void aHoldRemembersWhoStoodWithIt(final GameTestHelper helper) {
		java.util.UUID player = java.util.UUID.randomUUID();
		PangaeaHolds.Hold hold = new PangaeaHolds.Hold(World.NETHER, 1, -2, net.minecraft.core.BlockPos.ZERO, "Asha", true, new net.minecraft.nbt.CompoundTag(), false, 9, "", List.of(), 0L, Map.of());
		hold = hold.stands(player, 1).stands(player, 1).stands(player, -2);
		check(helper, hold.standing().get(player.toString()) == 0, "nothing's owed once it's paid: %s", hold.standing());
		check(helper, hold.standing().get(PangaeaHolds.EVER + player) == 2, "both raiders are remembered: %s", hold.standing());
		var saved = PangaeaHolds.Hold.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, hold).getOrThrow();
		check(helper, PangaeaHolds.Hold.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().equals(hold), "a hold should come back from the disk as it was");
		check(helper, hold.bereft(false).grown(5L).men() == 10 && !hold.bereft(false).grown(5L).dead(), "somebody new stands up for it when it grows");
		helper.succeed();
	}
}
