package com.jaymoskitchen.pw.client.camera;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.client.JaymosPowersClient;
import com.jaymoskitchen.pw.client.ViewToggles;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The over-the-shoulder view (Andy, Vanilla+ 2026-12-12: "third person camera should go slightly over the shoulder and be
 * swappable"; his picks: Kitchen's own camera with Reason's offsets, 3.4 back, 0.9 to the side, 0.1 up; O swaps shoulders
 * and the view also flips by itself when a wall is close on that side; "f7 should go over shoulder everytime then back to
 * fpv", F5 left as the game's own; you still aim from your eyes, with the crosshair drawn where that aim lands; the view
 * pulls in at walls and your body fades when the camera is right on top of it).
 *
 * <p>Shoulder Surfing Reloaded does all of this in Reason; with it installed this stands aside (no keys, no mixins, see
 * {@link ShoulderMixins}). The view is the game's third person behind you, moved in {@code ShoulderCameraMixin}.
 */
public final class ShoulderCamera {
	// ===== the knobs ================================================================================================
	/** Where the view sits at the game's own 4-block third-person distance (scaled with it, as for a small or big body). */
	static final float BACK = 3.4F, SIDE = 0.9F, UP = 0.1F;
	/** How far each side's room is felt for the auto flip (times the side offset), and how much room makes the view go back. */
	static final float FEEL = 1.6F, FLIP_UNDER = 0.85F, BACK_OVER = 1.2F;
	/** How much of the way to the other shoulder the view moves each tick. */
	static final float SWAP_STEP = 0.22F;
	/** Closer than this (blocks, at the normal size) the view is "right on top of" your body and it fades. */
	static final float FADE_UNDER = 1.0F;
	/** How far the aim is followed when it hits nothing, for the crosshair. */
	static final double AIM_REACH = 64.0;

	private static KeyMapping viewKey, swapKey;
	private static boolean on, flipped;
	/** 1 = right shoulder, -1 = left: the one the player picked, and where the view is now (eased; last tick and this). */
	private static float picked = 1.0F, sideO = 1.0F, side = 1.0F;
	private static float lastDistance = 4.0F, lastScale = 1.0F;

	private ShoulderCamera() {
	}

	/** Whether Shoulder Surfing Reloaded is installed (then its camera is used and this does nothing). */
	public static boolean standsAside() {
		return FabricLoader.getInstance().isModLoaded("shouldersurfing");
	}

	public static void init() {
		if (standsAside()) {
			return;
		}
		picked = ViewToggles.shoulderLeft() ? -1.0F : 1.0F;
		sideO = side = picked;
		viewKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskitchen.shoulder_view", InputConstants.KEY_F7,
			JaymosPowersClient.CATEGORY));
		swapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskitchen.shoulder_swap", InputConstants.KEY_O,
			JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(ShoulderCamera::tick);
	}

	/**
	 * Whether the over-the-shoulder view is up: the game's third person behind you, switched to by F7, or for an execution
	 * camera's shot that had no room (Andy's pick: such a shot is skipped for the view over your shoulder).
	 */
	public static boolean active() {
		Minecraft minecraft = Minecraft.getInstance();
		return (on || com.jaymoskitchen.pw.client.finisher.ExecutionCamera.overShoulder())
			&& minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK;
	}

	private static void tick(Minecraft minecraft) {
		while (viewKey.consumeClick()) {
			view(minecraft, !active());
		}
		if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			// F5 (or anything else) moved the view off: the next third person behind is the game's own till F7 again
			on = false;
		}
		while (swapKey.consumeClick()) {
			if (active()) {
				picked = -picked;
				flipped = false;
				ViewToggles.shoulderLeft(picked < 0.0F);
			}
		}
		sideO = side;
		if (!active() || minecraft.player == null || minecraft.level == null) {
			flipped = false;
			side = sideO = picked;
			return;
		}
		autoFlip(minecraft.player);
		float target = flipped ? -picked : picked;
		side += KMth.clamp(target - side, -SWAP_STEP * 2.0F, SWAP_STEP * 2.0F);
	}

	/** F7: over the shoulder, or back to first person. */
	private static void view(Minecraft minecraft, boolean shoulder) {
		CameraType before = minecraft.options.getCameraType();
		CameraType after = shoulder ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON;
		on = shoulder;
		if (before == after) {
			return;
		}
		minecraft.options.setCameraType(after);
		if (before.isFirstPerson() != after.isFirstPerson()) {
			minecraft.gameRenderer.checkEntityPostEffect(after.isFirstPerson() ? minecraft.getCameraEntity() : null);
		}
	}

	/** A wall close on the picked side moves the view to the other one while that side has more room; it goes back once the picked side opens up. */
	private static void autoFlip(Entity body) {
		float scale = lastScale;
		float want = room(body, picked, scale), other = room(body, -picked, scale);
		float reach = SIDE * scale;
		if (!flipped && want < reach * FLIP_UNDER && other > want + 0.25F * scale) {
			flipped = true;
		} else if (flipped && (want > reach * BACK_OVER || other < want)) {
			flipped = false;
		}
	}

	/** Open room beside the eyes on one side (blocks, up to the side offset times {@link #FEEL}), felt at the eyes and a step behind. */
	private static float room(Entity body, float towards, float scale) {
		Level level = body.level();
		float yaw = body.getYRot() * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw)).scale(towards);
		Vec3 back = new Vec3(Mth.sin(yaw), 0.0, -Mth.cos(yaw)).scale(BACK * scale * 0.5F);
		double feel = SIDE * scale * FEEL;
		Vec3 eye = body.getEyePosition();
		float best = (float) feel;
		for (Vec3 from : new Vec3[] {eye, eye.add(back)}) {
			if (from != eye && !level.noCollision(body, body.getBoundingBox().move(back).deflate(0.1))) {
				continue;
			}
			HitResult hit = level.clip(new ClipContext(from, from.add(right.scale(feel)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, body));
			if (hit.getType() != HitResult.Type.MISS) {
				best = Math.min(best, (float) hit.getLocation().distanceTo(from));
			}
		}
		return best;
	}

	/**
	 * Moves the camera from the eyes to over the shoulder ({@code ShoulderCameraMixin}, in place of the game's straight pull
	 * back): {@code distance} is the game's own third-person distance for this body, the offsets are scaled with it, and the
	 * whole move is cut short where a box round the view would meet a block, as the game's own is.
	 * Returns the move as (forward, up, right) for {@link Camera}'s own move.
	 */
	public static Vector3f place(Camera camera, float distance, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		float scale = distance / 4.0F;
		lastScale = scale;
		float right = Mth.lerp(partialTicks, sideO, side) * SIDE * scale;
		Vector3f local = new Vector3f(right, UP * scale, BACK * scale);
		Vector3f world = new Vector3f(local).rotate(camera.rotation());
		Vec3 from = camera.position();
		float fraction = 1.0F;
		Level level = minecraft.level;
		if (level != null) {
			for (int corner = 0; corner < 8; corner++) {
				float cx = ((corner & 1) * 2 - 1) * 0.1F, cy = ((corner >> 1 & 1) * 2 - 1) * 0.1F, cz = ((corner >> 2 & 1) * 2 - 1) * 0.1F;
				Vec3 start = from.add(cx, cy, cz);
				Vec3 end = start.add(world.x, world.y, world.z);
				HitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, camera.entity()));
				if (hit.getType() != HitResult.Type.MISS) {
					float along = (float) (hit.getLocation().distanceTo(start) / world.length());
					fraction = Math.min(fraction, along);
				}
			}
		}
		fraction = Math.max(fraction - 0.02F, 0.0F);
		lastDistance = local.length() * fraction / Math.max(scale, 0.05F);
		return new Vector3f(-local.z * fraction, local.y * fraction, local.x * fraction);
	}

	/** Whether your own body is drawn faded: the view is right on top of it. */
	public static boolean fades(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return active() && entity == minecraft.getCameraEntity() && lastDistance < FADE_UNDER;
	}

	/**
	 * How far the crosshair moves off the middle of the screen (gui pixels, x right and y down) to sit where your aim lands:
	 * you aim from your eyes, the view sits off to the side, so what you'd hit is drawn there.
	 */
	public static float[] crosshairShift(Minecraft minecraft, int guiWidth, int guiHeight) {
		Entity eyes = minecraft.getCameraEntity();
		if (eyes == null) {
			return new float[] {0.0F, 0.0F};
		}
		float partialTicks = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		HitResult hit = minecraft.hitResult;
		Vec3 at;
		if (hit != null && hit.getType() != HitResult.Type.MISS) {
			at = hit.getLocation();
		} else {
			Vec3 eye = eyes.getEyePosition(partialTicks);
			Vec3 far = eye.add(eyes.getViewVector(partialTicks).scale(AIM_REACH));
			HitResult block = eyes.level().clip(new ClipContext(eye, far, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, eyes));
			at = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
		}
		Camera camera = minecraft.gameRenderer.mainCamera();
		Vec3 rel = at.subtract(camera.position());
		Vector4f clip = new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1.0F).mul(camera.getViewRotationProjectionMatrix(new Matrix4f()));
		if (clip.w <= 0.05F) {
			return new float[] {0.0F, 0.0F};
		}
		float x = KMth.clamp(clip.x / clip.w, -1.0F, 1.0F) * guiWidth * 0.5F;
		float y = -KMth.clamp(clip.y / clip.w, -1.0F, 1.0F) * guiHeight * 0.5F;
		return new float[] {x, y};
	}
}
