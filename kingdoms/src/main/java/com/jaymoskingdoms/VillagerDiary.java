package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Villager personal diary: a compact day-by-day log of work, chats, meals, evening plans, school days and big town
 * news. Folded into our existing villager talk ({@link TalkErrands}) and town doings ({@link TownDoings}) UIs with no
 * extra guide books or clutter, and also lootable as a written diary book from a villager's home chest/barrel or their
 * corpse.
 */
final class VillagerDiary {
	static final int MAX_ENTRIES = 24;
	static final int STOW_EVERY = 200;
	static final int HOME_CHEST_REACH = 6;
	private static final String TAG = "jaymoskingdoms_diary";

	record Entry(long day, String kind, String detail) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("day").forGetter(Entry::day),
				Codec.STRING.fieldOf("kind").forGetter(Entry::kind),
				Codec.STRING.optionalFieldOf("detail", "").forGetter(Entry::detail))
			.apply(i, Entry::new));
	}

	static final AttachmentType<List<Entry>> ENTRIES = AttachmentRegistry.create(JaymosKingdoms.id("villager_diary"),
		builder -> builder.persistent(Entry.CODEC.listOf()));

	/** Last day we tucked an updated diary book into a villager's home chest. */
	private static final Map<UUID, Long> LAST_STOWED = new HashMap<>();

	private VillagerDiary() {
	}

	static void register() {
		java.util.Objects.requireNonNull(ENTRIES);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_STOWED.clear());
		ServerTickEvents.END_SERVER_TICK.register(VillagerDiary::tickStow);
		// Drop the villager's diary on death so it can be looted from their corpse
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && v.level() instanceof ServerLevel level) {
				List<Entry> entries = v.getAttachedOrElse(ENTRIES, List.of());
				if (!entries.isEmpty()) {
					v.spawnAtLocation(level, makeBook(v, entries));
				}
			}
		});
	}

	/** Appends a diary entry to {@code v}, deduplicating identical entries on the same day. */
	static void record(ServerLevel level, Villager v, String kind, String detail) {
		long day = Festivals.day(level) + 1L;
		List<Entry> current = new ArrayList<>(v.getAttachedOrElse(ENTRIES, List.of()));
		for (int i = current.size() - 1; i >= 0; i--) {
			Entry e = current.get(i);
			if (e.day() < day) {
				break;
			}
			if (e.kind().equals(kind) && e.detail().equals(detail)) {
				return;
			}
		}
		current.add(new Entry(day, kind, detail == null ? "" : detail));
		while (current.size() > MAX_ENTRIES) {
			current.removeFirst();
		}
		v.setAttached(ENTRIES, List.copyOf(current));
	}

	static void recordMeal(ServerLevel level, Villager v, Item dish, int varietyState) {
		String dishName = dish.getName(new ItemStack(dish)).getString();
		String kind = varietyState > 0 ? "meal_good" : varietyState < 0 ? "meal_same" : "meal";
		record(level, v, kind, dishName);
	}

	static void recordWork(ServerLevel level, Villager v, Item @Nullable [] dish) {
		String outName = dish != null && dish.length >= 2 && dish[1] != null
			? dish[1].getName(new ItemStack(dish[1])).getString()
			: v.getVillagerData().profession().value().name().getString();
		record(level, v, "work", outName);
	}

	/** Records major town news (new buildings, visitors, raids) in nearby townsfolk's diaries. */
	static void recordTownNews(ServerLevel level, Faction f, String kind, String detail) {
		if (!Loaded.made(level, f.seat())) {
			return;
		}
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !Visitors.is(v));
		int count = 0;
		for (Villager v : folk) {
			record(level, v, kind, detail);
			if (++count >= 8) {
				break;
			}
		}
	}

	/** Opens {@code speaker}'s diary inside the existing book-view UI ({@link TownDoings.Page}) from {@link TalkErrands}. */
	static void open(ServerPlayer player, LivingEntity speaker) {
		if (!(speaker instanceof Villager v)) {
			return;
		}
		List<Entry> entries = v.getAttachedOrElse(ENTRIES, List.of());
		List<Component> pages = buildPages(v, entries);
		if (ServerPlayNetworking.canSend(player, TownDoings.Page.TYPE)) {
			ServerPlayNetworking.send(player, new TownDoings.Page(pages));
		}
	}

	/** Recent diary highlights from townsfolk in {@code f}, folded into {@link TownDoings}. */
	static List<Component> townHighlights(ServerLevel level, Faction f) {
		List<Component> out = new ArrayList<>();
		if (!Loaded.made(level, f.seat())) {
			return out;
		}
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !Visitors.is(v));
		for (Villager v : folk) {
			List<Entry> entries = v.getAttachedOrElse(ENTRIES, List.of());
			if (entries.isEmpty()) {
				continue;
			}
			Entry latest = entries.getLast();
			out.add(Component.translatable("diary.jaymoskingdoms.highlight", v.getName(), formatEntry(latest)));
			if (out.size() >= 6) {
				break;
			}
		}
		return out;
	}

	/** Builds a lootable written diary book for {@code v}. */
	static ItemStack makeBook(Villager v, List<Entry> entries) {
		String owner = v.getName().getString();
		List<Component> pages = buildPages(v, entries);
		ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
			Filterable.passThrough(owner + "'s Diary"),
			owner,
			0,
			pages.stream().map(Filterable::passThrough).toList(),
			true));
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.villager_diary", owner)
			.withStyle(style -> style.withItalic(false)));
		CompoundTag tag = new CompoundTag();
		tag.putString(TAG, v.getUUID().toString());
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	private static List<Component> buildPages(Villager v, List<Entry> entries) {
		List<Component> pages = new ArrayList<>();
		String owner = v.getName().getString();
		Component title = Component.translatable("diary.jaymoskingdoms.title", owner).withStyle(ChatFormatting.BOLD);
		if (entries.isEmpty()) {
			pages.add(Component.empty().append(title).append("\n\n")
				.append(Component.translatable("diary.jaymoskingdoms.empty")));
			return pages;
		}
		List<Component> lines = new ArrayList<>();
		for (int i = entries.size() - 1; i >= 0; i--) {
			Entry e = entries.get(i);
			lines.add(Component.translatable("diary.jaymoskingdoms.line", e.day(), formatEntry(e)));
		}
		var page = Component.empty().append(title).append("\n\n");
		int chars = owner.length() + 10;
		for (Component line : lines) {
			String s = line.getString();
			if (chars + s.length() > TownLedger.PAGE_CHARS && chars > owner.length() + 10) {
				pages.add(page);
				page = Component.empty();
				chars = 0;
			}
			if (chars > 0 && !page.getString().endsWith("\n\n")) {
				page.append("\n");
			}
			page.append(line);
			chars += s.length() + 1;
		}
		pages.add(page);
		return pages;
	}

	private static Component formatEntry(Entry e) {
		return switch (e.kind()) {
			case "work" -> Component.translatable("diary.jaymoskingdoms.entry.work", e.detail());
			case "meal" -> Component.translatable("diary.jaymoskingdoms.entry.meal", e.detail());
			case "meal_good" -> Component.translatable("diary.jaymoskingdoms.entry.meal_good", e.detail());
			case "meal_same" -> Component.translatable("diary.jaymoskingdoms.entry.meal_same", e.detail());
			case "visit" -> Component.translatable("diary.jaymoskingdoms.entry.visit", e.detail());
			case "visited" -> Component.translatable("diary.jaymoskingdoms.entry.visited", e.detail());
			case "campfire" -> Component.translatable("diary.jaymoskingdoms.entry.campfire");
			case "dance" -> Component.translatable("diary.jaymoskingdoms.entry.dance", e.detail());
			case "school" -> Component.translatable("diary.jaymoskingdoms.entry.school", e.detail());
			case "homework" -> Component.translatable("diary.jaymoskingdoms.entry.homework", e.detail());
			case "graduated" -> Component.translatable("diary.jaymoskingdoms.entry.graduated", e.detail());
			case "news_building" -> Component.translatable("diary.jaymoskingdoms.entry.news_building", e.detail());
			case "news_visitors" -> Component.translatable("diary.jaymoskingdoms.entry.news_visitors", e.detail());
			case "news_settlers" -> Component.translatable("diary.jaymoskingdoms.entry.news_settlers", e.detail());
			default -> Component.literal(e.detail());
		};
	}

	/** Once a day, villagers tuck an up-to-date copy of their diary into a chest or barrel near their home bed. */
	private static void tickStow(MinecraftServer server) {
		if (server.getTickCount() % STOW_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long day = Festivals.day(level);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(32.0),
				v -> v.isAlive() && !Visitors.is(v) && v.hasAttached(ENTRIES));
			for (Villager v : near) {
				if (LAST_STOWED.getOrDefault(v.getUUID(), -1L) == day) {
					continue;
				}
				Optional<GlobalPos> home = McaCompat.home(v);
				if (home.isEmpty() || home.get().dimension() != level.dimension()) {
					continue;
				}
				BlockPos bed = home.get().pos();
				if (!Loaded.made(level, bed) || v.blockPosition().distSqr(bed) > 100.0) {
					continue;
				}
				List<Entry> entries = v.getAttachedOrElse(ENTRIES, List.of());
				if (entries.isEmpty()) {
					continue;
				}
				Container chest = findHomeContainer(level, bed);
				if (chest != null) {
					stowInContainer(chest, v, entries);
					LAST_STOWED.put(v.getUUID(), day);
				}
			}
		}
	}

	private static @Nullable Container findHomeContainer(ServerLevel level, BlockPos bed) {
		for (BlockPos pos : BlockPos.betweenClosed(
			bed.offset(-HOME_CHEST_REACH, -2, -HOME_CHEST_REACH),
			bed.offset(HOME_CHEST_REACH, 2, HOME_CHEST_REACH))) {
			if (!Loaded.made(level, pos)) {
				continue;
			}
			BlockEntity be = level.getBlockEntity(pos);
			if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) {
				return (Container) be;
			}
		}
		return null;
	}

	private static void stowInContainer(Container container, Villager v, List<Entry> entries) {
		String key = v.getUUID().toString();
		int targetSlot = -1;
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (isDiaryOf(stack, key)) {
				targetSlot = i;
				break;
			}
			if (targetSlot < 0 && stack.isEmpty()) {
				targetSlot = i;
			}
		}
		if (targetSlot >= 0) {
			container.setItem(targetSlot, makeBook(v, entries));
			container.setChanged();
		}
	}

	private static boolean isDiaryOf(ItemStack stack, String uuid) {
		if (!stack.is(Items.WRITTEN_BOOK)) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && uuid.equals(data.copyTag().getStringOr(TAG, ""));
	}
}
