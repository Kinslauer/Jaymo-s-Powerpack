package com.jaymoskingdoms.client.monsters;

import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.monsters.corpse.BloatedDead;
import com.jaymoskingdoms.monsters.corpse.BoneBurrower;
import com.jaymoskingdoms.monsters.corpse.CorpseEaters;
import com.jaymoskingdoms.monsters.corpse.GraveBrute;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import net.minecraft.client.renderer.entity.EntityRenderers;

/**
 * The renderers of Hunter's Road 3's corpse-eaters ({@link CorpseEaters}): each its GeckoLib model of the same name
 * (geckolib/models/entity/, from #2331), its head turned where it looks. A bone-burrower under the floor is invisible, so it
 * isn't drawn. The nest and the old bones are plain block models (models/block/, cut out by their render_type).
 */
public final class CorpseEatersClient {
	/** Gnawers are drawn about a wolf's size (Andy, 2026-12-01: "please make grave gnawers about wolf sized"), three quarters of the
	 * model; their leaders a head bigger still. */
	static final float GNAWER_SCALE = 0.75F, LEADER_SCALE = 0.95F;
	/** Shadows (blocks), each drawn at its model's size. */
	static final float GNAWER_SHADOW = 0.4F, LEADER_SHADOW = 0.6F, BLOATED_SHADOW = 0.6F, BRUTE_SHADOW = 1.2F, BURROWER_SHADOW = 0.5F;

	private CorpseEatersClient() {
	}

	public static void register() {
		EntityRenderers.register(CorpseEaters.GRAVE_GNAWER, context -> new InhabitantRenderer<GraveGnawer>(context, "grave_gnawer", GNAWER_SCALE, GNAWER_SHADOW, "head"));
		EntityRenderers.register(CorpseEaters.GRAVE_GNAWER_LEADER, context -> new InhabitantRenderer<GraveGnawer>(context, "grave_gnawer_leader", LEADER_SCALE,
			LEADER_SHADOW, "head"));
		EntityRenderers.register(CorpseEaters.BLOATED_DEAD, context -> new InhabitantRenderer<BloatedDead>(context, "bloated_dead", 1.0F, BLOATED_SHADOW, "head"));
		EntityRenderers.register(CorpseEaters.BLOATED_DEAD_SPINED, context -> new InhabitantRenderer<BloatedDead>(context, "bloated_dead_spined", 1.0F,
			BLOATED_SHADOW, "head"));
		EntityRenderers.register(CorpseEaters.GRAVE_BRUTE, context -> new InhabitantRenderer<GraveBrute>(context, "grave_brute", 1.0F, BRUTE_SHADOW, "head"));
		EntityRenderers.register(CorpseEaters.BONE_BURROWER, context -> new InhabitantRenderer<BoneBurrower>(context, "bone_burrower", 1.0F, BURROWER_SHADOW, "head"));
		EntityRenderers.register(CorpseEaters.BONE_BURROWER_HEAVY, context -> new InhabitantRenderer<BoneBurrower>(context, "bone_burrower_heavy", 1.0F,
			BURROWER_SHADOW, "head"));
	}
}
