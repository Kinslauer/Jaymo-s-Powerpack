package com.jaymoskitchen.pw.fishing;

import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * One maggot item (Andy, 2026-11-29: "theres two different maggot items ... unify the maggot item"). Alex's Mobs has its own
 * maggot (its flies drop it, a few of its animals give it as a reward, its elephant traders carry it); in this pack it is
 * our {@link Tackle#MAGGOTS} instead. Its loot comes out as ours ({@link LootTableEvents#MODIFY_DROPS}); any of its maggots
 * that still turn up (dropped on the ground, or in a player's pockets from a chest or an old world) are swapped for ours, the
 * same count. Our maggots stand in for its own where Alex's Mobs wants them: in its insect food tag
 * ({@code data/alexsmobs/tags/item/insect_items.json}) and its mosquito larva recipe ({@code data/alexsmobs/recipe}).
 * Without Alex's Mobs, nothing here does anything.
 */
public final class OneMaggot {
	/** Alex's Mobs' maggot. */
	static final Identifier THEIRS = Identifier.fromNamespaceAndPath("alexsmobs", "maggot");
	/** How often (ticks) a player's pockets are looked through. */
	static final int EVERY = 40;

	private static @Nullable Item theirs;
	private static boolean looked;

	private OneMaggot() {
	}

	static void init() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			Item item = theirs();
			if (item != null) {
				swap(drops, item);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Item item = theirs();
			if (item != null && entity instanceof ItemEntity dropped && dropped.getItem().is(item)) {
				dropped.setItem(ours(dropped.getItem()));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(OneMaggot::tick);
	}

	/** Alex's Mobs' maggot, looked up once (null without Alex's Mobs). */
	private static @Nullable Item theirs() {
		if (!looked) {
			looked = true;
			theirs = BuiltInRegistries.ITEM.getOptional(THEIRS).orElse(null);
		}
		return theirs;
	}

	private static ItemStack ours(ItemStack stack) {
		return new ItemStack(Tackle.MAGGOTS, stack.getCount());
	}

	private static void swap(List<ItemStack> stacks, Item item) {
		for (int i = 0; i < stacks.size(); i++) {
			if (stacks.get(i).is(item)) {
				stacks.set(i, ours(stacks.get(i)));
			}
		}
	}

	private static void tick(MinecraftServer server) {
		Item item = theirs();
		if (item == null || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Inventory pockets = player.getInventory();
			for (int slot = 0; slot < pockets.getContainerSize(); slot++) {
				ItemStack stack = pockets.getItem(slot);
				if (stack.is(item)) {
					pockets.setItem(slot, ours(stack));
				}
			}
		}
	}
}
