package com.jaymospowers.client;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.WoundMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Dege (2026-12-13): skulls should "crush and splinter and crack from impact" like Visceral Ragdoll Gore's. A caved-in skull
 * ({@link WoundMarks#CRUSHES}, {@link WoundMarks#CORPSE_CRUSHES}) is drawn by breaking the head's box into cubes one skin
 * pixel each (the box's own texture pixels: an 8 by 8 by 8 head is 512 of them), in layers from the outside in: the skin,
 * then the skull's bone, then what's inside it. Each crush knocks a ragged crater out of them where the blow landed: the
 * skin over a wide patch, the bone in a smaller hole in the middle (so a ring of bare, splintered bone shows round it),
 * and what's under the bone deeper still. Cracks run out across the skin from it and through the bone left at its edge.
 * <p>
 * The skin left on the head is drawn in place of the box ({@link #emit}, from {@code Gouges.emit}: the head's box and a hat
 * layer over it with the same shape), each cube's face cut from the head's own texture. The crater's walls and floor are
 * drawn with the body's cut-face texture ({@link Dismembered.CutKind}) by the pit model {@code Gouges.Rig} already draws
 * over the body ({@link InnerCube}): bone from that texture's bone, the rest from its meat.
 * <p>
 * The cubes, the layers and the crater's shape (a squashed, noisy ball whose skin, bone and inside each give way by their
 * own rule, {@link #carve}) are ported from Prosto_Chelovechic's Player: voxel damage (MIT, see
 * {@code licenses/LICENSE_player_voxel_damage}), which does it for player bodies with a model of its own. Here it is built on any
 * box head whose sides are whole pixels; any other head ({@link #caveIn}) has the side the blow landed on bent in instead,
 * pushed in deepest where it struck and shaded darker there, with the cracks drawn darker across it.
 */
public final class SkullCrush {
	/** A box is broken into cubes only when each side is a whole number of pixels, at most this many, and there are no more than this many cubes. */
	static final int MOST_SIDE = 24, MOST_CUBES = 8192;
	/** Where on the cut-face texture the bone is (u0, v0, u1, v1 of 16). */
	static final float[] BONE_UV = {6.0F / 16.0F, 3.0F / 16.0F, 10.0F / 16.0F, 5.0F / 16.0F};
	/** A crack is drawn this much darker. */
	static final float CRACK_SHADE = 0.42F;
	/** Each layer deeper into the crater is drawn this much darker (it gets less light), down to {@link #DEEP_SHADE}. */
	static final float LAYER_SHADE = 0.13F, DEEP_SHADE = 0.5F;

	/** The boxes being drawn crushed this draw, with their craters. */
	private static final Map<ModelPart.Cube, List<Crater>> CRUSHED = new IdentityHashMap<>();
	/** Each box's broken-up cubes for the craters it last had (rebuilt only when they change); a box is a model's or a GeckoLib cube. */
	private static final Map<Object, Cached> CARVES = new WeakHashMap<>();

	/**
	 * One crush on the head's box: where on it (a share of the box each way, from its low corner), which side (the axis, 0 x 1
	 * y 2 z, and plus or minus), how hard (1 to 3) and its seed.
	 */
	record Crater(float fx, float fy, float fz, int axis, int sign, int strength, int seed) {
		float at(int axis) {
			return axis == 0 ? this.fx : axis == 1 ? this.fy : this.fz;
		}
	}

	/** A body's crushed head: the part and box the craters are on, and the craters. */
	record Crushed(Gouges.Target target, List<Crater> craters) {
	}

	private record Cached(List<Crater> craters, @Nullable Carve carve) {
	}

	/**
	 * A box as it's drawn: its sides (corners in pixels), where it is (min x, y, z, max x, y, z, pixels, grown or not) and
	 * how big it was made (pixels, not grown): a model's box ({@link #shape(ModelPart.Cube)}) or a GeckoLib one ({@code SkullCrushGeo}).
	 */
	record Shape(ModelPart.Polygon[] polygons, float[] box, float[] size) {
	}

	private SkullCrush() {
	}

	// ---- where the craters are -------------------------------------------------------------------------------------------

	/** {@code gouged}'s crushes on the head of the model at {@code root}; null if none show (none, or the head is gone). */
	static @Nullable Crushed crushed(ModelPart root, Gouges.Gouged gouged) {
		if (gouged.crushes().isEmpty() || (gouged.lost() & Dismember.HEAD) != 0) {
			return null;
		}
		Gouges.Target target = Gouges.target(root, Dismember.HEAD);
		if (target == null) {
			return null;
		}
		float[] box = box(target.cube());
		List<Crater> craters = new ArrayList<>(gouged.crushes().size());
		for (WoundMarks.Mark mark : gouged.crushes()) {
			Gouges.Hole hole = Gouges.hole(target, mark);
			Vector3f normal = hole.normal();
			int axis = axis(normal.x(), normal.y(), normal.z());
			int sign = (axis == 0 ? normal.x() : axis == 1 ? normal.y() : normal.z()) > 0.0F ? 1 : -1;
			Vector3f centre = hole.centre();
			float fx = share(centre.x(), box[0], box[3]), fy = share(centre.y(), box[1], box[4]), fz = share(centre.z(), box[2], box[5]);
			// (on the side it struck)
			if (axis == 0) {
				fx = sign > 0 ? 1.0F : 0.0F;
			} else if (axis == 1) {
				fy = sign > 0 ? 1.0F : 0.0F;
			} else {
				fz = sign > 0 ? 1.0F : 0.0F;
			}
			craters.add(new Crater(fx, fy, fz, axis, sign, Mth.clamp(mark.depth(), 1, 3), mark.seed()));
		}
		return new Crushed(target, List.copyOf(craters));
	}

	/**
	 * Right after the model animates (from {@code Gouges.punch}): the head's box, and any box over it of the same shape (a
	 * hat layer), are drawn crushed this draw.
	 */
	static void punch(ModelPart root, Gouges.Gouged gouged) {
		Crushed crushed = crushed(root, gouged);
		if (crushed == null || !crushed.target().part().visible) {
			return;
		}
		ModelPart.Cube main = crushed.target().cube();
		for (ModelPart part : Gouges.holed(root, crushed.target().part(), Dismember.HEAD)) {
			for (ModelPart.Cube cube : Gouges.cubes(part)) {
				if (cube == main || sameShape(cube, main)) {
					CRUSHED.put(cube, crushed.craters());
				}
			}
		}
	}

	/** Once the model's drawn: no box is crushed any more. */
	static void clear() {
		if (!CRUSHED.isEmpty()) {
			CRUSHED.clear();
		}
	}

	/** Draws {@code cube} crushed if it is this draw (or the crater's inside); false to leave it to the game. */
	static boolean emit(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		if (cube instanceof InnerCube inner) {
			inner.draw(pose, buffer, light, overlay, color);
			return true;
		}
		if (CRUSHED.isEmpty()) {
			return false;
		}
		List<Crater> craters = CRUSHED.get(cube);
		if (craters == null) {
			return false;
		}
		draw(cube, shape(cube), craters, pose, buffer, light, overlay, color);
		return true;
	}

	/** Draws the box {@code shape} (cached as {@code key}) crushed by {@code craters}: cubes if it breaks into them, bent in if not. */
	static void draw(Object key, Shape shape, List<Crater> craters, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		Carve carve = carve(key, shape, craters);
		if (carve != null) {
			outside(carve, shape, pose, buffer, light, overlay, color);
		} else {
			caveIn(shape, craters, pose, buffer, light, overlay, color);
		}
	}

	/**
	 * For the pit model's copy of the head ({@code Gouges.Rig}): points {@code inner} at the crater's inside on {@code main}
	 * (the head part the copy stands for). False if there's none to draw.
	 */
	static boolean prepare(InnerCube inner, @Nullable Crushed crushed, @Nullable ModelPart main) {
		inner.carve = null;
		if (crushed == null || crushed.target().part() != main) {
			return false;
		}
		ModelPart.Cube cube = crushed.target().cube();
		Carve carve = carve(cube, crushed.craters());
		if (carve == null) {
			return false;
		}
		inner.carve = carve;
		inner.box = box(cube);
		return true;
	}

	// ---- the cubes -------------------------------------------------------------------------------------------------------

	/** The head's box broken into cubes and carved by {@code craters}; null if the box can't be broken up (not whole pixels). */
	static @Nullable Carve carve(ModelPart.Cube cube, List<Crater> craters) {
		return carve(cube, shape(cube), craters);
	}

	/** As {@link #carve(ModelPart.Cube, List)}, for any box, cached as {@code key}. */
	static @Nullable Carve carve(Object key, Shape shape, List<Crater> craters) {
		Cached cached = CARVES.get(key);
		if (cached != null && cached.craters().equals(craters)) {
			return cached.carve();
		}
		int[] n = cells(shape);
		Carve carve = n == null ? null : carve(n[0], n[1], n[2], craters);
		CARVES.put(key, new Cached(craters, carve));
		return carve;
	}

	/** How many cubes {@code shape} breaks into each way, or null if it can't be broken up. */
	private static int @Nullable [] cells(Shape shape) {
		float[] sizes = shape.size();
		int[] n = new int[3];
		for (int i = 0; i < 3; i++) {
			n[i] = Math.round(sizes[i]);
			if (n[i] < 1 || n[i] > MOST_SIDE || Math.abs(sizes[i] - n[i]) > 0.01F) {
				return null;
			}
		}
		if (n[0] * n[1] * n[2] > MOST_CUBES || shape.polygons().length == 0) {
			return null;
		}
		for (ModelPart.Polygon polygon : shape.polygons()) {
			if (polygon.vertices().length != 4) {
				return null;
			}
			float nx = Math.abs(polygon.normal().x()), ny = Math.abs(polygon.normal().y()), nz = Math.abs(polygon.normal().z());
			if (Math.max(nx, Math.max(ny, nz)) < 0.99F) {
				return null;
			}
		}
		return n;
	}

	/**
	 * Carves the craters out of a box of {@code nx} by {@code ny} by {@code nz} cubes (ported from Player: voxel damage's
	 * blast crater): every cube inside a squashed ball round where the blow landed, its edge made ragged by noise, loses its
	 * skin; the bone goes only near the middle and not far in; what's under the bone goes less often the further in and
	 * the further out from the middle it is. Then the bits of the inside the crater doesn't reach are put back (only what
	 * shows through the hole is taken out), and cracks are laid out from it.
	 */
	static Carve carve(int nx, int ny, int nz, List<Crater> craters) {
		Carve carve = new Carve(nx, ny, nz);
		int[] n = {nx, ny, nz};
		for (Crater crater : craters) {
			int axis = crater.axis(), a = (axis + 1) % 3, b = (axis + 2) % 3;
			int s = crater.strength();
			// (a big head takes a bigger crater, a small one a smaller one)
			double scale = Mth.clamp(Math.min(n[a], n[b]) / 8.0, 0.6, 2.0);
			double radius = (1.4 + 0.7 * s) * scale;
			double radiusSq = radius * radius;
			double cx = crater.fx() * nx, cy = crater.fy() * ny, cz = crater.fz() * nz;
			// the way in, from the side it struck
			double stepX = axis == 0 ? -crater.sign() : 0.0, stepY = axis == 1 ? -crater.sign() : 0.0, stepZ = axis == 2 ? -crater.sign() : 0.0;
			int salt = crater.seed() * 31 + s * 7919;
			// (a harder blow breaks a wider hole in the bone and digs further in)
			double boneShare = 0.10 + 0.08 * s, boneIn = Math.max(1.6, radius * (0.35 + 0.08 * s));
			double insideIn = 0.30 + 0.12 * s;
			for (int x = 0; x < nx; x++) {
				for (int y = 0; y < ny; y++) {
					for (int z = 0; z < nz; z++) {
						int index = carve.index(x, y, z);
						if (carve.gone.get(index)) {
							continue;
						}
						double dx = x + 0.5 - cx, dy = y + 0.5 - cy, dz = z + 0.5 - cz;
						double inward = dx * stepX + dy * stepY + dz * stepZ;
						if (inward < -0.55) {
							continue;
						}
						double ragged = noise(x, y, z, salt) * 0.55;
						double warpedSq = dx * dx * 1.18 + dy * dy * 0.92 + dz * dz * 1.18;
						// (how far out from the middle, leaving out how far in)
						double acrossSq = warpedSq - (axis == 0 ? dx * dx * 1.18 : axis == 1 ? dy * dy * 0.92 : dz * dz * 1.18);
						double allowedSq = radiusSq * (0.70 + ragged);
						int layer = carve.layer(x, y, z);
						if (warpedSq > allowedSq) {
							// (just outside it, the skin splits)
							if (layer == 0 && warpedSq <= allowedSq * 1.7 && noise(x, y, z, salt + 13) < 0.45) {
								carve.cracked.set(index);
							}
							continue;
						}
						boolean taken;
						if (layer == 0) {
							taken = true;
						} else if (layer == 1) {
							taken = acrossSq <= radiusSq * (boneShare + ragged * 0.1) && inward <= boneIn;
						} else {
							double limit = radius * (insideIn + ragged * 0.16);
							if (inward > limit) {
								taken = false;
							} else {
								double edge = 1.0 - Math.min(1.0, Math.sqrt(warpedSq) / Math.max(1.0E-4, radius));
								double in = 1.0 - Math.min(1.0, Math.max(0.0, inward) / Math.max(1.0E-4, limit + 0.1));
								double share = Mth.clamp(0.18 + edge * 0.58 + in * 0.18 + ragged * 0.08, 0.16, 0.92);
								taken = noise(x, y, z, salt + 57) <= share;
							}
						}
						if (taken) {
							carve.gone.set(index);
							carve.cracked.clear(index);
						} else if (layer == 1 && noise(x, y, z, salt + 91) < 0.45) {
							// the bone left round the hole is split
							carve.cracked.set(index);
						}
					}
				}
			}
			cracks(carve, n, crater, radius, salt);
		}
		carve.reach();
		return carve;
	}

	/** Lays {@code 3 + strength} cracks out across the skin of the side {@code crater} struck, from its edge outward. */
	private static void cracks(Carve carve, int[] n, Crater crater, double radius, int salt) {
		int axis = crater.axis(), a = (axis + 1) % 3, b = (axis + 2) % 3;
		int slab = crater.sign() > 0 ? n[axis] - 1 : 0;
		double ca = crater.at(a) * n[a], cb = crater.at(b) * n[b];
		int rays = 3 + crater.strength();
		double start = noise(0, 0, 0, salt + 3) * (Math.PI * 2.0);
		for (int r = 0; r < rays; r++) {
			double angle = start + r * (Math.PI * 2.0) / rays + (noise(r, 1, 0, salt) - 0.5) * 0.9;
			double length = radius * (1.4 + noise(r, 2, 0, salt));
			double wobble = 0.0;
			for (double t = radius * 0.6; t <= length; t += 0.5) {
				wobble += (noise(r, (int) (t * 4.0), 3, salt) - 0.5) * 0.35;
				double pa = ca + t * Math.cos(angle + wobble), pb = cb + t * Math.sin(angle + wobble);
				int ia = Mth.floor(pa), ib = Mth.floor(pb);
				if (ia < 0 || ib < 0 || ia >= n[a] || ib >= n[b]) {
					break;
				}
				int[] v = new int[3];
				v[axis] = slab;
				v[a] = ia;
				v[b] = ib;
				int index = carve.index(v[0], v[1], v[2]);
				if (!carve.gone.get(index)) {
					carve.cracked.set(index);
				}
			}
		}
	}

	/** Noise 0 to 1 for a cube (the hash is Player: voxel damage's). */
	private static double noise(int x, int y, int z, int salt) {
		int value = x * 734287 + y * 912271 + z * 438289 + salt;
		value ^= value >>> 16;
		value *= 0x45D9F3B;
		value ^= value >>> 15;
		return (value & Integer.MAX_VALUE) / (double) Integer.MAX_VALUE;
	}

	/** A box broken into cubes: which are knocked out, which are cracked, and the crater's inside faces (made once). */
	static final class Carve {
		final int[] n;
		final BitSet gone, cracked;
		/** Whether the side (axis times 2, plus 1 for the plus side) has a cube knocked out or cracked. */
		final boolean[] touched = new boolean[6];
		float @Nullable [] faces;

		Carve(int nx, int ny, int nz) {
			this.n = new int[] {nx, ny, nz};
			this.gone = new BitSet(nx * ny * nz);
			this.cracked = new BitSet(nx * ny * nz);
		}

		int index(int x, int y, int z) {
			return (x * this.n[1] + y) * this.n[2] + z;
		}

		boolean inside(int x, int y, int z) {
			return x >= 0 && y >= 0 && z >= 0 && x < this.n[0] && y < this.n[1] && z < this.n[2];
		}

		/** How far in a cube is: 0 the skin, 1 the bone, then what's inside. */
		int layer(int x, int y, int z) {
			return Math.min(Math.min(Math.min(x, this.n[0] - 1 - x), Math.min(y, this.n[1] - 1 - y)), Math.min(z, this.n[2] - 1 - z));
		}

		/** Puts back every knocked-out cube the outside can't reach through the others, and notes which sides were touched. */
		void reach() {
			BitSet reached = new BitSet(this.gone.size());
			ArrayDeque<int[]> open = new ArrayDeque<>();
			for (int x = 0; x < this.n[0]; x++) {
				for (int y = 0; y < this.n[1]; y++) {
					for (int z = 0; z < this.n[2]; z++) {
						int index = index(x, y, z);
						if (this.gone.get(index) && layer(x, y, z) == 0) {
							reached.set(index);
							open.add(new int[] {x, y, z});
						}
					}
				}
			}
			int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
			while (!open.isEmpty()) {
				int[] at = open.poll();
				for (int[] step : steps) {
					int x = at[0] + step[0], y = at[1] + step[1], z = at[2] + step[2];
					if (!inside(x, y, z)) {
						continue;
					}
					int index = index(x, y, z);
					if (this.gone.get(index) && !reached.get(index)) {
						reached.set(index);
						open.add(new int[] {x, y, z});
					}
				}
			}
			this.gone.and(reached);
			for (int x = 0; x < this.n[0]; x++) {
				for (int y = 0; y < this.n[1]; y++) {
					for (int z = 0; z < this.n[2]; z++) {
						int index = index(x, y, z);
						if (!this.gone.get(index) && !this.cracked.get(index)) {
							continue;
						}
						if (x == 0) {
							this.touched[0] = true;
						}
						if (x == this.n[0] - 1) {
							this.touched[1] = true;
						}
						if (y == 0) {
							this.touched[2] = true;
						}
						if (y == this.n[1] - 1) {
							this.touched[3] = true;
						}
						if (z == 0) {
							this.touched[4] = true;
						}
						if (z == this.n[2] - 1) {
							this.touched[5] = true;
						}
					}
				}
			}
		}

		/**
		 * The crater's inside, laid out in {@code box} (min x, y, z, max x, y, z, pixels): every face between a cube that's
		 * left and one knocked out, facing into the hole. Twenty floats a face: its four corners, its texel (u0, v0, u1, v1),
		 * its normal, and how bright it is.
		 */
		float[] inside(float[] box) {
			if (this.faces != null) {
				return this.faces;
			}
			List<float[]> faces = new ArrayList<>();
			float[] size = {(box[3] - box[0]) / this.n[0], (box[4] - box[1]) / this.n[1], (box[5] - box[2]) / this.n[2]};
			for (int x = 0; x < this.n[0]; x++) {
				for (int y = 0; y < this.n[1]; y++) {
					for (int z = 0; z < this.n[2]; z++) {
						int index = index(x, y, z);
						if (this.gone.get(index)) {
							continue;
						}
						int[] v = {x, y, z};
						for (int axis = 0; axis < 3; axis++) {
							for (int sign = -1; sign <= 1; sign += 2) {
								int[] w = {x, y, z};
								w[axis] += sign;
								if (!inside(w[0], w[1], w[2]) || !this.gone.get(index(w[0], w[1], w[2]))) {
									continue;
								}
								faces.add(face(box, size, v, axis, sign, layer(x, y, z), this.cracked.get(index), index));
							}
						}
					}
				}
			}
			float[] all = new float[faces.size() * 20];
			for (int i = 0; i < faces.size(); i++) {
				System.arraycopy(faces.get(i), 0, all, i * 20, 20);
			}
			this.faces = all;
			return all;
		}

		private static float[] face(float[] box, float[] size, int[] v, int axis, int sign, int layer, boolean cracked, int index) {
			int a = (axis + 1) % 3, b = (axis + 2) % 3;
			float[] f = new float[20];
			float plane = box[axis] + (v[axis] + (sign > 0 ? 1 : 0)) * size[axis];
			float a0 = box[a] + v[a] * size[a], a1 = a0 + size[a], b0 = box[b] + v[b] * size[b], b1 = b0 + size[b];
			float[][] corners = {{a0, b0}, {a1, b0}, {a1, b1}, {a0, b1}};
			for (int k = 0; k < 4; k++) {
				float[] p = new float[3];
				p[axis] = plane;
				p[a] = corners[k][0];
				p[b] = corners[k][1];
				f[k * 3] = p[0];
				f[k * 3 + 1] = p[1];
				f[k * 3 + 2] = p[2];
			}
			// the skin's torn edge, the bone, or the inside: one texel of the cut-face texture's own, picked per cube
			float[] uv = layer == 0 ? Gouges.WALL_UV : layer == 1 ? BONE_UV : Gouges.FLOOR_UV;
			int wide = Math.max(1, Math.round((uv[2] - uv[0]) * 16.0F)), tall = Math.max(1, Math.round((uv[3] - uv[1]) * 16.0F));
			int pick = (int) (noise(index, axis, sign, 0x5EED) * wide * tall);
			float u0 = uv[0] + pick % wide / 16.0F, v0 = uv[1] + pick / wide % tall / 16.0F;
			f[12] = u0;
			f[13] = v0;
			f[14] = u0 + 1.0F / 16.0F;
			f[15] = v0 + 1.0F / 16.0F;
			f[16] = axis == 0 ? sign : 0.0F;
			f[17] = axis == 1 ? sign : 0.0F;
			f[18] = axis == 2 ? sign : 0.0F;
			float bright = Math.max(DEEP_SHADE, 1.0F - LAYER_SHADE * Math.max(0, layer - 1));
			f[19] = cracked ? bright * CRACK_SHADE : bright;
			return f;
		}
	}

	// ---- drawing ---------------------------------------------------------------------------------------------------------

	/**
	 * Draws the skin left on {@code cube}: each side the crater or a crack touches is laid out cube by cube (runs of whole
	 * cubes along a row as one piece), the cubes knocked out left open and the cracked ones darker; the other sides as they are.
	 */
	private static void outside(Carve carve, Shape shape, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		float[] box = shape.box();
		int[] n = carve.n;
		for (ModelPart.Polygon polygon : shape.polygons()) {
			int axis = axis(polygon.normal().x(), polygon.normal().y(), polygon.normal().z());
			float along = axis == 0 ? polygon.normal().x() : axis == 1 ? polygon.normal().y() : polygon.normal().z();
			int sign = along > 0.0F ? 1 : -1;
			ModelPart.Vertex[] at = corners(polygon, box, axis);
			if (at == null || !carve.touched[axis * 2 + (sign > 0 ? 1 : 0)]) {
				Gouges.put(pose, buffer, polygon, light, overlay, color);
				continue;
			}
			int a = (axis + 1) % 3, b = (axis + 2) % 3;
			int slab = sign > 0 ? n[axis] - 1 : 0;
			int[] slots = slots(polygon, at);
			Vector3f normal = pose.transformNormal(polygon.normal().x(), polygon.normal().y(), polygon.normal().z(), new Vector3f());
			int[] v = new int[3];
			v[axis] = slab;
			for (int j = 0; j < n[b]; j++) {
				v[b] = j;
				int i = 0;
				while (i < n[a]) {
					v[a] = i;
					int index = carve.index(v[0], v[1], v[2]);
					if (carve.gone.get(index)) {
						i++;
						continue;
					}
					boolean cracked = carve.cracked.get(index);
					int end = i + 1;
					while (!cracked && end < n[a]) {
						v[a] = end;
						int next = carve.index(v[0], v[1], v[2]);
						if (carve.gone.get(next) || carve.cracked.get(next)) {
							break;
						}
						end++;
					}
					cell(pose, buffer, at, slots, (float) i / n[a], (float) end / n[a], (float) j / n[b], (float) (j + 1) / n[b], null,
						cracked ? shade(color, CRACK_SHADE) : color, light, overlay, normal);
					i = end;
				}
			}
		}
	}

	/**
	 * The fallback for a head that can't be broken into cubes: the side each blow landed on is laid out in a fine grid and
	 * pushed in, deepest where it struck and none at the side's edges, darker the deeper it goes, cracks darker still.
	 */
	private static void caveIn(Shape shape, List<Crater> craters, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay,
		int color) {
		float[] box = shape.box();
		for (ModelPart.Polygon polygon : shape.polygons()) {
			int axis = axis(polygon.normal().x(), polygon.normal().y(), polygon.normal().z());
			float along = axis == 0 ? polygon.normal().x() : axis == 1 ? polygon.normal().y() : polygon.normal().z();
			int sign = along > 0.0F ? 1 : -1;
			List<Crater> on = new ArrayList<>(craters.size());
			for (Crater crater : craters) {
				if (crater.axis() == axis && crater.sign() == sign) {
					on.add(crater);
				}
			}
			ModelPart.Vertex[] at = on.isEmpty() ? null : corners(polygon, box, axis);
			if (at == null) {
				Gouges.put(pose, buffer, polygon, light, overlay, color);
				continue;
			}
			int a = (axis + 1) % 3, b = (axis + 2) % 3;
			float wide = box[a + 3] - box[a], tall = box[b + 3] - box[b], thick = box[axis + 3] - box[axis];
			int ga = Mth.clamp(Mth.ceil(wide), 2, 16), gb = Mth.clamp(Mth.ceil(tall), 2, 16);
			float scale = Mth.clamp(Math.min(wide, tall) / 8.0F, 0.6F, 2.0F);
			// how far in each point of the grid is pushed (pixels)
			float[][] push = new float[ga + 1][gb + 1];
			float deepest = 0.0F;
			for (int i = 0; i <= ga; i++) {
				for (int j = 0; j <= gb; j++) {
					float fa = (float) i / ga, fb = (float) j / gb;
					float in = 0.0F;
					for (Crater crater : on) {
						float radius = (1.2F + 0.6F * crater.strength()) * scale;
						float depth = Math.min((0.5F + 0.45F * crater.strength()) * scale, thick * 0.45F);
						float da = (fa - crater.at(a)) * wide, db = (fb - crater.at(b)) * tall;
						float r = (float) Math.sqrt(da * da + db * db) * (1.0F + 0.25F * ((float) noise(i, j, 0, crater.seed()) - 0.5F));
						if (r < radius) {
							float q = 1.0F - r * r / (radius * radius);
							in += depth * q * q;
						}
					}
					float edge = Math.min(Math.min(fa * wide, (1.0F - fa) * wide), Math.min(fb * tall, (1.0F - fb) * tall));
					push[i][j] = in * Mth.clamp(edge / 0.75F, 0.0F, 1.0F);
					deepest = Math.max(deepest, push[i][j]);
				}
			}
			int[] slots = slots(polygon, at);
			Vector3f normal = pose.transformNormal(polygon.normal().x(), polygon.normal().y(), polygon.normal().z(), new Vector3f());
			float[] inward = {axis == 0 ? -sign : 0.0F, axis == 1 ? -sign : 0.0F, axis == 2 ? -sign : 0.0F};
			for (int i = 0; i < ga; i++) {
				for (int j = 0; j < gb; j++) {
					float[] pushes = {push[i][j], push[i + 1][j], push[i][j + 1], push[i + 1][j + 1]};
					float mid = (pushes[0] + pushes[1] + pushes[2] + pushes[3]) * 0.25F;
					float bright = deepest <= 0.0F ? 1.0F : 1.0F - 0.45F * mid / deepest;
					if (mid > 0.05F && crack(on, (i + 0.5F) / ga, (j + 0.5F) / gb, wide, tall, scale, a, b)) {
						bright *= CRACK_SHADE;
					}
					cell(pose, buffer, at, slots, (float) i / ga, (float) (i + 1) / ga, (float) j / gb, (float) (j + 1) / gb,
						new float[] {pushes[0] * inward[0], pushes[0] * inward[1], pushes[0] * inward[2], pushes[1] * inward[0], pushes[1] * inward[1],
							pushes[1] * inward[2], pushes[2] * inward[0], pushes[2] * inward[1], pushes[2] * inward[2], pushes[3] * inward[0],
							pushes[3] * inward[1], pushes[3] * inward[2]},
						bright >= 0.999F ? color : shade(color, bright), light, overlay, normal);
				}
			}
		}
	}

	/** Whether a point of a bent-in side (shares across and down it) lies on one of the cracks running out from a crater. */
	private static boolean crack(List<Crater> on, float fa, float fb, float wide, float tall, float scale, int a, int b) {
		for (Crater crater : on) {
			float da = (fa - crater.at(a)) * wide, db = (fb - crater.at(b)) * tall;
			float r = (float) Math.sqrt(da * da + db * db);
			float radius = (1.2F + 0.6F * crater.strength()) * scale;
			if (r < radius * 0.35F || r > radius * 1.5F) {
				continue;
			}
			int rays = 3 + crater.strength();
			double start = noise(0, 0, 0, crater.seed() * 31 + crater.strength() * 7919 + 3) * (Math.PI * 2.0);
			double angle = Math.atan2(db, da) - start;
			double off = Math.abs(Math.sin(angle * rays * 0.5));
			if (off * r < 0.45F) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Draws one piece of a side, the share {@code a0} to {@code a1} across and {@code b0} to {@code b1} down it, its corners
	 * and texture taken from the side's own and in the same turn (so it faces the same way and shows the skin that was
	 * there). {@code shift} moves each corner (low-low, high-low, low-high, high-high, three floats each, pixels) when given.
	 */
	private static void cell(PoseStack.Pose pose, VertexConsumer buffer, ModelPart.Vertex[] at, int[] slots, float a0, float a1, float b0, float b1,
		float @Nullable [] shift, int color, int light, int overlay, Vector3f normal) {
		Matrix4f matrix = pose.pose();
		Vector3f scratch = new Vector3f();
		for (int k = 0; k < 4; k++) {
			int slot = slots[k];
			float fa = (slot & 1) == 0 ? a0 : a1, fb = (slot & 2) == 0 ? b0 : b1;
			float x = lerp2(at[0].x(), at[1].x(), at[2].x(), at[3].x(), fa, fb);
			float y = lerp2(at[0].y(), at[1].y(), at[2].y(), at[3].y(), fa, fb);
			float z = lerp2(at[0].z(), at[1].z(), at[2].z(), at[3].z(), fa, fb);
			if (shift != null) {
				x += shift[slot * 3];
				y += shift[slot * 3 + 1];
				z += shift[slot * 3 + 2];
			}
			float u = lerp2(at[0].u(), at[1].u(), at[2].u(), at[3].u(), fa, fb);
			float v = lerp2(at[0].v(), at[1].v(), at[2].v(), at[3].v(), fa, fb);
			Vector3f p = matrix.transformPosition(x / 16.0F, y / 16.0F, z / 16.0F, scratch);
			buffer.addVertex(p.x(), p.y(), p.z(), color, u, v, overlay, light, normal.x(), normal.y(), normal.z());
		}
	}

	/**
	 * A side's corners by where they are on it: low or high across ({@code (axis + 1) % 3}) and down ({@code (axis + 2) % 3}),
	 * at index across + 2 down. Null if they don't make a rectangle that way.
	 */
	private static ModelPart.Vertex @Nullable [] corners(ModelPart.Polygon polygon, float[] box, int axis) {
		ModelPart.Vertex[] corners = polygon.vertices();
		if (corners.length != 4) {
			return null;
		}
		int a = (axis + 1) % 3, b = (axis + 2) % 3;
		if (box[a + 3] - box[a] < 0.01F || box[b + 3] - box[b] < 0.01F) {
			return null;
		}
		ModelPart.Vertex[] at = new ModelPart.Vertex[4];
		for (ModelPart.Vertex corner : corners) {
			int slot = slot(corner, box, a, b);
			if (at[slot] != null) {
				return null;
			}
			at[slot] = corner;
		}
		return at;
	}

	/** For each of the side's own corners, in its own order, which of {@link #corners}' slots it is. */
	private static int[] slots(ModelPart.Polygon polygon, ModelPart.Vertex[] at) {
		ModelPart.Vertex[] corners = polygon.vertices();
		int[] slots = new int[4];
		for (int k = 0; k < 4; k++) {
			for (int slot = 0; slot < 4; slot++) {
				if (at[slot] == corners[k]) {
					slots[k] = slot;
				}
			}
		}
		return slots;
	}

	private static int slot(ModelPart.Vertex corner, float[] box, int a, int b) {
		float pa = coord(corner, a), pb = coord(corner, b);
		int low = pa - box[a] > (box[a + 3] - box[a]) * 0.5F ? 1 : 0;
		int high = pb - box[b] > (box[b + 3] - box[b]) * 0.5F ? 1 : 0;
		return low + 2 * high;
	}

	private static float coord(ModelPart.Vertex vertex, int axis) {
		return axis == 0 ? vertex.x() : axis == 1 ? vertex.y() : vertex.z();
	}

	/** A model's box as a {@link Shape}. */
	static Shape shape(ModelPart.Cube cube) {
		return new Shape(cube.polygons, box(cube), new float[] {cube.maxX - cube.minX, cube.maxY - cube.minY, cube.maxZ - cube.minZ});
	}

	/** The box {@code cube} is drawn as, grown or not (min x, y, z, max x, y, z, pixels), from its corners. */
	static float[] box(ModelPart.Cube cube) {
		float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (ModelPart.Polygon polygon : cube.polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				box[0] = Math.min(box[0], vertex.x());
				box[1] = Math.min(box[1], vertex.y());
				box[2] = Math.min(box[2], vertex.z());
				box[3] = Math.max(box[3], vertex.x());
				box[4] = Math.max(box[4], vertex.y());
				box[5] = Math.max(box[5], vertex.z());
			}
		}
		if (box[0] > box[3]) {
			return new float[] {cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ};
		}
		return box;
	}

	private static boolean sameShape(ModelPart.Cube cube, ModelPart.Cube main) {
		return Math.abs(cube.minX - main.minX) < 1.0E-3F && Math.abs(cube.minY - main.minY) < 1.0E-3F && Math.abs(cube.minZ - main.minZ) < 1.0E-3F
			&& Math.abs(cube.maxX - main.maxX) < 1.0E-3F && Math.abs(cube.maxY - main.maxY) < 1.0E-3F && Math.abs(cube.maxZ - main.maxZ) < 1.0E-3F;
	}

	private static int axis(float x, float y, float z) {
		float ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
		return ax >= ay && ax >= az ? 0 : ay >= az ? 1 : 2;
	}

	private static float share(float at, float low, float high) {
		return high - low < 1.0E-4F ? 0.5F : Mth.clamp((at - low) / (high - low), 0.0F, 1.0F);
	}

	/** Across a rectangle whose corners are (low, low), (high, low), (low, high), (high, high). */
	private static float lerp2(float c00, float c10, float c01, float c11, float fa, float fb) {
		return Mth.lerp(fb, Mth.lerp(fa, c00, c10), Mth.lerp(fa, c01, c11));
	}

	/** {@code color} (ARGB) darkened to {@code bright} of itself, its alpha kept. */
	static int shade(int color, float bright) {
		int r = Math.round((color >> 16 & 0xFF) * bright), g = Math.round((color >> 8 & 0xFF) * bright), b = Math.round((color & 0xFF) * bright);
		return color & 0xFF000000 | Mth.clamp(r, 0, 255) << 16 | Mth.clamp(g, 0, 255) << 8 | Mth.clamp(b, 0, 255);
	}

	/**
	 * The crater's inside, on the pit model's copy of the head ({@code Gouges.Rig}), drawn in the body's cut-face texture:
	 * the walls and floor of every cube knocked out, each drawn both ways round so it shows whichever way a render type culls.
	 */
	static final class InnerCube extends ModelPart.Cube {
		@Nullable Carve carve;
		float[] box = new float[6];

		InnerCube() {
			super(0, 0, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, false, 16.0F, 16.0F, EnumSet.allOf(Direction.class));
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer builder, int lightCoords, int overlayCoords, int color) {
			draw(pose, builder, lightCoords, overlayCoords, color);
		}

		void draw(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
			if (this.carve != null) {
				inside(this.carve, this.box, pose, buffer, light, overlay, color);
			}
		}
	}

	/** Draws the crater's inside of {@code carve}, laid out in {@code box}, both ways round (for the pit model and GeckoLib's head). */
	static void inside(Carve carve, float[] box, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		float[] faces = carve.inside(box);
		Matrix4f matrix = pose.pose();
		Vector3f scratch = new Vector3f();
		Vector3f normal = new Vector3f();
		for (int f = 0; f + 20 <= faces.length; f += 20) {
			int tint = shade(color, faces[f + 19]);
			float u0 = faces[f + 12], v0 = faces[f + 13], u1 = faces[f + 14], v1 = faces[f + 15];
			float[] us = {u0, u1, u1, u0}, vs = {v0, v0, v1, v1};
			for (int side = 1; side >= -1; side -= 2) {
				pose.transformNormal(faces[f + 16] * side, faces[f + 17] * side, faces[f + 18] * side, normal);
				for (int k = 0; k < 4; k++) {
					int c = side > 0 ? k : 3 - k;
					Vector3f p = matrix.transformPosition(faces[f + c * 3] / 16.0F, faces[f + c * 3 + 1] / 16.0F, faces[f + c * 3 + 2] / 16.0F, scratch);
					buffer.addVertex(p.x(), p.y(), p.z(), tint, us[c], vs[c], overlay, light, normal.x(), normal.y(), normal.z());
				}
			}
		}
	}
}
