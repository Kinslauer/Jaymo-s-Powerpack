/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/TornMesh.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: cut from any model's own boxes, varied per tear, a blade's clean cut, and bodies of bone, stone and the rest.
 */
package com.jaymoskitchen.client.gore.torn;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The torn end of a limb, in the limb's own space (model pixels, like a {@code ModelPart}'s boxes: y down from the
 * pivot), as quads ready to draw: what stays on the body ({@link Part#STUMP}: the top of the limb down to its tear) or the
 * limb thrown off ({@link Part#SEVERED}: from there to the hand or foot). For the head: the neck left on top of the
 * torso, or the neck under a severed head (the head itself is the model's own). Built once per box, tear, variant, kind
 * and gore setting, then cached.
 * <p>
 * Nothing is cut flat. The limb is split into columns half a pixel across; each ends at its own length, so the tear is
 * a ragged, stepped surface. The outer ring is the skin, wrapped in the body's own texture, torn along a wavy edge with a
 * few flaps hanging past it and a raw band along it; inside, the flesh bulges past the skin, in bundles; the bone sticks
 * out further, its end showing the marrow, a splinter beside it; strands of sinew hang out, lumps of flesh cling to the
 * edge. The outer layer (sleeve or trouser leg) is a thin shell torn elsewhere than the skin, so the cloth looks ripped.
 * Every tear is its own: the seed (the body's) and the limb pick how ragged it is, how many flaps, bundles, sinews and
 * lumps. A blade's cut ({@code clean}) is short and even instead: the skin, cloth, flesh and bone all cut at the same
 * height, the bone cut through with its marrow showing, a thin raw edge. A skeleton's bone cracks and splinters instead;
 * stone, metal, slime, magma, snow, wood and spirit tear the same ragged way all through in what they're made of
 * ({@link TornKind}). Without gore, the same shape stays but every face shows the skin's own colours, darker inside: no
 * flesh, no bone, no red.
 * <p>
 * The neck is torn the same way, a column 4 pixels across in the colours of the chin: on the torso, a short ragged collar
 * with the hole the spine left at its back; under a severed head, a longer piece, the windpipe at its front and a socket
 * at its back where the spine came out. A blade's chop leaves the spine's cut end flush in a level collar.
 */
public final class TornMesh {
	public enum Part {
		STUMP, SEVERED
	}

	/** Which texture a quad is drawn with: the body's (its limb, or its outer layer) or the torn ends' sheet. */
	public enum Layer {
		SKIN, SLEEVE, GORE
	}

	/** The parts a body tears at: the four limbs and the head (its neck). */
	public enum Piece {
		RIGHT_ARM(true, true), LEFT_ARM(true, false), RIGHT_LEG(false, true), LEFT_LEG(false, false), HEAD(false, false);

		final boolean arm, right;

		Piece(boolean arm, boolean right) {
			this.arm = arm;
			this.right = right;
		}

		boolean isHead() {
			return this == HEAD;
		}

		/** The piece of a part bit (head 1, right arm 2, left arm 4, right leg 8, left leg 16), or null. */
		public static @Nullable Piece of(int bit) {
			return switch (bit) {
				case 1 -> HEAD;
				case 2 -> RIGHT_ARM;
				case 4 -> LEFT_ARM;
				case 8 -> RIGHT_LEG;
				case 16 -> LEFT_LEG;
				default -> null;
			};
		}
	}

	/** A quad: four corners of {x, y, z, u, v} (model pixels; u and v from 0 to 1 over its texture), its normal and colour (ARGB). */
	public record Quad(float[][] corners, Vector3fc normal, int color) {
	}

	private record Key(Piece piece, Object box, int seed, Part part, boolean gore, boolean clean, TornKind kind) {
	}

	/** Where the spine runs through the neck (model pixels, about its middle): the columns it leaves a hole in, if the neck is this wide. */
	private static final float SPINE_HOLE_NECK = 3.0F;
	private static final float SPINE_HOLE_MIN_X = -1.0F, SPINE_HOLE_MAX_X = 1.0F, SPINE_HOLE_MIN_Z = -0.5F, SPINE_HOLE_MAX_Z = 1.5F;

	private static final Map<Key, TornMesh> CACHE = new HashMap<>();
	/** Meshes kept at most (one per body, limb and setting): past it they're all built again as they're needed. */
	private static final int MAX_CACHED = 512;
	/** The columns' width: half a skin pixel. */
	private static final float CELL = 0.5F;
	private static final float INSIDE_SHADE = 0.8F, PLAIN_INSIDE_SHADE = 0.6F, PLAIN_END_SHADE = 0.72F;
	/** How far the gore's lighting normals are tilted upwards. */
	private static final float WET_LIFT = 1.2F;

	private final Map<Layer, List<Quad>> quads = new EnumMap<>(Layer.class);
	/** What {@link TornDraw} draws this mesh as, made the first time (so drawing it makes nothing new). */
	@Nullable Object drawn;

	private TornMesh() {
		for (Layer layer : Layer.values()) {
			this.quads.put(layer, new ArrayList<>());
		}
	}

	/**
	 * A limb's torn end. {@code seed} is the variant: the same for every client (from the body's id), so that everyone
	 * sees the same tear.
	 */
	public static TornMesh limb(Piece piece, TornShape.Limb box, int seed, Part part, boolean gore, boolean clean, TornKind kind) {
		return of(new Key(piece, box, seed, part, gore, clean, kind));
	}

	/** A torn neck: the collar on the torso ({@link Part#STUMP}) or the neck under a severed head ({@link Part#SEVERED}). */
	public static TornMesh neck(TornShape.Neck neck, int seed, Part part, boolean gore, boolean clean, TornKind kind) {
		return of(new Key(Piece.HEAD, neck, seed, part, gore, clean, kind));
	}

	private static TornMesh of(Key key) {
		TornMesh mesh = CACHE.get(key);
		if (mesh == null) {
			if (CACHE.size() > MAX_CACHED) {
				CACHE.clear();
			}
			mesh = new Builder(key).build();
			CACHE.put(key, mesh);
		}
		return mesh;
	}

	/** Forgets every mesh (the models they were cut from were remade). */
	static void forget() {
		CACHE.clear();
	}

	public List<Quad> quads(Layer layer) {
		return this.quads.get(layer);
	}

	// --- Building ---

	/** The six sides of a box, named along the limb: towards the tear, towards the kept end, and around. */
	private enum Side {
		END, BASE, X_MIN, X_MAX, Z_MIN, Z_MAX
	}

	/** What a face shows. */
	private enum Look {
		SKIN,
		SLEEVE,
		/** The cloth's cut edge and back: the texels of its outer face along the edge. */
		SLEEVE_EDGE,
		/** Without gore, the inside: the skin's texels from the face's own direction (the limb's top for ends), darker. */
		PLAIN,
		GORE
	}

	private static final class Builder {
		private final Part part;
		private final boolean gore, clean, head;
		private final TornKind kind;
		private final TornKind.Style style;
		/** Whether the piece goes down (+y) from its kept end to the tear: a limb's stump, a head's neck. */
		private final boolean downward;
		private final boolean arm;
		private final RandomSource random;
		private final float x0, x1, z0, z1, top, bottom;
		/** Nominal length of the piece, from its kept end to the tear. */
		private final float length;
		private final SkinMap skin;
		/** The outer layer, if the body has one on this limb, and how far it stands off it. */
		private final @Nullable SkinMap sleeve;
		private final float shell;
		/** The side against the torso, never seen (stumps of arms only). */
		private final @Nullable Side hidden;
		private final int columnsX, columnsZ;
		/** Whether the neck is wide enough to have held a spine. */
		private final boolean spineHole;
		/** Each column's length, from the kept end. */
		private final float[][] columns;
		/** Where the mesh is moved to once built (a neck's place on the torso or under the head). */
		private final float offsetX, offsetY, offsetZ;
		/** This tear's own measure of how ragged it is, and how many of each thing it has. */
		private final float jag;
		private final int flaps, bundles, sinews, chunks;
		private final TornMesh mesh = new TornMesh();

		Builder(Key key) {
			this.part = key.part();
			this.gore = key.gore();
			this.clean = key.clean();
			this.kind = key.kind();
			this.style = this.kind.style();
			Piece piece = key.piece();
			this.head = piece.isHead();
			this.arm = piece.arm;
			this.random = RandomSource.create(key.seed() * 31L + piece.ordinal() * 2L + this.part.ordinal());
			this.downward = (this.part == Part.STUMP) != this.head;
			float width;
			if (key.box() instanceof TornShape.Neck neck) {
				width = neck.width();
				this.x0 = -width / 2.0F;
				this.z0 = -width / 2.0F;
				this.z1 = width / 2.0F;
				// the torso's collar stands up from the torso's top; the head's neck hangs from inside the head
				this.top = -TornTuning.NECK_INSIDE;
				this.bottom = 0.0F;
				this.length = this.part == Part.STUMP ? TornTuning.NECK_STUMP : TornTuning.NECK_INSIDE + TornTuning.NECK_HANG;
				this.skin = neck.chin();
				this.sleeve = null;
				this.shell = 0.0F;
				this.offsetX = neck.x();
				this.offsetY = neck.y();
				this.offsetZ = neck.z();
			} else {
				TornShape.Limb box = (TornShape.Limb) key.box();
				this.x0 = box.x0();
				width = box.x1() - box.x0();
				this.z0 = box.z0();
				this.z1 = box.z1();
				this.top = box.top();
				this.bottom = box.bottom();
				this.length = this.part == Part.STUMP ? box.tear() - this.top : this.bottom - box.tear();
				this.skin = box.skin();
				this.sleeve = box.outer();
				this.shell = box.shell();
				this.offsetX = 0.0F;
				this.offsetY = 0.0F;
				this.offsetZ = 0.0F;
			}
			this.x1 = this.x0 + width;
			this.spineHole = this.head && width >= SPINE_HOLE_NECK && this.style != TornKind.Style.SOLID;
			this.hidden = this.part == Part.STUMP && this.arm ? (piece.right ? Side.X_MAX : Side.X_MIN) : null;
			this.columnsX = Math.max(1, Math.round(width / CELL));
			this.columnsZ = Math.max(1, Math.round((this.z1 - this.z0) / CELL));
			this.columns = new float[this.columnsX][this.columnsZ];
			// every tear its own: how ragged, and how much of each it shows
			this.jag = 0.75F + 0.5F * this.random.nextFloat();
			boolean collar = this.head && this.part == Part.STUMP;
			this.flaps = this.clean || collar || this.style == TornKind.Style.BONE ? 0 : 1 + this.random.nextInt(TornTuning.SKIN_FLAPS);
			this.bundles = this.clean || this.style == TornKind.Style.BONE ? 0 : 2 + this.random.nextInt(TornTuning.MUSCLE_BUNDLES - 1);
			this.sinews = this.clean || this.style != TornKind.Style.FLESH ? 0 : 1 + this.random.nextInt(TornTuning.SINEWS);
			this.chunks = this.clean || this.style == TornKind.Style.BONE ? 0 : 2 + this.random.nextInt(TornTuning.CHUNKS - 1);
		}

		TornMesh build() {
			shapeColumns();
			for (int i = 0; i < this.columnsX; i++) {
				for (int k = 0; k < this.columnsZ; k++) {
					column(i, k);
				}
			}
			if (!this.head) {
				// the kept end: the top of the shoulder or hip, or the underside of the hand or foot
				face(Side.BASE, this.x0, this.x1, 0, 0, this.z0, this.z1, Look.SKIN, null, null, 1.0F);
				if (this.sleeve != null) {
					sleeve();
				}
			}
			if (this.gore) {
				float boneEnd = this.length;
				if (this.style == TornKind.Style.FLESH) {
					boneEnd = this.head ? windpipe() : bone();
					// sinews hang: none stand up out of the collar on the torso
					if ((!this.head || this.part == Part.SEVERED) && hasInside()) {
						sinews();
					}
				} else if (this.style == TornKind.Style.BONE && !this.clean && hasInside()) {
					splinters();
				}
				chunks(boneEnd);
			}
			if (this.offsetX != 0.0F || this.offsetY != 0.0F || this.offsetZ != 0.0F) {
				for (List<Quad> layer : this.mesh.quads.values()) {
					for (Quad quad : layer) {
						for (float[] corner : quad.corners()) {
							corner[0] += this.offsetX;
							corner[1] += this.offsetY;
							corner[2] += this.offsetZ;
						}
					}
				}
			}
			return this.mesh;
		}

		// --- Columns: skin around, flesh inside ---

		private void shapeColumns() {
			List<int[]> ring = ringOrder();
			if (this.clean) {
				// a blade's cut: everything at the one height, the flesh a little proud of the skin
				for (int i = 0; i < this.columnsX; i++) {
					for (int k = 0; k < this.columnsZ; k++) {
						boolean inside = !isRing(i, k);
						this.columns[i][k] = this.length + (inside && this.gore && this.style == TornKind.Style.FLESH ? TornTuning.CLEAN_FLESH : 0.0F);
					}
				}
				return;
			}
			// around the ring, a wavy edge in half pixels, and a few flaps hanging past it
			float[] edge = smoothNoise(ring.size(), 2);
			float jagged = (this.head ? TornTuning.NECK_JAG : TornTuning.SKIN_JAG) * this.jag * (this.style == TornKind.Style.BONE ? 1.2F : 1.0F);
			for (int p = 0; p < ring.size(); p++) {
				int[] cell = ring.get(p);
				this.columns[cell[0]][cell[1]] = this.length + snap(edge[p] * jagged);
			}
			for (int f = 0; f < this.flaps; f++) {
				int start = this.random.nextInt(ring.size());
				float extra = snap(between(TornTuning.FLAP_MIN, TornTuning.FLAP_MAX));
				int width = 1 + this.random.nextInt(2);
				for (int p = 0; p < width; p++) {
					int[] cell = ring.get((start + p) % ring.size());
					this.columns[cell[0]][cell[1]] += extra - p * CELL;
				}
			}
			// inside, the flesh, past the skin's edge (just ragged without gore), with a few bundles further out
			float bulge = this.gore ? TornTuning.FLESH_BULGE * this.jag : CELL * 2;
			// the neck's flesh stays about level with its skin: a collar, not a bulge
			float past = this.head ? -CELL : CELL;
			for (int i = 1; i < this.columnsX - 1; i++) {
				for (int k = 1; k < this.columnsZ - 1; k++) {
					this.columns[i][k] = this.length + past + snap(this.random.nextFloat() * bulge);
				}
			}
			if (this.gore && hasInside()) {
				for (int b = 0; b < this.bundles; b++) {
					int ci = 1 + this.random.nextInt(this.columnsX - 2);
					int ck = 1 + this.random.nextInt(this.columnsZ - 2);
					float extra = snap(TornTuning.BUNDLE_EXTRA * (0.5F + this.random.nextFloat()));
					for (int i = ci; i <= Math.min(ci + 1, this.columnsX - 2); i++) {
						for (int k = ck; k <= Math.min(ck + 1, this.columnsZ - 2); k++) {
							this.columns[i][k] += extra;
						}
					}
				}
			}
			if (!this.spineHole) {
				return;
			}
			// the spine's way: the collar's hole, sunk to just above the torso; the neck's socket the spine came out of
			for (int i = 0; i < this.columnsX; i++) {
				for (int k = 0; k < this.columnsZ; k++) {
					if (isSpineHole(i, k)) {
						this.columns[i][k] = this.part == Part.STUMP ? TornTuning.NECK_HOLE_FLOOR : this.length - TornTuning.NECK_SOCKET;
					}
				}
			}
		}

		/** Whether column {@code i}, {@code k} is where the spine ran (necks only). */
		private boolean isSpineHole(int i, int k) {
			if (!this.spineHole) {
				return false;
			}
			float cx = this.x0 + (i + 0.5F) * CELL;
			float cz = this.z0 + (k + 0.5F) * CELL;
			return cx > SPINE_HOLE_MIN_X && cx < SPINE_HOLE_MAX_X && cz > SPINE_HOLE_MIN_Z && cz < SPINE_HOLE_MAX_Z;
		}

		/** The ring's columns in order around the limb. */
		private List<int[]> ringOrder() {
			List<int[]> ring = new ArrayList<>();
			for (int i = 0; i < this.columnsX; i++) {
				ring.add(new int[] {i, 0});
			}
			for (int k = 1; k < this.columnsZ; k++) {
				ring.add(new int[] {this.columnsX - 1, k});
			}
			for (int i = this.columnsX - 2; i >= 0; i--) {
				ring.add(new int[] {i, this.columnsZ - 1});
			}
			for (int k = this.columnsZ - 2; k >= 1; k--) {
				ring.add(new int[] {0, k});
			}
			return ring;
		}

		/** Whether there are columns inside the ring (a limb at least a pixel and a half across each way). */
		private boolean hasInside() {
			return this.columnsX > 2 && this.columnsZ > 2;
		}

		private boolean isRing(int i, int k) {
			return i == 0 || k == 0 || i == this.columnsX - 1 || k == this.columnsZ - 1;
		}

		private void column(int i, int k) {
			float xa = this.x0 + i * CELL;
			float za = this.z0 + k * CELL;
			float xb = xa + CELL;
			float zb = za + CELL;
			float end = this.columns[i][k];
			TornTile inside = insideTile(i, k);
			boxFace(Side.END, xa, xb, end, end, za, zb, this.gore ? Look.GORE : Look.PLAIN, inside, null, 1.0F);
			side(Side.X_MIN, i == 0 ? -1 : this.columns[i - 1][k], xa, xb, za, zb, end, inside);
			side(Side.X_MAX, i == this.columnsX - 1 ? -1 : this.columns[i + 1][k], xa, xb, za, zb, end, inside);
			side(Side.Z_MIN, k == 0 ? -1 : this.columns[i][k - 1], xa, xb, za, zb, end, inside);
			side(Side.Z_MAX, k == this.columnsZ - 1 ? -1 : this.columns[i][k + 1], xa, xb, za, zb, end, inside);
		}

		/** What column {@code i}, {@code k}'s torn end shows: fat at the edge and meat within, bone and marrow, or the one material. */
		private TornTile insideTile(int i, int k) {
			if (this.kind.solid != null) {
				return this.kind.solid;
			}
			if (isSpineHole(i, k)) {
				// a blade's chop leaves the spine's cut end; a tear the hole it came out of
				return this.clean ? TornTile.VERTEBRA : TornTile.CAVITY;
			}
			if (this.style == TornKind.Style.BONE) {
				float cx = (i + 0.5F) / this.columnsX - 0.5F, cz = (k + 0.5F) / this.columnsZ - 0.5F;
				return !isRing(i, k) && cx * cx + cz * cz < 0.06F ? TornTile.MARROW : TornTile.BONE;
			}
			return isRing(i, k) ? TornTile.FAT : fleshFor();
		}

		/**
		 * One side of a column: the skin if it is the limb's outside ({@code neighbour} negative), with a raw band along the
		 * tear; else what shows past the shorter neighbour.
		 */
		private void side(Side side, float neighbour, float xa, float xb, float za, float zb, float end, TornTile inside) {
			if (neighbour < 0) {
				if (side == this.hidden) {
					return;
				}
				float band = this.clean ? TornTuning.CLEAN_EDGE : TornTuning.WOUND_EDGE;
				float edge = this.gore ? Math.min(band, end) : 0.0F;
				boxFace(side, xa, xb, 0, end - edge, za, zb, Look.SKIN, null, null, 1.0F);
				if (edge > 0) {
					TornTile raw = this.kind.solid != null ? this.kind.solid : this.style == TornKind.Style.BONE ? TornTile.BONE : TornTile.WOUND_EDGE;
					boxFace(side, xa, xb, end - edge, end, za, zb, Look.GORE, raw, null, this.kind.solid != null ? 0.8F : 1.0F);
				}
			} else if (end > neighbour) {
				boxFace(side, xa, xb, neighbour, end, za, zb, this.gore ? Look.GORE : Look.PLAIN, inside, null, INSIDE_SHADE);
			}
		}

		private TornTile fleshFor() {
			float pick = this.random.nextFloat();
			return pick < 0.55F ? TornTile.FLESH : pick < 0.85F ? TornTile.FLESH_DARK : TornTile.CLOT;
		}

		// --- The outer layer: a thin shell torn on its own ---

		private void sleeve() {
			float[] alongX = cuts(this.x0, this.x1, 0);
			float[] alongZ = cuts(this.z0, this.z1, this.shell);
			shellSide(Side.X_MIN, alongZ, this.x0 - this.shell, this.x0, true);
			shellSide(Side.X_MAX, alongZ, this.x1, this.x1 + this.shell, true);
			shellSide(Side.Z_MIN, alongX, this.z0 - this.shell, this.z0, false);
			shellSide(Side.Z_MAX, alongX, this.z1, this.z1 + this.shell, false);
			face(Side.BASE, this.x0 - this.shell, this.x1 + this.shell, -this.shell, -this.shell, this.z0 - this.shell, this.z1 + this.shell,
				Look.SLEEVE, null, null, 1.0F);
		}

		/** Cuts {@code from}-{@code to} every half pixel, the two end pieces reaching {@code overhang} further (the shell's corners). */
		private static float[] cuts(float from, float to, float overhang) {
			int count = Math.max(1, Math.round((to - from) / CELL));
			float[] cuts = new float[count + 1];
			for (int i = 0; i <= count; i++) {
				cuts[i] = from + i * (to - from) / count;
			}
			cuts[0] -= overhang;
			cuts[count] += overhang;
			return cuts;
		}

		/**
		 * One side of the shell, in pieces between {@code cuts} (along z for the x sides, along x for the z sides), the shell
		 * lying between {@code a} and {@code b} across.
		 */
		private void shellSide(Side side, float[] cuts, float a, float b, boolean alongZ) {
			if (side == this.hidden) {
				return;
			}
			int pieces = cuts.length - 1;
			float[] noise = smoothNoise(pieces, 1);
			float[] skinEnds = new float[pieces];
			float[] ends = new float[pieces];
			for (int p = 0; p < pieces; p++) {
				skinEnds[p] = skinEndAt(side, (cuts[p] + cuts[p + 1]) / 2);
				// a blade cuts the cloth with the skin; a tear rips it somewhere else
				ends[p] = this.clean ? skinEnds[p] : Math.max(CELL, skinEnds[p] + Math.round(noise[p] * TornTuning.SLEEVE_JAG * this.jag * 4) / 4.0F);
			}
			Direction outer = direction(side);
			Side before = alongZ ? Side.Z_MIN : Side.X_MIN;
			Side after = alongZ ? Side.Z_MAX : Side.X_MAX;
			for (int p = 0; p < pieces; p++) {
				float xa = alongZ ? a : cuts[p];
				float xb = alongZ ? b : cuts[p + 1];
				float za = alongZ ? cuts[p] : a;
				float zb = alongZ ? cuts[p + 1] : b;
				float end = ends[p];
				float previous = p > 0 ? ends[p - 1] : -this.shell;
				float next = p < pieces - 1 ? ends[p + 1] : -this.shell;
				boxFace(side, xa, xb, -this.shell, end, za, zb, Look.SLEEVE, null, null, 1.0F);
				boxFace(Side.END, xa, xb, end, end, za, zb, Look.SLEEVE_EDGE, null, outer, 1.0F);
				boxFace(opposite(side), xa, xb, Math.min(skinEnds[p], end), end, za, zb, Look.SLEEVE_EDGE, null, outer, INSIDE_SHADE);
				// the x sides' end pieces make the shell's corners: their ends are the outside, the cloth's own texels
				boolean corner = alongZ && p == 0;
				if (corner) {
					boxFace(before, xa, xb, -this.shell, end, za, zb, Look.SLEEVE, null, null, 1.0F);
				} else if (end > previous && before != this.hidden) {
					boxFace(before, xa, xb, previous, end, za, zb, Look.SLEEVE_EDGE, null, outer, INSIDE_SHADE);
				}
				corner = alongZ && p == pieces - 1;
				if (corner) {
					boxFace(after, xa, xb, -this.shell, end, za, zb, Look.SLEEVE, null, null, 1.0F);
				} else if (end > next && after != this.hidden) {
					boxFace(after, xa, xb, next, end, za, zb, Look.SLEEVE_EDGE, null, outer, INSIDE_SHADE);
				}
			}
		}

		/** The skin's edge under the shell at {@code along} on {@code side}. */
		private float skinEndAt(Side side, float along) {
			boolean alongZ = side == Side.X_MIN || side == Side.X_MAX;
			int count = alongZ ? this.columnsZ : this.columnsX;
			int index = Mth.clamp((int) Math.floor((along - (alongZ ? this.z0 : this.x0)) / CELL), 0, count - 1);
			return switch (side) {
				case X_MIN -> this.columns[0][index];
				case X_MAX -> this.columns[this.columnsX - 1][index];
				case Z_MIN -> this.columns[index][0];
				default -> this.columns[index][this.columnsZ - 1];
			};
		}

		// --- Bone, sinews, lumps (gore only) ---

		/**
		 * The bone, a little off the middle, sticking out past the flesh (or level with its longest bundle), a splinter beside
		 * it; a blade's cut leaves it cut through, just proud of the flesh. Returns where it ends.
		 */
		private float bone() {
			// never thicker than half a thin limb (an enderman's)
			float side = Math.min(this.arm ? TornTuning.BONE_SIDE_ARM : TornTuning.BONE_SIDE_LEG,
				Math.min(this.x1 - this.x0, this.z1 - this.z0) / 2.0F);
			// a quarter off the half-pixel grid, so that none of its faces lies in a column's
			int shiftX = this.clean ? 0 : this.random.nextInt(3) - 1, shiftZ = this.clean ? 0 : this.random.nextInt(3) - 1;
			float xa = snap((this.x0 + this.x1 - side) / 2 + shiftX * CELL) + CELL / 2;
			float za = snap((this.z0 + this.z1 - side) / 2 + shiftZ * CELL) + CELL / 2;
			float xb = xa + side;
			float zb = za + side;
			float around = Float.MAX_VALUE;
			float under = 0.0F;
			for (int i = 0; i < this.columnsX; i++) {
				for (int k = 0; k < this.columnsZ; k++) {
					float cx = this.x0 + (i + 0.5F) * CELL;
					float cz = this.z0 + (k + 0.5F) * CELL;
					if (cx > xa - CELL && cx < xb + CELL && cz > za - CELL && cz < zb + CELL) {
						around = Math.min(around, this.columns[i][k]);
						under = Math.max(under, this.columns[i][k]);
					}
				}
			}
			if (around == Float.MAX_VALUE) {
				around = this.length;
			}
			if (this.clean) {
				float end = under + TornTuning.CLEAN_BONE;
				box(xa, xb, around - CELL, end, za, zb, TornTile.BONE, TornTile.MARROW, 1.0F);
				return end;
			}
			float end = Math.max(under + CELL, this.length + between(TornTuning.BONE_OUT_MIN, TornTuning.BONE_OUT_MAX));
			box(xa, xb, around - CELL, end, za, zb, TornTile.BONE, TornTile.MARROW, 1.0F);
			float splinter = CELL * 0.75F;
			float sx = this.random.nextBoolean() ? xb - splinter * 0.6F : xa - splinter * 0.4F;
			float sz = this.random.nextBoolean() ? zb - splinter * 0.6F : za - splinter * 0.4F;
			// its base off the grid too: the bone's end may be on it
			box(sx, sx + splinter, end - 1.0F - CELL / 4, end + between(0.5F, 1.0F), sz, sz + splinter, TornTile.BONE, TornTile.BONE, 0.92F);
			return end;
		}

		/** A skeleton's bone cracked across: a couple of splinters standing out of the break. */
		private void splinters() {
			for (int s = 0; s < 2; s++) {
				int i = 1 + this.random.nextInt(this.columnsX - 2);
				int k = 1 + this.random.nextInt(this.columnsZ - 2);
				float xa = this.x0 + i * CELL + 0.0625F;
				float za = this.z0 + k * CELL + 0.0625F;
				float base = this.columns[i][k] - CELL;
				box(xa, xa + 0.375F, base, this.columns[i][k] + between(0.5F, 1.25F), za, za + 0.375F, TornTile.BONE, TornTile.BONE, 0.9F);
			}
		}

		/** The windpipe, at the front of the neck, its rings of cartilage (sticking out past the flesh under a head); returns where it ends. */
		private float windpipe() {
			// a quarter off the half-pixel grid on every side, like the bone: no face in a column's plane
			float xa = -0.75F;
			float za = this.z0 + CELL * 0.5F;
			float around = Float.MAX_VALUE;
			for (int i = 0; i < this.columnsX; i++) {
				float cx = this.x0 + (i + 0.5F) * CELL;
				// every column it crosses: its base stays under them all
				if (cx > xa - CELL / 2 && cx < xa + 1.5F + CELL / 2) {
					for (int k = 0; k <= Math.min(2, this.columnsZ - 1); k++) {
						around = Math.min(around, this.columns[i][k]);
					}
				}
			}
			if (around == Float.MAX_VALUE) {
				around = this.length;
			}
			// flush with the collar on the torso (and under a chopped head), sticking out a little under a torn one
			float end = this.part == Part.STUMP || this.clean ? this.length - CELL / 2 - CELL / 4 : this.length + between(0.1F, 0.4F);
			box(xa, xa + 1.5F, around - CELL - CELL / 4, end, za, za + 1.0F, TornTile.DISC, TornTile.CAVITY, 1.0F);
			return end;
		}

		/** Strands hanging out of the flesh, each fraying into a thinner, darker end. */
		private void sinews() {
			for (int s = 0; s < this.sinews; s++) {
				int i = 1 + this.random.nextInt(this.columnsX - 2);
				int k = 1 + this.random.nextInt(this.columnsZ - 2);
				float xa = this.x0 + i * CELL + 0.0625F;
				float za = this.z0 + k * CELL + 0.0625F;
				float end = this.columns[i][k] + between(TornTuning.SINEW_OUT_MIN, TornTuning.SINEW_OUT_MAX);
				box(xa, xa + 0.375F, this.columns[i][k] - CELL, end, za, za + 0.375F, TornTile.SINEW, TornTile.SINEW, 0.8F);
				box(xa + 0.0625F, xa + 0.25F, end - 0.25F, end + between(0.5F, 1.0F), za + 0.125F, za + 0.3125F, TornTile.SINEW, TornTile.CLOT, 0.7F);
			}
		}

		/** Lumps of flesh (or of what the body's made of) stuck on the torn edge, pushed out to overhang it. */
		private void chunks(float boneEnd) {
			List<int[]> ring = ringOrder();
			for (int c = 0; c < this.chunks; c++) {
				int[] cell = ring.get(this.random.nextInt(ring.size()));
				boolean xEdge = cell[0] == 0 || cell[0] == this.columnsX - 1;
				boolean zEdge = cell[1] == 0 || cell[1] == this.columnsZ - 1;
				if (this.hidden != null && xEdge && (this.hidden == Side.X_MAX) == (cell[0] == this.columnsX - 1)) {
					continue;
				}
				float size = between(TornTuning.CHUNK_MIN, TornTuning.CHUNK_MAX);
				float cx = this.x0 + (cell[0] + 0.5F) * CELL;
				float cz = this.z0 + (cell[1] + 0.5F) * CELL;
				float out = size * 0.35F;
				if (xEdge) {
					cx += Math.signum(cx - (this.x0 + this.x1) / 2) * out;
				}
				if (zEdge) {
					cz += Math.signum(cz - (this.z0 + this.z1) / 2) * out;
				}
				float from = Math.min(this.columns[cell[0]][cell[1]], boneEnd) - size * 0.4F;
				TornTile tile = this.kind.solid != null ? this.kind.solid : this.random.nextFloat() < 0.6F ? TornTile.FLESH : TornTile.FLESH_DARK;
				box(cx - size / 2, cx + size / 2, from, from + size, cz - size / 2, cz + size / 2, tile, tile, 0.95F);
			}
		}

		/** A whole box of gore: its sides of one tile, its torn end of another. */
		private void box(float xa, float xb, float ta, float tb, float za, float zb, TornTile sides, TornTile end, float shade) {
			boxFace(Side.END, xa, xb, ta, tb, za, zb, Look.GORE, end, null, shade);
			boxFace(Side.BASE, xa, xb, ta, tb, za, zb, Look.GORE, sides, null, shade * INSIDE_SHADE);
			for (Side side : new Side[] {Side.X_MIN, Side.X_MAX, Side.Z_MIN, Side.Z_MAX}) {
				boxFace(side, xa, xb, ta, tb, za, zb, Look.GORE, sides, null, shade);
			}
		}

		// --- Faces ---

		/** The face of a box on {@code side}: its sides span {@code ta}-{@code tb}, its ends lie at one of them. */
		private void boxFace(Side side, float xa, float xb, float ta, float tb, float za, float zb, Look look, @Nullable TornTile tile,
			@Nullable Direction from, float shade) {
			switch (side) {
				case END -> face(side, xa, xb, tb, tb, za, zb, look, tile, from, shade);
				case BASE -> face(side, xa, xb, ta, ta, za, zb, look, tile, from, shade);
				case X_MIN -> face(side, xa, xa, ta, tb, za, zb, look, tile, from, shade);
				case X_MAX -> face(side, xb, xb, ta, tb, za, zb, look, tile, from, shade);
				case Z_MIN -> face(side, xa, xb, ta, tb, za, za, look, tile, from, shade);
				case Z_MAX -> face(side, xa, xb, ta, tb, zb, zb, look, tile, from, shade);
			}
		}

		/**
		 * One face, given along the limb ({@code ta}-{@code tb}: from the kept end towards the tear, equal for an end), turned
		 * into the limb's space and the corner order of the game's box face.
		 *
		 * @param from for the cloth's cut edge, the outer face whose texels it shows
		 */
		private void face(Side side, float xa, float xb, float ta, float tb, float za, float zb, Look look, @Nullable TornTile tile,
			@Nullable Direction from, float shade) {
			if (tb < ta || side != Side.END && side != Side.BASE && tb - ta < 1.0E-4F) {
				return;
			}
			Direction direction = switch (side) {
				case END -> this.downward ? Direction.UP : Direction.DOWN;
				case BASE -> this.downward ? Direction.DOWN : Direction.UP;
				default -> direction(side);
			};
			float[][] corners = TornFaces.corners(direction, xa, xb, this.downward ? this.top + ta : this.bottom - tb,
				this.downward ? this.top + tb : this.bottom - ta, za, zb);
			Layer layer = Layer.SKIN;
			float tint = shade;
			int color;
			switch (look) {
				// the neck has no skin of its own: the chin's, the head's underside
				case SKIN -> {
					TornFaces.skinUv(corners, this.skin, this.head ? Direction.UP : direction, Float.NaN);
					color = TornFaces.grey(tint);
				}
				case SLEEVE -> {
					layer = Layer.SLEEVE;
					TornFaces.skinUv(corners, this.sleeve, direction, Float.NaN);
					color = TornFaces.grey(tint);
				}
				case SLEEVE_EDGE -> {
					layer = Layer.SLEEVE;
					float edge = Math.max(-this.shell, tb - 0.05F);
					TornFaces.skinUv(corners, this.sleeve, from, this.downward ? this.top + edge : this.bottom - edge);
					color = TornFaces.grey(tint);
				}
				case PLAIN -> {
					boolean end = direction.getAxis() == Direction.Axis.Y;
					TornFaces.skinUv(corners, this.skin, this.head ? Direction.UP : end ? Direction.DOWN : direction, Float.NaN);
					color = TornFaces.grey(tint * (end ? PLAIN_END_SHADE : PLAIN_INSIDE_SHADE));
				}
				default -> {
					layer = Layer.GORE;
					TornTile drawn = tile == null ? TornTile.FLESH : tile;
					TornFaces.tileUv(corners, direction, drawn, this.random);
					tint *= 0.9F + 0.1F * this.random.nextFloat();
					color = TornFaces.tinted(tint, tintOf(drawn));
				}
			}
			Vector3f normal = new Vector3f(direction.getStepX(), direction.getStepY(), direction.getStepZ());
			// wet flesh catches the light: lit as if turned partly upwards (y is down here), so the torn end of a stump, which
			// faces the ground, is not left in the dark
			if (layer == Layer.GORE) {
				normal.add(0.0F, -WET_LIFT, 0.0F).normalize();
			}
			this.mesh.quads.get(layer).add(new Quad(corners, normal, color));
		}

		/** The body's tint for {@code tile}: its bone's for bone, its meat's for the rest (the solid kinds keep their own). */
		private int tintOf(TornTile tile) {
			if (this.kind.solid != null) {
				return 0xFFFFFF;
			}
			return switch (tile) {
				case BONE, MARROW, VERTEBRA, DISC -> this.kind.boneTint;
				default -> this.kind.fleshTint;
			};
		}

		private static Direction direction(Side side) {
			return switch (side) {
				case X_MIN -> Direction.WEST;
				case X_MAX -> Direction.EAST;
				case Z_MIN -> Direction.NORTH;
				case Z_MAX -> Direction.SOUTH;
				case END, BASE -> throw new IllegalArgumentException("not a side around the limb: " + side);
			};
		}

		private static Side opposite(Side side) {
			return switch (side) {
				case X_MIN -> Side.X_MAX;
				case X_MAX -> Side.X_MIN;
				case Z_MIN -> Side.Z_MAX;
				case Z_MAX -> Side.Z_MIN;
				case END -> Side.BASE;
				case BASE -> Side.END;
			};
		}

		// --- Randomness ---

		/** {@code count} values from -1 to 1, each close to its neighbours (wrapping around). */
		private float[] smoothNoise(int count, int passes) {
			float[] values = new float[count];
			for (int i = 0; i < count; i++) {
				values[i] = this.random.nextFloat() * 2 - 1;
			}
			for (int pass = 0; pass < passes; pass++) {
				float[] smoothed = new float[count];
				for (int i = 0; i < count; i++) {
					smoothed[i] = (values[(i + count - 1) % count] + 2 * values[i] + values[(i + 1) % count]) / 4;
				}
				values = smoothed;
			}
			float peak = 1.0E-3F;
			for (float value : values) {
				peak = Math.max(peak, Math.abs(value));
			}
			for (int i = 0; i < count; i++) {
				values[i] /= peak;
			}
			return values;
		}

		private float between(float min, float max) {
			return min + this.random.nextFloat() * (max - min);
		}

		private static float snap(float value) {
			return Math.round(value / CELL) * CELL;
		}
	}
}
