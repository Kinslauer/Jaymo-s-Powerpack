package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.starlight.Starlight;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSources;

/** Eternal Starlight on the client: nightfall grass takes the biome's grass colour, like vanilla grass. (The item is tinted in its item definition.) */
public final class StarlightClient {
	private StarlightClient() {
	}

	public static void register() {
		BlockColorRegistry.register(List.of(BlockTintSources.grass()), Starlight.NIGHTFALL_GRASS_BLOCK);
	}
}
