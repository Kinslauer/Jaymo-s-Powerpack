package com.jaymoskingdoms;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * (Andy, 2026-12-03, a villager casting into a single water block in a field: "they should target full bodies of water,
 * a fish wouldnt have spawned in here, and they could have easily just picked it up with a bucket") Water a fish could
 * live in, so water anyone fishing for their living may cast into: a body of at least {@link #AREA} blocks across its top,
 * all joined, and at least {@link #DEEP} deep somewhere in it. A farm's water hole, a puddle, a fountain, a ditch one block
 * deep: none of them.
 * <p>
 * Every angler's spot goes through here: the town fishers ({@code TownWork}), the fishermen at their barrels
 * ({@code Jobs}), MCA's fishing chore ({@code McaFishingMixin}) and every cast from the bank ({@link Anglers}).
 */
public final class OpenWater {
	/** Least top of the water, in blocks, all joined (a pond five by five). */
	static final int AREA = 24;
	/** Least depth somewhere in it. */
	static final int DEEP = 2;
	/** Blocks of its top looked over at most for a deep enough place before it's taken for shallows. */
	static final int SEARCH = 512;
	/** Blocks climbed at most to find the top from under it. */
	static final int CLIMB = 24;

	/** This tick's answers, by the top block (every block of a body looked over gets its body's answer). */
	private static final Long2BooleanOpenHashMap SEEN = new Long2BooleanOpenHashMap();
	private static @Nullable Level seenIn;
	private static long seenAt = Long.MIN_VALUE;

	private OpenWater() {
	}

	/** Whether the water at {@code pos} (or above it) is a real body of water, deep and wide enough for fish. */
	public static boolean fishable(Level level, BlockPos pos) {
		if (!water(level, pos)) {
			return false;
		}
		BlockPos.MutableBlockPos p = pos.mutable();
		for (int i = 0; i < CLIMB && Loaded.made(level, p.above()) && water(level, p.above()); i++) {
			p.move(Direction.UP);
		}
		long now = level.getGameTime();
		if (seenIn != level || seenAt != now) {
			SEEN.clear();
			seenIn = level;
			seenAt = now;
		}
		long top = p.asLong();
		if (SEEN.containsKey(top)) {
			return SEEN.get(top);
		}
		// across the top, block by block, till it's wide and deep enough or there's no more of it
		int y = p.getY();
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayFIFOQueue next = new LongArrayFIFOQueue();
		seen.add(top);
		next.enqueue(top);
		int area = 0;
		boolean deep = false;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
		while (!next.isEmpty() && area < SEARCH) {
			at.set(next.dequeueLong());
			area++;
			if (!deep && depth(level, at) >= DEEP) {
				deep = true;
			}
			if (area >= AREA && deep) {
				break;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				side.setWithOffset(at, d);
				long k = side.asLong();
				if (side.getY() == y && !seen.contains(k) && Loaded.made(level, side) && water(level, side)) {
					seen.add(k);
					next.enqueue(k);
				}
			}
		}
		boolean ok = area >= AREA && deep;
		var it = seen.iterator();
		while (it.hasNext()) {
			SEEN.put(it.nextLong(), ok);
		}
		return ok;
	}

	/** Water from {@code top} down, counted to {@link #DEEP}. */
	private static int depth(Level level, BlockPos top) {
		BlockPos.MutableBlockPos p = top.mutable();
		int n = 0;
		while (n < DEEP && water(level, p)) {
			n++;
			p.move(Direction.DOWN);
		}
		return n;
	}

	private static boolean water(Level level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER);
	}
}
