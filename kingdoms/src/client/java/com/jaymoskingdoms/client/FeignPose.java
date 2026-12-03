package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FeignSick;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Faking sick ({@link FeignSick}), drawn (Andy, 2026-12-03):
 * <ul>
 * <li><b>Curled up</b> ({@link FeignSick#CURLING}): down on the side, knees drawn up, arms round the stomach, head tucked;
 * rocking a little while they groan, and the shoulders jerk with each cough (the server marks each one). Powers' kneel
 * stands aside for it ({@code CrouchPose.standAside}). In first person the eyes are down on the ground with the head
 * ({@code LassoCameraMixin}).</li>
 * <li><b>Leaning over them</b> ({@link FeignSick#LEANING_OVER}): the captor who believed it bent at the waist over them, one
 * hand reaching down, the other on his knee (his belt in reach).</li>
 * </ul>
 * Laid over the model right after it's posed, like the other poses here; a lean only on a humanoid model.
 */
public final class FeignPose {
	/** This frame's {kind, age in ticks, ticks since the last cough, side} on its render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:feign");
	static final int CURL = 1, LEAN = 2;
	/** Lying on the side: lifted this share of the body's width off the ground; vanilla's crouch drop taken back (blocks). */
	static final float LIE_LIFT = 0.45F, CROUCH_DROP = 0.125F;
	/** A cough's jerk lasts this long (ticks). */
	static final float COUGH_TICKS = 9.0F;
	/** How far the captor bends over (degrees), and his hips' height (blocks, at scale 1). */
	static final float BEND = 42.0F, HIPS = 0.75F;
	/** The eyes of one lying curled are this high (blocks). */
	public static final double CURLED_EYES = 0.3;

	private FeignPose() {
	}

	/** Powers' kneel stands aside for one curled up (a kneel is how they got down there). */
	@SuppressWarnings("unchecked")
	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.reflect.Field field = Class.forName("com.jaymospowers.client.CrouchPose").getField("standAside");
			Predicate<Object> was = (Predicate<Object>) field.get(null);
			Predicate<Object> curled = e -> e instanceof Entity entity && entity.hasAttached(FeignSick.CURLING);
			field.set(null, was == null ? curled : was.or(curled));
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers' crouch has no stand-aside (older Powers?): a captive curled up keeps the kneel's legs", e);
		}
	}

	/** {@code player} lies curled up just now. */
	public static boolean curled(Player player) {
		return player.hasAttached(FeignSick.CURLING);
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		float age = entity.tickCount + partialTicks;
		Long cough = entity.getAttached(FeignSick.CURLING);
		if (cough != null && !entity.isPassenger()) {
			float since = Math.max(0.0F, entity.level().getGameTime() - cough + partialTicks);
			state.setData(KEY, new float[] {CURL, age, since, (entity.getId() & 1) == 0 ? 1.0F : -1.0F});
			return;
		}
		if (entity.hasAttached(FeignSick.LEANING_OVER)) {
			state.setData(KEY, new float[] {LEAN, age, 0.0F, 0.0F});
			return;
		}
		state.setData(KEY, null);
	}

	/** After the body's been turned to face its way: one curled is laid on their side; the captor bent over at the hips. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] data = state.getData(KEY);
		if (data == null || state.deathTime > 0.0F) {
			return;
		}
		if ((int)data[0] == LEAN) {
			float hips = HIPS + 0.125F;
			poseStack.translate(0.0F, hips, 0.0F);
			poseStack.rotate(Axis.XP.rotationDegrees(-BEND));
			poseStack.translate(0.0F, -hips, 0.0F);
			return;
		}
		float height = state.boundingBoxHeight / Math.max(entityScale, 0.01F);
		float width = state.boundingBoxWidth / Math.max(entityScale, 0.01F);
		float side = data[3];
		float rock = Mth.sin(data[1] * 0.12F) * 3.0F + cough(data[2]) * 4.0F;
		poseStack.translate(side * height * 0.5F, width * LIE_LIFT + (state instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState humanoid && humanoid.isCrouching ? CROUCH_DROP : 0.0F), 0.0F);
		poseStack.rotate(Axis.ZP.rotationDegrees(side * (90.0F + rock)));
	}

	/** Right after a model was posed for this state (the body, and each armour piece). */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m) || living.deathTime > 0.0F) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null) {
			return;
		}
		// (vanilla's crouch moved these about: back where they belong first)
		m.head.resetPose();
		m.body.resetPose();
		m.rightArm.resetPose();
		m.leftArm.resetPose();
		m.rightLeg.resetPose();
		m.leftLeg.resetPose();
		if ((int)data[0] == LEAN) {
			// the legs straight under him again, one hand down to them and the other on his knee, looking down at them
			set(m.rightLeg, -BEND * Mth.DEG_TO_RAD, 0.0F, 0.04F);
			set(m.leftLeg, -BEND * Mth.DEG_TO_RAD + 0.12F, 0.0F, -0.04F);
			set(m.rightArm, -0.65F + Mth.sin(data[1] * 0.1F) * 0.05F, -0.1F, 0.05F);
			set(m.leftArm, -0.45F, 0.2F, -0.1F);
			m.head.xRot = 0.35F;
			m.head.yRot *= 0.3F;
			m.head.zRot = 0.0F;
			return;
		}
		// knees drawn up, arms wrapped round the stomach, head tucked down
		float jerk = cough(data[2]);
		float breath = Mth.sin(data[1] * 0.12F) * 0.04F;
		set(m.rightLeg, -1.75F, 0.0F, 0.06F);
		set(m.leftLeg, -1.55F, 0.0F, -0.06F);
		set(m.rightArm, -0.95F - jerk * 0.3F + breath, -0.65F, 0.0F);
		set(m.leftArm, -0.85F - jerk * 0.3F + breath, 0.65F, 0.0F);
		m.body.xRot = 0.35F + jerk * 0.15F;
		m.head.xRot = 0.65F + jerk * 0.25F;
		m.head.yRot = 0.0F;
		m.head.zRot = 0.0F;
	}

	/** A cough's jerk: up sharp, then easing off (0 to 1), {@code since} ticks after it. */
	private static float cough(float since) {
		if (since >= COUGH_TICKS) {
			return 0.0F;
		}
		float t = since / COUGH_TICKS;
		return Mth.sin(t * Mth.PI) * (1.0F - t * 0.5F);
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.xRot = x;
		part.yRot = y;
		part.zRot = z;
	}
}
