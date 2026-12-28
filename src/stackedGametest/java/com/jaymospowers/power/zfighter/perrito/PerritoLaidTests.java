package com.jaymospowers.power.zfighter.perrito;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

/** The city laid in the Maw itself: the game reads its chunks, and the wasteland made next to them comes up to meet it. */
public class PerritoLaidTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(Locale.ROOT, what, args));
		}
	}

	@GameTest(maxTicks = 1200)
	public void theMawMeetsItsCity(final GameTestHelper helper) throws IOException {
		ServerLevel maw = helper.getLevel().getServer().getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level());
		check(helper, maw != null, "there should be a Maw");
		Path folder = DimensionType.getStorageFolder(maw.dimension(), helper.getLevel().getServer().getWorldPath(LevelResource.ROOT).normalize()), raw = folder.resolve(PerritoMap.RAW),
			waiting = folder.resolve(PerritoMap.INCOMING);
		PerritoMade.write(raw);
		PerritoPlan.Plan plan = PerritoRegions.survey(raw, () -> false, () -> {
		});
		PerritoRegions.rewrite(raw, waiting.resolve("region"), plan, () -> false, () -> {
		});
		Files.delete(raw);
		PerritoMap.Place place = new PerritoMap.Place(plan.minX(), plan.minZ(), plan.maxX(), plan.maxZ(), plan.windowX(), plan.windowZ());
		Files.writeString(waiting.resolve(PerritoMap.MARKER), place.line() + "\n");
		PerritoMap.lay(folder);
		// (well in on the island: its ground at the street's height, under the city's own air)
		BlockPos street = new BlockPos((plan.dx() + 4) * 16 + 7, PerritoMade.STREET - 9, (plan.dz() + 4) * 16 + 7);
		maw.getChunk(street.getX() >> 4, street.getZ() >> 4);
		check(helper, maw.getBlockState(street).is(Blocks.STONE), "the city's ground should be there, not %s", maw.getBlockState(street));
		check(helper, maw.getBiome(street).is(net.minecraft.resources.Identifier.parse(PerritoRegions.BIOME)), "it should have its own air, not %s", maw.getBiome(street));
		int x = PerritoPlan.WEST * 16, z = (plan.dz() + 3) * 16 + 8, bed = 42;
		maw.getChunk(x >> 4, z >> 4);
		int edge = maw.getHeight(Heightmap.Types.OCEAN_FLOOR, x + 1, z) - 1;
		check(helper, edge >= bed - 12 && edge <= bed + 3, "the sea bed along its edge should be dry ground at %s, not %s", bed, edge);
		maw.getChunk((x >> 4) - 1, z >> 4);
		int beside = maw.getHeight(Heightmap.Types.OCEAN_FLOOR, x - 2, z) - 1;
		check(helper, Math.abs(beside - bed) <= 14, "the wasteland should lean to meet it: %s beside %s", beside, bed);
		helper.succeed();
	}
}
