package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.power.nanite.nest.Shardling;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A Shardling: a dark core with a scowling face and eight violet crystal shards
 * round it, the star of them slowly turning. Aiming, the shards swing round into a spear pointed at you (a red line shows
 * the way); bare after its volley, its core wobbles and sparks while they grow back.
 */
public final class ShardlingRenderer extends MobRenderer<Shardling, ShardlingRenderer.State, ShardlingRenderer.Model> {
	private static final Identifier TEXTURE = NestModels.texture("shardling");
	private static final Identifier GLOW = NestModels.texture("shardling_glow");
	private static final float MIDDLE = 0.4F;
	private static final float[][] STAR = {{1, 1, 1}, {1, 1, -1}, {1, -1, 1}, {1, -1, -1}, {-1, 1, 1}, {-1, 1, -1}, {-1, -1, 1}, {-1, -1, -1}};

	public static final class State extends LivingEntityRenderState {
		int id;
		float time;
		byte mode;
		float aimed;
		float grown;
		final Vector3f toTarget = new Vector3f(0, 0, 1);
		boolean hasTarget;
	}

	public static final class Model extends EntityModel<State> {
		private final ModelPart core;
		private final ModelPart[] shards = new ModelPart[8];

		public Model(final ModelPart root) {
			super(root);
			this.core = root.getChild("core");
			for (int i = 0; i < 8; i++) {
				this.shards[i] = this.core.getChild("shard" + i);
			}
		}

		@Override
		public void setupAnim(final State state) {
			super.setupAnim(state);
			final float t = state.time;
			final boolean bare = state.mode == Shardling.BARE;
			final float wobble = bare ? 2.0F : 0.3F;
			this.core.x += wobble * (float) Math.sin(t * 17.0F);
			this.core.z += wobble * (float) Math.cos(t * 13.0F);
			this.core.y += (float) Math.sin(t * 1.5F + state.id) * 0.6F;
			// the core faces you while it aims (the model's drawn square to the world: see extractRenderState)
			if (state.hasTarget) {
				this.core.yRot = (float) Math.atan2(-state.toTarget.x, state.toTarget.z);
			} else {
				this.core.yRot = t * 0.25F;
			}
			final Quaternionf turn = new Quaternionf().rotateY(t * 0.6F).rotateX(0.3F * (float) Math.sin(t * 0.4F));
			for (int i = 0; i < 8; i++) {
				final Vector3f way = new Vector3f(STAR[i][0], STAR[i][1], STAR[i][2]).normalize().rotate(turn);
				if (state.hasTarget && state.aimed > 0.0F) {
					// a tight bundle round the line to the target
					final Vector3f bundle = new Vector3f(state.toTarget).add(new Vector3f(way).mul(0.18F)).normalize();
					way.lerp(bundle, state.aimed * state.aimed * (3.0F - 2.0F * state.aimed)).normalize();
				}
				// the world's way to the model's (y and z flipped), then into the core's turn
				final Vector3f m = new Vector3f(way.x, -way.y, -way.z);
				new Quaternionf().rotationY(-this.core.yRot).transform(m);
				final ModelPart shard = this.shards[i];
				shard.xRot = (float) Math.asin(Math.clamp(m.y, -1.0F, 1.0F));
				shard.yRot = (float) Math.atan2(-m.x, -m.z);
				shard.visible = state.grown > 0.02F;
				shard.xScale = shard.yScale = shard.zScale = state.grown;
			}
		}
	}

	public ShardlingRenderer(final EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(NestModels.SHARDLING)), 0.25F);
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
	protected AABB getBoundingBoxForCulling(final Shardling entity, final float partial) {
		return super.getBoundingBoxForCulling(entity, partial).inflate(entity.state() == Shardling.AIMING ? 12.0 : 0.6);
	}

	@Override
	public void extractRenderState(final Shardling entity, final State state, final float partial) {
		super.extractRenderState(entity, state, partial);
		// drawn square to the world (its shards point their own ways)
		state.bodyRot = 0.0F;
		state.yRot = 0.0F;
		state.xRot = 0.0F;
		state.id = entity.getId();
		state.time = (entity.tickCount + partial) / 20.0F;
		state.mode = entity.state();
		state.aimed = entity.aimed(partial);
		state.grown = state.mode == Shardling.BARE ? Math.clamp((entity.stateTicks() + partial - 30.0F) / 30.0F, 0.0F, 1.0F) : 1.0F;
		state.hasTarget = false;
		final int id = entity.targetId();
		if (id >= 0) {
			final Entity target = entity.level().getEntity(id);
			if (target != null) {
				final Vec3 from = entity.getPosition(partial).add(0.0, MIDDLE, 0.0);
				final Vec3 to = target.getPosition(partial).add(0.0, target.getBbHeight() * 0.7, 0.0).subtract(from);
				if (to.lengthSqr() > 1.0E-4) {
					final Vec3 n = to.normalize();
					state.toTarget.set((float) n.x, (float) n.y, (float) n.z);
					state.hasTarget = true;
				}
			}
		}
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.isInvisible || state.deathTime > 0.0F) {
			return;
		}
		final boolean bare = state.mode == Shardling.BARE;
		if (!(state.hasTarget && state.aimed > 0.0F) && !bare) {
			return;
		}
		final float t = state.time;
		poseStack.pushPose();
		poseStack.translate(0.0F, MIDDLE, 0.0F);
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			if (state.hasTarget && state.aimed > 0.0F) {
				// the line it's aiming along
				final Vector3f a = new Vector3f(state.toTarget).mul(0.6F);
				final Vector3f b = new Vector3f(state.toTarget).mul(0.6F + 10.0F * state.aimed);
				NestDraw.line(pose, buffer, a, b, 0.012F, NestDraw.argb(0.45F * state.aimed, 0xFF4040));
			}
			if (bare) {
				// sparks off the bare core
				for (int i = 0; i < 4; i++) {
					final float k = (t * 3.0F + NestDraw.hash(state.id, i)) % 1.0F;
					final float ang = NestDraw.hash(state.id, i + 7) * 6.28F + (int) (t * 3.0F + NestDraw.hash(state.id, i)) * 2.1F;
					final float r = 0.15F + 0.35F * k;
					NestDraw.glow(pose, buffer, (float) Math.cos(ang) * r, 0.1F * (float) Math.sin(ang * 1.7F) + k * 0.1F, (float) Math.sin(ang) * r,
						0.025F, 0.025F, 0.025F, NestDraw.argb(0.9F * (1.0F - k), 0xFFC07A));
				}
			}
		});
		poseStack.popPose();
	}
}
