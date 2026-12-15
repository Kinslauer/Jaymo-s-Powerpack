package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick f5 (2026-12-15): when there's nothing on their mind, Reply still has small talk that comes from them, not only
 * "Is that so?". As their talk opens with nothing else to bring up ({@code McaBridge.smallTalkOpening}), now and then
 * (at most once a day with you) they start on what's really going on round them: the festival today, the weather, their
 * work or having none, or what they're short of (hunger, thirst, nothing to do). Two exchanges, worded by their temper, each
 * answer moving how they feel about you a little, and one that gives them a bite of your food when they're hungry.
 */
public final class SmallTalk {
	public static final String KIND = "small_talk";
	/** It matters least of anything on their mind. */
	static final int WEIGHT = 10;
	/** The chance their talk opens on small talk when nothing else is on their mind. */
	static final float CHANCE = 0.5F;
	static final int LINES = 3;
	static final String KEY = "talk_thread.jaymoskingdoms.small.";
	/** "villager/player" → the day they last made small talk. */
	private static final Map<String, Long> LAST = new HashMap<>();

	private SmallTalk() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	/**
	 * (MCA's talk opening on {@code v} with nothing else to say) Small talk started and put, now and then; whether it was. The
	 * caller has the talk's main menu up.
	 */
	static boolean open(ServerPlayer player, Villager v, java.util.function.Consumer<Component> first) {
		if (v.isBaby() || TalkThreads.of(v, player) != null || !Languages.understands(player, v) || v.getRandom().nextFloat() >= CHANCE) {
			return false;
		}
		if (SharedHistory.canThank(player, v) || Menus.askedBy(player, v) || Quests.matter(player, v) || Introductions.wary(player, v)) {
			// (a matter between you comes first: BubbleTalk's opening on it; and one wary of you makes no small talk)
			return false;
		}
		long today = Deeds.today(player.level().getServer());
		String pair = v.getUUID() + "/" + player.getUUID();
		Long last = LAST.get(pair);
		if (last != null && last == today) {
			return false;
		}
		if (LifeTalks.open(player, v, first)) {
			// (Andy's pick b12: something weightier on their mind than the weather)
			LAST.put(pair, today);
			return true;
		}
		String about = about(v);
		if (about == null) {
			return false;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, v, player, WEIGHT);
		if (t == null) {
			return false;
		}
		if (LAST.size() > 2048) {
			LAST.values().removeIf(d -> d < today);
		}
		LAST.put(pair, today);
		t.data.put("about", about);
		TalkThreads.put(t, player, first);
		return true;
	}

	/** What's really going on round {@code v} to talk about, or null with nothing. */
	private static @Nullable String about(Villager v) {
		if (!(v.level() instanceof ServerLevel level)) {
			return null;
		}
		List<String> topics = new ArrayList<>();
		Faction f = Factions.at(level.getServer(), level, v.blockPosition());
		if (f != null && Festivals.keeping(level, f)) {
			topics.add("festival");
		}
		Needs.Need need = Needs.pressing(v);
		if (need != null) {
			topics.add(need.name().toLowerCase(java.util.Locale.ROOT));
		}
		topics.add(level.isThundering() ? "storm" : level.isRaining() && level.isRainingAt(v.blockPosition().above(2)) ? "rain" : "fair");
		boolean jobless = v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.NITWIT);
		topics.add(jobless ? "idle" : "work");
		// (the freshest first: a festival, then what they're short of, else the sky or their day)
		if (topics.getFirst().equals("festival") || need != null) {
			return topics.getFirst();
		}
		return topics.get(v.getRandom().nextInt(topics.size()));
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			String about = t.get("about");
			if (about == null || !t.step.equals("start")) {
				return null;
			}
			String tone = SharedHistory.toneNoGreed(t.who).key();
			Component name = Recollections.nameTo(player, t.who);
			Component words = Component.translatable(KEY + about + "." + tone + "." + t.who.getRandom().nextInt(LINES), name);
			List<TalkThreads.Answer> answers = new ArrayList<>();
			answers.add(TalkThreads.Answer.of(KEY + about + ".a.warm", x -> {
				Bearings.move(x.who, player, 0, 0, 1);
				x.end(Component.translatable(KEY + about + ".warm." + tone + "." + x.who.getRandom().nextInt(LINES), name));
			}));
			if (about.equals("hunger") && food(player) >= 0) {
				// (b11) given, not said: a bite of yours goes to them
				answers.add(TalkThreads.Answer.of(KEY + "hunger.a.share", x -> {
					int slot = food(player);
					if (slot < 0) {
						x.end(Component.translatable(KEY + "hunger.none." + tone, name));
						return;
					}
					ItemStack bite = player.getInventory().getItem(slot);
					Component what = bite.getHoverName().copy();
					bite.consume(1, player);
					player.getInventory().setChanged();
					player.level().playSound(null, x.who.getX(), x.who.getY(), x.who.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
					if (x.who instanceof Villager v) {
						Needs.fed(v);
					}
					McaCompat.hearts(x.who, player, 1);
					Bearings.move(x.who, player, 1, 0, 2);
					x.end(Component.translatable(KEY + "hunger.shared." + tone, name, what));
				}));
			}
			answers.add(TalkThreads.Answer.of(KEY + about + ".a.plain", x ->
				x.end(Component.translatable(KEY + about + ".plain." + tone + "." + x.who.getRandom().nextInt(LINES), name))));
			return new TalkThreads.Step(words, List.of(), answers);
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public void walked(TalkThreads.Thread t, ServerPlayer player) {
			// (small talk isn't kept: there's always more)
			t.end(null);
		}
	}

	/** The slot of something plain to eat in {@code player}'s pack, or -1. */
	private static int food(ServerPlayer player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (!s.isEmpty() && s.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				return i;
			}
		}
		return -1;
	}
}
