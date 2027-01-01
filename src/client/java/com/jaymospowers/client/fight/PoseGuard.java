package com.jaymospowers.client.fight;

import com.jaymospowers.client.CarryPose;
import com.jaymospowers.client.CrawlPose;
import com.jaymospowers.client.CrouchPose;
import com.jaymospowers.client.EmfCompat;
import com.jaymospowers.client.FreefallPose;
import com.jaymospowers.client.KneeBend;
import com.jaymospowers.client.LedgePose;
import com.jaymospowers.client.MeditatePose;
import com.jaymospowers.client.MountClimbPose;
import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.PosedCopy;
import com.jaymospowers.client.WornPose;
import com.jaymospowers.client.mixin.ModelPartCubesAccessor;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.client.renderer.entity.state.SkeletonRenderState;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Every pose of a player or an armed mob passes here last, whoever laid it: a change from one pose to another is eased
 * ({@link PoseEase}), the arms are kept out of the chest and the head ({@link ArmClear}),
 * and the legs out of a step beside them ({@link StepClear}).
 *
 * <p>Worked out once a frame when the model is posed for its layers ({@link #layers}), where the hands' things are placed too, so
 * a weapon drawn off the {@link com.jaymospowers.fight.anim.BodyRig} goes along; and the same change laid on again when the body, and whatever is worn on it,
 * is drawn ({@link #draw}). Poses whose hands or feet have to be at one spot ({@link #PINNED}) are left alone, and so is your own
 * body in first person. Only the drawing: what a guard stops and where a blow lands is the server's own rig.
 */
public final class PoseGuard {
	/** A frame's change, part by part, and the model it was worked out on. */
	private static final class Laid {
		final Track track;
		final Model<?> body;
		final float left;
		/** Crossed arms on their way there or back, drawn as two. */
		final boolean unfolding;
		final Vector3f[] moved = new Vector3f[PoseEase.PARTS];
		final Quaternionf[] turned = new Quaternionf[PoseEase.PARTS];
		float @Nullable [][] bends;
		/** Where the hands hold things, the right and the left (the model's space, blocks). */
		final Matrix4f[] hands = new Matrix4f[2];

		Laid(Track track, Model<?> body, float left, boolean unfolding) {
			this.track = track;
			this.body = body;
			this.left = left;
			this.unfolding = unfolding;
		}
	}

	/** One body: its pose, and how each hand held what it holds. */
	private static final class Track {
		final PoseEase.Track ease = new PoseEase.Track();
		final StepClear.Track steps = new StepClear.Track();
		final Grasp[] grasps = {new Grasp(), new Grasp()};
	}

	private static final class Grasp {
		@Nullable Item item;
		ShieldDraw.Hold hold = new ShieldDraw.Hold();
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymospowers:pose_guard");
	private static final int MOST = 1024, RIGHT = HeldArms.RIGHT, LEFT = HeldArms.LEFT;
	private static final Map<Integer, Track> TRACKS = new HashMap<>();

	/** Poses with a hand or foot at one spot (somebody, a ledge, a web, the ground...): no ease into them. They come in by their own. */
	private static final RenderStateDataKey<?>[] PINNED = {LedgePose.KEY, CrawlPose.KEY, MountClimbPose.KEY, MountClimbPose.REACH, MeditatePose.KEY,
		CarryPose.CARRIER_KEY, CarryPose.HELD_KEY, CarryPose.THROWN_KEY, com.jaymospowers.client.freerun.BarHangPose.KEY,
		com.jaymospowers.client.freerun.UpRunPose.KEY, com.jaymospowers.client.wounds.TendPose.KEY, com.jaymospowers.client.wounds.VictimPose.KEY,
		com.jaymospowers.client.finisher.FinisherPose.KEY, com.jaymospowers.client.finisher.ScenePose.KEY, com.jaymospowers.client.armory.RockThrowPose.KEY,
		com.jaymospowers.client.power.web.WebHangPose.KEY, com.jaymospowers.client.power.web.WebClimbPose.KEY,
		com.jaymospowers.client.power.web.WebHeldGrabPose.KEY, com.jaymospowers.client.power.web.WebExecutionPose.KEY,
		com.jaymospowers.client.power.web.WebRagdoll.KEY, com.jaymospowers.client.power.web.WebWallRunPose.KEY,
		com.jaymospowers.client.power.web.WebParkourPose.KEY, com.jaymospowers.client.power.web.WebBodyPose.KEY,
		com.jaymospowers.client.power.web.WebArms.KEY};
	/** The others that take the whole body, each told from the next. */
	private static final RenderStateDataKey<?>[] FREE = {EvadePose.KEY, CrouchPose.KEY, FreefallPose.KEY, com.jaymospowers.client.freerun.RunPose.SLIDE,
		com.jaymospowers.client.freerun.BalancePose.KEY, com.jaymospowers.client.freerun.moves.RunMovesPose.KEY,
		com.jaymospowers.client.water.SwimStrokePose.KEY, com.jaymospowers.client.power.chrono.ChronoFlowPose.KEY,
		com.jaymospowers.client.power.chrono.ChronoReelPose.KEY, com.jaymospowers.client.power.cryo.CryoPose.KEY,
		com.jaymospowers.client.power.smoke.SmokeMovePose.KEY, com.jaymospowers.client.power.smoke.SmokeFlightPose.KEY,
		com.jaymospowers.client.power.xenoform.XenoformFlightPose.KEY, com.jaymospowers.client.power.xenoform.XenoformSlap.KEY,
		com.jaymospowers.client.power.zfighter.ZFighterFlightPose.KEY, com.jaymospowers.client.power.zfighter.ZFighterChargePose.KEY,
		com.jaymospowers.client.power.zfighter.ZFighterGuardPose.KEY, com.jaymospowers.client.power.zfighter.ZFighterFiringPose.KEY,
		com.jaymospowers.client.power.zfighter.ZFighterComboPose.KEY, com.jaymospowers.client.rig.RigPose.KEY, com.jaymospowers.client.wreaths.WreathPose.KEY,
		com.jaymospowers.client.power.arsenal.ArsenalArmPose.KEY, com.jaymospowers.client.power.arsenal.ArsenalArmPose.AIM_KEY,
		com.jaymospowers.client.power.arsenal.ArsenalArmPose.DRAW_KEY, com.jaymospowers.client.armory.NpcHolsterClient.KEY,
		com.jaymospowers.client.power.zfighter.ZFighterHandsPose.KEY};

	// (the render thread's own, used over and over)
	private static final PoseEase.Parts POSED = new PoseEase.Parts(), NOW = new PoseEase.Parts();

	private PoseGuard() {
	}

	private static ModelPart @Nullable [] parts(Object model) {
		if (model instanceof HumanoidModel<?> h) {
			return PosedCopy.of(h) ? null : new ModelPart[] {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg};
		}
		if (model instanceof IllagerModel<?> illager) {
			ModelPart root = illager.root();
			return new ModelPart[] {root.getChild("head"), root.getChild("body"), root.getChild("right_arm"), root.getChild("left_arm"),
				root.getChild("right_leg"), root.getChild("left_leg")};
		}
		return null;
	}

	private static boolean on(HumanoidRenderState state, RenderStateDataKey<?> key) {
		Object value = state.getData(key);
		return value != null && !Boolean.FALSE.equals(value);
	}

	private static boolean pinned(HumanoidRenderState state, SwingPose.@Nullable Posed posed) {
		if (posed != null && posed.pinned || state instanceof AvatarRenderState avatar && GrapplePose.on(avatar) || PoseTakeover.held(state)) {
			return true;
		}
		for (RenderStateDataKey<?> key : PINNED) {
			if (on(state, key)) {
				return true;
			}
		}
		return false;
	}

	/** Which poses have this body now, as one number. */
	private static long owner(HumanoidRenderState state, SwingPose.@Nullable Posed posed, boolean pinned) {
		long owner = pinned ? 1L : 0L;
		for (RenderStateDataKey<?> key : FREE) {
			owner = owner << 1 | (on(state, key) ? 1L : 0L);
		}
		owner = owner * 31L + (state.isPassenger ? 1L : 0L);
		if (posed != null) {
			// (a player's own moves ease into each other, SwingAnim; a mob's, each told by its clip, don't)
			return owner * 1_000_003L + 7L + posed.hold.hashCode() + (posed.rig.second != null ? 1L : 0L) + posed.clip * 31L;
		}
		owner = owner * 31L + state.rightArmPose.ordinal();
		owner = owner * 31L + state.leftArmPose.ordinal();
		owner = owner * 31L + (state.currentSwing != null ? 1L : 0L);
		return owner * 31L + switch (state) {
			case IllagerRenderState illager -> illager.armPose.ordinal();
			case PiglinRenderState piglin -> piglin.armPose.ordinal();
			case ZombieRenderState zombie -> zombie.isAggressive ? 1L : 0L;
			case SkeletonRenderState skeleton -> skeleton.isAggressive ? 1L : 0L;
			default -> 0L;
		};
	}

	/** After every pose, as the model is posed for its layers. */
	public static void layers(Model<?> model, Object renderState, PoseStack poseStack, CameraRenderState camera) {
		if (!(renderState instanceof HumanoidRenderState state)) {
			return;
		}
		state.setData(KEY, null);
		Integer id = state instanceof AvatarRenderState avatar ? Integer.valueOf(avatar.id) : state.getData(PoseTakeover.MOB_ID);
		ModelPart[] parts = id == null || state.deathTime > 0.0F || EmfCompat.foreignRig(model) ? null : parts(model);
		if (parts == null) {
			return;
		}
		SwingPose.Posed posed = state.getData(SwingPose.KEY);
		if (posed != null && posed.ownView || FirstPersonCompat.isCameraBody(state)) {
			TRACKS.remove(id);
			return;
		}
		if (TRACKS.size() > MOST) {
			TRACKS.clear();
		}
		Track track = TRACKS.computeIfAbsent(id, i -> new Track());
		boolean folded = model instanceof IllagerModel<?> && !parts[RIGHT].visible;
		if (folded) {
			fold(model, parts);
		}
		for (int i = 0; i < PoseEase.PARTS; i++) {
			POSED.at[i].set(parts[i].x, parts[i].y, parts[i].z);
			POSED.turn[i].rotationZYX(parts[i].zRot, parts[i].yRot, parts[i].xRot);
		}
		NOW.set(POSED);
		boolean pinned = pinned(state, posed);
		float left = PoseEase.step(track.ease, NOW, owner(state, posed, pinned), pinned, state.ageInTicks);
		boolean held = posed != null && posed.ready && posed.mainWeapon && !posed.pinned;
		boolean clear = !pinned && !folded && !state.isBaby
			&& !(state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state));
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		HeldArms.lay(POSED, NOW, held ? posed : null, posed, left, clear, box(parts[1], ArmClear.CHEST), box(parts[0], ArmClear.HEAD),
			box(parts[RIGHT], ArmClear.arm(-1, slim)), box(parts[LEFT], ArmClear.arm(1, slim)));
		PoseEase.drawn(track.ease, NOW, state.ageInTicks);
		StepClear.Near near = clear && !state.isPassenger ? StepClear.near(track.steps, state, poseStack, camera) : null;
		float passed = state.ageInTicks - track.steps.seen;
		track.steps.seen = state.ageInTicks;
		for (int i = 0; i < 2; i++) {
			float bend = posed == null ? 0.0F : i == 0 ? posed.rig.rightLeg.bend : posed.rig.leftLeg.bend;
			StepClear.leg(track.steps, i, near, NOW.at[RIGHT + 2 + i], NOW.turn[RIGHT + 2 + i], bend, passed);
		}

		Laid laid = new Laid(track, model, left, folded && left > 0.0F);
		for (int i = 0; i < PoseEase.PARTS; i++) {
			if (!NOW.turn[i].equals(POSED.turn[i]) || !NOW.at[i].equals(POSED.at[i])) {
				laid.moved[i] = new Vector3f(NOW.at[i]).sub(POSED.at[i]);
				laid.turned[i] = new Quaternionf(POSED.turn[i]).conjugate().premul(NOW.turn[i]);
			}
		}
		for (int i = 0; i < 2; i++) {
			laid.hands[i] = ShieldDraw.inHand(NOW.at[RIGHT + i].x, NOW.at[RIGHT + i].y, NOW.at[RIGHT + i].z, NOW.turn[RIGHT + i], i * 2 - 1, slim);
		}
		state.setData(KEY, laid);
		lay(laid, model, parts);
	}

	/** After every pose, as a model (the body, or something worn on it) is drawn. */
	public static void draw(Model<?> model, Object renderState) {
		Laid laid = renderState instanceof HumanoidRenderState state ? state.getData(KEY) : null;
		if (laid == null || EmfCompat.foreignRig(model)) {
			return;
		}
		// (what was given the body's own pose, as it stood after all this, has it already)
		if (model != laid.body && WornPose.kept((HumanoidRenderState) renderState)) {
			return;
		}
		ModelPart[] parts = parts(model);
		if (parts == null) {
			return;
		}
		if (laid.unfolding && !parts[RIGHT].visible) {
			fold(model, parts);
		}
		lay(laid, model, parts);
	}

	private static void lay(Laid laid, Model<?> model, ModelPart[] parts) {
		if (laid.unfolding && model instanceof IllagerModel<?> illager) {
			illager.root().getChild("arms").visible = false;
			parts[RIGHT].visible = parts[LEFT].visible = true;
		}
		for (int i = 0; i < PoseEase.PARTS; i++) {
			Quaternionf turned = laid.turned[i];
			if (turned == null) {
				continue;
			}
			ModelPart part = parts[i];
			part.x += laid.moved[i].x;
			part.y += laid.moved[i].y;
			part.z += laid.moved[i].z;
			Vector3f angles = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot).premul(turned).normalize().getEulerAnglesZYX(new Vector3f());
			part.xRot = angles.x;
			part.yRot = angles.y;
			part.zRot = angles.z;
		}
	}

	/** The two arms an illager has besides its crossed ones (which are one piece), put where those are. */
	private static void fold(Model<?> model, ModelPart[] parts) {
		if (!(model instanceof IllagerModel<?> illager)) {
			return;
		}
		ModelPart crossed = illager.root().getChild("arms");
		for (int i = RIGHT; i <= LEFT; i++) {
			parts[i].x = crossed.x + (i == RIGHT ? -5.0F : 5.0F);
			parts[i].y = crossed.y;
			parts[i].z = crossed.z;
			parts[i].xRot = crossed.xRot;
			parts[i].yRot = crossed.yRot;
			parts[i].zRot = crossed.zRot;
		}
	}

	/** A part's own (first) box, or the game's. */
	private static float[] box(ModelPart part, float[] usual) {
		List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) part).jaymospowers$cubes();
		if (cubes.isEmpty()) {
			return usual;
		}
		ModelPart.Cube cube = cubes.getFirst();
		return new float[] {cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ};
	}

	// ---- the weapon in the fist ---------------------------------------------------------------------------------------------

	/**
	 * The same weapon lies one way in a hand that hangs, and another in a fight's pose, where the rig has it by the blade: it turns from
	 * one to the other in the fist. {@code line}: where the rig draws it (the model's space, blocks), or null for the hand's own hold.
	 * What to turn it by where it's drawn, or null for nothing.
	 */
	static @Nullable Matrix4f hold(ArmedEntityRenderState state, ItemStack stack, HumanoidArm arm, @Nullable Matrix4f line) {
		Laid laid = state.getData(KEY);
		if (laid == null || stack.isEmpty()) {
			return null;
		}
		int i = arm == HumanoidArm.RIGHT ? 0 : 1;
		Grasp grasp = laid.track.grasps[i];
		if (grasp.item != stack.getItem()) {
			grasp.item = stack.getItem();
			grasp.hold = new ShieldDraw.Hold();
		}
		Matrix4f hold = line == null ? new Matrix4f() : new Matrix4f(laid.hands[i]).invert().mul(line), was = new Matrix4f(hold);
		return ShieldDraw.turned(grasp.hold, line != null, hold, state.ageInTicks) ? was.invert().mul(hold) : null;
	}

	// ---- elbows and knees --------------------------------------------------------------------------------------------------

	/** After every pose has folded {@code model}'s limbs: what is left of the last pose's folds. */
	public static void bendLimbs(Model<?> model, Object renderState) {
		Laid laid = renderState instanceof HumanoidRenderState state ? state.getData(KEY) : null;
		if (laid == null || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		ModelPart[] limbs = {h.rightArm, h.leftArm, h.rightLeg, h.leftLeg};
		if (laid.bends == null) {
			// (every model with this state is folded alike: the first one tells)
			laid.bends = new float[PoseEase.LIMBS][3];
			for (int i = 0; i < limbs.length; i++) {
				float[] bend = KneeBend.of(limbs[i]);
				if (bend != null) {
					laid.bends[i] = bend;
				}
			}
			PoseEase.bend(laid.track.ease, laid.bends, laid.left);
		}
		for (int i = 0; i < limbs.length; i++) {
			KneeBend.more(limbs[i], laid.bends[i][0], laid.bends[i][1], laid.bends[i][2] != 0.0F);
		}
	}
}
