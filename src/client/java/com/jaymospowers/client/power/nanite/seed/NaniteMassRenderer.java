package com.jaymospowers.client.power.nanite.seed;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.power.nanite.seed.NaniteMass;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/**
 * A lifted mass. The entity itself draws nothing: what you see is its swarm of nanites (see MassSwarms), every block
 * broken up into grains of its own colors. The swarm outlives the entity, settling onto the blocks it becomes.
 */
public final class NaniteMassRenderer extends EntityRenderer<NaniteMass, EntityRenderState> {
	public NaniteMassRenderer(final EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	/** (A big mass reaches well past its little box: it stays drawn while any of it is on screen.) */
	@Override
	protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(final NaniteMass entity, final float partialTicks) {
		return super.getBoundingBoxForCulling(entity, partialTicks).inflate(entity.radius());
	}

	@Override
	public EntityRenderState createRenderState() {
		return new EntityRenderState();
	}

	@Override
	public void submit(final EntityRenderState state, final PoseStack poseStack, final SubmitNodeCollector collector,
		final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
	}
}
