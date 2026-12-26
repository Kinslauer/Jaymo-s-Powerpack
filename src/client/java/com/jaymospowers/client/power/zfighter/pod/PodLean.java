package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.ShipHull;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * A flying pod's tilt: its nose up or down and its lean into a turn ({@code ShipHandling}), and whoever sits in it tilted with
 * it, so they stay in the seat. The pod turns about the pilot's eye ({@link #PIVOT_UP} over its feet), so from the seat the
 * hull is always where it was when it stood level.
 */
public final class PodLean {
	/** Where the pod turns about: the pilot's eye, over where the pilot sits (blocks); how far ahead that is, is the ship's ({@link ShipHull#ahead}). */
	static final double PIVOT_UP = 1.62;

	/** The pod a rider sits in: its heading, tilt and lean (degrees), and its pivot from the rider's feet. */
	private record Seat(float yaw, float pitch, float bank, Vec3 pivot) {
	}

	private static final RenderStateDataKey<Seat> KEY = RenderStateDataKey.create(() -> "jaymospowers:pod_lean");

	private PodLean() {
	}

	/** Turns the pose, standing at a pod's feet in the world's axes, by its tilt and lean about its pivot, and to its heading. */
	static void pod(PoseStack poseStack, ShipHull hull, float yaw, float pitch, float bank) {
		poseStack.rotateDegrees(Axis.YP, -yaw);
		if (pitch != 0.0F || bank != 0.0F) {
			double up = PIVOT_UP + hull.seatUp, ahead = hull.ahead();
			poseStack.translate(0.0, up, ahead);
			poseStack.rotateDegrees(Axis.XP, pitch);
			poseStack.rotateDegrees(Axis.ZP, -bank);
			poseStack.translate(0.0, -up, -ahead);
		}
	}

	/** Reads the pod a rider sits in onto their render state (none: not in one, or it is level). */
	public static void extract(Entity rider, AvatarRenderState state, float partialTicks) {
		Seat seat = null;
		if (rider.getVehicle() instanceof PodEntity pod) {
			float pitch = pod.getXRot(partialTicks), bank = pod.bank(partialTicks);
			if (Math.abs(pitch) > 0.1F || Math.abs(bank) > 0.1F) {
				float yaw = pod.getYRot(partialTicks), turn = (float) Math.toRadians(yaw);
				double up = PIVOT_UP + pod.hull().seatUp, ahead = pod.hull().ahead();
				Vec3 pivot = pod.getPosition(partialTicks).add(-Math.sin(turn) * ahead, up, Math.cos(turn) * ahead)
					.subtract(rider.getPosition(partialTicks));
				seat = new Seat(yaw, pitch, bank, pivot);
				// the body is tilted already, so the head looks only as far past it as they look
				state.xRot -= pitch;
			}
		}
		state.setData(KEY, seat);
	}

	/** Tilts a rider with their pod, before their body is turned to its way. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		Seat seat = state.getData(KEY);
		if (seat == null) {
			return;
		}
		Vec3 p = seat.pivot();
		poseStack.translate(p.x, p.y, p.z);
		poseStack.rotateDegrees(Axis.YP, -seat.yaw());
		poseStack.rotateDegrees(Axis.XP, seat.pitch());
		poseStack.rotateDegrees(Axis.ZP, -seat.bank());
		poseStack.rotateDegrees(Axis.YP, seat.yaw());
		poseStack.translate(-p.x, -p.y, -p.z);
	}
}
