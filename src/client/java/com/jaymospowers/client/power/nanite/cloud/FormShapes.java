package com.jaymospowers.client.power.nanite.cloud;

import com.jaymospowers.power.nanite.form.Looks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Builds the cube spots for each form. Units: blocks; one cube = one pixel = 1/16 block. */
public final class FormShapes {
	private FormShapes() {
	}

	private static final float PX = 1.0F / 16.0F;

	/** A full block, 16x16x16 cubes on its surface, colored like the real block. Lines up with the block grid. */
	public static FormShape block(final BlockState state, final BlockPos pos) {
		final int size = BlockPalette.SIZE;
		final int[] palette = BlockPalette.colors(state, pos);
		final List<float[]> spots = new ArrayList<>();
		final List<int[]> colors = new ArrayList<>();
		for (int i = 0; i < size; i++) {
			for (int j = 0; j < size; j++) {
				for (int k = 0; k < size; k++) {
					final boolean[] onFace = {i == 0, i == size - 1, j == 0, j == size - 1, k == 0, k == size - 1};
					if (!(onFace[0] || onFace[1] || onFace[2] || onFace[3] || onFace[4] || onFace[5])) {
						continue;
					}
					final int[] faceColors = new int[6];
					int main = 0;
					for (int face : new int[] {4, 5, 0, 1, 3, 2}) {
						if (onFace[face]) {
							final int c = palette[paletteIndex(face, i, j, k, size)];
							if (c != 0) {
								main = c;
								break;
							}
						}
					}
					if (main == 0) {
						continue; // fully see-through spot (glass, leaves gaps): no cube
					}
					for (int face = 0; face < 6; face++) {
						final int c = onFace[face] ? palette[paletteIndex(face, i, j, k, size)] : 0;
						faceColors[face] = c != 0 ? c : main;
					}
					spots.add(new float[] {-0.5F + (i + 0.5F) * PX, (j + 0.5F) * PX, -0.5F + (k + 0.5F) * PX});
					colors.add(faceColors);
				}
			}
		}
		final float[] flat = new float[spots.size() * 3];
		final int[] flatColors = new int[spots.size() * 6];
		for (int s = 0; s < spots.size(); s++) {
			System.arraycopy(spots.get(s), 0, flat, s * 3, 3);
			System.arraycopy(colors.get(s), 0, flatColors, s * 6, 6);
		}
		return new FormShape(flat, PX * 0.5F, new int[spots.size()], flatColors, 0.0F, 0.5F, 0.0F, false, false, false);
	}

	private static int paletteIndex(final int face, final int i, final int j, final int k, final int size) {
		final int axis = face / 2;
		final int a = axis == 0 ? j : i;
		final int b = axis == 2 ? j : k;
		return face * size * size + b * size + a;
	}

	/** The body becomes a boat: a floor, low walls, and a paddle on each side. Turns with the body. */
	public static FormShape boat() {
		final Builder b = new Builder();
		final int halfWidth = 9;
		final int halfLength = 14;
		final int wallTop = 7;
		for (int x = -halfWidth; x < halfWidth; x++) {
			for (int z = -halfLength; z < halfLength; z++) {
				b.add(x + 0.5F, 0.5F, z + 0.5F, FormShape.STATIC);
				final boolean rim = x == -halfWidth || x == halfWidth - 1 || z == -halfLength || z == halfLength - 1;
				if (rim) {
					for (int y = 1; y < wallTop; y++) {
						b.add(x + 0.5F, y + 0.5F, z + 0.5F, FormShape.STATIC);
					}
				}
			}
		}
		paddle(b, FormShape.LEFT_PADDLE, 1.0F);
		paddle(b, FormShape.RIGHT_PADDLE, -1.0F);
		return b.build(PX * 0.5F, null, 0.0F, 0.06F, 0.0F, true, false);
	}

	/** Pivot point of a boat paddle (form space, blocks), for the rowing animation. */
	public static float paddlePivotX(final int group) {
		return (group == FormShape.LEFT_PADDLE ? 9.5F : -9.5F) * PX;
	}

	public static final float PADDLE_PIVOT_Y = 7.5F * PX;

	/** An oar resting on the rim: the shaft reaches out and down over the side, the blade dips into the water. */
	private static void paddle(final Builder b, final int group, final float side) {
		final float pivotX = paddlePivotX(group) / PX;
		final float pivotY = PADDLE_PIVOT_Y / PX;
		for (int step = 0; step < 11; step++) {
			b.add(pivotX + side * step * 0.8F, pivotY - step * 0.62F, 0.0F, group);
		}
		for (int step = 11; step < 16; step++) {
			for (int w = -1; w <= 1; w++) {
				b.add(pivotX + side * step * 0.8F, pivotY - step * 0.62F, w, group);
			}
		}
	}

	/**
	 * The body becomes a glider: a swept wing whose tips angle up into a shallow V (so it reads
	 * from behind), with a ridge down the middle. Head at the nose, feet at the tail.
	 * Turns with the body and tilts (partly) with looking up and down.
	 */
	public static FormShape glider() {
		final Builder b = new Builder();
		final int nose = 12;
		final int tail = -10;
		final float halfSpanAtTail = 22.0F;
		final float tipRise = 0.3F; // pixels up per pixel out from the middle (about 17 degrees)
		for (int z = tail; z <= nose; z++) {
			final float fromNose = (nose - z) / (float) (nose - tail);
			final float halfSpan = Math.max(1.0F, halfSpanAtTail * fromNose);
			for (int x = (int) -halfSpan; x < (int) halfSpan; x++) {
				final float cx = x + 0.5F;
				final float rise = Math.abs(cx) * tipRise;
				b.add(cx, 0.5F + rise, z + 0.5F, FormShape.STATIC);
				b.add(cx, 1.5F + rise, z + 0.5F, FormShape.STATIC);
			}
		}
		// a ridge along the middle on top, and a keel underneath
		for (int z = tail; z <= nose - 2; z++) {
			b.add(0.5F, 2.5F, z + 0.5F, FormShape.STATIC);
			b.add(-0.5F, 2.5F, z + 0.5F, FormShape.STATIC);
		}
		for (int z = tail; z <= nose - 4; z++) {
			b.add(0.5F, -0.5F, z + 0.5F, FormShape.STATIC);
			b.add(-0.5F, -0.5F, z + 0.5F, FormShape.STATIC);
		}
		return b.build(PX * 0.5F, null, 0.0F, 0.06F, 0.0F, true, true, true);
	}

	/** The glider in the wings picked for the suit's look (Looks.WINGS_...): the usual swept wing, a bat's, a bird's, a jet's. */
	public static FormShape glider(final int wings) {
		return switch (wings) {
			case Looks.WINGS_BAT -> batWings();
			case Looks.WINGS_BIRD -> birdWings();
			case Looks.WINGS_JET -> jetWings();
			default -> glider();
		};
	}

	/**
	 * A bat's wings: wide, a little swept, the trailing edge scalloped between long fingers (each a ridge from the shoulder out to
	 * a point of the edge), the tips angled up into a shallow V.
	 */
	private static FormShape batWings() {
		final Builder b = new Builder();
		final float tipRise = 0.28F;
		for (int x = -24; x < 24; x++) {
			final float cx = x + 0.5F;
			final float out = Math.abs(cx);
			final float lead = 8.0F - out * 0.18F;
			// between the fingers (out 0, 8, 16, 24) the edge curves in toward the front
			final float trail = -7.0F + 5.0F * Math.abs(Mth.sin(out * Mth.PI / 8.0F)) + out * 0.05F;
			final float rise = out * tipRise;
			for (int z = (int) Math.floor(trail); z <= (int) Math.floor(lead); z++) {
				b.add(cx, 0.5F + rise, z + 0.5F, FormShape.STATIC);
				b.add(cx, 1.5F + rise, z + 0.5F, FormShape.STATIC);
			}
			// the fingers: ridges from the shoulder to each point of the edge
			for (int finger = 1; finger <= 3; finger++) {
				final float tipOut = finger * 8.0F;
				final float along = 7.0F - (7.0F + 7.0F - tipOut * 0.05F) * (out / tipOut);
				if (out <= tipOut && out > tipOut - 8.0F - 1.0F && Math.abs(out / tipOut) <= 1.0F) {
					b.add(cx, 2.5F + rise, (float) Math.floor(along) + 0.5F, FormShape.STATIC);
				}
			}
		}
		// the head out front and a short body under the middle
		for (int z = 8; z <= 12; z++) {
			b.add(0.5F, 1.5F, z + 0.5F, FormShape.STATIC);
			b.add(-0.5F, 1.5F, z + 0.5F, FormShape.STATIC);
		}
		for (int z = -6; z <= 6; z++) {
			b.add(0.5F, -0.5F, z + 0.5F, FormShape.STATIC);
			b.add(-0.5F, -0.5F, z + 0.5F, FormShape.STATIC);
		}
		return b.build(PX * 0.5F, null, 0.0F, 0.06F, 0.0F, true, true, true);
	}

	/**
	 * A bird's wings: broad and rounded, the long flight feathers at each tip spread apart like fingers, and a fanned tail
	 * behind.
	 */
	private static FormShape birdWings() {
		final Builder b = new Builder();
		final float tipRise = 0.22F;
		for (int x = -26; x < 26; x++) {
			final float cx = x + 0.5F;
			final float out = Math.abs(cx);
			final float rise = out * tipRise;
			if (out < 17.0F) {
				// the inner wing: rounded at the front, straight behind
				final float lead = 7.0F - out * out * 0.008F;
				for (int z = -3; z <= (int) Math.floor(lead); z++) {
					b.add(cx, 0.5F + rise, z + 0.5F, FormShape.STATIC);
					b.add(cx, 1.5F + rise, z + 0.5F, FormShape.STATIC);
				}
			} else {
				// the flight feathers: four, a gap between each, swept back the further out
				final int feather = (int) ((out - 17.0F) / 2.25F);
				if ((out - 17.0F) - feather * 2.25F > 1.5F) {
					continue;
				}
				final float back = (out - 17.0F) * 0.35F;
				for (int z = (int) Math.floor(-2.0F - back); z <= (int) Math.floor(4.5F - back - feather * 0.6F); z++) {
					b.add(cx, 0.5F + rise, z + 0.5F, FormShape.STATIC);
				}
			}
		}
		// the head, and the tail fanned out behind
		for (int z = 7; z <= 12; z++) {
			b.add(0.5F, 1.5F, z + 0.5F, FormShape.STATIC);
			b.add(-0.5F, 1.5F, z + 0.5F, FormShape.STATIC);
		}
		for (int z = -12; z <= -4; z++) {
			final float half = 1.5F + (-4 - z) * 0.55F;
			for (int x = (int) -half; x < (int) half; x++) {
				b.add(x + 0.5F, 1.0F, z + 0.5F, FormShape.STATIC);
			}
		}
		return b.build(PX * 0.5F, null, 0.0F, 0.06F, 0.0F, true, true, true);
	}

	/** A jet's: a long body with a pointed nose, swept wings, small tail wings and a fin standing up at the back. */
	private static FormShape jetWings() {
		final Builder b = new Builder();
		// the body: 4 across, 3 high, pointed at the nose
		for (int z = -13; z <= 14; z++) {
			final float half = z > 9 ? Math.max(0.5F, 2.0F - (z - 9) * 0.35F) : 2.0F;
			for (int x = (int) -Math.ceil(half); x < (int) Math.ceil(half); x++) {
				for (int y = 0; y < (z > 11 ? 2 : 3); y++) {
					b.add(x + 0.5F, y + 0.5F, z + 0.5F, FormShape.STATIC);
				}
			}
		}
		// the wings: swept back, narrowing toward the tips
		for (int x = 2; x < 20; x++) {
			final float out = x + 0.5F;
			final float lead = 5.0F - (out - 2.0F) * 0.7F;
			final float chord = 8.0F - (out - 2.0F) * 0.3F;
			for (int z = (int) Math.floor(lead - chord); z <= (int) Math.floor(lead); z++) {
				b.add(out, 1.0F, z + 0.5F, FormShape.STATIC);
				b.add(-out, 1.0F, z + 0.5F, FormShape.STATIC);
			}
		}
		// the tail wings, and the fin
		for (int x = 2; x < 8; x++) {
			final float out = x + 0.5F;
			for (int z = -13; z <= (int) Math.floor(-9.0F - (out - 2.0F) * 0.5F); z++) {
				b.add(out, 1.0F, z + 0.5F, FormShape.STATIC);
				b.add(-out, 1.0F, z + 0.5F, FormShape.STATIC);
			}
		}
		for (int y = 3; y < 8; y++) {
			for (int z = -13; z <= -9 - (y - 3) / 2; z++) {
				b.add(0.5F, y + 0.5F, z + 0.5F, FormShape.STATIC);
				b.add(-0.5F, y + 0.5F, z + 0.5F, FormShape.STATIC);
			}
		}
		return b.build(PX * 0.5F, null, 0.0F, 0.06F, 0.0F, true, true, true);
	}

	/** A splash pad on the ground when landing a big fall. */
	public static FormShape cushion() {
		final Builder b = new Builder();
		final int radius = 14;
		for (int x = -radius; x < radius; x++) {
			for (int z = -radius; z < radius; z++) {
				final float dx = x + 0.5F;
				final float dz = z + 0.5F;
				final float distance = (float) Math.sqrt(dx * dx + dz * dz);
				if (distance > radius) {
					continue;
				}
				b.add(dx, 0.5F, dz, FormShape.STATIC);
				if (distance < radius * 0.7F) {
					b.add(dx, 1.5F, dz, FormShape.STATIC);
				}
				if (distance < radius * 0.35F) {
					b.add(dx, 2.5F, dz, FormShape.STATIC);
				}
			}
		}
		return b.build(PX * 0.5F, null, 0.0F, 0.08F, 0.0F, false, false);
	}

	/** Squeezed into a low blob half a block tall, as small as the body gets. */
	public static FormShape squeeze() {
		// a low rounded blob (as wide as a half block, a little longer than wide), only its skin: the cubes that have
		// open space next to them
		final Builder b = new Builder();
		final float rx = 4.6F;
		final float ry = 3.9F;
		final float rz = 5.2F;
		for (int i = -5; i <= 5; i++) {
			for (int j = 0; j <= 8; j++) {
				for (int k = -6; k <= 6; k++) {
					if (inBlob(i, j, k, rx, ry, rz) && (!inBlob(i + 1, j, k, rx, ry, rz) || !inBlob(i - 1, j, k, rx, ry, rz)
						|| !inBlob(i, j + 1, k, rx, ry, rz) || !inBlob(i, j - 1, k, rx, ry, rz)
						|| !inBlob(i, j, k + 1, rx, ry, rz) || !inBlob(i, j, k - 1, rx, ry, rz))) {
						b.add(i, j + 0.5F, k, FormShape.STATIC);
					}
				}
			}
		}
		return b.build(PX * 0.5F, null, 0.0F, 0.25F, 0.0F, true, false);
	}

	/** Inside the squeeze's blob: a squashed ball sitting on the ground (pixels from its bottom middle)? */
	private static boolean inBlob(final int i, final int j, final int k, final float rx, final float ry, final float rz) {
		if (j < 0) {
			return false;
		}
		final float x = i / rx;
		final float y = (j + 0.5F - ry) / ry;
		final float z = k / rz;
		// flatter underneath (it rests on the ground) than on top
		return x * x + (y < 0.0F ? y * y * y * y : y * y) + z * z <= 1.0F;
	}

	/** Collects spots given in pixels; stores them in blocks. */
	private static final class Builder {
		private final List<float[]> spots = new ArrayList<>();
		private final List<Integer> groups = new ArrayList<>();

		void add(final float xPx, final float yPx, final float zPx, final int group) {
			this.spots.add(new float[] {xPx * PX, yPx * PX, zPx * PX});
			this.groups.add(group);
		}

		FormShape build(
			final float half, final int @Nullable [] colors, final float hideX, final float hideY, final float hideZ,
			final boolean turnsWithBody, final boolean tiltsWithLook
		) {
			return this.build(half, colors, hideX, hideY, hideZ, turnsWithBody, tiltsWithLook, false);
		}

		FormShape build(
			final float half, final int @Nullable [] colors, final float hideX, final float hideY, final float hideZ,
			final boolean turnsWithBody, final boolean tiltsWithLook, final boolean headFirst
		) {
			final float[] flat = new float[this.spots.size() * 3];
			final int[] group = new int[this.spots.size()];
			for (int i = 0; i < this.spots.size(); i++) {
				System.arraycopy(this.spots.get(i), 0, flat, i * 3, 3);
				group[i] = this.groups.get(i);
			}
			return new FormShape(flat, half, group, colors, hideX, hideY, hideZ, turnsWithBody, tiltsWithLook, headFirst);
		}
	}
}
