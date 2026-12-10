package com.jaymospowers.test.nanite;

/** Test-only: when active, the camera is pinned here instead of following the player (the player stays controllable). */
public final class FixedCamera {
	private FixedCamera() {
	}

	public static volatile boolean active;
	public static volatile double x;
	public static volatile double y;
	public static volatile double z;
	public static volatile float yaw;
	public static volatile float pitch;
	/** Hides the death screen's drawing, so a test can film the player's own death. */
	public static volatile boolean hideDeathScreen;
	/** Lets a held attack key keep digging (normally only works while the window has the mouse). */
	public static volatile boolean holdAttack;

	public static void set(final double x, final double y, final double z, final float yaw, final float pitch) {
		FixedCamera.x = x;
		FixedCamera.y = y;
		FixedCamera.z = z;
		FixedCamera.yaw = yaw;
		FixedCamera.pitch = pitch;
		FixedCamera.active = true;
	}
}
