package com.jaymoskitchen.client.splat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blood painted by where it lies in the world, not by one block's side: a pool spread over every block top it reaches
 * (down a step or two as it goes), a mark across a wall's blocks, a run down a wall into the block below, the line an
 * artery's jet draws along the floor and up a wall, and the edges of a stain peeled away. Each block side it touches gets
 * its own {@link Stains.Stain}, so it still lies in that block's pixels.
 */
final class Brush {
	/** How far down (blocks) a pool's blood follows the ground: a step or two. */
	static final double MAX_DROP = 2.0;
	/** A jet's line: pixels for each block a tick it flew, the fewest and the most; how far up a wall (pixels) it climbs at most. */
	static final float JET_PER_SPEED = 26.0F, JET_LEAST = 5.0F, JET_MOST = 40.0F, CLIMB_MOST = 32.0F;
	/** Pixels a run down a wall takes at most before it beads (blood running out). */
	static final int RUN_MOST = 40;
	/** A peeled pixel throws up a red mote now and then (one in this many). */
	static final int PEEL_MOTE = 6;

	private static final RandomSource RANDOM = RandomSource.create();

	private Brush() {
	}

	/** The stain on the side facing {@code face} at {@code point} (made if need be), freshened with {@code color}; null if blood can't lie there. */
	static Stains.Stain at(ClientLevel level, Direction face, Vec3 point, int color, boolean glow) {
		Vec3 n = Stains.normal(face);
		BlockPos pos = BlockPos.containing(point.subtract(n.scale(0.001)));
		Stains.Stain stain = Stains.stainAt(level, pos, face, point, color);
		if (stain != null) {
			Stains.freshen(stain, level.getGameTime(), color);
			stain.glow |= glow;
		}
		return stain;
	}

	/** One pixel of blood {@code amount} thick at {@code point} on the side facing {@code face}. */
	static boolean dot(ClientLevel level, Direction face, Vec3 point, int color, float amount, boolean glow) {
		Stains.Stain stain = at(level, face, point, color, glow);
		if (stain == null) {
			return false;
		}
		StainSheet.paint(stain.slot, Mth.floor(Stains.pixelU(stain, point)), Mth.floor(Stains.pixelV(stain, point)), amount);
		return true;
	}

	/**
	 * An oval of blood on the ground centred on {@code centre}, {@code a} blocks long along {@code (dx, dz)} and {@code b}
	 * across, laid on the top of every block under it within {@link #MAX_DROP}, fainter the further down.
	 */
	static void floor(ClientLevel level, Vec3 centre, float dx, float dz, float a, float b, float amount, float seed, int color, boolean glow) {
		float length = Mth.sqrt(dx * dx + dz * dz);
		if (length < 1.0E-4F) {
			dx = 1.0F;
			dz = 0.0F;
		} else {
			dx /= length;
			dz /= length;
		}
		float reach = Math.max(a, b) * 1.3F;
		int x0 = Mth.floor(centre.x - reach), x1 = Mth.floor(centre.x + reach), z0 = Mth.floor(centre.z - reach), z1 = Mth.floor(centre.z + reach);
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				BlockPos top = top(level, x, centre.y, z);
				if (top == null) {
					continue;
				}
				double surface = top.getY() + level.getBlockState(top).getCollisionShape(level, top).max(Direction.Axis.Y);
				Vec3 point = new Vec3(x + 0.5, surface, z + 0.5);
				Stains.Stain stain = Stains.stainAt(level, top, Direction.UP, point, color);
				if (stain == null) {
					continue;
				}
				Stains.freshen(stain, level.getGameTime(), color);
				stain.glow |= glow;
				float down = (float) Mth.clamp(centre.y - surface, 0.0, MAX_DROP);
				float cu = (float) ((centre.x - x) * StainSheet.TILE), cv = (float) ((centre.z - z) * StainSheet.TILE);
				Paint.blob(stain.slot, cu, cv, dx, dz, a * StainSheet.TILE, b * StainSheet.TILE, amount * (1.0F - down * 0.25F), seed);
			}
		}
	}

	/** The block in column {@code x, z} whose top lies at or a little below {@code y} (down to {@link #MAX_DROP}), open above; null if none. */
	static BlockPos top(ClientLevel level, int x, double y, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, Mth.floor(y + 0.05), z);
		for (int step = 0; step <= MAX_DROP + 1; step++, pos.move(Direction.DOWN)) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !state.getFluidState().isEmpty()) {
				continue;
			}
			VoxelShape shape = state.getCollisionShape(level, pos);
			if (shape.isEmpty()) {
				continue;
			}
			double surface = pos.getY() + shape.max(Direction.Axis.Y);
			if (surface > y + 0.1) {
				// over its head: a wall, not ground
				return null;
			}
			if (y - surface > MAX_DROP) {
				return null;
			}
			return pos.immutable();
		}
		return null;
	}

	/**
	 * An oval of blood on the side facing {@code face} (a wall or a ceiling), centred on {@code centre} (a point on that
	 * side), {@code a} blocks long along {@code (du, dv)} (its across and up) and {@code b} across, over every block of the
	 * side it reaches.
	 */
	static void side(ClientLevel level, Direction face, Vec3 centre, float du, float dv, float a, float b, float amount, float seed, int color,
		boolean glow) {
		Vec3 u = Stains.axisU(face), v = Stains.axisV(face);
		float reach = Math.max(a, b) * 1.3F;
		int r = Mth.ceil(reach);
		for (int i = -r; i <= r; i++) {
			for (int j = -r; j <= r; j++) {
				Vec3 point = centre.add(u.scale(i)).add(v.scale(j));
				Stains.Stain stain = at(level, face, point, color, glow);
				if (stain == null) {
					continue;
				}
				float cu = Stains.pixelU(stain, centre), cv = Stains.pixelV(stain, centre);
				Paint.blob(stain.slot, cu, cv, du, dv, a * StainSheet.TILE, b * StainSheet.TILE, amount, seed);
			}
		}
	}

	/** A pool: a body with lobes round its rim (and, heavy, specks flung past it). */
	static void pool(ClientLevel level, Vec3 centre, float radius, float stretchX, float stretchZ, float thick, int color, boolean glow) {
		float a = radius * Math.max(stretchX, stretchZ), b = radius * Math.min(stretchX, stretchZ);
		float dx = stretchX >= stretchZ ? 1.0F : 0.0F, dz = stretchX >= stretchZ ? 0.0F : 1.0F;
		float amount = Mth.lerp(Mth.clamp(thick, 0.0F, 1.0F), 0.7F, 0.95F);
		float seed = RANDOM.nextFloat() * Mth.TWO_PI;
		floor(level, centre, dx, dz, a, b, amount, seed, color, glow);
		int lobes = 2 + RANDOM.nextInt(3);
		for (int i = 0; i < lobes; i++) {
			float turn = RANDOM.nextFloat() * Mth.TWO_PI;
			float lr = radius * (0.25F + 0.2F * RANDOM.nextFloat());
			// on the rim, its long way along x or z as the pool lies
			Vec3 at = dz > 0.0F ? centre.add(Mth.sin(turn) * b * 0.85F, 0.0, Mth.cos(turn) * a * 0.85F)
				: centre.add(Mth.cos(turn) * a * 0.85F, 0.0, Mth.sin(turn) * b * 0.85F);
			floor(level, at, 1.0F, 0.0F, lr, lr, amount * 0.9F, RANDOM.nextFloat() * Mth.TWO_PI, color, glow);
		}
	}

	/** A run down the side facing {@code face} from {@code start}, {@code length} pixels, over the block edges below; a drop falls off a wall's foot. */
	static void run(ClientLevel level, Direction face, Vec3 start, int length, int color, boolean drip) {
		Vec3 u = Stains.axisU(face);
		double pixel = 1.0 / StainSheet.TILE;
		Vec3 at = start;
		length = Math.min(length, RUN_MOST);
		for (int step = 0; step < length; step++) {
			if (!dot(level, face, at, color, 0.85F - 0.015F * step, false)) {
				// off the wall's foot (or over a gap): it drips off
				if (drip) {
					Vec3 off = at.add(Stains.normal(face).scale(0.04));
					Drops.add(off.x, off.y + pixel, off.z, 0.0, -0.02, 0.0, color, 0.45F);
				}
				return;
			}
			if (step < 2) {
				dot(level, face, at.add(u.scale(pixel)), color, 0.5F, false);
			}
			if (RANDOM.nextInt(7) == 0) {
				at = at.add(u.scale(RANDOM.nextBoolean() ? pixel : -pixel));
			}
			at = at.add(0.0, -pixel, 0.0);
		}
		// it beads where it stops
		dot(level, face, at, color, 0.9F, false);
		dot(level, face, at.add(u.scale(pixel)), color, 0.6F, false);
	}

	/**
	 * An artery's jet lands at {@code hit} flying at {@code velocity}: a line drawn on along the way it flew, a pixel or two
	 * wide; on the floor, if it meets a wall it climbs it as far as its force carries (a block or two), then runs back down
	 * in drips. Andy's pick: lines only from arterial jets (cut stumps, throats, cut bursts).
	 */
	static void jet(ClientLevel level, BlockHitResult hit, Vec3 velocity, int color, float size) {
		Direction face = hit.getDirection();
		Vec3 n = Stains.normal(face);
		Vec3 along = velocity.subtract(n.scale(velocity.dot(n)));
		double speed = velocity.length();
		if (along.lengthSqr() < 1.0E-6) {
			// straight in: a splat, no line
			Stains.splat(level, hit, velocity, color, size);
			return;
		}
		along = along.normalize();
		float length = Mth.clamp((float) speed * JET_PER_SPEED * Math.max(0.6F, size), JET_LEAST, JET_MOST);
		double pixel = 1.0 / StainSheet.TILE;
		Vec3 at = hit.getLocation();
		Stains.splat(level, hit, velocity.scale(0.5), color, size * 0.7F);
		Vec3 aside = along.cross(n).normalize().scale(pixel);
		for (int step = 0; step < length; step++) {
			Vec3 next = at.add(along.scale(pixel));
			if (face == Direction.UP) {
				// along the floor: into a wall?
				BlockPos ahead = BlockPos.containing(next.x, next.y + 0.05, next.z);
				BlockState state = level.getBlockState(ahead);
				if (!state.getCollisionShape(level, ahead).isEmpty()) {
					climb(level, at, along, (length - step) * 0.8F, color);
					return;
				}
				BlockPos under = BlockPos.containing(next.x, next.y - 0.05, next.z);
				if (level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
					// off an edge: the rest flies on as a drop
					Drops.add(next.x, next.y, next.z, along.x * 0.15, 0.0, along.z * 0.15, color, size * 0.6F);
					return;
				}
			}
			float thick = 0.9F - 0.4F * step / length;
			if (!dot(level, face, next, color, thick, false)) {
				return;
			}
			if (step < length * 0.6F) {
				dot(level, face, next.add(aside), color, thick * 0.6F, false);
			}
			if (RANDOM.nextInt(9) == 0) {
				// a drop thrown off the side of it
				dot(level, face, next.add(aside.scale(RANDOM.nextBoolean() ? 3.0 : -3.0)), color, 0.6F, false);
			}
			at = next;
		}
		// it ends in a bead
		dot(level, face, at, color, 0.95F, false);
		if (face.getAxis() != Direction.Axis.Y) {
			run(level, face, at, 3 + RANDOM.nextInt(6), color, true);
		}
	}

	/** A jet running along the floor at {@code at} meets a wall the way it flies ({@code along}): it climbs up to {@code left} pixels, then runs back down. */
	private static void climb(ClientLevel level, Vec3 at, Vec3 along, float left, int color) {
		Direction face = Direction.getApproximateNearest(-along.x, 0.0, -along.z);
		double pixel = 1.0 / StainSheet.TILE;
		// where it meets the wall, just above the floor
		Vec3 wall = at.add(along.scale(pixel * 2.0)).add(0.0, pixel, 0.0);
		BlockPos block = BlockPos.containing(wall.subtract(Stains.normal(face).scale(0.001)));
		double plane = switch (face) {
			case EAST -> block.getX() + 1.0;
			case WEST -> block.getX();
			case SOUTH -> block.getZ() + 1.0;
			default -> block.getZ();
		};
		wall = face.getAxis() == Direction.Axis.X ? new Vec3(plane, wall.y, wall.z) : new Vec3(wall.x, wall.y, plane);
		float climb = Math.min(left, CLIMB_MOST);
		Vec3 up = wall;
		for (int step = 0; step < climb; step++) {
			if (!dot(level, face, up, color, 0.85F - 0.3F * step / climb, false)) {
				break;
			}
			up = up.add(0.0, pixel, 0.0);
		}
		// what reached the top runs back down
		int drips = 1 + RANDOM.nextInt(2);
		Vec3 u = Stains.axisU(face);
		for (int i = 0; i < drips; i++) {
			Vec3 from = up.add(0.0, -pixel * (1 + RANDOM.nextInt(3)), 0.0).add(u.scale(pixel * (i == 0 ? 0 : RANDOM.nextBoolean() ? 1 : -1)));
			run(level, face, from, Math.round(climb) + 4, color, false);
		}
	}

	/**
	 * Blood drawn off by blood magic: every stained pixel within {@code reach} of {@code centre} but further than
	 * {@code keep} is peeled away, from the edge in, now and then throwing up a red mote as it goes (Andy: "blood
	 * sorcerers should be seen absorbing stains").
	 */
	static void erode(ClientLevel level, Vec3 centre, float reach, float keep) {
		for (Stains.Stain stain : Stains.around(centre, reach + 1.0)) {
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					int cover = StainSheet.cover(stain.slot, x, y);
					if (cover == 0) {
						continue;
					}
					Vec3 point = Stains.point(stain, x + 0.5F, y + 0.5F, 0.0);
					double d = point.distanceTo(centre);
					// a ragged edge, not a clean circle
					double edge = keep + (RANDOM.nextFloat() - 0.5F) * 0.12;
					if (d > reach || d <= edge) {
						continue;
					}
					StainSheet.scrape(stain.slot, x, y, cover > 120 && d < edge + 0.1 ? cover / 2 : 0);
					if (RANDOM.nextInt(PEEL_MOTE) == 0) {
						Vec3 out = Stains.point(stain, x + 0.5F, y + 0.5F, 0.05);
						Drops.rise(out.x, out.y, out.z, stain.color);
					}
				}
			}
		}
	}

	/** Wiped, burned or washed: the stains within {@code range} of {@code centre} fade out over {@code ticks}. */
	static void fade(ClientLevel level, Vec3 centre, double range, int ticks) {
		long now = level.getGameTime();
		for (Stains.Stain stain : Stains.around(centre, range)) {
			if (Stains.point(stain, 8.0F, 8.0F, 0.0).distanceTo(centre) <= range + 0.75) {
				Stains.fadeOut(stain, now, ticks);
			}
		}
	}

	/** Whether any stain not fading away lies within {@code range} of {@code at}. */
	static boolean near(Vec3 at, double range) {
		for (Stains.Stain stain : Stains.around(at, range)) {
			if (stain.fadeFrom == Long.MAX_VALUE && Stains.point(stain, 8.0F, 8.0F, 0.0).distanceTo(at) <= range + 0.75) {
				return true;
			}
		}
		return false;
	}
}
