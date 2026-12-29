package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.power.arsenal.ArsenalStanding;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The other Overworlds and the doors to them: where a door comes out, and what grows in the Hush. (Its dimension isn't on this server.) */
public final class OthersTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theLookOutwardMissesNothing(final GameTestHelper helper) {
		final Set<Long> seen = new HashSet<>();
		int last = 0;
		for (int n = 0; n < 33 * 33; n++) {
			final int[] step = WayOut.spiral(n);
			final int out = Math.max(Math.abs(step[0]), Math.abs(step[1]));
			check(helper, seen.add(step[0] * 1000L + step[1]), "step %s came twice", n);
			check(helper, out >= last && out <= 16, "step %s should be no nearer than the one before, and within 16: %s", n, out);
			last = out;
		}
		helper.succeed();
	}

	@GameTest
	public void aDoorComesOutUnderOpenSky(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		// a floor, with a hut's roof over the middle of it and a pool to one side
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), x < 2 ? Blocks.WATER : Blocks.STONE);
				if (x > 2 && x < 6 && z > 2 && z < 6) {
					helper.setBlock(new BlockPos(x, 5, z), Blocks.OAK_LEAVES);
				}
			}
		}
		final Vec3 want = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 2, 4)));
		// (a test's plot is boxed in with barriers, roof and all: only what's under that roof is looked at)
		final int top = helper.absolutePos(new BlockPos(0, 7, 0)).getY();
		final ArsenalStanding.End end = WayOut.find(level, level.getMinY(), top, false, want, 0.0F);
		check(helper, end != null, "there should be somewhere to come out");
		final BlockPos feet = BlockPos.containing(end.pos());
		check(helper, level.getBlockState(feet).getFluidState().isEmpty() && level.getBlockState(feet.below()).isSolidRender(), "it should be on solid ground, not %s", level.getBlockState(feet.below()));
		for (int up = 0; feet.getY() + up < top; up++) {
			check(helper, level.getBlockState(feet.above(up)).isAir(), "nothing should be over it, but there's %s", level.getBlockState(feet.above(up)));
		}
		check(helper, end.pos().distanceTo(want) < 24.0, "it should be near the spot, not %s away", end.pos().distanceTo(want));
		helper.succeed();
	}

	@GameTest
	public void theHushGrowsWhatItsCountryGrows(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(5L);
		check(helper, HushLand.tree(biome(helper, Biomes.JUNGLE), random).equals("mega_jungle_tree"), "a jungle should grow jungle giants");
		check(helper, HushLand.tree(biome(helper, Biomes.TAIGA), random).startsWith("mega_"), "a taiga should grow great spruces or pines");
		check(helper, HushLand.tree(biome(helper, Biomes.FOREST), random).equals("fancy_oak"), "a wood should grow old oaks");
		check(helper, HushLand.tree(biome(helper, Biomes.DESERT), random) == null, "a desert should grow none");
		for (final String name : new String[] {"mega_jungle_tree", "mega_spruce", "mega_pine", "fancy_oak"}) {
			check(helper, helper.getLevel().registryAccess().lookupOrThrow(Registries.FEATURE)
				.get(ResourceKey.create(Registries.FEATURE, net.minecraft.resources.Identifier.withDefaultNamespace(name))).isPresent(), "there should be a tree called %s", name);
		}
		helper.succeed();
	}

	private static Holder<Biome> biome(final GameTestHelper helper, final ResourceKey<Biome> key) {
		return helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(key);
	}

	@GameTest
	public void theWorldsOfOurLand(final GameTestHelper helper) {
		check(helper, Others.sameLand(Level.OVERWORLD) && Others.sameLand(Others.HUSH) && !Others.sameLand(Level.NETHER), "the Overworld and the Hush are the same land, the Nether isn't");
		final ItemStack dial = new ItemStack(DoorThings.WAYDIAL);
		dial.set(DoorThings.SET_TO, "jaymospowers:hush");
		check(helper, "jaymospowers:hush".equals(dial.get(DoorThings.SET_TO)), "a Waydial should keep the world it's turned to");
		helper.succeed();
	}
}
