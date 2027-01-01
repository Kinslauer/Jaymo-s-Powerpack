package com.jaymoskingdoms.client.dragons;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** A wind dragon's {@link GrownWings}, over a model that leaves its own off: skinned in its hide, with its markings glowing in them. */
final class WingLayer<M extends EntityModel<WindDragonRenderer.State>> extends RenderLayer<WindDragonRenderer.State, M> {
	/** From this far off (blocks) the skin is drawn in half as many strips. */
	static final double FAR = 48.0;

	/** A model the wings hang on. */
	interface Bearer {
		/** Moves {@code pose} from the model's root to the bone they hang on, as it's posed now. */
		void toWings(PoseStack pose);
	}

	private final GrownWings wings;
	private final String species;
	private final boolean glows;

	WingLayer(WindDragonRenderer<M> parent, GrownWings wings, String species, boolean glows) {
		super(parent);
		this.wings = wings;
		this.species = species;
		this.glows = glows;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, WindDragonRenderer.State state, float yRot, float xRot) {
		if (state.isInvisible || state.wings == null || !(this.getParentModel() instanceof Bearer bearer)) {
			return;
		}
		// where the bone is over the dragon's own feet: the model is drawn upside down, 1.501 blocks up
		PoseStack own = new PoseStack();
		own.scale(-1.0F, -1.0F, 1.0F);
		own.translate(0.0F, -1.501F, 0.0F);
		bearer.toWings(own);
		GrownWings.Mesh mesh = this.wings.mesh(own.last().pose(), false, new GrownWings.Moment(state.wings, state.stride, state.step),
			state.distanceToCameraSq < FAR * FAR);
		poseStack.pushPose();
		bearer.toWings(poseStack);
		draw(mesh, poseStack, collector, lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F), DragonLooks.wing(this.species, state.look),
			this.glows ? DragonLooks.wingMarks(this.species, state.look) : null);
		poseStack.popPose();
	}

	static void draw(GrownWings.Mesh mesh, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, Identifier skin, @Nullable Identifier glow) {
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (pose, buffer) -> mesh.draw(pose, buffer, light, overlay));
		if (glow != null) {
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.eyes(glow), (pose, buffer) -> mesh.draw(pose, buffer, light, OverlayTexture.NO_OVERLAY));
		}
	}
}
