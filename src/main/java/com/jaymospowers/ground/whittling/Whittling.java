package com.jaymospowers.ground.whittling;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.ground.FirstTools;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Whittling (Andy, captive escapes, 2026-12-03): "whittle a stick with a rock or flint in the off hand for 2 shoddy picks",
 * on "a knapping-style screen, with a JEI recipe". It replaces the stick-and-rock crafting recipe for Kingdoms' crude
 * lockpick: the stick is used up, the stone kept.
 * <p>
 * A stick in the main hand and a loose rock ({@link FirstTools#rock}) or flint in the off hand, use (at the air, or at a
 * block that has nothing else to do with a stick): a 3x3 grid of the stick's wood opens. Shave cells off one at a time;
 * when what is left is the pick's shape ({@link #SHAPE}), two crude lockpicks show in the output, and taking them uses up
 * one stick. Shaving the whole stick away wastes it. The rock or flint stays in the off hand the whole time; if it leaves,
 * the screen closes.
 * <p>
 * The crude lockpick is Kingdoms' item, found by name: without Kingdoms the gesture does nothing.
 */
public final class Whittling {
	/** The grid is this many cells a side. */
	public static final int SIDE = 3;
	public static final int CELLS = SIDE * SIDE;
	/** All the wood still on. */
	public static final int FULL = (1 << CELLS) - 1;
	/** What is left of the stick for a pick: a shaft with a hooked tip (rows top to bottom; {@code #} kept). */
	public static final String SHAPE = ".##" + ".#." + ".#.";
	/** Crude lockpicks one stick whittles into. */
	public static final int PICKS = 2;
	/** How the stick's wood is drawn (ARGB). */
	public static final int WOOD = 0xFFA8834F;
	private static final Identifier CRUDE_LOCKPICK = Identifier.fromNamespaceAndPath("jaymoskingdoms", "crude_lockpick");

	public static MenuType<WhittlingMenu> MENU;
	private static final Identifier GESTURE = JaymosPowers.id("whittling");

	private Whittling() {
	}

	public static void init() {
		MENU = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("whittling"), new MenuType<>(WhittlingMenu::new, FeatureFlags.VANILLA_SET));
		UseItemCallback.EVENT.addPhaseOrdering(GESTURE, Event.DEFAULT_PHASE);
		UseItemCallback.EVENT.register(GESTURE, (player, level, hand) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !ready(player) || pick() == null) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				open(server);
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** A stick in the main hand and something to cut it with in the off hand. */
	public static boolean ready(Player player) {
		return player.getMainHandItem().is(Items.STICK) && carver(player.getOffhandItem());
	}

	/** What whittles a stick: a loose rock or flint. */
	public static boolean carver(ItemStack stack) {
		return stack.is(Items.FLINT) || FirstTools.rock(stack);
	}

	/** The crude lockpick, or null without Kingdoms. */
	public static @Nullable Item pick() {
		return BuiltInRegistries.ITEM.getOptional(CRUDE_LOCKPICK).orElse(null);
	}

	/** What the shape gives: two crude lockpicks (empty without Kingdoms). */
	public static ItemStack result() {
		Item pick = pick();
		return pick == null ? ItemStack.EMPTY : new ItemStack(pick, PICKS);
	}

	public static int mask() {
		int mask = 0;
		for (int i = 0; i < CELLS; i++) {
			if (SHAPE.charAt(i) == '#') {
				mask |= 1 << i;
			}
		}
		return mask;
	}

	/** Opens the grid, handing the held sticks to it (they come back when it closes). */
	public static void open(ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		ItemStack moved = held.copy();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		if (player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new WhittlingMenu(id, inventory, moved),
			Component.translatable("gui.jaymospowers.whittling"))).isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, moved);
		}
	}
}
