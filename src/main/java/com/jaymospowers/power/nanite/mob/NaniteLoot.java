package com.jaymospowers.power.nanite.mob;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.EmptyLootItem;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.providers.number.ints.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.UniformGenerator;

/**
 * Nanite things in the world's chests: a little in mineshafts, dungeons and strongholds, more in nether fortresses and
 * bastions, the best in ancient cities and end cities. One extra draw (two in the best places), often nothing, so the
 * world isn't overrun, but anyone who explores finds some.
 */
public final class NaniteLoot {
	private NaniteLoot() {
	}

	private static final Map<ResourceKey<LootTable>, Supplier<LootPool.Builder>> POOLS = new HashMap<>();

	static {
		final Supplier<LootPool.Builder> common = () -> pool(1, 1)
			.add(item(NanoItems.SEED_NANITES, 5, 1, 4))
			.add(item(Gadgets.NANITEBALL, 3, 2, 4))
			.add(item(Gadgets.NANITE_ARROW, 3, 2, 6))
			.add(EmptyLootItem.emptyItem().setWeight(22));
		POOLS.put(BuiltInLootTables.ABANDONED_MINESHAFT, common);
		POOLS.put(BuiltInLootTables.SIMPLE_DUNGEON, common);
		POOLS.put(BuiltInLootTables.STRONGHOLD_CORRIDOR, () -> pool(1, 1)
			.add(item(NanoItems.SEED_NANITES, 4, 2, 6))
			.add(item(Gadgets.NANITE_ARROW, 3, 4, 8))
			.add(item(Gadgets.TRACKER_ARROW, 2, 2, 6))
			.add(EmptyLootItem.emptyItem().setWeight(16)));
		POOLS.put(BuiltInLootTables.STRONGHOLD_CROSSING, () -> pool(1, 1)
			.add(item(NanoItems.SEED_NANITES, 4, 2, 6))
			.add(item(Gadgets.NANITEBALL, 3, 2, 6))
			.add(EmptyLootItem.emptyItem().setWeight(14)));
		POOLS.put(BuiltInLootTables.STRONGHOLD_LIBRARY, () -> pool(1, 1)
			.add(item(NanoItems.MEDICAL_NANITES, 2, 1, 2))
			.add(item(Gadgets.RECALL_TONIC, 1, 1, 1))
			.add(EmptyLootItem.emptyItem().setWeight(9)));
		POOLS.put(BuiltInLootTables.NETHER_BRIDGE, () -> pool(1, 1)
			.add(item(NanoItems.SEED_NANITES, 5, 2, 6))
			.add(item(Gadgets.NANITEBALL, 4, 2, 6))
			.add(item(Gadgets.NANITE_ARROW, 3, 4, 8))
			.add(item(NanoItems.NANITE_FOAM, 3, 1, 3))
			.add(EmptyLootItem.emptyItem().setWeight(20)));
		final Supplier<LootPool.Builder> bastion = () -> pool(1, 1)
			.add(item(NanoItems.SEED_NANITES, 6, 2, 6))
			.add(item(Gadgets.NANITEBALL, 4, 2, 6))
			.add(item(Gadgets.NANITE_ARROW, 4, 4, 8))
			.add(EmptyLootItem.emptyItem().setWeight(18));
		POOLS.put(BuiltInLootTables.BASTION_OTHER, bastion);
		POOLS.put(BuiltInLootTables.BASTION_BRIDGE, bastion);
		POOLS.put(BuiltInLootTables.BASTION_HOGLIN_STABLE, bastion);
		POOLS.put(BuiltInLootTables.BASTION_TREASURE, () -> pool(1, 2)
			.add(item(NanoItems.NANITES, 2, 1, 1))
			.add(item(NanoItems.MEDICAL_NANITES, 2, 1, 2))
			.add(item(NanoItems.SEED_NANITES, 6, 4, 10))
			.add(item(Gadgets.NANITEBALL, 4, 4, 8))
			.add(item(Gadgets.NANITE_ARROW, 4, 4, 8))
			.add(EmptyLootItem.emptyItem().setWeight(6)));
		POOLS.put(BuiltInLootTables.ANCIENT_CITY, () -> pool(1, 1)
			.add(item(NanoItems.NANITES, 2, 1, 1))
			.add(item(NanoItems.MENDING_NANITES, 3, 1, 1))
			.add(item(NanoItems.MEDICAL_NANITES, 3, 1, 2))
			.add(item(Gadgets.RECALL_TONIC, 2, 1, 2))
			.add(item(NanoItems.SEED_NANITES, 6, 4, 12))
			.add(item(Gadgets.NANITEBALL, 4, 4, 8))
			.add(item(Gadgets.NANITE_ARROW, 4, 4, 12))
			.add(item(Gadgets.NANITE_DIGGER, 1, 1, 1))
			.add(EmptyLootItem.emptyItem().setWeight(14)));
		POOLS.put(BuiltInLootTables.ANCIENT_CITY_ICE_BOX, () -> pool(1, 1)
			.add(item(NanoItems.SEED_NANITES, 3, 2, 6))
			.add(EmptyLootItem.emptyItem().setWeight(9)));
		POOLS.put(BuiltInLootTables.END_CITY_TREASURE, () -> pool(1, 2)
			.add(item(NanoItems.NANITES, 3, 1, 1))
			.add(item(Gadgets.RECALL_VIAL_AND_HUB, 1, 1, 1))
			.add(item(NanoItems.MENDING_NANITES, 3, 1, 1))
			.add(item(NanoItems.MEDICAL_NANITES, 2, 1, 2))
			.add(item(Gadgets.TRACKER_DART, 3, 2, 4))
			.add(item(NanoItems.SEED_NANITES, 5, 4, 10))
			.add(EmptyLootItem.emptyItem().setWeight(10)));
		POOLS.put(BuiltInLootTables.TRIAL_CHAMBERS_REWARD_COMMON, () -> pool(1, 1)
			.add(item(Gadgets.NANITEBALL, 3, 2, 4))
			.add(item(Gadgets.NANITE_ARROW, 3, 4, 8))
			.add(EmptyLootItem.emptyItem().setWeight(18)));
	}

	private static Holder<ContextIntProvider> exactly(final int count) {
		return Holder.direct(new ConstantValue(count));
	}

	private static Holder<ContextIntProvider> between(final int min, final int max) {
		return min == max ? exactly(min) : Holder.direct(new UniformGenerator(exactly(min), exactly(max)));
	}

	private static LootPool.Builder pool(final int min, final int max) {
		return LootPool.lootPool().setRolls(between(min, max));
	}

	private static LootItem.Builder<?> item(final ItemLike item, final int weight, final int min, final int max) {
		final LootItem.Builder<?> entry = LootItem.lootTableItem(item).setWeight(weight);
		if (max > 1) {
			entry.apply(SetItemCountFunction.setCount(between(min, max)));
		}
		return entry;
	}

	public static void init() {
		LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
			final Supplier<LootPool.Builder> pool = POOLS.get(key);
			if (pool != null && source.isBuiltin()) {
				builder.withPool(pool.get());
			}
		});
	}

	/** The chests that get nanite things (tests). */
	public static java.util.Set<ResourceKey<LootTable>> tables() {
		return POOLS.keySet();
	}
}
