package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.creatures.PeakHarpy;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;

/** The peak harpy, bare or (a nest guard) in its bronze; Mythos &amp; Mortals' skins. */
public class PeakHarpyRenderer extends CreatureRenderer<PeakHarpy, PeakHarpyModel> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("peak_harpy"), "main");
	private static final Identifier BARE = JaymosKingdoms.id("textures/entity/mythos/peak_harpy.png");
	private static final Identifier ARMOURED = JaymosKingdoms.id("textures/entity/mythos/peak_harpy_armoured.png");

	public PeakHarpyRenderer(EntityRendererProvider.Context context) {
		super(context, new PeakHarpyModel(context.bakeLayer(LAYER)), 0.7F);
	}

	@Override
	protected Identifier texture(PeakHarpy entity) {
		return entity.armoured() ? ARMOURED : BARE;
	}

	/** Its own death animations play instead of the vanilla topple. */
	public float getFlipDegrees() {
		return 0.0F;
	}
}
