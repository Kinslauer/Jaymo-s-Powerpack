package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.power.nanite.nest.Sentry;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A Sentry: a column of dark plates with three plates round it, each turning its
 * own way, lit at the corners; one bright lens on a turning head, and from it a long cone of light sweeping to and fro
 * over the ground. Alarmed, the lens, the lights and the light go red and pulse.
 */
public final class SentryRenderer extends MobRenderer<Sentry, SentryRenderer.State, SentryRenderer.Model> {
	private static final Identifier TEXTURE = NestModels.texture("sentry");
	private static final Identifier GLOW = NestModels.texture("sentry_glow");
	private static final Identifier ALARM = NestModels.texture("sentry_alarm_glow");
	private static final float MIDDLE = 0.55F;

	public static final class State extends LivingEntityRenderState {
		int id;
		float time;
		boolean alarmed;
		/** a Storm Sentry */
		boolean storm;
		final Vector3f lens = new Vector3f(0, 0, 1);
		boolean pool;
		final Vector3f poolAt = new Vector3f();
		float poolDistance;
	}

	public static final class Model extends EntityModel<State> {
		private final ModelPart column;
		private final ModelPart[] plates = new ModelPart[3];
		private final ModelPart head;

		public Model(final ModelPart root) {
			super(root);
			this.column = root.getChild("column");
			for (int i = 0; i < 3; i++) {
				this.plates[i] = root.getChild("plate" + i);
			}
			this.head = root.getChild("head");
		}

		@Override
		public void setupAnim(final State state) {
			super.setupAnim(state);
			final float t = state.time;
			final float bob = -16.0F * 0.05F * (float) Math.sin(t * 1.2F + state.id);
			this.column.y += bob;
			this.head.y += bob;
			final float[] speeds = {0.5F, -0.32F, 0.7F};
			for (int i = 0; i < 3; i++) {
				this.plates[i].y += bob;
				this.plates[i].yRot = t * speeds[i] + i;
			}
			// the lens's way (the model's drawn square to the world: see extractRenderState)
			final Vector3f m = new Vector3f(state.lens.x, -state.lens.y, -state.lens.z);
			this.head.xRot = (float) Math.asin(Math.clamp(m.y, -1.0F, 1.0F));
			this.head.yRot = (float) Math.atan2(-m.x, -m.z);
		}
	}

	public SentryRenderer(final EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(NestModels.SENTRY)), 0.3F);
		this.addLayer(new NestGlowLayer<>(this, state -> state.alarmed && (state.time * 6.0F) % 2.0F < 1.4F ? ALARM : state.alarmed ? null : GLOW));
		this.addLayer(new StormLayer(this, new Model(context.bakeLayer(NestModels.SENTRY_STORM))));
	}

	/** A Storm Sentry's aura: crackling light swirling round it, the way a charged creeper's does. */
	private static final class StormLayer extends net.minecraft.client.renderer.entity.layers.EnergySwirlLayer<State, Model> {
		private static final Identifier SWIRL = NestModels.texture("storm_swirl");
		private final Model model;

		StormLayer(final net.minecraft.client.renderer.entity.RenderLayerParent<State, Model> parent, final Model model) {
			super(parent);
			this.model = model;
		}

		@Override
		protected boolean isPowered(final State state) {
			return state.storm;
		}

		@Override
		protected float xOffset(final float time) {
			return time * 0.015F;
		}

		@Override
		protected Identifier getTextureLocation() {
			return SWIRL;
		}

		@Override
		protected Model model() {
			return this.model;
		}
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
	protected AABB getBoundingBoxForCulling(final Sentry entity, final float partial) {
		// (its light reaches far out of its box)
		return super.getBoundingBoxForCulling(entity, partial).inflate(Sentry.REACH);
	}

	@Override
	public void extractRenderState(final Sentry entity, final State state, final float partial) {
		super.extractRenderState(entity, state, partial);
		// drawn square to the world (its head turns its own way)
		state.bodyRot = 0.0F;
		state.yRot = 0.0F;
		state.xRot = 0.0F;
		state.id = entity.getId();
		state.time = (entity.tickCount + partial) / 20.0F;
		state.alarmed = entity.alarmed() > 0;
		state.storm = entity.storm();
		final Vec3 lens = Sentry.lens(Mth.rotLerp(partial, entity.yRotO, entity.getYRot()), entity.level().getGameTime(), entity.getId(), partial);
		state.lens.set((float) lens.x, (float) lens.y, (float) lens.z);
		// where its light lands: a pool of light on the ground
		final Vec3 base = entity.getPosition(partial);
		final Vec3 from = base.add(0.0, MIDDLE + 0.05 * Math.sin(state.time * 1.2F + state.id), 0.0).add(lens.scale(0.42));
		final BlockHitResult hit = entity.level().clip(new ClipContext(from, from.add(lens.scale(Sentry.REACH)), ClipContext.Block.VISUAL,
			ClipContext.Fluid.ANY, entity));
		state.pool = hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP;
		if (state.pool) {
			final Vec3 at = hit.getLocation().subtract(base);
			state.poolAt.set((float) at.x, (float) at.y + 0.03F, (float) at.z);
			state.poolDistance = (float) hit.getLocation().distanceTo(from);
		}
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.isInvisible || state.deathTime > 0.0F) {
			return;
		}
		final float t = state.time;
		// (low-end mode: a rougher cone, and no motes in it)
		final boolean low = com.jaymospowers.client.LowEndMode.on();
		final int lensColor = state.alarmed ? 0xFF4040 : 0xF0E6FF;
		final float pulse = state.alarmed ? 0.65F + 0.35F * (float) Math.sin(t * 18.0F) : 0.9F + 0.1F * (float) Math.sin(t * 2.0F);
		if (state.pool) {
			final float r = 1.1F * state.poolDistance * (float) Math.tan(Math.toRadians(Sentry.WIDE));
			final float alpha = (state.alarmed ? 0.6F : 0.48F) * pulse * Math.clamp(1.3F - state.poolDistance / (float) Sentry.REACH, 0.0F, 1.0F);
			collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) ->
				pool(pose, buffer, state.poolAt, state.lens, r, NestDraw.mix(lensColor, 0xFFFFFF, 0.3F), alpha));
		}
		poseStack.pushPose();
		poseStack.translate(0.0F, MIDDLE + 0.05F * (float) Math.sin(t * 1.2F + state.id), 0.0F);
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Vector3f at = new Vector3f(state.lens).mul(0.4F);
			NestDraw.glow(pose, buffer, at.x, at.y, at.z, 0.06F, 0.06F, 0.06F, NestDraw.argb(0.5F * pulse, lensColor));
			// its light
			final float far = (float) Sentry.REACH;
			final float wide = (float) Math.tan(Math.toRadians(Sentry.WIDE)) * far;
			NestDraw.cone(pose, buffer, at, state.lens, far, 0.08F, wide, NestDraw.argb(0.2F * pulse, lensColor),
				NestDraw.argb(0.0F, lensColor), low ? 10 : 24);
			if (low) {
				return;
			}
			NestDraw.cone(pose, buffer, at, state.lens, far * 0.8F, 0.05F, wide * 0.45F, NestDraw.argb(0.16F * pulse, NestDraw.mix(lensColor, 0xFFFFFF, 0.4F)),
				NestDraw.argb(0.0F, lensColor), 20);
			// motes drifting in its light
			final Vector3f u = Math.abs(state.lens.y) < 0.9F ? new Vector3f(state.lens).cross(0, 1, 0).normalize() : new Vector3f(state.lens).cross(1, 0, 0).normalize();
			final Vector3f v = new Vector3f(state.lens).cross(u).normalize();
			final float reach = state.pool ? Math.min(far, state.poolDistance) : far;
			for (int i = 0; i < 14; i++) {
				final float k = (NestDraw.hash(state.id, i) + t * 0.035F) % 1.0F;
				final float d = 0.8F + k * (reach - 1.0F);
				final float ang = NestDraw.hash(state.id, i + 31) * 6.283F + t * 0.3F * (i % 2 == 0 ? 1.0F : -1.0F);
				final float rad = NestDraw.hash(state.id, i + 57) * 0.8F * d * (float) Math.tan(Math.toRadians(Sentry.WIDE));
				final float px = at.x + state.lens.x * d + (u.x * (float) Math.cos(ang) + v.x * (float) Math.sin(ang)) * rad;
				final float py = at.y + state.lens.y * d + (u.y * (float) Math.cos(ang) + v.y * (float) Math.sin(ang)) * rad;
				final float pz = at.z + state.lens.z * d + (u.z * (float) Math.cos(ang) + v.z * (float) Math.sin(ang)) * rad;
				final float a = 0.6F * pulse * (1.0F - k) * Math.min(1.0F, k * 6.0F);
				NestDraw.glow(pose, buffer, px, py, pz, 0.022F, 0.022F, 0.022F, NestDraw.argb(a, NestDraw.mix(lensColor, 0xFFFFFF, 0.5F)));
			}
		});
		poseStack.popPose();
	}

	/** A soft oval of light on the ground where its light lands (longer the lower the light comes in). */
	private static void pool(final PoseStack.Pose pose, final com.mojang.blaze3d.vertex.VertexConsumer buffer, final Vector3f at, final Vector3f dir, final float r,
		final int rgb, final float alpha) {
		final Vector3f along = new Vector3f(dir.x, 0.0F, dir.z);
		if (along.lengthSquared() < 1.0E-4F) {
			along.set(1.0F, 0.0F, 0.0F);
		}
		along.normalize();
		final Vector3f side = new Vector3f(-along.z, 0.0F, along.x);
		final float down = Math.max(0.3F, -dir.y);
		final float major = Math.min(r / down, r * 3.0F);
		final float[] rings = {0.0F, 0.45F, 1.0F};
		final float[] alphas = {alpha, alpha * 0.55F, 0.0F};
		final int segments = 24;
		final org.joml.Matrix4f m = pose.pose();
		final Vector3f p = new Vector3f();
		for (int ring = 0; ring < 2; ring++) {
			for (int sgm = 0; sgm < segments; sgm++) {
				final double a0 = sgm * Math.PI * 2.0 / segments;
				final double a1 = (sgm + 1) * Math.PI * 2.0 / segments;
				final float[][] quad = {
					corner(at, along, side, major, r, rings[ring], a0), corner(at, along, side, major, r, rings[ring + 1], a0),
					corner(at, along, side, major, r, rings[ring + 1], a1), corner(at, along, side, major, r, rings[ring], a1)};
				final int[] colors = {NestDraw.argb(alphas[ring], rgb), NestDraw.argb(alphas[ring + 1], rgb), NestDraw.argb(alphas[ring + 1], rgb),
					NestDraw.argb(alphas[ring], rgb)};
				// (both faces, so it shows whichever way it's drawn)
				for (int i = 0; i < 4; i++) {
					m.transformPosition(quad[i][0], quad[i][1], quad[i][2], p);
					buffer.addVertex(p.x, p.y, p.z).setColor(colors[i]);
				}
				for (int i = 3; i >= 0; i--) {
					m.transformPosition(quad[i][0], quad[i][1], quad[i][2], p);
					buffer.addVertex(p.x, p.y, p.z).setColor(colors[i]);
				}
			}
		}
	}

	private static float[] corner(final Vector3f at, final Vector3f along, final Vector3f side, final float major, final float minor, final float k,
		final double angle) {
		final float c = (float) Math.cos(angle) * major * k;
		final float s = (float) Math.sin(angle) * minor * k;
		return new float[] {at.x + along.x * c + side.x * s, at.y, at.z + along.z * c + side.z * s};
	}
}
