package com.jaymospowers.test.flesh;

/** Test-only: where the camera is pinned while {@link #on}. */
public final class FleshCamera {
	public static boolean on;
	public static double x, y, z;
	public static float yaw, pitch;

	private FleshCamera() {
	}

	/** {@code distance} blocks from a point, {@code yaw} degrees round from the way the body faces, {@code elevation} up. */
	static void round(final double tx, final double ty, final double tz, final float facing, final double around, final double elevation, final double distance) {
		final double angle = Math.toRadians(facing + around), up = Math.toRadians(elevation);
		x = tx - Math.sin(angle) * Math.cos(up) * distance;
		y = ty + Math.sin(up) * distance;
		z = tz + Math.cos(angle) * Math.cos(up) * distance;
		yaw = (float) (facing + around + 180.0);
		pitch = (float) elevation;
		on = true;
	}
}
