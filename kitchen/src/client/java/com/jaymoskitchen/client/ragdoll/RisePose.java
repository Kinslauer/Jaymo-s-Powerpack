package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.GetUp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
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

	/** A body's rise this frame: the rise, how far into it (ticks), its size against a player's, its turn now, its age. */
	public record Frame(GetUp.Rise rise, float age, float size, float bodyRot, float width, float height, float ageInTicks) {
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
	static final float[] TORSO = {0, 0, 18, 11, 28, 18, 12, 50, 68, 70, 62, 93, 89, 90};
	/** The hips' height off the ground (blocks, for a player-sized body; 0.75 stood up). */
	static final float[] HIP_HEIGHT = {0.13F, 0.13F, 0.15F, 0.13F, 0.17F, 0.32F, 0.50F, 0.58F, 0.58F, 0.58F, 0.60F, 0.77F, 0.75F, 0.75F};
	/** The hips drawn back toward the feet (blocks), hauled back over the knees and then stood up over the feet. */
	static final float[] HIP_BACK = {0, 0, 0, 0, 0.05F, 0.18F, 0.32F, 0.30F, 0.25F, 0.22F, 0.20F, 0.03F, 0, 0};
	/**
	 * The arms (degrees from hanging along the body; - forward): reaching flat out ahead, the hands planted, pushing (the
	 * hands kept on the ground ahead of the shoulders as the chest comes up), straight down on all fours, the hands on the
	 * knees, then hanging. (Each key was checked to keep the hands on the ground, not in it, for a player-sized body.)
	 */
	static final float[] RIGHT_ARM = {-170, -165, -132, -148, -108, -98, -80, -50, -40, -35, -25, -5, 0, 0};
	static final float[] LEFT_ARM = {-170, -165, -132, -148, -108, -98, -80, -45, -30, -25, -15, 5, 2, 0};
	/** The elbows out while they push (degrees), in by the end. */
	static final float[] ARM_OUT = {20, 15, 15, 15, 15, 10, 8, 5, 3, 3, 3, 5, 3, 0};
	/**
	 * The legs (degrees; - forward): kept flat along the ground as the chest comes up, then drawn under onto the knees, the
	 * right foot planted ahead and the left knee down, then stood on.
	 */
	static final float[] RIGHT_LEG = {0, 0, 18, 11, 28, 2, -30, -80, -66, -64, -70, -6, 4, 0};
	static final float[] LEFT_LEG = {0, 0, 18, 11, 28, 2, -30, 3, 20, 22, 13, 4, -6, 0};
	/** The head (degrees; + down): turned up to look ahead off the ground, hung while it gathers itself, then level. */
	static final float[] HEAD = {-25, -35, -55, -40, -60, -45, -45, -25, 10, 15, 0, -5, 0, 0};
	/** Where the turn from the way the head pointed to the body's own facing happens (shares of the rise). */
	static final float TURN_FROM = 0.73F;
	/** When the limbs are handed back to the model's own animation (share of the rise). */
	static final float HAND_BACK = 0.88F;
	/** Finding the balance once up: from this share, the sway (degrees side to side), the stagger (degrees a leg), its pace. */
	static final float SWAY_FROM = 0.84F, SWAY = 4.0F, STAGGER = 12.0F, SWAY_TURNS = 1.25F;
	/** The strain in the arms while they push, and while the legs heave (radians, a shake). */
	static final float STRAIN = 0.045F;
	/** The roll over: rocking onto its side (share of the roll spent, and how far over), then the flop; the lift on its side (blocks). */
	static final float ROLL_STRAIN = 0.55F, ROLL_ROCK = 0.18F, ROLL_FLOP = 0.85F, ROLL_LIFT = 0.12F;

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

	/** The rise {@code entity} is in now: the server's, or the local player's own stand-in. */
	static GetUp.@Nullable Rise of(Entity entity) {
		GetUp.Rise rise = GetUp.of(entity);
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

	/** Once a body's render state is filled in: its rise this frame, if it's getting up. */
	public static void extract(Entity entity, EntityRenderState state, float partialTicks) {
		GetUp.Rise rise = entity instanceof LivingEntity ? of(entity) : null;
		float age = rise == null ? 0.0F : entity.level().getGameTime() - rise.start() + partialTicks;
		if (rise == null || age >= rise.ticks() || held(entity, age)) {
			state.setData(KEY, null);
			return;
		}
		LivingEntity living = (LivingEntity) entity;
		float scale = Math.max(living.getScale(), 0.01F);
		float height = living.getDimensions(Pose.STANDING).height() / scale;
		float width = living.getDimensions(Pose.STANDING).width() / scale;
		float bodyRot = Mth.rotLerp(partialTicks, living.yBodyRotO, living.yBodyRot);
		state.setData(KEY, new Frame(rise, age, Mth.clamp(height / 1.8F, 0.5F, 1.8F), bodyRot, width, height, living.tickCount + partialTicks));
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
		poseStack.rotate(Axis.YP.rotationDegrees(bodyRot - yaw(frame)));
		poseStack.mulPose(body(frame));
	}

	/** In place of a player renderer's whole turn (which would add the swimming tilt): the turn, then the rise. */
	public static void place(Frame frame, PoseStack poseStack) {
		poseStack.rotate(Axis.YP.rotationDegrees(180.0F - yaw(frame)));
		poseStack.mulPose(body(frame));
	}

	/** The way the body faces this frame (a Minecraft yaw): its head's, turning to its own as it stands. */
	static float yaw(Frame frame) {
		if (frame.rise().chosen()) {
			return OptionPose.yaw(frame);
		}
		if (frame.rise().hoisted()) {
			return HoistPose.yaw(frame);
		}
		float turn = smooth((frame.up() - TURN_FROM) / (1.0F - TURN_FROM));
		return frame.rise().yaw() + Mth.wrapDegrees(frame.bodyRot() - frame.rise().yaw()) * turn;
	}

	/** The body's move off the stood pose (at the feet, facing -z, y up). */
	static Matrix4f body(Frame frame) {
		if (frame.rise().chosen()) {
			return OptionPose.body(frame);
		}
		if (frame.rise().hoisted()) {
			return HoistPose.body(frame);
		}
		Matrix4f m = new Matrix4f();
		if (!frame.rise().person()) {
			float up = curve(OTHER_KEYS, OTHER_UP, frame.age() / frame.rise().ticks());
			float lying = 1.0F - up;
			float side = frame.rise().faceUp() ? 1.0F : -1.0F;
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
			return ROLL_ROCK + (1.0F - ROLL_ROCK) * x * x;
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
		if (frame == null || !frame.rise().person()) {
			return;
		}
		ModelPart root = model.root();
		if (frame.rise().chosen()) {
			OptionPose.apply(root, frame);
			return;
		}
		if (frame.rise().hoisted()) {
			HoistPose.apply(root, frame);
			return;
		}
		float t = frame.up();
		// the model's own animation takes the limbs back at the end
		float mine = 1.0F - smooth((t - HAND_BACK) / (1.0F - HAND_BACK));
		if (mine <= 0.0F) {
			return;
		}
		float age = frame.ageInTicks();
		float strain = t < 0.55F || t > 0.72F && t < 0.86F ? STRAIN * Mth.sin(age * 2.3F) : 0.0F;
		float sway = sway(t);
		float r = frame.roll();
		float rArm = deg(curve(KEYS, RIGHT_ARM, t)), lArm = deg(curve(KEYS, LEFT_ARM, t)), out = deg(curve(KEYS, ARM_OUT, t));
		float rLeg = deg(curve(KEYS, RIGHT_LEG, t)), lLeg = deg(curve(KEYS, LEFT_LEG, t)), head = deg(curve(KEYS, HEAD, t));
		float rLegZ = 0.05F, lLegZ = -0.05F;
		if (r < 1.0F) {
			// rolling over: the arms from at its sides to flung out ahead, the near knee drawn up to push the roll
			float reach = smooth(r);
			rArm = Mth.lerp(reach, 0.1F, rArm);
			lArm = Mth.lerp(smooth(Math.max(0.0F, r * 1.3F - 0.3F)), 0.1F, lArm);
			out = Mth.lerp(reach, 0.25F, out) + 0.9F * Mth.sin(Mth.PI * r);
			lLeg = -0.7F * Mth.sin(Mth.PI * r);
			rLeg = 0.0F;
			head = -0.3F * Mth.sin(Mth.PI * r);
		}
		if (sway != 0.0F) {
			// a stagger step either side as it sways
			rLeg += deg(STAGGER) * sway;
			lLeg -= deg(STAGGER) * sway;
			rLegZ += 0.08F * sway;
			lLegZ += 0.08F * sway;
		}
		set(root, "body", 0.0F, 0.0F, 0.0F, mine);
		set(root, "right_arm", rArm + strain, 0.0F, out, mine);
		set(root, "left_arm", lArm - strain, 0.0F, -out, mine);
		set(root, "right_leg", rLeg, 0.0F, rLegZ, mine);
		set(root, "left_leg", lLeg, 0.0F, lLegZ, mine);
		set(root, "head", head + strain * 0.5F, 0.0F, -0.15F * sway, mine);
	}

	static void set(ModelPart root, String name, float x, float y, float z, float mine) {
		if (!root.hasChild(name)) {
			return;
		}
		ModelPart part = root.getChild(name);
		// a pose that bent the torso or moved a part (another mod's stances) is undone: the rise moves the whole body
		var rest = part.getInitialPose();
		part.x = Mth.lerp(mine, part.x, rest.x());
		part.y = Mth.lerp(mine, part.y, rest.y());
		part.z = Mth.lerp(mine, part.z, rest.z());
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
		float age = rise == null ? 0.0F : entity.level().getGameTime() - rise.start() + partialTicks;
		if (rise == null || age >= rise.ticks() || held(entity, age)) {
			return null;
		}
		LivingEntity living = (LivingEntity) entity;
		float scale = Math.max(living.getScale(), 0.01F);
		float height = living.getDimensions(Pose.STANDING).height() / scale;
		float width = living.getDimensions(Pose.STANDING).width() / scale;
		float bodyRot = Mth.rotLerp(partialTicks, living.yBodyRotO, living.yBodyRot);
		Frame frame = new Frame(rise, age, Mth.clamp(height / 1.8F, 0.5F, 1.8F), bodyRot, width, height, living.tickCount + partialTicks);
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
		float age = rise == null ? 0.0F : player.level().getGameTime() - rise.start() + partialTicks;
		if (rise == null || age >= rise.ticks() || held(player, age)) {
			return null;
		}
		float scale = Math.max(player.getScale(), 0.01F);
		float height = player.getDimensions(Pose.STANDING).height() / scale;
		float bodyRot = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
		Frame frame = new Frame(rise, age, Mth.clamp(height / 1.8F, 0.5F, 1.8F), bodyRot, 0.6F, height, player.tickCount + partialTicks);
		float eyeHeight = player.getEyeHeight(Pose.STANDING) / scale;
		// the eyes a little in front of the face's middle, as the body moves them
		Vector3f eye = body(frame).transformPosition(new Vector3f(0.0F, eyeHeight, -0.2F));
		Vector3f stood = new Vector3f(0.0F, eyeHeight, -0.2F);
		Vector3f shift = eye.sub(stood).rotateY((180.0F - yaw(frame)) * Mth.DEG_TO_RAD).mul(scale);
		// (Vanilla+ 2026-12-10, Andy: "the getup animation ... sink[s] the player into the ground") measured from the feet
		// and a standing eye, not from the camera's own spot: that one still sits at a crawling or lying eye height (and
		// eases up from it) as the rise begins, and the shift laid on it took the view under the ground
		Vec3 feet = player.getPosition(partialTicks);
		Vector3f shiftedEye = new Vector3f(stood).mul(scale);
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
