package com.jaymospowers.tinkering.smeltery;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.wind.SorasLineage;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.WeaponPartItem;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import java.io.Reader;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WeatheringCopperCollection;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;
import slimeknights.mantle.recipe.helper.RecipeLookup;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialCastingLookup;
import slimeknights.tconstruct.library.recipe.melting.IMeltingRecipe;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeInput;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeInput.OreRateType;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.library.tools.part.IToolPart;
import slimeknights.tconstruct.tools.TinkerTools;

/**
 * (Andy) Every metal item in the pack melts back into the metals it was made of. Tinkers' own recipes melt what they list;
 * {@link PackMelting} melts the rest, by what is worked out here on server start and after every data pack reload:
 * <ul>
 * <li>our own forms our code lists ({@link #forms}, {@link #ores}, {@link #dusts});</li>
 * <li>data files {@code data/<namespace>/tinkering_melting/*.json}, for uncraftable metal (no code dependency):
 * {@code {"items": {"mod:item": {"iron": 360, "gold": 90}}}} in mB (an ingot is 90);</li>
 * <li>forged weapons (Armory's, Balkon's): the metal of the head they're put together from, and the heads themselves;</li>
 * <li>tinkers' tools: each metal part's worth;</li>
 * <li>anything crafted, smithed or stonecut from metal: the metal of its ingredients over the count it makes, worked
 * through chains (iron, then minecart, then hopper minecart) until nothing changes.</li>
 * </ul>
 * Against dupes: an item made several ways melts by the cheapest; amounts round down; ingots, nuggets, blocks, raw
 * metal and ores never derive; an ingredient counts only if everything it accepts melts (else the cheapest it accepts is
 * nothing), and never if it's handed back (a frying pan). Worn gear melts into what's left of it. The result goes to
 * every player, so JEI agrees with the server.
 */
public final class Melting {
	/** Log each metal-sounding item that still doesn't melt when a server starts (a dev aid for Andy). */
	static final boolean LOG_GAPS = true;
	/** Words in an item's id that make it sound metal, for the gap log (coins are left out by {@code KingdomsMoney.isMoney}). */
	static final List<String> METAL_WORDS = List.of("iron", "gold", "golden", "copper", "silver", "steel", "chain",
		"chainmail", "netherite", "bronze");
	/** Passes at most through the recipes (chains are rarely more than five deep). */
	static final int MAX_PASSES = 32;
	/** Where data files live, under data/<namespace>/. */
	static final String DATA_FOLDER = "tinkering_melting";
	/** Molten glass in a block of glass, as Tinkers' has it. */
	public static final int GLASS_BLOCK_MB = 1000;
	/** (GTNH picks) Dust from the mortar ({@code ground/StoneAge}) melts this many times as fast as the same metal whole. */
	static final int DUST_SPEEDUP = 2;

	/** Arrows and shuriken, and daggers, come this many at a time from one set of parts (Tinkers' tool building recipes). */
	private static final int AMMO_YIELD = 4, DAGGER_YIELD = 2;

	/** Item tags of the base metal forms, which never derive. */
	private static final List<TagKey<Item>> BASE_FORMS = List.of(tag("ingots"), tag("nuggets"), tag("storage_blocks"),
		tag("raw_materials"), tag("raw_blocks"), tag("ores"));
	/** Vanilla copper sets whose aged and waxed kinds melt like the fresh one. */
	private static final List<WeatheringCopperCollection<Item>> COPPER_SETS = List.of(Items.CHISELED_COPPER,
		Items.CUT_COPPER, Items.CUT_COPPER_STAIRS, Items.CUT_COPPER_SLAB, Items.COPPER_BARS, Items.COPPER_CHAIN,
		Items.LIGHTNING_ROD, Items.COPPER_DOOR, Items.COPPER_TRAPDOOR, Items.COPPER_LANTERN, Items.COPPER_GRATE,
		Items.COPPER_BULB, Items.COPPER_CHEST);
	private static final Map<Fluid, Integer> NONE = Map.of();
	/** Rare blades raised from an iron sword: they aren't iron any more, so they don't melt back into it (nor does anything of netherite). */
	private static final java.util.Set<String> RAISED = java.util.Set.of("jaymospowers:sealing_sword", "jaymoskingdoms:bloomreaver");

	/** What our code lists: the liquid and how much. */
	private static final Map<Item, Form> LISTED = new IdentityHashMap<>();

	/** One listed item: {@code ore} forms give more in a smeltery (its ore rate), dust melts faster. */
	private record Form(Molten molten, int amount, boolean ore, boolean dust) {
	}

	/** One way of making an item: what it makes, how many, and what each ingredient slot accepts. */
	private record Made(Item result, int count, List<List<Item>> ingredients) {
	}

	/** What melts that no recipe of Tinkers' does: item to liquids (worked out on the server, or received from it). */
	private static volatile Map<Item, Map<Fluid, Integer>> known = Map.of();

	/** Tinkers' own melting recipes on the running server, for {@link #all}; null when none runs. */
	private static volatile @Nullable Tinkers asked;

	private Melting() {
	}

	// --- what our code lists ---

	/** {@code items} melt into {@code amount} of {@code molten} each. */
	public static void forms(Molten molten, int amount, Item... items) {
		for (Item item : items) {
			LISTED.put(item, new Form(molten, amount, false, false));
		}
	}

	/** Ore and washed ore ({@code tinkering/ore/OreWashing}): an ingot's worth each, times the smeltery's ore rate as raw ore is. */
	public static void ores(Molten molten, Item... ores) {
		for (Item item : ores) {
			LISTED.put(item, new Form(molten, Molten.INGOT, true, false));
		}
	}

	/** (GTNH picks) A dust ground in the mortar ({@code ground/StoneAge}): {@code amount} of the liquid, melting fast. */
	public static void dusts(Molten molten, int amount, Item... dusts) {
		for (Item item : dusts) {
			LISTED.put(item, new Form(molten, amount, false, true));
		}
	}

	static boolean ore(ItemStack stack) {
		Form form = LISTED.get(stack.getItem());
		return form != null && form.ore();
	}

	static boolean dust(ItemStack stack) {
		Form form = LISTED.get(stack.getItem());
		return form != null && form.dust();
	}

	// --- asking ---

	/**
	 * What one of {@code stack} melts into by {@link PackMelting} (largest first), or nothing: it doesn't melt, or a recipe of
	 * Tinkers' has it. Worn gear gives what's left of it.
	 */
	public static List<FluidStack> of(ItemStack stack) {
		// (0.17.110) the one Sora's Dagger line (found blade, its cast, the dagger) never melts
		if (stack.isEmpty() || SorasLineage.marked(stack)) {
			return List.of();
		}
		Map<Fluid, Integer> liquids;
		if (stack.getItem() instanceof WeaponPartItem part) {
			Molten molten = WeaponPartItem.metal(stack).molten;
			liquids = molten == null ? NONE : Map.of(molten.fluid(), part.kind.mb());
		} else if (stack.getItem() instanceof IModifiable tool) {
			liquids = tool(stack, tool);
		} else {
			liquids = known.getOrDefault(stack.getItem(), NONE);
		}
		if (liquids.isEmpty()) {
			return List.of();
		}
		boolean worn = stack.isDamageableItem() && stack.isDamaged();
		int max = Math.max(1, stack.getMaxDamage()), left = Math.max(0, max - stack.getDamageValue());
		List<FluidStack> out = new ArrayList<>();
		liquids.forEach((fluid, amount) -> {
			int share = worn ? (int) ((long) amount * left / max) : amount;
			if (share > 0) {
				out.add(new FluidStack(fluid, share));
			}
		});
		if (out.isEmpty()) {
			// all but gone: a drop of its main liquid
			out.add(new FluidStack(liquids.keySet().iterator().next(), 1));
		}
		out.sort(java.util.Comparator.comparingInt(FluidStack::getAmount).reversed());
		return out;
	}

	/**
	 * What one of {@code stack} gives in a smeltery, by whichever recipe takes it, Tinkers' or ours (largest first, ore at
	 * the smeltery's rate); nothing if it doesn't melt. Server only.
	 */
	public static List<FluidStack> all(ItemStack stack) {
		Tinkers tinkers = asked;
		if (stack.isEmpty() || tinkers == null || SorasLineage.marked(stack)) {
			return List.of();
		}
		List<FluidStack> theirs = tinkers.melt(stack);
		if (!theirs.isEmpty()) {
			return theirs;
		}
		List<FluidStack> ours = of(stack);
		return ore(stack) ? ours.stream().map(f -> Config.COMMON.smelteryOreRate.applyOreBoost(OreRateType.METAL, f, true)).toList() : ours;
	}

	/** Every item {@link PackMelting} melts that isn't a tool or weapon head, for JEI. */
	static Set<Item> items() {
		return known.keySet();
	}

	/** A tinkers' tool: each metal part's worth. */
	private static Map<Fluid, Integer> tool(ItemStack stack, IModifiable tool) {
		Map<Fluid, Integer> liquids = new LinkedHashMap<>();
		List<IToolPart> parts = slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook.parts(tool.getToolDefinition());
		List<TinkerMaterial> materials = ToolStats.materials(stack);
		for (int i = 0; i < parts.size() && i < materials.size(); i++) {
			Fluid fluid = fluid(materials.get(i));
			if (fluid != null) {
				liquids.merge(fluid, MaterialCastingLookup.getItemCost(parts.get(i).asItem()) * Molten.INGOT, Integer::sum);
			}
		}
		// one of a build of several (arrows, shuriken) holds only its share of the parts' metal
		int made = tool == TinkerTools.arrow.get() || tool == TinkerTools.shuriken.get() ? AMMO_YIELD : tool == TinkerTools.dagger.get() ? DAGGER_YIELD : 1;
		liquids.replaceAll((fluid, amount) -> amount / made);
		liquids.values().removeIf(amount -> amount <= 0);
		return liquids;
	}

	/** The metal parts of {@code material} are poured from, or null. */
	private static @Nullable Fluid fluid(TinkerMaterial material) {
		return MaterialCastingLookup.getCastingFluids(material.variant.material()).stream().flatMap(r -> r.getFluids().stream())
			.map(FluidStack::getFluid).filter(Melting::metal).findFirst().orElse(null);
	}

	/** Measured in ingots (not slime, honey, glass and the like). */
	static boolean metal(Fluid fluid) {
		return fluid.builtInRegistryHolder().is(TinkerTags.Fluids.METAL_TOOLTIPS);
	}

	// --- working it out ---

	public static void register() {
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, JaymosPowers.id("pack_melting"), RecipeLookup.synchronize(PackMelting.SERIALIZER));
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			rebuild(server, server.getResourceManager());
			if (LOG_GAPS) {
				logGaps(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> asked = null);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				rebuild(server, resources);
				for (ServerPlayer player : PlayerLookup.all(server)) {
					send(player);
				}
			}
		});
		ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
			if (joined) {
				send(player);
			}
		});
	}

	private static void send(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Sync.TYPE)) {
			ServerPlayNetworking.send(player, new Sync(known));
		}
	}

	/** Swaps in what the server worked out (client). */
	public static void received(Map<Item, Map<Fluid, Integer>> items) {
		known = Map.copyOf(items);
	}

	/** Works everything out again from our lists, the data files, the forged weapons and the recipes. */
	static void rebuild(MinecraftServer server, ResourceManager resources) {
		known = Map.of();
		Map<Item, Map<Fluid, Integer>> fixed = new IdentityHashMap<>();
		LISTED.forEach((item, form) -> fixed.put(item, Map.of(form.molten().fluid(), form.amount())));
		readFiles(resources, fixed);
		Tinkers tinkers = new Tinkers(server);
		asked = tinkers;
		// what Tinkers' melts itself is Tinkers' to say
		fixed.keySet().removeIf(item -> tinkers.melts(item) != null);
		forgedWeapons(fixed, tinkers);
		List<Made> made = new ArrayList<>();
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			try {
				Made one = made(holder.value());
				if (one != null && derivable(one.result(), fixed, tinkers)) {
					made.add(one);
				}
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.debug("Melting: skipped recipe {}", holder.id().identifier(), e);
			}
		}
		// aged copper (no recipe) melts like the fresh kind it aged from
		for (WeatheringCopperCollection<Item> set : COPPER_SETS) {
			Item fresh = set.weathering().unaffected();
			for (Item item : set.asList()) {
				if (item != fresh && derivable(item, fixed, tinkers)) {
					made.add(new Made(item, 1, List.of(List.of(fresh))));
				}
			}
		}
		Map<Item, Map<Fluid, Integer>> derived = derive(made, fixed, tinkers);
		Map<Item, Map<Fluid, Integer>> all = new IdentityHashMap<>(derived);
		all.putAll(fixed);
		all.values().removeIf(Map::isEmpty);
		known = Map.copyOf(all);
		JaymosPowers.LOGGER.info("Melting: {} items from our lists, data files and forged weapons, {} from recipes", fixed.size(), derived.size());
	}

	/** What Tinkers' own melting recipes say of an item (each asked once). */
	private static final class Tinkers implements MeltingRecipeInput {
		private final Level level;
		private final List<IMeltingRecipe> recipes = new ArrayList<>();
		private final Map<Item, Map<Fluid, Integer>> known = new IdentityHashMap<>();
		private static final OreRate PLAIN = (rate, amount) -> amount;
		private ItemStack stack = ItemStack.EMPTY;
		private OreRate rate = PLAIN;

		Tinkers(MinecraftServer server) {
			level = server.overworld();
			for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
				if (holder.value() instanceof IMeltingRecipe recipe && !(recipe instanceof PackMelting)) {
					recipes.add(recipe);
				}
			}
		}

		/** The metal it gives (nothing if what it gives isn't metal), or null if no recipe takes it. */
		@Nullable Map<Fluid, Integer> melts(Item item) {
			Map<Fluid, Integer> found = known.computeIfAbsent(item, i -> {
				stack = new ItemStack(i);
				for (IMeltingRecipe recipe : recipes) {
					if (recipe.matches(this, level)) {
						FluidStack out = recipe.getOutput(this);
						return metal(out.getFluid()) ? Map.of(out.getFluid(), out.getAmount()) : NONE;
					}
				}
				return UNMELTED;
			});
			return found == UNMELTED ? null : found;
		}

		/** All that one of {@code of} gives in a smeltery, as it is (worn, or made of parts): largest first, nothing if no recipe takes it. */
		synchronized List<FluidStack> melt(ItemStack of) {
			stack = of.copyWithCount(1);
			for (IMeltingRecipe recipe : recipes) {
				if (recipe.matches(this, level)) {
					Pool pool = new Pool();
					rate = Config.COMMON.smelteryOreRate;
					pool.fill(recipe.getOutput(this), IFluidHandler.FluidAction.EXECUTE);
					if (recipe.byproductsEverywhere()) {
						recipe.handleByproducts(this, pool);
					}
					rate = PLAIN;
					pool.held.sort(java.util.Comparator.comparingInt(FluidStack::getAmount).reversed());
					return pool.held;
				}
			}
			return List.of();
		}

		@Override
		public ItemStack getItem() {
			return stack;
		}

		@Override
		public OreRate getOreRate() {
			return rate;
		}
	}

	/** Takes whatever is poured in and keeps it all. */
	private static final class Pool implements IFluidHandler {
		private final List<FluidStack> held = new ArrayList<>();

		@Override
		public int getTanks() {
			return held.size();
		}

		@Override
		public FluidStack getFluidInTank(int tank) {
			return held.get(tank);
		}

		@Override
		public int getTankCapacity(int tank) {
			return Integer.MAX_VALUE;
		}

		@Override
		public boolean isFluidValid(int tank, FluidStack stack) {
			return true;
		}

		@Override
		public int fill(FluidStack resource, FluidAction action) {
			if (action.execute() && !resource.isEmpty()) {
				held.add(resource.copy());
			}
			return resource.getAmount();
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action) {
			return FluidStack.EMPTY;
		}

		@Override
		public FluidStack drain(int maxDrain, FluidAction action) {
			return FluidStack.EMPTY;
		}
	}

	private static final Map<Fluid, Integer> UNMELTED = new IdentityHashMap<>();

	// --- data files and weapons ---

	private static void readFiles(ResourceManager resources, Map<Item, Map<Fluid, Integer>> fixed) {
		Map<Identifier, Resource> files = resources.listResources(DATA_FOLDER, id -> id.getPath().endsWith(".json"));
		for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
			try (Reader reader = file.getValue().openAsReader()) {
				JsonObject items = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("items");
				for (Map.Entry<String, JsonElement> entry : items.entrySet()) {
					Identifier id = Identifier.tryParse(entry.getKey());
					Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
					if (item == null) {
						// its mod isn't loaded
						continue;
					}
					Map<Fluid, Integer> metals = new LinkedHashMap<>();
					for (Map.Entry<String, JsonElement> liquid : entry.getValue().getAsJsonObject().entrySet()) {
						Molten molten = Molten.byId(liquid.getKey());
						if (molten == null) {
							JaymosPowers.LOGGER.warn("Melting: unknown liquid '{}' for {} in {}", liquid.getKey(), id, file.getKey());
						} else {
							metals.put(molten.fluid(), liquid.getValue().getAsInt());
						}
					}
					fixed.put(item, metals);
				}
			} catch (Exception e) {
				JaymosPowers.LOGGER.warn("Melting: couldn't read {}", file.getKey(), e);
			}
		}
	}

	/** Armory's and Balkon's weapons are forged from a head (their recipes are off), so they melt into its metal. */
	private static void forgedWeapons(Map<Item, Map<Fluid, Integer>> fixed, Tinkers tinkers) {
		for (WeaponParts.Kind kind : WeaponParts.KINDS.values()) {
			for (WeaponParts.Metal metal : WeaponParts.Metal.values()) {
				Item weapon = metal.molten == null ? null : kind.in(metal);
				if (weapon != null && !fixed.containsKey(weapon) && tinkers.melts(weapon) == null) {
					fixed.put(weapon, Map.of(metal.molten.fluid(), kind.mb() / kind.count()));
				}
			}
		}
	}

	// --- recipes ---

	/** A crafting, smithing or stonecutting recipe as ingredients and a result, or null if it isn't one we read. */
	private static @Nullable Made made(Recipe<?> recipe) {
		Object type = recipe.getType();
		if (type != RecipeType.CRAFTING && type != RecipeType.SMITHING && type != RecipeType.STONECUTTING || recipe.isSpecial()) {
			return null;
		}
		PlacementInfo placement = recipe.placementInfo();
		if (placement.isImpossibleToPlace()) {
			return null;
		}
		Item result = null;
		int count = 0;
		for (RecipeDisplay display : recipe.display()) {
			SlotDisplay shown = display.result();
			if (shown instanceof SlotDisplay.ItemStackSlotDisplay stack) {
				result = stack.stack().item().value();
				count = stack.stack().count();
			} else if (shown instanceof SlotDisplay.ItemSlotDisplay item) {
				result = item.item().value();
				count = 1;
			}
			if (result != null) {
				break;
			}
		}
		if (result == null || result == Items.AIR || count <= 0) {
			return null;
		}
		List<List<Item>> ingredients = new ArrayList<>();
		for (Ingredient ingredient : placement.ingredients()) {
			List<Item> accepts = ingredient.items().map(Holder::value).toList();
			if (accepts.contains(result)) {
				// dyeing or re-making the same item: it doesn't say what the item is made of
				return null;
			}
			ingredients.add(accepts);
		}
		return new Made(result, count, ingredients);
	}

	/** Whether this item may get its melting from recipes (it doesn't already melt, and isn't a base metal form). */
	private static boolean derivable(Item item, Map<Item, Map<Fluid, Integer>> fixed, Tinkers tinkers) {
		if (fixed.containsKey(item) || item instanceof IMaterialItem || item instanceof WeaponPartItem || item instanceof IModifiable
			|| tinkers.melts(item) != null) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(item).getPath();
		if (path.startsWith("netherite_") || path.endsWith(".netherite") || RAISED.contains(BuiltInRegistries.ITEM.getKey(item).toString())) {
			return false;
		}
		if (path.endsWith("_ingot") || path.endsWith("_nugget") || path.startsWith("raw_")) {
			return false;
		}
		for (TagKey<Item> tag : BASE_FORMS) {
			if (item.builtInRegistryHolder().is(tag)) {
				return false;
			}
		}
		return true;
	}

	/** Goes through the recipes until nothing changes; each item takes its cheapest recipe. */
	private static Map<Item, Map<Fluid, Integer>> derive(List<Made> made, Map<Item, Map<Fluid, Integer>> fixed, Tinkers tinkers) {
		Map<Item, Map<Fluid, Integer>> derived = new IdentityHashMap<>();
		for (int pass = 0; pass < MAX_PASSES; pass++) {
			Map<Item, Map<Fluid, Integer>> next = new IdentityHashMap<>();
			Map<Item, Integer> totals = new IdentityHashMap<>();
			for (Made one : made) {
				Map<Fluid, Integer> sum = new LinkedHashMap<>();
				for (List<Item> accepts : one.ingredients()) {
					cheapest(accepts, fixed, tinkers, derived).forEach((fluid, amount) -> sum.merge(fluid, amount, Integer::sum));
				}
				Map<Fluid, Integer> each = new LinkedHashMap<>();
				int total = 0;
				for (Map.Entry<Fluid, Integer> entry : sum.entrySet()) {
					int amount = entry.getValue() / one.count();
					if (amount > 0) {
						each.put(entry.getKey(), amount);
						total += amount;
					}
				}
				Integer best = totals.get(one.result());
				if (best == null || total < best) {
					totals.put(one.result(), total);
					next.put(one.result(), each);
				}
			}
			next.values().removeIf(Map::isEmpty);
			if (next.equals(derived)) {
				break;
			}
			derived = next;
		}
		return derived;
	}

	/** The least metal one ingredient slot can be filled with (nothing if it accepts anything that doesn't melt). */
	private static Map<Fluid, Integer> cheapest(List<Item> accepts, Map<Item, Map<Fluid, Integer>> fixed, Tinkers tinkers,
		Map<Item, Map<Fluid, Integer>> derived) {
		Map<Fluid, Integer> best = null;
		int bestTotal = Integer.MAX_VALUE;
		for (Item item : accepts) {
			if (item.getCraftingRemainder(new ItemStack(item)) != null) {
				// handed back after crafting (a bucket, a frying pan): its metal isn't in the result
				return NONE;
			}
			Map<Fluid, Integer> metals = fixed.get(item);
			if (metals == null) {
				metals = tinkers.melts(item);
			}
			if (metals == null) {
				metals = derived.getOrDefault(item, NONE);
			}
			int total = 0;
			for (Map.Entry<Fluid, Integer> entry : metals.entrySet()) {
				total += metal(entry.getKey()) ? entry.getValue() : 0;
			}
			if (total == 0) {
				return NONE;
			}
			if (total < bestTotal) {
				best = metals;
				bestTotal = total;
			}
		}
		if (best == null) {
			return NONE;
		}
		Map<Fluid, Integer> metal = new LinkedHashMap<>();
		best.forEach((fluid, amount) -> {
			if (metal(fluid)) {
				metal.put(fluid, amount);
			}
		});
		return metal;
	}

	// --- the gap log ---

	/** One line for each metal-sounding item that still melts into nothing. */
	private static void logGaps(MinecraftServer server) {
		Tinkers tinkers = new Tinkers(server);
		int gaps = 0;
		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (item instanceof IMaterialItem || item instanceof WeaponPartItem || item instanceof IModifiable
				|| METAL_WORDS.stream().noneMatch(id.getPath()::contains) || known.containsKey(item) || tinkers.melts(item) != null
				// (0.20.0) a coin is money, not metal to melt: realm silver, hacksilver, gold dinars, copper bits and bent copper
				|| com.jaymospowers.core.KingdomsMoney.isMoney(new ItemStack(item))) {
				continue;
			}
			JaymosPowers.LOGGER.info("Melting gap: {} doesn't melt", id);
			gaps++;
		}
		JaymosPowers.LOGGER.info("Melting: {} metal-sounding items don't melt (LOG_GAPS in Melting)", gaps);
	}

	private static TagKey<Item> tag(String path) {
		return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", path));
	}

	/** Server to client: what melts, so JEI knows. */
	public record Sync(Map<Item, Map<Fluid, Integer>> items) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("melting"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(Sync::write, Sync::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(items.size());
			items.forEach((item, liquids) -> {
				buf.writeVarInt(BuiltInRegistries.ITEM.getId(item));
				buf.writeVarInt(liquids.size());
				liquids.forEach((fluid, amount) -> {
					buf.writeVarInt(BuiltInRegistries.FLUID.getId(fluid));
					buf.writeVarInt(amount);
				});
			});
		}

		private static Sync read(RegistryFriendlyByteBuf buf) {
			Map<Item, Map<Fluid, Integer>> items = new IdentityHashMap<>();
			for (int i = buf.readVarInt(); i > 0; i--) {
				Item item = BuiltInRegistries.ITEM.byId(buf.readVarInt());
				Map<Fluid, Integer> liquids = new LinkedHashMap<>();
				for (int j = buf.readVarInt(); j > 0; j--) {
					liquids.put(BuiltInRegistries.FLUID.byId(buf.readVarInt()), buf.readVarInt());
				}
				items.put(item, liquids);
			}
			return new Sync(items);
		}

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}
}
