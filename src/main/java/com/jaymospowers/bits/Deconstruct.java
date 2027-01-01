package com.jaymospowers.bits;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.part.IToolPart;
import com.jaymospowers.tinkering.ToolStats;

/**
 * Taking anything made apart in the inventory (Mythos k8, Andy's deconstruct picks 2026-12-09: "players
 * should also be able to use deconstruct on almost anything in inventory that you can get prereq materials from. tinkerers
 * and a skill give closer to 100% yield"; Andy's salvage picks 2026-12-23), on {@link PullApart}'s pick and hold, for
 * whatever its own table doesn't cover.
 * <ul>
 * <li>A piece that doesn't stack (a tool, armour) remembers the grid it was made from ({@link #MADE_FROM}, set as the grid
 * fills, {@code CraftingResultMemoryMixin}) and gives that back.</li>
 * <li>Anything else gives back what its cheapest way of making it took, so nothing comes back that couldn't have gone in:
 * a grid recipe, the stonecutter (its share of the block: two slabs make one), the smithing table (the base piece and
 * the addition; the template is used up) or a carving station ({@link #STATIONS}). A dyed thing gives back the undyed
 * one, the dye lost. Storage blocks, nuggets and dyes, a grid recipe that only packs or splits one thing (planks from a
 * log), and logs and plain stone aren't taken apart; nor is anything that only turns back into a thing made from it.</li>
 * <li>Data files {@code data/<namespace>/salvage/*.json} name what found things with no recipe come apart into
 * ({@code {"items": {"mod:item": {"minecraft:diamond": 2, "minecraft:stick": 1}}}}, for one of it), and win over recipes.</li>
 * <li>A Tinkers tool gives back its parts, each in its own material.</li>
 * <li>What comes back is a share of what went in: half for anyone, more for a Tinkerer or with the Survival perk Salvager
 * (Kingdoms' SalvageYield), and less in step with how worn a piece is. Each part is rounded down, with the fraction left
 * as a chance of one more.</li>
 * <li>Named, enchanted or found-quality things ask first: pulled again within {@link #CONFIRM_TICKS}. An enchanted thing's
 * enchantments come off onto a plain book from your pack, as an enchanted book; with no book they're lost.</li>
 * </ul>
 * Every breakdown goes to players, for the outline in deconstruct mode and JEI's Deconstruct page.
 */
public final class Deconstruct {
	/** What a piece that doesn't stack was made from: one item id a filled grid slot. */
	public static DataComponentType<List<String>> MADE_FROM;
	/** How long the second pull of a named, enchanted or found-quality thing may wait (3 s). */
	static final long CONFIRM_TICKS = 60L;
	/** The share of what went in that comes back with no Kingdoms (Kingdoms' SalvageYield otherwise). */
	static final float BASE = 0.5F;
	/** Where the hand-written breakdowns live, under data/<namespace>/. */
	static final String DATA_FOLDER = "salvage";
	/** Stations besides the grid, stonecutter and smithing table whose work comes apart again (carved bone). */
	static final Set<Identifier> STATIONS = Set.of(Identifier.fromNamespaceAndPath("graveyard", "ossuary_carving"));

	private static final TagKey<Item> STORAGE = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "storage_blocks"));
	private static final TagKey<Item> NUGGETS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "nuggets"));
	private static final TagKey<Item> DYES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "dyes"));
	/** Raw stuff of the world, never taken apart even where a recipe makes it. */
	private static final List<TagKey<Item>> RAW = List.of(ItemTags.LOGS, tag("minecraft", "stone_crafting_materials"),
		tag("minecraft", "stone_tool_materials"), tag("c", "stones"), tag("c", "cobblestones"), tag("c", "sands"),
		tag("c", "gravels"), tag("minecraft", "dirt"));

	/** Server to client: each thing that comes apart by recipe or data file, and what one of it gives at full yield. */
	public record Known(Map<Item, Map<Item, Float>> parts) implements CustomPacketPayload {
		public static final Type<Known> TYPE = new Type<>(JaymosPowers.id("deconstruct_known"));
		private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
		public static final StreamCodec<RegistryFriendlyByteBuf, Known> CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, Item, Map<Item, Float>, Map<Item, Map<Item, Float>>>map(LinkedHashMap::new, ITEM,
				ByteBufCodecs.map(LinkedHashMap::new, ITEM, ByteBufCodecs.FLOAT)), Known::parts, Known::new);

		@Override
		public Type<Known> type() {
			return TYPE;
		}
	}

	/** Each item's parts for one of it, from its recipe or a data file (rebuilt with the recipes). */
	private static Map<Item, Map<Item, Double>> recipes = Map.of();
	/** On the client: what the server says comes apart, and into what (for JEI). */
	public static java.util.Set<Item> clientKnown = java.util.Set.of();
	public static Map<Item, Map<Item, Float>> clientParts = Map.of();
	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private record Pending(Item item, long at) {
	}

	private Deconstruct() {
	}

	private static TagKey<Item> tag(String namespace, String path) {
		return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(namespace, path));
	}

	public static void register() {
		MADE_FROM = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("made_from"),
			DataComponentType.<List<String>>builder().persistent(Codec.STRING.listOf())
				.networkSynchronized(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())).build());
		PayloadTypeRegistry.clientboundPlay().register(Known.TYPE, Known.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> rebuild(server, server.getResourceManager()));
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				rebuild(server, resources);
				server.getPlayerList().getPlayers().forEach(Deconstruct::tell);
			}
		});
		ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
			if (joined) {
				tell(player);
			}
		});
	}

	private static void tell(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Known.TYPE)) {
			Map<Item, Map<Item, Float>> parts = new LinkedHashMap<>();
			recipes.forEach((item, each) -> {
				Map<Item, Float> one = new LinkedHashMap<>();
				each.forEach((part, amount) -> one.put(part, amount.floatValue()));
				parts.put(item, one);
			});
			ServerPlayNetworking.send(player, new Known(parts));
		}
	}

	// ---- what comes apart ----------------------------------------------------------------------------------------------

	/** Whether {@code stack} comes apart here (beside {@link PullApart}'s own table). Works on both sides. */
	public static boolean can(ItemStack stack, boolean client) {
		if (stack.isEmpty() || excluded(stack)) {
			return false;
		}
		if (MADE_FROM != null && stack.has(MADE_FROM) || ToolStats.tool(stack)) {
			return true;
		}
		return client ? clientKnown.contains(stack.getItem()) : recipes.containsKey(stack.getItem());
	}

	private static boolean excluded(ItemStack stack) {
		return stack.is(STORAGE) || stack.is(NUGGETS) || stack.is(DYES);
	}

	private static boolean raw(Item item) {
		ItemStack stack = new ItemStack(item);
		for (TagKey<Item> tag : RAW) {
			if (stack.is(tag)) {
				return true;
			}
		}
		return false;
	}

	/** One way of making a thing: what it makes, how many, and the item in each slot that's used up (the first each accepts). */
	private record Made(Item result, int count, List<Item> slots) {
		double cost() {
			return slots.size() / (double)count;
		}
	}

	/** A recolouring: a thing made of another of its kind and a dye, and the kinds it could have been before. */
	private record Recolour(Item result, List<Item> from) {
	}

	static void rebuild(MinecraftServer server, ResourceManager resources) {
		Map<Item, List<Made>> byResult = new IdentityHashMap<>();
		Map<Item, List<Recolour>> recolours = new IdentityHashMap<>();
		// what each thing goes into (any way at all, packing and splitting too), to spot a thing that only turns back
		Map<Item, Set<Item>> goesInto = new IdentityHashMap<>();
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			try {
				Recipe<?> recipe = holder.value();
				Made made = made(recipe, goesInto);
				if (made != null) {
					byResult.computeIfAbsent(made.result(), k -> new ArrayList<>()).add(made);
				}
				Recolour recolour = recolour(recipe);
				if (recolour != null) {
					recolours.computeIfAbsent(recolour.result(), k -> new ArrayList<>()).add(recolour);
				}
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.debug("Deconstruct: skipped recipe {}", holder.id().identifier(), e);
			}
		}
		Map<Item, Map<Item, Double>> out = new IdentityHashMap<>();
		byResult.forEach((result, ways) -> {
			if (excluded(new ItemStack(result)) || raw(result)) {
				return;
			}
			// the cheapest way in: what comes back can never be more than any way of making it took
			Made made = ways.stream().min(java.util.Comparator.comparingDouble(Made::cost)).orElseThrow();
			// a thing that only turns back into what's made from it (basalt from polished basalt) isn't taken apart
			Set<Item> into = goesInto.getOrDefault(result, Set.of());
			if (made.slots().stream().allMatch(into::contains)) {
				return;
			}
			Map<Item, Double> each = new LinkedHashMap<>();
			for (Item item : made.slots()) {
				each.merge(item, 1.0 / made.count(), Double::sum);
			}
			out.put(result, each);
		});
		// a dyed thing gives back an undyed one: the plain kind if there is one, else what it was dyed from
		recolours.forEach((result, ways) -> {
			if (out.containsKey(result) || excluded(new ItemStack(result))) {
				return;
			}
			List<Item> from = ways.getFirst().from();
			Item plain = from.stream().filter(out::containsKey).findFirst()
				.orElse(from.stream().filter(item -> !recolours.containsKey(item)).findFirst().orElse(from.getFirst()));
			out.put(result, Map.of(plain, 1.0));
		});
		int files = readFiles(resources, out);
		recipes = out;
		JaymosPowers.LOGGER.info("Deconstruct: {} items come apart ({} from data files)", out.size(), files);
	}

	/** The thing a recipe makes and how many, from what it shows, or null. */
	private static @Nullable ItemStack shown(Recipe<?> recipe) {
		for (RecipeDisplay display : recipe.display()) {
			SlotDisplay shown = display.result();
			if (shown instanceof SlotDisplay.ItemStackSlotDisplay stack) {
				return new ItemStack(stack.stack().item(), stack.stack().count());
			} else if (shown instanceof SlotDisplay.ItemSlotDisplay item) {
				return new ItemStack(item.item());
			}
		}
		return null;
	}

	/** The items an ingredient accepts, first the one a breakdown gives back. */
	private static List<Item> accepts(Ingredient ingredient) {
		return ingredient.items().map(Holder::value).toList();
	}

	private static @Nullable Made made(Recipe<?> recipe, Map<Item, Set<Item>> goesInto) {
		if (recipe.isSpecial()) {
			return null;
		}
		RecipeType<?> type = recipe.getType();
		boolean grid = type == RecipeType.CRAFTING;
		boolean cut = type == RecipeType.STONECUTTING
			|| STATIONS.contains(BuiltInRegistries.RECIPE_TYPE.getKey(type)) && recipe instanceof SingleItemRecipe;
		boolean smithed = type == RecipeType.SMITHING && recipe instanceof SmithingTransformRecipe;
		if (!grid && !cut && !smithed) {
			return null;
		}
		ItemStack result = shown(recipe);
		if (result == null || result.isEmpty() || result.getCount() <= 0) {
			return null;
		}
		Item made = result.getItem();
		List<Ingredient> ingredients;
		if (smithed) {
			SmithingTransformRecipe smithing = (SmithingTransformRecipe)recipe;
			ingredients = new ArrayList<>();
			ingredients.add(smithing.baseIngredient());
			smithing.additionIngredient().ifPresent(ingredients::add);
		} else if (cut) {
			ingredients = List.of(((SingleItemRecipe)recipe).input());
		} else {
			PlacementInfo placement = recipe.placementInfo();
			if (placement.isImpossibleToPlace()) {
				return null;
			}
			ingredients = placement.ingredients();
		}
		// a grid recipe of our own or a mod's that hands its tools back (a hammer, a knife): the tool isn't used up
		boolean handsBack = grid && recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class;
		List<Item> slots = new ArrayList<>();
		for (Ingredient ingredient : ingredients) {
			List<Item> accepts = accepts(ingredient);
			if (!accepts.isEmpty()) {
				goesInto.computeIfAbsent(accepts.getFirst(), k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(made);
			}
			if (accepts.isEmpty() || accepts.contains(made)) {
				// dyeing or re-making the same thing: it says nothing of what it's made of
				return null;
			}
			Item first = accepts.getFirst();
			// a bucket or bottle that the grid hands back isn't used up, so it isn't given back either
			if (first.getCraftingRemainder() != null || handsBack && new ItemStack(first).isDamageableItem()) {
				continue;
			}
			slots.add(first);
		}
		if (slots.isEmpty()) {
			return null;
		}
		// in the grid, one slot, or one thing packed into a block or split out of one: a conversion, not something made
		if (grid && (slots.size() <= 1 || slots.stream().distinct().count() == 1 && (slots.size() == 4 || slots.size() == 9))) {
			return null;
		}
		return new Made(made, result.getCount(), slots);
	}

	/** A grid recipe that only dyes another of its kind (a coloured fridge from any fridge and a dye), or null. */
	private static @Nullable Recolour recolour(Recipe<?> recipe) {
		if (recipe.getType() != RecipeType.CRAFTING || recipe.isSpecial()) {
			return null;
		}
		ItemStack result = shown(recipe);
		PlacementInfo placement = recipe.placementInfo();
		if (result == null || result.isEmpty() || placement.isImpossibleToPlace() || placement.ingredients().size() != 2) {
			return null;
		}
		List<Item> dye = null, other = null;
		for (Ingredient ingredient : placement.ingredients()) {
			List<Item> accepts = accepts(ingredient);
			if (!accepts.isEmpty() && accepts.stream().allMatch(item -> new ItemStack(item).is(DYES))) {
				dye = accepts;
			} else {
				other = accepts;
			}
		}
		if (dye == null || other == null) {
			return null;
		}
		List<Item> from = other.stream().filter(item -> item != result.getItem()).toList();
		return from.isEmpty() ? null : new Recolour(result.getItem(), from);
	}

	/** The hand-written breakdowns (data/<namespace>/salvage/*.json): they win over recipes. How many were read. */
	private static int readFiles(ResourceManager resources, Map<Item, Map<Item, Double>> out) {
		int read = 0;
		Map<Identifier, Resource> files = new TreeMap<>(resources.listResources(DATA_FOLDER, id -> id.getPath().endsWith(".json")));
		for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
			try (Reader reader = file.getValue().openAsReader()) {
				JsonObject items = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("items");
				for (Map.Entry<String, JsonElement> entry : items.entrySet()) {
					Item item = item(entry.getKey());
					if (item == null) {
						// a mod that isn't loaded
						continue;
					}
					Map<Item, Double> each = new LinkedHashMap<>();
					for (Map.Entry<String, JsonElement> part : entry.getValue().getAsJsonObject().entrySet()) {
						Item into = item(part.getKey());
						double amount = part.getValue().getAsDouble();
						if (into != null && into != item && amount > 0) {
							each.merge(into, amount, Double::sum);
						}
					}
					if (!each.isEmpty()) {
						out.put(item, each);
						read++;
					}
				}
			} catch (Exception e) {
				JaymosPowers.LOGGER.warn("Deconstruct: couldn't read {}: {}", file.getKey(), e.getMessage());
			}
		}
		return read;
	}

	private static @Nullable Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		return item == Items.AIR ? null : item;
	}

	/** From {@code CraftingResultMemoryMixin}: a piece that doesn't stack, made in {@code grid}, remembers what went in. */
	public static ItemStack remember(ItemStack result, CraftingContainer grid) {
		if (MADE_FROM == null || result.isEmpty() || result.getMaxStackSize() != 1 || result.getCount() != 1 || ToolStats.tool(result)) {
			return result;
		}
		List<String> ids = new ArrayList<>();
		for (int i = 0; i < grid.getContainerSize(); i++) {
			ItemStack in = grid.getItem(i);
			if (!in.isEmpty() && in.getItem().getCraftingRemainder() == null) {
				if (in.is(result.getItem())) {
					// mending two of the same: nothing new was made
					return result;
				}
				ids.add(BuiltInRegistries.ITEM.getKey(in.getItem()).toString());
			}
		}
		if (ids.size() > 1) {
			result.set(MADE_FROM, List.copyOf(ids));
		}
		return result;
	}

	// ---- taking it apart -----------------------------------------------------------------------------------------------

	/** From {@link PullApart}: takes one of {@code slot}'s stack apart (or all of it), on the server's copy of the menu. */
	public static void pull(ServerPlayer player, Slot slot, boolean all) {
		ItemStack stack = slot.getItem();
		if (!can(stack, false) || !slot.mayPickup(player) || !slot.mayPlace(stack)) {
			return;
		}
		if (precious(stack) && !confirmed(player, stack)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.deconstruct.confirm", stack.getHoverName()).withStyle(ChatFormatting.GOLD));
			return;
		}
		float share = share(player);
		ItemStack taken = slot.remove(all ? stack.getCount() : 1);
		if (taken.isEmpty()) {
			return;
		}
		slot.setChanged();
		List<ItemStack> back = takeApart(player, taken, share);
		for (ItemStack part : back) {
			player.getInventory().placeItemBackInInventory(part, Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.4F,
			1.1F + player.getRandom().nextFloat() * 0.2F);
		if (back.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.deconstruct.nothing", taken.getHoverName()));
		}
		player.containerMenu.broadcastChanges();
	}

	/**
	 * What {@code taken} (the whole stack) comes apart into at {@code share} of what went in, less wear; its enchantments go
	 * onto a plain book from {@code player}'s pack, if there is one. Also how Kingdoms' town smiths take things apart for coin.
	 */
	public static List<ItemStack> takeApart(ServerPlayer player, ItemStack taken, float share) {
		float wear = taken.isDamageableItem() && taken.getMaxDamage() > 0 ? 1.0F - taken.getDamageValue() / (float)taken.getMaxDamage() : 1.0F;
		List<ItemStack> back = new ArrayList<>();
		if (taken.getItem() instanceof IModifiable tool) {
			List<IToolPart> parts = ToolPartsHook.parts(tool.getToolDefinition());
			ToolMaterials materials = ToolMaterials.get(taken);
			for (int i = 0; i < parts.size() && i < materials.size(); i++) {
				if (player.getRandom().nextFloat() < share * wear) {
					back.add(parts.get(i).withMaterial(materials.get(i)));
				}
			}
		} else {
			for (Map.Entry<Item, Double> e : ingredients(taken).entrySet()) {
				double amount = e.getValue() * taken.getCount() * share * wear;
				int n = (int)Math.floor(amount);
				if (player.getRandom().nextDouble() < amount - n) {
					n++;
				}
				for (int most = new ItemStack(e.getKey()).getMaxStackSize(); n > 0; n -= most) {
					back.add(new ItemStack(e.getKey(), Math.min(n, most)));
				}
			}
		}
		// enchantments come off onto a plain book from the pack, as an enchanted book (with no book they're lost)
		ItemEnchantments enchantments = taken.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
		if (!enchantments.isEmpty() && takeBook(player)) {
			ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
			book.set(DataComponents.STORED_ENCHANTMENTS, enchantments);
			back.add(book);
		}
		return back;
	}

	/** What one {@code item} comes apart into at full yield by recipe or data file (empty if it doesn't). */
	public static Map<Item, Double> parts(Item item) {
		return recipes.getOrDefault(item, Map.of());
	}

	/** Uses up one plain book from {@code player}'s pack, if there is one. */
	private static boolean takeBook(ServerPlayer player) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(Items.BOOK)) {
				stack.shrink(1);
				inventory.setChanged();
				return true;
			}
		}
		return false;
	}

	/** What one of {@code stack} was made from: what it remembers, else its recipe or data file. */
	static Map<Item, Double> ingredients(ItemStack stack) {
		List<String> made = MADE_FROM == null ? null : stack.get(MADE_FROM);
		if (made != null) {
			Map<Item, Double> out = new LinkedHashMap<>();
			for (String id : made) {
				Identifier key = Identifier.tryParse(id);
				Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
				if (item != null && item != Items.AIR) {
					out.merge(item, 1.0, Double::sum);
				}
			}
			return out;
		}
		return recipes.getOrDefault(stack.getItem(), Map.of());
	}

	/** The share of what went in that {@code player} gets back (Kingdoms' SalvageYield: Tinkerer level, Salvager). */
	static float share(ServerPlayer player) {
		Object got = KingdomsCompat.call("player.gear.SalvageYield", "share", new Class<?>[] {net.minecraft.world.entity.player.Player.class}, BASE, player);
		return got instanceof Float f ? Math.max(0.0F, Math.min(1.0F, f)) : BASE;
	}

	/** Named, enchanted or found-quality (Kingdoms' FoundQuality): asks first. */
	static boolean precious(ItemStack stack) {
		return stack.has(DataComponents.CUSTOM_NAME) || stack.isEnchanted()
			|| Boolean.TRUE.equals(KingdomsCompat.call("player.gear.FoundQuality", "has", new Class<?>[] {ItemStack.class}, false, stack));
	}

	private static boolean confirmed(ServerPlayer player, ItemStack stack) {
		long now = player.level().getGameTime();
		Pending last = PENDING.remove(player.getUUID());
		if (last != null && last.item() == stack.getItem() && now - last.at() <= CONFIRM_TICKS) {
			return true;
		}
		PENDING.put(player.getUUID(), new Pending(stack.getItem(), now));
		return false;
	}
}
