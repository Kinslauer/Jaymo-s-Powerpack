package com.jaymoskitchen.tanning;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.butchery.Butchery;
import com.mojang.serialization.MapCodec;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.Level;

/**
 * Andy's leather picks: a work blade ({@link Hides#WORK_BLADES}) cuts any leather thing back into leather scraps, one
 * scrap for each leather its recipe took (worn-out armour, old boots, a saddle, gear off the dead), and 4 scraps and
 * resin still make a leather. What each thing gives is read from the server's own recipes whenever they load
 * ({@link #rebuild}): a recipe making several at once gives each its share, rounded down. Leather itself has its own
 * recipe (4 scraps), and nothing in the tanning chain is cut back. The blade comes back a little blunter. Type
 * {@code jaymoskitchen:leather_salvage}.
 */
public class LeatherSalvage extends CustomRecipe {
	static final LeatherSalvage INSTANCE = new LeatherSalvage();
	public static final RecipeSerializer<LeatherSalvage> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

	/** Scraps each leather thing cuts into, by item, from the last recipe load. Server only. */
	private static volatile Map<Item, Integer> scraps = Map.of();

	static void register() {
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, JaymosKitchen.id("leather_salvage"), SERIALIZER);
		ServerLifecycleEvents.SERVER_STARTED.register(LeatherSalvage::rebuild);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, ok) -> rebuild(server));
	}

	/** How many scraps this cuts into (0: it doesn't). */
	public static int scrapsFrom(ItemStack stack) {
		return stack.isEmpty() ? 0 : scraps.getOrDefault(stack.getItem(), 0);
	}

	/** Reads every recipe: what takes leather, and how much for one of what it makes. */
	static void rebuild(MinecraftServer server) {
		ContextMap context = SlotDisplayContext.fromLevel(server.overworld());
		Map<Item, Integer> found = new IdentityHashMap<>();
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			try {
				Recipe<?> recipe = holder.value();
				var placement = recipe.placementInfo();
				if (placement.isImpossibleToPlace()) {
					continue;
				}
				int leather = 0;
				for (Ingredient ingredient : placement.ingredients()) {
					if (ingredient.items().map(Holder::value).anyMatch(item -> item == Items.LEATHER)) {
						leather++;
					}
				}
				if (leather == 0) {
					continue;
				}
				for (RecipeDisplay display : recipe.display()) {
					for (ItemStack made : display.result().resolveForStacks(context)) {
						int each = leather / Math.max(1, made.getCount());
						if (each > 0 && !kept(made.getItem())) {
							// the cheapest way to make it is what it gives back
							found.merge(made.getItem(), each, Math::min);
						}
					}
				}
			} catch (RuntimeException e) {
				JaymosKitchen.LOGGER.debug("Leather salvage skipped recipe {}: {}", holder.id(), e.toString());
			}
		}
		scraps = Map.copyOf(found);
	}

	/** Leather, scraps and the tanning chain: never cut back here. */
	private static boolean kept(Item item) {
		ItemStack stack = new ItemStack(item);
		return item == Items.LEATHER || item == Butchery.LEATHER_SCRAPS || Hides.isSkin(stack) || stack.is(Tanning.STRAPS);
	}

	@Override
	public boolean matches(CraftingInput input, Level level) {
		boolean blade = false;
		boolean thing = false;
		for (int slot = 0; slot < input.size(); slot++) {
			ItemStack stack = input.getItem(slot);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.is(Hides.WORK_BLADES) && !blade) {
				blade = true;
			} else if (!thing && scrapsFrom(stack) > 0) {
				thing = true;
			} else {
				return false;
			}
		}
		return blade && thing;
	}

	@Override
	public ItemStack assemble(CraftingInput input) {
		for (int slot = 0; slot < input.size(); slot++) {
			ItemStack stack = input.getItem(slot);
			if (!stack.is(Hides.WORK_BLADES) && scrapsFrom(stack) > 0) {
				return new ItemStack(Butchery.LEATHER_SCRAPS, scrapsFrom(stack));
			}
		}
		return ItemStack.EMPTY;
	}

	@Override
	public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
		NonNullList<ItemStack> left = NonNullList.withSize(input.size(), ItemStack.EMPTY);
		for (int slot = 0; slot < input.size(); slot++) {
			ItemStack stack = input.getItem(slot);
			if (stack.is(Hides.WORK_BLADES)) {
				// the blade comes back a little blunter
				ItemStack blade = stack.copyWithCount(1);
				if (blade.isDamageableItem()) {
					blade.setDamageValue(blade.getDamageValue() + 1);
					if (blade.getDamageValue() >= blade.getMaxDamage()) {
						blade = ItemStack.EMPTY;
					}
				}
				left.set(slot, blade);
			}
		}
		return left;
	}

	@Override
	public RecipeSerializer<LeatherSalvage> getSerializer() {
		return SERIALIZER;
	}
}
