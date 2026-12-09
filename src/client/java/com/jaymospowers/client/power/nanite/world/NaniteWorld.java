package com.jaymospowers.client.power.nanite.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import com.jaymospowers.power.nanite.form.SlipRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a nanite can be in the world: free, or inside the solid part of a block (the block's own shape, so the gaps in a
 * fence or under a slab are free). Nanites never show inside solid parts: they pour over steps, pile against walls and
 * thread the gaps in things they stream through.
 *
 * Looked-up blocks are kept for the rest of the tick (the world rarely changes faster, and a body asks about the same few
 * blocks thousands of times a frame).
 */
public final class NaniteWorld {
	private NaniteWorld() {
	}

	/** Not in anything solid. */
	public static final int FREE = 0;
	/** Inside the solid part of an ordinary block. */
	public static final int SOLID = 1;
	/** Inside the solid part of something a body can stream through (bars, a fence, a door with holes). */
	public static final int SLIP = 2;
	/** Inside leaves (or anything else a body pushes through like a bush). */
	public static final int SOFT = 3;

	/** One block, as far as nanites care: its shape's boxes (block space), and what kind of thing it is. */
	private record Entry(BlockState state, float[] boxes, boolean full, int kind) {
	}

	private static final Entry EMPTY = new Entry(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), new float[0], false, FREE);
	private static final Long2ObjectOpenHashMap<Entry> CACHE = new Long2ObjectOpenHashMap<>();
	private static long cachedTick = Long.MIN_VALUE;
	private static ClientLevel cachedLevel;

	/** What kind of space this point (world) is: {@link #FREE}, {@link #SOLID}, {@link #SLIP} or {@link #SOFT}. */
	public static int at(final double x, final double y, final double z) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return FREE;
		}
		final int bx = Mth.floor(x);
		final int by = Mth.floor(y);
		final int bz = Mth.floor(z);
		final Entry entry = entry(level, bx, by, bz);
		if (entry.kind == FREE) {
			return FREE;
		}
		if (entry.full) {
			return entry.kind;
		}
		final float lx = (float) (x - bx);
		final float ly = (float) (y - by);
		final float lz = (float) (z - bz);
		final float[] b = entry.boxes;
		for (int i = 0; i + 5 < b.length; i += 6) {
			if (lx >= b[i] && lx <= b[i + 3] && ly >= b[i + 1] && ly <= b[i + 4] && lz >= b[i + 2] && lz <= b[i + 5]) {
				return entry.kind;
			}
		}
		return FREE;
	}

	/** Solid for a body made of nanites (leaves and the things it can stream through count as free when {@code slips}). */
	public static boolean blocks(final double x, final double y, final double z, final boolean slips) {
		final int kind = at(x, y, z);
		return kind == SOLID || !slips && kind != FREE;
	}

	/** The block state at this spot (from the same cache). */
	public static BlockState state(final int bx, final int by, final int bz) {
		final ClientLevel level = Minecraft.getInstance().level;
		return level == null ? EMPTY.state : entry(level, bx, by, bz).state;
	}

	private static Entry entry(final ClientLevel level, final int bx, final int by, final int bz) {
		final long tick = level.getGameTime();
		if (tick != cachedTick || level != cachedLevel || CACHE.size() > 4096) {
			CACHE.clear();
			cachedTick = tick;
			cachedLevel = level;
		}
		final long key = BlockPos.asLong(bx, by, bz);
		Entry entry = CACHE.get(key);
		if (entry == null) {
			entry = make(level, new BlockPos(bx, by, bz));
			CACHE.put(key, entry);
		}
		return entry;
	}

	private static Entry make(final ClientLevel level, final BlockPos pos) {
		final BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return EMPTY;
		}
		final VoxelShape collision = state.getCollisionShape(level, pos);
		if (collision.isEmpty()) {
			return new Entry(state, new float[0], false, FREE); // grass, flowers, torches: nanites go right through
		}
		VoxelShape shape = state.getShape(level, pos);
		if (shape.isEmpty()) {
			shape = collision;
		}
		final int kind = state.is(SlipRules.SOFT) ? SOFT : state.is(SlipRules.THROUGH) ? SLIP : SOLID;
		if (Block.isShapeFullBlock(shape)) {
			return new Entry(state, new float[0], true, kind);
		}
		final java.util.List<AABB> parts = shape.toAabbs();
		final float[] boxes = new float[parts.size() * 6];
		for (int i = 0; i < parts.size(); i++) {
			final AABB part = parts.get(i);
			boxes[i * 6] = (float) part.minX;
			boxes[i * 6 + 1] = (float) part.minY;
			boxes[i * 6 + 2] = (float) part.minZ;
			boxes[i * 6 + 3] = (float) part.maxX;
			boxes[i * 6 + 4] = (float) part.maxY;
			boxes[i * 6 + 5] = (float) part.maxZ;
		}
		return new Entry(state, boxes, false, kind);
	}

	/** The shape's boxes of the block at this spot (block space, min x y z max x y z each), and whether it fills the block. */
	static float[] boxes(final int bx, final int by, final int bz) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return new float[0];
		}
		final Entry entry = entry(level, bx, by, bz);
		return entry.full ? new float[] {0, 0, 0, 1, 1, 1} : entry.kind == FREE ? new float[0] : entry.boxes;
	}

	static int kind(final int bx, final int by, final int bz) {
		final ClientLevel level = Minecraft.getInstance().level;
		return level == null ? FREE : entry(level, bx, by, bz).kind;
	}
}
