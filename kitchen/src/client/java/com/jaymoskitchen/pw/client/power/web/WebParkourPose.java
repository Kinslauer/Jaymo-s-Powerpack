package com.jaymoskitchen.pw.client.power.web;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.power.web.WebParkour;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The parkour moves as everyone sees them ({@link WebParkour#MOVE}):
 * <ul>
 * <li><b>Vault</b>, one of four (a freerunner's chosen by speed and height, {@code Freerun#vaultStyle}; a web slinger's at random): a <b>kong</b> (dives over flat on both hands, knees tucked under), a
 * <b>lazy</b> vault (side-on over one hand, the legs scissoring over one after the other), a <b>monkey flip</b> (a tucked
 * front flip over it) or a <b>thief</b> vault (leaning back, the lead leg kicked high over it, a hand brushing the
 * top).</li>
 * <li><b>Cling</b> (webbed fists): (0.13.17) climbed like a vine or a ladder: upright against the wall, both hands up on
 * it going hand over hand and the feet stepping up in turn as you rise (the hands keep their place while you hang).
 * In the suit the tendrils hold the wall instead ({@code WebTendrilWalk}): the body hangs off them, arms and legs
 * loose and ready.</li>
 * <li><b>Wall jump:</b> arched back off the wall, arms flung up and out, legs driving off it, then tucking.</li>
 * <li><b>Slide</b>, one of four at random: a <b>baseball</b> slide (feet first, lead leg out, the other cocked aside, a hand trailing on the
 * ground, the other up), a <b>knee</b> slide (upright on the knees, arms flung wide, head back), a <b>hip</b> slide
 * (rolled onto one side on a planted forearm, the legs stacked ahead) or a <b>head-first</b> dive (flat on the chest,
 * arms reaching ahead).</li>
 * </ul>
 * (0.21.38) Andy: "a better climbing animation, moving hands and feet interchangeably". The cling (webbed fists and a
 * freerunner's climb) is our own again, Not Enough Animations' ladder pose no longer borrowed: each hand reaches up,
 * grips and stays put on the wall while the body rises past it, the elbow folding as it comes down to the shoulder, then
 * lets go and reaches up again, the hands half a cycle apart; each foot steps up with the opposite hand, knee out, and
 * pushes down straight. All of it is keyed to how far you've climbed (up, down or across), so it holds still while you
 * hang and runs backward as you climb down. Elbows and knees bend ({@link #bendLimbs}).
 * <p>(0.21.40) Andy: "There should be a fluid transition to an animation while sliding after you lose grip". Once the
 * grip gives out and you slide down the wall, the climb blends over into a slide ({@link Pose#slip()}): both arms up,
 * fingers clawing and dragging, toes scraping and kicking for a hold, pressed in against the wall, looking up.
 * <p>Andy: "the climbing and wall run animation need work". The climb was redrawn: the hands now grip the wall up and out
 * beside the head, not in front of the face, with the elbows out to the sides as in a pull-up (they used to fold in front
 * of the face, the hands drawn in toward each other over it), so from behind the arms make the climber's alternating
 * V; the top hand reaches as high as an arm can. The body tips a little back off the wall to give the arms room, the
 * knees turn out and the feet step against the wall instead of into it. Shimmying across the wall, the hands reach the
 * way you're going and the body passes under them, instead of climbing on the spot ({@link #SHIMMY_REACH}).
 * <p>Ladders, vines and ropes (anything {@code onClimbable}) use the same climb for every player climbing them
 * ({@link #ladderClimbing}), so it's hands and feet taking turns, keyed to how far you've climbed, instead of the
 * vanilla arm wave: hand over hand up, backward on the way down, and the claw of the slide once you drop fast
 * ({@link #LADDER_SLIDE}, the look-down drop of {@code LadderMoves}). A ladder turns the body to face the wall it's on.
 * <p>Your own moves don't show in first person. (0.14.3) A freerunner's vault, cling and wall kick ({@code Freerun#MOVE})
 * are drawn the same way.
 */
public final class WebParkourPose {
	// ===== the look: knobs to tweak ==================================================================================
	/** Kong vault: how far the body dives forward (degrees) and lifts (blocks) over the hands. */
	static final float KONG_DIVE = 65.0F, KONG_LIFT = 0.45F;
	/** Lazy vault: how far the body turns side-on (degrees) and leans over the planted hand. */
	static final float LAZY_TURN = 60.0F, LAZY_TILT = 30.0F;
	/** Monkey flip: its height at the top (blocks), and where in the body it turns (blocks above the feet). */
	static final float FLIP_LIFT = 0.5F, FLIP_PIVOT = 0.9F;
	/** (Track 3) The kong's elbows giving as the hands land (radians), and how far a tucked knee folds the shin under (radians). */
	static final float VAULT_ELBOW_GIVE = 0.7F, VAULT_TUCK_KNEE = 2.1F;
	/** (Track 4) The wall kick's tuck: how far the knees fold as it flies (radians). */
	static final float KICK_TUCK_KNEE = 1.5F;
	/**
	 * (Track 4) The pole climb: blocks climbed per inchworm; the arms' angle with the hands low (at the chest) and reached
	 * up, and how far in they wrap; the thighs' angle gripping low and drawn up, and how far in they pinch; the elbows'
	 * and the knees' folds low and high (radians).
	 */
	static final float POLE_CYCLE = 0.8F, POLE_ARM_LOW = -1.5F, POLE_ARM_HIGH = -2.6F, POLE_ARM_IN = 0.35F;
	static final float POLE_THIGH_LOW = -0.35F, POLE_THIGH_HIGH = -1.25F, POLE_LEG_IN = 0.12F;
	static final float POLE_ELBOW_LOW = 1.5F, POLE_ELBOW_HIGH = 0.6F, POLE_KNEE_LOW = 0.7F, POLE_KNEE_HIGH = 1.9F;
	/** Thief vault: how far it leans back (degrees). */
	static final float THIEF_LEAN = 28.0F;
	/** Slides: the baseball slide's lean back, the hip slide's lean back and roll onto its side, the dive's pitch onto the chest (degrees). */
	static final float BASEBALL_LEAN = 62.0F, HIP_LEAN = 70.0F, HIP_ROLL = 55.0F, DIVE_PITCH = 78.0F;
	/** How far each slide drops the body toward the ground (blocks): baseball, knee, hip, dive. */
	static final float[] SLIDE_DROP = {0.12F, 0.5F, 0.2F, 0.05F};
	/** How far the body tips back off the wall while clinging (degrees), so the arms have room to reach up beside the head. */
	static final float CLING_LEAN = 4.0F;
	/** (0.21.38) Blocks climbed per full cycle (each hand and each foot moves once). */
	static final float CLIMB_CYCLE = 1.2F;
	/** Share of the cycle a hand, and a foot, stays gripped on the wall; the rest it's moving up to its next hold. */
	static final float HAND_HOLD = 0.55F, FOOT_HOLD = 0.5F;
	/**
	 * A hand's hold: how high it grips (pixels above the shoulder: an arm held straight up reaches 10) and how far out to
	 * the side; how far in it comes on the way up to the next hold; and how far the arm tips forward to the wall (radians),
	 * less on the way up as the hand comes off it.
	 */
	static final float HAND_TOP = 9.6F, HAND_OUT = 1.5F, HAND_IN = 0.5F, HAND_WALL = 0.3F, HAND_OFF = 0.12F;
	/** A foot's hold: how high it steps (pixels above the hip, so below it), how far ahead toward the wall, and how far off the wall it comes moving up. */
	static final float FOOT_TOP = -5.5F, FOOT_WALL = 2.8F, FOOT_LIFT = 1.5F;
	/** The knees turned out as they come up, and the feet a little apart (radians). */
	static final float KNEE_OUT = 0.35F, FOOT_SPREAD = 0.15F;
	/** Shimmying across: how far (pixels) each hand reaches the way you're going, and how fast the across share settles. */
	static final float SHIMMY_REACH = 3.0F, SHIMMY_EASE = 0.15F;
	/** (0.21.38) The upper arm and forearm (to the hand), thigh and shin (pixels). */
	static final float UPPER_ARM = 4.0F, FOREARM = 6.0F, ELBOW = 4.0F, THIGH = 6.0F, SHIN = 6.0F;
	/** (0.21.38) The body's roll and twist toward the pushing leg, and the head turned up toward the reaching hand (radians). */
	static final float CLIMB_ROLL = 0.04F, CLIMB_TWIST = 0.05F, CLIMB_LOOK_UP = -0.35F, CLIMB_LOOK_TURN = 0.15F;
	/**
	 * (0.21.40) Sliding down once the grip is gone: falling faster than this (blocks/tick) on a freerun cling is the slide,
	 * eased in by this share a frame. Both arms up and clawing at the wall, the fingers dragging, the legs straight with
	 * the toes scraping and kicking for a hold, the body pressed in ({@link #SLIDE_LEAN} degrees), the head back to look up.
	 */
	static final float SLIP_DETECT = 0.03F, SLIP_EASE = 0.12F;
	static final float SLIDE_ARM = 2.85F, SLIDE_ARM_TILT = -0.3F, SLIDE_CLAW = 0.14F, SLIDE_CLAW_RATE = 0.9F, SLIDE_ELBOW = 0.35F;
	static final float SLIDE_LEG = -0.12F, SLIDE_KICK = 0.25F, SLIDE_KNEE = 0.45F, SLIDE_LEAN = 6.0F, SLIDE_LOOK = -0.6F;
	/** In the suit, the tendrils hold the body this far out from the wall (degrees, tipping the top back off it). */
	static final float TENDRIL_HANG = 8.0F;
	/** Crawling on the wall: how fast the limbs cycle (radians a tick), and the speed (blocks/tick) that's a full crawl. */
	static final float CRAWL_RATE = 0.55F, CRAWL_FULL = 0.06F;
	/**
	 * A ladder, vine or rope climb: falling faster than this (blocks/tick) on one is the claw slide. Vanilla's own slide
	 * is 0.15, a slow hand-over-hand down; the look-down drop of {@code LadderMoves} is faster.
	 */
	static final float LADDER_SLIDE = 0.25F;
	/** A ladder turns the body to its wall, by at most this many degrees. */
	static final float LADDER_TURN_MAX = 100.0F;
	/**
	 * Under a ceiling: the body hangs this far below it and turns about this far up from the feet (blocks); the arms and
	 * legs reach up to it (radians, out to the sides), step this far, bend this much, and the head tips back to look ahead.
	 */
	static final float CEILING_GAP = 0.65F, CEILING_MIDDLE = 0.95F;
	static final float CEILING_ARM = -1.9F, CEILING_ARM_OUT = 0.5F, CEILING_LEG = -1.1F, CEILING_LEG_OUT = 0.3F, CEILING_STEP = 0.4F;
	static final float CEILING_ELBOW = 0.5F, CEILING_KNEE = 0.7F, CEILING_LOOK_BACK = -1.0F;
	/** Ticks a held move (cling, slide) takes to settle in. */
	static final float EASE_IN = 3.0F;
	// ================================================================================================================

	/** {@code kind}: a {@link WebParkour} move; {@code p}: how far through it (0-1, timed moves); {@code in}: settled into it (0-1). */
	public record Pose(int kind, int variant, float p, float in, float time, boolean tendrils, float crawl, float height, float travel,
		float slip, float across, float turn, boolean ceiling) {
	}

	public static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:web_parkour");

	/** Per entity id: the move it's in and the game time it began. */
	private static final java.util.Map<Integer, float[]> STARTED = new java.util.HashMap<>();
	/** (0.21.38) Per entity id, on the wall: where it was last frame (x, z) and how far it has gone across the wall. */
	private static final java.util.Map<Integer, double[]> ACROSS = new java.util.HashMap<>();

	private WebParkourPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer move = entity.getAttached(WebParkour.MOVE);
		boolean web = move != null;
		boolean ladder = false;
		if (move == null) {
			// (0.14.3) a freerunner's vault, cling or wall kick (Freerun) looks the same
			move = entity.getAttached(com.jaymoskitchen.pw.freerun.Freerun.MOVE);
			// (0.15.67) the vertical wall run has its own pose (UpRunPose)
			if (move != null && move / 8 == com.jaymoskitchen.pw.freerun.Freerun.UP_RUN) {
				move = null;
			}
		}
		if (move == null && ladderClimbing(entity, state)) {
			// a ladder, vine or rope: the same climb
			move = WebParkour.CLING * 8;
			ladder = true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		boolean ownView = entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
		if (move == null || ownView || entity.isPassenger()) {
			if (move == null) {
				STARTED.remove(entity.getId());
				ACROSS.remove(entity.getId());
			}
			state.setData(KEY, null);
			return;
		}
		int kind = WebParkour.kind(move);
		if (kind == WebParkour.VAULT && entity instanceof Player player && com.jaymoskitchen.pw.client.freerun.CoreMotionClient.playing(player, "motion")) {
			state.setData(KEY, null);
			return;
		}
		float time = entity.level().getGameTime() + partialTicks;
		float[] started = STARTED.get(entity.getId());
		if (started == null || started[0] != move) {
			started = new float[] {move, time, 0.0F, 0.0F};
			STARTED.put(entity.getId(), started);
		}
		float age = time - started[1];
		float length = kind == WebParkour.VAULT ? WebParkour.VAULT_TICKS : kind == WebParkour.WALL_JUMP ? WebParkour.WALL_JUMP_TICKS : 0.0F;
		float p = length > 0.0F ? com.jaymoskitchen.KMth.clamp(age / length, 0.0F, 1.0F) : 0.0F;
		float in = length > 0.0F ? Mth.sin(Mth.PI * p) : smooth(com.jaymoskitchen.KMth.clamp(age / EASE_IN, 0.0F, 1.0F));
		boolean tendrils = web && kind == WebParkour.CLING && entity instanceof net.minecraft.world.entity.player.Player player
			&& com.jaymoskitchen.pw.power.web.WebSymbiote.suitShown(player);
		// moving on the wall (shimmy or climb): how much it's crawling, eased so the limbs settle when it stops
		float speed = (float)Math.sqrt(Mth.square(entity.getX() - entity.xo) + Mth.square(entity.getY() - entity.yo) + Mth.square(entity.getZ() - entity.zo));
		float crawlWant = kind == WebParkour.CLING ? com.jaymoskitchen.KMth.clamp(speed / CRAWL_FULL, 0.0F, 1.0F) : 0.0F;
		started[2] = Mth.lerp(0.15F, started[2], crawlWant);
		// (0.21.40) a freerunner's grip gone: sliding down the wall (the only way a cling moves down), eased in
		boolean sliding = !web && kind == WebParkour.CLING && entity.getY() - entity.yo < -(ladder ? LADDER_SLIDE : SLIP_DETECT);
		started[3] = Mth.lerp(SLIP_EASE, started[3], sliding ? 1.0F : 0.0F);
		// (0.21.38) the climb's limbs follow the distance climbed: up and down, plus across the wall
		double x = Mth.lerp(partialTicks, entity.xo, entity.getX()), z = Mth.lerp(partialTicks, entity.zo, entity.getZ());
		double y = Mth.lerp(partialTicks, entity.yo, entity.getY());
		double[] across = ACROSS.computeIfAbsent(entity.getId(), id -> new double[] {x, z, 0.0, y, 0.0, 0.0});
		double step = Math.sqrt(Mth.square(x - across[0]) + Mth.square(z - across[1]));
		// shimmying: how much of the move is across the wall, and which way (+ to the body's right)
		float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
		double sideways = -(x - across[0]) * Mth.cos(yaw) - (z - across[1]) * Mth.sin(yaw);
		double moved = Math.abs(sideways) + Math.abs(y - across[3]);
		if (step < 0.5 && moved > 1.0E-4) {
			across[5] = Mth.lerp(SHIMMY_EASE, across[5], sideways / moved);
		} else if (moved <= 1.0E-4) {
			across[5] = Mth.lerp(SHIMMY_EASE, across[5], 0.0);
		}
		across[0] = x;
		across[1] = z;
		if (step < 0.5) {
			across[2] = (across[2] + step) % 4096.0;
		}
		// (0.21.40) the drop while sliding isn't climbing: the limbs hold where they were instead of running backward
		double fall = y - across[3];
		across[3] = y;
		if (sliding && fall < 0.0 && fall > -0.5) {
			across[4] += fall;
		}
		float turn = ladder ? ladderTurn(entity, partialTicks) : 0.0F;
		boolean ceiling = web && kind == WebParkour.CLING && WebParkour.face(move) == net.minecraft.core.Direction.UP.get3DDataValue();
		if (ceiling && state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState avatar) {
			// (Sneak is what holds on: no crouch over it)
			avatar.isCrouching = false;
		}
		state.setData(KEY, new Pose(kind, WebParkour.variant(move), p, Math.min(1.0F, in * (length > 0.0F ? 1.6F : 1.0F)), time, tendrils, started[2],
			(float) y, (float) ((y - across[4] + across[2]) % 4096.0), smooth(com.jaymoskitchen.KMth.clamp(started[3], 0.0F, 1.0F)), (float) across[5], turn, ceiling));
	}

	/**
	 * Whether this is a player on a ladder, vine, rope or scaffolding (anything {@code onClimbable}) hanging off the
	 * ground: not in the symbiote's own wall crawl, not a Skitter, not swimming or lying down.
	 */
	private static boolean ladderClimbing(LivingEntity entity, LivingEntityRenderState state) {
		return entity instanceof Player player && !player.onGround() && player.onClimbable() && !player.isPassenger() && !player.isFallFlying()
			&& !player.isSwimming() && !player.getAbilities().flying && state.deathTime <= 0.0F
			&& (state.pose == net.minecraft.world.entity.Pose.STANDING || state.pose == net.minecraft.world.entity.Pose.CROUCHING);
	}

	/**
	 * On a ladder block: how far (degrees) the body has to turn to face the wall the ladder is on, whatever way it
	 * looks (the head still turns to the look). Vines and ropes have no one wall: 0.
	 */
	private static float ladderTurn(LivingEntity entity, float partialTicks) {
		BlockState block = entity.getInBlockState();
		if (!(block.getBlock() instanceof LadderBlock)) {
			return 0.0F;
		}
		float bodyYaw = Mth.rotLerp(partialTicks, entity.yBodyRotO, entity.yBodyRot);
		return com.jaymoskitchen.KMth.clamp(Mth.wrapDegrees(bodyYaw - block.getValue(LadderBlock.FACING).getOpposite().toYRot()), -LADDER_TURN_MAX, LADDER_TURN_MAX);
	}

	/** After the body faces its way: tip over in a vault, lie back in a slide, lean into the wall in a cling. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Pose pose = state.getData(KEY);
		if (pose == null || state.deathTime > 0.0F) {
			return;
		}
		if (pose.turn() != 0.0F) {
			poseStack.rotateDegrees(Axis.YP, pose.turn() * pose.in());
		}
		// (here +X is the body's right, +Y up, +Z behind it)
		switch (pose.kind()) {
			case WebParkour.VAULT -> {
				float in = pose.in();
				switch (pose.variant()) {
					case 0 -> {
						// kong: dived forward flat over both hands
						poseStack.translate(0.0F, KONG_LIFT * in, 0.0F);
						poseStack.rotateDegrees(Axis.XP, -KONG_DIVE * in);
					}
					case 1 -> {
						// lazy: turned side-on, leaning over the left hand
						poseStack.translate(0.0F, 0.3F * in, 0.0F);
						poseStack.rotateDegrees(Axis.YP, LAZY_TURN * in);
						poseStack.rotateDegrees(Axis.ZP, LAZY_TILT * in);
					}
					case 2 -> {
						// monkey flip: a full tucked front flip round the middle of the body
						poseStack.translate(0.0F, FLIP_LIFT * in + FLIP_PIVOT, 0.0F);
						poseStack.rotateDegrees(Axis.XP, -360.0F * smooth(pose.p()));
						poseStack.translate(0.0F, -FLIP_PIVOT, 0.0F);
					}
					default -> {
						// thief: leaning back as the lead leg goes over
						poseStack.translate(0.0F, 0.25F * in, 0.0F);
						poseStack.rotateDegrees(Axis.XP, THIEF_LEAN * in);
					}
				}
			}
			case WebParkour.SLIDE -> {
				float in = pose.in();
				poseStack.translate(0.0F, -SLIDE_DROP[pose.variant() % SLIDE_DROP.length] * in, 0.0F);
				switch (pose.variant()) {
					case 0 -> poseStack.rotateDegrees(Axis.XP, BASEBALL_LEAN * in);
					// the knee slide stays upright, leaning back a touch
					case 1 -> poseStack.rotateDegrees(Axis.XP, 14.0F * in);
					case 2 -> {
						poseStack.rotateDegrees(Axis.ZP, -HIP_ROLL * in);
						poseStack.rotateDegrees(Axis.XP, HIP_LEAN * in);
					}
					// head first: tipped forward onto the chest
					default -> poseStack.rotateDegrees(Axis.XP, -DIVE_PITCH * in);
				}
			}
			case WebParkour.CLING -> {
				if (pose.ceiling()) {
					// flat under it on the back, the chest and hands up against it, the head the way it looks
					poseStack.translate(0.0F, (state.boundingBoxHeight - CEILING_GAP) * pose.in(), 0.0F);
					poseStack.rotateDegrees(Axis.YP, 180.0F * pose.in());
					poseStack.rotateDegrees(Axis.XP, 90.0F * pose.in());
					poseStack.translate(0.0F, -CEILING_MIDDLE * pose.in(), 0.0F);
					return;
				}
				poseStack.rotateDegrees(Axis.XP, (pose.tendrils() ? TENDRIL_HANG : CLING_LEAN * (1.0F - pose.slip()) - SLIDE_LEAN * pose.slip()) * pose.in());
			}
			case WebParkour.WALL_JUMP -> poseStack.rotateDegrees(Axis.XP, 18.0F * pose.in());
			default -> {
			}
		}
	}

	/** After the model animates: the limbs. */
	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Pose pose = living.getData(KEY);
		if (pose == null) {
			return;
		}
		float e = pose.in();
		switch (pose.kind()) {
			case WebParkour.VAULT -> {
				float swing = Mth.sin(Mth.PI * pose.p());
				switch (pose.variant()) {
					case 0 -> {
						// kong: both arms reaching down to the hands planted ahead, knees tucked up under the chest
						set(h.rightArm, -1.75F, 0.0F, 0.2F, e);
						set(h.leftArm, -1.75F, 0.0F, -0.2F, e);
						set(h.rightLeg, -1.9F * swing, 0.0F, 0.15F, e);
						set(h.leftLeg, -1.9F * swing, 0.0F, -0.15F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, -0.7F);
					}
					case 1 -> {
						// lazy: left hand planted down by the hip, right arm out; the legs scissor over, right leg first
						float lead = Mth.sin(Mth.PI * com.jaymoskitchen.KMth.clamp(pose.p() * 1.4F, 0.0F, 1.0F));
						float trail = Mth.sin(Mth.PI * com.jaymoskitchen.KMth.clamp(pose.p() * 1.4F - 0.4F, 0.0F, 1.0F));
						set(h.leftArm, -0.15F, 0.0F, -0.25F, e);
						set(h.rightArm, -1.0F, 0.0F, 1.4F, e);
						set(h.rightLeg, -1.5F * lead, 0.0F, 0.5F * lead, e);
						set(h.leftLeg, -1.3F * trail, 0.0F, 0.3F * trail, e);
						h.head.zRot = Mth.lerp(e, h.head.zRot, -LAZY_TILT * 0.5F * Mth.DEG_TO_RAD);
					}
					case 2 -> {
						// monkey flip: balled up, hands to the shins, knees to the chest
						set(h.rightArm, -1.3F, 0.0F, 0.15F, e);
						set(h.leftArm, -1.3F, 0.0F, -0.15F, e);
						set(h.rightLeg, -1.95F, 0.0F, 0.1F, e);
						set(h.leftLeg, -1.95F, 0.0F, -0.1F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, 0.5F);
					}
					default -> {
						// thief: lead leg kicked high over it, the other tucked; right hand brushing the top, left swept up behind
						set(h.rightLeg, -1.7F, 0.0F, 0.1F, e);
						set(h.leftLeg, -0.7F * swing, 0.0F, -0.15F, e);
						set(h.rightArm, -0.35F, 0.0F, 0.25F, e);
						set(h.leftArm, 1.3F, 0.0F, -0.5F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, h.head.xRot - THIEF_LEAN * 0.8F * Mth.DEG_TO_RAD);
					}
				}
			}
			case WebParkour.CLING -> {
				float sway = Mth.sin(pose.time() * 0.12F) * 0.05F;
				if (pose.ceiling()) {
					// on all fours under it: opposite hand and foot go together, each reaching on past the head and pulling back
					float s = Mth.sin(pose.travel() / CLIMB_CYCLE * Mth.TWO_PI) * CEILING_STEP * pose.crawl();
					set(h.rightArm, CEILING_ARM + s, 0.0F, CEILING_ARM_OUT, e);
					set(h.leftArm, CEILING_ARM - s, 0.0F, -CEILING_ARM_OUT, e);
					set(h.rightLeg, CEILING_LEG - s, 0.0F, CEILING_LEG_OUT, e);
					set(h.leftLeg, CEILING_LEG + s, 0.0F, -CEILING_LEG_OUT, e);
					h.head.xRot = Mth.lerp(e, h.head.xRot, CEILING_LOOK_BACK);
					break;
				}
				if (pose.tendrils()) {
					// held off the wall by the tendrils: arms loose and a little out, ready; legs drawn up a touch, swaying
					set(h.rightArm, -0.35F + sway, 0.0F, 0.35F, e);
					set(h.leftArm, -0.35F - sway, 0.0F, -0.35F, e);
					set(h.rightLeg, -0.45F - sway, 0.0F, 0.12F, e);
					set(h.leftLeg, -0.2F + sway, 0.0F, -0.12F, e);
					break;
				}
				if (pose.variant() == com.jaymoskitchen.pw.freerun.Freerun.POLE_LOOK) {
					polePose(h, pose, e);
					break;
				}
				// hand over hand: each hand grips up beside the head and the body rises past it, the elbow folding out to the
				// side, then it lets go and reaches up again; each foot steps up with the opposite hand and pushes down. Elbows
				// and knees: bendLimbs.
				float u = pose.travel() / CLIMB_CYCLE;
				float[] limb = new float[3];
				climbHand(u, 0.0F, pose.crawl(), pose.across(), limb);
				set(h.rightArm, limb[0], 0.0F, limb[1], e);
				climbHand(u, 0.5F, pose.crawl(), -pose.across(), limb);
				set(h.leftArm, limb[0], 0.0F, -limb[1], e);
				climbFoot(u, 0.5F, pose.crawl(), limb);
				set(h.rightLeg, limb[0], KNEE_OUT * Math.min(1.0F, limb[1]), FOOT_SPREAD, e);
				climbFoot(u, 0.0F, pose.crawl(), limb);
				set(h.leftLeg, limb[0], -KNEE_OUT * Math.min(1.0F, limb[1]), -FOOT_SPREAD, e);
				// the body leans into the pushing leg, the head looks up toward the reaching hand
				float s = Mth.sin(u * Mth.TWO_PI);
				h.body.yRot = Mth.lerp(e, h.body.yRot, CLIMB_TWIST * s);
				h.body.zRot = Mth.lerp(e, h.body.zRot, CLIMB_ROLL * s);
				h.head.xRot = Mth.lerp(e, h.head.xRot, Math.min(h.head.xRot, CLIMB_LOOK_UP));
				h.head.yRot = Mth.lerp(e, h.head.yRot, h.head.yRot + CLIMB_LOOK_TURN * s + pose.turn() * Mth.DEG_TO_RAD);
				// (0.21.40) the grip gone: blended over into the slide, so it flows out of wherever the climb was
				float sl = pose.slip() * e;
				if (sl > 0.0F) {
					float claw = Mth.sin(pose.time() * SLIDE_CLAW_RATE);
					set(h.rightArm, SLIDE_ARM_TILT + SLIDE_CLAW * claw, 0.0F, SLIDE_ARM, sl);
					set(h.leftArm, SLIDE_ARM_TILT - SLIDE_CLAW * claw, 0.0F, -SLIDE_ARM, sl);
					set(h.rightLeg, SLIDE_LEG - SLIDE_KICK * Math.max(0.0F, claw), 0.0F, 0.06F, sl);
					set(h.leftLeg, SLIDE_LEG - SLIDE_KICK * Math.max(0.0F, -claw), 0.0F, -0.06F, sl);
					h.body.yRot = Mth.lerp(sl, h.body.yRot, 0.0F);
					h.body.zRot = Mth.lerp(sl, h.body.zRot, 0.0F);
					h.head.xRot = Mth.lerp(sl, h.head.xRot, SLIDE_LOOK);
				}
			}
			case WebParkour.WALL_JUMP -> {
				// pushed off: arms up and out, legs driving down off the wall, tucking as it flies
				float tuck = pose.p();
				set(h.rightArm, -2.4F, 0.0F, 0.6F, e);
				set(h.leftArm, -2.4F, 0.0F, -0.6F, e);
				set(h.rightLeg, Mth.lerp(tuck, 0.5F, -1.0F), 0.0F, 0.1F, e);
				set(h.leftLeg, Mth.lerp(tuck, 0.3F, -0.7F), 0.0F, -0.1F, e);
			}
			case WebParkour.SLIDE -> {
				switch (pose.variant()) {
					case 0 -> {
						// baseball: lead leg out flat ahead, the other cocked out to the side; right hand trailing on the
						// ground, left arm up for balance
						set(h.rightLeg, -(90.0F - BASEBALL_LEAN) * Mth.DEG_TO_RAD, 0.0F, 0.08F, e);
						set(h.leftLeg, -0.3F, 0.0F, -0.5F, e);
						set(h.rightArm, 0.6F, 0.0F, 0.7F, e);
						set(h.leftArm, -2.3F, 0.0F, -0.45F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, h.head.xRot - BASEBALL_LEAN * 0.85F * Mth.DEG_TO_RAD);
					}
					case 1 -> {
						// knees: shins flat behind on the ground, arms flung wide, head thrown back
						set(h.rightLeg, 1.45F, 0.0F, 0.12F, e);
						set(h.leftLeg, 1.45F, 0.0F, -0.12F, e);
						set(h.rightArm, -0.4F, 0.0F, 1.5F, e);
						set(h.leftArm, -0.4F, 0.0F, -1.5F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, -0.55F);
					}
					case 2 -> {
						// hip: on the left forearm, legs stacked out ahead, the right arm forward over them
						float flat = -(90.0F - HIP_LEAN) * Mth.DEG_TO_RAD;
						set(h.rightLeg, flat, 0.0F, 0.0F, e);
						set(h.leftLeg, flat - 0.15F, 0.0F, 0.05F, e);
						set(h.leftArm, -0.9F, 0.0F, -1.1F, e);
						set(h.rightArm, -1.2F, 0.0F, 0.2F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, h.head.xRot - HIP_LEAN * 0.7F * Mth.DEG_TO_RAD);
						h.head.zRot = Mth.lerp(e, h.head.zRot, HIP_ROLL * 0.7F * Mth.DEG_TO_RAD);
					}
					default -> {
						// head first: arms reaching out ahead, legs straight back, head up to see where it's going
						set(h.rightArm, -2.95F, 0.0F, 0.15F, e);
						set(h.leftArm, -2.95F, 0.0F, -0.15F, e);
						set(h.rightLeg, 0.08F, 0.0F, 0.1F, e);
						set(h.leftLeg, 0.08F, 0.0F, -0.1F, e);
						h.head.xRot = Mth.lerp(e, h.head.xRot, h.head.xRot - DIVE_PITCH * 0.85F * Mth.DEG_TO_RAD);
					}
				}
			}
			default -> {
			}
		}
	}

	/**
	 * (0.21.38) Right before the model is drawn (after {@link #applyModel}): a climber's elbows and knees bent for this one
	 * draw ({@link com.jaymoskitchen.pw.client.KneeBend}), as far as reaching each hold needs.
	 */
	public static void bendLimbs(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> h) || living.deathTime > 0.0F) {
			return;
		}
		Pose pose = living.getData(KEY);
		if (pose != null && pose.kind() == WebParkour.VAULT) {
			vaultBends(h, pose);
			return;
		}
		if (pose != null && pose.kind() == WebParkour.CLING && pose.variant() == com.jaymoskitchen.pw.freerun.Freerun.POLE_LOOK) {
			poleBends(h, pose);
			return;
		}
		if (pose != null && pose.kind() == WebParkour.SLIDE) {
			// (track 5) baseball: the cocked leg folded aside; knee slide: kneeling, shins along the ground; hip slide: the
			// stacked legs bent; head first: straight
			float e = pose.in();
			float[] knees = switch (pose.variant()) {
				case 0 -> new float[] {0.1F, 1.5F};
				case 1 -> new float[] {2.3F, 2.3F};
				case 2 -> new float[] {1.0F, 1.2F};
				default -> new float[] {0.15F, 0.15F};
			};
			com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, knees[0] * e);
			com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, knees[1] * e);
			return;
		}
		if (pose != null && pose.kind() == WebParkour.WALL_JUMP) {
			// (track 4) the kick: the legs driving straight off the wall, then the knees tucking as it flies; elbows soft
			float e = pose.in(), tuck = pose.p();
			com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, Mth.lerp(tuck, 0.15F, KICK_TUCK_KNEE) * e);
			com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, Mth.lerp(tuck, 0.3F, KICK_TUCK_KNEE * 0.85F) * e);
			com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, -0.3F * e, ELBOW, false);
			com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -0.3F * e, ELBOW, false);
			return;
		}
		if (pose == null || pose.kind() != WebParkour.CLING || pose.tendrils() && !pose.ceiling()) {
			return;
		}
		if (pose.ceiling()) {
			com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, CEILING_ELBOW * pose.in(), ELBOW, true);
			com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -CEILING_ELBOW * pose.in(), ELBOW, true);
			com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, CEILING_KNEE * pose.in());
			com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, CEILING_KNEE * pose.in());
			return;
		}
		float u = pose.travel() / CLIMB_CYCLE, e = pose.in();
		// (0.21.40) sliding: the elbows a little bent as the fingers drag, a knee coming up with each kick
		float sl = pose.slip(), claw = Mth.sin(pose.time() * SLIDE_CLAW_RATE);
		float[] limb = new float[3];
		// the elbows fold out to the sides (sideways bends; the right one's + swings its forearm out, so it's mirrored)
		climbHand(u, 0.0F, pose.crawl(), pose.across(), limb);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, Mth.lerp(sl, limb[2], SLIDE_ELBOW) * e, ELBOW, true);
		climbHand(u, 0.5F, pose.crawl(), -pose.across(), limb);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -Mth.lerp(sl, limb[2], SLIDE_ELBOW) * e, ELBOW, true);
		climbFoot(u, 0.5F, pose.crawl(), limb);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, Mth.lerp(sl, limb[1], SLIDE_KNEE * Math.max(0.0F, claw)) * e);
		climbFoot(u, 0.0F, pose.crawl(), limb);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, Mth.lerp(sl, limb[1], SLIDE_KNEE * Math.max(0.0F, -claw)) * e);
	}

	/**
	 * One hand of the climb (the right one; the left mirrors it), {@code offset} of a cycle along, {@code u} cycles
	 * climbed, into {@code out}: the arm's forward tip to the wall (xRot), its swing up and out to the side (zRot) and its
	 * elbow's sideways bend. Gripped, the hand keeps its spot on the wall while the body rises past it, the elbow folding
	 * out as it comes down toward the shoulder; then it comes off a little, in toward the head, and reaches up to its next
	 * hold. {@code moving}: 0 hanging still to 1 climbing. {@code across}: the share of the move that's across the wall
	 * toward this hand's side (- toward the other): the hold reaches that way and the body passes under it.
	 */
	static void climbHand(float u, float offset, float moving, float across, float[] out) {
		float v = u + offset;
		v -= Mth.floor(v);
		float drop = HAND_HOLD * CLIMB_CYCLE * 16.0F, up, side, tilt, reach;
		if (v < HAND_HOLD) {
			up = HAND_TOP - v * CLIMB_CYCLE * 16.0F;
			side = HAND_OUT;
			tilt = HAND_WALL;
			reach = 1.0F - 2.0F * v / HAND_HOLD;
		} else {
			float t = (v - HAND_HOLD) / (1.0F - HAND_HOLD), lift = Mth.sin(Mth.PI * t) * moving;
			up = HAND_TOP - drop + drop * smooth(t);
			side = HAND_OUT - (HAND_OUT - HAND_IN) * lift;
			tilt = HAND_WALL - HAND_OFF * lift;
			reach = 2.0F * smooth(t) - 1.0F;
		}
		// (never in across the face)
		side = Math.max(side + SHIMMY_REACH * across * reach, -0.5F);
		// the arm tipped forward by tilt shortens its reach across the body's front by its cosine
		float c = Mth.cos(tilt);
		reachSide(side, up, UPPER_ARM * c, FOREARM * c, out);
		out[2] = out[1];
		out[1] = out[0];
		out[0] = -tilt;
	}

	/**
	 * Two-bone reach across the body's front (the plane a zRot swings a part in): the swing (zRot of a right limb) and the
	 * sideways bend that put its end {@code side} pixels out from its pivot and {@code up} pixels above it, the joint out
	 * to the side (elbows out). Into {@code out[0]} (swing) and {@code out[1]} (bend).
	 */
	static void reachSide(float side, float up, float upper, float lower, float[] out) {
		float d = (float) Math.sqrt(side * side + up * up);
		d = com.jaymoskitchen.KMth.clamp(d, Math.abs(upper - lower) + 0.5F, upper + lower - 0.001F);
		float at = (float) Math.atan2(side, -up);
		float alpha = (float) Math.acos(com.jaymoskitchen.KMth.clamp((upper * upper + d * d - lower * lower) / (2.0F * upper * d), -1.0F, 1.0F));
		out[0] = at - alpha;
		out[1] = Mth.PI - (float) Math.acos(com.jaymoskitchen.KMth.clamp((upper * upper + lower * lower - d * d) / (2.0F * upper * lower), -1.0F, 1.0F));
	}

	/**
	 * One foot of the climb, {@code offset} of a cycle along from the right hand, {@code u} cycles climbed: its swing (xRot)
	 * and its knee bend into {@code out}. Gripped, the foot stays on its spot on the wall while the body rises past; then it
	 * comes off a little and steps up to the next hold. {@code moving}: 0 hanging still to 1 climbing.
	 */
	static void climbFoot(float u, float offset, float moving, float[] out) {
		float v = u + offset;
		v -= Mth.floor(v);
		float hold = FOOT_HOLD, top = FOOT_TOP, wall = FOOT_WALL, lift = FOOT_LIFT;
		float drop = hold * CLIMB_CYCLE * 16.0F, up, out2;
		if (v < hold) {
			up = top - v * CLIMB_CYCLE * 16.0F;
			out2 = wall;
		} else {
			float t = (v - hold) / (1.0F - hold);
			up = top - drop + drop * smooth(t);
			out2 = wall - lift * Mth.sin(Mth.PI * t) * moving;
		}
		reach(up, out2, THIGH, SHIN, out);
	}

	/**
	 * (0.21.38) Two-bone reach in the body's side plane: the swing (xRot) and the bend (+ folds the lower half back, as
	 * {@link com.jaymoskitchen.pw.client.KneeBend} bends) that put the end of a limb {@code up} pixels above its pivot and
	 * {@code ahead} pixels in front. The joint goes out behind the line to the target (elbows back, knees forward).
	 */
	static void reach(float up, float ahead, float upper, float lower, float[] out) {
		float ym = -up, zm = -ahead;
		float d = (float) Math.sqrt(ym * ym + zm * zm);
		float at = (float) Math.atan2(zm, ym);
		if (d >= upper + lower - 0.001F) {
			out[0] = at;
			out[1] = 0.0F;
			return;
		}
		d = Math.max(d, Math.abs(upper - lower) + 0.5F);
		float bend = Mth.PI - (float) Math.acos(com.jaymoskitchen.KMth.clamp((upper * upper + lower * lower - d * d) / (2.0F * upper * lower), -1.0F, 1.0F));
		float alpha = (float) Math.acos(com.jaymoskitchen.KMth.clamp((upper * upper + d * d - lower * lower) / (2.0F * upper * d), -1.0F, 1.0F));
		out[0] = at - alpha;
		out[1] = bend;
	}

	/**
	 * (Parkour animations, track 3) The vaults' elbows and knees (KneeBend: + folds a shin back, - brings a forearm
	 * forward). Kong: the elbows give as the hands land and push off straight, the shins folded under the tucked knees.
	 * Lazy: the planted arm's elbow soft, the trailing leg bent as it follows over. Monkey flip: balled up, knees and
	 * elbows folded tight. Thief: the lead leg straight over, the trailing knee drawn up behind it, the brushing hand's
	 * elbow soft.
	 */
	private static void vaultBends(HumanoidModel<?> h, Pose pose) {
		float e = pose.in(), p = pose.p(), swing = Mth.sin(Mth.PI * p);
		switch (pose.variant()) {
			case 0 -> {
				float give = VAULT_ELBOW_GIVE * (smooth((p - 0.15F) / 0.2F) - smooth((p - 0.45F) / 0.25F));
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, -give * e, ELBOW, false);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -give * e, ELBOW, false);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, VAULT_TUCK_KNEE * swing * e);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, VAULT_TUCK_KNEE * swing * e);
			}
			case 1 -> {
				float trail = Mth.sin(Mth.PI * com.jaymoskitchen.KMth.clamp(p * 1.4F - 0.4F, 0.0F, 1.0F));
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -0.3F * e, ELBOW, false);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, 0.35F * swing * e);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, 1.2F * trail * e);
			}
			case 2 -> {
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, -1.3F * e, ELBOW, false);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -1.3F * e, ELBOW, false);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, (VAULT_TUCK_KNEE + 0.2F) * e);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, (VAULT_TUCK_KNEE + 0.2F) * e);
			}
			default -> {
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, -0.35F * e, ELBOW, false);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, 0.1F * e);
				com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, 1.5F * swing * e);
			}
		}
	}

	/**
	 * (Parkour animations, track 4) Climbing a pole (Freerun's pole climb): arms wrapped round it in front, the legs
	 * pinching it, and the climb an inchworm, keyed to how far you've climbed ({@link #POLE_CYCLE}): both hands reach up
	 * the pole together while the legs grip, then the legs draw up under the body while the hands hold. Elbows and knees:
	 * {@link #poleBends}.
	 */
	private static void polePose(HumanoidModel<?> h, Pose pose, float e) {
		float u = pose.travel() / POLE_CYCLE, reach = 0.5F - 0.5F * Mth.cos(u * Mth.TWO_PI), draw = 1.0F - reach;
		set(h.rightArm, Mth.lerp(reach, POLE_ARM_LOW, POLE_ARM_HIGH), 0.0F, -POLE_ARM_IN, e);
		set(h.leftArm, Mth.lerp(reach, POLE_ARM_LOW, POLE_ARM_HIGH), 0.0F, POLE_ARM_IN, e);
		set(h.rightLeg, Mth.lerp(draw, POLE_THIGH_LOW, POLE_THIGH_HIGH), 0.0F, -POLE_LEG_IN, e);
		set(h.leftLeg, Mth.lerp(draw, POLE_THIGH_LOW, POLE_THIGH_HIGH), 0.0F, POLE_LEG_IN, e);
		h.head.xRot = Mth.lerp(e, h.head.xRot, Math.min(h.head.xRot, CLIMB_LOOK_UP));
	}

	/** The pole climb's elbows (folded round the pole, more as the hands come down to the chest) and knees (gripping, more as they draw up). */
	private static void poleBends(HumanoidModel<?> h, Pose pose) {
		float e = pose.in(), u = pose.travel() / POLE_CYCLE, reach = 0.5F - 0.5F * Mth.cos(u * Mth.TWO_PI);
		float elbow = Mth.lerp(reach, POLE_ELBOW_LOW, POLE_ELBOW_HIGH), knee = Mth.lerp(1.0F - reach, POLE_KNEE_LOW, POLE_KNEE_HIGH);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.rightArm, -elbow * e, ELBOW, false);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.leftArm, -elbow * e, ELBOW, false);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.rightLeg, knee * e);
		com.jaymoskitchen.pw.client.KneeBend.bend(h.leftLeg, knee * e);
	}

	private static void set(ModelPart part, float x, float y, float z, float e) {
		part.xRot = Mth.lerp(e, part.xRot, x);
		part.yRot = Mth.lerp(e, part.yRot, y);
		part.zRot = Mth.lerp(e, part.zRot, z);
	}

	private static float smooth(float t) {
		return t * t * (3.0F - 2.0F * t);
	}
}
