package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.power.nanite.nest.NestBlocks;
import com.jaymospowers.power.nanite.nest.Lurker;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * A Lurker: shut, it's drawn as the Bloom Moss block itself (so it looks just like one, whatever the textures);
 * open, it's a block of moss and soil standing on four stubby legs, its lid up on a mouth of teeth and two glowing eyes,
 * the lid snapping as it bites.
 */
public final class LurkerRenderer extends MobRenderer<Lurker, LurkerRenderer.State, LurkerRenderer.Model> {
	private static final Identifier TEXTURE = NestModels.texture("lurker");
	private static final Identifier GLOW = NestModels.texture("lurker_glow");
	private static final BlockDisplayContext BLOCK = BlockDisplayContext.create();
	private final BlockModelResolver blocks;

	public static final class State extends LivingEntityRenderState {
		float open;
		float bite;
		boolean shut;
		final BlockModelRenderState block = new BlockModelRenderState();
	}

	public static final class Model extends EntityModel<State> {
		private final ModelPart base;
		private final ModelPart lid;
		private final ModelPart eyes;
		private final ModelPart[] legs = new ModelPart[4];

		public Model(final ModelPart root) {
			super(root);
			this.base = root.getChild("base");
			this.lid = this.base.getChild("lid");
			this.eyes = this.base.getChild("eyes");
			this.legs[0] = root.getChild("leg_front_right");
			this.legs[1] = root.getChild("leg_front_left");
			this.legs[2] = root.getChild("leg_back_right");
			this.legs[3] = root.getChild("leg_back_left");
		}

		@Override
		public void setupAnim(final State state) {
			super.setupAnim(state);
			this.root().visible = !state.shut;
			final float open = state.open;
			// standing up on its legs
			this.base.y = 24.0F - 5.0F * open;
			final float walk = state.walkAnimationPos;
			final float speed = Math.min(1.0F, state.walkAnimationSpeed);
			for (int i = 0; i < 4; i++) {
				final ModelPart leg = this.legs[i];
				leg.visible = open > 0.3F;
				leg.yScale = open;
				leg.y = 24.0F - 6.0F * open;
				final boolean even = i == 0 || i == 3;
				leg.xRot = Mth.cos(walk * 1.2F + (even ? 0.0F : (float) Math.PI)) * 0.9F * speed;
			}
			// the lid up, panting; snapping as it bites
			final float pant = 0.06F * Mth.sin(state.ageInTicks * 0.25F);
			final float bite = Mth.sin(state.bite * (float) Math.PI);
			this.lid.xRot = -open * (0.55F + pant + 0.5F * bite) + open * 0.6F * bite * bite;
			this.eyes.visible = open > 0.2F;
			this.base.zRot = 0.04F * speed * Mth.sin(walk * 1.2F);
		}
	}

	public LurkerRenderer(final EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(NestModels.LURKER)), 0.5F);
		this.blocks = context.getBlockModelResolver();
		this.addLayer(new NestGlowLayer<>(this, state -> state.shut || state.open < 0.2F ? null : GLOW));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public Identifier getTextureLocation(final State state) {
		return TEXTURE;
	}

	@Override
	public void extractRenderState(final Lurker entity, final State state, final float partial) {
		super.extractRenderState(entity, state, partial);
		state.open = entity.open(partial);
		state.shut = entity.hidden() && state.open < 0.05F;
		state.bite = entity.getSwingAnimation(partial);
		if (state.shut) {
			// square to the world, as a block is
			state.bodyRot = 0.0F;
			this.blocks.update(state.block, NestBlocks.BLOOM_MOSS.defaultBlockState(), BLOCK);
		} else {
			state.block.clear();
		}
	}

	@Override
	protected float getShadowRadius(final State state) {
		return state.shut ? 0.0F : super.getShadowRadius(state);
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.shut && !state.isInvisible && !state.block.isEmpty()) {
			poseStack.pushPose();
			poseStack.translate(-0.5F, 0.0F, -0.5F);
			state.block.submit(poseStack, collector, state.lightCoords, state.hasRedOverlay ? OverlayTexture.pack(0, true) : OverlayTexture.NO_OVERLAY,
				state.outlineColor);
			poseStack.popPose();
		}
	}
}
