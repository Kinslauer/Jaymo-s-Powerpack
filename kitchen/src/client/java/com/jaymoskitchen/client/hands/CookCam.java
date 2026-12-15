package com.jaymoskitchen.client.hands;

import com.jaymoskitchen.KMth;

import com.jaymoskitchen.cooking.hands.Geometry;
import com.jaymoskitchen.cooking.hands.HandsOn;
import com.jaymoskitchen.net.Payloads.HandsSync;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The close-up camera while cooking (Hands-On Delight's, picked by Andy): while a dish you started or worked is going at the station you stand at,
 * the view leaves your eyes for a shot from just over your shoulder, down onto the station, and walking along a row of
 * stations slides it along with you to the next one. You aim as always, with the mouse, and where you're pointing is marked
 * on the station (a dot where your stirring or your pour is), so stirring and pouring follow the mouse on the screen. The
 * crosshair is hidden while it's on, since the dot is where you aim. Third person (F5) keeps your own view.
 */
public final class CookCam {
	/** How near the station (blocks) you have to stand for the shot, from how far behind and above the station it's taken, and how far toward you. */
	static final double NEAR = 3.5, BACK = 1.35, UP = 1.45;
	/** How long (ms) the view takes to move in or back out to your eyes, and how much of the way to a new station it slides each frame. */
	static final long BLEND_MS = 400L;
	static final double SLIDE = 0.12;
	/** How near a block the camera may come (blocks), and how many points are checked on its way out from the station. */
	static final double CLEARANCE = 0.25;
	static final int PATH_CHECKS = 16;
	/** The aim dot's size (blocks) and colour. */
	static final float DOT = 0.06F;
	static final int DOT_COLOR = 0xFFFFFFFF, DOT_RIM = 0xFF202020;

	/** The station you last clicked (to start a dish or work one): only a dish of your own gets the close-up, not one you stand beside. */
	private static @Nullable BlockPos mine;
	private static @Nullable Vec3 spot;
	private static boolean on;
	private static long changedMs;
	/** Where the shot was last (to blend back out from). */
	private static @Nullable Vec3 lastAt;
	private static float lastYaw, lastPitch;

	private CookCam() {
	}

	/** Whether the close-up is showing now (fully or blending), so the crosshair can be hidden. */
	public static boolean showing() {
		return on;
	}

	/** Each tick: a click (use or attack) at a block makes it the station you're cooking at; walking off forgets it. */
	static void tick(Minecraft minecraft, LocalPlayer player) {
		if (minecraft.gui.screen() == null && (minecraft.options.keyUse.isDown() || minecraft.options.keyAttack.isDown())
			&& minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			mine = HandsClient.stationOf(minecraft, hit.getBlockPos()).immutable();
		}
		if (mine != null && player.distanceToSqr(mine.getX() + 0.5, mine.getY() + 0.5, mine.getZ() + 0.5) > NEAR * NEAR) {
			mine = null;
		}
	}

	/** The station the shot is of: yours, while it has a dish going and you're within {@link #NEAR} of it; else null. */
	private static @Nullable HandsSync station(Minecraft minecraft, LocalPlayer player) {
		if (mine == null) {
			return null;
		}
		HandsClient.View view = HandsClient.VIEWS.get(mine);
		return view != null && view.sync().phase() == HandsSync.PHASE_RUNNING ? view.sync() : null;
	}

	/**
	 * Where the camera goes this frame, from the view in your eyes ({@code eye}, {@code eyeYaw}, {@code eyePitch}), or null when
	 * the close-up is off. Returns {x, y, z, yaw, pitch}.
	 */
	public static double @Nullable [] view(Minecraft minecraft, Vec3 eye, float eyeYaw, float eyePitch, float partialTicks) {
		LocalPlayer player = minecraft.player;
		long now = Util.getMillis();
		HandsSync at = player == null || minecraft.level == null || !HandsOn.clientOn || !minecraft.options.getCameraType().isFirstPerson()
			|| player.isSpectator() || player.isSleeping() || player.isPassenger() ? null : station(minecraft, player);
		boolean want = at != null;
		if (want != on) {
			on = want;
			changedMs = now;
		}
		float blend = KMth.clamp((now - changedMs) / (float) BLEND_MS, 0.0F, 1.0F);
		if (!on) {
			if (lastAt == null || blend >= 1.0F) {
				lastAt = null;
				spot = null;
				return null;
			}
			// back out to your eyes
			float p = Mth.smoothstep(blend);
			Vec3 to = lastAt.lerp(eye, p);
			return new double[] {to.x, to.y, to.z, Mth.rotLerp(p, lastYaw, eyeYaw), Mth.lerp(p, lastPitch, eyePitch)};
		}
		Vec3 target = StationFood.centre(minecraft.level, at.pos());
		// along a row of stations the shot slides to the next one rather than jumping
		spot = spot == null || spot.distanceToSqr(target) > 16.0 ? target : spot.lerp(target, SLIDE);
		// from your side of the station (straight back along your view if you stand right over it)
		Vec3 toward = new Vec3(eye.x - spot.x, 0.0, eye.z - spot.z);
		if (toward.lengthSqr() < 1.0E-4) {
			Vec3 view = Vec3.directionFromRotation(0.0F, eyeYaw);
			toward = new Vec3(-view.x, 0.0, -view.z);
		}
		toward = toward.normalize();
		Vec3 out = spot.add(toward.scale(BACK)).add(0.0, UP, 0.0);
		// (a wall or a ceiling in the way brings it in nearer the station)
		Vec3 clear = clearToward(minecraft.level, spot.add(0.0, 0.3, 0.0), out);
		if (clear != null) {
			out = clear;
		}
		Vec3 look = spot.subtract(out);
		float yaw = (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)) * Mth.RAD_TO_DEG);
		float p = Mth.smoothstep(blend);
		Vec3 cam = eye.lerp(out, p);
		lastAt = cam;
		lastYaw = Mth.rotLerp(p, eyeYaw, yaw);
		lastPitch = Mth.lerp(p, eyePitch, pitch);
		return new double[] {cam.x, cam.y, cam.z, lastYaw, lastPitch};
	}

	/** The dot on the station where you're pointing (the point stirring and pouring read), drawn while the close-up is on. */
	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (!on || player == null || minecraft.level == null || spot == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 eye = player.getEyePosition(partial);
		Vec3 look = player.getViewVector(partial);
		if (Math.abs(look.y) < 1.0E-4) {
			return;
		}
		HandsSync at = station(minecraft, player);
		if (at == null) {
			return;
		}
		Vec3 centre = Geometry.potCenter(minecraft.level, at.pos());
		double t = (centre.y - eye.y) / look.y;
		if (t <= 0.0 || t > 6.0) {
			return;
		}
		CameraRenderState camera = context.levelState().cameraRenderState;
		Vec3 hit = eye.add(look.scale(t)).subtract(camera.pos).add(0.0, 0.01, 0.0);
		Vector3f right = camera.orientation.transform(new Vector3f(1.0F, 0.0F, 0.0F));
		Vector3f up = camera.orientation.transform(new Vector3f(0.0F, 1.0F, 0.0F));
		Vector3f near = camera.orientation.transform(new Vector3f(0.0F, 0.0F, 1.0F));
		// the rim, then the dot a hair nearer the camera so it draws over it
		Vec3 front = hit.add(near.x * 0.002, near.y * 0.002, near.z * 0.002);
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			square(pose, buffer, hit, right, up, DOT * 1.5F, DOT_RIM);
			square(pose, buffer, front, right, up, DOT, DOT_COLOR);
		});
	}

	private static void square(PoseStack.Pose pose, VertexConsumer buffer, Vec3 at, Vector3f right, Vector3f up, float half, int color) {
		corner(pose, buffer, at, right, up, -half, -half, color);
		corner(pose, buffer, at, right, up, -half, half, color);
		corner(pose, buffer, at, right, up, half, half, color);
		corner(pose, buffer, at, right, up, half, -half, color);
	}

	private static void corner(PoseStack.Pose pose, VertexConsumer buffer, Vec3 at, Vector3f right, Vector3f up, float x, float y, int color) {
		buffer.addVertex(pose, (float) at.x + right.x * x + up.x * y, (float) at.y + right.y * x + up.y * y, (float) at.z + right.z * x + up.z * y)
			.setColor(color);
	}

	/** The furthest point from {@code from} toward {@code to} the camera can reach without coming nearer a block than {@link #CLEARANCE}. */
	private static @Nullable Vec3 clearToward(Level level, Vec3 from, Vec3 to) {
		Vec3 last = null;
		for (int i = 1; i <= PATH_CHECKS; i++) {
			Vec3 at = from.lerp(to, i / (double) PATH_CHECKS);
			if (blocked(level, at)) {
				return last;
			}
			last = at;
		}
		return last;
	}

	private static boolean blocked(Level level, Vec3 at) {
		AABB box = new AABB(at.x - CLEARANCE, at.y - CLEARANCE, at.z - CLEARANCE, at.x + CLEARANCE, at.y + CLEARANCE, at.z + CLEARANCE);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir()) {
				continue;
			}
			AABB local = box.move(-pos.getX(), -pos.getY(), -pos.getZ());
			for (AABB part : state.getCollisionShape(level, pos).toAabbs()) {
				if (part.intersects(local)) {
					return true;
				}
			}
		}
		return false;
	}
}
