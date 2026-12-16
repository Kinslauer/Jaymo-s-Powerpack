package com.jaymospowers.tinkering.smeltery;

import com.jaymospowers.tinkering.Tinkering;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's smeltery picks j1 to j3, u1) What Jaymo's Kingdoms' town smiths do at a smeltery, its alloyer and its casting
 * table, and what a smith gives back for metal left to be smelted. Kingdoms calls these by reflection, so they take and
 * give only the game's own types.
 */
public final class TownSmelting {
	private TownSmelting() {
	}

	private static @Nullable SmelteryEntity smeltery(Level level, BlockPos controller) {
		return level.getBlockEntity(controller) instanceof SmelteryEntity s ? s : null;
	}

	/** Whether the smeltery at {@code controller} stands whole. */
	public static boolean formed(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		return s != null && s.formed();
	}

	/** Its lava fuel (mB), 0 when cold. */
	public static int fuel(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		return s == null ? 0 : s.fuel();
	}

	/**
	 * A smith lights it: a bucket of lava (the town's, taken as had) set in its fuel slot, if that's free; the empty
	 * buckets the smith takes away. True if a bucket went in.
	 */
	public static boolean light(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		if (s == null || !s.formed()) {
			return false;
		}
		s.removeItemNoUpdate(SmelteryEntity.BUCKET_SLOT);
		if (!s.getItem(SmelteryEntity.FUEL_SLOT).isEmpty() || s.fuel() + SmelteryEntity.FUEL_BUCKET > SmelteryEntity.FUEL_MAX) {
			return false;
		}
		s.setItem(SmelteryEntity.FUEL_SLOT, new ItemStack(Items.LAVA_BUCKET));
		return true;
	}

	/** Sets one of {@code stack} in a free melting slot; true if it went in (it's left untouched either way). */
	public static boolean insert(Level level, BlockPos controller, ItemStack stack) {
		SmelteryEntity s = smeltery(level, controller);
		if (s == null || !s.formed() || Melting.of(stack) == null) {
			return false;
		}
		for (int i = 0; i < s.slots(); i++) {
			if (s.getItem(i).isEmpty()) {
				s.setItem(i, stack.copyWithCount(1));
				return true;
			}
		}
		return false;
	}

	/** Whether anything is still waiting to melt in it. */
	public static boolean melting(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		if (s == null) {
			return false;
		}
		for (int i = 0; i < s.slots(); i++) {
			if (!s.getItem(i).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** How much liquid its pool holds (mB). */
	public static int pooled(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		return s == null ? 0 : s.tank().total();
	}

	/** Whether its bottom liquid is metal that pours into ingots (not blood, slime or the like). */
	public static boolean pours(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		Molten bottom = s == null ? null : s.offers();
		return bottom != null && bottom.metal() && Melting.tableAmount(ingotCast(), bottom) > 0;
	}

	/** Tips {@code mb} of the liquid called {@code molten} (its id) into the pool; how much went in. */
	public static int add(Level level, BlockPos controller, String molten, int mb) {
		SmelteryEntity s = smeltery(level, controller);
		Molten m = Molten.byId(molten);
		return s == null || m == null || !s.formed() ? 0 : s.tipIn(m, mb);
	}

	/** The inside of the smeltery at {@code controller}, as {low, high} packed positions; null if it doesn't stand. */
	public static long @Nullable [] bounds(Level level, BlockPos controller) {
		SmelteryEntity s = smeltery(level, controller);
		return s == null || !s.formed() ? null : new long[] {s.low().asLong(), s.high().asLong()};
	}

	/** Opens the faucet at {@code faucet}; true if it's pouring. */
	public static boolean pour(Level level, BlockPos faucet) {
		if (!(level.getBlockEntity(faucet) instanceof FaucetEntity f)) {
			return false;
		}
		f.open();
		return f.pouring() != null;
	}

	/** Whether the faucet at {@code faucet} is pouring. */
	public static boolean pouring(Level level, BlockPos faucet) {
		return level.getBlockEntity(faucet) instanceof FaucetEntity f && f.pouring() != null;
	}

	/** Whether the casting table or basin at {@code table} is filling or cooling (nothing to take yet). */
	public static boolean filling(Level level, BlockPos table) {
		return level.getBlockEntity(table) instanceof CastingEntity c && c.amount() > 0 && c.output().isEmpty();
	}

	/** What's cast on the table at {@code table}, taken off it (the cast stays); empty when nothing's done. */
	public static ItemStack take(Level level, BlockPos table) {
		if (level.getBlockEntity(table) instanceof CastingEntity c && !c.output().isEmpty()) {
			return c.take();
		}
		return ItemStack.EMPTY;
	}

	/** Sets an ingot cast on the casting table at {@code table} if it has none; true if it has one now. */
	public static boolean cast(Level level, BlockPos table) {
		if (!(level.getBlockEntity(table) instanceof CastingEntity c) || c.basin()) {
			return false;
		}
		return !c.cast().isEmpty() || c.putCast(ingotCast());
	}

	/** Whether {@code stack} melts down in a smeltery. */
	public static boolean meltable(ItemStack stack) {
		return !stack.isEmpty() && Melting.of(stack) != null;
	}

	/**
	 * What a smith hands back for {@code stack} (all of it) melted and poured: ingots of each metal in it, and nuggets for
	 * what's left over (less than a nugget is lost). Liquids that aren't metal are left in the pool.
	 */
	public static List<ItemStack> poured(ItemStack stack) {
		List<ItemStack> out = new ArrayList<>();
		Melting.Result result = stack.isEmpty() ? null : Melting.of(stack);
		if (result == null) {
			return out;
		}
		ItemStack nuggetCast = new ItemStack(Tinkering.CASTS.get(CastItem.Shape.NUGGET));
		for (Melting.Input part : result.parts()) {
			if (!part.molten().metal()) {
				continue;
			}
			int mb = part.amount() * stack.getCount();
			ItemStack ingot = Melting.tableResult(ingotCast(), part.molten());
			ItemStack nugget = Melting.tableResult(nuggetCast, part.molten());
			if (ingot != null && mb >= Molten.INGOT) {
				add(out, ingot, mb / Molten.INGOT);
				mb %= Molten.INGOT;
			}
			if (nugget != null && mb >= Molten.NUGGET) {
				add(out, nugget, mb / Molten.NUGGET);
			}
		}
		return out;
	}

	private static void add(List<ItemStack> out, ItemStack one, int count) {
		while (count > 0) {
			int n = Math.min(count, one.getMaxStackSize());
			out.add(one.copyWithCount(n));
			count -= n;
		}
	}

	private static ItemStack ingotCast() {
		return new ItemStack(Tinkering.CASTS.get(CastItem.Shape.INGOT));
	}

	/** Sets one of {@code stack} in the melter at {@code melter} (a camp's rough smeltery); true if it went in. */
	public static boolean melterInsert(Level level, BlockPos melter, ItemStack stack) {
		return level.getBlockEntity(melter) instanceof MelterEntity m && m.insert(stack.copyWithCount(1));
	}

	/** Whether the melter at {@code melter} still has something melting in it. */
	public static boolean melterBusy(Level level, BlockPos melter) {
		if (!(level.getBlockEntity(melter) instanceof MelterEntity m)) {
			return false;
		}
		for (ItemStack stack : m.items()) {
			if (!stack.isEmpty()) {
				return true;
			}
		}
		return false;
	}
}
