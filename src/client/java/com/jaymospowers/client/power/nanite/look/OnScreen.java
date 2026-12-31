package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.SneakZoom;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** Where a place in the world is on your screen, by the field of view the world is really drawn with (zoom, sprint and all). */
public final class OnScreen {
	private OnScreen() {
	}

	/** Where on the screen (gui pixels), or null when it's behind you. */
	public static float @Nullable [] at(final Camera camera, final Vec3 at, final int w, final int h) {
		final Vec3 way = at.subtract(camera.position());
		final float ahead = dot(way, camera.forwardVector());
		if (ahead < 0.05F) {
			return null;
		}
		final double tanUp = Math.tan(Math.toRadians(SneakZoom.drawnFov()) / 2.0);
		final double tanSide = tanUp * w / h;
		return new float[] {(float) (w / 2.0 - dot(way, camera.leftVector()) / ahead / tanSide * (w / 2.0)),
			(float) (h / 2.0 - dot(way, camera.upVector()) / ahead / tanUp * (h / 2.0))};
	}

	/** The same, held {@code inset} pixels in from the edge for a place out of view (or behind you: on the side it's nearer to turning to). */
	public static float[] held(final Camera camera, final Vec3 at, final int w, final int h, final int inset) {
		final float[] seen = at(camera, at, w, h);
		if (seen == null) {
			final Vec3 way = at.subtract(camera.position());
			final double up = dot(way, camera.upVector());
			final double ahead = Math.max(1.0, Math.abs(dot(way, camera.forwardVector())));
			return new float[] {dot(way, camera.leftVector()) > 0.0F ? inset : w - inset,
				(float) Math.clamp(h / 2.0 - Math.clamp(up / ahead, -1.0, 1.0) * (h / 2.0 - inset), inset, h - inset)};
		}
		final float dx = seen[0] - w / 2.0F;
		final float dy = seen[1] - h / 2.0F;
		final float scale = Math.min(Math.abs((w / 2.0F - inset) / (dx == 0.0F ? 1.0E-4F : dx)), Math.abs((h / 2.0F - inset) / (dy == 0.0F ? 1.0E-4F : dy)));
		return new float[] {w / 2.0F + dx * Math.min(1.0F, scale), h / 2.0F + dy * Math.min(1.0F, scale)};
	}

	private static float dot(final Vec3 way, final Vector3fc axis) {
		return (float) (way.x * axis.x() + way.y * axis.y() + way.z * axis.z());
	}
}
