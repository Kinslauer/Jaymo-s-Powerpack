package com.jaymospowers.client.wet;

import com.jaymospowers.core.blood.BloodParticles;
import com.jaymospowers.core.wet.Puddles;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Blood standing in puddles, as rain does (Andy: "Can blood puddle the same way?"). A little of it is only a stain, as
 * ever ({@code client/blood}). What lands is also counted block by block ({@link #pour}); once a block holds {@link #STANDS}
 * it lies there as a puddle in its own colour, what is too much for it runs into the emptiest place beside it or down a
 * step, and puddles side by side join up. It only spreads while more is poured in (Andy: blood on the ground lies still).
 *
 * <p>Left alone it thickens and darkens, then dries back to the stain under it. Rain thins it: it pales into the water
 * and is gone. Magma blood cools to a crust instead, and never stands.
 */
public final class BloodPools {
	/** Blood in a block (blocks across, squared) before it stands, below which it's dried up, and what it holds before it runs over. */
	static final float STANDS = 1.4F, DRIED_UP = 0.7F, HOLDS = 2.6F;
	/** A splash's blood fills this share of its square. */
	static final float FILLS = 0.32F;
	/** Poured blood runs over at most this many times. */
	static final int RUNS = 8;
	/** Untouched this long it starts to dry (ticks), then loses this much a second; in rain, this much and this share of its colour. */
	static final int FRESH = 1800;
	static final float DRIES = 0.03F, WASHES = 0.12F, PALES = 0.15F;
	/** Blood that never stood is forgotten this long after the last of it (ticks). */
	static final int FORGOTTEN = 1200;
	/** How dark it dries, and the water it pales into. */
	static final int DRIED = 0x2A0806, WATER = 0x3F5FA8;
	static final float DARKEST = 0.6F;

	private static final class Cell {
		float amount;
		int colour, shown = -1;
		long poured;
		boolean stands;
	}

	private static final Long2ObjectOpenHashMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();

	private BloodPools() {
	}

	/** A splash (or that much more in one) {@code size} blocks across landed at (x, y, z). */
	public static void pour(ClientLevel level, double x, double y, double z, int colour, float size) {
		if (colour == BloodParticles.MAGMA || size <= 0.0F) {
			return;
		}
		BlockPos pos = BlockPos.containing(x, y + 0.1, z);
		float amount = size * size * FILLS;
		for (int run = 0; run < RUNS && amount > 0.0F; run++) {
			if (!level.getFluidState(pos).isEmpty() || Puddles.floor(level, pos.below()) == Puddles.NONE) {
				return;
			}
			Cell cell = CELLS.computeIfAbsent(pos.asLong(), c -> new Cell());
			cell.colour = cell.amount <= 0.0F ? colour : ARGB.srgbLerp(amount / (cell.amount + amount), cell.colour, colour) & 0xFFFFFF;
			cell.amount += amount;
			cell.poured = level.getGameTime();
			if (cell.amount >= STANDS) {
				stand(level, pos, cell);
			}
			amount = cell.amount - HOLDS;
			if (amount <= 0.0F) {
				return;
			}
			cell.amount = HOLDS;
			colour = cell.colour;
			pos = next(level, pos);
			if (pos == null) {
				return;
			}
		}
	}

	/** Where blood runs over to from {@code pos}: down a step if there is one, else the side that holds the least and has room. */
	private static @org.jspecify.annotations.Nullable BlockPos next(ClientLevel level, BlockPos pos) {
		int floor = Puddles.floor(level, pos.below());
		BlockPos best = null;
		float least = HOLDS;
		int from = level.getRandom().nextInt(4);
		for (int i = 0; i < 4; i++) {
			BlockPos side = pos.relative(Direction.from2DDataValue((from + i) % 4));
			if (!open(level, side)) {
				continue;
			}
			int beside = Puddles.floor(level, side.below());
			if (beside == Puddles.NONE) {
				BlockPos down = side.below();
				if (open(level, down) && Puddles.floor(level, down.below()) != Puddles.NONE) {
					return down;
				}
				continue;
			}
			Cell cell = CELLS.get(side.asLong());
			float holds = cell == null ? 0.0F : cell.amount;
			if (beside <= floor && holds < least) {
				least = holds;
				best = side;
			}
		}
		return best;
	}

	private static boolean open(ClientLevel level, BlockPos pos) {
		return level.getBlockState(pos).isAir() || level.getBlockState(pos).getBlock() instanceof com.jaymospowers.core.wet.PuddleBlock;
	}

	private static void stand(ClientLevel level, BlockPos pos, Cell cell) {
		int colour = colour(cell, level.getGameTime());
		if (!cell.stands || colour != cell.shown) {
			cell.stands = PuddlesClient.tinted(level, pos, colour, 0, true);
			cell.shown = colour;
		}
	}

	/** Its colour now: thicker and darker the longer it lies, in four steps (each redraws the ground there). */
	private static int colour(Cell cell, long now) {
		int step = Mth.clamp((int) ((now - cell.poured) * 3 / FRESH), 0, 3);
		return ARGB.srgbLerp(step / 3.0F * DARKEST, 0xFF000000 | cell.colour, 0xFF000000 | DRIED) & 0xFFFFFF;
	}

	/** Once a second. */
	static void tick(ClientLevel level, long now) {
		if (CELLS.isEmpty()) {
			return;
		}
		LongArrayList gone = new LongArrayList();
		for (Long2ObjectMap.Entry<Cell> entry : CELLS.long2ObjectEntrySet()) {
			Cell cell = entry.getValue();
			BlockPos pos = BlockPos.of(entry.getLongKey());
			boolean rained = level.isRainingAt(pos);
			if (rained) {
				cell.amount -= WASHES;
				cell.colour = ARGB.srgbLerp(PALES, 0xFF000000 | cell.colour, 0xFF000000 | WATER) & 0xFFFFFF;
			} else if (now - cell.poured > FRESH) {
				cell.amount -= DRIES;
			}
			if (cell.stands ? cell.amount < DRIED_UP : cell.amount <= 0.0F || now - cell.poured > FORGOTTEN) {
				gone.add(entry.getLongKey());
			} else if (cell.stands && (!rained || now % 60 == 0)) {
				// (rained on, it pales every third second, not every one)
				stand(level, pos, cell);
			}
		}
		for (long cell : gone.toLongArray()) {
			take(level, cell);
		}
	}

	private static void take(ClientLevel level, long cell) {
		Cell had = CELLS.remove(cell);
		if (had != null && had.stands) {
			PuddlesClient.takeUp(level, BlockPos.of(cell));
		}
	}

	/** Scrubbed, or drawn up by blood magic: the blood within {@code range} of {@code at} is gone. */
	public static void wipe(ClientLevel level, Vec3 at, double range) {
		LongArrayList gone = new LongArrayList();
		for (long cell : CELLS.keySet()) {
			BlockPos pos = BlockPos.of(cell);
			if (at.distanceToSqr(Mth.clamp(at.x, pos.getX(), pos.getX() + 1.0), pos.getY(), Mth.clamp(at.z, pos.getZ(), pos.getZ() + 1.0)) <= range * range) {
				gone.add(cell);
			}
		}
		for (long cell : gone.toLongArray()) {
			take(level, cell);
		}
	}

	/** Whether blood stands within {@code range} of {@code at}. */
	public static boolean near(Vec3 at, double range) {
		for (Long2ObjectMap.Entry<Cell> entry : CELLS.long2ObjectEntrySet()) {
			if (entry.getValue().stands && Vec3.atBottomCenterOf(BlockPos.of(entry.getLongKey())).distanceToSqr(at) <= range * range) {
				return true;
			}
		}
		return false;
	}

	static boolean lies(BlockPos pos) {
		Cell cell = CELLS.get(pos.asLong());
		return cell != null && cell.stands;
	}

	/** Its floor went, or something was built there. */
	static void gone(BlockPos pos) {
		CELLS.remove(pos.asLong());
	}

	static void clear() {
		CELLS.clear();
	}

	static int count() {
		int standing = 0;
		for (Cell cell : CELLS.values()) {
			if (cell.stands) {
				standing++;
			}
		}
		return standing;
	}
}
