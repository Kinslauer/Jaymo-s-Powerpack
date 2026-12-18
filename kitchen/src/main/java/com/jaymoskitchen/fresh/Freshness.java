package com.jaymoskitchen.fresh;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.butchery.Spoilage;
import com.jaymoskitchen.stomach.RawFood;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Food that doesn't keep (Andy's TFC Hardrock picks). Food a player carries is stamped with the day it was made
 * ({@link #MADE}, the day only, so food made the same day still stacks) and shows a freshness bar; once its
 * {@link #days} are up it turns to rotten flesh (meat and fish) or Spoiled Food. It starts slow: raw meat keeps a week,
 * bread a season. Food that's {@link #PRESERVED} (salted, or smoked in the smoker's minigame) keeps {@link #PRESERVED_KEEPS}
 * times as long. Kept in a chest or barrel in a cold cellar (dark and under the sky, deep down, or beside ice or an
 * icebox) it ages at {@link #CELLAR_RATE} of the speed, counted when the container is opened ({@link #SEEN}). So does food
 * in an ice chest, anywhere (Expired Food's cold items, MIT; the idea only, none of its code): a chest or barrel with a
 * block of ice, packed ice, blue ice or snow ({@link #ICE_CHEST}) in among the food.
 * <p>
 * Andy, 2026-12-11: "items that expire shouldnt start to deteriorate until 5m in your inventory, that way more items can
 * stack". Food isn't stamped until it has been in a player's inventory for {@link #GRACE_TICKS}, counted from the first
 * unstamped piece of that kind ({@link #WAITING}), so everything of a kind picked up together gets one stamp. And stacks of
 * the same food with different stamps join ({@link #join}), in your pockets and in a chest or barrel when it's opened,
 * taking the older stamp (his pick), so nothing gets fresher by stacking.
 */
public final class Freshness {
	/** Days each kind keeps (raw meat, raw fish, cooked meat or fish, fruit, vegetables, bread and baking, soup, anything else). */
	static final int RAW_MEAT = 7, RAW_FISH = 4, COOKED = 14, FRUIT = 14, VEGETABLE = 21, BREAD = 21, SOUP = 5, OTHER = 14;
	/** How much longer preserved food keeps, and how fast food ages in a cold cellar. */
	static final int PRESERVED_KEEPS = 4;
	static final float CELLAR_RATE = 0.5F;
	/** A cellar: block light under this, and either below this height or within {@link #ICE_REACH} of ice. */
	static final int CELLAR_DARK = 8, CELLAR_DEEP = 40, ICE_REACH = 2;
	/** Packed in a container with the food, these keep it as a cellar does. */
	static final List<Item> ICE_CHEST = List.of(Items.ICE, Items.PACKED_ICE, Items.BLUE_ICE, Items.SNOW_BLOCK);
	/** Food salted with one salt. */
	static final int PER_SALT = 8;
	/** How often players' pockets are checked (ticks). */
	static final int CHECK_EVERY = 100;
	/** How long food sits in a player's inventory before its clock starts (ticks): five minutes. */
	static final int GRACE_TICKS = 6000;
	/** Per player, each kind of food in their pockets with no stamp yet, and the tick the first of it was seen there. */
	private static final Map<UUID, Map<Item, Long>> WAITING = new HashMap<>();

	/** Never rots (golden food, honey, dried kelp, rotten flesh...), plus anything a data pack adds. */
	public static final TagKey<Item> KEEPS = TagKey.create(Registries.ITEM, JaymosKitchen.id("keeps"));

	public static DataComponentType<Long> MADE;
	public static DataComponentType<Unit> PRESERVED;
	public static Item SPOILED_FOOD;
	/** The day a container was last opened, for the cellar's slower ageing. Saved with the block entity. */
	public static final AttachmentType<Long> SEEN = AttachmentRegistry.create(JaymosKitchen.id("cellar_seen"), b -> b.persistent(Codec.LONG));

	/** Today on the client (set each client tick), or -1 off a world: what the freshness bar reads. */
	public static volatile long clientToday = -1L;

	private Freshness() {
	}

	public static void register() {
		MADE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("made"),
			DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());
		PRESERVED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("preserved"),
			DataComponentType.<Unit>builder().persistent(Unit.CODEC).networkSynchronized(net.minecraft.network.codec.StreamCodec.unit(Unit.INSTANCE)).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("spoiled_food"));
		SPOILED_FOOD = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
		JaymosKitchen.LOGGER.debug("cellar attachment: {}", SEEN);
		ServerTickEvents.END_SERVER_TICK.register(Freshness::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WAITING.remove(handler.player.getUUID()));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server && hand == InteractionHand.MAIN_HAND) {
				BlockPos pos = hit.getBlockPos();
				BlockEntity entity = level.getBlockEntity(pos);
				if (entity instanceof Container container) {
					opened(server, pos, entity, container);
				}
				// a chest (both halves of a double one) or barrel tidies its food into as few stacks as it can
				Container larder = null;
				if (entity instanceof ChestBlockEntity && level.getBlockState(pos).getBlock() instanceof ChestBlock chest) {
					larder = ChestBlock.getContainer(chest, level.getBlockState(pos), level, pos, true);
				} else if (entity instanceof BarrelBlockEntity barrel) {
					larder = barrel;
				}
				if (larder != null && join(larder, 0, larder.getContainerSize())) {
					larder.setChanged();
				}
			}
			return InteractionResult.PASS;
		});
		// salt in the main hand, food in the other: salts it (one salt to PER_SALT)
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack salt = player.getItemInHand(hand);
			ItemStack food = player.getOffhandItem();
			if (hand != InteractionHand.MAIN_HAND || !salt.is(com.jaymoskitchen.tanning.Hides.SALT) || !perishable(food) || food.has(PRESERVED)) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				Curing.cure(food, "salt");
				if (!player.getAbilities().instabuild) {
					salt.shrink(Mth.positiveCeilDiv(food.getCount(), PER_SALT));
				}
				level.playSound(null, player.blockPosition(), SoundEvents.SAND_PLACE, SoundSource.PLAYERS, 0.6F, 1.4F);
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** Today, as Freshness counts days. */
	public static long today(Level level) {
		return level.getOverworldClockTime() / 24000L;
	}

	/** It's food that rots. */
	public static boolean perishable(ItemStack stack) {
		return !stack.isEmpty() && stack.has(DataComponents.FOOD) && !stack.is(KEEPS) && !stack.is(ConventionalItemTags.GOLDEN_FOODS)
			&& !stack.is(Items.ROTTEN_FLESH) && !stack.is(SPOILED_FOOD);
	}

	/** How many days {@code stack} keeps from the day it was made. */
	public static int days(ItemStack stack) {
		int days;
		if (stack.is(ConventionalItemTags.RAW_FISH_FOODS)) {
			days = RAW_FISH;
		} else if (stack.is(RawFood.RAW_MEATS) || stack.is(ConventionalItemTags.RAW_MEAT_FOODS)) {
			days = RAW_MEAT;
		} else if (stack.is(ConventionalItemTags.COOKED_MEAT_FOODS) || stack.is(ConventionalItemTags.COOKED_FISH_FOODS)) {
			days = COOKED;
		} else if (stack.is(ConventionalItemTags.SOUP_FOODS)) {
			days = SOUP;
		} else if (stack.is(ConventionalItemTags.FRUIT_FOODS) || stack.is(ConventionalItemTags.BERRY_FOODS)) {
			days = FRUIT;
		} else if (stack.is(ConventionalItemTags.VEGETABLE_FOODS)) {
			days = VEGETABLE;
		} else if (stack.is(ConventionalItemTags.BREAD_FOODS) || stack.is(ConventionalItemTags.COOKIE_FOODS) || stack.is(ConventionalItemTags.PIE_FOODS)) {
			days = BREAD;
		} else {
			days = OTHER;
		}
		return stack.has(PRESERVED) ? days * Curing.multiplier(stack) : days;
	}

	/** How fresh it still is, 1 (just made) to 0 (about to turn), or -1 if it isn't stamped. */
	public static float left(ItemStack stack, long today) {
		Long made = stack.get(MADE);
		if (made == null) {
			return -1.0F;
		}
		return Mth.clamp(1.0F - (float)(today - made) / days(stack), 0.0F, 1.0F);
	}

	/** Marks {@code stack} preserved (the smoker's minigame does, and every way in {@link Curing}). */
	public static void preserve(ItemStack stack) {
		if (perishable(stack)) {
			stack.set(PRESERVED, Unit.INSTANCE);
			if (!stack.has(Curing.CURED)) {
				stack.set(Curing.CURED, "smoke");
			}
		}
	}

	/** It's meat or fish, raw or cooked: what rots to rotten flesh. */
	public static boolean flesh(ItemStack stack) {
		return stack.is(RawFood.RAW_MEATS) || stack.is(ConventionalItemTags.RAW_MEAT_FOODS) || stack.is(ConventionalItemTags.COOKED_MEAT_FOODS)
			|| stack.is(ConventionalItemTags.RAW_FISH_FOODS) || stack.is(ConventionalItemTags.COOKED_FISH_FOODS);
	}

	/** What {@code stack} becomes once it has rotted. */
	static ItemStack rotten(ItemStack stack) {
		return new ItemStack(flesh(stack) ? Items.ROTTEN_FLESH : SPOILED_FOOD, stack.getCount());
	}

	/** Rots one stamped stack; what should be in its place, or null to leave it. Unstamped food is left for {@link #tick}. */
	static @Nullable ItemStack age(ItemStack stack, long today) {
		if (!perishable(stack)) {
			return null;
		}
		Long made = stack.get(MADE);
		if (made == null) {
			return null;
		}
		return today - made >= days(stack) ? rotten(stack) : null;
	}

	/** Starts {@code stack}'s clock on {@code today} (an unbled cut's with it). */
	static void stamp(ItemStack stack, long today) {
		stack.set(MADE, today);
		Spoilage.started(stack, today);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_EVERY != 0) {
			return;
		}
		long now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isCreative() || player.isSpectator()) {
				continue;
			}
			long today = today(player.level());
			var inventory = player.getInventory();
			// the kinds of food here with no stamp yet: each waits GRACE_TICKS from when the first of it came in
			Set<Item> unstamped = new HashSet<>();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (perishable(stack) && !stack.has(MADE)) {
					unstamped.add(stack.getItem());
				}
			}
			Map<Item, Long> waiting = WAITING.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
			waiting.keySet().retainAll(unstamped);
			for (Item kind : unstamped) {
				waiting.putIfAbsent(kind, now);
			}
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (perishable(stack) && !stack.has(MADE)) {
					Long since = waiting.get(stack.getItem());
					if (since != null && now - since >= GRACE_TICKS) {
						stamp(stack, today);
					}
					continue;
				}
				ItemStack instead = age(stack, today);
				if (instead != null) {
					inventory.setItem(i, instead);
				}
			}
			// not while eating or drinking, so the stack in hand isn't taken away mid-bite
			if (!player.isUsingItem()) {
				join(inventory, 0, Inventory.INVENTORY_SIZE);
			}
		}
	}

	/**
	 * Joins stacks of the same stamped food in {@code container}'s slots {@code from} to {@code to} (exclusive) whose
	 * stamps differ: the later slot's food tops up the earlier slot's stack, which takes the older stamp (and the older
	 * day of an unbled cut). Food still waiting for its stamp is left alone. Whether anything moved.
	 */
	static boolean join(Container container, int from, int to) {
		boolean moved = false;
		int end = Math.min(to, container.getContainerSize());
		for (int i = from; i < end; i++) {
			ItemStack into = container.getItem(i);
			if (!perishable(into) || !into.has(MADE)) {
				continue;
			}
			int max = Math.min(into.getMaxStackSize(), container.getMaxStackSize());
			for (int j = i + 1; j < end && into.getCount() < max; j++) {
				ItemStack other = container.getItem(j);
				if (other.isEmpty() || !other.has(MADE) || !sameFood(into, other)) {
					continue;
				}
				int take = Math.min(max - into.getCount(), other.getCount());
				long made = Math.min(into.get(MADE), other.get(MADE));
				long cutA = Spoilage.cutOn(into), cutB = Spoilage.cutOn(other);
				into.grow(take);
				other.shrink(take);
				into.set(MADE, made);
				if (cutA >= 0 && cutB >= 0) {
					Spoilage.setDay(into, Math.min(cutA, cutB));
				} else if (cutB >= 0) {
					Spoilage.setDay(into, cutB);
				}
				if (other.isEmpty()) {
					container.setItem(j, ItemStack.EMPTY);
				}
				moved = true;
			}
		}
		return moved;
	}

	/** The same food, stamps aside (the day it was made, and an unbled cut's day). */
	static boolean sameFood(ItemStack a, ItemStack b) {
		if (!ItemStack.isSameItem(a, b)) {
			return false;
		}
		return ItemStack.isSameItemSameComponents(undated(a), undated(b));
	}

	private static ItemStack undated(ItemStack stack) {
		ItemStack copy = stack.copyWithCount(1);
		copy.remove(MADE);
		if (Spoilage.cutOn(copy) != -1L) {
			Spoilage.setDay(copy, 0L);
		}
		return copy;
	}

	/** A container opened: in a cold cellar or packed with ice, the days since it was last opened count at {@link #CELLAR_RATE}. */
	static void opened(ServerLevel level, BlockPos pos, BlockEntity entity, Container container) {
		long today = today(level);
		Long seen = entity.getAttached(SEEN);
		if (seen == null || seen > today || !cellar(level, pos) && !iced(container)) {
			entity.setAttached(SEEN, today);
			return;
		}
		long elapsed = today - seen;
		// the days it gave back, in whole days, so what stacked still stacks; the rest carries over to the next opening
		long credit = (long)(elapsed * (1.0F - CELLAR_RATE));
		if (credit <= 0) {
			return;
		}
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			Long made = stack.get(MADE);
			if (made != null && perishable(stack)) {
				stack.set(MADE, Math.min(today, made + credit));
			}
		}
		entity.setAttached(SEEN, seen + Math.round(credit / (1.0F - CELLAR_RATE)));
		container.setChanged();
	}

	/** Whether {@code container} has ice or snow packed in it ({@link #ICE_CHEST}). */
	static boolean iced(Container container) {
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (!stack.isEmpty() && ICE_CHEST.contains(stack.getItem())) {
				return true;
			}
		}
		return false;
	}

	/** Other mods' cold places (by reflection, {@link #addCold}): Jaymo's Powers' gifted Cryo villagers keep their larders cold. */
	private static final List<BiPredicate<ServerLevel, BlockPos>> COLD = new CopyOnWriteArrayList<>();

	/** For other mods (by reflection): more places cold enough to keep food (still only where it's dark and out of the sky). */
	public static void addCold(BiPredicate<ServerLevel, BlockPos> cold) {
		COLD.add(cold);
	}

	/** Cool and dark enough to keep food: dark and out of the sky, and deep down, beside ice or an icebox, or in another mod's cold. */
	public static boolean cellar(ServerLevel level, BlockPos pos) {
		if (level.canSeeSky(pos.above()) || level.getBrightness(LightLayer.BLOCK, pos.above()) >= CELLAR_DARK) {
			return false;
		}
		if (pos.getY() < CELLAR_DEEP) {
			return true;
		}
		for (BiPredicate<ServerLevel, BlockPos> cold : COLD) {
			if (cold.test(level, pos)) {
				return true;
			}
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-ICE_REACH, -1, -ICE_REACH), pos.offset(ICE_REACH, 1, ICE_REACH))) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.ICE)
				|| com.jaymoskitchen.climate.HearthBlock.cooling(state)) {
				return true;
			}
		}
		return false;
	}
}
