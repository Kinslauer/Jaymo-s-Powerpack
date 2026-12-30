package com.jaymospowers.power.zfighter.dimmet;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.jaymospowers.power.zfighter.farworld.FarWorld;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import java.util.Arrays;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** The one living world by the Black Reef ({@link Dimmet}): where it hangs, who knows of it, and what its people mind. */
public final class DimmetTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itHangsByTheReefAndClearOfEverything(final GameTestHelper helper) {
		final Vec3 at = SpaceFlight.centre(ZFighterSpace.DIMMET);
		check(helper, at != null && Hollow.over(at) && SpaceFlight.size(ZFighterSpace.DIMMET) == Dimmet.RADIUS, "it should be past the Hollow: %s", at);
		check(helper, at.distanceTo(Hollow.REEF) - Hollow.REEF_RADIUS - Dimmet.RADIUS > 1000.0, "and well off the Reef");
		for (final SpacePlaces.Place place : SpacePlaces.ALL) {
			check(helper, place.centre().distanceTo(at) - place.r() - Dimmet.RADIUS > 400.0, "%s hangs too near it", place.key());
		}
		check(helper, ZFighterSpace.COSTS.length == ZFighterSpace.DESTS.length && ZFighterSpace.LIFTS.length == ZFighterSpace.DESTS.length && PodFuel.NEEDED.length == ZFighterSpace.DESTS.length,
			"every world should have its cost, its lift and its fuel");
		check(helper, Arrays.stream(FarWorld.values()).allMatch(world -> world.dest != ZFighterSpace.DIMMET), "it has no veiled ore of its own");
		check(helper, Arrays.stream(Breath.AIRLESS).noneMatch(world -> world == ZFighterSpace.DIMMET), "and there's air");
		helper.succeed();
	}

	@GameTest
	public void onlyWhoeverIsToldKnows(final GameTestHelper helper) {
		// (the mock player counts as creative, and a creative pilot has every world on the map)
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		check(helper, !Dimmet.charted(player), "nobody knows of it");
		check(helper, Dimmet.chart(player) && !Dimmet.chart(player), "told once");
		check(helper, Dimmet.charted(player) && ZFighterSpace.charted(ZFighterSpace.readCharts(player), ZFighterSpace.DIMMET), "it should be on the map then");
		check(helper, !ZFighterSpace.charted(1 << ZFighterSpace.REEF, ZFighterSpace.DIMMET) && ZFighterSpace.charted(1 << ZFighterSpace.DIMMET, ZFighterSpace.DIMMET),
			"and knowing the Reef isn't knowing this");
		helper.succeed();
	}

	@GameTest
	public void theyMindALight(final GameTestHelper helper) {
		check(helper, Dimmet.shines(new ItemStack(Items.TORCH)) && Dimmet.shines(new ItemStack(Items.LANTERN)) && Dimmet.shines(new ItemStack(Items.LAVA_BUCKET)), "a torch, a lantern and lava shine");
		check(helper, !Dimmet.shines(new ItemStack(Items.BREAD)) && !Dimmet.shines(new ItemStack(Items.COBBLESTONE)) && !Dimmet.shines(ItemStack.EMPTY), "bread, stone and nothing don't");
		helper.succeed();
	}

	@GameTest
	public void theVillageStandsOnLevelGround(final GameTestHelper helper) {
		for (final long seed : new long[] {0L, 7L, -99L}) {
			final DimmetLand land = DimmetLand.of(seed);
			for (int x = -DimmetVillage.REACH; x <= DimmetVillage.REACH; x += 3) {
				for (int z = -DimmetVillage.REACH; z <= DimmetVillage.REACH; z += 3) {
					if (Math.hypot(x, z) <= DimmetVillage.REACH) {
						check(helper, land.ground(x, z) == DimmetVillage.FLOOR - 1, "the green isn't level at %s, %s", x, z);
					}
				}
			}
			int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE;
			for (int x = -600; x <= 600; x += 40) {
				for (int z = -600; z <= 600; z += 40) {
					least = Math.min(least, land.ground(x, z));
					most = Math.max(most, land.ground(x, z));
				}
			}
			check(helper, least > 40 && most < 110 && most - least > 10, "its hills run from %s to %s", least, most);
		}
		for (int i = 0; i < DimmetVillage.HOUSES; i++) {
			for (int j = 0; j < i; j++) {
				final int dx = Math.abs(DimmetVillage.house(i).getX() - DimmetVillage.house(j).getX()), dz = Math.abs(DimmetVillage.house(i).getZ() - DimmetVillage.house(j).getZ());
				check(helper, Math.max(dx, dz) > 8, "houses %s and %s stand in each other", i, j);
			}
		}
		helper.succeed();
	}
}
