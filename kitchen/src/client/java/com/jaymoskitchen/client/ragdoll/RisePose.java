package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.mixin.LivingEntityRendererInvoker;
import com.jaymoskitchen.ragdoll.GetUp;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Drawing a body getting up ({@link GetUp}): Andy's "real weight" rise, after the car-park zombies he sent. A person on
 * its back rolls over onto its belly (a strain onto its side, then the flop over); then plants its hands and pushes up,
 * sags, and heaves again; hauls its hips back over its knees onto all fours; brings one foot forward onto one knee, a hand
 * on it, head hung, and gathers itself; leans over the knee and heaves up onto its feet, rocking back a little past
 * upright; and stands swaying, a stagger step either side, before it has its balance. Anything else (an animal on its
 * side) rocks, then scrambles over onto its feet and wobbles.
 * <p>
 * The whole body is moved about the hips after the renderer has turned it ({@link #rotate}, or {@link #place} for a
 * player), the limbs are set after every other pose ({@link #apply}, from RagdollModelMixin), and in first person the
 * local player's view rides up with the head ({@link #eye}). The last part of the rise hands the limbs back to the
 * model's own animation, so a zombie's arms come up into its reach as it finds its feet.
 */
public final class RisePose {
	/** This frame's rise. */
	public static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:rise");

	/**
	 * A body's rise this frame: the rise, how far into it (ticks), its size against a player's, its turn now, its age, the entity's
	 * own scale; and the ragdoll it gets up from ({@code lay}; null for none) with how much of that pose is
	 * still in it ({@code lies}, 1 to 0), and how far the right and the left arm are turned out of the ground and the body ({@link #ground}).
	 * {@code beast}: one of a body on its own four legs, once {@link #ground} has worked it out. {@code steady}: how the body's limbs
	 * were drawn up to now, null if nobody knows, and {@code now}: when this is (ticks). {@code folds}: whether the model it was last
	 * drawn on folds its arms on its chest once it's up, and whether it's a broad one ({@link #sits}).
	 */
	public record Frame(GetUp.Rise rise, float age, float size, float bodyRot, float width, float height, float ageInTicks,
		float scale, @Nullable RagdollPose lay, float lies, Quaternionf[] raised, @Nullable BeastRise[] beast, @Nullable SteadyLimbs steady, double now, boolean[] folds) {
		Frame(GetUp.Rise rise, float age, float size, float bodyRot, float width, float height, float ageInTicks, float scale,
			@Nullable RagdollPose lay, float lies, Quaternionf[] raised, @Nullable BeastRise[] beast, @Nullable SteadyLimbs steady, double now) {
			this(rise, age, size, bodyRot, width, height, ageInTicks, scale, lay, lies, raised, beast, steady, now, new boolean[] {false, steady != null && steady.broad});
		}

		Frame(GetUp.Rise rise, float age, float size, float bodyRot, float width, float height, float ageInTicks, float scale,
			@Nullable RagdollPose lay, float lies, Quaternionf[] raised) {
			this(rise, age, size, bodyRot, width, height, ageInTicks, scale, lay, lies, raised, new BeastRise[1], null, 0.0);
		}

		/** How far through the roll over (0-1; 1 if there's none). */
		float roll() {
			int ticks = this.rise.rollTicks();
			return ticks == 0 ? 1.0F : Mth.clamp(this.age / ticks, 0.0F, 1.0F);
		}

		/** How far through the rise proper, from the belly (0-1; 0 all through the roll). */
		float up() {
			int ticks = this.rise.ticks() - this.rise.rollTicks();
			return Mth.clamp((this.age - this.rise.rollTicks()) / ticks, 0.0F, 1.0F);
		}
	}

	// ===== a person's rise from the belly: the keys (share of the rise) and each part at each key ========================
	/** Hands planted, first push, the sag, the heave, hips coming back, all fours, onto a knee, head hung, gathering, the
	 * lean over the knee, the heave up past upright, finding the balance, standing. */
	static final float[] KEYS = {0.00F, 0.08F, 0.18F, 0.23F, 0.31F, 0.42F, 0.52F, 0.60F, 0.67F, 0.73F, 0.77F, 0.86F, 0.92F, 1.00F};
	/** How far the torso is turned up off the ground (degrees: 0 lying on the belly, 90 upright). */
	static final float[] TORSO = {0, 0, 18, 11, 28, 22, 18, 58, 73, 73, 64, 93, 89, 90};
	/** The hips' height off the ground (blocks, for a player-sized body; 0.75 stood up), before {@link #ground} sets it down. */
	static final float[] HIP_HEIGHT = {0.13F, 0.13F, 0.15F, 0.13F, 0.17F, 0.28F, 0.48F, 0.50F, 0.51F, 0.51F, 0.52F, 0.71F, 0.75F, 0.75F};
	/** The hips drawn back toward the feet (blocks), hauled back over the knees and then stood up over the feet. */
	static final float[] HIP_BACK = {0, 0, 0, 0, 0.05F, 0.20F, 0.35F, 0.36F, 0.36F, 0.34F, 0.28F, 0.05F, 0, 0};
	/**
	 * The arms (degrees from hanging along the body; - forward): reaching flat out ahead, the hands planted, pushing (the
	 * hands kept on the ground ahead of the shoulders as the chest comes up), straight down on all fours, the hands on the
	 * knees, then hanging. (Each key was checked to keep the hands on the ground, not in it, for a player-sized body.)
	 */
	static final float[] RIGHT_ARM = {-170, -169, -138, -152, -115, -94, -74, -50, -40, -35, -25, -5, 0, 0};
	static final float[] LEFT_ARM = {-170, -169, -138, -152, -115, -94, -74, -45, -30, -25, -15, 5, 2, 0};
	/** The elbows out while they push (degrees), in by the end. */
	static final float[] ARM_OUT = {20, 15, 15, 15, 15, 10, 8, 5, 3, 3, 3, 5, 3, 0};
	/** The legs (degrees; - forward) up to all fours: kept flat along the ground as the chest comes up, then drawn under onto the knees. */
	static final float[] LEG = {0, 0, 18, 11, 28, -23, -72, -72, -72, -72, -72, -72, -72, -72};
	/** The knees (degrees) up to all fours. */
	static final float[] KNEE_KEYS = {0.00F, 0.31F, 0.42F, 0.52F}, KNEE = {0, 0, 45, 90};
	/** From here the legs reach for where their feet are ({@link #RIGHT_FOOT}), wholly so by all fours. */
	static final float FEET_FROM = 0.47F, FEET_ON = 0.52F;
	/** Where the feet lie on all fours, behind the spot it stands up on (model pixels). */
	private static final float FOOT_BACK = 12.7F;
	/**
	 * The feet from all fours on: how far behind that spot (pixels) each is, and how high it's lifted on the way to the next. The
	 * right one comes through and is planted, the left one comes up and a little past it as the body heaves up, and steps back to find
	 * its balance. One on the ground stays where it is.
	 */
	static final float[] RIGHT_KEYS = {0.52F, 0.73F}, RIGHT_FOOT = {FOOT_BACK, 0.0F}, RIGHT_LIFT = {1.5F};
	static final float[] LEFT_KEYS = {0.52F, 0.72F, 0.895F, 0.90F, 0.99F}, LEFT_FOOT = {FOOT_BACK, FOOT_BACK, -1.2F, -1.2F, 0.0F},
		LEFT_LIFT = {0.0F, 2.0F, 0.0F, 0.2F};
	/** The head (degrees; + down): turned up to look ahead off the ground, hung while it gathers itself, then level. */
	static final float[] HEAD = {-25, -35, -55, -40, -60, -45, -45, -25, 10, 15, 0, -5, 0, 0};
	/** Where the turn from the way the head pointed to the body's own facing happens (shares of the rise). */
	static final float TURN_FROM = 0.73F;
	/** When the limbs are handed back to the model's own animation (share of the rise). */
	static final float HAND_BACK = 0.88F;
	/** And the legs: not before they've taken their last step. */
	static final float LEGS_BACK = 0.99F;
	/** Finding the balance once up: from this share, the sway (degrees side to side), its pace. */
	static final float SWAY_FROM = 0.84F, SWAY = 4.0F, SWAY_TURNS = 1.25F;
	/** A big nose ({@link RagdollPose#cheek}): its head lies on the cheek up to here, and looks ahead from here (shares of the rise). */
	static final float CHEEK_TO = 0.06F, CHEEK_OFF = 0.22F;
	/** The strain in the arms while they push, and while the legs heave (radians, a shake). */
	static final float STRAIN = 0.045F;
	/** The roll over: rocking onto its side (share of the roll spent, and how far over), then the flop; the lift on its side (blocks). */
	static final float ROLL_STRAIN = 0.40F, ROLL_ROCK = 0.16F, ROLL_FLOP = 0.92F, ROLL_LIFT = 0.12F;

	// ===== a broad person's way up off its back =========================================================================
	/**
	 * One with a golem's shoulders doesn't roll over its side, where it would stand as high as it's broad: it heaves its chest
	 * up till it sits, draws its knees in, swings round on its seat to the way its head lay and leans in over its
	 * feet onto one knee, from where it goes on as anyone ({@link #KEYS}) at {@code SAT}. The keys are shares of the time till then.
	 */
	static final float SAT = 0.67F;
	private static final float[] SIT_KEYS = {0.00F, 0.10F, 0.17F, 0.42F, 0.52F, 0.66F, 0.80F, 1.00F};
	/** How far its chest is off the ground ahead of it (degrees: 180 on its back, 90 sat upright). */
	private static final float[] SIT_TORSO = {180, 168, 176, 104, 92, 84, 78, 73};
	/** Its thighs (degrees against the trunk; - forward), its knees, its arms (+ behind it, propping it up) and its head. */
	private static final float[] SIT_LEG = {0, 0, 0, -84, -128, -138, -130, -115}, SIT_KNEE = {0, 8, 6, 24, 92, 110, 110, 100},
		SIT_ARM = {6, 20, 14, 42, 30, 10, -15, -35}, SIT_HEAD = {0, 28, 10, 25, 10, 8, 10, 10};
	/** When it swings round, and from when its legs go under it to where they are on one knee. */
	private static final float SWING_FROM = 0.46F, SWING_TO = 0.92F, UNDER_FROM = 0.66F;

	/** Whether {@code frame}'s body gets up by sitting up: a broad one off its back, and any GeckoLib one (rolling, the arm under it would go deep into the ground). */
	static boolean sits(Frame frame) {
		return frame.folds()[1] && frame.rise().rollTicks() > 0;
	}

	/** How far it is from lying to one knee, so (0-1; 1 from there on, and for anyone else). */
	private static float sat(Frame frame) {
		if (!sits(frame)) {
			return 1.0F;
		}
		int roll = frame.rise().rollTicks();
		return Mth.clamp(frame.age() / (roll + SAT * (frame.rise().ticks() - roll)), 0.0F, 1.0F);
	}

	// ===== anything else's scramble up ==================================================================================
	static final float[] OTHER_KEYS = {0.00F, 0.25F, 0.38F, 0.48F, 0.72F, 0.86F, 1.00F};
	/** How far up off its side (0 lying, 1 stood): a rock, sinking back, a scramble, over past upright, settled. */
	static final float[] OTHER_UP = {0, 0.12F, 0.02F, 0.10F, 0.80F, 1.05F, 1.00F};

	/** The local player's rise begun on their own client the moment their limp ends, ahead of the server's. */
	private static GetUp.@Nullable Rise local;
	/** The local stand-in is dropped if the server's rise hasn't come in this long (it said no). */
	private static final int LOCAL_WAIT = 6;
	/** When the local player last stood at once (game time), and how long a rise of theirs begun before it is passed over. */
	private static long stoodAt = Long.MIN_VALUE / 2;
	private static final int STAND_SKIP = 20;

	private RisePose() {
	}

	/** The local player's limp is over: they start up at once here, ahead of the server's word ({@link GetUp}). */
	public static void startLocal(Player player, boolean faceUp, float headYaw) {
		if (!player.isAlive() || player.isInWater() || player.isPassenger()) {
			local = null;
			return;
		}
		local = new GetUp.Rise(player.level().getGameTime(), true, faceUp, headYaw);
		// hoisted by limbs of their own, as the server will have it (GetUp.lifter)
		float[] lift = GetUp.lifter(player);
		if (lift != null) {
			local = local.lifted((int) lift[0], lift[1]);
		}
	}

	/** The local player's own stand-in rise hurried, as the server hurries theirs ({@link GetUp#hurry}). */
	public static void hurryLocal() {
		Player player = Minecraft.getInstance().player;
		if (local != null && player != null) {
			local = local.hurried(player.level().getGameTime());
		}
	}

	/**
	 * The local player picked how they get up ({@link GetUp#choose}): their own stand-in rise (or the server's, if theirs is
	 * gone) becomes that ground option here at once, as the server will have it. False if it's too late for that one.
	 */
	public static boolean chooseLocal(int option, float way) {
		Player player = Minecraft.getInstance().player;
		if (player == null) {
			return false;
		}
		GetUp.Rise rise = of(player);
		GetUp.Rise chosen = rise == null ? null : rise.choose(player.level().getGameTime(), option, way);
		if (chosen == null) {
			return false;
		}
		local = chosen;
		return true;
	}

	/** The local player's rise now, if it's a plain one they may still hurry or pick a ground option in. */
	static GetUp.@Nullable Rise localPlain() {
		Player player = Minecraft.getInstance().player;
		GetUp.Rise rise = player == null ? null : of(player);
		return rise == null || rise.chosen() ? null : rise;
	}

	/**
	 * The local player stood up at once for the dodge to take over ({@link GetUp#STAND}): no rise here, and the server's,
	 * if one comes or is still on them, isn't drawn either for a moment while its end comes through.
	 */
	public static void standLocal(Player player) {
		local = null;
		stoodAt = player.level().getGameTime();
	}

	/** How far (ticks) the server's clock may be ahead of this one's when its word of a rise comes. */
	private static final int AHEAD = 20;
	/** How long (ticks) the way it lay takes to go out of a rise, at the most, and the share of the rise that is at the most. */
	private static final float LAY_TICKS = 9.0F, LAY_SHARE = 0.3F;

	/** How high a player's hips are in these poses (blocks). */
	private static final float HIPS_AT = 0.75F;

	/** How far into {@code rise} {@code entity} is (ticks). */
	private static float age(GetUp.Rise rise, Entity entity, float partialTicks) {
		return Math.max(0.0F, entity.level().getGameTime() - rise.start() + partialTicks);
	}

	/** This frame of {@code rise}, {@code living} drawn at {@code x}, {@code y}, {@code z}. */
	private static Frame frame(GetUp.Rise rise, float age, LivingEntity living, float partialTicks, double x, double y, double z) {
		float scale = Math.max(living.getScale(), 0.01F);
		float height = living.getDimensions(Pose.STANDING).height() / scale;
		float width = living.getDimensions(Pose.STANDING).width() / scale;
		float bodyRot = Mth.rotLerp(partialTicks, living.yBodyRotO, living.yBodyRot);
		float lies = 1.0F - smooth(age / Math.min(LAY_TICKS, LAY_SHARE * rise.ticks()));
		// (a beast goes on from where it lay for as long as its feet aren't down)
		boolean from = rise.person() ? lies > 0.0F : age < BeastRise.STANDS * rise.ticks();
		RagdollPose lay = !from ? null : ClientRagdolls.lay(living.getId(), age, partialTicks, x, y, z);
		if (lay != null && !rise.person()) {
			// (its tail and the like as they hung, not swinging on)
			lay.loosen(LooseParts.motion(living), -1.0F, false, scale);
		}
		SteadyLimbs steady = ClientRagdolls.steady(living.getId());
		float size = Mth.clamp(height / 1.8F, 0.5F, 1.8F);
		boolean geo = rise.person() && steady != null && steady.hips > 0.0F && GeoBalance.pixel(living) > 0.0;
		if (geo) {
			// (a GeckoLib one is turned about its own hips, as high as those are: its model is any shape)
			size = steady.hips / HIPS_AT;
		}
		return new Frame(rise, age, size, bodyRot, width, height, living.tickCount + partialTicks,
			scale, lay, lay == null ? 0.0F : lies, new Quaternionf[] {Scratch.turn(), Scratch.turn()}, new BeastRise[1],
			steady, ClientRagdolls.clock() + partialTicks, new boolean[] {false, geo || steady != null && steady.broad});
	}

	/** The rise {@code entity} is in now: the server's, or the local player's own stand-in. */
	static GetUp.@Nullable Rise of(Entity entity) {
		GetUp.Rise rise = GetUp.of(entity);
		if (rise == null) {
			GetUp.Rise soon = entity.getAttached(GetUp.RISE);
			long ahead = soon == null ? 0L : soon.start() - entity.level().getGameTime();
			if (ahead > 0L && ahead <= AHEAD) {
				// the server's clock is a little ahead of this one's: begun there, so begun here, not stood up till it has caught up
				rise = soon;
			}
		}
		if (entity != Minecraft.getInstance().player) {
			return rise;
		}
		long now = entity.level().getGameTime();
		if (rise != null && now - stoodAt <= STAND_SKIP && rise.start() <= stoodAt + LOCAL_WAIT) {
			// stood at once for a dodge: the server's rise is ending (or never begins), not drawn meanwhile
			return null;
		}
		if (local == null) {
			return rise;
		}
		long age = entity.level().getGameTime() - local.start();
		if (rise != null && (rise.lift() != local.lift() || rise.chosen() != local.chosen()) && !local.chosen()) {
			// the server has them up another way (limbs here but not there, or the other way round): theirs is drawn
			local = null;
			return rise;
		}
		if (age < 0 || age >= local.ticks() || rise == null && age > LOCAL_WAIT) {
			// over, or the server never started one (something else has them)
			local = null;
			return rise;
		}
		// begun here a moment before the server's, kept to the end so it doesn't jump back
		return local;
	}

	/** Something else has the body: crawling or lying (another mod's hold), sleeping, riding. */
	private static boolean held(Entity entity, float age) {
		if (entity.isPassenger() || entity instanceof LivingEntity living && living.isSleeping()) {
			return true;
		}
		return age > 3.0F && entity instanceof Player && entity.getPose() == Pose.SWIMMING;
	}

	/** Whether the local player is getting up now (they don't steer). */
	public static boolean holdsLocal() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && of(player) != null;
	}

	/** The rise each body in sight is in. */
	private static final Map<Entity, GetUp.Rise> RISES = new WeakHashMap<>();

	/** Once a body's render state is filled in: its rise this frame, if it's getting up. */
	public static void extract(Entity entity, EntityRenderState state, float partialTicks) {
		GetUp.Rise rise = entity instanceof LivingEntity ? of(entity) : null;
		if (rise != null) {
			RISES.put(entity, rise);
		} else if (!RISES.isEmpty() && entity instanceof LivingEntity living) {
			// (killed as it got up, it's still drawn so until its corpse comes)
			rise = living.isDeadOrDying() ? RISES.get(entity) : null;
			if (rise == null) {
				RISES.remove(entity);
			}
		}
		float age = rise == null ? 0.0F : age(rise, entity, partialTicks);
		if (rise == null || age >= rise.ticks() || held(entity, age)) {
			BalanceDraw.clear(state, KEY);
			return;
		}
		state.setData(KEY, frame(rise, age, (LivingEntity) entity, partialTicks, state.x, state.y, state.z));
	}

	// ===== the whole body =================================================================================================

	/**
	 * After a living renderer has turned the body to face its way (the stack at the feet, facing -z): turned to face the
	 * way the rise does and laid out along the ground as far as the rise has it. Nothing if it isn't rising.
	 */
	public static void rotate(@Nullable Frame frame, PoseStack poseStack, float bodyRot) {
		if (frame == null) {
			return;
		}
		int used = Scratch.open();
		try {
			poseStack.rotate(Axis.YP.rotationDegrees(bodyRot - yaw(frame)));
			poseStack.mulPose(body(frame));
		} finally {
			Scratch.close(used);
		}
	}

	/** How far (blocks) a GeckoLib person getting up is lifted for its trunk to be on the ground, not in it, before the rest of it is seen to ({@link GeoGround}). */
	public static float seat(Frame frame) {
		float[] trunk = frame.steady() == null || !frame.rise().person() || frame.rise().chosen() || frame.rise().hoisted() ? null : frame.steady().trunk;
		if (trunk == null) {
			return 0.0F;
		}
		int used = Scratch.open();
		try {
			Matrix4f m = body(frame);
			float low = m.m31() + m.m01() * trunk[0] + m.m11() * trunk[1] + m.m21() * trunk[2]
				- Math.abs(m.m01()) * trunk[3] - Math.abs(m.m11()) * trunk[4] - Math.abs(m.m21()) * trunk[5];
			return Math.max(0.0F, -low) * (1.0F - frame.lies());
		} finally {
			Scratch.close(used);
		}
	}

	/** In place of a player renderer's whole turn (which would add the swimming tilt): the turn, then the rise. */
	public static void place(Frame frame, PoseStack poseStack) {
		int used = Scratch.open();
		try {
			poseStack.rotate(Axis.YP.rotationDegrees(180.0F - yaw(frame)));
			poseStack.mulPose(body(frame));
		} finally {
			Scratch.close(used);
		}
	}

	/** The way the body faces this frame (a Minecraft yaw): its head's, turning to its own as it stands. */
	static float yaw(Frame frame) {
		if (frame.rise().chosen()) {
			return OptionPose.yaw(frame);
		}
		if (frame.rise().hoisted()) {
			return HoistPose.yaw(frame);
		}
		if (!frame.rise().person()) {
			return BeastRise.yaw(frame);
		}
		float turn = smooth((frame.up() - TURN_FROM) / (1.0F - TURN_FROM));
		return frame.rise().yaw() + Mth.wrapDegrees(frame.bodyRot() - frame.rise().yaw()) * turn;
	}

	/**
	 * Right before {@link #rotate} or {@link #place}: a person set down, or lifted, so that the lowest of its model's parts
	 * is on the ground as the rise has them (see {@link RiseFloor}). Of how it lay before, and of its own animation once it's
	 * up, nothing is moved: those have the ground already. On the way out of how it lay, its lowest goes evenly from where
	 * that was to the ground.
	 */
	public static void ground(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, Frame frame, PoseStack poseStack) {
		int used = Scratch.open();
		try {
			grounded(renderer, state, frame, poseStack);
		} finally {
			RiseFloor.worn = null;
			Scratch.close(used);
		}
	}

	private static void grounded(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, Frame frame, PoseStack poseStack) {
		Model<?> model = renderer.getModel();
		if (frame.rise().chosen() || frame.rise().hoisted() || PackRig.of(model)) {
			return;
		}
		ModelPart root = model.root();
		if (!frame.rise().person()) {
			frame.beast()[0] = BeastRise.of(root, frame, pixel(renderer, state, root), BeastRise.hindFirst(state));
			return;
		}
		// (some people are drawn smaller by their renderer, others by their model's own root)
		poseStack.translate(0.0F, lift(root, frame, pixel(renderer, state, root)), 0.0F);
	}

	/** How far (blocks) the person under {@code root} is lifted, or set down, for that; {@code pixel}: a model pixel as drawn. */
	static float lift(ModelPart root, Frame frame, float pixel) {
		float mine = legs(frame);
		if (mine <= 0.0F) {
			return 0.0F;
		}
		root = RiseFloor.top(root);
		if (!root.hasChild("body") || RiseFloor.part(root, "right_leg") == null || RiseFloor.part(root, "left_leg") == null) {
			float low = RiseFloor.whole(root, body(frame), pixel), was = frame.lay() == null ? 0.0F : RiseFloor.whole(root, body(first(frame), 1.0F), pixel) * frame.lies();
			return low < 10.0F ? (was - low) * mine : 0.0F;
		}
		float[] turns = Scratch.floats(15), bends = Scratch.floats(4);
		limbs(frame, root, turns, bends);
		boolean lay = frame.lay() != null && frame.lay().shape == com.jaymoskitchen.ragdoll.RagdollRig.Shape.HUMANOID;
		if (lay) {
			frame.lay().settle(root);
		}
		Quaternionf[] limbs = Scratch.five(), lain = Scratch.five();
		float[] firsts = lay ? firsts(frame, root) : null;
		float[] folds = Scratch.floats(4);
		for (int i = 0; i < 5; i++) {
			limbs[i] = turn(turns, i);
			if (lay) {
				lain[i] = frame.lay().turn(i);
				limbs[i] = limb(frame, i, turns, firsts);
			}
			if (i > 0) {
				folds[i - 1] = lay && LimbFolds.works() ? frame.lay().fold(i) : 0.0F;
				bends[i - 1] = bend(frame, bends, i - 1);
			}
		}
		// (what it wears is under it for as long as it's low, not only while it still comes out of how it lay)
		WornBulk.Body worn = frame.steady() == null ? null : WornBulk.of(frame.steady(), null, frame.now(), true, root);
		float plated = plated(frame.up());
		RiseFloor.worn = plated > 0.0F ? worn : null;
		Matrix4f body = body(frame);
		arms(root, frame, body, limbs, bends, pixel);
		float low = lowest(root, body, limbs, bends, pixel, worn, plated);
		float was = lay ? lowest(root, body(first(frame), 1.0F), lain, folds, pixel, worn, plated) * frame.lies() : 0.0F;
		return low < 10.0F ? (was - low) * mine : 0.0F;
	}

	/** From the foot planted to the other one down beside it (shares of the rise) a body comes off what it wears: standing, it's on its bare soles. */
	static final float PLATE_FROM = 0.73F, PLATE_TO = 0.895F;

	/** An arm deeper than this in the trunk or the head (pixels) is on its way through. */
	private static final float THROUGH = 0.5F;
	/** How far an arm under it lifts a body that gets up (pixels). */
	private static final float ARM_GIVES = 2.0F;
	/** And one that props itself up as it sits, on hands set down beside it (a golem's arms reach well below its seat). */
	private static final float HAND_GIVES = 0.3F;

	/** {@link RiseFloor#lowest} with {@code plated} of what's {@code worn}, and no lower for that than {@link WornBulk#GIVES}: a wide sleeve doesn't hold a body up. */
	static float lowest(ModelPart root, Matrix4f body, Quaternionf[] limbs, float[] bends, float pixel, WornBulk.@Nullable Body worn, float plated) {
		RiseFloor.worn = null;
		float bare = RiseFloor.lowest(root, body, limbs, bends, pixel, BalanceDraw.ORIGIN);
		if (worn == null || plated <= 0.0F) {
			return bare;
		}
		RiseFloor.worn = worn;
		float low = RiseFloor.lowest(root, body, limbs, bends, pixel, BalanceDraw.ORIGIN);
		return bare - Math.min(bare - low, WornBulk.GIVES * pixel) * plated;
	}

	/** The lowest of all but the arms: what a body lies or kneels on. */
	private static float firm(ModelPart root, Matrix4f body, Quaternionf[] limbs, float[] bends, float pixel) {
		return Math.min(RiseFloor.lowest(root, body, limbs, bends, pixel, BalanceDraw.ORIGIN, 3, 6), RiseFloor.lowest(root, body, limbs, bends, pixel, BalanceDraw.ORIGIN, 0, 1));
	}

	/** How much of what it wears is under a body that's {@code up} that far (1 all of it). */
	static float plated(float up) {
		return 1.0F - smooth((up - PLATE_FROM) / (PLATE_TO - PLATE_FROM));
	}

	/** A pixel of the model under {@code root} as {@code renderer} draws it (blocks, before the entity's own scale). */
	private static float pixel(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, ModelPart root) {
		PoseStack size = new PoseStack();
		((LivingEntityRendererInvoker) renderer).jaymoskitchen$scale(state, size);
		return size.last().pose().getScale(Scratch.vec()).y() * root.getInitialPose().yScale() / 16.0F;
	}

	/** An arm is raised out of the ground once it moves, and until the way it lay is nearly gone (a share of it), and no further than this (radians). */
	private static final float RAISES = 4.0F, RAISE_MOST = 1.2F, REACH_MOST = 1.6F;

	/** The arms ({@code limbs} 1 and 2) set right for this frame, and that kept in {@link Frame#raised}: out of the ground, then out of the head and the trunk. */
	static void arms(ModelPart root, Frame frame, Matrix4f body, Quaternionf[] limbs, float[] bends, float pixel) {
		Quaternionf right = Scratch.turn(limbs[1]).conjugate(), left = Scratch.turn(limbs[2]).conjugate();
		if (frame.lay() != null && frame.lay().shape == com.jaymoskitchen.ragdoll.RagdollRig.Shape.HUMANOID) {
			raise(root, frame, body, limbs, bends, pixel);
		}
		// (and one that reaches further down than the knees and the trunk do goes out along the ground, all through the rise)
		float firm = firm(root, body, limbs, bends, pixel) - (sat(frame) < 1.0F ? HAND_GIVES : ARM_GIVES) * pixel, share = Math.min(1.0F, (1.0F - frame.lies()) * RAISES);
		for (int i = 1; i < 3; i++) {
			RiseFloor.raise(root, body, limbs, bends, pixel, BalanceDraw.ORIGIN, i, firm, REACH_MOST, share, false);
		}
		Vector3f up = body.getNormalizedRotation(Scratch.turn()).transformInverse(Scratch.vec(0.0F, 1.0F, 0.0F)).mul(-1.0F, -1.0F, 1.0F);
		Apart.push(root, limbs, bends, up, false);
		for (int i = 1; i < 3 && frame.steady() != null && frame.rise().person(); i++) {
			// (rolling over fast, one that lay under the body would be through it and out on the other side at once)
			frame.steady().arm(i, limbs[i], frame.now());
		}
		if (frame.steady() != null && frame.rise().person() && Apart.push(root, limbs, bends, up, false)) {
			frame.steady().onward(1, limbs[1]);
			frame.steady().onward(2, limbs[2]);
			for (int i = 1; i < 3; i++) {
				// (still in it, with the body between it and where it's to go: it goes round by the side)
				float in = Apart.in(root, limbs, bends, i);
				if (in > THROUGH) {
					Quaternionf straight = Scratch.turn(limbs[i]);
					frame.steady().onward(i, limbs[i].rotationZ(i == 1 ? Mth.HALF_PI : -Mth.HALF_PI));
					if (Apart.in(root, limbs, bends, i) >= in) {
						frame.steady().onward(i, limbs[i].set(straight));
					}
				}
			}
		}
		frame.raised()[0].set(right.premul(limbs[1]));
		frame.raised()[1].set(left.premul(limbs[2]));
	}

	/**
	 * On the way from where they lay to where the rise wants them, the arms can go through the ground. They're raised onto it
	 * so that they slide over it, instead of the whole body being lifted off it.
	 */
	private static void raise(ModelPart root, Frame frame, Matrix4f body, Quaternionf[] limbs, float[] bends, float pixel) {
		float rest = firm(root, body, limbs, bends, pixel);
		float share = Math.min(1.0F, Math.min(frame.lies(), 1.0F - frame.lies()) * RAISES);
		for (int i = 1; i < 3; i++) {
			RiseFloor.raise(root, body, limbs, bends, pixel, BalanceDraw.ORIGIN, i, rest, RAISE_MOST, share, false);
		}
	}

	/** How far the rise has the limbs: all of it, then less and less as the model's own animation takes them back at the end. */
	static float mine(Frame frame) {
		return 1.0F - smooth((frame.up() - HAND_BACK) / (1.0F - HAND_BACK));
	}

	/** How far the arms have gone back to how its own animation has them. */
	static float back(Frame frame) {
		return 1.0F - mine(frame);
	}

	/** The same of the legs, and of the ground under them. */
	private static float legs(Frame frame) {
		return 1.0F - smooth((frame.up() - LEGS_BACK) / (1.0F - LEGS_BACK));
	}

	/** Limb {@code i}'s fold (arms, then legs) as drawn: the rise's own ({@code bends}) out of how it lay. */
	private static float bend(Frame frame, float[] bends, int i) {
		float lay = frame.lay() == null ? 0.0F : frame.lay().shape == com.jaymoskitchen.ragdoll.RagdollRig.Shape.HUMANOID ? frame.lay().fold(i + 1) : 0.0F;
		float mine = i < 2 ? mine(frame) : legs(frame), own = i < 2 && frame.folds()[0] ? BalanceDraw.TUCKED : 0.0F;
		return LimbFolds.works() ? Mth.lerp(frame.lies(), Mth.lerp(mine, own, bends[i]), lay) : 0.0F;
	}

	/** How far the right or left elbow of a body getting up is drawn folded (radians), 0 if it isn't: what its hand holds goes with it. */
	static float elbow(EntityRenderState state, boolean right) {
		if (state.getData(KEY) == null) {
			return 0.0F;
		}
		int used = Scratch.open();
		try {
			return folded(state, right);
		} finally {
			Scratch.close(used);
		}
	}

	private static float folded(EntityRenderState state, boolean right) {
		Frame frame = state.getData(KEY);
		if (frame == null || !frame.rise().person()) {
			return 0.0F;
		}
		// (the rise itself bends no elbow: see #limbs)
		float bend = bend(frame, Scratch.floats(4), right ? 0 : 1);
		return Math.abs(bend) < 0.01F ? 0.0F : LimbFolds.elbow(bend);
	}

	/** Right before the model is drawn: the knees as the rise folds them, and what's left of the way the limbs lay. */
	public static void fold(Model<?> model, Object state) {
		if (!(state instanceof EntityRenderState render) || render.getData(KEY) == null) {
			return;
		}
		int used = Scratch.open();
		try {
			folds(model, state);
		} finally {
			Scratch.close(used);
		}
	}

	private static void folds(Model<?> model, Object state) {
		Frame frame = state instanceof EntityRenderState render ? render.getData(KEY) : null;
		if (frame != null && frame.beast()[0] != null && !PackRig.of(model)) {
			frame.beast()[0].fold(model.root());
			return;
		}
		if (frame == null || !frame.rise().person() || PackRig.of(model)) {
			return;
		}
		float[] bends = Scratch.floats(4);
		ModelPart root = RiseFloor.top(model.root());
		if (!frame.rise().chosen() && !frame.rise().hoisted()) {
			limbs(frame, root, Scratch.floats(15), bends);
		}
		for (int i = 0; i < 4; i++) {
			String name = LIMBS[i + 1];
			float bend = bend(frame, bends, i);
			if (i > 1) {
				RobeHem.bent(i - 2, Math.max(0.0F, bend));
			}
			ModelPart limb = RiseFloor.part(root, name);
			if (Math.abs(bend) < 0.01F || limb == null) {
				continue;
			}
			if (i < 2) {
				LimbFolds.elbow(limb, LimbFolds.elbow(bend));
			} else {
				LimbFolds.knee(limb, bend);
			}
		}
	}

	/** How far up in front arms folded on the chest are held (radians), as the game's own illagers have them. */
	private static final float FOLDED_ARMS = -0.75F;
	private static final String[] LIMBS = {"head", "right_arm", "left_arm", "right_leg", "left_leg"};

	/** The body's move off the stood pose (at the feet, facing -z, y up), out of the way it lay. */
	static Matrix4f body(Frame frame) {
		BeastRise beast = frame.beast()[0];
		return beast != null ? Scratch.mat(beast.body) : body(frame, frame.lies());
	}

	/** As above, {@code lies} (0 to 1) of the way it lay still in it. */
	private static Matrix4f body(Frame frame, float lies) {
		Matrix4f own = own(frame);
		if (frame.lay() == null) {
			return own;
		}
		Matrix4f lay = seen(frame);
		// from the one to the other about the hips
		Vector3f hips = Scratch.vec(0.0F, 0.72F * frame.size(), 0.0F);
		Vector3f at = own.transformPosition(Scratch.vec(hips)).lerp(lay.transformPosition(Scratch.vec(hips)), lies);
		Quaternionf way = out(own.getNormalizedRotation(Scratch.turn()), own(first(frame)).getNormalizedRotation(Scratch.turn()),
			lay.getNormalizedRotation(Scratch.turn()), lies);
		return Scratch.mat().translation(at).rotate(way).translate(-hips.x, -hips.y, -hips.z);
	}

	/** How the ragdoll it rises from had the body, as {@link #body} has it: seen from the way the rise faces. */
	static Matrix4f seen(Frame frame) {
		float turn = (180.0F - yaw(frame)) * Mth.DEG_TO_RAD;
		float scale = Math.max(frame.scale(), 0.01F);
		Matrix4f lay = Scratch.mat(frame.lay().body);
		lay.setTranslation(lay.m30() / scale, lay.m31() / scale, lay.m32() / scale);
		return Scratch.mat().rotationY(-turn).mul(lay).rotateY(Mth.PI);
	}

	/** The first frame of the rise {@code frame} is of. */
	private static Frame first(Frame frame) {
		return new Frame(frame.rise(), 0.0F, frame.size(), frame.bodyRot(), frame.width(), frame.height(), frame.ageInTicks() - frame.age(), frame.scale(),
			frame.lay(), frame.lies(), frame.raised(), new BeastRise[1], frame.rise().person() ? null : frame.steady(), 0.0, new boolean[] {false, frame.folds()[1]});
	}

	/** The turns a plain rise has its limbs in in its first frame, as {@link #limbs} gives them; null for any other rise. */
	private static float @Nullable [] firsts(Frame frame, ModelPart root) {
		if (!frame.rise().person() || frame.rise().chosen() || frame.rise().hoisted()) {
			return null;
		}
		float[] turns = Scratch.floats(15);
		limbs(first(frame), root, turns, Scratch.floats(4));
		return turns;
	}

	/**
	 * A plain rise's limbs for a GeckoLib body: the turn of each (head, arms, legs) in {@code out}, out of how it lay, and how far each
	 * knee is folded in {@code knees}. A leg that has none ({@code shins}) points straight at its foot.
	 */
	static void bones(Frame frame, boolean[] shins, Quaternionf[] out, float[] knees) {
		float[] turns = Scratch.floats(15), bends = Scratch.floats(4), firsts = Scratch.floats(15), none = Scratch.floats(4);
		limbs(frame, null, turns, bends);
		boolean lay = frame.lay() != null && frame.lay().shape == RagdollRig.Shape.HUMANOID;
		if (lay) {
			limbs(first(frame), null, firsts, none);
		}
		for (int i = 0; i < 5; i++) {
			if (i > 2) {
				knees[i - 3] = shins[i - 3] ? bends[i - 1] * (1.0F - frame.lies()) : 0.0F;
				turns[i * 3] += shins[i - 3] ? 0.0F : bends[i - 1] * 0.5F;
			}
			out[i].set(lay ? limb(frame, i, turns, firsts, frame.lay().whole(i)) : turn(turns, i));
		}
	}

	/** Limb {@code i} of a plain rise: its own turn ({@code turns}) with what's left of the way it lay still in it. */
	private static Quaternionf limb(Frame frame, int i, float[] turns, float[] firsts) {
		return limb(frame, i, turns, firsts, frame.lay().turn(i));
	}

	private static Quaternionf limb(Frame frame, int i, float[] turns, float[] firsts, Quaternionf lay) {
		if (i == 1 || i == 2) {
			return arm(i == 1 ? 1.0F : -1.0F, turns[i * 3], turns[i * 3 + 2], firsts[i * 3], firsts[i * 3 + 2], frame.rise().faceUp(), lay, frame.lies());
		}
		return out(turn(turns, i), turn(firsts, i), lay, frame.lies());
	}

	private static Quaternionf turn(float[] turns, int i) {
		return Scratch.turn().rotationZYX(turns[i * 3 + 2], turns[i * 3 + 1], turns[i * 3]);
	}

	/**
	 * {@link #out} for an arm ({@code side} 1 the right, -1 the left; {@code x}, {@code z} its own turn, {@code firstX},
	 * {@code firstZ} the one it began with): from where it lay it sweeps out past its side along the ground, as a body lying
	 * there would move it, never down through it. On its belly a rise begins with the arms ahead, and those are counted as
	 * swept there past the side too.
	 */
	private static Quaternionf arm(float side, float x, float z, float firstX, float firstZ, boolean faceUp, Quaternionf lay, float lies) {
		Vector3f along = lay.transform(Scratch.vec(0.0F, 1.0F, 0.0F));
		// how far out past the side it lay, how far off the ground, and its turn about its own length
		float out = side * (float) Math.atan2(-along.x, along.y), off = (float) Math.asin(Mth.clamp(along.z, -1.0F, 1.0F));
		float twist = (float) Math.atan2(-lay.transform(Scratch.vec(1.0F, 0.0F, 0.0F)).z, lay.transform(Scratch.vec(0.0F, 0.0F, 1.0F)).z);
		if (out < ACROSS) {
			out += Mth.TWO_PI;
		}
		float ahead = faceUp ? 0.0F : Mth.PI;
		out -= side * firstZ + ahead;
		off -= faceUp ? firstX : -Mth.PI - firstX;
		twist = wrap(twist - ahead);
		return Scratch.turn().rotationZ(side * (side * z + ahead + out * lies)).rotateX((faceUp ? x : -Mth.PI - x) + off * lies).rotateY(ahead + twist * lies);
	}

	/** An arm that lay further across the chest than this (radians) went over the head. */
	private static final float ACROSS = -2.0F;

	private static float wrap(float angle) {
		return angle - Mth.TWO_PI * Math.round(angle / Mth.TWO_PI);
	}

	/**
	 * {@code turn}, with {@code lies} (0 to 1) of the way it lay ({@code lay}) still in it: as far off it as that was off the
	 * turn the rise began with ({@code first}), less and less. Going straight from the one to the other instead, the shorter way
	 * round can change as the rise moves on, and an arm would flip over in one frame.
	 */
	static Quaternionf out(Quaternionf turn, Quaternionf first, Quaternionf lay, float lies) {
		Quaternionf off = Scratch.turn(lay).mul(Scratch.turn(first).conjugate());
		return Scratch.turn().slerp(off, lies).mul(turn);
	}

	private static Matrix4f own(Frame frame) {
		if (frame.rise().chosen()) {
			return OptionPose.body(frame);
		}
		if (frame.rise().hoisted()) {
			return HoistPose.body(frame);
		}
		Matrix4f m = Scratch.mat();
		if (!frame.rise().person()) {
			float up = curve(OTHER_KEYS, OTHER_UP, frame.age() / frame.rise().ticks());
			// (a flat one lay on its belly: it doesn't come up off its side)
			float lying = RagdollRig.flat(frame.width(), frame.height()) ? 0.0F : 1.0F - up;
			float side = frame.rise().faceUp() ? 1.0F : -1.0F;
			if (frame.steady() != null) {
				// (the side that's up as it's drawn: told the other, it would roll right round)
				side = frame.steady().side(frame.rise().start(), frame.lay() == null ? 0.0F
					: frame.lay().body.transformDirection(Scratch.vec(1.0F, 0.0F, 0.0F)).y * -1.0F, side);
			}
			// on its side about its length, its middle raised clear of the ground, coming up over onto its feet
			m.translate(side * frame.height() * 0.5F * Math.max(0.0F, lying), frame.width() * 0.45F * Math.max(0.0F, lying), 0.0F);
			m.rotateZ(side * 90.0F * lying * Mth.DEG_TO_RAD);
			return m;
		}
		float k = frame.size();
		float t = frame.up();
		float torso = curve(KEYS, TORSO, t);
		float hipY = curve(KEYS, HIP_HEIGHT, t);
		float hipZ = curve(KEYS, HIP_BACK, t);
		float flip = 0.0F;
		if (frame.rise().rollTicks() > 0 && frame.roll() < 1.0F) {
			// still on its back, rolling over onto its belly about its length, up on its side half way
			float roll = rolled(frame.roll());
			flip = 180.0F * (1.0F - roll);
			hipY += ROLL_LIFT * Mth.sin(Mth.PI * Mth.clamp(roll, 0.0F, 1.0F));
		}
		float sat = sat(frame);
		if (sat < 1.0F) {
			m.translate(0.0F, curve(KEYS, HIP_HEIGHT, SAT * sat * sat) * k, curve(KEYS, HIP_BACK, SAT) * k);
			m.rotateY(Mth.PI * (1.0F - smooth((sat - SWING_FROM) / (SWING_TO - SWING_FROM))));
			m.rotateX(-(90.0F - curve(SIT_KEYS, SIT_TORSO, sat)) * Mth.DEG_TO_RAD);
			m.translate(0.0F, -0.75F * k, 0.0F);
			return m;
		}
		m.translate(0.0F, hipY * k, hipZ * k);
		float sway = sway(t);
		if (sway != 0.0F) {
			m.rotateZ(sway * SWAY * Mth.DEG_TO_RAD);
		}
		m.rotateX(-(90.0F - torso) * Mth.DEG_TO_RAD);
		if (flip != 0.0F) {
			m.rotateY(flip * Mth.DEG_TO_RAD);
		}
		m.translate(0.0F, -0.75F * k, 0.0F);
		return m;
	}

	/** How far over onto the belly (0 on the back, 1 over): a strain onto the side, then the flop, and a little bounce. */
	static float rolled(float r) {
		if (r < ROLL_STRAIN) {
			return ROLL_ROCK * smooth(r / ROLL_STRAIN);
		}
		if (r < ROLL_FLOP) {
			float x = (r - ROLL_STRAIN) / (ROLL_FLOP - ROLL_STRAIN);
			return ROLL_ROCK + (1.0F - ROLL_ROCK) * smooth(x);
		}
		float x = (r - ROLL_FLOP) / (1.0F - ROLL_FLOP);
		return 1.0F + 0.05F * Mth.sin(Mth.PI * x);
	}

	/** Finding the balance once up (-1 to 1, dying away), 0 before. */
	static float sway(float t) {
		if (t <= SWAY_FROM) {
			return 0.0F;
		}
		float x = (t - SWAY_FROM) / (1.0F - SWAY_FROM);
		return Mth.sin(x * Mth.TWO_PI * SWAY_TURNS) * (1.0F - x);
	}

	// ===== the limbs ======================================================================================================

	/** After the model has animated and every other pose has been set: the limbs where the rise has them. */
	public static void apply(Model<?> model, Object state) {
		if (com.jaymoskitchen.client.ragdoll.PackRig.of(model)) {
			// a resource pack's own rig (Fresh Animations' wolf, golem...): its parts aren't vanilla's (see PackRig)
			return;
		}
		if (!(state instanceof EntityRenderState render)) {
			return;
		}
		Frame frame = render.getData(KEY);
		if (frame != null) {
			apply(model.root(), frame);
		}
	}

	static void apply(ModelPart root, Frame frame) {
		int used = Scratch.open();
		try {
			applied(root, frame);
		} finally {
			Scratch.close(used);
		}
	}

	private static void applied(ModelPart root, Frame frame) {
		root = frame.rise().person() ? RiseFloor.top(root) : root;
		if (frame.beast()[0] != null) {
			frame.beast()[0].apply(root, frame);
			return;
		}
		if (frame.rise().person()) {
			boolean folded = legs(frame) > 0.0F && Tuck.opens(root, tuck(frame)), plain = !frame.rise().chosen() && !frame.rise().hoisted();
			frame.folds()[0] = folded && plain;
			if (folded && !plain) {
				// (folded again once it's up: the arms come up to where they are then)
				for (int i = 1; i < 3; i++) {
					RiseFloor.part(root, LIMBS[i]).setRotation(FOLDED_ARMS, 0.0F, 0.0F);
				}
			}
			limbs(root, frame);
			if (frame.folds()[0]) {
				fold(root, frame);
			}
			for (int i = 1; i < 3 && frame.lay() == null; i++) {
				if (RiseFloor.part(root, LIMBS[i]) != null) {
					ModelPart arm = RiseFloor.part(root, LIMBS[i]);
					BalanceDraw.turn(arm, BalanceDraw.turn(arm).premul(Scratch.turn().slerp(frame.raised()[i - 1], mine(frame))));
				}
			}
		}
		if (frame.lay() != null) {
			float[] firsts = frame.lay().shape == com.jaymoskitchen.ragdoll.RagdollRig.Shape.HUMANOID ? firsts(frame, root) : null;
			if (firsts == null) {
				var hung = frame.lay().hung(root);
				frame.lay().lay(root, frame.lies());
				hung.forEach((part, turn) -> BalanceDraw.turn(part, BalanceDraw.turn(part).slerp(turn, frame.lies())));
				return;
			}
			frame.lay().settle(root);
			float[] turns = Scratch.floats(15);
			limbs(frame, root, turns, Scratch.floats(4));
			for (int i = 0; i < 5; i++) {
				if (RiseFloor.part(root, LIMBS[i]) != null) {
					Quaternionf turn = limb(frame, i, turns, firsts);
					BalanceDraw.turn(RiseFloor.part(root, LIMBS[i]), i == 1 || i == 2 ? turn.premul(frame.raised()[i - 1]) : turn);
				}
			}
			for (int i = 3; i < 5 && frame.rise().person() && mine(frame) > 0.0F; i++) {
				if (RiseFloor.part(root, LIMBS[i]) != null) {
					ModelPart leg = RiseFloor.part(root, LIMBS[i]);
					leg.y += Apart.down(root, i, BalanceDraw.turn(leg)) * frame.lies();
				}
			}
		}
		if (frame.rise().person()) {
			Apart.hem(root, legs(frame));
		}
		if (frame.rise().person() && mine(frame) > 0.0F) {
			// (an arm that is set against the ground or held up before it has its shoulder in the trunk as much as one that lies there)
			Vector3f up = body(frame).getNormalizedRotation(Scratch.turn()).transformInverse(Scratch.vec(0.0F, 1.0F, 0.0F)).mul(-1.0F, -1.0F, 1.0F);
			for (int i = 1; i < 3; i++) {
				if (RiseFloor.part(root, LIMBS[i]) != null) {
					ModelPart arm = RiseFloor.part(root, LIMBS[i]);
					arm.x += (i == 1 ? -1.0F : 1.0F) * Apart.out(root, i, BalanceDraw.turn(arm), up, null) * mine(frame);
				}
			}
		}
	}

	private static @Nullable Tuck tuck(Frame frame) {
		return frame.steady() == null ? null : frame.steady().tuck;
	}

	/** The arms of one that folds them on its chest once it's up: they go there as the rise lets go of them. */
	private static void fold(ModelPart root, Frame frame) {
		float mine = mine(frame);
		float[] turns = Scratch.floats(15);
		limbs(frame, root, turns, Scratch.floats(4));
		for (int i = 1; i < 3; i++) {
			ModelPart arm = root.getChild(LIMBS[i]);
			Vector3f rest = BalanceDraw.home(arm, false), at = Scratch.vec();
			Quaternionf turn = Scratch.turn();
			Tuck.of(root, i == 1, tuck(frame), at, turn);
			at.lerp(rest, mine);
			arm.setPos(at.x, at.y, at.z);
			BalanceDraw.turn(arm, turn.slerp(turn(turns, i), mine));
		}
	}

	private static void limbs(ModelPart root, Frame frame) {
		if (frame.rise().chosen()) {
			OptionPose.apply(root, frame);
			return;
		}
		if (frame.rise().hoisted()) {
			HoistPose.apply(root, frame);
			return;
		}
		// the model's own animation takes the limbs back at the end
		float mine = mine(frame), legs = legs(frame);
		if (legs <= 0.0F) {
			return;
		}
		float[] turns = Scratch.floats(15);
		limbs(frame, root, turns, Scratch.floats(4));
		set(root, "body", 0.0F, 0.0F, 0.0F, mine);
		for (int i = 0; i < 5; i++) {
			set(root, LIMBS[i], turns[i * 3], turns[i * 3 + 1], turns[i * 3 + 2], i < 3 ? mine : legs);
		}
	}

	/** A plain rise's limbs this frame: {@code turns}, each of {@link #LIMBS}'s x, y and z (radians), and {@code bends}, the arms' and legs' folds. */
	private static void limbs(Frame frame, @Nullable ModelPart root, float[] turns, float[] bends) {
		float sat = sat(frame);
		limbs(frame, root, turns, bends, sat < 1.0F ? SAT : frame.up(), sat < 1.0F ? 1.0F : frame.roll());
		if (sat >= 1.0F) {
			return;
		}
		// (sat up, and from there onto one knee)
		float under = smooth((sat - UNDER_FROM) / (1.0F - UNDER_FROM)), arm = deg(curve(SIT_KEYS, SIT_ARM, sat)), leg = deg(curve(SIT_KEYS, SIT_LEG, sat)),
			knee = deg(curve(SIT_KEYS, SIT_KNEE, sat));
		turns[0] = Mth.lerp(under, deg(curve(SIT_KEYS, SIT_HEAD, sat)), turns[0]);
		turns[1] *= under;
		for (int i = 0; i < 2; i++) {
			float side = i == 0 ? 1.0F : -1.0F;
			turns[3 + i * 3] = Mth.lerp(under, arm, turns[3 + i * 3]);
			turns[5 + i * 3] = Mth.lerp(under, side * 0.25F, turns[5 + i * 3]);
			turns[9 + i * 3] = Mth.lerp(under, leg, turns[9 + i * 3]);
			bends[2 + i] = Mth.lerp(under, knee, bends[2 + i]);
		}
	}

	private static void limbs(Frame frame, @Nullable ModelPart root, float[] turns, float[] bends, float t, float r) {
		float age = frame.ageInTicks();
		float strain = t < 0.55F || t > 0.72F && t < 0.86F ? STRAIN * Mth.sin(age * 2.3F) : 0.0F;
		float sway = sway(t);
		float rArm = deg(curve(KEYS, RIGHT_ARM, t)), lArm = deg(curve(KEYS, LEFT_ARM, t)), out = deg(curve(KEYS, ARM_OUT, t));
		float rLeg = deg(curve(KEYS, LEG, t)), lLeg = rLeg, head = deg(curve(KEYS, HEAD, t));
		float rLegZ = 0.05F, lLegZ = -0.05F, cheek = 0.0F;
		ModelPart face = root == null ? null : RiseFloor.part(root, "head");
		if (face != null && face.hasChild("nose")) {
			cheek = smooth(r) * (1.0F - smooth((t - CHEEK_TO) / (CHEEK_OFF - CHEEK_TO)));
			head *= 1.0F - cheek;
		}
		if (r < 1.0F) {
			// rolling over: the arms from at its sides to flung out ahead, the lower one first, the near knee drawn up to push the roll
			float reach = smooth(r);
			rArm = Mth.lerp(smooth(r * 1.4F), 0.1F, rArm);
			lArm = Mth.lerp(smooth(Math.max(0.0F, r * 1.3F - 0.3F)), 0.1F, lArm);
			out = Mth.lerp(reach, 0.25F, out) + 0.9F * Mth.sin(Mth.PI * r);
			lLeg = -0.7F * Mth.sin(Mth.PI * r);
			rLeg = 0.0F;
			// (the chin tucked in as it heaves off its back)
			head = 0.45F * Mth.sin(Mth.TWO_PI * r) * (1.0F - cheek);
		}
		if (sway != 0.0F) {
			// the body sways over its legs, which stay under it
			rLegZ -= deg(SWAY) * sway;
			lLegZ -= deg(SWAY) * sway;
		}
		turns[0] = head + strain * 0.5F - cheek * RagdollPose.CHIN;
		turns[1] = cheek * Mth.HALF_PI;
		turns[2] = -0.15F * sway;
		turns[3] = rArm + strain;
		// (turned about the way the body faces: an arm up past the head has to go the other way round to be out from it)
		turns[5] = out * Mth.cos(rArm);
		turns[6] = lArm - strain;
		turns[8] = -out * Mth.cos(lArm);
		turns[9] = rLeg;
		turns[11] = rLegZ;
		turns[12] = lLeg;
		turns[14] = lLegZ;
		bends[2] = bends[3] = Math.max(0.0F, deg(curve(KNEE_KEYS, KNEE, t)));
		if (t > FEET_FROM) {
			reach(t, 0, RIGHT_KEYS, RIGHT_FOOT, RIGHT_LIFT, turns, bends);
			reach(t, 1, LEFT_KEYS, LEFT_FOOT, LEFT_LIFT, turns, bends);
		}
	}

	/** A player's model: a pixel of it (blocks), its hips over its soles and half of a leg (pixels), half a leg's thickness. */
	private static final float PIXEL = 0.9375F / 16.0F, HIPS = 12.0F, HALF = 6.0F, THICK = 2.0F;

	/** Leg {@code side} (0 right, 1 left) turned and folded so that its foot is where {@code keys}, {@code back} and {@code lifts} have it. */
	private static void reach(float t, int side, float[] keys, float[] back, float[] lifts, float[] turns, float[] bends) {
		int i = 1;
		while (i < keys.length - 1 && keys[i] < t) {
			i++;
		}
		float x = Mth.clamp((t - keys[i - 1]) / (keys[i] - keys[i - 1]), 0.0F, 1.0F);
		float lean = deg(90.0F - curve(KEYS, TORSO, t)), off = HIPS - 0.75F / PIXEL;
		float over = curve(KEYS, HIP_HEIGHT, t) / PIXEL + off * Mth.cos(lean), behind = curve(KEYS, HIP_BACK, t) / PIXEL - off * Mth.sin(lean);
		// (off the ground before it goes, and there before it's down)
		float z = Mth.lerp(smooth((x - 0.04F) / 0.84F), back[i - 1], back[i]) - behind;
		float lift = lifts[i - 1] * Mth.sin(Mth.PI * x);
		if (i == keys.length - 1) {
			// (the last step ends with the leg straight: so near that, the knee's bend is as the root of the height)
			lift *= Mth.sin(Mth.PI * x);
		}
		float shin = 0.0F, knee = 0.0F, way = 0.0F;
		for (int n = 0; n < 4; n++) {
			// (a shin that leans stands on the edge of its foot; about so, or a straight leg would be taken for a bent one)
			float y = lift + THICK * Mth.sin(shin) * Mth.sin(shin) - over;
			knee = 2.0F * (float) Math.acos(Mth.clamp(Mth.sqrt(z * z + y * y) / (2.0F * HALF), 0.0F, 1.0F));
			way = (float) Math.atan2(z, -y);
			shin = way + knee * 0.5F;
		}
		float on = smooth((t - FEET_FROM) / (FEET_ON - FEET_FROM));
		turns[9 + side * 3] = Mth.lerp(on, turns[9 + side * 3], way - knee * 0.5F - lean);
		bends[2 + side] = Mth.lerp(on, bends[2 + side], knee);
	}

	static void set(ModelPart root, String name, float x, float y, float z, float mine) {
		set(RiseFloor.part(root, name), x, y, z, mine);
		if (name.equals("body")) {
			set(RiseFloor.upper(root), 0.0F, 0.0F, 0.0F, mine);
		}
	}

	private static void set(@Nullable ModelPart part, float x, float y, float z, float mine) {
		if (part == null) {
			return;
		}
		// a pose that bent the torso or moved a part (another mod's stances) is undone: the rise moves the whole body
		// (a body grown strong has its limbs further out than its model was made)
		Vector3f rest = BalanceDraw.home(part, false);
		part.x = Mth.lerp(mine, part.x, rest.x);
		part.y = Mth.lerp(mine, part.y, rest.y);
		part.z = Mth.lerp(mine, part.z, rest.z);
		part.xRot = Mth.lerp(mine, part.xRot, x);
		part.yRot = Mth.lerp(mine, part.yRot, y);
		part.zRot = Mth.lerp(mine, part.zRot, z);
	}

	// ===== for the limbs that hoist it ====================================================================================

	/**
	 * For Jaymo's Powers' limbs (tendrils, Octo arms, nanite legs) on a body getting up, by reflection: where the body is
	 * this frame, or null if it isn't getting up. In order: how far through the rise (0-1), its {@link GetUp.Rise#lift},
	 * its ground option ({@link GetUp#PLAIN} for the plain or hoisted rise), its age and length (ticks), the way it faces
	 * (a Minecraft yaw), its size against a player's, whether it lay face up (1) or not (0), then the body's move off the
	 * stood pose ({@link #body}: 16 values, column by column), at the feet, facing -z, y up, in blocks of an unscaled body.
	 */
	public static float @Nullable [] hoist(Entity entity, float partialTicks) {
		GetUp.Rise rise = entity instanceof LivingEntity ? of(entity) : null;
		float age = rise == null ? 0.0F : age(rise, entity, partialTicks);
		if (rise == null || age >= rise.ticks() || held(entity, age)) {
			return null;
		}
		Vec3 at = entity.getPosition(partialTicks);
		Frame frame = frame(rise, age, (LivingEntity) entity, partialTicks, at.x, at.y, at.z);
		float[] out = new float[8 + 16];
		out[0] = Mth.clamp(age / rise.ticks(), 0.0F, 1.0F);
		out[1] = rise.lift();
		out[2] = rise.chosen() ? rise.option() : GetUp.PLAIN;
		out[3] = age;
		out[4] = rise.ticks();
		out[5] = yaw(frame);
		out[6] = frame.size();
		out[7] = rise.faceUp() ? 1.0F : 0.0F;
		body(frame).get(out, 8);
		return out;
	}

	// ===== first person ===================================================================================================

	/**
	 * The local player's eyes while they get up, in first person (the view rides up with the head), or null. {@code standing}
	 * is where the game would put them stood up.
	 */
	public static @Nullable Vec3 eye(Entity camera, float partialTicks, Vec3 standing) {
		if (!(camera instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
			return null;
		}
		GetUp.Rise rise = of(player);
		float age = rise == null ? 0.0F : age(rise, player, partialTicks);
		if (rise == null || age >= rise.ticks() || held(player, age)) {
			return null;
		}
		float scale = Math.max(player.getScale(), 0.01F);
		Vec3 at = player.getPosition(partialTicks);
		Frame frame = frame(rise, age, player, partialTicks, at.x, at.y, at.z);
		float eyeHeight = player.getEyeHeight(Pose.STANDING) / scale;
		// the eyes a little in front of the face's middle, as the body moves them
		Vector3f eye = body(frame).transformPosition(Scratch.vec(0.0F, eyeHeight, -0.2F));
		Vector3f stood = Scratch.vec(0.0F, eyeHeight, -0.2F);
		Vector3f shift = eye.sub(stood).rotateY((180.0F - yaw(frame)) * Mth.DEG_TO_RAD).mul(scale);
		// (Vanilla+ 2026-12-10, Andy: "the getup animation ... sink[s] the player into the ground") measured from the feet
		// and a standing eye, not from the camera's own spot: that one still sits at a crawling or lying eye height (and
		// eases up from it) as the rise begins, and the shift laid on it took the view under the ground
		Vec3 feet = player.getPosition(partialTicks);
		Vector3f shiftedEye = Scratch.vec(stood).mul(scale);
		return new Vec3(standing.x + shift.x(), feet.y + shiftedEye.y() + shift.y(), standing.z + shift.z());
	}

	// ===== curves =========================================================================================================

	/** {@code values} at {@code t} through {@code keys}, smoothly through every key (Catmull-Rom). */
	static float curve(float[] keys, float[] values, float t) {
		if (t <= keys[0]) {
			return values[0];
		}
		int last = keys.length - 1;
		if (t >= keys[last]) {
			return values[last];
		}
		int i = 1;
		while (keys[i] < t) {
			i++;
		}
		float a = keys[i - 1], b = keys[i];
		float x = (t - a) / (b - a);
		float p0 = values[Math.max(0, i - 2)], p1 = values[i - 1], p2 = values[i], p3 = values[Math.min(last, i + 1)];
		float x2 = x * x, x3 = x2 * x;
		return 0.5F * (2.0F * p1 + (-p0 + p2) * x + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * x2 + (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * x3);
	}

	static float deg(float degrees) {
		return degrees * Mth.DEG_TO_RAD;
	}

	/** Smoothstep, clamped. */
	static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
