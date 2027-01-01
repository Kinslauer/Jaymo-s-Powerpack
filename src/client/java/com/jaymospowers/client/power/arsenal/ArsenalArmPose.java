package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.FlintlockDraw;
import com.jaymospowers.armory.FlintlockString;
import com.jaymospowers.power.arsenal.ArsenalFlintlock;
import com.jaymospowers.power.arsenal.ArsenalReach;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The weapon arm during Reach Through (the same render-state approach as the other powers' poses): it rises and
 * reaches into the portal while it opens, hauls back toward the chest as the weapon is drawn out, and eases back to
 * normal as the portal closes.
 * <p>
 * Also the Void Flintlock's aim ({@link #AIM_KEY}): a hand holding a loaded one raises it level with the look, arm
 * straight out like a duellist's pistol; firing kicks it up, and once it's spent the arm drops back.
 * <p>
 * And the spare flintlock's draw ({@link #DRAW_KEY}, {@link FlintlockDraw}): the main hand drops to the belt, then
 * brings the gun up in front.
 * <p>
 * And the four-pistol string ({@link #STRING_KEY}, {@link FlintlockString}): after the shot the hand takes the spent
 * pistol back to its home (across to the chest or the sash), crosses to the next one's home and brings it up, the gun
 * hold (TaCZ's) coming back underneath as it rises. The arm angles for each home are first guesses, to tune in game.
 */
public final class ArsenalArmPose {
	public static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymospowers:arsenal_reach_arm");

	/** Shoulder pivot above the feet and out to the side, and shoulder-to-hand length (model units / 16). */
	private static final double SHOULDER_HEIGHT = 22.0 / 16.0;
	private static final double SHOULDER_OUT = 5.0 / 16.0;
	private static final double ARM_LENGTH = 10.0 / 16.0;

	/** Flintlock aim: ticks to raise it, how far the hand turns in toward the sight line (radians). */
	private static final float AIM_RAISE_TICKS = 4.0F;
	private static final float AIM_INWARD = 0.08F;
	/** Recoil: the kick (radians, up), ticks to the top of it, ticks to settle; then ticks to lower a spent gun. */
	private static final float RECOIL_KICK = 0.55F;
	private static final float RECOIL_RISE_TICKS = 1.0F;
	private static final float RECOIL_SETTLE_TICKS = 6.0F;
	private static final float SPENT_LOWER_TICKS = 8.0F;

	/** Spare flintlock draw: the hand at the belt (x, z: radians, z outward), the gun brought up (x), ticks to blend in/out. */
	private static final float BELT_X = 0.35F;
	private static final float BELT_Z = 0.15F;
	private static final float DRAWN_X = -1.2F;
	private static final float DRAW_BLEND_TICKS = 3.0F;

	/** The four-pistol string: ticks since the shot, and the homes it goes from and to ({@link BodyWeapons.Home} ordinals, -1 none). */
	public record StringPose(float t, int from, int to, boolean off) {
	}

	public static final RenderStateDataKey<StringPose> STRING_KEY = RenderStateDataKey.create(() -> "jaymospowers:flintlock_string");
	/** Ticks of the string the arm takes to blend in after the kick, to cross between homes, and to rise. */
	private static final float STRING_IN_FROM = 1.0F;
	private static final float STRING_CROSS_TICKS = 3.0F;

	/** Ticks into a spare flintlock's draw. */
	public static final RenderStateDataKey<Float> DRAW_KEY = RenderStateDataKey.create(() -> "jaymospowers:flintlock_draw");

	public static final RenderStateDataKey<Aim> AIM_KEY = RenderStateDataKey.create(() -> "jaymospowers:arsenal_flintlock_aim");

	/** Each hand's raise (0-1) and recoil (radians). */
	public record Aim(float right, float rightKick, float left, float leftKick) {
	}

	/** Per entity and hand ({@code id * 2 + (left ? 1 : 0)}): when the gun came up, whether it's spent, when it fired. */
	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	private static final int MAX_TRACKS = 256;

	private record Track(float raisedAt, boolean spent, float firedAt) {
	}

	/** {@code reach}: 0-1 how far into the portal; {@code pull}: 0-1 how far it's hauled back; {@code amount}: blend. */
	public record Pose(float amount, float aimX, float aimY, float pull) {
	}

	private ArsenalArmPose() {
	}

	private static Vec3 shoulder(Player player, float partialTick) {
		float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot);
		double scale = player.getScale();
		return player.getPosition(partialTick).add(0.0, SHOULDER_HEIGHT * scale, 0.0)
			.add(ArsenalReach.right(bodyYaw).scale(ArsenalReach.side(player) * SHOULDER_OUT * scale));
	}

	/** Where the hand is during the pull: out toward the portal, coming back in to the chest (for the emerging weapon). */
	static Vec3 handPos(Player player, float partialTick) {
		Vec3 shoulder = shoulder(player, partialTick);
		float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot);
		Vec3 toPortal = ArsenalReach.portalCenter(player, partialTick).subtract(shoulder).normalize();
		Vec3 held = ArsenalReach.forward(bodyYaw).scale(0.8).add(0.0, -0.6, 0.0).normalize();
		float pull = pullAmount(player, partialTick);
		return shoulder.add(toPortal.lerp(held, pull).normalize().scale(ARM_LENGTH * player.getScale()));
	}

	private static float time(Player player, float partialTick) {
		ArsenalReach.Reach reach = player.getAttached(ArsenalReach.REACH);
		Minecraft minecraft = Minecraft.getInstance();
		if (reach == null || minecraft.level == null) {
			return -1.0F;
		}
		return minecraft.level.getGameTime() - reach.start() + partialTick;
	}

	private static float pullAmount(Player player, float partialTick) {
		float t = time(player, partialTick);
		float x = Mth.clamp((t - ArsenalReach.REACH_END) / (ArsenalReach.PULL_END - ArsenalReach.REACH_END), 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	public static void extract(Entity entity, AvatarRenderState state, float partialTicks) {
		if (!(entity instanceof Player player)) {
			state.setData(KEY, null);
			state.setData(AIM_KEY, null);
			state.setData(DRAW_KEY, null);
			state.setData(STRING_KEY, null);
			return;
		}
		extractAim(player, state, partialTicks);
		extractDraw(player, state, partialTicks);
		extractString(player, state, partialTicks);
		float t = time(player, partialTicks);
		if (t < 0.0F || t > ArsenalReach.CLOSE_END) {
			state.setData(KEY, null);
			return;
		}
		// rise into it, hold through the pull, ease off as it closes
		float amount = t < ArsenalReach.OPEN_END ? t / ArsenalReach.OPEN_END
			: t < ArsenalReach.PULL_END ? 1.0F
			: 1.0F - (t - ArsenalReach.PULL_END) / (ArsenalReach.CLOSE_END - ArsenalReach.PULL_END);
		Vec3 shoulder = shoulder(player, partialTicks);
		Vec3 dir = ArsenalReach.portalCenter(player, partialTicks).subtract(shoulder);
		if (dir.lengthSqr() < 1.0E-6) {
			state.setData(KEY, null);
			return;
		}
		dir = dir.normalize();
		float bodyYaw = Mth.lerp(partialTicks, player.yBodyRotO, player.yBodyRot);
		float elevation = (float)Math.asin(Mth.clamp(dir.y, -1.0, 1.0));
		float yaw = (float)(Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
		float relative = Mth.wrapDegrees(yaw - bodyYaw) * Mth.DEG_TO_RAD;
		state.setData(KEY, new Pose(Mth.clamp(amount, 0.0F, 1.0F), -Mth.HALF_PI - elevation, relative, pullAmount(player, partialTicks)));
	}

	private static void extractDraw(Player player, AvatarRenderState state, float partialTicks) {
		FlintlockDraw.Draw draw = player.getAttached(FlintlockDraw.DRAW);
		Minecraft minecraft = Minecraft.getInstance();
		float t = draw == null || minecraft.level == null ? -1.0F : minecraft.level.getGameTime() - draw.start() + partialTicks;
		state.setData(DRAW_KEY, t < 0.0F || t > FlintlockDraw.DONE_TICKS ? null : t);
	}

	private static void extractString(Player player, AvatarRenderState state, float partialTicks) {
		FlintlockString.Draw draw = player.getAttached(FlintlockString.STRING);
		Minecraft minecraft = Minecraft.getInstance();
		float t = draw == null || minecraft.level == null ? -1.0F : minecraft.level.getGameTime() - draw.start() + partialTicks;
		state.setData(STRING_KEY, t < 0.0F || t > FlintlockString.DONE_TICKS || draw.from() < 0 && draw.to() < 0 ? null
			: new StringPose(t, draw.from(), draw.to(), draw.off()));
	}

	private static void extractAim(Player player, AvatarRenderState state, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || ArsenalFlintlock.FLINTLOCK == null) {
			state.setData(AIM_KEY, null);
			return;
		}
		float now = minecraft.level.getGameTime() + partialTicks;
		boolean free = !player.isSpectator() && !player.isSleeping() && !player.isVisuallySwimming() && !player.isFallFlying();
		ItemStack rightStack = player.getMainArm() == HumanoidArm.RIGHT ? player.getMainHandItem() : player.getOffhandItem();
		ItemStack leftStack = player.getMainArm() == HumanoidArm.RIGHT ? player.getOffhandItem() : player.getMainHandItem();
		float[] right = hand(player.getId() * 2, rightStack, free, now);
		float[] left = hand(player.getId() * 2 + 1, leftStack, free, now);
		state.setData(AIM_KEY, right[0] <= 0.0F && left[0] <= 0.0F ? null : new Aim(right[0], right[1], left[0], left[1]));
	}

	/** One hand's {raise, kick}, keeping its track (dropped once the hand holds no flintlock). */
	private static float[] hand(int key, ItemStack stack, boolean free, float now) {
		if (!stack.is(ArsenalFlintlock.FLINTLOCK)) {
			TRACKS.remove(key);
			return new float[] {0.0F, 0.0F};
		}
		boolean spent = Boolean.TRUE.equals(stack.get(ArsenalFlintlock.SPENT));
		Track track = TRACKS.get(key);
		if (track == null && TRACKS.size() > MAX_TRACKS) {
			// players who walked off holding one
			TRACKS.clear();
		}
		if (track == null) {
			// first seen: a gun already spent was fired out of sight, so no kick
			track = new Track(now, spent, spent ? now - RECOIL_SETTLE_TICKS - SPENT_LOWER_TICKS : Float.NaN);
		} else if (spent && !track.spent()) {
			track = new Track(track.raisedAt(), true, now);
		} else if (!spent && track.spent()) {
			// a fresh one in the same hand: bring it up again
			track = new Track(now, false, Float.NaN);
		}
		TRACKS.put(key, track);
		if (!free) {
			return new float[] {0.0F, 0.0F};
		}
		float raise = smooth((now - track.raisedAt()) / AIM_RAISE_TICKS);
		if (!spent) {
			return new float[] {raise, 0.0F};
		}
		float since = now - track.firedAt();
		float kick = since < RECOIL_RISE_TICKS ? since / RECOIL_RISE_TICKS
			: 1.0F - smooth((since - RECOIL_RISE_TICKS) / RECOIL_SETTLE_TICKS);
		float lower = 1.0F - smooth((since - RECOIL_RISE_TICKS - RECOIL_SETTLE_TICKS) / SPENT_LOWER_TICKS);
		return new float[] {raise * lower, Math.max(0.0F, kick) * RECOIL_KICK};
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** The flintlock aim on a humanoid model, after it animates (the body, and before the held-item layers). */
	public static void applyAim(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		Aim aim = avatar.getData(AIM_KEY);
		if (aim == null) {
			return;
		}
		ModelPart head = humanoid.head;
		if (aim.right() > 0.0F) {
			set(humanoid.rightArm, head.xRot - Mth.HALF_PI - aim.rightKick(), head.yRot - AIM_INWARD, 0.0F, aim.right());
		}
		if (aim.left() > 0.0F) {
			set(humanoid.leftArm, head.xRot - Mth.HALF_PI - aim.leftKick(), head.yRot + AIM_INWARD, 0.0F, aim.left());
		}
	}

	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		applyAim(model, state);
		applyDraw(humanoid, avatar);
		applyString(humanoid, avatar);
		Pose pose = avatar.getData(KEY);
		if (pose == null) {
			return;
		}
		ModelPart arm = avatar.mainArm == HumanoidArm.LEFT ? humanoid.leftArm : humanoid.rightArm;
		float outward = arm == humanoid.rightArm ? 1.0F : -1.0F;
		// reaching: straight at the portal (pushing in a touch further); pulled: elbow back, weapon at the chest
		float reachX = pose.aimX() - 0.15F;
		float pulledX = -0.9F;
		float x = Mth.lerp(pose.pull(), reachX, pulledX);
		float y = Mth.lerp(pose.pull(), pose.aimY(), -outward * 0.35F);
		float z = Mth.lerp(pose.pull(), 0.0F, outward * 0.15F);
		set(arm, x, y, z, pose.amount());
	}

	private static void applyDraw(HumanoidModel<?> humanoid, AvatarRenderState avatar) {
		Float t = avatar.getData(DRAW_KEY);
		if (t == null) {
			return;
		}
		ModelPart arm = avatar.mainArm == HumanoidArm.LEFT ? humanoid.leftArm : humanoid.rightArm;
		float outward = arm == humanoid.rightArm ? 1.0F : -1.0F;
		float amount = Math.min(smooth(t / DRAW_BLEND_TICKS), smooth((FlintlockDraw.DONE_TICKS - t) / DRAW_BLEND_TICKS));
		// down to the belt, then up with the gun
		float up = smooth((t - FlintlockDraw.REACH_TICKS) / (FlintlockDraw.DONE_TICKS - FlintlockDraw.REACH_TICKS - DRAW_BLEND_TICKS));
		float x = Mth.lerp(up, BELT_X, DRAWN_X);
		float y = Mth.lerp(up, 0.0F, -outward * AIM_INWARD);
		float z = Mth.lerp(up, outward * BELT_Z, 0.0F);
		set(arm, x, y, z, amount);
	}

	private static void applyString(HumanoidModel<?> humanoid, AvatarRenderState avatar) {
		StringPose pose = avatar.getData(STRING_KEY);
		if (pose == null) {
			return;
		}
		ModelPart arm = avatar.mainArm == HumanoidArm.LEFT != pose.off() ? humanoid.leftArm : humanoid.rightArm;
		float outward = arm == humanoid.rightArm ? 1.0F : -1.0F;
		float[] from = homeArm(pose.from() >= 0 ? pose.from() : pose.to(), pose.off());
		float[] to = homeArm(pose.to() >= 0 ? pose.to() : pose.from(), pose.off());
		if (from == null || to == null) {
			return;
		}
		float t = pose.t();
		float swap = FlintlockString.HOLSTER_TICKS;
		float risen = swap + STRING_CROSS_TICKS;
		// in after the kick, to the spent one's home by the swap, across to the next's home, then up out of the pose
		float amount = Math.min(smooth((t - STRING_IN_FROM) / (swap - STRING_IN_FROM)),
			1.0F - smooth((t - risen) / (FlintlockString.DONE_TICKS - risen)));
		float cross = smooth((t - swap) / STRING_CROSS_TICKS);
		set(arm, Mth.lerp(cross, from[0], to[0]), outward * Mth.lerp(cross, from[1], to[1]), outward * Mth.lerp(cross, from[2], to[2]), amount);
	}

	/**
	 * The right arm (x, y, z radians; y and z mirrored for a left-handed body) with its hand at a pistol home: across the
	 * body to the left of the chest strap, to its right, low across to the sash's left, to its right. Null for any other home. For the other hand ({@code off}) near and far trade.
	 */
	private static float[] homeArm(int home, boolean off) {
		BodyWeapons.Home[] homes = BodyWeapons.Home.values();
		if (home < 0 || home >= homes.length) {
			return null;
		}
		BodyWeapons.Home at = !off ? homes[home] : switch (homes[home]) {
			case CHEST_LEFT -> BodyWeapons.Home.CHEST_RIGHT;
			case CHEST_RIGHT -> BodyWeapons.Home.CHEST_LEFT;
			case SASH_LEFT -> BodyWeapons.Home.SASH_RIGHT;
			case SASH_RIGHT -> BodyWeapons.Home.SASH_LEFT;
			default -> homes[home];
		};
		return switch (at) {
			case CHEST_LEFT -> new float[] {-1.35F, 0.75F, 0.0F};
			case CHEST_RIGHT -> new float[] {-0.85F, 0.25F, 0.0F};
			case SASH_LEFT -> new float[] {-0.55F, 0.7F, 0.0F};
			case SASH_RIGHT -> new float[] {-0.3F, 0.2F, 0.05F};
			default -> null;
		};
	}

	private static void set(ModelPart part, float xRot, float yRot, float zRot, float amount) {
		part.xRot = Mth.lerp(amount, part.xRot, xRot);
		part.yRot = Mth.lerp(amount, part.yRot, yRot);
		part.zRot = Mth.lerp(amount, part.zRot, zRot);
	}
}
