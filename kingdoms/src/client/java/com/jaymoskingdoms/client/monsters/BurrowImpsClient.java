package com.jaymoskingdoms.client.monsters;

import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.monsters.burrow.BurrowImp;
import com.jaymoskingdoms.monsters.burrow.BurrowImps;
import net.minecraft.client.renderer.entity.EntityRenderers;

/** The renderers of the burrow-imps ({@link BurrowImps}): each its GeckoLib model of the same name, the head turning where it looks. */
public final class BurrowImpsClient {
	/** Shadows (blocks), each drawn at its model's size. */
	static final float IMP_SHADOW = 0.3F, WARRIOR_SHADOW = 0.55F;

	private BurrowImpsClient() {
	}

	public static void register() {
		EntityRenderers.register(BurrowImps.BURROW_IMP, context -> new InhabitantRenderer<BurrowImp>(context, "burrow_imp", 1.0F, IMP_SHADOW, "head"));
		EntityRenderers.register(BurrowImps.BURROW_IMP_WARRIOR, context -> new InhabitantRenderer<BurrowImp>(context, "burrow_imp_warrior", 1.0F, WARRIOR_SHADOW, "head"));
	}
}
