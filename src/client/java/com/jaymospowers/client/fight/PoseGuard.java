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
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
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
		/** Which parts are changed, a bit for each; and of each how it's moved and how it's turned (x, y, z and x, y, z, w). Null if none is. */
		int changed;
		float @Nullable [] change;
		/** What each limb is folded more: the angle, the joint and 1 if sideways. Null if nothing is; {@code told}: of which that's known, a bit for each. */
		float @Nullable [] bends;
		int told;
		/** How far the elbows are folded to hold a long weapon in both hands, the right and the left (radians); and whether that's all, also during a change. */
		float foldRight, foldLeft;
		/** How much further the knees are folded for the feet to stay on the ground, the right and the left (radians). */
		float kneeRight, kneeLeft;
		boolean laid;
		/** Each arm that holds something, as it's drawn: where it is, how it's turned, how far its elbow is folded and where its middle is (pixels). Null if none does. */
		float @Nullable [] arms;
		boolean slim;
		/** Whether what its hands hold is where {@link Track#raised} has it. */
		boolean raised;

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
		/** When a fighter's pose was last on (its age in ticks). */
		float fought = Float.NEGATIVE_INFINITY;
		final FootHold.Track feet = new FootHold.Track();
		final HeadClear.Track chin = new HeadClear.Track();
		final Grasp[] grasps = {new Grasp(), new Grasp()};
		/** Of each part that was changed last: how it was turned before (x, y and z), and what came of it. */
		final float[] turns = new float[6 * PoseEase.PARTS];
		/** Whose change that was, and of which parts, a bit for each. */
		@Nullable Laid turned;
		int known;
		/** What each hand holds in a finisher, from where a straight arm would hold it ({@link SharedHilt#arm}). */
		final float[] raised = new float[2 * RAISED];
	}

	private static final class Grasp {
		@Nullable Item item;
		ShieldDraw.Hold hold = new ShieldDraw.Hold();
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymospowers:pose_guard");
	private static final int MOST = 1024, RIGHT = HeldArms.RIGHT, LEFT = HeldArms.LEFT;
	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();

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

	private static final float[] BENT = new float[2], KNEES = new float[2], FOLDS = new float[6], PLATED = new float[6];
	/** The chest's, the head's, the right arm's and the left arm's own boxes. */
	private static final float[][] BOXES = new float[4][6], BENDS = new float[PoseEase.LIMBS][3];
	private static final ModelPart[] PARTS = new ModelPart[PoseEase.PARTS], LIMBS = new ModelPart[PoseEase.LIMBS];
	private static final @Nullable Object[] UNDER = new Object[64];
	private static final Quaternionf TURN = new Quaternionf();
	private static final Vector3f POINT = new Vector3f();
	private static final HeldArms.Hand HAND = new HeldArms.Hand(), STRAIGHT = new HeldArms.Hand();
	private static final Matrix4f HELD = new Matrix4f(), WAS = new Matrix4f(), FOLDED = new Matrix4f(), HOLD = new Matrix4f();
	/** The legs as they were before anything set their feet on the ground. */
	private static final Vector3f[] HIPS = {new Vector3f(), new Vector3f()};
	private static final Quaternionf[] LEGS = {new Quaternionf(), new Quaternionf()};
	private static final FootHold FEET = new FootHold();
	private static final HeadClear CHIN = new HeadClear();
	/** The ground of a body that has none to stand on, far under it (pixels). */
	private static final float NO_GROUND = 1000.0F;
	/** Leaning further than this from upright (the cosine), it isn't standing on its feet. */
	private static final float UPRIGHT = 0.995F;
	private static final float PLATE = 0.7F;
	/** How far a plate and a coat over it stand off the chest, in front and behind, with the sleeve's own plate (pixels). */
	private static final float COAT = 1.1F;
	private static final long MOVES = -1L;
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
			return PosedCopy.of(h) ? null : parts(h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg);
		}
		if (model instanceof IllagerModel<?> illager) {
			ModelPart root = illager.root();
			if (!whole(root)) {
				return null;
			}
			return parts(root.getChild("head"), root.getChild("body"), root.getChild("right_arm"), root.getChild("left_arm"),
				root.getChild("right_leg"), root.getChild("left_leg"));
		}
		return null;
	}

	private static ModelPart[] parts(ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg) {
		PARTS[0] = head;
		PARTS[1] = body;
		PARTS[RIGHT] = rightArm;
		PARTS[LEFT] = leftArm;
		PARTS[4] = rightLeg;
		PARTS[5] = leftLeg;
		return PARTS;
	}

	/** Of those, the ones where the head is held as well, or the whole body is somebody else's. */
	private static final RenderStateDataKey<?>[] HEAD_TOO = {CarryPose.HELD_KEY, CarryPose.THROWN_KEY, com.jaymospowers.client.wounds.VictimPose.KEY,
		com.jaymospowers.client.finisher.FinisherPose.KEY, com.jaymospowers.client.finisher.ScenePose.KEY, com.jaymospowers.client.power.web.WebHeldGrabPose.KEY,
		com.jaymospowers.client.power.web.WebExecutionPose.KEY, com.jaymospowers.client.power.web.WebRagdoll.KEY};
	/** And the ones where only the feet are at one spot as it begins: the arms come over from the stance before. */
	private static final RenderStateDataKey<?>[] ARMS_FREE = {com.jaymospowers.client.finisher.FinisherPose.KEY, com.jaymospowers.client.power.web.WebExecutionPose.KEY};
	/** What a person's or an illager's model has to have to be posed here. */
	private static final String[] BODY_PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};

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
		return com.jaymospowers.client.WornFolds.stiffArms(state);
	}

	/** Whether leggings or boots are one stiff piece each leg: its knee doesn't fold. */
	public static boolean stiffLegs(HumanoidRenderState state) {
		return com.jaymospowers.client.WornFolds.stiffLegs(state);
	}

	/** The symbiote's suit, and its growing: another skin on the same body, whose fight is posed like anyone's. */
	private static final RenderStateDataKey<?>[] SUIT = {com.jaymospowers.client.power.web.WebSymbioteClient.SUIT, com.jaymospowers.client.power.web.WebSuitGrowth.KEY};

	/** Whether that's what it wears, and not the big body (whose arms are its own) or a suit that's drawn instead of the body. */
	private static boolean suited(HumanoidRenderState state) {
		return state instanceof AvatarRenderState avatar && (on(state, SUIT[0]) || on(state, SUIT[1])) && !com.jaymospowers.client.power.web.WebSuitGrowth.bigBody(avatar)
			&& !com.jaymospowers.client.power.web.WebSuitGrowth.big(avatar) && !com.jaymospowers.client.power.web.model.SymbioteSuitRenderer.hidesPlayerBody(avatar);
	}

	/**
	 * Whether a pose that isn't the fight's has this body's arms. The fight's pose is laid after most others: where the arms ({@code now}) are still
	 * as its rig has them, those of {@link #FREE} under it don't count (a sneak, a fall fading after the landing). {@code free}: there are any.
	 */
	private static boolean otherwise(HumanoidRenderState state, SwingPose.@Nullable Posed posed, PoseEase.Parts now, boolean free) {
		boolean suited = suited(state);
		if ((free || suited) && posed != null && posed.ready && same(posed.rig.rightArm, now, RIGHT) && same(posed.rig.leftArm, now, LEFT)) {
			for (int i = 0; i < FREE.length; i++) {
				UNDER[i] = swap(state, FREE[i], null);
			}
			for (int i = 0; suited && i < SUIT.length; i++) {
				UNDER[FREE.length + i] = swap(state, SUIT[i], null);
			}
			try {
				return state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state);
			} finally {
				for (int i = 0; i < FREE.length; i++) {
					swap(state, FREE[i], UNDER[i]);
					UNDER[i] = null;
				}
				for (int i = 0; suited && i < SUIT.length; i++) {
					swap(state, SUIT[i], UNDER[FREE.length + i]);
					UNDER[FREE.length + i] = null;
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
		return now.at[part].equals(arm.x, arm.y, arm.z) && now.turn[part].equals(TURN.rotationZYX(arm.zRot, arm.yRot, arm.xRot), 1.0E-5F);
	}

	@SuppressWarnings("unchecked")
	private static @Nullable Object swap(HumanoidRenderState state, RenderStateDataKey<?> key, @Nullable Object to) {
		Object was = state.getData(key);
		if (was != to) {
			state.setData((RenderStateDataKey<Object>) key, to);
		}
		return was;
	}

	/** Which of {@link #FREE} this body has on, a bit for each: for the body that's being seen to. */
	private static long freeOn;

	/** Finds {@link #freeOn}; whether there's anything of them on the state at all. */
	private static boolean free(HumanoidRenderState state) {
		boolean any = false;
		long on = 0L;
		for (RenderStateDataKey<?> key : FREE) {
			Object value = state.getData(key);
			any |= value != null;
			on = on << 1 | (value != null && !Boolean.FALSE.equals(value) ? 1L : 0L);
		}
		freeOn = on;
		return any;
	}

	/** Which poses have this body now, as one number. */
	private static long owner(HumanoidRenderState state, SwingPose.@Nullable Posed posed, boolean pinned) {
		long owner = (pinned ? 1L : 0L) << FREE.length | freeOn;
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
		AvatarRenderState person = state instanceof AvatarRenderState avatar ? avatar : null;
		Integer mob = person == null ? state.getData(PoseTakeover.MOB_ID) : null;
		ModelPart[] parts = person == null && mob == null || state.deathTime > 0.0F || EmfCompat.foreignRig(model) ? null : parts(model);
		if (parts == null) {
			return;
		}
		int id = person == null ? mob : person.id;
		SwingPose.Posed posed = state.getData(SwingPose.KEY);
		if (posed != null && posed.ownView || FirstPersonCompat.isCameraBody(state)) {
			TRACKS.remove(id);
			return;
		}
		if (TRACKS.size() > MOST) {
			TRACKS.clear();
		}
		Track track = TRACKS.get(id);
		if (track == null) {
			TRACKS.put(id, track = new Track());
		}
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
		// (too far off for a blade in a sleeve or a sole off the ground to be seen: that work is left)
		org.joml.Matrix4f at = poseStack.last().pose();
		float far = FAR * (float) Math.cbrt(Math.abs(at.determinant3x3()));
		boolean near = at.m30() * at.m30() + at.m31() * at.m31() + at.m32() * at.m32() < far * far;
		boolean free = free(state);
		boolean clear = near && !pinned && !folded && !state.isBaby
			&& !otherwise(state, posed, NOW, free);
		boolean slim = person != null && person.skin != null && person.skin.model() == PlayerModelType.SLIM;
		float[] chest = box(parts[1], ArmClear.CHEST, BOXES[0]), head = box(parts[0], ArmClear.HEAD, BOXES[1]), right = box(parts[RIGHT], ArmClear.arm(-1, slim), BOXES[2]),
			leftArm = box(parts[LEFT], ArmClear.arm(1, slim), BOXES[3]);
		if (chest == BOXES[0] && thick(state.chestEquipment, state)) {
			// (an arm beside it stays there: no wider)
			chest[2] -= COAT;
			chest[5] += COAT;
		}
		track.arms.fold[0] = track.arms.fold[1] = 0.0F;
		track.arms.laid = false;
		boolean armed = clear && held && posed.hold != com.jaymospowers.fight.anim.BodyRig.Grip.FISTS;
		HeldArms.about(armed ? SwingPose.reach(state, posed, false) : null, armed && posed.rig.second != null ? SwingPose.reach(state, posed, true) : null,
			armed && !state.isPassenger ? StepClear.floor(track.steps, state, poseStack, camera, false) : null, armed && posed.blow);
		boolean folds = clear && folds(model, state);
		boolean moves = pinned && any(state, ARMS_FREE);
		// (out of a stance the arms have some way to go to where another pose has them: they ease there, wherever that is)
		float since = state.ageInTicks - track.fought;
		boolean off = pinned && posed == null && since >= 0.0F && since <= PoseEase.TICKS;
		if (posed != null) {
			track.fought = state.ageInTicks;
		}
		// (nothing else it does in such a move begins it anew)
		long owner = moves ? MOVES : owner(state, posed, pinned);
		boolean raised = false;
		if (clear) {
			HeldArms.HANDS.plated = com.jaymospowers.client.WornFolds.guarded(state);
			HeldArms.solve(track.arms, NOW, held ? posed : null, posed, folds, PoseEase.goesOn(track.ease, owner, state.ageInTicks), state.ageInTicks, chest, head, right, leftArm);
		} else if (near && !folded && !state.isBaby && state.getData(com.jaymospowers.client.finisher.FinisherPose.KEY) instanceof com.jaymospowers.client.finisher.FinisherPose.Pose pose) {
			SharedHilt hilt = pose.hilt();
			if (hilt != null && hilt.ready() && folds(model, state)) {
				hilt.head(pose.t(), pose.rightHanded(), NOW.at[0], NOW.turn[0]);
				for (int i = 0; i < 2; i++) {
					float[] box = i == 0 ? right : leftArm;
					track.arms.fold[i] = hilt.arm(pose.t(), pose.rightHanded(), i * 2 - 1, NOW.at[RIGHT + i], NOW.turn[RIGHT + i], (box[0] + box[3]) * 0.5F, track.raised, RAISED * i);
				}
				raised = true;
			} else {
				HeldArms.apart(NOW, chest, head, right, leftArm);
			}
		}
		SOLVED.set(NOW);
		float left = PoseEase.step(track.ease, NOW, owner, pinned, pinned && !PoseTakeover.held(state) && !any(state, HEAD_TOO), moves || off, state.ageInTicks);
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
		if (clear && posed != null) {
			CHIN.arm(0, right, NOW.at[RIGHT], NOW.turn[RIGHT], BENT[0]);
			CHIN.arm(1, leftArm, NOW.at[LEFT], NOW.turn[LEFT], BENT[1]);
			CHIN.raise(track.chin, head, NOW.at[0], NOW.turn[0], NOW.turn[1], state.ageInTicks);
		}
		StepClear.Near steps = clear && !state.isPassenger ? StepClear.near(track.steps, state, poseStack, camera) : null;
		float passed = state.ageInTicks - track.steps.seen;
		track.steps.seen = state.ageInTicks;
		for (int i = 0; i < 2; i++) {
			HIPS[i].set(NOW.at[RIGHT + 2 + i]);
			LEGS[i].set(NOW.turn[RIGHT + 2 + i]);
			float bend = posed == null ? 0.0F : i == 0 ? posed.rig.rightLeg.bend : posed.rig.leftLeg.bend;
			StepClear.leg(track.steps, i, steps, NOW.at[RIGHT + 2 + i], NOW.turn[RIGHT + 2 + i], bend, passed);
		}
		// (going down to crawl and getting up, its feet take the steps of that)
		feet(track, model, state, poseStack, camera, clear && !CrawlPose.stepping(state) && !state.isPassenger && steps == null && !PoseTakeover.offBalance(state), left);
		for (int i = 0; i < 2; i++) {
			HeldArms.stood(track.arms, i, HIPS[i], LEGS[i], NOW.at[RIGHT + 2 + i], NOW.turn[RIGHT + 2 + i], KNEES[i]);
		}
		if (StepClear.lifts(track.steps, near && CrawlPose.straightArm(state, true), near && CrawlPose.straightArm(state, false), passed)) {
			org.joml.Vector4f floor = StepClear.floor(track.steps, state, poseStack, camera, true);
			for (int i = 0; i < 2 && floor != null; i++) {
				if (stiff(state)) {
					// (the plates on the shoulders go into the chest's with the arms up by the head)
					NOW.at[RIGHT + i].add(NOW.turn[1].transform(POINT.set((i * 2 - 1) * OUT * StepClear.up(track.steps, i), 0.0F, 0.0F)));
				}
				StepClear.lift(track.steps, i, NOW.at[RIGHT + i], NOW.turn[RIGHT + i], plated(i == 0 ? right : leftArm, state), floor);
			}
		}

		Laid laid = new Laid(track, model, left, folded && left > 0.0F);
		laid.laid = carried;
		laid.raised = raised;
		for (int i = 0; i < PoseEase.PARTS; i++) {
			if (!NOW.turn[i].equals(POSED.turn[i]) || !NOW.at[i].equals(POSED.at[i])) {
				if (laid.change == null) {
					laid.change = new float[7 * PoseEase.PARTS];
				}
				laid.changed |= 1 << i;
				put(laid.change, 7 * i, NOW.at[i].sub(POSED.at[i], POINT), TURN.set(POSED.turn[i]).conjugate().premul(NOW.turn[i]));
			}
		}
		laid.foldRight = track.arms.fold[0];
		laid.foldLeft = track.arms.fold[1];
		laid.kneeRight = KNEES[0];
		laid.kneeLeft = KNEES[1];
		laid.slim = slim;
		if (held || !state.rightHandItemStack.isEmpty() || !state.leftHandItemStack.isEmpty()) {
			laid.arms = new float[2 * ARM];
			for (int i = 0; i < 2; i++) {
				float[] box = i == 0 ? right : leftArm;
				put(laid.arms, ARM * i, NOW.at[RIGHT + i], NOW.turn[RIGHT + i]);
				laid.arms[ARM * i + 7] = fists ? 0.0F : BENT[i];
				laid.arms[ARM * i + 8] = (box[0] + box[3]) * 0.5F;
			}
		}
		state.setData(KEY, laid);
		lay(laid, model, parts);
	}

	/** So many numbers an arm is kept in ({@link Laid#arms}). */
	private static final int ARM = 9;
	/** And so many say where a thing is held ({@link Track#raised}). */
	private static final int RAISED = 7;

	private static void put(float[] into, int of, Vector3f at, Quaternionf turn) {
		into[of] = at.x;
		into[of + 1] = at.y;
		into[of + 2] = at.z;
		into[of + 3] = turn.x;
		into[of + 4] = turn.y;
		into[of + 5] = turn.z;
		into[of + 6] = turn.w;
	}

	/**
	 * Where hand {@code i} holds things (the model's space, blocks), into {@link #HELD}; whether its arm is folded: then how it comes there from
	 * the game's own place for it, the end of a straight arm, is in {@link #FOLDED}.
	 */
	private static boolean inHand(Laid laid, int i) {
		float[] arms = laid.arms;
		int of = ARM * i;
		Vector3f at = POINT.set(arms[of], arms[of + 1], arms[of + 2]);
		TURN.set(arms[of + 3], arms[of + 4], arms[of + 5], arms[of + 6]);
		ShieldDraw.inHand(at.x, at.y, at.z, TURN, i * 2 - 1, laid.slim, HELD);
		float bent = arms[of + 7];
		if (bent == 0.0F) {
			return false;
		}
		HeldArms.Hand hand = HAND.set(at, TURN, arms[of + 8], bent), straight = STRAIGHT.set(at, TURN, arms[of + 8], 0.0F);
		FOLDED.set(HELD).invert();
		HELD.translateLocal(-straight.at.x / 16.0F, -straight.at.y / 16.0F, -straight.at.z / 16.0F).rotateLocal(straight.round(hand))
			.translateLocal(hand.at.x / 16.0F, hand.at.y / 16.0F, hand.at.z / 16.0F);
		FOLDED.mul(HELD);
		return true;
	}

	/** The feet of a body that stands stay where they are on the ground ({@link FootHold}); {@code may}: it can be standing, {@code left}: what is to go of the pose before. */
	private static void feet(Track track, Model<?> model, HumanoidRenderState state, PoseStack poseStack, CameraRenderState camera, boolean may, float left) {
		KNEES[0] = KNEES[1] = 0.0F;
		if (PoseTakeover.fallen(state)) {
			track.feet.leave();
			return;
		}
		// (one that comes down on its feet has the knees folding for that already)
		track.feet.steps = !may && any(state, ARMS_FREE)
			&& !(state.getData(com.jaymospowers.client.finisher.FinisherPose.KEY) instanceof com.jaymospowers.client.finisher.FinisherPose.Pose move && move.lands());
		boolean stands = FootHold.stands(track.feet, may, state.walkAnimationSpeed, state.x, state.z, state.ageInTicks);
		if (!stands && !track.feet.holds() || !(model instanceof HumanoidModel<?> h)) {
			track.feet.leave();
			return;
		}
		org.joml.Vector4f ground = stands || track.feet.setsOff() ? StepClear.floor(track.steps, state, poseStack, camera, false) : null;
		float floor = ground == null || ground.y < UPRIGHT ? NO_GROUND : ground.w / ground.y;
		float[] bends = LimbBends.legs(h, state, FOLDS);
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

	/** Whether the feet of the body with that id were kept where they stand when it was last drawn. */
	public static boolean keepsFeet(int id) {
		Track track = TRACKS.get(id);
		return track != null && track.feet.on();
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
			if ((laid.changed & 1 << i) == 0) {
				continue;
			}
			float[] change = laid.change;
			int of = 7 * i;
			ModelPart part = parts[i];
			part.x += change[of];
			part.y += change[of + 1];
			part.z += change[of + 2];
			// (the body and all it wears are posed alike, one after the other)
			Track track = laid.track;
			if (track.turned != laid) {
				track.turned = laid;
				track.known = 0;
			}
			float[] turns = track.turns;
			int at = 6 * i;
			if ((track.known & 1 << i) != 0 && turns[at] == part.xRot && turns[at + 1] == part.yRot && turns[at + 2] == part.zRot) {
				part.xRot = turns[at + 3];
				part.yRot = turns[at + 4];
				part.zRot = turns[at + 5];
				continue;
			}
			track.known |= 1 << i;
			turns[at] = part.xRot;
			turns[at + 1] = part.yRot;
			turns[at + 2] = part.zRot;
			Vector3f angles = TURN.rotationZYX(part.zRot, part.yRot, part.xRot).premul(change[of + 3], change[of + 4], change[of + 5], change[of + 6]).normalize()
				.getEulerAnglesZYX(POINT);
			part.xRot = angles.x;
			part.yRot = angles.y;
			part.zRot = angles.z;
			turns[at + 3] = angles.x;
			turns[at + 4] = angles.y;
			turns[at + 5] = angles.z;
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

	/** Whether there's a stiff plate on the chest, or a coat of arms hung over one: the sleeves stop at that, and not at the shirt. */
	private static boolean thick(ItemStack chest, HumanoidRenderState state) {
		return !chest.isEmpty() && (stiff(state) || chest.has(net.minecraft.core.component.DataComponents.BASE_COLOR) || chest.has(net.minecraft.core.component.DataComponents.BANNER_PATTERNS));
	}

	/** An arm's box as it is in what {@code state} wears: stiff plates stand off it by this much (pixels). */
	private static float[] plated(float[] arm, HumanoidRenderState state) {
		if (!stiff(state)) {
			return arm;
		}
		for (int i = 0; i < 6; i++) {
			PLATED[i] = i == 1 ? arm[i] : i < 3 ? arm[i] - PLATE : arm[i] + PLATE;
		}
		return PLATED;
	}

	/** A part's own (first) box, in {@code into}, or the game's. */
	private static float[] box(ModelPart part, float[] usual, float[] into) {
		List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) part).jaymospowers$cubes();
		if (cubes.isEmpty()) {
			return usual;
		}
		ModelPart.Cube cube = cubes.getFirst();
		into[0] = cube.minX;
		into[1] = cube.minY;
		into[2] = cube.minZ;
		into[3] = cube.maxX;
		into[4] = cube.maxY;
		into[5] = cube.maxZ;
		return into;
	}

	// ---- the weapon in the fist ---------------------------------------------------------------------------------------------

	/**
	 * The same weapon lies one way in a hand that hangs, and another in a fight's pose, where the rig has it by the blade: it turns from
	 * one to the other in the fist. {@code line}: where the rig draws it (the model's space, blocks), or null for the hand's own hold.
	 * What to turn it by where it's drawn (good until the next one is asked for), or null for nothing.
	 */
	static @Nullable Matrix4f hold(ArmedEntityRenderState state, ItemStack stack, HumanoidArm arm, @Nullable Matrix4f line) {
		Laid laid = state.getData(KEY);
		if (laid == null || laid.arms == null || stack.isEmpty()) {
			return null;
		}
		int i = arm == HumanoidArm.RIGHT ? 0 : 1;
		Grasp grasp = laid.track.grasps[i];
		if (grasp.item != stack.getItem()) {
			grasp.item = stack.getItem();
			grasp.hold = new ShieldDraw.Hold();
		}
		boolean folded = inHand(laid, i);
		Matrix4f hold = line == null ? HOLD.identity() : HOLD.set(HELD).invert().mul(line);
		if (line == null && laid.raised) {
			// (a finisher has put it where its own elbows have it, and turned it: the arms themselves may still be on their way there)
			if (folded) {
				hold.set(FOLDED).invert();
			}
			raised(laid, i, hold);
			if (arm == state.mainArm && state.getData(com.jaymospowers.client.finisher.FinisherPose.KEY) instanceof com.jaymospowers.client.finisher.FinisherPose.Pose pose) {
				hold.rotateX(-pose.grip() * net.minecraft.util.Mth.DEG_TO_RAD);
			}
		}
		Matrix4f was = WAS.set(hold);
		boolean turned = ShieldDraw.turned(grasp.hold, line != null, hold, state.ageInTicks);
		if (line == null && folded && !laid.raised) {
			return hold.mulLocal(FOLDED);
		}
		return turned ? was.invert().mul(hold) : null;
	}

	/** What a hand holds in a finisher, put where the hands have it with the elbows folded; {@code poses}: at the end of the straight arm. */
	public static void raised(HumanoidRenderState state, HumanoidArm arm, PoseStack poses) {
		Laid laid = state.getData(KEY);
		if (laid == null || !laid.raised) {
			return;
		}
		poses.mulPose(raised(laid, arm == HumanoidArm.RIGHT ? 0 : 1, FROM_ARM.identity()));
	}

	private static final Matrix4f FROM_ARM = new Matrix4f();

	private static Matrix4f raised(Laid laid, int i, Matrix4f into) {
		float[] held = laid.track.raised;
		int of = RAISED * i;
		return into.translate(held[of + 4], held[of + 5], held[of + 6]).rotate(TURN.set(held[of], held[of + 1], held[of + 2], held[of + 3]));
	}

	// ---- elbows and knees --------------------------------------------------------------------------------------------------

	/** After every pose has folded {@code model}'s limbs: what is left of the last pose's folds. */
	public static void bendLimbs(Model<?> model, Object renderState) {
		Laid laid = renderState instanceof HumanoidRenderState state ? state.getData(KEY) : null;
		if (laid == null || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		if (laid.told == ALL && laid.bends == null) {
			return;
		}
		ModelPart[] limbs = LIMBS;
		limbs[0] = h.rightArm;
		limbs[1] = h.leftArm;
		limbs[2] = h.rightLeg;
		limbs[3] = h.leftLeg;
		if (laid.told != ALL) {
			// (every model with this state is folded alike: the first one that has the limb tells)
			tell(laid, limbs);
		}
		float[] bends = laid.bends;
		for (int i = 0; bends != null && i < limbs.length; i++) {
			KneeBend.more(limbs[i], bends[3 * i], bends[3 * i + 1], bends[3 * i + 2] != 0.0F);
		}
	}

	private static final int ALL = (1 << PoseEase.LIMBS) - 1;

	private static void tell(Laid laid, ModelPart[] limbs) {
		float[][] bends = BENDS;
		int told = 0;
		for (int i = 0; i < limbs.length; i++) {
			bends[i][0] = bends[i][1] = bends[i][2] = 0.0F;
			if ((laid.told & 1 << i) == 0 && KneeBend.has(limbs[i])) {
				told |= 1 << i;
				KneeBend.read(limbs[i], bends[i], 0);
			}
		}
		if (told == 0) {
			return;
		}
		laid.told |= told;
		float underRight = fit(bends[0], laid.foldRight), underLeft = fit(bends[1], laid.foldLeft);
		PoseEase.bend(laid.track.ease, told, bends, laid.left, laid.laid);
		bends[0][0] -= laid.foldRight + underRight;
		bends[1][0] -= laid.foldLeft + underLeft;
		for (int i = 0; i < 2; i++) {
			float knee = i == 0 ? laid.kneeRight : laid.kneeLeft;
			if (knee != 0.0F) {
				bends[2 + i][0] += knee;
				bends[2 + i][1] = com.jaymospowers.fight.anim.BodyRig.KNEE;
				bends[2 + i][2] = 0.0F;
			}
		}
		if (bends[0][0] != 0.0F || bends[1][0] != 0.0F || bends[2][0] != 0.0F || bends[3][0] != 0.0F) {
			if (laid.bends == null) {
				laid.bends = new float[3 * limbs.length];
			}
			for (int i = 0; i < limbs.length; i++) {
				if ((told & 1 << i) != 0) {
					System.arraycopy(bends[i], 0, laid.bends, 3 * i, 3);
				}
			}
		}
	}

	/** An elbow folded by {@code fold} to hold a weapon, if it is: what a pose under the fight's has folded, a jump's, goes; how much that was. */
	private static float fit(float[] bend, float fold) {
		if (fold == 0.0F) {
			return 0.0F;
		}
		float under = bend[2] == 0.0F ? bend[0] : 0.0F;
		bend[0] = 0.0F;
		bend[0] -= fold;
		bend[1] = com.jaymospowers.fight.anim.BodyRig.ELBOW;
		bend[2] = 0.0F;
		return under;
	}
}
