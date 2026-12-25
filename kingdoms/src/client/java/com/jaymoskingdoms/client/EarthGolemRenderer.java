package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.IronGolemRenderer;
import net.minecraft.client.renderer.entity.state.IronGolemRenderState;
import net.minecraft.resources.Identifier;

/**
 * Draws an earth Sorcerer's golem ({@link com.jaymoskingdoms.EarthGolem}; RPG classes patch 7, E14: "one at a time; it crumbles
 * after 60 s"): the iron golem's shape in a skin of its own, packed earth and roots with amber light in its breast, and boulders,
 * turf and a sapling grown over it ({@link GolemGearLayer}). Both are {@code tools/rpg_art/golem.py}'s.
 */
public final class EarthGolemRenderer extends IronGolemRenderer {
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/earth_golem.png");

	public EarthGolemRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public Identifier getTextureLocation(IronGolemRenderState state) {
		return SKIN;
	}
}
