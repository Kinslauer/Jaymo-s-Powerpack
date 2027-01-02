package com.jaymospowers.client.power.darktide;

import com.jaymospowers.power.darktide.DarktideWater;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** The Maelstrom's water on this client: which domes stand ({@link DarktideWater}), and everything heard through them dulled. */
public final class DarktideWaterClient {
	/** How much of their high end sounds lose with your head under (0-1), and how fast it comes and goes (a share a tick). */
	static final float DULL = 0.88F, EASE = 0.2F;
	private static float dull;

	private DarktideWaterClient() {
	}

	static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> DarktideWater.gather(minecraft.level == null ? List.of() : List.of(minecraft.level), true));
	}

	/** How dulled the world is for being under (asked once a tick, by {@code MusicFilter.world}). */
	public static float dull(Minecraft minecraft) {
		boolean under = minecraft.level != null && DarktideWater.in(minecraft.level, minecraft.gameRenderer.mainCamera().position());
		dull = Mth.clamp(dull + (under ? EASE : -EASE), 0.0F, 1.0F);
		return dull * DULL;
	}
}
