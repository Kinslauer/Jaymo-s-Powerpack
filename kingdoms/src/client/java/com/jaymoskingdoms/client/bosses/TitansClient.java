package com.jaymoskingdoms.client.bosses;

import com.jaymoskingdoms.titans.StormTitan;
import com.jaymoskingdoms.titans.Titans;
import net.minecraft.client.renderer.entity.EntityRenderers;

/**
 * The client's side of the staged bosses and the Elemental Titans (ported from Celestial Ascent by lonitys, GNU GPL v3):
 * their bars and stage banner ({@link StagedBossBars}) and the Storm Titan's renderer ({@link StagedBossRenderer}).
 */
public final class TitansClient {
	/** The Storm Titan is drawn at its model's size, with a wide shadow. */
	static final float STORM_SCALE = 1.0F, STORM_SHADOW = 1.5F;

	private TitansClient() {
	}

	public static void register() {
		StagedBossBars.register();
		EntityRenderers.register(Titans.STORM_TITAN, context -> new StagedBossRenderer<StormTitan>(context, "storm_titan", STORM_SCALE, STORM_SHADOW));
	}
}
