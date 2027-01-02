package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.MotionPrefs;
import com.jaymoskitchen.client.mixin.LivingEntityRendererInvoker;
import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.ragdoll.balance.BalancePose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws a body catching its balance ({@link BalanceClient}).
 * <p>
 * {@link BalancePose} gives every part in the standing model's space, the trunk tipped about the hips and the head and arms
 * already moved with it. A weapon, a shield, a pack or a cape is placed from the renderer's stack, though, some of them from
 * a pose of their own that never looks at the arms. So the trunk's move goes on the stack ({@link #rotate}): whatever the
 * body wears or holds comes along, and a raised guard or a swing stays just as it is on a trunk that leans. The legs, and
 * arms with nothing to do, are then set against that trunk ({@link #apply}) so that they come out where the pose has them.
 * <p>
 * It's only the drawing: gameplay's limbs ({@code LimbBoxes}, {@code BodyRig}) are worked out from the entity and never
 * from here.
 */
public final class BalanceDraw {
	/** One frame of a body catching its balance. */
	public static final class Frame {
		final BalancePose pose = new BalancePose();
		final BalanceClient.Track track;
		float partial;
		/** A model pixel on the renderer's stack (blocks, before the entity's own scale). */
		float pixel;
		/** How much of the pose shows (0 to 1). None until the stack is turned. */
		float share;
		/** The same of the arms' part of it: they ease back where the legs are simply let go. */
		float thrown;
		/** How far each arm, the right and the left, is left to what it's at (0 to 1). */
		final float[] arms = new float[2];
		/** How far arms that were folded on the chest are out of the fold (0 to 1), and whether the model last posed had them so. */
		float open;
		/** How far the body is still from the way the game has it face, if that has turned it all at once (degrees). */
		float lags;
		boolean folded;
		/** Whether the model last posed was drawn as a smaller body of another shape. */
		boolean small;
		/** What's still to go out of the elbows after the game put the arms to something else ({@link Held}; radians). */
		final float[] bentBy = new float[2];
		/** A blow's own snap of the head or an arm this pass ({@link #flinch}): the part, and its turn (radians). */
		int struck;
		float snapX, snapY, snapZ;
		/** The trunk's turn as the stack has it, and the whole one; and where each moves the model's origin (pixels). */
		final Quaternionf turned = new Quaternionf(), whole = new Quaternionf();
		final Vector3f turnedBy = new Vector3f(), wholeBy = new Vector3f();
		/** How the head, the arms and the legs of the last model came out. */
		final Again head = new Again();
		final Again[] limbs = {new Again(), new Again(), new Again(), new Again()};

		private void afresh() {
			head.known = false;
			for (Again limb : limbs) {
				limb.known = false;
			}
		}

		Frame(BalanceClient.Track track, float partial, float pixel) {
			this.track = track;
			this.partial = partial;
			this.pixel = pixel;
		}
	}

	/**
	 * Where a part was and where the balance put it. What a body wears is posed just as the body was, a model after another in
	 * one frame: a part that comes the same as the last one goes the same, without working it out again.
	 */
	static final class Again {
		private boolean known;
		private float x, y, z, xRot, yRot, zRot, toX, toY, toZ, toXRot, toYRot, toZRot;
		private PartPose rest = PartPose.ZERO;

		/** True if {@code part} has been put where it goes; if not, {@link #put} is to be told once it is. */
		boolean put(ModelPart part) {
			PartPose rests = part.getInitialPose();
			if (known && same(x, part.x) && same(y, part.y) && same(z, part.z) && same(xRot, part.xRot) && same(yRot, part.yRot) && same(zRot, part.zRot)
				&& (rests == rest || rests.equals(rest))) {
				part.setPos(toX, toY, toZ);
				part.setRotation(toXRot, toYRot, toZRot);
				return true;
			}
			known = false;
			x = part.x;
			y = part.y;
			z = part.z;
			xRot = part.xRot;
			yRot = part.yRot;
			zRot = part.zRot;
			rest = rests;
			return false;
		}

		void went(ModelPart part) {
			known = true;
			toX = part.x;
			toY = part.y;
			toZ = part.z;
			toXRot = part.xRot;
			toYRot = part.yRot;
			toZRot = part.zRot;
		}

		private static boolean same(float a, float b) {
			return Float.floatToRawIntBits(a) == Float.floatToRawIntBits(b);
		}
	}

	/** A body may be looked at so often in one frame (again for its shadow, or in a screen) before the first look's {@link Frame} is used anew. */
	static final int LOOKS = 4;

	/** A {@link Frame} of {@code track}'s, nothing of it shown yet: each has a few that it goes round. */
	static Frame frame(BalanceClient.Track track, float partial, float pixel) {
		if (track.frames == null) {
			track.frames = new Frame[LOOKS];
		}
		int i = track.framed++ & LOOKS - 1;
		Frame frame = track.frames[i];
		if (frame == null) {
			return track.frames[i] = new Frame(track, partial, pixel);
		}
		frame.partial = partial;
		frame.pixel = pixel;
		frame.share = frame.thrown = frame.open = frame.lags = 0.0F;
		frame.arms[0] = frame.arms[1] = frame.bentBy[0] = frame.bentBy[1] = 0.0F;
		frame.folded = false;
		frame.struck = 0;
		frame.afresh();
		return frame;
	}

	public static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:balance");

	/** With Reduced motion, this much of it. */
	private static final float REDUCED = 0.5F;
	/** The model's origin above the soles: {@code LivingEntityRenderer} lifts it 1.501 blocks of 16 pixels. */
	static final float ORIGIN = 1.501F * 16.0F;

	private static final boolean POWERS = FabricLoader.getInstance().isModLoaded("jaymospowers");
	/** With Jaymo's Powers, its own say on which poses have a body to themselves (scenes, downed, climbing...), and its swing's key. */
	private static final @Nullable MethodHandle PLAYER_POSED = powers("posedOtherwise", AvatarRenderState.class),
		MOB_POSED = powers("mobPosedOtherwise", LivingEntityRenderState.class);
	private static final @Nullable RenderStateDataKey<?> SWING = powersKey("com.jaymospowers.client.fight.SwingPose");
	/** Its falling pose, and how far on that is (0 to 1). */
	private static final @Nullable RenderStateDataKey<?> FALL = powersKey("com.jaymospowers.client.FreefallPose");
	private static final @Nullable MethodHandle FALLEN = fallen("strength", float.class), DIVES = fallen("dive", boolean.class);

	/**
	 * Poses that have only a mob's arms, which Powers counts as having its whole body: a spell's gesture (Jaymo's Kingdoms)
	 * and a weapon drawn or put away. One shoved in the middle of them catches its balance under them all the same.
	 */
	private static final @Nullable RenderStateDataKey<?> CASTS = key("com.jaymoskingdoms.client.CastPose"),
		DRAWS = key("com.jaymospowers.client.armory.NpcHolsterClient");

	private BalanceDraw() {
	}

	private static @Nullable RenderStateDataKey<?> key(String pose) {
		try {
			java.lang.reflect.Field field = Class.forName(pose).getDeclaredField("KEY");
			field.setAccessible(true);
			return (RenderStateDataKey<?>) field.get(null);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable MethodHandle powers(String name, Class<?> state) {
		if (!POWERS) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.PoseTakeover"), name,
				MethodType.methodType(boolean.class, state));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable RenderStateDataKey<?> powersKey(String pose) {
		if (!POWERS) {
			return null;
		}
		try {
			return (RenderStateDataKey<?>) Class.forName(pose).getField("KEY").get(null);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable MethodHandle fallen(String name, Class<?> type) {
		if (!POWERS) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findVirtual(Class.forName("com.jaymospowers.client.FreefallPose$Fall"), name,
				MethodType.methodType(type)).asType(MethodType.methodType(type, Object.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/**
	 * How far Powers' falling pose has {@code state}'s body, if that's the only other pose on it: it comes on little by
	 * little as a fall speeds up, and the balance goes out as it comes in, not all at once on a drop down a stair. Under 0
	 * if another pose has the body, or it dives.
	 */
	@SuppressWarnings("unchecked")
	private static float falls(LivingEntityRenderState state) {
		if (FALL == null || FALLEN == null || DIVES == null) {
			return -1.0F;
		}
		RenderStateDataKey<Object> key = (RenderStateDataKey<Object>) FALL;
		Object fall = state.getData(key);
		if (fall == null) {
			return -1.0F;
		}
		boolean other;
		state.setData(key, null);
		try {
			other = posedOtherwise(state);
		} finally {
			state.setData(key, fall);
		}
		try {
			return other || (boolean) DIVES.invokeExact(fall) ? -1.0F : Mth.clamp((float) FALLEN.invokeExact(fall), 0.0F, 1.0F);
		} catch (Throwable e) {
			return -1.0F;
		}
	}

	/** The models of those with another for their young, which a renderer has in use only while it draws one. */
	private static final java.lang.reflect.@Nullable Field GROWN = model("adultModel"), YOUNG = model("babyModel");

	private static java.lang.reflect.@Nullable Field model(String name) {
		try {
			java.lang.reflect.Field field = net.minecraft.client.renderer.entity.AgeableMobRenderer.class.getDeclaredField(name);
			field.setAccessible(true);
			return field;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** As {@link #pixel}, and the whole of its model as much bigger as some are made (a horse, a husk, a polar bear). */
	static double whole(LivingEntity entity, double height) {
		double pixel = pixel(entity, height);
		if (GeoBalance.pixel(entity) > 0.0) {
			return pixel;
		}
		try {
			EntityRenderer<? super LivingEntity, ?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
			if (renderer instanceof LivingEntityRenderer<?, ?, ?> drawn) {
				java.lang.reflect.Field field = entity.isBaby() ? YOUNG : GROWN;
				Object model = renderer instanceof net.minecraft.client.renderer.entity.AgeableMobRenderer<?, ?, ?> && field != null ? field.get(renderer) : drawn.getModel();
				float size = model instanceof Model<?> made ? made.root().getInitialPose().yScale() : 1.0F;
				return size > 0.1F && size < 10.0F ? pixel * size : pixel;
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (as above)
		}
		return pixel;
	}

	/**
	 * A model pixel of {@code entity} as it's drawn (blocks): asked of its renderer, as some of the game's people are drawn
	 * smaller than their height says (illagers, villagers, players). {@code height}: its own, which it's guessed from if that fails.
	 */
	static double pixel(LivingEntity entity, double height) {
		double geo = GeoBalance.pixel(entity);
		if (geo > 0.0) {
			return geo;
		}
		try {
			EntityRenderer<? super LivingEntity, ?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
			if (renderer instanceof LivingEntityRenderer<?, ?, ?> drawn
				&& renderer.createRenderState(entity, 1.0F) instanceof LivingEntityRenderState state) {
				PoseStack scale = new PoseStack();
				((LivingEntityRendererInvoker) drawn).jaymoskitchen$scale(state, scale);
				float size = scale.last().pose().getScale(Scratch.vec()).y();
				if (size > 0.1F && size < 10.0F) {
					return size * entity.getScale() / 16.0;
				}
			}
		} catch (RuntimeException e) {
			// (a renderer that can't be asked)
		}
		return height / 1.95 / 16.0;
	}

	/** Once a body's render state is filled in: its balance this frame, if it's catching it. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (entity.hurtTime > 0 && entity.hurtTime >= entity.hurtDuration - 1 && entity.isAlive()) {
			// (a blow has the game throw its legs, arms and tail out as if it ran, all in one frame, before it has moved at all)
			float runs = 4.0F * (float) Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo);
			state.walkAnimationSpeed = Math.min(state.walkAnimationSpeed, runs);
		}
		// (nearly every body there is keeps its balance without us, every frame: that ends here)
		BeastDraw.extract(entity, state, partialTicks);
		WalkDraw.extract(entity, state, partialTicks);
		LastLook.extract(entity, state);
		BalanceClient.Track track = BalanceClient.get(entity);
		// (your own body in first person keeps still: the view doesn't sway with it)
		boolean eyes = entity == Minecraft.getInstance().getCameraEntity() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		if (track != null) {
			track.look(entity);
		} else if (!eyes) {
			BalanceClient.seen(entity);
		}
		if (track == null || eyes || track.idle()) {
			clear(state, KEY);
			return;
		}
		Frame frame = frame(track, partialTicks, (float) (track.build.pixel() / Math.max(0.01F, entity.getScale() * track.grown)));
		track.body.sample(partialTicks, frame.pose);
		state.setData(KEY, frame);
	}

	/** {@code key} gone from {@code state}. Of one that never had it nothing is written down: a state keeps a place for every key it's told of, even for nothing. */
	public static void clear(EntityRenderState state, RenderStateDataKey<?> key) {
		if (state.getData(key) != null) {
			state.setData(key, null);
		}
	}

	/** Nothing of a balance or a walk of ours on {@code state}'s body in this frame. */
	static void leave(EntityRenderState state) {
		clear(state, KEY);
		clear(state, WalkDraw.KEY);
		BeastDraw.leave(state);
	}

	/** Whether the legs of {@code state}'s body are its walk's in this frame ({@link WalkDraw}): nothing else is to hold its feet. */
	public static boolean walks(EntityRenderState state) {
		return WalkDraw.walks(state);
	}

	/** The body with this {@code id} stands, and its foot {@code i} (0 the right) is kept at {@code x}, {@code z} in the world: its walk sets off from there. */
	public static void stood(int id, int i, double x, double z) {
		if (Minecraft.getInstance().level != null && Minecraft.getInstance().level.getEntity(id) instanceof LivingEntity entity) {
			WalkDraw.stood(entity, i, x, z);
		}
	}

	/** Whether {@code state}'s body is catching its balance: Entity Model Features is paused for it, as for our other poses. */
	public static boolean on(EntityRenderState state) {
		return state.getData(KEY) != null || BeastDraw.on(state);
	}

	/** After a renderer has turned the body to face its way (the stack at its feet, facing -z, y up): the trunk's lean. */
	public static void rotate(Model<?> model, LivingEntityRenderState state, PoseStack poseStack) {
		Frame balance = state.getData(KEY);
		WalkDraw.rotate(state, poseStack, balance == null ? 0.0F : shown(balance.track, balance.partial));
		if (!on(state)) {
			return;
		}
		int used = Scratch.open();
		try {
			leans(model, state, poseStack);
		} finally {
			Scratch.close(used);
		}
	}

	private static void leans(Model<?> model, LivingEntityRenderState state, PoseStack poseStack) {
		if (BeastDraw.on(state)) {
			BeastDraw.rotate(model, state, poseStack, posedOtherwise(state));
			return;
		}
		Frame frame = state.getData(KEY);
		if (frame == null) {
			return;
		}
		ModelPart root = model.root();
		if (state.deathTime > 0.0F || PackRig.of(model) || !root.hasChild("body") || !root.hasChild("head") || !root.hasChild("right_leg")
			|| !root.hasChild("left_leg")) {
			frame.share = 0.0F;
			frame.track.useless |= state.deathTime <= 0.0F;
			return;
		}
		PartPose rest = root.getChild("body").getInitialPose();
		lean(frame, state, poseStack, Scratch.vec(rest.x(), rest.y(), rest.z()), frame.pixel, ORIGIN);
	}

	/**
	 * The trunk's lean on the stack. {@code neck}: where the trunk hangs from (model pixels), {@code p}: a pixel on the
	 * stack, {@code origin}: how far over the soles the model's own origin is drawn (pixels).
	 */
	static void lean(Frame frame, LivingEntityRenderState state, PoseStack poseStack, Vector3f neck, float p, float origin) {
		frame.afresh();
		if (state.deathTime > 0.0F) {
			frame.share = 0.0F;
			return;
		}
		float fallen = 0.0F;
		if (!frame.track.overScene && posedOtherwise(state)) {
			fallen = falls(state);
			if (fallen < 0.0F || fallen >= 1.0F) {
				frame.share = 0.0F;
				frame.track.hide();
				return;
			}
		}
		frame.share = shown(frame.track, frame.partial) * (1.0F - fallen);
		frame.thrown = frame.track.thrown(frame.partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F) * (1.0F - fallen);
		frame.track.busy(busy(state, true), busy(state, false), state instanceof IllagerRenderState illager && illager.armPose == AbstractIllager.IllagerArmPose.CROSSED);
		frame.arms[0] = frame.track.arm(true, frame.partial);
		frame.arms[1] = frame.track.arm(false, frame.partial);
		frame.open = frame.track.open(frame.partial);
		if (frame.share <= 0.0F && frame.thrown <= 0.0F) {
			return;
		}
		BalancePose pose = frame.pose;
		float lags = Mth.wrapDegrees(state.bodyRot - pose.yaw);
		if (Math.abs(lags) > LAGS) {
			frame.lags = lags * frame.share;
			poseStack.rotate(Axis.YP.rotationDegrees(frame.lags));
		}
		int b = BalancePose.BODY;
		frame.whole.rotationZYX(pose.zRot[b], pose.yRot[b], pose.xRot[b]);
		frame.turned.identity().slerp(frame.whole, frame.share);
		// v is drawn at turn(v - neck) + neck + the neck's move
		frame.whole.transform(neck, frame.wholeBy).negate().add(neck).add(pose.x[b], pose.y[b], pose.z[b]);
		frame.turned.transform(neck, frame.turnedBy).negate().add(neck)
			.add(pose.x[b] * frame.share, pose.y[b] * frame.share, pose.z[b] * frame.share);
		// the model hangs upside down off the stack: its x and y the other way, its origin over the feet
		float up = origin * p;
		poseStack.translate(-frame.turnedBy.x * p, up - frame.turnedBy.y * p, frame.turnedBy.z * p);
		poseStack.rotate(Scratch.turn(-frame.turned.x, -frame.turned.y, frame.turned.z, frame.turned.w));
		poseStack.translate(0.0F, -up, 0.0F);
	}

	/**
	 * After the model has animated and every other pose has been set: the head, arms and legs against the trunk the stack
	 * leans. A model that took its pose over from another already posed (MCA's clothes and armour) is left as it is.
	 */
	public static void apply(Model<?> model, Object renderState) {
		if (!(renderState instanceof EntityRenderState state)) {
			return;
		}
		BeastDraw.walks(model, state);
		if (state instanceof LivingEntityRenderState living) {
			WalkDraw.apply(model, living);
		}
		if (!on(state)) {
			return;
		}
		int used = Scratch.open();
		try {
			balanced(model, renderState);
		} finally {
			Scratch.close(used);
		}
	}

	private static void balanced(Model<?> model, Object renderState) {
		BeastDraw.apply(model, renderState);
		Frame frame = frame(renderState);
		int struck = frame == null ? 0 : frame.struck;
		if (frame != null) {
			frame.struck = 0;
		}
		if (frame == null || model instanceof HumanoidModel<?> copy && PosedAlready.of(copy)) {
			return;
		}
		ModelPart root = model.root();
		BalancePose pose = frame.pose;
		frame.small = root.hasChild("right_leg") && reshaped(root.getChild("right_leg"));
		// (arms at something, or those of one that only limps, stay folded)
		frame.folded = Math.min(frame.arms[0], frame.arms[1]) < 1.0F && Tuck.opens(root, frame.track.tuck);
		frame.track.folds |= frame.folded;
		if (RagdollPose.pair(root) == null && root.hasChild("arms")) {
			sway(root.getChild("arms"), frame);
		}
		if (root.hasChild("body") && !frame.small) {
			// its own bend is the stack's now, but for the part of it a guard or a swing turns with
			ModelPart body = root.getChild("body");
			PartPose rest = body.getInitialPose();
			set(body, home(body, false), Scratch.turn().rotationZYX(rest.zRot(), rest.yRot(), rest.xRot()),
				frame.share * (1.0F - Math.max(frame.arms[0], frame.arms[1])));
		}
		if (root.hasChild("head") && !frame.head.put(root.getChild("head"))) {
			// laid under the way it looks, so it goes on looking there
			ModelPart head = root.getChild("head");
			Vector3f at = theirs(home(head, frame.small), frame).add(pose.x[BalancePose.HEAD], pose.y[BalancePose.HEAD], pose.z[BalancePose.HEAD]);
			Quaternionf turn = turn(pose, BalancePose.HEAD);
			against(frame.whole, frame.wholeBy, at, turn);
			if (frame.lags != 0.0F && renderState instanceof LivingEntityRenderState living) {
				// (it goes on looking there, as far as a neck turns, while the body comes round)
				float looks = Mth.clamp(Mth.wrapDegrees(living.yRot + frame.lags), -NECK, NECK) - living.yRot;
				turn(head, Scratch.turn().rotationY(looks * Mth.DEG_TO_RAD).mul(turn(head)));
			}
			ours(at, frame).sub(home(head, frame.small)).mul(frame.share);
			turn(head, Scratch.turn().slerp(turn, frame.share).mul(turn(head)));
			head.x += at.x;
			head.y += at.y;
			head.z += at.z;
			frame.head.went(head);
		}
		arm(root, "right_arm", frame, BalancePose.R_ARM, true);
		arm(root, "left_arm", frame, BalancePose.L_ARM, false);
		if (renderState instanceof IllagerRenderState illager) {
			held(root, frame, illager);
		}
		leg(root, "right_leg", frame, BalancePose.R_LEG);
		leg(root, "left_leg", frame, BalancePose.L_LEG);
		String hit = struck == HEAD ? "head" : struck == RIGHT_ARM ? "right_arm" : struck == LEFT_ARM ? "left_arm" : null;
		if (hit != null && root.hasChild(hit)) {
			ModelPart part = root.getChild(hit);
			part.xRot += frame.snapX;
			part.yRot += frame.snapY;
			part.zRot += frame.snapZ;
		}
	}

	/** A body less than this off the way the game has it face is there; and no neck turns further than this (degrees). */
	private static final float LAGS = 0.5F, NECK = 75.0F;

	/** The parts {@link #flinch} knows. */
	public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 3;

	/**
	 * A blow's flinch on a body that may be catching its balance from that same blow ({@code HitReactionsClient}, both
	 * packs'; Jaymo's Powers calls it by reflection). How much of the rest of the flinch is left to draw (1: all, the body
	 * isn't balancing): the steps and the lean show the rest. {@code part} (0 none): what was struck and its own snap, which
	 * is taken over here if the body is balancing, and laid on after the balance; of the head's, only what the balance's own
	 * whip of it falls short by. {@code part} under 0 only asks.
	 */
	public static float flinch(EntityRenderState state, int part, float x, float y, float z) {
		Frame frame = frame(state);
		if (frame == null) {
			return 1.0F;
		}
		if (part < 0) {
			return 1.0F - frame.share;
		}
		float k = 1.0F;
		if (part == HEAD) {
			float snap = Math.abs(x);
			// (how far the balance has the head turned against the trunk already)
			float whip = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(turn(frame.pose, BalancePose.HEAD).dot(frame.whole)))) * frame.share;
			k = snap <= 0.0F ? 0.0F : Math.max(0.0F, snap - whip) / snap;
		}
		frame.struck = part;
		frame.snapX = x * k;
		frame.snapY = y * k;
		frame.snapZ = z * k;
		return 1.0F - frame.share;
	}

	/** Right before the model is drawn, ahead of every other pose's bends (the first to fold a limb has it): the knees and elbows. */
	public static void fold(Model<?> model, Object renderState) {
		BeastDraw.fold(model, renderState);
		LastLook.take(model, renderState);
		Frame frame = frame(renderState);
		if (frame == null || frame.share <= 0.0F) {
			WalkDraw.fold(model, renderState);
		}
		if (frame == null) {
			return;
		}
		ModelPart root = model.root();
		float[] bend = frame.pose.bend;
		if (frame.share > 0.0F && root.hasChild("right_leg") && root.hasChild("left_leg")) {
			for (int i = 0; i < 2; i++) {
				float knee = bend[i == 0 ? BalancePose.R_KNEE : BalancePose.L_KNEE] * frame.share + WalkDraw.knee(renderState, i, frame.share);
				LimbFolds.knee(root.getChild(i == 0 ? "right_leg" : "left_leg"), knee);
				RobeHem.bent(i, knee);
			}
		}
		if (folds(frame, true) && root.hasChild("right_arm")) {
			LimbFolds.elbow(root.getChild("right_arm"), elbow(frame, true));
		}
		if (folds(frame, false) && root.hasChild("left_arm")) {
			LimbFolds.elbow(root.getChild("left_arm"), elbow(frame, false));
		}
	}

	/** How much of an elbow's fold shows: all of it gone by the time the arm is half at something else, whose own fold then has it. */
	private static float fold(Frame frame, boolean right) {
		return smooth(frame.thrown) * Math.max(0.0F, 1.0F - 2.0F * frame.arms[right ? 0 : 1]);
	}

	/** Whether the balance has that elbow. */
	private static boolean folds(Frame frame, boolean right) {
		return frame.folded || fold(frame, right) > 0.0F || frame.bentBy[right ? 0 : 1] != 0.0F;
	}

	private static float elbow(Frame frame, boolean right) {
		float bend = frame.pose.bend[right ? BalancePose.R_ELBOW : BalancePose.L_ELBOW];
		return LimbFolds.elbow((frame.folded ? Mth.lerp(out(frame, right), TUCKED, bend) : bend * fold(frame, right)) + frame.bentBy[right ? 0 : 1]);
	}

	/** How an illager's arms were drawn in the last frame, and what they were at; and how far that was from what they went to. */
	static final class Held {
		/** How long (ticks) the arms take from the one to the other. */
		private static final float TAKES = 6.0F;
		private int at = -1;
		private double seen, since = -1000.0;
		private final Quaternionf[] turn = {new Quaternionf(), new Quaternionf()}, off = {new Quaternionf(), new Quaternionf()};
		private final Vector3f[] place = {new Vector3f(), new Vector3f()}, moved = {new Vector3f(), new Vector3f()};
		private final float[] bend = new float[2], bent = new float[2];
	}

	/**
	 * The game unfolds an illager's arms and raises its axe in one frame as it turns on someone, and a shove is often what
	 * makes it. While it's catching its balance its arms go from the one to the other little by little.
	 */
	private static void held(ModelPart root, Frame frame, IllagerRenderState state) {
		Held held = frame.track.held;
		ModelPart pair = RagdollPose.pair(root);
		if (pair == null && (held.at < 0 || !root.hasChild("right_arm") || !root.hasChild("left_arm"))) {
			return;
		}
		frame.bentBy[0] = frame.bentBy[1] = 0.0F;
		if (pair != null && pair.visible) {
			held.at = -1;
			return;
		}
		double now = ClientRagdolls.clock() + frame.partial;
		// (armour goes the way its body's arms do)
		boolean goes = pair != null && held.at >= 0 && held.at != state.armPose.ordinal() && Math.abs(now - held.seen) < 2.0;
		if (pair != null) {
			held.at = state.armPose.ordinal();
			held.seen = now;
		}
		if (goes) {
			held.since = now;
		}
		float left = 1.0F - smooth((float) (now - held.since) / Held.TAKES);
		for (int i = 0; i < 2; i++) {
			ModelPart arm = root.getChild(i == 0 ? "right_arm" : "left_arm");
			Quaternionf turn = turn(arm);
			float bend = folds(frame, i == 0) ? elbow(frame, i == 0) : 0.0F;
			if (goes) {
				held.off[i].set(turn).conjugate().premul(held.turn[i]);
				held.moved[i].set(held.place[i]).sub(arm.x, arm.y, arm.z);
				held.bent[i] = held.bend[i] - bend;
			}
			if (left > 0.0F) {
				turn.premul(Scratch.turn().slerp(held.off[i], left));
				turn(arm, turn);
				arm.x += held.moved[i].x * left;
				arm.y += held.moved[i].y * left;
				arm.z += held.moved[i].z * left;
				frame.bentBy[i] = held.bent[i] * left;
			}
			if (pair != null) {
				held.turn[i].set(turn);
				held.place[i].set(arm.x, arm.y, arm.z);
				held.bend[i] = bend + frame.bentBy[i];
			}
		}
	}

	/** How far an arm that was folded on the chest is from there to where the balance has it (0 to 1). */
	private static float out(Frame frame, boolean right) {
		return smooth(frame.thrown * (1.0F - frame.arms[right ? 0 : 1])) * smooth(frame.open);
	}

	static float smooth(float x) {
		float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** How an arm of {@code track}'s body is turned against its trunk in its latest pose. */
	static Quaternionf armWas(BalanceClient.Track track, boolean right) {
		BalancePose pose = new BalancePose();
		track.body.sample(1.0F, pose);
		return turn(pose, BalancePose.BODY).conjugate().mul(turn(pose, right ? BalancePose.R_ARM : BalancePose.L_ARM));
	}

	/** The elbows of arms folded on the chest (radians). */
	static final float TUCKED = -Mth.HALF_PI;
	/** From the middle of an arm folded on the chest to the middle of the chest, and from an arm's joint to its own middle (pixels). */
	private static final float TUCKED_OUT = 6.0F, MIDDLE = 1.0F;

	/**
	 * Where one of an illager's two free arms is just as the pair folded on its chest is drawn, its elbow at {@link #TUCKED}:
	 * the upper arm in the pair's shoulder, the forearm in its half of the bar across.
	 */
	static void tuck(ModelPart root, boolean right, Vector3f at, Quaternionf turn) {
		ModelPart pair = RagdollPose.pair(root);
		float side = right ? -1.0F : 1.0F;
		turn.set(turn(pair));
		turn.transform(at.set(side * TUCKED_OUT, 0.0F, MIDDLE)).add(pair.x, pair.y, pair.z);
		turn.rotateY(side * Mth.HALF_PI);
		if (!root.hasChild("arms")) {
			// (the trunk's own)
			ModelPart body = root.getChild("body");
			Quaternionf trunk = turn(body);
			trunk.transform(at).add(body.x, body.y, body.z);
			turn.premul(trunk);
		}
	}

	/** How much of the way the arms are thrown goes into a pair that is all a body has, and the most of it (radians): lifted, and tipped. */
	private static final float LIFTS = 0.4F, LIFTS_MOST = 0.5F, TIPS = 0.15F, TIPS_MOST = 0.12F;

	/** A villager's arms are only ever drawn folded, as one part: they come up off its chest and tip as it throws its weight about. */
	private static void sway(ModelPart pair, Frame frame) {
		float free = frame.thrown * (1.0F - Math.max(frame.arms[0], frame.arms[1]));
		if (free <= 0.0F) {
			return;
		}
		float right = thrown(frame, BalancePose.R_ARM), left = thrown(frame, BalancePose.L_ARM);
		pair.xRot -= Math.min(LIFTS_MOST, (right + left) * 0.5F * LIFTS) * free;
		pair.zRot += Mth.clamp((right - left) * TIPS, -TIPS_MOST, TIPS_MOST) * free;
	}

	/** How far an arm is from hanging along the trunk (radians). */
	private static float thrown(Frame frame, int part) {
		Vector3f down = turn(frame.pose, part).transform(Scratch.vec(0.0F, 1.0F, 0.0F)), trunk = frame.whole.transform(Scratch.vec(0.0F, 1.0F, 0.0F));
		return (float) Math.acos(Mth.clamp(down.dot(trunk), -1.0F, 1.0F));
	}

	/**
	 * Once the stack is on a hand, where the whole arm would have it, and before what it holds is drawn: carried round the
	 * elbow with the forearm, so the thing stays in the fist. So it is with a body lying limp, or getting up.
	 */
	public static void hand(EntityRenderState state, boolean right, PoseStack poseStack) {
		if (state.getData(KEY) == null && state.getData(RagdollPose.KEY) == null && state.getData(RisePose.KEY) == null) {
			return;
		}
		int used = Scratch.open();
		try {
			carried(state, right, poseStack);
		} finally {
			Scratch.close(used);
		}
	}

	private static void carried(EntityRenderState state, boolean right, PoseStack poseStack) {
		RagdollPose limp = state.getData(RagdollPose.KEY);
		float lies = limp != null ? limp.elbow(right) : RisePose.elbow(state, right);
		if (lies != 0.0F) {
			poseStack.rotateAround(Scratch.turn().rotationX(lies), 0.0F, LimbFolds.ELBOW / 16.0F, 0.0F);
			return;
		}
		Frame frame = frame(state);
		if (frame != null && folds(frame, right) && LimbFolds.works()) {
			poseStack.rotateAround(Scratch.turn().rotationX(elbow(frame, right)), 0.0F, LimbFolds.ELBOW / 16.0F, 0.0F);
		}
	}

	/** Whether the balance has both of {@code state}'s elbows: no other pose's fold is drawn on them then. */
	public static boolean folds(EntityRenderState state) {
		Frame frame = frame(state);
		return frame != null && folds(frame, true) && folds(frame, false) && LimbFolds.works();
	}

	/** How much of {@code track}'s pose is drawn (0 to 1), when nothing else has the body. */
	static float shown(BalanceClient.Track track, float partial) {
		return track.share(partial) * (MotionPrefs.reduced() ? REDUCED : 1.0F);
	}

	private static @Nullable Frame frame(Object renderState) {
		Frame frame = renderState instanceof EntityRenderState state ? state.getData(KEY) : null;
		return frame == null || frame.share <= 0.0F && frame.thrown <= 0.0F ? null : frame;
	}

	private static void arm(ModelPart root, String name, Frame frame, int part, boolean right) {
		// (without a jolt as it's let go of)
		float free = smooth(frame.thrown) * (1.0F - frame.arms[right ? 0 : 1]);
		if (!root.hasChild(name) || free <= 0.0F && !frame.folded) {
			return;
		}
		ModelPart arm = root.getChild(name);
		Vector3f home = home(arm, frame.small);
		if (frame.folded) {
			// out of the fold, and back into it at the end
			Vector3f from = Scratch.vec();
			Quaternionf tucked = Scratch.turn();
			Tuck.of(root, right, frame.track.tuck, from, tucked);
			arm.setPos(from.x, from.y, from.z);
			turn(arm, tucked);
			free = out(frame, right);
		}
		Again again = frame.limbs[right ? 0 : 1];
		if (again.put(arm)) {
			return;
		}
		Vector3f at = theirs(home, frame).add(frame.pose.x[part], frame.pose.y[part], frame.pose.z[part]);
		Quaternionf turn = turn(frame.pose, part);
		against(frame.whole, frame.wholeBy, at, turn);
		ours(at, frame);
		set(arm, at, turn, free);
		again.went(arm);
	}

	/** A leg goes where the pose has it in the world, whatever the trunk over it does: the sole stays on its spot. */
	private static void leg(ModelPart root, String name, Frame frame, int part) {
		if (!root.hasChild(name)) {
			return;
		}
		ModelPart leg = root.getChild(name);
		Again again = frame.limbs[part == BalancePose.R_LEG ? 2 : 3];
		if (again.put(leg)) {
			return;
		}
		Vector3f at = Scratch.vec(leg.x, leg.y, leg.z);
		Quaternionf turn = turn(leg);
		stepped(frame, part, home(leg, frame.small), at, turn);
		turn(leg, turn);
		leg.x = at.x;
		leg.y = at.y;
		leg.z = at.z;
		again.went(leg);
	}

	/** As {@link #leg} on a hip {@code at} and its {@code turn} (model space), one that stands at {@code rest}: both are changed. */
	static void stepped(Frame frame, int part, Vector3f rest, Vector3f at, Quaternionf turn) {
		BalancePose pose = frame.pose;
		theirs(at, frame).lerp(theirs(rest, frame).add(pose.x[part], pose.y[part], pose.z[part]), frame.share);
		turn.slerp(turn(pose, part), frame.share);
		against(frame.turned, frame.turnedBy, at, turn);
		ours(at, frame);
	}

	/** The soles in the model's space. */
	private static final float SOLES = 24.0F;

	/** A place on a smaller body of another shape as the balance, which knows legs of 12 pixels, has it: the soles are the same in both. */
	private static Vector3f theirs(Vector3f at, Frame frame) {
		return frame.small ? at.sub(0.0F, SOLES, 0.0F).div(frame.track.tall).add(0.0F, SOLES, 0.0F) : at;
	}

	/** And back. */
	private static Vector3f ours(Vector3f at, Frame frame) {
		return frame.small ? at.sub(0.0F, SOLES, 0.0F).mul(frame.track.tall).add(0.0F, SOLES, 0.0F) : at;
	}

	/** Whether a body's leg is drawn longer or shorter than its model was made: the body is another's shape (a goblin's), its parts in other places. */
	static boolean reshaped(ModelPart leg) {
		return Math.abs(leg.yScale - leg.getInitialPose().yScale()) > 0.01F;
	}

	/** Where a part's joint is on the body standing still: one drawn broader than its model was made (grown strong) has its limbs further out, a {@code small} one everything elsewhere. */
	static Vector3f home(ModelPart part, boolean small) {
		PartPose rest = part.getInitialPose();
		if (small) {
			return Scratch.vec(part.x, part.y, part.z);
		}
		return Scratch.vec(part.xScale != rest.xScale() && Math.abs(part.x - rest.x()) < BROADER ? part.x : rest.x(), rest.y(), rest.z());
	}

	/** No body is broader than that (pixels to a side): an arm further off is swung there. */
	private static final float BROADER = 2.0F;

	private static Quaternionf turn(BalancePose pose, int i) {
		return Scratch.turn().rotationZYX(pose.zRot[i], pose.yRot[i], pose.xRot[i]);
	}

	static Quaternionf turn(ModelPart part) {
		return Scratch.turn().rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	static void turn(ModelPart part, Quaternionf turn) {
		Vector3f angles = turn.getEulerAnglesZYX(Scratch.vec());
		part.xRot = angles.x;
		part.yRot = angles.y;
		part.zRot = angles.z;
	}

	/** A place and turn in the standing model's space, as they are seen from a trunk turned {@code trunk} and moved {@code by}. */
	static void against(Quaternionf trunk, Vector3f by, Vector3f at, Quaternionf turn) {
		Quaternionf back = trunk.conjugate(Scratch.turn());
		back.transform(at.sub(by));
		turn.premul(back);
	}

	/** {@code part} brought {@code share} of the way to a place and turn, the short way round. */
	private static void set(ModelPart part, Vector3f at, Quaternionf turn, float share) {
		if (share <= 0.0F) {
			return;
		}
		part.x = Mth.lerp(share, part.x, at.x);
		part.y = Mth.lerp(share, part.y, at.y);
		part.z = Mth.lerp(share, part.z, at.z);
		turn(part, turn(part).slerp(turn, share));
	}

	/** Whether a scene, or another pose that wants the whole body, is on it: one that has only its arms ({@link #CASTS}) isn't. */
	@SuppressWarnings("unchecked")
	private static boolean posedOtherwise(LivingEntityRenderState state) {
		if (!posed(state)) {
			return false;
		}
		if (state instanceof AvatarRenderState) {
			return true;
		}
		RenderStateDataKey<Object> casts = (RenderStateDataKey<Object>) CASTS, draws = (RenderStateDataKey<Object>) DRAWS;
		Object cast = casts == null ? null : state.getData(casts), drawn = draws == null ? null : state.getData(draws);
		if (cast == null && drawn == null) {
			return true;
		}
		try {
			if (cast != null) {
				state.setData(casts, null);
			}
			if (drawn != null) {
				state.setData(draws, null);
			}
			return posed(state);
		} finally {
			if (cast != null) {
				state.setData(casts, cast);
			}
			if (drawn != null) {
				state.setData(draws, drawn);
			}
		}
	}

	private static boolean posed(LivingEntityRenderState state) {
		if (POWERS) {
			MethodHandle posed = state instanceof AvatarRenderState ? PLAYER_POSED : MOB_POSED;
			if (posed == null) {
				return false;
			}
			try {
				return state instanceof AvatarRenderState avatar ? (boolean) PLAYER_POSED.invokeExact(avatar) : (boolean) MOB_POSED.invokeExact(state);
			} catch (Throwable e) {
				return false;
			}
		}
		return state instanceof AvatarRenderState avatar ? com.jaymoskitchen.pw.client.PoseTakeover.posedOtherwise(avatar)
			: com.jaymoskitchen.pw.client.PoseTakeover.mobPosedOtherwise(state);
	}

	/** An arm that only holds a weapon up is left to it this far: the rest of it swings with the body. */
	private static final float HOLDS = 0.7F;

	/**
	 * How far an arm is at something (0 to 1), and not free to be thrown out: wholly in a guard, a swing, an aim, a spell or
	 * using an item, {@link #HOLDS} if all it does is hold a weapon ready.
	 */
	private static float busy(LivingEntityRenderState state, boolean right) {
		if (atSomething(state)) {
			return 1.0F;
		}
		boolean main = state instanceof ArmedEntityRenderState armed && right == (armed.mainArm == HumanoidArm.RIGHT);
		if (state instanceof IllagerRenderState illager && illager.armPose == AbstractIllager.IllagerArmPose.ATTACKING) {
			return main && !illager.getMainHandItemState().isEmpty() ? HOLDS : 0.0F;
		}
		com.jaymoskitchen.pw.client.combat.ArmedPose.Held stance = KitchenFreerun.enabled() && com.jaymoskitchen.pw.client.combat.ArmedPose.on(state)
			? state.getData(com.jaymoskitchen.pw.client.combat.ArmedPose.KEY) : null;
		if (stance == null) {
			return 0.0F;
		}
		if (stance.cut() >= 0 || stance.kind() != com.jaymoskitchen.pw.combat.Armed.Kind.ONE_HAND) {
			// (a cut, both fists up, or both hands on one weapon)
			return 1.0F;
		}
		return right == stance.right() || stance.dual() ? HOLDS : 0.0F;
	}

	private static boolean atSomething(LivingEntityRenderState state) {
		if (state instanceof ArmedEntityRenderState armed && (armed.swingAnimation > 0.0F || busy(armed.rightArmPose) || busy(armed.leftArmPose))
			|| state instanceof HumanoidRenderState humanoid && humanoid.isUsingItem) {
			return true;
		}
		if (state instanceof IllagerRenderState illager) {
			switch (illager.armPose) {
				case SPELLCASTING, BOW_AND_ARROW, CROSSBOW_HOLD, CROSSBOW_CHARGE -> {
					return true;
				}
				default -> {
				}
			}
		}
		if (SWING != null && state.getData(SWING) != null || CASTS != null && state.getData(CASTS) != null || DRAWS != null && state.getData(DRAWS) != null) {
			return true;
		}
		return KitchenFreerun.enabled() && (state.getData(com.jaymoskitchen.pw.client.combat.ParryPose.KEY) != null
			|| Boolean.TRUE.equals(state.getData(com.jaymoskitchen.pw.client.combat.FieryCombatClient.SHOWN)));
	}

	private static boolean busy(HumanoidModel.ArmPose pose) {
		return pose != HumanoidModel.ArmPose.EMPTY && pose != HumanoidModel.ArmPose.ITEM;
	}
}
