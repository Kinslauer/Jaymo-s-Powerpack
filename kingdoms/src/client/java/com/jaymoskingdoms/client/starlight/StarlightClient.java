package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.starlight.Starlight;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Eternal Starlight on the client: nightfall grass and the swamp's lily pads and duckweed take the biome's grass colour, and
 * banyin leaves its foliage colour, as upstream. (Their items are tinted in their item definitions.)
 */
public final class StarlightClient {
	/** Upstream's colour out of the world (its default grass and foliage colour). */
	static final int DEFAULT_COLOUR = 0x4F4893;

	private StarlightClient() {
	}

	public static void register() {
		BlockColorRegistry.register(List.of(BlockTintSources.grass()), Starlight.NIGHTFALL_GRASS_BLOCK, Starlight.MOONLIGHT_LILY_PAD,
			Starlight.STARLIT_LILY_PAD, Starlight.MOONLIGHT_DUCKWEED);
		BlockColorRegistry.register(List.of(new BlockTintSource() {
			@Override
			public int color(BlockState state) {
				return DEFAULT_COLOUR;
			}

			@Override
			public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				return BiomeColors.getAverageFoliageColor(level, pos);
			}
		}), Starlight.BANYIN_LEAVES);
		StarlightBossesClient.register();
	}
}
