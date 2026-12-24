package com.jaymospowers.tinkering.smeltery;

import com.jaymospowers.tinkering.Tinkering;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import com.jaymostinkering.neo.items.IItemHandler;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.FaucetBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.component.TankBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.MelterBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.controller.SmelteryBlockEntity;

/**
 * (Andy's smeltery picks j1 to j3, u1) What Jaymo's Kingdoms' town smiths do at a Tinkers' smeltery, its alloyer and its
 * casting table, and what a smith gives back for metal left to be smelted. Kingdoms calls these by reflection, so they take
 * and give only the game's own types.
 */
public final class TownSmelting {
	/** A bucket of lava (mB). */
	private static final int BUCKET = 1000;

	private TownSmelting() {
	}

	private static @Nullable SmelteryBlockEntity smeltery(Level level, BlockPos controller) {
		return level.getBlockEntity(controller) instanceof SmelteryBlockEntity s ? s : null;
	}

	private static boolean stands(@Nullable SmelteryBlockEntity s) {
		return s != null && s.getStructure() != null;
	}

	/** Whether the smeltery at {@code controller} stands whole. */
	public static boolean formed(Level level, BlockPos controller) {
		return stands(smeltery(level, controller));
	}

	/** The tanks in its walls, where its fuel is. */
	private static List<TankBlockEntity> tanks(Level level, @Nullable SmelteryBlockEntity s) {
		List<TankBlockEntity> tanks = new ArrayList<>();
		if (stands(s)) {
			for (BlockPos at : s.getStructure().getTanks()) {
				if (level.getBlockEntity(at) instanceof TankBlockEntity tank) {
					tanks.add(tank);
				}
			}
		}
		return tanks;
	}

	/** Its lava fuel (mB), 0 when cold. */
	public static int fuel(Level level, BlockPos controller) {
		int fuel = 0;
		for (TankBlockEntity tank : tanks(level, smeltery(level, controller))) {
			FluidStack held = tank.getTank().getFluid();
			if (held.is(Fluids.LAVA)) {
				fuel += held.getAmount();
			}
		}
		return fuel;
	}

	/** A smith lights it: a bucket of lava (the town's, taken as had) poured into a tank in its wall with room for it. True if one went in. */
	public static boolean light(Level level, BlockPos controller) {
		FluidStack lava = new FluidStack(Fluids.LAVA, BUCKET);
		for (TankBlockEntity tank : tanks(level, smeltery(level, controller))) {
			if (tank.getTank().fill(lava, FluidAction.SIMULATE) == BUCKET) {
				tank.getTank().fill(lava, FluidAction.EXECUTE);
				return true;
			}
		}
		return false;
	}

	/** Sets one of {@code stack} in a free melting slot; true if it went in (it's left untouched either way). */
	public static boolean insert(Level level, BlockPos controller, ItemStack stack) {
		SmelteryBlockEntity s = smeltery(level, controller);
		return stands(s) && meltable(stack) && insert(s.getMeltingInventory(), stack);
	}

	private static boolean insert(IItemHandler slots, ItemStack stack) {
		for (int i = 0; i < slots.getSlots(); i++) {
			if (slots.getStackInSlot(i).isEmpty() && slots.insertItem(i, stack.copyWithCount(1), false).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static boolean busy(IItemHandler slots) {
		for (int i = 0; i < slots.getSlots(); i++) {
			if (!slots.getStackInSlot(i).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** Whether anything is still waiting to melt in it. */
	public static boolean melting(Level level, BlockPos controller) {
		SmelteryBlockEntity s = smeltery(level, controller);
		return s != null && busy(s.getMeltingInventory());
	}

	/** How much liquid its pool holds (mB). */
	public static int pooled(Level level, BlockPos controller) {
		SmelteryBlockEntity s = smeltery(level, controller);
		int pooled = 0;
		for (int i = 0; s != null && i < s.getTank().getTanks(); i++) {
			pooled += s.getTank().getFluidInTank(i).getAmount();
		}
		return pooled;
	}

	/** Whether its bottom liquid is metal that pours into ingots (not blood, slime or the like). */
	public static boolean pours(Level level, BlockPos controller) {
		SmelteryBlockEntity s = smeltery(level, controller);
		if (s == null || s.getTank().getTanks() == 0) {
			return false;
		}
		Molten bottom = Molten.of(s.getTank().getFluidInTank(0).getFluid());
		return bottom != null && ingot(bottom) != null;
	}

	/**
	 * A steel town's smith fines the iron in the pool: coal and as much iron again tipped in, so that half of {@code mb}
	 * run out of it comes back as {@code mb} of steel. True if there was iron enough for it, and room.
	 */
	public static boolean fine(Level level, BlockPos controller, int mb) {
		SmelteryBlockEntity s = smeltery(level, controller);
		if (!stands(s)) {
			return false;
		}
		FluidStack iron = Molten.IRON.stack(mb / 2), steel = Molten.STEEL.stack(mb);
		if (s.getTank().drain(iron, FluidAction.SIMULATE).getAmount() < iron.getAmount()
			|| s.getTank().fill(steel, FluidAction.SIMULATE) < mb) {
			return false;
		}
		s.getTank().drain(iron, FluidAction.EXECUTE);
		s.getTank().fill(steel, FluidAction.EXECUTE);
		return true;
	}

	/** The inside of the smeltery at {@code controller}, as {low, high} packed positions; null if it doesn't stand. */
	public static long @Nullable [] bounds(Level level, BlockPos controller) {
		SmelteryBlockEntity s = smeltery(level, controller);
		return !stands(s) ? null : new long[] {s.getStructure().getMinInside().asLong(), s.getStructure().getMaxInside().asLong()};
	}

	/** Opens the faucet at {@code faucet}; true if it's pouring. */
	public static boolean pour(Level level, BlockPos faucet) {
		if (!(level.getBlockEntity(faucet) instanceof FaucetBlockEntity f)) {
			return false;
		}
		if (!f.isPouring()) {
			f.activate();
		}
		return f.isPouring();
	}

	/** Whether the faucet at {@code faucet} is pouring. */
	public static boolean pouring(Level level, BlockPos faucet) {
		return level.getBlockEntity(faucet) instanceof FaucetBlockEntity f && f.isPouring();
	}

	/** Whether the casting table or basin at {@code table} is filling or cooling (nothing to take yet). */
	public static boolean filling(Level level, BlockPos table) {
		return level.getBlockEntity(table) instanceof CastingBlockEntity c && !c.getTank().isEmpty();
	}

	/** What's cast on the table at {@code table}, taken off it (the cast stays); empty when nothing's done. */
	public static ItemStack take(Level level, BlockPos table) {
		if (!(level.getBlockEntity(table) instanceof CastingBlockEntity c)) {
			return ItemStack.EMPTY;
		}
		ItemStack made = c.getItem(CastingBlockEntity.OUTPUT);
		if (!made.isEmpty()) {
			c.setItem(CastingBlockEntity.OUTPUT, ItemStack.EMPTY);
			level.updateNeighborsAt(table, level.getBlockState(table).getBlock());
		}
		return made;
	}

	/** Sets an ingot cast on the casting table at {@code table} if it has none; true if it has one now. */
	public static boolean cast(Level level, BlockPos table) {
		if (!(level.getBlockEntity(table) instanceof CastingBlockEntity.Table c)) {
			return false;
		}
		if (c.getItem(CastingBlockEntity.INPUT).isEmpty()) {
			if (!c.getTank().isEmpty()) {
				return false;
			}
			c.setItem(CastingBlockEntity.INPUT, new ItemStack(TinkerSmeltery.ingotCast.get()));
		}
		return true;
	}

	/** Whether {@code stack} melts down in a smeltery. */
	public static boolean meltable(ItemStack stack) {
		return !stack.isEmpty() && !Melting.all(stack).isEmpty();
	}

	/**
	 * What a smith hands back for {@code stack} (all of it) melted and poured: ingots of each metal in it, and nuggets for
	 * what's left over (less than a nugget is lost). Liquids that aren't metal are left in the pool.
	 */
	public static List<ItemStack> poured(ItemStack stack) {
		List<ItemStack> out = new ArrayList<>();
		if (stack.isEmpty()) {
			return out;
		}
		for (FluidStack part : Melting.all(stack)) {
			Molten molten = Molten.of(part.getFluid());
			Item ingot = molten == null ? null : ingot(molten);
			if (ingot == null) {
				continue;
			}
			int mb = part.getAmount() * stack.getCount();
			add(out, new ItemStack(ingot), mb / Molten.INGOT);
			Item nugget = nugget(molten);
			if (nugget != null) {
				add(out, new ItemStack(nugget), mb % Molten.INGOT / Molten.NUGGET);
			}
		}
		return out;
	}

	private static @Nullable Item ingot(Molten molten) {
		return switch (molten) {
			case IRON -> Items.IRON_INGOT;
			case GOLD -> Items.GOLD_INGOT;
			case COPPER -> Items.COPPER_INGOT;
			default -> Tinkering.ALLOY_INGOTS.get(molten);
		};
	}

	private static @Nullable Item nugget(Molten molten) {
		return switch (molten) {
			case IRON -> Items.IRON_NUGGET;
			case GOLD -> Items.GOLD_NUGGET;
			case COPPER -> Items.COPPER_NUGGET;
			case SILVER -> Tinkering.SILVER_NUGGET;
			case SILVER_STEEL -> Tinkering.SILVER_STEEL_NUGGET;
			default -> {
				// Tinkers' own metals have a nugget beside their ingot
				Item ingot = Tinkering.ALLOY_INGOTS.get(molten);
				Identifier id = ingot == null ? null : BuiltInRegistries.ITEM.getKey(ingot);
				yield id == null ? null : BuiltInRegistries.ITEM.getOptional(id.withPath(path -> path.replace("_ingot", "_nugget"))).orElse(null);
			}
		};
	}

	private static void add(List<ItemStack> out, ItemStack one, int count) {
		while (count > 0) {
			int n = Math.min(count, one.getMaxStackSize());
			out.add(one.copyWithCount(n));
			count -= n;
		}
	}

	/** Sets one of {@code stack} in the melter at {@code melter} (a camp's rough smeltery); true if it went in. */
	public static boolean melterInsert(Level level, BlockPos melter, ItemStack stack) {
		return level.getBlockEntity(melter) instanceof MelterBlockEntity m && meltable(stack) && insert(m.getItemHandler(), stack);
	}

	/** Whether the melter at {@code melter} still has something melting in it. */
	public static boolean melterBusy(Level level, BlockPos melter) {
		return level.getBlockEntity(melter) instanceof MelterBlockEntity m && busy(m.getItemHandler());
	}
}
