package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Storm;
import com.jaymoskingdoms.disasters.Storms;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

/**
 * Fronts only (Andy's pick, 2026-12-24): with the rule on, vanilla's world-wide rain falls nowhere, and a cell's cover is
 * what brings rain. The world's rain is set and put back within the one call, so no other test sees it.
 */
public final class WeatherFrontsTests {
	@GameTest
	public void vanillaRainFallsNowhere(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		if (!Storms.frontsOnly(level)) {
			throw helper.assertionException("fronts only should be on by default in the Overworld");
		}
		final BlockPos open = helper.absolutePos(new BlockPos(1, 2, 1));
		final float was = level.getRainLevel(1.0F);
		level.setRainLevel(1.0F);
		final Biome.Precipitation fell = level.precipitationAt(open);
		final boolean under = Storms.cover(level, open.getX() + 0.5, open.getZ() + 0.5) > Storms.RAINS;
		level.setRainLevel(was);
		if (!under && fell != Biome.Precipitation.NONE) {
			throw helper.assertionException("vanilla rain fell with no cell overhead (got %s)", fell);
		}
		helper.succeed();
	}

	@GameTest
	public void aGatheredCellCoversItsMiddle(final GameTestHelper helper) {
		final Storm cell = new Storm(1, Storm.RAIN, 0.0, 0.0, 0.0, 0.0, 90.0F, 2400, 100000);
		if (cell.over(0.0, 0.0) <= Storms.RAINS) {
			throw helper.assertionException("a gathered cell rains at its middle (cover %s)", cell.over(0.0, 0.0));
		}
		if (cell.over(500.0, 0.0) > 0.0F) {
			throw helper.assertionException("and not far outside it (cover %s)", cell.over(500.0, 0.0));
		}
		helper.succeed();
	}
}
