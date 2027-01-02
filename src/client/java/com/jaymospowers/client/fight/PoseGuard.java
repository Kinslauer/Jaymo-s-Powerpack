package com.jaymospowers.client.fight;

import com.jaymospowers.client.CarryPose;
import com.jaymospowers.client.CrawlPose;
import com.jaymospowers.client.CrouchPose;
import com.jaymospowers.client.EmfCompat;
import com.jaymospowers.client.FreefallPose;
import com.jaymospowers.client.KneeBend;
import com.jaymospowers.client.LedgePose;
import com.jaymospowers.client.LimbBends;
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
 * is drawn ({@link #draw}). Poses whose hands or feet have to be at one spot ({@link #PINNED}) keep them there, only the head eases into those; your own
 * body in first person is left alone. Only the drawing: what a guard stops and where a blow lands is the server's own rig.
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
		/** How far the elbows are folded to hold a long weapon in both hands, the right and the left (radians); and whether that's all, also during a change. */
		final float[] fold = new float[2];
		/** How much further the knees are folded for the feet to stay on the ground, the right and the left (radians). */
		final float[] knee = new float[2];
		boolean laid;
		/** Where the hands hold things, the right and the left (the model's space, blocks). */
		final Matrix4f[] hands = new Matrix4f[2];
		/** From the game's own place for a hand to where a folded arm has it, or null. */
		final @Nullable Matrix4f[] folded = new Matrix4f[2];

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
		final HeldArms.Track arms = new HeldArms.Track();
		final StepClear.Track steps = new StepClear.Track();
		final FootHold.Track feet = new FootHold.Track();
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
	private static final PoseEase.Parts POSED = new PoseEase.Parts(), SOLVED = new PoseEase.Parts(), NOW = new PoseEase.Parts();

	private static final float[] BENT = new float[2], KNEES = new float[2];
	/** The legs as they were before anything set their feet on the ground. */
	private static final Vector3f[] HIPS = {new Vector3f(), new Vector3f()};
	private static final Quaternionf[] LEGS = {new Quaternionf(), new Quaternionf()};
	private static final FootHold FEET = new FootHold();
	/** Slower than this (the walk's own speed) a body stands. */
	private static final float STANDS = 0.05F;
	/** The ground of a body that has none to stand on, far under it (pixels). */
	private static final float NO_GROUND = 1000.0F;
	/** Leaning further than this from upright (the cosine), it isn't standing on its feet. */
	private static final float UPRIGHT = 0.995F;
	private static final float PLATE = 0.7F;
	/** How far out the shoulders in stiff plates are in a crawl (pixels). */
	private static final float OUT = 2.0F;
	/** Further from the eye than this (blocks, for a body as big as a player), weapons aren't kept out of bodies and floors, nor legs out of steps. */
	private static final float FAR = 48.0F;

	private PoseGuard() {
	}

	/** Whether an illager's model has all of a body's parts: armour's, a cape's or a hat's may not. */
	static boolean whole(ModelPart root) {
		for (String part : BODY_PARTS) {
			if (!root.hasChild(part)) {
				return false;
			}
		}
		return true;
	}

	private static ModelPart @Nullable [] parts(Object model) {
		if (model instanceof HumanoidModel<?> h) {
			return PosedCopy.of(h) ? null : new ModelPart[] {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg};
		}
		if (model instanceof IllagerModel<?> illager) {
			ModelPart root = illager.root();
			if (!whole(root)) {
				return null;
			}
			return new ModelPart[] {root.getChild("head"), root.getChild("body"), root.getChild("right_arm"), root.getChild("left_arm"),
				root.getChild("right_leg"), root.getChild("left_leg")};
		}
		return null;
	}

	/** Of those, the ones where the head is held as well, or the whole body is somebody else's. */
	private static final RenderStateDataKey<?>[] HEAD_TOO = {CarryPose.HELD_KEY, CarryPose.THROWN_KEY, com.jaymospowers.client.wounds.VictimPose.KEY,
		com.jaymospowers.client.finisher.FinisherPose.KEY, com.jaymospowers.client.finisher.ScenePose.KEY, com.jaymospowers.client.power.web.WebHeldGrabPose.KEY,
		com.jaymospowers.client.power.web.WebExecutionPose.KEY, com.jaymospowers.client.power.web.WebRagdoll.KEY};
	/** Chest armour that is drawn in one piece down the arm (by the mod it's from): an elbow folded inside would come out of it. */
	private static final String[] BODY_PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
	private static final java.util.Set<String> STIFF = java.util.Set.of("fantasy_armor", "knightarmorweapons", "immersive_armors");

	private static boolean on(HumanoidRenderState state, RenderStateDataKey<?> key) {
		Object value = state.getData(key);
		return value != null && !Boolean.FALSE.equals(value);
	}

	private static boolean pinned(HumanoidRenderState state, SwingPose.@Nullable Posed posed) {
		if (posed != null && posed.pinned || state instanceof AvatarRenderState avatar && GrapplePose.on(avatar) || PoseTakeover.held(state)) {
			return true;
		}
		Object crawl = CrawlPose.onTheWay(state) ? swap(state, CrawlPose.KEY, null) : null;
		try {
			return any(state, PINNED);
		} finally {
			if (crawl != null) {
				swap(state, CrawlPose.KEY, crawl);
			}
		}
	}

	private static boolean any(HumanoidRenderState state, RenderStateDataKey<?>[] keys) {
		for (RenderStateDataKey<?> key : keys) {
			if (on(state, key)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the elbows of this body can fold, with what it wears. */
	private static boolean folds(Model<?> model, HumanoidRenderState state) {
		return model instanceof HumanoidModel<?> && !on(state, com.jaymospowers.client.power.nanite.cloud.CloudRegistry.CUBES) && !stiff(state);
	}

	/** Whether the chest armour is of the kind whose arms can't fold. */
	public static boolean stiff(HumanoidRenderState state) {
		return !state.chestEquipment.isEmpty() && STIFF.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(state.chestEquipment.getItem()).getNamespace());
	}

	/** Whether the leggings are one stiff piece each leg: its knee doesn't fold. */
	public static boolean stiffLegs(HumanoidRenderState state) {
		return !state.legsEquipment.isEmpty() && STIFF.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(state.legsEquipment.getItem()).getNamespace());
	}

	/**
	 * Whether a pose that isn't the fight's has this body's arms. The fight's pose is laid after most others: where the arms ({@code now}) are still
	 * as its rig has them, those of {@link #FREE} under it don't count (a sneak, a fall fading after the landing).
	 */
	private static boolean otherwise(HumanoidRenderState state, SwingPose.@Nullable Posed posed, PoseEase.Parts now) {
		if (posed != null && posed.ready && same(posed.rig.rightArm, now, RIGHT) && same(posed.rig.leftArm, now, LEFT)) {
			Object[] under = new Object[FREE.length];
			for (int i = 0; i < FREE.length; i++) {
				under[i] = swap(state, FREE[i], null);
			}
			try {
				return state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state);
			} finally {
				for (int i = 0; i < FREE.length; i++) {
					swap(state, FREE[i], under[i]);
				}
			}
		}
		if (!(state instanceof AvatarRenderState avatar)) {
			return PoseTakeover.mobPosedOtherwise(state);
		}
		CrouchPose.Crouch crouch = state.getData(CrouchPose.KEY);
		if (crouch == null || crouch.kneel() > 0.0F) {
			return PoseTakeover.posedOtherwise(avatar);
		}
		state.setData(CrouchPose.KEY, null);
		try {
			return PoseTakeover.posedOtherwise(avatar);
		} finally {
			state.setData(CrouchPose.KEY, crouch);
		}
	}

	private static boolean same(com.jaymospowers.fight.anim.BodyRig.Part arm, PoseEase.Parts now, int part) {
		return now.at[part].equals(arm.x, arm.y, arm.z) && now.turn[part].equals(new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot), 1.0E-5F);
	}

	@SuppressWarnings("unchecked")
	private static @Nullable Object swap(HumanoidRenderState state, RenderStateDataKey<?> key, @Nullable Object to) {
		Object was = state.getData(key);
		if (was != to) {
			state.setData((RenderStateDataKey<Object>) key, to);
		}
		return was;
	}

	/** Which poses have this body now, as one number. */
	private static long owner(HumanoidRenderState state, SwingPose.@Nullable Posed posed, boolean pinned) {
		long owner = pinned ? 1L : 0L;
		for (RenderStateDataKey<?> key : FREE) {
			owner = owner << 1 | (on(state, key) ? 1L : 0L);
		}
		owner = owner * 31L + (state.isPassenger ? 1L : 0L);
		if (posed != null) {
			// (the rig leans a sneaking body less, from one frame to the next)
			owner = owner * 31L + (state.isCrouching ? 1L : 0L);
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
		boolean held = posed != null && posed.ready && posed.mainWeapon && !posed.pinned;
		boolean clear = !pinned && !folded && !state.isBaby
			&& !otherwise(state, posed, NOW);
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		float[] chest = box(parts[1], ArmClear.CHEST), head = box(parts[0], ArmClear.HEAD), right = box(parts[RIGHT], ArmClear.arm(-1, slim)),
			leftArm = box(parts[LEFT], ArmClear.arm(1, slim));
		track.arms.fold[0] = track.arms.fold[1] = 0.0F;
		// (too far off for a blade in a sleeve to be seen: that work is left)
		org.joml.Matrix4f at = poseStack.last().pose();
		float far = FAR * (float) Math.cbrt(Math.abs(at.determinant3x3()));
		boolean near = at.m30() * at.m30() + at.m31() * at.m31() + at.m32() * at.m32() < far * far;
		boolean armed = near && clear && held && posed.hold != com.jaymospowers.fight.anim.BodyRig.Grip.FISTS;
		HeldArms.about(armed ? SwingPose.reach(state, posed, false) : null, armed && posed.rig.second != null ? SwingPose.reach(state, posed, true) : null,
			armed && !state.isPassenger ? StepClear.floor(track.steps, state, poseStack, camera, false) : null, armed && posed.blow);
		boolean folds = clear && folds(model, state);
		long owner = owner(state, posed, pinned);
		if (clear) {
			HeldArms.HANDS.plated = stiff(state);
			HeldArms.solve(track.arms, NOW, held ? posed : null, posed, folds, PoseEase.goesOn(track.ease, owner, state.ageInTicks), state.ageInTicks, chest, head, right, leftArm);
		}
		SOLVED.set(NOW);
		float left = PoseEase.step(track.ease, NOW, owner, pinned, pinned && !PoseTakeover.held(state) && !any(state, HEAD_TOO), state.ageInTicks);
		boolean carried = left > 0.0F && HeldArms.carry(track.arms, NOW, held ? posed : null, posed, left, track.ease.changed, state.ageInTicks, chest, head, right, leftArm);
		boolean fists = posed != null && posed.hold == com.jaymospowers.fight.anim.BodyRig.Grip.FISTS;
		for (int i = 0; i < 2; i++) {
			// (a boxer's own folds are laid by its pose; KneeBend counts an elbow the other way)
			float own = track.arms.fold[i] + (fists ? i == 0 ? posed.rig.rightArm.bend : posed.rig.leftArm.bend : 0.0F);
			BENT[i] = -PoseEase.bent(track.ease, i, -own, carried ? 0.0F : left);
		}
		if (left > 0.0F && !carried) {
			HeldArms.follow(track.arms, SOLVED, NOW, held ? posed : null, posed, left, BENT, clear, chest, head, right, leftArm);
		}
		HeldArms.drawn(track.arms, NOW, held ? posed : null, state.ageInTicks, BENT, right, leftArm);
		if (armed) {
			HeldArms.turn(track.arms, NOW, posed, state.ageInTicks, chest, head);
		}
		PoseEase.drawn(track.ease, NOW, state.ageInTicks);
		StepClear.Near steps = near && clear && !state.isPassenger ? StepClear.near(track.steps, state, poseStack, camera) : null;
		float passed = state.ageInTicks - track.steps.seen;
		track.steps.seen = state.ageInTicks;
		for (int i = 0; i < 2; i++) {
			HIPS[i].set(NOW.at[RIGHT + 2 + i]);
			LEGS[i].set(NOW.turn[RIGHT + 2 + i]);
			float bend = posed == null ? 0.0F : i == 0 ? posed.rig.rightLeg.bend : posed.rig.leftLeg.bend;
			StepClear.leg(track.steps, i, steps, NOW.at[RIGHT + 2 + i], NOW.turn[RIGHT + 2 + i], bend, passed);
		}
		feet(track, model, state, poseStack, camera, near && clear && !state.isPassenger && steps == null && !PoseTakeover.offBalance(state), left);
		for (int i = 0; i < 2; i++) {
			HeldArms.stood(track.arms, i, HIPS[i], LEGS[i], NOW.at[RIGHT + 2 + i], NOW.turn[RIGHT + 2 + i], KNEES[i]);
		}
		if (StepClear.lifts(track.steps, near && CrawlPose.straightArm(state, true), near && CrawlPose.straightArm(state, false), passed)) {
			org.joml.Vector4f floor = StepClear.floor(track.steps, state, poseStack, camera, true);
			for (int i = 0; i < 2 && floor != null; i++) {
				if (stiff(state)) {
					// (the plates on the shoulders go into the chest's with the arms up by the head)
					NOW.at[RIGHT + i].add(NOW.turn[1].transform(new Vector3f((i * 2 - 1) * OUT * StepClear.up(track.steps, i), 0.0F, 0.0F)));
				}
				StepClear.lift(track.steps, i, NOW.at[RIGHT + i], NOW.turn[RIGHT + i], plated(i == 0 ? right : leftArm, state), floor);
			}
		}

		Laid laid = new Laid(track, model, left, folded && left > 0.0F);
		laid.laid = carried;
		for (int i = 0; i < PoseEase.PARTS; i++) {
			if (!NOW.turn[i].equals(POSED.turn[i]) || !NOW.at[i].equals(POSED.at[i])) {
				laid.moved[i] = new Vector3f(NOW.at[i]).sub(POSED.at[i]);
				laid.turned[i] = new Quaternionf(POSED.turn[i]).conjugate().premul(NOW.turn[i]);
			}
		}
		for (int i = 0; i < 2; i++) {
			laid.fold[i] = track.arms.fold[i];
			laid.knee[i] = KNEES[i];
			laid.hands[i] = ShieldDraw.inHand(NOW.at[RIGHT + i].x, NOW.at[RIGHT + i].y, NOW.at[RIGHT + i].z, NOW.turn[RIGHT + i], i * 2 - 1, slim);
			if (!fists && BENT[i] != 0.0F) {
				// (a hand on a folded arm: the game's own is at the end of a straight one)
				HeldArms.Hand hand = new HeldArms.Hand(NOW, RIGHT + i, i == 0 ? right : leftArm, BENT[i]), straight = new HeldArms.Hand(NOW, RIGHT + i, i == 0 ? right : leftArm, 0.0F);
				laid.folded[i] = new Matrix4f(laid.hands[i]).invert();
				laid.hands[i].translateLocal(-straight.at.x / 16.0F, -straight.at.y / 16.0F, -straight.at.z / 16.0F).rotateLocal(straight.round(hand))
					.translateLocal(hand.at.x / 16.0F, hand.at.y / 16.0F, hand.at.z / 16.0F);
				laid.folded[i].mul(laid.hands[i]);
			}
		}
		state.setData(KEY, laid);
		lay(laid, model, parts);
	}

	/** The feet of a body that stands stay where they are on the ground ({@link FootHold}); {@code may}: it can be standing, {@code left}: what is to go of the pose before. */
	private static void feet(Track track, Model<?> model, HumanoidRenderState state, PoseStack poseStack, CameraRenderState camera, boolean may, float left) {
		KNEES[0] = KNEES[1] = 0.0F;
		boolean stands = may && state.walkAnimationSpeed < STANDS;
		if (!stands && !track.feet.holds() || !(model instanceof HumanoidModel<?> h)) {
			track.feet.leave();
			return;
		}
		org.joml.Vector4f ground = stands ? StepClear.floor(track.steps, state, poseStack, camera, false) : null;
		float floor = ground == null || ground.y < UPRIGHT ? NO_GROUND : ground.w / ground.y;
		float[] bends = LimbBends.legs(h, state);
		// (leggings in one stiff piece don't fold)
		boolean folds = !stiffLegs(state);
		if (camera.pos == null || bends[2] != 0.0F || bends[5] != 0.0F) {
			track.feet.leave();
			return;
		}
		float since = FootHold.start(track.feet, state.ageInTicks);
		for (int i = 0; i < 2; i++) {
			float bend = PoseEase.bent(track.ease, 2 + i, bends[3 * i], left);
			if (FEET.leg(track.feet, i, NOW.at[RIGHT + 2 + i], NOW.turn[RIGHT + 2 + i], bend, floor, poseStack.last().pose(), camera.pos.x, camera.pos.z, stands, folds, since)) {
				KNEES[i] = FEET.fold[i] - bend;
			}
		}
	}

	/** Whether {@code model} took the body's pose as it stood after all this (so nothing of it is laid on again). */
	public static boolean copied(Model<?> model, Object renderState) {
		if (!(renderState instanceof HumanoidRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return false;
		}
		Laid laid = state.getData(KEY);
		return PosedCopy.of(h) || laid != null && model != laid.body && WornPose.kept(state);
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
			if (illager.root().hasChild("arms")) {
				illager.root().getChild("arms").visible = false;
			}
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
		if (!(model instanceof IllagerModel<?> illager) || !illager.root().hasChild("arms")) {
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

	/** An arm's box as it is in what {@code state} wears: stiff plates stand off it by this much (pixels). */
	private static float[] plated(float[] arm, HumanoidRenderState state) {
		return stiff(state) ? new float[] {arm[0] - PLATE, arm[1], arm[2] - PLATE, arm[3] + PLATE, arm[4] + PLATE, arm[5] + PLATE} : arm;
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
		boolean turned = ShieldDraw.turned(grasp.hold, line != null, hold, state.ageInTicks);
		if (line == null && laid.folded[i] != null) {
			return hold.mulLocal(laid.folded[i]);
		}
		return turned ? was.invert().mul(hold) : null;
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
			float[] under = new float[2];
			for (int i = 0; i < limbs.length; i++) {
				float[] bend = KneeBend.of(limbs[i]);
				if (bend != null) {
					laid.bends[i] = bend;
				}
			}
			for (int i = 0; i < 2; i++) {
				if (laid.fold[i] != 0.0F) {
					// (fitted to the weapon: what a pose under the fight's has folded, a jump's, goes)
					under[i] = laid.bends[i][2] == 0.0F ? laid.bends[i][0] : 0.0F;
					laid.bends[i][0] = 0.0F;
					laid.bends[i][0] -= laid.fold[i];
					laid.bends[i][1] = com.jaymospowers.fight.anim.BodyRig.ELBOW;
					laid.bends[i][2] = 0.0F;
				}
			}
			PoseEase.bend(laid.track.ease, laid.bends, laid.left, laid.laid);
			laid.bends[0][0] -= laid.fold[0] + under[0];
			laid.bends[1][0] -= laid.fold[1] + under[1];
			for (int i = 0; i < 2; i++) {
				if (laid.knee[i] != 0.0F) {
					laid.bends[2 + i][0] += laid.knee[i];
					laid.bends[2 + i][1] = com.jaymospowers.fight.anim.BodyRig.KNEE;
					laid.bends[2 + i][2] = 0.0F;
				}
			}
		}
		for (int i = 0; i < limbs.length; i++) {
			KneeBend.more(limbs[i], laid.bends[i][0], laid.bends[i][1], laid.bends[i][2] != 0.0F);
		}
	}
}
