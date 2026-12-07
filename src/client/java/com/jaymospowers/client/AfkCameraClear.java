package com.jaymospowers.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-06): "The idle cam should try to always keep the player in view if not, at least never block the fov".
 * The pack's idle camera (Ji AFK Cinematic) pulls a shot's camera back out of walls, but it can still end up against the
 * ground looking into it: a screen of dirt. Each frame ({@code AfkCameraClearMixin}) this looks whether the shot's camera
 * sits in a block or has one right in front of it. If so, the rest of that shot is held at a clear spot near you, looking
 * at you, so you're in view and nothing fills the screen. The next shot starts as the mod planned it.
 */
public final class AfkCameraClear {
	/** A block nearer than this in front of the camera fills the screen. */
	static final double BLOCKED_WITHIN = 1.5;
	/** How far from your eyes the clear spot is looked for, and how high above them. */
	static final double SPOT_DISTANCE = 4.0, SPOT_HEIGHT = 1.5;
	/** Directions tried around you, first behind you, then turning. */
	static final int SPOT_TRIES = 8;

	public record View(Vec3 pos, float pitch, float yaw) {
	}

	private static int heldShot = Integer.MIN_VALUE;
	private static @Nullable Vec3 held;

	private AfkCameraClear() {
	}

	/** The view to use in place of the shot's, or null to keep the shot's. */
	public static @Nullable View check(int shot, @Nullable Vec3 pos, float pitch, float yaw) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		LocalPlayer player = minecraft.player;
		if (level == null || player == null || pos == null) {
			return null;
		}
		if (shot != heldShot) {
			heldShot = shot;
			held = null;
		}
		Vec3 eye = player.getEyePosition();
		if (held == null) {
			if (!blocked(level, player, pos, pitch, yaw)) {
				return null;
			}
			held = clearSpot(level, player, eye);
		}
		return lookingAt(held, eye);
	}

	private static boolean blocked(ClientLevel level, LocalPlayer player, Vec3 pos, float pitch, float yaw) {
		BlockPos at = BlockPos.containing(pos);
		if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
			return true;
		}
		Vec3 ahead = pos.add(Vec3.directionFromRotation(pitch, yaw).scale(BLOCKED_WITHIN));
		return level.clip(new ClipContext(pos, ahead, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS;
	}

	/** A spot near you with a clear line to your eyes: behind you first, then around. Above your head if none is. */
	private static Vec3 clearSpot(ClientLevel level, LocalPlayer player, Vec3 eye) {
		float facing = player.getYRot();
		for (int i = 0; i < SPOT_TRIES; i++) {
			float turn = facing + 180.0F + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * (360.0F / SPOT_TRIES);
			Vec3 out = Vec3.directionFromRotation(0.0F, turn).scale(SPOT_DISTANCE).add(0.0, SPOT_HEIGHT, 0.0);
			Vec3 spot = eye.add(out);
			if (clear(level, player, eye, spot)) {
				return spot;
			}
		}
		Vec3 up = eye.add(0.0, SPOT_HEIGHT + 1.0, 0.0);
		var hit = level.clip(new ClipContext(eye, up, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? up : eye.add(0.0, Math.max(0.0, hit.getLocation().y - eye.y - 0.3), 0.0);
	}

	private static boolean clear(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
	}

	private static View lookingAt(Vec3 from, Vec3 at) {
		Vec3 d = at.subtract(from);
		double flat = Math.sqrt(d.x * d.x + d.z * d.z);
		float yaw = (float)(Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
		float pitch = (float)(Mth.atan2(-d.y, flat) * Mth.RAD_TO_DEG);
		return new View(from, pitch, yaw);
	}
}
