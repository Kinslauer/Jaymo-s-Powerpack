package com.jaymoskingdoms.client.bosses;

import com.jaymoskingdoms.titans.FrostTitan;
import com.jaymoskingdoms.titans.MagmaTitan;
import com.jaymoskingdoms.titans.StormTitan;
import com.jaymoskingdoms.titans.TideTitan;
import com.jaymoskingdoms.titans.Titans;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.entity.EntityRenderers;

/**
 * The client's side of the staged bosses and the Elemental Titans (ported from Celestial Ascent by lonitys, GNU GPL v3):
 * their bars and stage banner ({@link StagedBossBars}), the four titans' renderers ({@link StagedBossRenderer}) and the Titan
 * armour as worn ({@link TitanArmourClient}).
 */
public final class TitansClient {
	/** Each titan is drawn at its model's size, with a wide shadow (the magma titan's the widest, as it is the biggest). */
	static final float SCALE = 1.0F, STORM_SHADOW = 1.5F, FROST_SHADOW = 1.4F, TIDE_SHADOW = 1.4F, MAGMA_SHADOW = 1.7F;

	private TitansClient() {
	}

	public static void register() {
		StagedBossBars.register();
		EntityRenderers.register(Titans.STORM_TITAN, context -> new StagedBossRenderer<StormTitan>(context, "storm_titan", SCALE, STORM_SHADOW));
		EntityRenderers.register(Titans.FROST_TITAN, context -> new StagedBossRenderer<FrostTitan>(context, "frost_titan", SCALE, FROST_SHADOW));
		EntityRenderers.register(Titans.TIDE_TITAN, context -> new StagedBossRenderer<TideTitan>(context, "tide_titan", SCALE, TIDE_SHADOW));
		EntityRenderers.register(Titans.MAGMA_TITAN, context -> new StagedBossRenderer<MagmaTitan>(context, "magma_titan", SCALE, MAGMA_SHADOW));
		if (FabricLoader.getInstance().isModLoaded("armor_model_api")) {
			TitanArmourClient.register();
		}
	}
}
