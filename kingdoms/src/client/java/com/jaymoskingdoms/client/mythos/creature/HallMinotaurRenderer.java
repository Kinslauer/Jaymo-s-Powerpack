package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.HallMinotaur;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;

/** The hall minotaur, in Mythos &amp; Mortals' skin. */
public class HallMinotaurRenderer extends CreatureRenderer<HallMinotaur, HallMinotaurModel> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("hall_minotaur"), "main");
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/mythos/hall_minotaur.png");

	public HallMinotaurRenderer(EntityRendererProvider.Context context) {
		super(context, new HallMinotaurModel(context.bakeLayer(LAYER)), 0.9F);
	}

	@Override
	protected Identifier texture(HallMinotaur entity) {
		return SKIN;
	}

	/** Its own death animation plays instead of the vanilla topple. */
	public float getFlipDegrees() {
		return 0.0F;
	}
}
