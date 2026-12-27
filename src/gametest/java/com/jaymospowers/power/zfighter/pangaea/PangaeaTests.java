package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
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
}
