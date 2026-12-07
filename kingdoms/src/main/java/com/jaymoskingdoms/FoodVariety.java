package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;

/**
 * Food variety and meal fatigue on villagers. Tracks the last {@link #MEMORY} dishes each villager ate:
 * <ul>
 * <li>Eating the same dish repeatedly ({@link #REPEAT_LIMIT} times in a row) lowers mood and prompts a grumble.</li>
 * <li>Eating varied cookhouse fare ({@link #VARIED_MIN} or more distinct dishes in recent memory) lifts mood and
 * speeds up {@link TownWork} batches by 25%.</li>
 * </ul>
 */
final class FoodVariety {
	static final int MEMORY = 6;
	static final int REPEAT_LIMIT = 3;
	static final int VARIED_MIN = 3;
	static final int LINES = 3;

	/** Saved list of recent dish item IDs on a villager (oldest first, newest last). */
	static final AttachmentType<List<String>> RECENT = AttachmentRegistry.create(JaymosKingdoms.id("recent_meals"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** Current meal-variety state on a villager: -1 fatigued, 0 plain, +1 varied boost. Saved. */
	static final AttachmentType<Integer> STATE = AttachmentRegistry.create(JaymosKingdoms.id("food_variety_state"),
		builder -> builder.persistent(Codec.INT));

	private FoodVariety() {
	}

	static void register() {
		java.util.Objects.requireNonNull(RECENT);
		java.util.Objects.requireNonNull(STATE);
	}

	/** Called whenever {@code v} finishes or is served {@code dish} in {@link Meals}. */
	static void ate(ServerLevel level, Villager v, Item dish, boolean fromEatery) {
		String id = BuiltInRegistries.ITEM.getKey(dish).toString();
		List<String> history = new ArrayList<>(v.getAttachedOrElse(RECENT, List.of()));
		history.add(id);
		while (history.size() > MEMORY) {
			history.removeFirst();
		}
		v.setAttached(RECENT, List.copyOf(history));

		int streak = 0;
		for (int i = history.size() - 1; i >= 0 && history.get(i).equals(id); i--) {
			streak++;
		}
		Set<String> distinct = new HashSet<>(history);
		boolean hasKitchenDish = history.stream().anyMatch(s -> s.startsWith("jaymoskitchen:"));

		if (streak >= REPEAT_LIMIT) {
			v.setAttached(STATE, -1);
			McaCompat.cheer(v, -1);
			if (level.getRandom().nextFloat() < 0.45F) {
				Speech.say(level, v, Component.translatable("variety.jaymoskingdoms.same." + level.getRandom().nextInt(LINES)),
					Speech.WHITE, Meals.SPEECH_RANGE);
			}
			ThoughtBubbles.show(level, v, ThoughtBubbles.HUNGRY);
			VillagerDiary.recordMeal(level, v, dish, -1);
		} else if (distinct.size() >= VARIED_MIN || (fromEatery && distinct.size() >= 2 && hasKitchenDish)) {
			v.setAttached(STATE, 1);
			McaCompat.cheer(v, hasKitchenDish ? 2 : 1);
			if (level.getRandom().nextFloat() < 0.30F) {
				Speech.say(level, v, Component.translatable("variety.jaymoskingdoms.varied." + level.getRandom().nextInt(LINES)),
					Speech.WHITE, Meals.SPEECH_RANGE);
			}
			ThoughtBubbles.show(level, v, ThoughtBubbles.HAPPY);
			VillagerDiary.recordMeal(level, v, dish, 1);
		} else {
			v.setAttached(STATE, 0);
			VillagerDiary.recordMeal(level, v, dish, 0);
		}
	}

	static boolean fatigued(Villager v) {
		return v.getAttachedOrElse(STATE, 0) < 0;
	}

	static boolean boosted(Villager v) {
		return v.getAttachedOrElse(STATE, 0) > 0;
	}

	/** Batch duration multiplier for {@link TownWork}: 25% faster when well-fed on varied meals, 15% slower when fatigued. */
	static long adjustBatch(Villager v, long baseTicks) {
		int state = v.getAttachedOrElse(STATE, 0);
		if (state > 0) {
			return Math.max(200L, baseTicks * 3L / 4L);
		}
		if (state < 0) {
			return baseTicks * 23L / 20L;
		}
		return baseTicks;
	}
}
