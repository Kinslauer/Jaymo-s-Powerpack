package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.jaymospowers.power.nanite.nest.Tumbler;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * A Tumbler: a cage of nanite steel round a glowing core, tumbling over its own
 * edges as it goes (a quarter turn for each width it rolls) while the core stays level; whatever it has gathered turns
 * slowly round the core. Sitting, it rests square on the ground.
 */
public final class TumblerRenderer extends MobRenderer<Tumbler, TumblerRenderer.State, TumblerRenderer.Model> {
	private static final Identifier TEXTURE = NestModels.texture("tumbler");
	private static final Identifier GLOW = NestModels.texture("tumbler_glow");
	/** Its width (blocks), for the turn per distance rolled. */
	private static final float SIZE = 0.75F;
	private final ItemModelResolver items;

	public static final class State extends LivingEntityRenderState {
		int id;
		float time;
		float rolled;
		boolean sitting;
		final ItemStackRenderState item = new ItemStackRenderState();
		boolean hasItem;
	}

	public static final class Model extends EntityModel<State> {
		private final ModelPart frame;
		private final ModelPart core;

		public Model(final ModelPart root) {
			super(root);
			this.frame = root.getChild("frame");
			this.core = root.getChild("core");
		}

		@Override
		public void setupAnim(final State state) {
			super.setupAnim(state);
			final float turn = state.rolled / SIZE * 90.0F;
			final float edge = (turn % 90.0F) / 90.0F;
			final float bob = (float) Math.sin(state.time * 2.0F + state.id) * 0.5F;
			if (state.sitting) {
				// at rest, square on the ground, its core sunk low
				this.core.y = 18.5F + bob * 0.4F;
			} else {
				// a quarter turn for each width; the middle lifts as it goes over an edge
				final float lift = (float) (Math.sin(edge * Math.PI) * (Math.sqrt(2.0) - 1.0) * 6.0);
				this.frame.xRot = (float) Math.toRadians(turn);
				this.frame.y = 18.0F - lift;
				this.core.y = 18.0F - lift * 0.5F + bob;
			}
		}
	}

	public TumblerRenderer(final EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(NestModels.TUMBLER)), 0.4F);
		this.items = context.getItemModelResolver();
		this.addLayer(new NestGlowLayer<>(this, state -> GLOW));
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
	public void extractRenderState(final Tumbler entity, final State state, final float partial) {
		super.extractRenderState(entity, state, partial);
		state.id = entity.getId();
		state.time = (entity.tickCount + partial) / 20.0F;
		state.rolled = Mth.lerp(partial, entity.rolledBefore, entity.rolled);
		state.sitting = entity.isInSittingPose();
		state.hasItem = !entity.shown().isEmpty();
		if (state.hasItem) {
			this.items.updateForNonLiving(state.item, entity.shown(), ItemDisplayContext.GROUND, entity);
		} else {
			state.item.clear();
		}
	}

	@Override
	protected void scale(final State state, final PoseStack poseStack) {
		if (state.isBaby) {
			poseStack.scale(0.55F, 0.55F, 0.55F);
		}
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.isInvisible || !state.hasItem || state.deathTime > 0.0F) {
			return;
		}
		// what it carries, turning round its core
		final float scale = state.isBaby ? 0.55F : 1.0F;
		final float around = state.time * 1.4F;
		poseStack.pushPose();
		poseStack.scale(scale, scale, scale);
		poseStack.translate((float) Math.cos(around) * 0.2F, state.sitting ? 0.22F : 0.28F, (float) Math.sin(around) * 0.2F);
		poseStack.rotate(Axis.YP.rotation(state.time * 2.0F));
		poseStack.scale(0.6F, 0.6F, 0.6F);
		state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
	}
}
