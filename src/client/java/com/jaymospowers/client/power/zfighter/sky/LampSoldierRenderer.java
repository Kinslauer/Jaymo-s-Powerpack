package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.zfighter.parthenon.LampSoldier;
import com.jaymospowers.power.zfighter.parthenon.Roots;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws the Parthenon's soldiers, their lamps, and the light each throws: just as far and as wide as it sees ({@link LampSoldier#REACH}, {@link LampSoldier#HALF_WIDTH}). */
public final class LampSoldierRenderer extends MobRenderer<LampSoldier, LampSoldierRenderer.State, LampSoldierModel> {
	/** Sides to the cone of light, how far down it leans (blocks a block out), and how strong it is at the lamp (of 255). */
	private static final int SIDES = 14, STRONG = 70;
	private static final double LEAN = 0.1;
	private static final int AMBER = 0xFFB050, RED = 0xFF3020;

	private static final Identifier BODY = JaymosPowers.id("textures/entity/lamp_soldier.png"), LAMP = JaymosPowers.id("textures/entity/lamp_soldier_lamp.png"),
		LAMP_RED = JaymosPowers.id("textures/entity/lamp_soldier_lamp_red.png");

	static final class State extends LivingEntityRenderState {
		boolean called;
		float attack;
		/** The lamp, from its feet, and the way it points (unit); how far its light gets. */
		Vec3 lamp = Vec3.ZERO, way = Vec3.ZERO;
		double far;
	}

	private LampSoldierRenderer(EntityRendererProvider.Context context) {
		super(context, LampSoldierModel.make(), 0.45F);
		this.addLayer(new RenderLayer<>(this) {
			@Override
			public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, State state, float yRot, float xRot) {
				if (!state.isInvisible && state.deathTime <= 0.0F) {
					collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.eyes(state.called ? LAMP_RED : LAMP), LightCoordsUtil.FULL_BRIGHT,
						OverlayTexture.NO_OVERLAY, state.outlineColor);
				}
			}
		});
	}

	public static void init() {
		EntityRendererRegistry.register(Roots.SOLDIER, LampSoldierRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return BODY;
	}

	@Override
	protected AABB getBoundingBoxForCulling(LampSoldier entity, float partialTicks) {
		// (its light is seen when it isn't)
		return entity.getBoundingBox().inflate(LampSoldier.REACH, 2.0, LampSoldier.REACH);
	}

	@Override
	public void extractRenderState(LampSoldier entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.called = entity.called();
		state.attack = entity.getSwingAnimation(partialTicks);
		double yaw = Math.toRadians(entity.getViewYRot(partialTicks));
		state.way = new Vec3(-Math.sin(yaw), -LEAN, Math.cos(yaw)).normalize();
		state.lamp = new Vec3(-Math.sin(yaw) * 0.3, entity.getEyeHeight(), Math.cos(yaw) * 0.3);
		Vec3 from = entity.getPosition(partialTicks).add(state.lamp);
		state.far = entity.level().clip(new ClipContext(from, from.add(state.way.scale(LampSoldier.REACH)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity)).getLocation().distanceTo(from);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.deathTime > 0.0F || state.isInvisible) {
			return;
		}
		Vec3 side = state.way.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(state.way);
		int rgb = state.called ? RED : AMBER, near = STRONG << 24 | rgb, far = (int) (STRONG * Math.max(0.0, 1.0 - state.far / LampSoldier.REACH)) << 24 | rgb;
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < SIDES; i++) {
				Vec3 a = round(side, up, i), b = round(side, up, i + 1);
				Flat.both(buffer, pose, state.lamp.add(a.scale(0.12)), near, state.lamp.add(b.scale(0.12)), near, at(state, b), far, at(state, a), far);
			}
		});
	}

	/** The way out from the cone's middle to its {@code i}th corner (unit). */
	private static Vec3 round(Vec3 side, Vec3 up, int i) {
		double a = Math.PI * 2.0 * i / SIDES;
		return side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
	}

	private static Vec3 at(State state, Vec3 out) {
		return state.lamp.add(state.way.scale(state.far)).add(out.scale(0.12 + state.far * Math.tan(Math.toRadians(LampSoldier.HALF_WIDTH))));
	}
}
