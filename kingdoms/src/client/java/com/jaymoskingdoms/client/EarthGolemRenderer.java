package com.jaymoskingdoms.client;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.IronGolemRenderer;
import net.minecraft.client.renderer.entity.state.IronGolemRenderState;

/**
 * Draws an earth Sorcerer's golem ({@link com.jaymoskingdoms.EarthGolem}; RPG classes patch 7, E14: "one at a time; it crumbles
 * after 60 s"): the iron golem's own body, tinted the colour of packed earth. A placeholder until the models pass gives it a
 * body of its own.
 */
public final class EarthGolemRenderer extends IronGolemRenderer {
	/** The earth's tint over the iron golem's skin (ARGB). */
	static final int EARTH = 0xFF9A7A50;

	public EarthGolemRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected int getModelTint(IronGolemRenderState state) {
		return EARTH;
	}
}
