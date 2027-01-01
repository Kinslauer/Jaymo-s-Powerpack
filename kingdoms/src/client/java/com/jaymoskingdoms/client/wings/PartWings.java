package com.jaymoskingdoms.client.wings;

import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Wings hung on a part of a creature's model: held as {@code hold} says (null for none), and {@code toBone} moves a pose to that part. */
public final class PartWings<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
	private final HeldWings wings;
	private final Function<S, Hold> hold;
	private final Function<S, Identifier> skin;
	private final BiConsumer<M, PoseStack> toBone;

	public PartWings(RenderLayerParent<S, M> parent, HeldWings wings, Function<S, Hold> hold, Function<S, Identifier> skin, BiConsumer<M, PoseStack> toBone) {
		super(parent);
		this.wings = wings;
		this.hold = hold;
		this.skin = skin;
		this.toBone = toBone;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
		Hold hold = state.isInvisible ? null : this.hold.apply(state);
		if (hold == null) {
			return;
		}
		poseStack.pushPose();
		this.toBone.accept(this.getParentModel(), poseStack);
		this.wings.pair(hold, false, state.distanceToCameraSq).draw(poseStack, collector, RenderTypes.entityCutout(this.skin.apply(state)), light,
			LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1);
		poseStack.popPose();
	}
}
