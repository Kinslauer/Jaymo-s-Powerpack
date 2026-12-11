package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * Clinging to a wall, as seen this frame. Always {@link Pose#NONE} now: the wall climber's goo body is gone (Andy
 * 2026-12-10), and up a wall you stand on the six nanite legs (RigOctoClient draws them) in your own shape.
 */
public final class ClimbLook {
	private ClimbLook() {
	}

	/**
	 * Which way the wall is ({@code dx}, {@code dz}), where its face is, how far along the climb the body is,
	 * and the way the body faces (degrees).
	 */
	public record Pose(int dx, int dz, double surface, float phase, float yaw) {
		public static final Pose NONE = new Pose(0, 0, 0.0, 0.0F, 0.0F);

		public boolean active() {
			return this.dx != 0 || this.dz != 0;
		}
	}

	public static Pose of(final AvatarRenderState state) {
		final Pose pose = ((FabricRenderState) state).getData(CloudRegistry.CLIMB);
		return pose != null ? pose : Pose.NONE;
	}
}
