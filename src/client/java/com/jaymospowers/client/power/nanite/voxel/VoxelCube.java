package com.jaymospowers.client.power.nanite.voxel;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.WeakHashMap;
import com.jaymospowers.client.power.nanite.look.Pixels;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * One model box (a ModelPart.Cube) turned into a shell of little cubes, one per texel.
 *
 * Built once per box and cached; every frame only the box's pose changes, so drawing is
 * just "move these cubes", never "work out the cubes again". Positions are in model pixels.
 *
 * Every cube remembers a texel for each of its six sides, so a corner cube shows the front
 * texture from the front and the side texture from the side, exactly like the solid box did.
 *
 * {@link #of(ModelPart.Cube, Identifier, int)} gives the same box as a given texture sees it:
 * sides that would be fully see-through (most of a skin's outer layer) are left out, since the
 * game would throw those pixels away anyway, and at a "level" above 0 neighboring cubes merge into
 * bigger ones (2x2x2 texels per cube at level 1, 4x4x4 at level 2) for players far away.
 */
public final class VoxelCube {
	/** Floats stored per cube. */
	public static final int STRIDE = 23;
	public static final int CENTER = 0;      // x, y, z
	public static final int HALF = 3;        // half size x, y, z
	public static final int UV = 6;          // u, v for faces 0..5
	public static final int OUTWARD = 18;    // direction the cube "breathes" in
	public static final int PHASE = 21;      // per-cube timing offset for shimmer
	public static final int FACES = 22;      // bit mask of sides worth drawing (inward-facing and see-through sides are skipped)

	/** Face order used everywhere: -X, +X, -Y, +Y, -Z, +Z. */
	public static final int FACE_COUNT = 6;

	/** Matches the "cutout" drawing rule: anything fainter than this isn't drawn at all. */
	private static final int VISIBLE_ALPHA = 26;

	private static final VoxelCube EMPTY = new VoxelCube(new float[0], 0, null, 1, new float[6]);
	private static final Map<ModelPart.Cube, VoxelCube> CACHE = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<ModelPart.Cube, Map<Key, VoxelCube>> SEEN = Collections.synchronizedMap(new WeakHashMap<>());
	/** Pictures read for {@link #of(ModelPart.Cube, Identifier, int)} (a missing one is remembered as {@link #NO_IMAGE}). */
	private static final Map<Identifier, Pixels.Image> IMAGES = new HashMap<>();
	private static final Pixels.Image NO_IMAGE = new Pixels.Image(0, 0, new int[0]);

	/** press: how much of a puffed-out box's grow is kept, in hundredths (100: all of it; see {@link VoxelRenderer#press}). */
	private record Key(@Nullable Identifier texture, int level, int press) {
	}

	public final float[] data;
	public final int count;
	/** Texels per cube along an edge (1, or 2 and 4 for far-away players). */
	public final int merge;
	/** The whole box: center xyz, half size xyz (model pixels). */
	public final float[] box;

	/**
	 * A dark block filling the inside of a box (center xyz, half size xyz, u, v), or null.
	 * The shell of cubes is hollow, so without it you could see straight through the gaps.
	 * Only base boxes get one; puffed-out layers (hat, jacket, armor) sit over a base box anyway.
	 */
	public final float @Nullable [] core;

	private VoxelCube(final float[] data, final int count, final float @Nullable [] core, final int merge, final float[] box) {
		this.data = data;
		this.count = count;
		this.core = core;
		this.merge = merge;
		this.box = box;
	}

	/**
	 * How much of its slot a cube fills, so the gaps between cubes stay as thin as between single-texel
	 * cubes when cubes are merged (wider gaps would show as dark lines across a far-away body).
	 */
	public float fill(final float cubeFill, final float open) {
		return 1.0F - (1.0F - cubeFill) * open / this.merge;
	}

	/** Every texel's cube (what forms and transitions are built from). */
	public static VoxelCube of(final ModelPart.Cube cube) {
		return CACHE.computeIfAbsent(cube, c -> build(c, null, 1, 1.0F));
	}

	/**
	 * The box as {@code texture} sees it, at a level of detail: 0 = one cube per texel, 1 = per 2x2x2 texels, 2 = per 4x4x4.
	 * With no texture (or one whose pixels can't be read), nothing is left out.
	 */
	public static VoxelCube of(final ModelPart.Cube cube, final @Nullable Identifier texture, final int level) {
		final int press = Math.round(Math.clamp(VoxelRenderer.press, 0.0F, 1.0F) * 100.0F);
		if (texture == null && level == 0 && press >= 100) {
			return of(cube);
		}
		final Map<Key, VoxelCube> forCube = SEEN.computeIfAbsent(cube, c -> Collections.synchronizedMap(new HashMap<>()));
		return forCube.computeIfAbsent(new Key(texture, level, press),
			key -> build(cube, image(key.texture()), 1 << key.level(), key.press() / 100.0F));
	}

	/** Forgets the pictures and the shells built from them (a skin or resource pack can change between worlds). */
	public static void clearTextured() {
		SEEN.clear();
		synchronized (IMAGES) {
			IMAGES.clear();
		}
	}

	private static Pixels.@Nullable Image image(final @Nullable Identifier texture) {
		if (texture == null) {
			return null;
		}
		synchronized (IMAGES) {
			final Pixels.Image image = IMAGES.computeIfAbsent(texture, id -> {
				final Pixels.Image read = Pixels.read(id);
				return read != null ? read : NO_IMAGE;
			});
			return image == NO_IMAGE ? null : image;
		}
	}

	/**
	 * @param image the picture, to leave out see-through sides and pick merged cubes' colors (null: keep everything)
	 * @param merge texels per cube along each edge (1 = one cube per texel)
	 * @param press how much of the box's grow (how far an armor layer puffs out past the box) is kept
	 */
	private static VoxelCube build(final ModelPart.Cube cube, final Pixels.@Nullable Image image, final int merge, final float press) {
		final ModelPart.Polygon[] polygons = cube.polygons;
		if (polygons.length == 0) {
			return EMPTY;
		}

		// The drawn box, including any "grow" (hat, jacket and armor layers are puffed out a little).
		final float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
		final float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (ModelPart.Polygon polygon : polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				final float[] p = {vertex.x(), vertex.y(), vertex.z()};
				for (int axis = 0; axis < 3; axis++) {
					min[axis] = Math.min(min[axis], p[axis]);
					max[axis] = Math.max(max[axis], p[axis]);
				}
			}
		}

		if (press < 0.995F) {
			// pressed in, so the armor lies close over what's under it instead of standing out round the shoulders and head
			final float[] realMin = {cube.minX, cube.minY, cube.minZ};
			final float[] realMax = {cube.maxX, cube.maxY, cube.maxZ};
			for (int axis = 0; axis < 3; axis++) {
				final float grow = ((max[axis] - min[axis]) - (realMax[axis] - realMin[axis])) * 0.5F;
				if (grow > 0.01F) {
					// (always a little proud, more for an outer piece than an inner one: chest over leggings over you)
					final float kept = Math.min(grow, 0.08F + grow * press);
					min[axis] = realMin[axis] - kept;
					// (the lower edge keeps its whole grow, so each piece still laps over the one below it and no skin
					// shows at the neck, the waist or the wrists)
					max[axis] = realMax[axis] + (axis == 1 ? grow : kept);
				}
			}
		}

		// Texel counts come from the box's real size (before growing), so a puffed-out
		// 8x8x8 hat still gets 8 cubes per edge, each a bit bigger.
		final int[] cells = {
			Math.max(1, Math.round(cube.maxX - cube.minX)),
			Math.max(1, Math.round(cube.maxY - cube.minY)),
			Math.max(1, Math.round(cube.maxZ - cube.minZ))
		};
		final float[] step = {
			(max[0] - min[0]) / cells[0],
			(max[1] - min[1]) / cells[1],
			(max[2] - min[2]) / cells[2]
		};
		// Merged cubes: each covers up to `merge` texels along an edge (the last one in a row may cover fewer).
		final int[] groups = {
			(cells[0] + merge - 1) / merge,
			(cells[1] + merge - 1) / merge,
			(cells[2] + merge - 1) / merge
		};

		final ModelPart.Polygon[] faces = new ModelPart.Polygon[FACE_COUNT];
		for (ModelPart.Polygon polygon : polygons) {
			final int face = faceIndex(polygon.normal());
			if (face >= 0) {
				faces[face] = polygon;
			}
		}

		final int inner = Math.max(0, groups[0] - 2) * Math.max(0, groups[1] - 2) * Math.max(0, groups[2] - 2);
		final int most = groups[0] * groups[1] * groups[2] - inner;
		final float[] data = new float[most * STRIDE];
		final SplittableRandom random = new SplittableRandom(31L * Float.floatToIntBits(min[0]) + 17L * Float.floatToIntBits(min[1]) + Float.floatToIntBits(max[2]));

		final int[] facePreference = {4, 5, 0, 1, 2, 3};
		final float[] faceUv = new float[FACE_COUNT * 2];
		final boolean[] faceSolid = new boolean[FACE_COUNT];
		final float[] center = new float[3];
		final int[] lo = new int[3];
		final int[] hi = new int[3];
		final boolean[] onFace = new boolean[FACE_COUNT];
		int written = 0;

		for (int i = 0; i < groups[0]; i++) {
			for (int j = 0; j < groups[1]; j++) {
				for (int k = 0; k < groups[2]; k++) {
					onFace[0] = i == 0;
					onFace[1] = i == groups[0] - 1;
					onFace[2] = j == 0;
					onFace[3] = j == groups[1] - 1;
					onFace[4] = k == 0;
					onFace[5] = k == groups[2] - 1;
					if (!(onFace[0] || onFace[1] || onFace[2] || onFace[3] || onFace[4] || onFace[5])) {
						continue; // hidden inside the box
					}
					lo[0] = i * merge;
					lo[1] = j * merge;
					lo[2] = k * merge;
					for (int axis = 0; axis < 3; axis++) {
						hi[axis] = Math.min(lo[axis] + merge, cells[axis]);
						center[axis] = min[axis] + (lo[axis] + hi[axis]) * 0.5F * step[axis];
					}

					// each side this cube sits on: the texel it shows there, and whether that's see-through
					boolean anySolid = false;
					for (int face = 0; face < FACE_COUNT; face++) {
						faceSolid[face] = false;
						if (onFace[face] && faces[face] != null) {
							faceSolid[face] = pick(faces[face], face, lo, hi, min, max, step, image, faceUv);
							anySolid |= faceSolid[face];
						}
					}
					if (!anySolid && image != null) {
						continue; // nothing of this cube would show
					}

					// "Main" color, for the sides that don't sit on the box's surface: the texel of the most important face.
					float mainU = Float.NaN;
					float mainV = Float.NaN;
					boolean mainSolid = true;
					for (int face : facePreference) {
						if (onFace[face] && faces[face] != null) {
							mainU = faceUv[face * 2];
							mainV = faceUv[face * 2 + 1];
							mainSolid = image == null || faceSolid[face];
							break;
						}
					}
					if (Float.isNaN(mainU)) {
						final ModelPart.Polygon any = polygons[0];
						mainU = average(any, true);
						mainV = average(any, false);
					}

					final int o = written * STRIDE;
					data[o + CENTER] = center[0];
					data[o + CENTER + 1] = center[1];
					data[o + CENTER + 2] = center[2];
					data[o + HALF] = (hi[0] - lo[0]) * step[0] * 0.5F;
					data[o + HALF + 1] = (hi[1] - lo[1]) * step[1] * 0.5F;
					data[o + HALF + 2] = (hi[2] - lo[2]) * step[2] * 0.5F;

					float ox = 0.0F;
					float oy = 0.0F;
					float oz = 0.0F;
					for (int face = 0; face < FACE_COUNT; face++) {
						if (onFace[face] && faces[face] != null) {
							data[o + UV + face * 2] = faceUv[face * 2];
							data[o + UV + face * 2 + 1] = faceUv[face * 2 + 1];
						} else {
							data[o + UV + face * 2] = mainU;
							data[o + UV + face * 2 + 1] = mainV;
						}
						if (onFace[face]) {
							final int axis = face / 2;
							final float sign = (face % 2 == 0) ? -1.0F : 1.0F;
							if (axis == 0) {
								ox += sign;
							} else if (axis == 1) {
								oy += sign;
							} else {
								oz += sign;
							}
						}
					}
					final float length = (float) Math.sqrt(ox * ox + oy * oy + oz * oz);
					if (length > 1.0E-4F) {
						ox /= length;
						oy /= length;
						oz /= length;
					}
					data[o + OUTWARD] = ox;
					data[o + OUTWARD + 1] = oy;
					data[o + OUTWARD + 2] = oz;
					data[o + PHASE] = (float) (random.nextDouble() * Math.PI * 2.0);

					// A side that points into the box (its opposite side is on the surface) is never seen;
					// a see-through side would be thrown away when drawn, so it's skipped up front.
					int mask = 0;
					for (int face = 0; face < FACE_COUNT; face++) {
						final int opposite = face ^ 1;
						if (!(onFace[face] || !onFace[opposite])) {
							continue;
						}
						final boolean ownTexel = onFace[face] && faces[face] != null;
						if (image != null && (ownTexel ? !faceSolid[face] : !mainSolid)) {
							continue;
						}
						mask |= 1 << face;
					}
					data[o + FACES] = mask;
					written++;
				}
			}
		}

		final boolean puffedOut = (max[0] - min[0]) - (cube.maxX - cube.minX) > 0.01F
			|| (max[1] - min[1]) - (cube.maxY - cube.minY) > 0.01F
			|| (max[2] - min[2]) - (cube.maxZ - cube.minZ) > 0.01F;
		float[] core = null;
		if (!puffedOut && cells[0] >= 2 && cells[1] >= 2 && cells[2] >= 2) {
			final ModelPart.Polygon front = faces[4] != null ? faces[4] : polygons[0];
			core = new float[] {
				(min[0] + max[0]) * 0.5F, (min[1] + max[1]) * 0.5F, (min[2] + max[2]) * 0.5F,
				(max[0] - min[0]) * 0.5F - step[0] * 0.5F,
				(max[1] - min[1]) * 0.5F - step[1] * 0.5F,
				(max[2] - min[2]) * 0.5F - step[2] * 0.5F,
				average(front, true), average(front, false)
			};
		}

		final float[] box = {
			(min[0] + max[0]) * 0.5F, (min[1] + max[1]) * 0.5F, (min[2] + max[2]) * 0.5F,
			(max[0] - min[0]) * 0.5F, (max[1] - min[1]) * 0.5F, (max[2] - min[2]) * 0.5F
		};
		return new VoxelCube(written == most ? data : Arrays.copyOf(data, written * STRIDE), written, core, merge, box);
	}

	/**
	 * The texel a cube shows on one side of the box, written to {@code out[face * 2]}. One cube per texel:
	 * that texel. A merged cube covers several: it shows the one closest to their average color (an actual
	 * pixel of the picture, so colors stay true). Returns whether it's solid (not see-through).
	 */
	private static boolean pick(
		final ModelPart.Polygon polygon, final int face, final int[] lo, final int[] hi, final float[] min, final float[] max,
		final float[] step, final Pixels.@Nullable Image image, final float[] out
	) {
		final int axis = face / 2;
		final int a = axis == 0 ? 1 : 0;
		final int b = axis == 2 ? 1 : 2;
		final float[] point = new float[3];
		final float[] uv = new float[2];
		if (image == null) {
			// no picture: the texel in the middle of the patch
			point[a] = min[a] + ((lo[a] + hi[a] - 1) / 2 + 0.5F) * step[a];
			point[b] = min[b] + ((lo[b] + hi[b] - 1) / 2 + 0.5F) * step[b];
			sample(polygon, face, point, min, max, uv);
			out[face * 2] = uv[0];
			out[face * 2 + 1] = uv[1];
			return true;
		}
		final int count = (hi[a] - lo[a]) * (hi[b] - lo[b]);
		final float[] us = new float[count];
		final float[] vs = new float[count];
		final int[] colors = new int[count];
		int solid = 0;
		long red = 0;
		long green = 0;
		long blue = 0;
		int n = 0;
		for (int p = lo[a]; p < hi[a]; p++) {
			for (int q = lo[b]; q < hi[b]; q++) {
				point[a] = min[a] + (p + 0.5F) * step[a];
				point[b] = min[b] + (q + 0.5F) * step[b];
				sample(polygon, face, point, min, max, uv);
				final int x = Math.max(0, Math.min(image.width() - 1, (int) (uv[0] * image.width())));
				final int y = Math.max(0, Math.min(image.height() - 1, (int) (uv[1] * image.height())));
				final int argb = image.at(x, y);
				us[n] = uv[0];
				vs[n] = uv[1];
				colors[n] = argb;
				n++;
				if ((argb >>> 24) >= VISIBLE_ALPHA) {
					solid++;
					red += (argb >> 16) & 0xFF;
					green += (argb >> 8) & 0xFF;
					blue += argb & 0xFF;
				}
			}
		}
		if (solid == 0) {
			out[face * 2] = us[0];
			out[face * 2 + 1] = vs[0];
			return false;
		}
		// one texel: itself; several: the solid one closest to their average color
		final float avgR = (float) red / solid;
		final float avgG = (float) green / solid;
		final float avgB = (float) blue / solid;
		int best = -1;
		float bestDistance = Float.MAX_VALUE;
		for (int m = 0; m < n; m++) {
			final int argb = colors[m];
			if ((argb >>> 24) < VISIBLE_ALPHA) {
				continue;
			}
			final float dr = ((argb >> 16) & 0xFF) - avgR;
			final float dg = ((argb >> 8) & 0xFF) - avgG;
			final float db = (argb & 0xFF) - avgB;
			final float distance = dr * dr + dg * dg + db * db;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = m;
			}
		}
		out[face * 2] = us[best];
		out[face * 2 + 1] = vs[best];
		// a mostly see-through patch (a skin's outer layer) stays out of a merged cube's side
		return solid * 2 >= count || count == 1;
	}

	/** -X, +X, -Y, +Y, -Z, +Z from a polygon's outward normal (already corrected for mirroring). */
	private static int faceIndex(final Vector3fc normal) {
		if (Math.abs(normal.x()) > 0.5F) {
			return normal.x() < 0.0F ? 0 : 1;
		}
		if (Math.abs(normal.y()) > 0.5F) {
			return normal.y() < 0.0F ? 2 : 3;
		}
		if (Math.abs(normal.z()) > 0.5F) {
			return normal.z() < 0.0F ? 4 : 5;
		}
		return -1;
	}

	/**
	 * Texture coordinate of the point on a face directly over this cube's center.
	 * The face is a rectangle, so this is a plain blend of its four corners' coordinates.
	 */
	private static void sample(
		final ModelPart.Polygon polygon, final int face, final float[] point, final float[] min, final float[] max, final float[] out
	) {
		final int axis = face / 2;
		final int a = axis == 0 ? 1 : 0;
		final int b = axis == 2 ? 1 : 2;
		final float rangeA = max[a] - min[a];
		final float rangeB = max[b] - min[b];
		final float s = rangeA > 1.0E-4F ? (point[a] - min[a]) / rangeA : 0.5F;
		final float t = rangeB > 1.0E-4F ? (point[b] - min[b]) / rangeB : 0.5F;

		float u = 0.0F;
		float v = 0.0F;
		float totalWeight = 0.0F;
		for (ModelPart.Vertex vertex : polygon.vertices()) {
			final float[] p = {vertex.x(), vertex.y(), vertex.z()};
			final boolean highA = rangeA > 1.0E-4F && (p[a] - min[a]) / rangeA > 0.5F;
			final boolean highB = rangeB > 1.0E-4F && (p[b] - min[b]) / rangeB > 0.5F;
			final float weight = (highA ? s : 1.0F - s) * (highB ? t : 1.0F - t);
			u += vertex.u() * weight;
			v += vertex.v() * weight;
			totalWeight += weight;
		}
		if (totalWeight > 1.0E-6F) {
			u /= totalWeight;
			v /= totalWeight;
		}
		out[0] = u;
		out[1] = v;
	}

	private static float average(final ModelPart.Polygon polygon, final boolean wantU) {
		float sum = 0.0F;
		for (ModelPart.Vertex vertex : polygon.vertices()) {
			sum += wantU ? vertex.u() : vertex.v();
		}
		return sum / polygon.vertices().length;
	}
}
