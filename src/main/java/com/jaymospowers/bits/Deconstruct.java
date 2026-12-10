package com.jaymospowers.bits;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.ToolPartItem;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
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
import org.jspecify.annotations.Nullable;

/**
 * Taking anything made in the crafting grid apart in the inventory (Mythos k8, Andy's deconstruct picks 2026-12-09: "players
 * should also be able to use deconstruct on almost anything in inventory that you can get prereq materials from. tinkerers
 * and a skill give closer to 100% yield"), on {@link PullApart}'s pick and hold, for whatever its own table doesn't cover.
 * <ul>
 * <li>A piece that doesn't stack (a tool, armour) remembers the grid it was made from ({@link #MADE_FROM}, set as the grid
 * fills, {@code CraftingResultMemoryMixin}) and gives that back. Anything else gives back its recipe's ingredients,
 * only when it has one crafting recipe, so nothing comes back that didn't go in. Storage blocks, nuggets and dyes, and
 * a recipe that only packs or splits one thing (planks from a log), aren't taken apart.</li>
 * <li>A Tinkers tool gives back its parts, each in its own material.</li>
 * <li>What comes back is a share of what went in: half for anyone, more for a Tinkerer or with the Survival perk Salvager
 * (Kingdoms' SalvageYield), and less in step with how worn a piece is. Each ingredient is rounded down, with the
 * fraction left as a chance of one more.</li>
 * <li>Named, enchanted or found-quality things ask first: pulled again within {@link #CONFIRM_TICKS}. Enchantments are lost.</li>
 * </ul>
 */
public final class Deconstruct {
	/** What a piece that doesn't stack was made from: one item id a filled grid slot. */
	public static DataComponentType<List<String>> MADE_FROM;
	/** How long the second pull of a named, enchanted or found-quality thing may wait (3 s). */
	static final long CONFIRM_TICKS = 60L;
	/** The share of what went in that comes back with no Kingdoms (Kingdoms' SalvageYield otherwise). */
	static final float BASE = 0.5F;

	private static final TagKey<Item> STORAGE = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "storage_blocks"));
	private static final TagKey<Item> NUGGETS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "nuggets"));
	private static final TagKey<Item> DYES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "dyes"));

	/** Server to client: the items whose recipe takes them apart (the client outlines and lets you hold on these). */
	public record Known(List<Identifier> items) implements CustomPacketPayload {
		public static final Type<Known> TYPE = new Type<>(JaymosPowers.id("deconstruct_known"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Known> CODEC = StreamCodec.composite(
			Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), Known::items, Known::new);

		@Override
		public Type<Known> type() {
			return TYPE;
		}
	}

	/** Each item's ingredients for one of it, from its recipe (rebuilt with the recipes). */
	private static Map<Item, Map<Item, Double>> recipes = Map.of();
	/** On the client: what the server says comes apart by recipe. */
	public static java.util.Set<Item> clientKnown = java.util.Set.of();
	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private record Pending(Item item, long at) {
	}

	private Deconstruct() {
	}

	public static void register() {
		MADE_FROM = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("made_from"),
			DataComponentType.<List<String>>builder().persistent(Codec.STRING.listOf())
				.networkSynchronized(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())).build());
		PayloadTypeRegistry.clientboundPlay().register(Known.TYPE, Known.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(Deconstruct::rebuild);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				rebuild(server);
				server.getPlayerList().getPlayers().forEach(Deconstruct::tell);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tell(handler.player));
	}

	private static void tell(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Known.TYPE)) {
			List<Identifier> ids = new ArrayList<>(recipes.size());
			recipes.keySet().forEach(item -> ids.add(BuiltInRegistries.ITEM.getKey(item)));
			ServerPlayNetworking.send(player, new Known(ids));
		}
	}

	// ---- what comes apart ----------------------------------------------------------------------------------------------

	/** Whether {@code stack} comes apart here (beside {@link PullApart}'s own table). Works on both sides. */
	public static boolean can(ItemStack stack, boolean client) {
		if (stack.isEmpty() || excluded(stack)) {
			return false;
		}
		if (MADE_FROM != null && stack.has(MADE_FROM) || stack.getItem() instanceof TinkerTool) {
			return true;
		}
		return client ? clientKnown.contains(stack.getItem()) : recipes.containsKey(stack.getItem());
	}

	private static boolean excluded(ItemStack stack) {
		return stack.is(STORAGE) || stack.is(NUGGETS) || stack.is(DYES);
	}

	/** One made thing's recipe: what it makes, how many, and the items in its slots (the first each accepts). */
	private record Made(Item result, int count, List<Item> slots) {
	}

	private static void rebuild(MinecraftServer server) {
		Map<Item, List<Made>> byResult = new IdentityHashMap<>();
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			try {
				Made made = made(holder.value());
				if (made != null) {
					byResult.computeIfAbsent(made.result(), k -> new ArrayList<>()).add(made);
				}
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.debug("Deconstruct: skipped recipe {}", holder.id().identifier(), e);
			}
		}
		Map<Item, Map<Item, Double>> out = new IdentityHashMap<>();
		byResult.forEach((result, ways) -> {
			// more than one way to make it: which went in isn't known, so it doesn't come apart (but for a remembered piece)
			if (ways.size() != 1 || excluded(new ItemStack(result))) {
				return;
			}
			Made made = ways.get(0);
			Map<Item, Double> each = new LinkedHashMap<>();
			for (Item item : made.slots()) {
				each.merge(item, 1.0 / made.count(), Double::sum);
			}
			out.put(result, each);
		});
		recipes = out;
		JaymosPowers.LOGGER.info("Deconstruct: {} items come apart by recipe", out.size());
	}

	private static @Nullable Made made(Recipe<?> recipe) {
		if (recipe.getType() != RecipeType.CRAFTING || recipe.isSpecial()) {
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
		List<Item> slots = new ArrayList<>();
		for (Ingredient ingredient : placement.ingredients()) {
			List<Item> accepts = ingredient.items().map(Holder::value).toList();
			if (accepts.isEmpty() || accepts.contains(result)) {
				// dyeing or re-making the same thing: it says nothing of what it's made of
				return null;
			}
			Item first = accepts.get(0);
			// a bucket or bottle that the grid hands back isn't used up, so it isn't given back either
			if (first.getCraftingRemainder() == null) {
				slots.add(first);
			}
		}
		// one slot, or one thing packed into a block or split out of one: a conversion, not something made
		if (slots.size() <= 1 || slots.stream().distinct().count() == 1 && (slots.size() == 4 || slots.size() == 9)) {
			return null;
		}
		return new Made(result, count, slots);
	}

	/** From {@code CraftingResultMemoryMixin}: a piece that doesn't stack, made in {@code grid}, remembers what went in. */
	public static ItemStack remember(ItemStack result, CraftingContainer grid) {
		if (MADE_FROM == null || result.isEmpty() || result.getMaxStackSize() != 1 || result.getCount() != 1 || result.getItem() instanceof TinkerTool) {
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
	static void pull(ServerPlayer player, Slot slot, boolean all) {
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
		float wear = taken.isDamageableItem() && taken.getMaxDamage() > 0 ? 1.0F - taken.getDamageValue() / (float)taken.getMaxDamage() : 1.0F;
		List<ItemStack> back = new ArrayList<>();
		if (taken.getItem() instanceof TinkerTool tool) {
			ToolType type = tool.type();
			List<TinkerMaterial> materials = ToolStats.materials(taken);
			for (int i = 0; i < type.parts.size() && i < materials.size(); i++) {
				if (player.getRandom().nextFloat() < share * wear) {
					back.add(ToolPartItem.of(type.parts.get(i).part(), materials.get(i), 1));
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

	/** What one of {@code stack} was made from: what it remembers, else its recipe. */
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
		Object got = KingdomsCompat.call("SalvageYield", "share", new Class<?>[] {net.minecraft.world.entity.player.Player.class}, BASE, player);
		return got instanceof Float f ? Math.max(0.0F, Math.min(1.0F, f)) : BASE;
	}

	/** Named, enchanted or found-quality (Kingdoms' FoundQuality): asks first. */
	static boolean precious(ItemStack stack) {
		return stack.has(DataComponents.CUSTOM_NAME) || stack.isEnchanted()
			|| Boolean.TRUE.equals(KingdomsCompat.call("FoundQuality", "has", new Class<?>[] {ItemStack.class}, false, stack));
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
