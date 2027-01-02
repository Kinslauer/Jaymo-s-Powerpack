package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WallLean;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client's half of leaning on walls ({@link WallLean}): bodies drawn against what they lean on, eased in and out, and the
 * ] wheel's gesture, which walks you to the nearest thing to lean on first.
 * <p>
 * The feet stay where the server has them; the drawn body is slid and tipped ({@link #rotate}, in the body's own frame: +x to its
 * right, +y up, +z behind it, blocks) till it touches the face the server measured, then the limbs are set ({@link #apply}) and
 * knees and elbows bent with Jaymo's Powers' KneeBend as the model is drawn ({@link #bend}); without Powers the limbs are straight.
 * Your own body isn't moved while you look out of its eyes.
 */
public final class WallLeanPose {
	/** A share of the whole lean eased in or out each tick. */
	static final float STEP = 0.125F;
	/** The player's model in blocks: a pixel, half the body's depth, half its width with the arms, the hips' and shoulders' heights. */
	static final float PX = 0.9375F / 16.0F, HALF_DEEP = 2.0F * PX, HALF_WIDE = 8.0F * PX, HIP = 12.0F * PX, SHOULDERS = 23.0F * PX,
		// (the back of the head, which sticks out past the back: that's what meets a wall)
		HEAD_DEEP = 4.25F * PX, HEAD_UP = 28.0F * PX;
	/** How far back (or, a shoulder, sideways) the whole body tips, by {@link WallLean.Style} (radians). */
	static final float[] TIP = {0.03F, 0.03F, 0.16F, 0.14F, -0.05F};
	/** How far out the legs are set from a back on a wall (radians). */
	static final float LEGS_OUT = 0.28F;
	/** The head turns this far from a leaning body (degrees). */
	static final float HEAD = 75.0F;
	/** Elbow and knee, this far down their part from its joint (pixels). */
	static final float ELBOW = 4.0F, KNEE = 6.0F;
	/** The gesture: how far round you it looks for something (blocks), how fast it walks you there (blocks a tick), and for how long at most. */
	static final int LOOK = 4;
	static final double WALK = 0.12;
	static final int WALK_MAX = 70;

	/** This frame's {style, weight, gap, top, deep, age, hands full (1) or not} on a leaner's render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:wall_lean");

	private static final class Body {
		float before, now;
		WallLean.Stance stance;
	}

	private static final Map<Integer, Body> BODIES = new HashMap<>();
	private static @Nullable Vec3 walkTo;
	private static Direction walkBack = Direction.NORTH;
	private static int walked;
	private static @Nullable MethodHandle bend;
	private static boolean lookedForBend;

	private WallLeanPose() {
	}

	static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(WallLeanPose::walk);
		ClientTickEvents.END_CLIENT_TICK.register(WallLeanPose::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BODIES.clear();
			walkTo = null;
		});
		// Jaymo's Powers' ] wheel: the Lean gesture
		var share = FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:wall_lean_has", (java.util.function.Predicate<Player>) player -> ClientPlayNetworking.canSend(WallLean.Now.TYPE));
		share.put("jaymoskingdoms:wall_lean_use", (Runnable) WallLeanPose::gesture);
	}

	// ---- the gesture -------------------------------------------------------------------------------------------------

	/** Up if you're leaning; else off to the nearest thing to lean on, or word that there's none. */
	private static void gesture() {
		LocalPlayer me = Minecraft.getInstance().player;
		if (me == null || !ClientPlayNetworking.canSend(WallLean.Now.TYPE)) {
			return;
		}
		if (WallLean.leaning(me)) {
			ClientPlayNetworking.send(new WallLean.Now(0));
			return;
		}
		Level level = me.level();
		Vec3 here = me.position();
		walkTo = null;
		walked = 0;
		double nearest = consider(level, me, here, here, Double.MAX_VALUE);
		for (int x = -LOOK; x <= LOOK; x++) {
			for (int z = -LOOK; z <= LOOK; z++) {
				BlockPos at = me.blockPosition().offset(x, 0, z);
				Vec3 stand = new Vec3(at.getX() + 0.5, here.y, at.getZ() + 0.5);
				if (stand.distanceTo(here) - 1.0 < nearest && open(level, me, here, stand)) {
					nearest = consider(level, me, here, stand, nearest);
				}
			}
		}
		if (walkTo == null) {
			me.sendOverlayMessage(Component.translatable("wall_lean.jaymoskingdoms.none"));
		}
	}

	/** Keeps the walk to what's nearest {@code stand} if it's shorter than {@code nearest}; the shortest so far. */
	private static double consider(Level level, LocalPlayer me, Vec3 here, Vec3 stand, double nearest) {
		WallLean.Spot spot = WallLean.around(level, me, stand);
		if (spot == null) {
			return nearest;
		}
		double in = Math.max(0.0, spot.gap() - WallLean.AGAINST);
		Vec3 to = stand.add(spot.back().getStepX() * in, 0.0, spot.back().getStepZ() * in);
		double far = to.distanceTo(here);
		if (far >= nearest) {
			return nearest;
		}
		walkTo = to;
		walkBack = spot.back();
		return far;
	}

	/** Whether {@code me} fits at {@code stand}, on firm ground, with nothing in the way there. */
	private static boolean open(Level level, LocalPlayer me, Vec3 here, Vec3 stand) {
		var box = me.getBoundingBox().move(stand.subtract(here));
		if (!level.noCollision(me, box.deflate(1.0E-3)) || level.noCollision(me, box.move(0.0, -0.6, 0.0))) {
			return false;
		}
		for (double up : new double[] {0.3, 1.2}) {
			if (level.clip(new ClipContext(here.add(0.0, up, 0.0), stand.add(0.0, up, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me))
				.getType() != HitResult.Type.MISS) {
				return false;
			}
		}
		return true;
	}

	/** The gesture's walk, a tick at a time; any move of your own calls it off. */
	private static void walk(Minecraft minecraft) {
		LocalPlayer me = minecraft.player;
		if (walkTo == null || me == null) {
			return;
		}
		var o = minecraft.options;
		if (++walked > WALK_MAX || !me.onGround() || me.hurtTime > 0 || o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown()
			|| o.keyJump.isDown() || o.keyShift.isDown() || o.keyAttack.isDown() || o.keyUse.isDown()) {
			walkTo = null;
			return;
		}
		double x = walkTo.x - me.getX(), z = walkTo.z - me.getZ(), far = Math.sqrt(x * x + z * z);
		if (far < 0.06) {
			me.setDeltaMovement(0.0, me.getDeltaMovement().y, 0.0);
			// (a moment for the last step to reach the server: it must see them stood there)
			if (me.position().distanceToSqr(me.xo, me.yo, me.zo) < 1.0E-5) {
				walkTo = null;
				ClientPlayNetworking.send(new WallLean.Now(walkBack.get2DDataValue()));
			}
			return;
		}
		double step = Math.min(WALK, far) / far;
		me.setDeltaMovement(x * step, me.getDeltaMovement().y, z * step);
	}

	// ---- the bodies --------------------------------------------------------------------------------------------------

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			return;
		}
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			WallLean.Stance stance = entity instanceof LivingEntity living && !living.isDeadOrDying() ? living.getAttached(WallLean.STANCE) : null;
			Body b = BODIES.get(entity.getId());
			if (b == null) {
				if (stance == null) {
					continue;
				}
				BODIES.put(entity.getId(), b = new Body());
			}
			if (stance != null) {
				b.stance = stance;
			}
			b.before = b.now;
			b.now = Mth.clamp(b.now + (stance != null ? STEP : -STEP * 1.5F), 0.0F, 1.0F);
			if (b.before == 0.0F && b.now == 0.0F) {
				BODIES.remove(entity.getId());
			}
		}
		if (minecraft.level.getGameTime() % 200L == 0L) {
			BODIES.keySet().removeIf(id -> minecraft.level.getEntity(id) == null);
		}
	}

	private static float ease(float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	/** Render-state extraction: the lean for this frame, the body turned off the wall and the head kept looking where it looks. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Body b = BODIES.isEmpty() ? null : BODIES.get(entity.getId());
		Minecraft minecraft = Minecraft.getInstance();
		if (b == null || entity.isDeadOrDying() || entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson()) {
			return;
		}
		float w = ease(Mth.lerp(partialTicks, b.before, b.now));
		if (w <= 0.0F) {
			return;
		}
		WallLean.Stance s = b.stance;
		boolean full = state instanceof ArmedEntityRenderState && !(entity.getMainHandItem().isEmpty() && entity.getOffhandItem().isEmpty());
		state.setData(KEY, new float[] {s.how().ordinal(), w, s.gap(), s.top(), s.deep(), entity.tickCount + partialTicks, full ? 1.0F : 0.0F});
		float head = state.bodyRot + state.yRot;
		// (a shoulder on it: side on, the wall at the right hand)
		state.bodyRot = Mth.rotLerp(w, state.bodyRot, s.yaw() + (s.how() == WallLean.Style.SHOULDER ? 90.0F : 0.0F));
		state.yRot = Mth.clamp(Mth.wrapDegrees(head - state.bodyRot), -Mth.lerp(w, 180.0F, HEAD), Mth.lerp(w, 180.0F, HEAD));
	}

	/** As the model is set up: the body slid till it touches, and tipped against it. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		float[] lean = state.getData(KEY);
		if (lean == null) {
			return;
		}
		float[] at = place(lean);
		poseStack.translate(at[0], at[1], at[2]);
		if (at[3] != 0.0F) {
			poseStack.rotateDegrees(Axis.XP, at[3] * Mth.RAD_TO_DEG);
		}
		if (at[4] != 0.0F) {
			poseStack.rotateDegrees(Axis.ZP, at[4] * Mth.RAD_TO_DEG);
		}
	}

	/** Where a leaning body is drawn: {right, up, back (blocks)}, then its tip back and its tip to the left (radians). */
	static float[] place(float[] lean) {
		WallLean.Style style = WallLean.Style.values()[(int) lean[0]];
		float w = lean[1], gap = lean[2], top = lean[3], deep = lean[4], tip = TIP[style.ordinal()];
		return switch (style) {
			// (the hips sink as the legs go out)
			case FOOT, FOLD -> new float[] {0.0F, -HIP * (1.0F - Mth.cos(LEGS_OUT - tip)) * w, (gap - HEAD_DEEP - HEAD_UP * Mth.sin(tip)) * w, tip * w, 0.0F};
			case SHOULDER -> new float[] {(gap - HALF_WIDE * Mth.cos(tip) - SHOULDERS * Mth.sin(tip)) * w, 0.0F, 0.0F, 0.0F, -tip * w};
			case ELBOWS -> new float[] {0.0F, 0.0F, (gap - HALF_DEEP - top * Mth.sin(tip)) * w, tip * w, 0.0F};
			case SIT -> new float[] {0.0F, (top + HALF_DEEP - HIP) * w, (gap + Math.min(0.24F, deep * 0.5F)) * w, tip * w, 0.0F};
		};
	}

	/** Right after a model was posed for this state: arms, legs and head. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		float[] lean = living.getData(KEY);
		if (lean == null) {
			return;
		}
		float w = lean[1], age = lean[5];
		boolean full = lean[6] > 0.0F;
		float breath = Mth.sin(age * 0.07F) * 0.02F;
		switch (WallLean.Style.values()[(int) lean[0]]) {
			case FOOT -> {
				set(m.leftLeg, -LEGS_OUT, 0.0F, -0.04F, w);
				// (the thigh up and out, the shin folded back to the wall: #bend)
				set(m.rightLeg, bender() == null ? -LEGS_OUT : -0.5F, 0.0F, 0.06F, w);
				set(m.rightArm, full ? -0.1F : 0.12F, 0.0F, 0.1F + breath, w);
				set(m.leftArm, full ? -0.1F : 0.12F, 0.0F, -0.1F - breath, w);
				m.head.xRot += 0.08F * w;
			}
			case FOLD -> {
				set(m.leftLeg, -LEGS_OUT, 0.0F, 0.0F, w);
				set(m.rightLeg, -LEGS_OUT - 0.16F, 0.0F, -0.3F, w);
				arms(m, full, breath, w);
			}
			case SHOULDER -> {
				// (the far foot crossed over in front of the one the weight's on)
				set(m.rightLeg, 0.0F, 0.0F, 0.02F, w);
				set(m.leftLeg, -0.2F, 0.0F, 0.34F, w);
				arms(m, full, breath, w);
				m.head.zRot += TIP[WallLean.Style.SHOULDER.ordinal()] * 0.6F * w;
			}
			case ELBOWS -> {
				set(m.leftLeg, -0.22F, 0.0F, 0.0F, w);
				set(m.rightLeg, -0.4F, 0.0F, -0.26F, w);
				set(m.rightArm, 0.85F + breath, 0.0F, 0.3F, w);
				set(m.leftArm, 0.85F + breath, 0.0F, -0.3F, w);
				m.head.xRot -= 0.05F * w;
			}
			case SIT -> {
				float swing = Mth.sin(age * 0.06F) * 0.06F;
				set(m.rightLeg, -1.48F, 0.1F, 0.0F, w);
				set(m.leftLeg, -1.48F + swing * 0.3F, -0.1F, 0.0F, w);
				set(m.rightArm, full ? -0.45F : 0.3F, 0.0F, 0.18F + breath, w);
				set(m.leftArm, full ? -0.45F : 0.3F, 0.0F, -0.18F - breath, w);
			}
		}
	}

	/** Arms folded, or hanging with something in the hands. */
	private static void arms(HumanoidModel<?> m, boolean full, float breath, float w) {
		if (full) {
			set(m.rightArm, -0.12F, 0.0F, 0.08F + breath, w);
			set(m.leftArm, -0.12F, 0.0F, -0.08F - breath, w);
			return;
		}
		set(m.rightArm, -0.9F + breath, -0.75F, 0.0F, w);
		set(m.leftArm, -0.8F + breath, 0.75F, 0.0F, w);
	}

	/** Right before a leaner's model is drawn: knees and elbows bent (Powers' KneeBend straightens them after). */
	public static void bend(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		float[] lean = living.getData(KEY);
		if (lean == null || bender() == null) {
			return;
		}
		float w = lean[1];
		switch (WallLean.Style.values()[(int) lean[0]]) {
			case FOOT -> bend(m.rightLeg, 1.95F * w, KNEE);
			case ELBOWS -> {
				bend(m.rightArm, -1.5F * w, ELBOW);
				bend(m.leftArm, -1.5F * w, ELBOW);
			}
			case SIT -> {
				float swing = Mth.sin(lean[5] * 0.06F) * 0.14F;
				bend(m.rightLeg, (1.4F + swing) * w, KNEE);
				bend(m.leftLeg, (1.4F - swing) * w, KNEE);
			}
			default -> {
			}
		}
	}

	private static void bend(ModelPart limb, float angle, float joint) {
		MethodHandle how = bender();
		if (how == null) {
			return;
		}
		try {
			how.invoke(limb, angle, joint, false);
		} catch (Throwable e) {
			bend = null;
			JaymosKingdoms.LOGGER.warn("Couldn't bend a leaning body's limbs", e);
		}
	}

	private static @Nullable MethodHandle bender() {
		if (!lookedForBend) {
			lookedForBend = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bend = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.KneeBend"), "bend",
						MethodType.methodType(void.class, ModelPart.class, float.class, float.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' KneeBend for leaning on walls", e);
				}
			}
		}
		return bend;
	}

	private static void set(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}
}
