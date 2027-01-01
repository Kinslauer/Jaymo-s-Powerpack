package com.jaymoskingdoms.client.creatures;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.client.mythos.creature.PeakHarpyRenderer;
import com.jaymoskingdoms.creatures.Harpy;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;

/** The harpy: a smaller peak harpy in brown ({@code tools/gen_creature_wings.py} browns Mythos &amp; Mortals' skin). */
final class HarpyRenderer extends CreatureRenderer<Harpy, HarpyModel> {
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/creatures/harpy.png");
	/** Its size beside a peak harpy's. */
	private static final float SCALE = 0.8F;

	HarpyRenderer(EntityRendererProvider.Context context) {
		super(context, new HarpyModel(context.bakeLayer(PeakHarpyRenderer.LAYER)), 0.5F);
	}

	@Override
	protected Identifier texture(Harpy entity) {
		return SKIN;
	}

	@Override
	protected void scale(CreatureRenderState<Harpy> state, PoseStack poseStack) {
		poseStack.scale(SCALE, SCALE, SCALE);
	}

	/** Its own death animations play instead of the vanilla topple. */
	public float getFlipDegrees() {
		return 0.0F;
	}
}
