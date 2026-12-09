package com.jaymospowers.client.power.nanite.voxel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.WeakHashMap;
import com.jaymospowers.client.power.nanite.look.Pixels;
import com.jaymospowers.power.nanite.form.NanoTools.Kind;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Where an arm's cubes go when the forearm becomes a tool. The upper arm stays as it is; the forearm's
 * cubes leave their spots and line up into the tool's outline, read straight off the game's own diamond
 * tool picture (so a resource pack's tools change the shape too), held out from a thin wrist the way
 * you hold an item. Nothing is added: a tool is made of exactly the cubes the forearm had, and any left
 * over tuck away inside the grip.
 *
 * Positions are in model pixels, in the arm's own space (y runs down the arm to the hand, -z is the front).
 * Built once per arm box and tool, then cached.
 */
public final class ToolMorph {
	public static final int STRIDE = 8;
	public static final int X = 0;
	public static final int Y = 1;
	public static final int Z = 2;
	/** Half the cube's size (all three sides the same), 0 for a cube tucked away. */
	public static final int HALF = 3;
	/** When (0..{@link #MAX_DELAY} of the change) this cube starts moving. */
	public static final int DELAY = 4;
	/** The one texel the cube shows on every side once it's part of the tool. */
	public static final int U = 5;
	public static final int V = 6;
	/** Which sides to draw: all six for a tool cube, none for a tucked-away one, or {@link #UNCHANGED}. */
	public static final int MASK = 7;
	/** This cube isn't part of the change (the upper arm): draw it exactly as normal. */
	public static final float UNCHANGED = -1.0F;
	public static final float MAX_DELAY = 0.3F;

	/** Size of one picture pixel, in model pixels: a held tool is 0.85 of a block across, as the game holds them. */
	private static final float PIXEL = 0.85F;
	/** In first person it's a little smaller, as the game's own first-person tools are. */
	private static final float PIXEL_FIRST_PERSON = 0.68F;
	/**
	 * Which way the picture's width and height run, in the arm's own space, for a tool held the game's way
	 * (its third-person hold for a tool: turned so the handle points ahead of the fist and the head stands upright).
	 */
	private static final float[] HELD_ALONG = {0.0F, -0.5736F, -0.8192F};
	private static final float[] HELD_UP = {0.0F, 0.8192F, -0.5736F};
	/**
	 * The same for your own arm in first person (the right one; the left is its mirror image): worked out from the
	 * game's first-person arm pose so the picture's height runs up the screen, tipped 30 degrees toward the middle,
	 * and its width leans 30 degrees away from you, so you see the tool's face standing up out of your fist.
	 */
	private static final float[] FP_ALONG = {0.279F, 0.336F, -0.900F};
	private static final float[] FP_UP = {-0.758F, 0.653F, 0.008F};
	/** The elbow can rise at most this far above the arm's middle (the shoulder always stays). */
	private static final int MAX_ELBOW_ROWS = 4;

	public final float[] data;
	/** The dark core of the arm is cut back to here (model y, the elbow) once the forearm has gone into the tool. */
	public final float coreCutY;

	private ToolMorph(final float[] data, final float coreCutY) {
		this.data = data;
		this.coreCutY = coreCutY;
	}

	private static final Map<VoxelCube, ToolMorph[]> CACHE = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<Kind, boolean @Nullable [][]> SHAPES = Collections.synchronizedMap(new java.util.EnumMap<>(Kind.class));
	private static final Map<Kind, @Nullable Outline> OUTLINES = Collections.synchronizedMap(new java.util.EnumMap<>(Kind.class));

	/**
	 * @param builds true for the arm itself (its forearm becomes the tool); false for layers over it (the sleeve, armor),
	 *               whose forearm cubes tuck away into the grip
	 * @param firstPerson the arm you see in first person, where the tool lies flatter so you see its face
	 */
	public static ToolMorph of(final VoxelCube cube, final Kind kind, final boolean builds, final boolean firstPerson) {
		final ToolMorph[] forCube = CACHE.computeIfAbsent(cube, c -> new ToolMorph[Kind.values().length * 4]);
		final int slot = kind.ordinal() * 4 + (builds ? 2 : 0) + (firstPerson ? 1 : 0);
		ToolMorph morph = forCube[slot];
		if (morph == null) {
			morph = build(cube, kind, builds, firstPerson);
			forCube[slot] = morph;
		}
		return morph;
	}

	/** Forgets the shapes (a resource pack may have changed the tool pictures). */
	public static void clear() {
		CACHE.clear();
		SHAPES.clear();
		OUTLINES.clear();
	}

	private static ToolMorph build(final VoxelCube cube, final Kind kind, final boolean builds, final boolean firstPerson) {
		final float[] box = cube.box;
		final float cx = box[0];
		final float cy = box[1];
		final float cz = box[2];
		final float hy = box[4];
		final int n = cube.count;
		final float[] voxels = cube.data;
		final float[] m = new float[n * STRIDE];
		final Outline outline = outline(kind);
		final float bottom = cy + hy;
		// how much of the arm goes: everything below the elbow (the same for the arm, its sleeve and armor)
		final float elbow = outline != null ? cy - outline.elbowRows : cy;

		final List<Integer> moving = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			final int o = i * VoxelCube.STRIDE;
			if (voxels[o + VoxelCube.CENTER + 1] > elbow && voxels[o + VoxelCube.FACES] != 0.0F) {
				moving.add(i);
			} else {
				m[i * STRIDE + MASK] = UNCHANGED;
			}
		}
		// elbow end first: those cubes fill the wrist, the hand's cubes reach out into the tool
		moving.sort((a, b) -> Float.compare(voxels[a * VoxelCube.STRIDE + 1], voxels[b * VoxelCube.STRIDE + 1]));

		final float gripY = bottom - 1.5F;
		final float gripZ = cz - 0.5F;
		final float pixel = firstPerson ? PIXEL_FIRST_PERSON : PIXEL;
		final List<float[]> spots = new ArrayList<>();
		if (builds && outline != null) {
			// a thin wrist from the elbow down to the grip, as thick as the cubes left over allow (up to 2 x 2)
			final int rows = (int) Math.floor(gripY - (elbow + 0.5F)) + 1;
			final int perRow = Math.max(1, Math.min(4, (moving.size() - outline.pixels.length) / Math.max(1, rows)));
			for (float y = elbow + 0.5F; y <= gripY + 0.01F; y += 1.0F) {
				final float[][] ring = {
					{cx - 0.5F, y, cz - 0.5F}, {cx + 0.5F, y, cz + 0.5F}, {cx + 0.5F, y, cz - 0.5F}, {cx - 0.5F, y, cz + 0.5F}
				};
				for (int k = 0; k < perRow; k++) {
					spots.add(perRow == 1 ? new float[] {cx, y, cz} : ring[k]);
				}
			}
			// then the tool's outline, out from the grip (so if anything runs short it's the far tips)
			final float side = cx < 0.0F ? 1.0F : -1.0F; // +1 the right arm, -1 the left (a mirror image)
			for (final int[] p : outline.pixels) {
				final float x;
				final float y;
				final float z;
				if (firstPerson) {
					// your own arm: the tool stands up out of your fist, leaning away, its face toward you
					final float along = (p[0] - outline.gripU) * pixel;
					final float up = (outline.gripV - p[1]) * pixel;
					x = cx + side * (FP_ALONG[0] * along + FP_UP[0] * up);
					y = gripY + FP_ALONG[1] * along + FP_UP[1] * up;
					z = gripZ + FP_ALONG[2] * along + FP_UP[2] * up;
				} else {
					// seen by others: held the way the game holds a tool, the handle out in front of the fist
					// and the head upright at its end (the picture's middle 6 pixels ahead of the hand)
					final float along = (p[0] + 0.5F - 8.0F) * pixel;
					final float up = (8.0F - p[1] - 0.5F) * pixel;
					x = cx;
					y = bottom - 0.5F + HELD_ALONG[1] * along + HELD_UP[1] * up;
					z = cz - 6.0F + HELD_ALONG[2] * along + HELD_UP[2] * up;
				}
				spots.add(new float[] {x, y, z});
			}
		}

		final SplittableRandom random = new SplittableRandom(977L * n + kind.ordinal() * 31L + (builds ? 7 : 0));
		for (int k = 0; k < moving.size(); k++) {
			final int i = moving.get(k);
			final int o = i * VoxelCube.STRIDE;
			final int mo = i * STRIDE;
			final float down = Math.max(0.0F, Math.min(1.0F, (voxels[o + 1] - elbow) / Math.max(1.0F, bottom - elbow)));
			m[mo + DELAY] = MAX_DELAY * (0.55F * (float) random.nextDouble() + 0.45F * down);
			// the texel it shows from now on: its first visible side's
			final int faces = (int) voxels[o + VoxelCube.FACES];
			int face = 0;
			while (face < VoxelCube.FACE_COUNT - 1 && (faces & (1 << face)) == 0) {
				face++;
			}
			m[mo + U] = voxels[o + VoxelCube.UV + face * 2];
			m[mo + V] = voxels[o + VoxelCube.UV + face * 2 + 1];
			if (k < spots.size()) {
				final float[] spot = spots.get(k);
				m[mo + X] = spot[0];
				m[mo + Y] = spot[1];
				m[mo + Z] = spot[2];
				m[mo + HALF] = pixel * 0.5F;
				m[mo + MASK] = 63.0F;
			} else {
				// more cubes than the tool needs (or a layer over the arm): tucked away inside the grip
				m[mo + X] = cx;
				m[mo + Y] = gripY;
				m[mo + Z] = gripZ;
				m[mo + HALF] = 0.0F;
				m[mo + MASK] = 0.0F;
			}
		}
		return new ToolMorph(m, elbow);
	}

	/**
	 * A tool's outline: its pixels (u, v), nearest the grip first; the grip (the handle's end, the picture's
	 * bottom-left-most pixel); and how many rows above the arm's middle the elbow sits, so that even a slim
	 * arm has enough cubes for the whole outline plus a wrist at least two cubes thick.
	 */
	private record Outline(int[][] pixels, int gripU, int gripV, int elbowRows) {
	}

	private static @Nullable Outline outline(final Kind kind) {
		return OUTLINES.computeIfAbsent(kind, k -> {
			final boolean[][] shape = shape(k);
			if (shape == null) {
				return null;
			}
			int gu = 0;
			int gv = 15;
			int best = Integer.MIN_VALUE;
			final List<int[]> pixels = new ArrayList<>();
			for (int v = 0; v < 16; v++) {
				for (int u = 0; u < 16; u++) {
					if (shape[v][u]) {
						pixels.add(new int[] {u, v});
						if (v - u > best) {
							best = v - u;
							gu = u;
							gv = v;
						}
					}
				}
			}
			final int fu = gu;
			final int fv = gv;
			pixels.sort((a, b) -> Integer.compare((a[0] - fu) * (a[0] - fu) + (a[1] - fv) * (a[1] - fv), (b[0] - fu) * (b[0] - fu) + (b[1] - fv) * (b[1] - fv)));
			// a slim arm (3 x 12 x 4): a ring of 10 cubes per row, a full 12 at the hand end; the grip 1.5 above the hand
			int elbowRows = MAX_ELBOW_ROWS;
			for (int rows = 0; rows <= MAX_ELBOW_ROWS; rows++) {
				final int have = (6 + rows - 1) * 10 + 12;
				final int wristRows = 5 + rows;
				if (have >= pixels.size() + 2 * wristRows + 2) {
					elbowRows = rows;
					break;
				}
			}
			return new Outline(pixels.toArray(new int[0][]), gu, gv, elbowRows);
		});
	}

	/** The tool's outline (16 x 16, row by row), from the game's diamond tool picture, or a plain stand-in. */
	private static boolean @Nullable [][] shape(final Kind kind) {
		return SHAPES.computeIfAbsent(kind, k -> {
			final String name = switch (k) {
				case PICKAXE -> "diamond_pickaxe";
				case AXE -> "diamond_axe";
				case SHOVEL -> "diamond_shovel";
				case HOE -> "diamond_hoe";
				case SWORD -> "diamond_sword";
				case NONE -> null;
			};
			if (name == null) {
				return null;
			}
			final Pixels.Image image = Pixels.read(Identifier.withDefaultNamespace("textures/item/" + name + ".png"));
			final boolean[][] shape = new boolean[16][16];
			if (image != null && image.width() >= 16 && image.height() >= 16) {
				// any size of picture: sample it down to 16 x 16
				for (int v = 0; v < 16; v++) {
					for (int u = 0; u < 16; u++) {
						final int argb = image.at(u * image.width() / 16, v * image.height() / 16);
						shape[v][u] = (argb >>> 24) > 20;
					}
				}
				return shape;
			}
			// no picture: a plain diagonal rod with a bar across its end
			for (int i = 2; i < 14; i++) {
				shape[15 - i][i] = true;
			}
			for (int i = 0; i < 6; i++) {
				shape[2 + i][9 + i] = true;
				shape[2 + i][14 - i] = true;
			}
			return shape;
		});
	}
}
