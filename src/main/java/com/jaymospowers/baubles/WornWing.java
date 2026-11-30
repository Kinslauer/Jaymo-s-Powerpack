package com.jaymospowers.baubles;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The worn panel's second tab ({@link BaublesMenu}), handed over by another mod: Jaymo's Kingdoms sets these to its
 * harness at start-up on both sides ({@code PowersCompat.shareHarnessWing}, by reflection). Nothing set: baubles only.
 * A place is its index in the list {@link #slots} gives.
 */
public final class WornWing {
	/** The slots for a menu of this player's (where they sit doesn't matter: the panel lays them out). */
	public static @Nullable Function<Player, List<Slot>> slots;
	/** A place's name. */
	public static IntFunction<Component> name = i -> Component.empty();
	/** Whether a player hides a place's look, and flips that. */
	public static BiPredicate<Player, Integer> hidden = (player, i) -> false;
	public static BiConsumer<ServerPlayer, Integer> toggle = (player, i) -> { };
	/** The tab's name and picture. */
	public static Supplier<Component> title = Component::empty;
	public static Supplier<ItemStack> icon = () -> ItemStack.EMPTY;

	private WornWing() {
	}

	/** Opens the panel on this tab. */
	public static void open(ServerPlayer player) {
		Baubles.open(player, title.get());
	}
}
