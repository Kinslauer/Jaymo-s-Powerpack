package com.jaymoskitchen.pw.fishing;

import com.jaymoskitchen.pw.JaymosPowers;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The tackle box (Andy's fishing picks, 2026-12-26: "one box holds hooks, baits, lures; change what's on the rod from inside
 * it"). Two trays of baits, lures, hooks, lines and float dyes in one place in the pack. Opened from the hand it also shows
 * the rod you fish with (the one in your other hand, else the first you carry) with what's on it: put another bait, hook,
 * line or float there and the old one comes off into your hand, nothing spent. A bare hook is baited from the box too when
 * there's no bait loose in the pack ({@link HookBait}).
 */
public final class TackleBox extends Item {
	/** Its trays: two rows of nine. */
	public static final int HOLDS = 18;
	public static TackleBox ITEM;

	private TackleBox(Properties properties) {
		super(properties);
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("tackle_box"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new TackleBox(new Item.Properties().stacksTo(1)
			.component(DataComponents.CONTAINER, ItemContainerContents.EMPTY).setId(key)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(new ItemStack(ITEM)));
		TackleBoxMenu.init();
	}

	/** What goes in a tackle box: bait and lures, hooks, lines, and dyes for floats. */
	static boolean fits(ItemStack stack) {
		return stack.is(HookBait.BAITS) || stack.is(FishTackle.BARBED_HOOK) || line(stack) != FishTackle.NO_LINE || stack.has(DataComponents.DYE);
	}

	/** Which line {@code stack} is ({@link FishTackle#BRAIDED}, {@link FishTackle#WEIGHTED}), or {@link FishTackle#NO_LINE}. */
	static int line(ItemStack stack) {
		return stack.is(FishTackle.BRAIDED_LINE) ? FishTackle.BRAIDED : stack.is(FishTackle.WEIGHTED_LINE) ? FishTackle.WEIGHTED : FishTackle.NO_LINE;
	}

	/** The rod a box works on: the one in {@code player}'s hands, else the first in the pack (hotbar first), or empty. */
	public static ItemStack rod(Player player) {
		ItemStack held = HookBait.rod(player);
		if (!held.isEmpty()) {
			return held;
		}
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (HookBait.isRod(inventory.getItem(i))) {
				return inventory.getItem(i);
			}
		}
		return ItemStack.EMPTY;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack box = player.getItemInHand(hand);
		if (!level.isClientSide()) {
			player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new TackleBoxMenu(id, inventory, new TackleBoxMenu.Trays(box, hand)), box.getHoverName()));
			player.awardStat(Stats.ITEM_USED.get(this));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.PLAYERS, 0.4F, 1.7F);
		}
		return InteractionResult.SUCCESS;
	}

	private static NonNullList<ItemStack> trays(ItemStack box) {
		NonNullList<ItemStack> items = NonNullList.withSize(HOLDS, ItemStack.EMPTY);
		box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(items);
		return items;
	}

	/** One of the first bait in a box {@code player} carries that goes on {@code rod}'s hook, or empty; {@code take}: it's taken out. */
	static ItemStack bait(Player player, ItemStack rod, boolean take) {
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack box = inventory.getItem(i);
			if (!box.is(ITEM)) {
				continue;
			}
			NonNullList<ItemStack> items = trays(box);
			for (ItemStack stack : items) {
				if (HookBait.fits(rod, stack)) {
					ItemStack one = stack.split(1);
					if (take) {
						box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
					}
					return one;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	/** The item of the line fitted to a rod, or null. */
	static @Nullable Item lineItem(int line) {
		return line == FishTackle.BRAIDED ? FishTackle.BRAIDED_LINE : line == FishTackle.WEIGHTED ? FishTackle.WEIGHTED_LINE : null;
	}
}
