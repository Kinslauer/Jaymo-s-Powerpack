package com.jaymospowers.client.power.nanite.voxel;

import com.jaymospowers.client.power.nanite.NanoSettings;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * How finely a body is cut into cubes, by how far away it is (set with /nano quality).
 * 0 = a cube per skin pixel; 1 = a cube per 2x2 pixels; 2 = per 4x4. Far away the small
 * cubes are only a pixel or two on screen, so bigger ones look the same and cost far less.
 */
public final class VoxelLevels {
	private VoxelLevels() {
	}

	public static final int HIGH = 0;
	public static final int NORMAL = 1;
	public static final int LOW = 2;
	public static final String[] NAMES = {"high", "normal", "low"};

	/** tan(35 degrees): half the height of the normal 70-degree view, one block away. */
	private static final float TAN_35 = 0.7002F;

	/**
	 * How much bigger things look than at the normal 70-degree view (zoomed in with a spyglass: about 10).
	 * Set each frame from the camera, so a far player seen through a zoom gets every cube.
	 */
	private static volatile float zoom = 1.0F;
	/** Tests only: every body at this level (-1: by distance, as normal). */
	public static volatile int forced = -1;

	public static void camera(final float projectionM11) {
		final float z = projectionM11 * TAN_35;
		zoom = Float.isFinite(z) && z > 0.05F ? z : 1.0F;
	}

	/** @param distanceSq squared distance from the camera, in blocks */
	public static int of(final double distanceSq) {
		if (forced >= 0) {
			return forced;
		}
		final double near;
		final double far;
		switch (NanoSettings.quality) {
			case HIGH -> {
				return 0;
			}
			case LOW -> {
				near = 12.0;
				far = 32.0;
			}
			default -> {
				near = 24.0;
				far = 64.0;
			}
		}
		// how far away it looks (a zoomed-in view brings it closer)
		final double seen = distanceSq / ((double) zoom * zoom);
		return seen >= far * far ? 2 : seen >= near * near ? 1 : 0;
	}

	/**
	 * How a body is drawn this frame: the picture its cubes are colored from (so see-through ones can be left
	 * out; null if unknown), how finely it's cut into cubes, and how open the gaps between cubes are
	 * (1 up close; they close up farther away, where they'd only flicker as thin dark lines).
	 */
	public record Detail(@Nullable Identifier texture, int level, float open) {
	}

	/** Between these distances (as they look, at the normal view) the gaps between cubes close up. */
	private static final double GAPS_START = 12.0;
	private static final double GAPS_END = 32.0;

	public static Detail detail(final @Nullable Identifier texture, final double distanceSq) {
		if (VoxelRenderer.everyCube) {
			return new Detail(null, 0, 1.0F); // tests only: drawn the 0.6.0 way
		}
		final double seen = Math.sqrt(distanceSq) / zoom;
		final double t = Math.max(0.0, Math.min(1.0, (seen - GAPS_START) / (GAPS_END - GAPS_START)));
		return new Detail(texture, of(distanceSq), (float) (1.0 - t * t * (3.0 - 2.0 * t)));
	}

	public static int byName(final String name) {
		for (int i = 0; i < NAMES.length; i++) {
			if (NAMES[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}
}
