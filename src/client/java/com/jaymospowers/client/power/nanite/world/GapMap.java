package com.jaymospowers.client.power.nanite.world;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.client.power.nanite.cloud.BlockPalette;
import com.jaymospowers.power.nanite.form.SlipRules;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The gaps a body streams through: for bars, a fence, a door with holes (things in the {@code slip_through} tag), which
 * lines straight through them are open, the way the body is going. Worked out from the blocks' real textures: a line is
 * open where you could see straight through the block along it (both of its faces see-through there).
 *
 * The map covers a slab (the thickness of the bars along the way through) and a patch of the plane across it, in cells of
 * one sixteenth of a block (a texture pixel). Nanites inside the slab only ever sit in open cells; ones heading into it
 * are steered to the nearest open cell, so the body pinches into streams through the gaps and fills out again after.
 */
public final class GapMap {
	/** The way through: 0 = x, 1 = y (sinking down through a trapdoor), 2 = z. */
	public final int axis;
	/** The slab along the way through (world). */
	public final double lo;
	public final double hi;
	/** How far before and after the slab nanites start steering toward the gaps (blocks). */
	public static final double FUNNEL = 0.45;

	private final double u0;
	private final double v0;
	private final int w;
	private final int h;
	private final boolean[] open;
	private final int[] nearest;
	/** Built in this game tick (for the tests and the look: a new map every tick). */
	public final long tick;

	private GapMap(final int axis, final double lo, final double hi, final double u0, final double v0, final int w, final int h,
		final boolean[] open, final long tick) {
		this.axis = axis;
		this.lo = lo;
		this.hi = hi;
		this.u0 = u0;
		this.v0 = v0;
		this.w = w;
		this.h = h;
		this.open = open;
		this.tick = tick;
		this.nearest = new int[w * h];
		final ArrayDeque<Integer> queue = new ArrayDeque<>();
		for (int i = 0; i < w * h; i++) {
			if (open[i]) {
				this.nearest[i] = i;
				queue.add(i);
			} else {
				this.nearest[i] = -1;
			}
		}
		while (!queue.isEmpty()) {
			final int i = queue.poll();
			final int cu = i % w;
			final int cv = i / w;
			final int from = this.nearest[i];
			if (cu > 0 && this.nearest[i - 1] < 0) {
				this.nearest[i - 1] = from;
				queue.add(i - 1);
			}
			if (cu < w - 1 && this.nearest[i + 1] < 0) {
				this.nearest[i + 1] = from;
				queue.add(i + 1);
			}
			if (cv > 0 && this.nearest[i - w] < 0) {
				this.nearest[i - w] = from;
				queue.add(i - w);
			}
			if (cv < h - 1 && this.nearest[i + w] < 0) {
				this.nearest[i + w] = from;
				queue.add(i + w);
			}
		}
	}

	// ---------------------------------------------------------------- reading it

	/** A point's place along the way through, and across it (u, v: the other two axes, x before y before z). */
	public double along(final double x, final double y, final double z) {
		return this.axis == 0 ? x : this.axis == 1 ? y : z;
	}

	public double u(final double x, final double y, final double z) {
		return this.axis == 0 ? z : x;
	}

	public double v(final double x, final double y, final double z) {
		return this.axis == 1 ? z : y;
	}

	/** How strongly nanites here steer for the gaps: 1 inside the slab, fading out over {@link #FUNNEL} before and after. */
	public float weight(final double along) {
		final double out = along < this.lo ? this.lo - along : along > this.hi ? along - this.hi : 0.0;
		if (out >= FUNNEL) {
			return 0.0F;
		}
		final float t = (float) (1.0 - out / FUNNEL);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Inside the slab itself. */
	public boolean inSlab(final double along) {
		return along >= this.lo && along <= this.hi;
	}

	private int cell(final double u, final double v) {
		final int cu = (int) Math.floor((u - this.u0) * 16.0);
		final int cv = (int) Math.floor((v - this.v0) * 16.0);
		if (cu < 0 || cv < 0 || cu >= this.w || cv >= this.h) {
			return -1;
		}
		return cv * this.w + cu;
	}

	/** Is the line through here (u, v) blocked? Outside the map counts as open. */
	public boolean closed(final double u, final double v) {
		final int c = this.cell(u, v);
		return c >= 0 && !this.open[c];
	}

	/**
	 * The middle of the open cell nearest to (u, v), into {@code out} (u, v), nudged by {@code jitterU}/{@code jitterV} (each
	 * -0.5 to 0.5 of a cell) so nanites sharing a gap don't all sit on one spot. False if there's no open cell at all.
	 */
	public boolean nearestOpen(final double u, final double v, final float jitterU, final float jitterV, final double[] out) {
		final int c = this.cell(u, v);
		if (c < 0) {
			out[0] = u;
			out[1] = v;
			return true;
		}
		final int to = this.nearest[c];
		if (to < 0) {
			return false;
		}
		out[0] = this.u0 + (to % this.w + 0.5 + jitterU * 0.8) / 16.0;
		out[1] = this.v0 + (to / this.w + 0.5 + jitterV * 0.8) / 16.0;
		return true;
	}

	/** World x, y, z from a place along the way through and across it. */
	public void toWorld(final double along, final double u, final double v, final double[] out) {
		switch (this.axis) {
			case 0 -> {
				out[0] = along;
				out[1] = v;
				out[2] = u;
			}
			case 1 -> {
				out[0] = u;
				out[1] = along;
				out[2] = v;
			}
			default -> {
				out[0] = u;
				out[1] = v;
				out[2] = along;
			}
		}
	}

	/** For the tests: the share of the map's cells that are open (0 to 1). */
	public float openShare() {
		int n = 0;
		for (boolean o : this.open) {
			if (o) {
				n++;
			}
		}
		return this.open.length == 0 ? 0.0F : n / (float) this.open.length;
	}

	// ---------------------------------------------------------------- making it

	/** Which texels of a block you can see straight through along each axis (true = open), by block state. */
	private static final Map<BlockState, boolean[][]> SEE_THROUGH = new HashMap<>();

	public static void clearCache() {
		SEE_THROUGH.clear();
	}

	/**
	 * The gaps around a player who is streaming through (or pushing into, or sinking through) bars, a fence or a door, or
	 * null if there are none nearby.
	 */
	public static @Nullable GapMap around(final Player player, final boolean sinking) {
		if (!SlipRules.canSlip(player)) {
			return null;
		}
		final AABB box = player.getBoundingBox();
		// the hard ones the body is in or right up against
		final AABB near = sinking ? box.expandTowards(0.0, -0.3, 0.0) : box.inflate(0.3, 0.0, 0.3);
		final int x0 = Mth.floor(near.minX);
		final int y0 = Mth.floor(near.minY);
		final int z0 = Mth.floor(near.minZ);
		final int x1 = Mth.floor(near.maxX);
		final int y1 = Mth.floor(near.maxY);
		final int z1 = Mth.floor(near.maxZ);
		double minX = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE;
		double minY = Double.MAX_VALUE;
		double maxY = -Double.MAX_VALUE;
		double minZ = Double.MAX_VALUE;
		double maxZ = -Double.MAX_VALUE;
		boolean any = false;
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					// bars and the like, or any block with a gap the body can stream through (a stair from the side, a chest...)
					final int kind = NaniteWorld.kind(x, y, z);
					if (kind != NaniteWorld.SLIP && (kind != NaniteWorld.SOLID || !SlipRules.slips(NaniteWorld.state(x, y, z)))) {
						continue;
					}
					final float[] b = NaniteWorld.boxes(x, y, z);
					for (int i = 0; i + 5 < b.length; i += 6) {
						final AABB part = new AABB(x + b[i], y + b[i + 1], z + b[i + 2], x + b[i + 3], y + b[i + 4], z + b[i + 5]);
						if (!part.intersects(near)) {
							continue;
						}
						any = true;
						minX = Math.min(minX, part.minX);
						maxX = Math.max(maxX, part.maxX);
						minY = Math.min(minY, part.minY);
						maxY = Math.max(maxY, part.maxY);
						minZ = Math.min(minZ, part.minZ);
						maxZ = Math.max(maxZ, part.maxZ);
					}
				}
			}
		}
		if (!any) {
			return null;
		}
		// the way through: down if sinking; else across the thin way of what's there (bars along z are crossed along x),
		// and if that doesn't say (a lone post), the way the player is going
		final int axis;
		if (sinking) {
			axis = 1;
		} else {
			final double spanX = maxX - minX;
			final double spanZ = maxZ - minZ;
			if (Math.abs(spanX - spanZ) > 2.0 / 16.0) {
				axis = spanX < spanZ ? 0 : 2;
			} else {
				double mx = player.getX() - player.xo;
				double mz = player.getZ() - player.zo;
				if (mx * mx + mz * mz < 1.0E-6) {
					final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
					mx = -Mth.sin(yaw);
					mz = Mth.cos(yaw);
				}
				axis = Math.abs(mx) > Math.abs(mz) ? 0 : 2;
			}
		}
		final double lo = axis == 0 ? minX : axis == 1 ? minY : minZ;
		final double hi = axis == 0 ? maxX : axis == 1 ? maxY : maxZ;

		// the patch across: the body's outline and some room around it (for nanites going over the top or round the side)
		final double uMin = (axis == 0 ? box.minZ : box.minX) - 0.75;
		final double uMax = (axis == 0 ? box.maxZ : box.maxX) + 0.75;
		final double vMin = (axis == 1 ? box.minZ - 0.75 : box.minY - 0.5);
		final double vMax = (axis == 1 ? box.maxZ + 0.75 : box.maxY + 0.6);
		final double u0 = Math.floor(uMin * 16.0) / 16.0;
		final double v0 = Math.floor(vMin * 16.0) / 16.0;
		final int w = Math.max(1, (int) Math.ceil((uMax - u0) * 16.0));
		final int h = Math.max(1, (int) Math.ceil((vMax - v0) * 16.0));
		final boolean[] open = new boolean[w * h];
		final int a0 = Mth.floor(lo);
		final int a1 = Mth.floor(hi - 1.0E-6);
		final double[] world = new double[3];
		for (int cv = 0; cv < h; cv++) {
			for (int cu = 0; cu < w; cu++) {
				final double u = u0 + (cu + 0.5) / 16.0;
				final double v = v0 + (cv + 0.5) / 16.0;
				boolean clear = true;
				for (int a = a0; a <= a1 && clear; a++) {
					clear = lineOpen(axis, a, u, v, lo, hi, world);
				}
				open[cv * w + cu] = clear;
			}
		}
		return new GapMap(axis, lo, hi, u0, v0, w, h, open, player.level().getGameTime());
	}

	/**
	 * The way through a wall for a scout swarm (a cloud around {@code cx, cy, cz} reaching {@code reach}): the wall it's
	 * crossing (the layer of blocks across its way with a gap in it), so its cubes funnel into the hole instead of
	 * poking through the wall round it. Null if it isn't crossing anything with a gap in it.
	 */
	public static @Nullable GapMap forSwarm(final Player player, final double cx, final double cy, final double cz, final double reach) {
		double mx = player.getX() - player.xo;
		double my = player.getY() - player.yo;
		double mz = player.getZ() - player.zo;
		if (mx * mx + my * my + mz * mz < 1.0E-5) {
			final net.minecraft.world.phys.Vec3 look = player.getLookAngle();
			mx = look.x;
			my = look.y;
			mz = look.z;
		}
		final int axis = Math.abs(mx) >= Math.abs(my) && Math.abs(mx) >= Math.abs(mz) ? 0 : Math.abs(my) >= Math.abs(mz) ? 1 : 2;
		final double way = axis == 0 ? mx : axis == 1 ? my : mz;
		final double ca = axis == 0 ? cx : axis == 1 ? cy : cz;
		final double cu = axis == 0 ? cz : cx;
		final double cv = axis == 1 ? cz : cy;
		final double u0 = Math.floor((cu - reach - 0.4) * 16.0) / 16.0;
		final double v0 = Math.floor((cv - reach - 0.4) * 16.0) / 16.0;
		final int w = Math.max(1, (int) Math.ceil((cu + reach + 0.4 - u0) * 16.0));
		final int h = Math.max(1, (int) Math.ceil((cv + reach + 0.4 - v0) * 16.0));
		final double[] world = new double[3];
		// the layers within reach, nearest first (the one ahead before the one behind)
		final int here = Mth.floor(ca);
		final int ahead = way >= 0.0 ? 1 : -1;
		final int[] layers = {here, here + ahead, here - ahead};
		for (int a : layers) {
			if (Math.abs(a + 0.5 - ca) > reach + 0.6) {
				continue;
			}
			final boolean[] open = new boolean[w * h];
			int closed = 0;
			int clear = 0;
			for (int c = 0; c < h; c++) {
				for (int b = 0; b < w; b++) {
					final double u = u0 + (b + 0.5) / 16.0;
					final double v = v0 + (c + 0.5) / 16.0;
					final boolean o = lineOpen(axis, a, u, v, a, a + 1.0, world);
					open[c * w + b] = o;
					if (o) {
						clear++;
					} else {
						closed++;
					}
				}
			}
			// a wall with a gap in it (not open air, and not a solid wall: there's nothing to funnel into)
			if (closed > w * h / 6 && clear > 0) {
				return new GapMap(axis, a, a + 1.0, u0, v0, w, h, open, player.level().getGameTime());
			}
		}
		return null;
	}

	/** Is the line along the axis at (u, v) through block layer {@code a} (and within the slab) clear of anything solid? */
	private static boolean lineOpen(final int axis, final int a, final double u, final double v, final double lo, final double hi, final double[] world) {
		final int bu = Mth.floor(u);
		final int bv = Mth.floor(v);
		// x: (u, v) = (z, y); y: (x, z); z: (x, y)
		final int x = axis == 0 ? a : bu;
		final int y = axis == 1 ? a : bv;
		final int z = axis == 0 ? bu : axis == 1 ? bv : a;
		final int kind = NaniteWorld.kind(x, y, z);
		if (kind == NaniteWorld.FREE || kind == NaniteWorld.SOFT) {
			return true;
		}
		final float lu = (float) (u - bu);
		final float lv = (float) (v - bv);
		if (kind == NaniteWorld.SLIP) {
			final boolean[] see = seeThrough(NaniteWorld.state(x, y, z), x, y, z)[axis];
			final int iu = Mth.clamp((int) (lu * 16.0F), 0, 15);
			final int iv = Mth.clamp((int) (lv * 16.0F), 0, 15);
			// texel order on each side, as BlockPalette lays it out: x sides (y, z), y sides (x, z), z sides (x, y)
			final int index = switch (axis) {
				case 0 -> iu * 16 + iv;   // u = z, v = y: index = z * 16 + y
				case 1 -> iv * 16 + iu;   // u = x, v = z: index = z * 16 + x
				default -> iv * 16 + iu;  // u = x, v = y: index = y * 16 + x
			};
			return see[index];
		}
		// something solid: blocked where its shape covers this line inside the slab
		final float[] b = NaniteWorld.boxes(x, y, z);
		for (int i = 0; i + 5 < b.length; i += 6) {
			final float minU = axis == 0 ? b[i + 2] : b[i];
			final float maxU = axis == 0 ? b[i + 5] : b[i + 3];
			final float minV = axis == 1 ? b[i + 2] : b[i + 1];
			final float maxV = axis == 1 ? b[i + 5] : b[i + 4];
			final double minA = a + (axis == 0 ? b[i] : axis == 1 ? b[i + 1] : b[i + 2]);
			final double maxA = a + (axis == 0 ? b[i + 3] : axis == 1 ? b[i + 4] : b[i + 5]);
			if (lu >= minU && lu <= maxU && lv >= minV && lv <= maxV && maxA > lo - 0.05 && minA < hi + 0.05) {
				return false;
			}
		}
		return true;
	}

	/** For each axis, which texels you can see straight through the block along it (both of its faces see-through). */
	private static boolean[][] seeThrough(final BlockState state, final int x, final int y, final int z) {
		boolean[][] known = SEE_THROUGH.get(state);
		if (known == null) {
			final int[] colors = BlockPalette.colors(state, new BlockPos(x, y, z));
			known = new boolean[3][256];
			for (int axis = 0; axis < 3; axis++) {
				for (int i = 0; i < 256; i++) {
					final boolean nearSide = (colors[(axis * 2) * 256 + i] >>> 24) == 0;
					final boolean farSide = (colors[(axis * 2 + 1) * 256 + i] >>> 24) == 0;
					known[axis][i] = nearSide && farSide;
				}
			}
			SEE_THROUGH.put(state, known);
		}
		return known;
	}
}
