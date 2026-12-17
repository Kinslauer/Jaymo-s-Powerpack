package com.jaymoskitchen.client.splat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blood on the sides of blocks: one {@link Stain} for each stained side, its picture in a {@link StainSheet} slot. A drop
 * that lands paints a splat there (a blob stretched the way it flew, the flatter it struck the longer, with lobes and
 * fingers at its front edge and drops flung on past it); on a wall a heavy one runs down and drips off the bottom, and
 * a ceiling's drips now and then. A stain dries from fresh to dark brown over {@link #DRY} ticks and fades away by
 * {@link #LIFE}; rain washes it away three times as fast, and water over it washes it off at once, the blood drifting away
 * as a cloud ({@link Water}). When a block changes, its stains go: a broken block's blood falls as a few drops that splat
 * again below, and a door's turns with it as it swings. When every slot is used, the oldest goes.
 *
 * <p>With Jaymo's Powers the same stains hold Powers' blood too ({@link StainApi}): its pools, wall and ceiling marks, prints
 * and lasting stains are painted in here, in block pixels.
 *
 * <p>Cost: a client tick looks over at most {@link #CHECKS_PER_TICK} stains (rain, a changed block, gone); a frame draws
 * each stain within {@link #RANGE} blocks ({@link #RANGE_REDUCED} on the lighter setting) and facing the camera as one
 * quad, one batch per sheet, and sends at most {@link StainSheet#UPLOADS_PER_FRAME} sheets.
 */
final class Stains {
	/**
	 * Ticks a stain takes to dry brown (4 minutes), and to be gone (10 minutes, as Powers' lasting stains: Andy's pick,
	 * 2026-12-17), and how long it takes to fade before that.
	 */
	static final int DRY = 4800, LIFE = 12000, FADE = 1200;
	/** Stains at once, at most, and on the lighter setting. */
	static final int MAX = StainSheet.SLOTS - StainSheet.FIRST_STAIN, MAX_REDUCED = 512;
	/** A drop at least this big leaves the finest flecks round its splat (Andy: flecks only from heavy hits). */
	static final float FLECKS_FROM = 1.0F;
	/** Stains within this many blocks of the player are looked at every {@link #NEAR_EVERY} ticks (a block broken, a door swung). */
	static final double NEAR = 16.0;
	static final int NEAR_EVERY = 2;
	/** Glowing (magma) blood cools to a dark crust over this many ticks; what it cools to. */
	static final int GLOW_TICKS = 900;
	static final int CRUST = 0x3A2622;
	/** Covered pixels of a broken block's stain that fall as drops, at most. */
	static final int FALL_DROPS = 3;
	/** How far off (blocks) stains are drawn. */
	static final double RANGE = 48.0, RANGE_REDUCED = 32.0;
	/** Stains looked over each tick. */
	static final int CHECKS_PER_TICK = 16;
	/** How far a stain stands off its block (blocks), so it doesn't flicker into it, and how much more for each block off the camera. */
	static final float LIFT = 0.002F, LIFT_PER_BLOCK = 0.0001F;
	/** What blood dries toward: a dark brown. */
	static final int DRIED = 0x2E1A10;

	/** One stained side of one block. */
	static final class Stain {
		BlockPos pos;
		Direction face;
		BlockState state;
		final int slot;
		/** Where the side is, across the block (0 to 1), and the part of it the block covers (0 to 1 each way). */
		float depth, u0, u1, v0, v1;
		int color;
		long born, checked;
		/** Glowing blood (magma): lit by itself while hot, cooling to a crust. */
		boolean glow;
		/** Wiped, burned or drawn away: fading out from this tick over {@link #fadeTicks}. */
		long fadeFrom = Long.MAX_VALUE;
		int fadeTicks;
		/** Drops still to fall from a ceiling's stain. */
		int drips;
		int index;
		boolean gone;

		Stain(BlockPos pos, Direction face, BlockState state, int slot, float depth, float u0, float u1, float v0, float v1, int color, long born) {
			this.pos = pos;
			this.face = face;
			this.state = state;
			this.slot = slot;
			this.depth = depth;
			this.u0 = u0;
			this.u1 = u1;
			this.v0 = v0;
			this.v1 = v1;
			this.color = color;
			this.born = born;
			this.checked = born;
		}
	}

	private static final Map<BlockPos, Stain[]> BY_BLOCK = new HashMap<>();
	private static final List<Stain> ALL = new ArrayList<>();
	private static final List<Stain> DRIPPING = new ArrayList<>();
	private static final List<Stain> FADING = new ArrayList<>();
	private static int nearTick;
	private static final int[] FREE = new int[StainSheet.SLOTS];
	private static int free = -1, checkAt;
	private static final RandomSource RANDOM = RandomSource.create();
	/** Stains drawn last frame (for {@code /kitchenblood stats}). */
	static int drawn;

	private Stains() {
	}

	static int count() {
		return ALL.size();
	}

	/** Every stain gone (a new world). */
	static void clear() {
		for (Stain stain : ALL) {
			StainSheet.clear(stain.slot);
		}
		ALL.clear();
		BY_BLOCK.clear();
		DRIPPING.clear();
		FADING.clear();
		free = -1;
	}

	// --- the sides' axes: across (U) and up (V) a side, and the axis it faces along (A) ---

	static Vec3 axisU(Direction face) {
		return face.getAxis() == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
	}

	static Vec3 axisV(Direction face) {
		return face.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
	}

	static Vec3 axisA(Direction face) {
		return switch (face.getAxis()) {
			case X -> new Vec3(1, 0, 0);
			case Y -> new Vec3(0, 1, 0);
			case Z -> new Vec3(0, 0, 1);
		};
	}

	static Vec3 normal(Direction face) {
		return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
	}

	private static double along(Vec3 v, Direction.Axis axis) {
		return switch (axis) {
			case X -> v.x;
			case Y -> v.y;
			case Z -> v.z;
		};
	}

	/** The stain on {@code face} of {@code pos}, or null. */
	static Stain at(BlockPos pos, Direction face) {
		Stain[] sides = BY_BLOCK.get(pos);
		return sides == null ? null : sides[face.ordinal()];
	}

	/**
	 * The stain at {@code hit}, made if there's none yet (taking the oldest's slot when they're all used); null if blood
	 * can't stay there (air, a block with nothing to stand on, a different level of a stepped side than the stain has).
	 */
	static Stain stainAt(ClientLevel level, BlockPos pos, Direction face, Vec3 point, int color) {
		long now = level.getGameTime();
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty()) {
			return null;
		}
		float depth = (float) Mth.clamp(along(point, face.getAxis()) - along(Vec3.atLowerCornerOf(pos), face.getAxis()), 0.0, 1.0);
		Stain stain = at(pos, face);
		if (stain != null) {
			if (stain.state != state) {
				remove(stain);
			} else {
				return Math.abs(stain.depth - depth) > 0.05F ? null : stain;
			}
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return null;
		}
		Direction.Axis uAxis = face.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		Direction.Axis vAxis = face.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
		float u0 = (float) Mth.clamp(shape.min(uAxis), 0.0, 1.0), u1 = (float) Mth.clamp(shape.max(uAxis), 0.0, 1.0);
		float v0 = (float) Mth.clamp(shape.min(vAxis), 0.0, 1.0), v1 = (float) Mth.clamp(shape.max(vAxis), 0.0, 1.0);
		if (u1 - u0 < 0.05F || v1 - v0 < 0.05F) {
			return null;
		}
		int cap = BloodSettings.reduced() ? MAX_REDUCED : MAX;
		while (ALL.size() >= cap) {
			remove(oldest());
		}
		int slot = takeSlot();
		if (slot < 0) {
			remove(oldest());
			slot = takeSlot();
		}
		stain = new Stain(pos.immutable(), face, state, slot, depth, u0, u1, v0, v1, color, now);
		stain.index = ALL.size();
		ALL.add(stain);
		BY_BLOCK.computeIfAbsent(stain.pos, p -> new Stain[6])[face.ordinal()] = stain;
		return stain;
	}

	private static int takeSlot() {
		if (free < 0) {
			// first time: every slot but the drop's and the solid one is free
			free = 0;
			for (int slot = StainSheet.SLOTS - 1; slot >= StainSheet.FIRST_STAIN; slot--) {
				FREE[free++] = slot;
			}
		}
		return free == 0 ? -1 : FREE[--free];
	}

	private static Stain oldest() {
		Stain oldest = ALL.get(0);
		for (Stain stain : ALL) {
			if (stain.born < oldest.born) {
				oldest = stain;
			}
		}
		return oldest;
	}

	static void remove(Stain stain) {
		if (stain.gone) {
			return;
		}
		stain.gone = true;
		Stain last = ALL.remove(ALL.size() - 1);
		if (last != stain) {
			ALL.set(stain.index, last);
			last.index = stain.index;
		}
		Stain[] sides = BY_BLOCK.get(stain.pos);
		if (sides != null) {
			sides[stain.face.ordinal()] = null;
			boolean any = false;
			for (Stain side : sides) {
				any |= side != null;
			}
			if (!any) {
				BY_BLOCK.remove(stain.pos);
			}
		}
		StainSheet.clear(stain.slot);
		FREE[free++] = stain.slot;
	}

	/** Where {@code point} falls on {@code stain}'s side, in its pixels (0 to 16 each way). */
	static float pixelU(Stain stain, Vec3 point) {
		return (float) (point.subtract(Vec3.atLowerCornerOf(stain.pos)).dot(axisU(stain.face)) * StainSheet.TILE);
	}

	static float pixelV(Stain stain, Vec3 point) {
		return (float) (point.subtract(Vec3.atLowerCornerOf(stain.pos)).dot(axisV(stain.face)) * StainSheet.TILE);
	}

	/** The world point at pixel {@code pu, pv} of {@code stain}'s side, {@code out} blocks off it. */
	static Vec3 point(Stain stain, float pu, float pv, double out) {
		return Vec3.atLowerCornerOf(stain.pos).add(axisU(stain.face).scale(pu / StainSheet.TILE)).add(axisV(stain.face).scale(pv / StainSheet.TILE))
			.add(axisA(stain.face).scale(stain.depth)).add(normal(stain.face).scale(out));
	}

	/** Fresh blood on {@code stain}: it looks fresher again, and takes a little of the new blood's colour. */
	static void freshen(Stain stain, long now, int color) {
		stain.born = Math.max(stain.born, now - DRY / 4);
		if (stain.fadeFrom != Long.MAX_VALUE) {
			// (bled on again while it was being wiped away: it stays)
			stain.fadeFrom = Long.MAX_VALUE;
		}
		if (color != stain.color) {
			stain.color = mix(stain.color, color, 0.3F);
		}
	}

	/**
	 * A drop of {@code color} blood {@code size} big (about 0.4 to 1.4) flying at {@code velocity} lands at {@code hit}: a
	 * splat, and on a wall maybe a run down it, on a ceiling drips to come.
	 */
	static void splat(ClientLevel level, BlockHitResult hit, Vec3 velocity, int color, float size) {
		Direction face = hit.getDirection();
		Stain stain = stainAt(level, hit.getBlockPos(), face, hit.getLocation(), color);
		if (stain == null) {
			return;
		}
		freshen(stain, level.getGameTime(), color);
		float cu = pixelU(stain, hit.getLocation()), cv = pixelV(stain, hit.getLocation());
		Vec3 u = axisU(face), v = axisV(face);
		float vu = (float) velocity.dot(u), vv = (float) velocity.dot(v), vn = (float) Math.abs(velocity.dot(axisA(face)));
		boolean light = BloodSettings.reduced();
		Paint.splat(stain.slot, cu, cv, vu, vv, vn, size, light || size < FLECKS_FROM, RANDOM);
		if (face.getAxis() != Direction.Axis.Y && size >= 0.7F && RANDOM.nextFloat() < 0.55F) {
			// a run down the wall, dripping off the bottom if it gets there
			int length = 3 + RANDOM.nextInt(2 + Math.round(6 * size));
			float bottom = Paint.run(stain.slot, cu, cv, length, RANDOM);
			if (bottom <= stain.v0 * StainSheet.TILE + 0.5F && stain.v0 < 0.01F && !light) {
				Vec3 off = point(stain, cu, stain.v0 * StainSheet.TILE, 0.04);
				Drops.add(off.x, off.y - 0.02, off.z, 0.0, -0.02, 0.0, stain.color, 0.45F);
			}
		} else if (face == Direction.DOWN) {
			if (stain.drips == 0) {
				DRIPPING.add(stain);
			}
			stain.drips = Math.min(6, stain.drips + 1 + RANDOM.nextInt(2));
		}
	}

	/**
	 * A footprint in {@code color} blood, {@code strength} (0 to 1) thick, at {@code point} on the top of {@code pos},
	 * pointing {@code fx, fz}, {@code size} big (1 for a grown player).
	 */
	static void print(ClientLevel level, BlockPos pos, Vec3 point, float fx, float fz, int color, float strength, float size) {
		Stain stain = stainAt(level, pos, Direction.UP, point, color);
		if (stain == null) {
			return;
		}
		freshen(stain, level.getGameTime(), color);
		Paint.print(stain.slot, pixelU(stain, point), pixelV(stain, point), fx, fz, strength, size);
	}

	/** A small round spot of blood at {@code point} on the top of {@code pos} (a body's pool growing). */
	static void pool(ClientLevel level, BlockPos pos, Vec3 point, int color, float radius) {
		Stain stain = stainAt(level, pos, Direction.UP, point, color);
		if (stain == null) {
			return;
		}
		freshen(stain, level.getGameTime(), color);
		Paint.blob(stain.slot, pixelU(stain, point), pixelV(stain, point), 1.0F, 0.0F, radius, radius * (0.8F + 0.4F * RANDOM.nextFloat()), 0.55F,
			RANDOM.nextFloat() * 6.28F);
	}

	/** How wet the top of {@code pos} is at {@code point}: its blood's colour if there's fresh blood there, else -1. */
	static int wetAt(ClientLevel level, BlockPos pos, Vec3 point) {
		Stain stain = at(pos, Direction.UP);
		if (stain == null || level.getGameTime() - stain.born > DRY / 2) {
			return -1;
		}
		int x = Mth.floor(pixelU(stain, point)), y = Mth.floor(pixelV(stain, point));
		int found = 0;
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				if (x + dx >= 0 && x + dx < 16 && y + dy >= 0 && y + dy < 16) {
					found = Math.max(found, StainSheet.cover(stain.slot, x + dx, y + dy));
				}
			}
		}
		return found >= 120 ? stain.color : -1;
	}

	/** A tick: a few stains looked over (rain, a changed block, faded away), the ones near looked at often, and ceilings drip. */
	static void tick(ClientLevel level, Vec3 player) {
		long now = level.getGameTime();
		boolean raining = level.isRaining();
		if (++nearTick >= NEAR_EVERY) {
			nearTick = 0;
			for (int i = ALL.size() - 1; i >= 0; i--) {
				if (i >= ALL.size()) {
					continue;
				}
				Stain stain = ALL.get(i);
				if (stain.pos.distToCenterSqr(player) <= NEAR * NEAR && level.hasChunkAt(stain.pos)) {
					BlockState state = level.getBlockState(stain.pos);
					if (state != stain.state) {
						changed(level, stain, state);
					} else if (washed(level, stain)) {
						Water.wash(level, stain);
						remove(stain);
					}
				}
			}
		}
		for (int i = FADING.size() - 1; i >= 0; i--) {
			Stain stain = FADING.get(i);
			if (stain.gone || stain.fadeFrom == Long.MAX_VALUE) {
				FADING.remove(i);
			} else if (now - stain.fadeFrom >= stain.fadeTicks) {
				FADING.remove(i);
				remove(stain);
			}
		}
		for (int n = 0; n < CHECKS_PER_TICK && !ALL.isEmpty(); n++) {
			if (checkAt >= ALL.size()) {
				checkAt = 0;
			}
			Stain stain = ALL.get(checkAt);
			long since = now - stain.checked;
			stain.checked = now;
			if (raining && stain.face != Direction.DOWN && level.hasChunkAt(stain.pos) && level.isRainingAt(stain.pos.relative(stain.face))) {
				// rain washes it three times as fast
				stain.born -= since * 2;
			}
			if (now - stain.born >= LIFE) {
				remove(stain);
				// (the last one took its place: look at that one next)
			} else if (level.hasChunkAt(stain.pos) && level.getBlockState(stain.pos) != stain.state) {
				if (!changed(level, stain, level.getBlockState(stain.pos))) {
					checkAt++;
				}
			} else if (level.hasChunkAt(stain.pos) && washed(level, stain)) {
				Water.wash(level, stain);
				remove(stain);
			} else {
				checkAt++;
			}
		}
		for (int i = DRIPPING.size() - 1; i >= 0; i--) {
			Stain stain = DRIPPING.get(i);
			if (stain.gone || stain.drips <= 0) {
				stain.drips = 0;
				DRIPPING.remove(i);
				continue;
			}
			if (RANDOM.nextInt(40) == 0) {
				// from somewhere the ceiling is wet
				for (int tries = 0; tries < 6; tries++) {
					int x = RANDOM.nextInt(16), y = RANDOM.nextInt(16);
					if (StainSheet.cover(stain.slot, x, y) >= 100) {
						Vec3 at = point(stain, x + 0.5F, y + 0.5F, 0.03);
						Drops.add(at.x, at.y, at.z, 0.0, -0.01, 0.0, stain.color, 0.4F + 0.3F * RANDOM.nextFloat());
						stain.drips--;
						break;
					}
				}
			}
		}
	}

	/** Whether water stands over {@code stain} (or in its block): it's washed off. */
	private static boolean washed(ClientLevel level, Stain stain) {
		return level.getFluidState(stain.pos.relative(stain.face)).is(FluidTags.WATER) || level.getFluidState(stain.pos).is(FluidTags.WATER);
	}

	/**
	 * {@code stain}'s block is {@code now} something else. A door that swung keeps its blood, turned with it; otherwise the
	 * stain goes, and if the block was broken (nothing to stand on now) a few drops of it fall. True if the stain is kept.
	 */
	private static boolean changed(ClientLevel level, Stain stain, BlockState now) {
		if (swung(stain, now)) {
			return true;
		}
		if (now.getCollisionShape(level, stain.pos).isEmpty()) {
			fall(stain);
		}
		remove(stain);
		return false;
	}

	/** A few of a broken block's stained pixels fall as drops (Andy's pick: blood falls off a broken bloody block). */
	private static void fall(Stain stain) {
		int fallen = 0;
		for (int tries = 0; tries < 24 && fallen < FALL_DROPS; tries++) {
			int x = RANDOM.nextInt(16), y = RANDOM.nextInt(16);
			if (StainSheet.cover(stain.slot, x, y) >= 100) {
				Vec3 at = point(stain, x + 0.5F, y + 0.5F, 0.02);
				Drops.add(at.x, at.y, at.z, (RANDOM.nextFloat() - 0.5F) * 0.04F, -0.02, (RANDOM.nextFloat() - 0.5F) * 0.04F, stain.color,
					0.5F + 0.4F * RANDOM.nextFloat());
				fallen++;
			}
		}
	}

	/**
	 * Whether {@code now} is {@code stain}'s door swung open or shut: if so the stain turns with it (a quarter turn about
	 * the hinge, as the door's own shape does) and is kept; a door that only changed otherwise (powered) keeps it as it is.
	 */
	private static boolean swung(Stain stain, BlockState now) {
		BlockState was = stain.state;
		if (was.getBlock() != now.getBlock() || !(now.getBlock() instanceof DoorBlock) || !was.hasProperty(DoorBlock.OPEN)) {
			return false;
		}
		boolean open = now.getValue(DoorBlock.OPEN);
		if (open == was.getValue(DoorBlock.OPEN) && now.getValue(DoorBlock.FACING) == was.getValue(DoorBlock.FACING)
			&& now.getValue(DoorBlock.HINGE) == was.getValue(DoorBlock.HINGE)) {
			stain.state = now;
			return true;
		}
		if (open == was.getValue(DoorBlock.OPEN) || stain.face.getAxis() == Direction.Axis.Y) {
			return false;
		}
		// opening, a right-hinged door turns anticlockwise (seen from above), a left-hinged one clockwise; shutting, back
		boolean right = now.getValue(DoorBlock.HINGE) == DoorHingeSide.RIGHT;
		Direction face = right == open ? stain.face.getCounterClockWise() : stain.face.getClockWise();
		Stain[] sides = BY_BLOCK.get(stain.pos);
		if (sides == null || sides[face.ordinal()] != null && sides[face.ordinal()] != stain) {
			return false;
		}
		VoxelShape shape = now.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, stain.pos);
		if (shape.isEmpty()) {
			return false;
		}
		Direction.Axis uAxis = face.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		sides[stain.face.ordinal()] = null;
		sides[face.ordinal()] = stain;
		stain.face = face;
		stain.state = now;
		stain.depth = (float) Mth.clamp(face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? shape.max(face.getAxis())
			: shape.min(face.getAxis()), 0.0, 1.0);
		stain.u0 = (float) Mth.clamp(shape.min(uAxis), 0.0, 1.0);
		stain.u1 = (float) Mth.clamp(shape.max(uAxis), 0.0, 1.0);
		stain.v0 = (float) Mth.clamp(shape.min(Direction.Axis.Y), 0.0, 1.0);
		stain.v1 = (float) Mth.clamp(shape.max(Direction.Axis.Y), 0.0, 1.0);
		return true;
	}

	/** Wiped, burned or drawn away: {@code stain} fades out over {@code ticks} (sooner than it would, never later). */
	static void fadeOut(Stain stain, long now, int ticks) {
		long end = now + ticks;
		if (stain.fadeFrom != Long.MAX_VALUE && stain.fadeFrom + stain.fadeTicks <= end) {
			return;
		}
		if (stain.fadeFrom == Long.MAX_VALUE) {
			FADING.add(stain);
		}
		stain.fadeFrom = now;
		stain.fadeTicks = Math.max(1, ticks);
	}

	/** Every stain on a block within {@code range} of {@code at}, each once. */
	static List<Stain> around(Vec3 at, double range) {
		List<Stain> found = new ArrayList<>();
		int r = Mth.ceil(range);
		BlockPos centre = BlockPos.containing(at);
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-r, -r, -r), centre.offset(r, r, r))) {
			Stain[] sides = BY_BLOCK.get(pos);
			if (sides == null) {
				continue;
			}
			for (Stain side : sides) {
				if (side != null && !side.gone) {
					found.add(side);
				}
			}
		}
		return found;
	}

	/** The colour (ARGB) {@code stain} is drawn in now: drying darker, fading at the end. */
	static int tint(Stain stain, long now) {
		long age = now - stain.born;
		int rgb;
		if (stain.glow) {
			float cool = Mth.clamp(age / (float) GLOW_TICKS, 0.0F, 1.0F);
			rgb = mix(stain.color, CRUST, cool * cool);
		} else {
			float dry = Mth.clamp(age / (float) DRY, 0.0F, 1.0F);
			rgb = mix(stain.color, dried(stain.color), dry * dry * (3.0F - 2.0F * dry));
		}
		float alpha = 0.92F * BloodSettings.opacity() * Mth.clamp((LIFE - age) / (float) FADE, 0.0F, 1.0F);
		if (stain.fadeFrom != Long.MAX_VALUE) {
			alpha *= Mth.clamp(1.0F - (now - stain.fadeFrom) / (float) stain.fadeTicks, 0.0F, 1.0F);
		}
		return Math.round(alpha * 255) << 24 | rgb;
	}

	/** What {@code color} dries to: much darker, toward brown. */
	static int dried(int color) {
		return mix(mix(color, 0x000000, 0.55F), DRIED, 0.5F);
	}

	static int mix(int a, int b, float t) {
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return r << 16 | g << 8 | bl;
	}

	/** One stain to draw this frame: where, in what colour, how lit. */
	private record Draw(Stain stain, int color, int light, float lift) {
	}

	@SuppressWarnings("unchecked")
	private static final List<Draw>[] PAGES = new List[StainSheet.PAGES];

	static void render(LevelRenderContext context, ClientLevel level) {
		drawn = 0;
		if (ALL.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		double range = BloodSettings.reduced() ? RANGE_REDUCED : RANGE;
		long now = level.getGameTime();
		for (int page = 0; page < PAGES.length; page++) {
			PAGES[page] = null;
		}
		for (Stain stain : ALL) {
			double dx = stain.pos.getX() + 0.5 - camera.x, dy = stain.pos.getY() + 0.5 - camera.y, dz = stain.pos.getZ() + 0.5 - camera.z;
			if (dx * dx + dy * dy + dz * dz > range * range) {
				continue;
			}
			// only from the side it's on
			double toCamera = along(camera, stain.face.getAxis()) - (along(Vec3.atLowerCornerOf(stain.pos), stain.face.getAxis()) + stain.depth);
			if (toCamera * stain.face.getAxisDirection().getStep() <= 0.0) {
				continue;
			}
			int color = tint(stain, now);
			if (color >>> 24 == 0) {
				continue;
			}
			boolean edge = stain.depth <= 0.01F || stain.depth >= 0.99F;
			int light = LightCoordsUtil.getLightCoords(level, edge ? stain.pos.relative(stain.face) : stain.pos);
			if (stain.glow && now - stain.born < GLOW_TICKS) {
				// hot magma blood lights itself
				int heat = Math.round(15.0F * (1.0F - (now - stain.born) / (float) GLOW_TICKS));
				light = light & 0xFFFF0000 | Math.max(light >> 4 & 0xF, heat) << 4;
			}
			int page = StainSheet.page(stain.slot);
			if (PAGES[page] == null) {
				PAGES[page] = new ArrayList<>();
			}
			PAGES[page].add(new Draw(stain, color, light, LIFT + LIFT_PER_BLOCK * (float) Math.sqrt(dx * dx + dy * dy + dz * dz)));
			drawn++;
		}
		for (int page = 0; page < PAGES.length; page++) {
			List<Draw> draws = PAGES[page];
			if (draws == null) {
				continue;
			}
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(StainSheet.id(page)), (pose, buffer) -> {
				for (Draw draw : draws) {
					quad(pose, buffer, draw, camera);
				}
			});
		}
	}

	/** One stain's quad, wound so its front faces out of the block. */
	private static void quad(PoseStack.Pose pose, VertexConsumer buffer, Draw draw, Vec3 camera) {
		Stain s = draw.stain;
		Vec3 u = axisU(s.face), v = axisV(s.face), n = normal(s.face);
		Vec3 base = Vec3.atLowerCornerOf(s.pos).subtract(camera).add(axisA(s.face).scale(s.depth)).add(n.scale(draw.lift));
		boolean forward = u.cross(v).dot(n) > 0.0;
		float[][] corners = forward
			? new float[][] {{s.u0, s.v0}, {s.u1, s.v0}, {s.u1, s.v1}, {s.u0, s.v1}}
			: new float[][] {{s.u0, s.v0}, {s.u0, s.v1}, {s.u1, s.v1}, {s.u1, s.v0}};
		for (float[] c : corners) {
			Vec3 p = base.add(u.scale(c[0])).add(v.scale(c[1]));
			buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(draw.color).setUv(StainSheet.u(s.slot, c[0]), StainSheet.v(s.slot, c[1]))
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(draw.light).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
		}
	}
}
