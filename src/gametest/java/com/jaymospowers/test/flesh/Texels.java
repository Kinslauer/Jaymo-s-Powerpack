package com.jaymospowers.test.flesh;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Test-only: which part of a box its texture really shows. A robe, hat or coat is often a big box most of whose texels are
 * empty; the game drops those (alpha under a tenth), so they can't be seen passing through anything.
 */
final class Texels {
	/** Corners in order round the face: x, y, z (blocks, the box's own space), u, v (0 to 1). */
	record Face(float[][] corners) {
	}

	private record Alpha(int width, int height, boolean[] shown) {
	}

	private static final int LEAST_ALPHA = 26;
	private static final Map<String, Alpha> ALPHA = new HashMap<>();
	private static final Map<Object, Map<String, float[]>> KNOWN = new WeakHashMap<>();
	private static final float[] UNKNOWN = {};

	private Texels() {
	}

	/** The bounds of what shows of {@code box} in {@code texture}: null if that texture can't be read, all zero if nothing shows. */
	static float[] shown(final Object box, final String texture, final java.util.function.Supplier<Iterable<Face>> faces) {
		final float[] found = KNOWN.computeIfAbsent(box, key -> new HashMap<>()).computeIfAbsent(texture, key -> {
			final Alpha alpha = ALPHA.computeIfAbsent(texture, Texels::read);
			return alpha.width == 0 ? UNKNOWN : bounds(alpha, faces.get());
		});
		return found == UNKNOWN ? null : found;
	}

	private static Alpha read(final String texture) {
		final Alpha none = new Alpha(0, 0, new boolean[0]);
		// (an atlas holds many pictures, and its boxes' places in it aren't the plain file's)
		if (!texture.contains(":") || texture.contains("atlas")) {
			return none;
		}
		final Identifier id = Identifier.tryParse(texture);
		if (id == null) {
			return none;
		}
		final Minecraft client = Minecraft.getInstance();
		final var file = client.getResourceManager().getResource(id);
		if (file.isPresent()) {
			try (var in = file.get().open(); NativeImage image = NativeImage.read(in)) {
				return alpha(image);
			} catch (IOException e) {
				return none;
			}
		}
		return client.getTextureManager().getTexture(id) instanceof DynamicTexture made && made.getPixels() != null ? alpha(made.getPixels()) : none;
	}

	private static Alpha alpha(final NativeImage image) {
		final int[] pixels = image.getPixels();
		final boolean[] shown = new boolean[pixels.length];
		for (int i = 0; i < pixels.length; i++) {
			shown[i] = pixels[i] >>> 24 >= LEAST_ALPHA;
		}
		return new Alpha(image.getWidth(), image.getHeight(), shown);
	}

	private static float[] bounds(final Alpha alpha, final Iterable<Face> faces) {
		final float[] out = {1e9F, 1e9F, 1e9F, -1e9F, -1e9F, -1e9F};
		for (Face face : faces) {
			// a texel's place on the face, by the two edges that leave its first corner
			final float[] a = face.corners[0], b = face.corners[1], d = face.corners[3];
			final float bu = b[3] - a[3], bv = b[4] - a[4], du = d[3] - a[3], dv = d[4] - a[4], area = bu * dv - bv * du;
			if (Math.abs(area) < 1e-12F) {
				continue;
			}
			float u0 = 1e9F, v0 = 1e9F, u1 = -1e9F, v1 = -1e9F;
			for (float[] c : face.corners) {
				u0 = Math.min(u0, c[3]);
				v0 = Math.min(v0, c[4]);
				u1 = Math.max(u1, c[3]);
				v1 = Math.max(v1, c[4]);
			}
			final int w = alpha.width, h = alpha.height;
			for (int y = (int) Math.floor(v0 * h + 0.01F); y < v1 * h - 0.01F; y++) {
				for (int x = (int) Math.floor(u0 * w + 0.01F); x < u1 * w - 0.01F; x++) {
					if (!alpha.shown[Math.floorMod(y, h) * w + Math.floorMod(x, w)]) {
						continue;
					}
					for (int corner = 0; corner < 4; corner++) {
						final float u = Math.clamp((float) (x + (corner & 1)) / w, u0, u1) - a[3], v = Math.clamp((float) (y + (corner >> 1)) / h, v0, v1) - a[4];
						final float s = (u * dv - v * du) / area, t = (bu * v - bv * u) / area;
						Recorder.grow(out, a[0] + (b[0] - a[0]) * s + (d[0] - a[0]) * t, a[1] + (b[1] - a[1]) * s + (d[1] - a[1]) * t,
							a[2] + (b[2] - a[2]) * s + (d[2] - a[2]) * t);
					}
				}
			}
		}
		return out[3] < out[0] ? new float[6] : out;
	}
}
