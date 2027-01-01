package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.world.animals.Vipers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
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
 * <p>
 * (Andy 2026-12-16, picks w3 and w7) One carrying a named find tells how they came by it, first of anything but a festival; one
 * armed off their job's favourites may talk about the odd weapon they carry ({@link Arsenal}).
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
		if (v.isBaby() || TalkThreads.of(v, player) != null || !Languages.understands(player, v)) {
			return false;
		}
		if (Hits.open(player, v, first)) {
			// (Andy's picks k3, k8: a grievance hinted at, or one you know a hit on senses it; their own rarity, not small talk's)
			return true;
		}
		if (SharedHistory.canThank(player, v) || Menus.askedBy(player, v) || Quests.matter(player, v) || Introductions.wary(player, v)) {
			// (a matter between you comes first: BubbleTalk's opening on it; and one wary of you makes no small talk)
			return false;
		}
		if (TableGames.invite(player, v, first)) {
			return true;
		}
		if (v.getRandom().nextFloat() >= CHANCE) {
			return false;
		}
		long today = Deeds.today(player.level().getServer());
		String pair = v.getUUID() + "/" + player.getUUID();
		Long last = LAST.get(pair);
		if (last != null && last == today) {
			return false;
		}
		// (their name day comes before anything else they might bring up)
		if (v.level() instanceof ServerLevel here && InnerLives.nameDay(here, v) && InnerLives.open(player, v, first)) {
			LAST.put(pair, today);
			return true;
		}
		if (LifeTalks.open(player, v, first)) {
			// (Andy's pick b12: something weightier on their mind than the weather)
			LAST.put(pair, today);
			return true;
		}
		// (a raffle ticket on a festival day, then what's going on inside them: their dream, their mood, what they want from life)
		if (FestivalGames.open(player, v, first) || InnerLives.open(player, v, first)) {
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
		// (Andy 2026-12-16, w3: "they will tell you how they came across it if they have a weapon of that magnitude") a named find in
		// hand is the first thing they'll bring up after a festival; (w7: "this can be something they comment on") a weapon off
		// their job's favourites is one more thing to talk about (Arsenal)
		if (!topics.getFirst().equals("festival") && Arsenal.namedFind(v.getMainHandItem())) {
			return "blade_tale";
		}
		if (Arsenal.offJob(v)) {
			topics.add("odd_arm");
		}
		// (Andy's pick us-guide on the Gritshell port: folk by the swamps half-mention something big asleep in the mud, a hint and
		// never said outright)
		if (nearMud(level, v.blockPosition())) {
			topics.add("mud");
		}
		// (Andy: the desert's folk complain of the vipers; more so with one about)
		if (Vipers.country(v)) {
			topics.add(Vipers.TOPIC);
			if (Vipers.nearest(v, Vipers.ABOUT) != null) {
				topics.add(Vipers.TOPIC);
				topics.add(Vipers.TOPIC);
			}
		}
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
			// (the weapon in hand, for the two weapon topics: a named find's own tale is told by which it is)
			Component weapon = t.who.getMainHandItem().getHoverName();
			Component words = about.equals("blade_tale")
				? Component.translatable(KEY + about + "." + BuiltInRegistries.ITEM.getKey(t.who.getMainHandItem().getItem()).getPath() + "." + tone, name, weapon)
				: Component.translatable(KEY + about + "." + tone + "." + t.who.getRandom().nextInt(LINES), name, weapon);
			List<TalkThreads.Answer> answers = new ArrayList<>();
			answers.add(TalkThreads.Answer.of(KEY + about + ".a.warm", x -> {
				Bearings.move(x.who, player, 0, 0, 1);
				x.end(Component.translatable(KEY + about + ".warm." + tone + "." + x.who.getRandom().nextInt(LINES), name, weapon));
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
				x.end(Component.translatable(KEY + about + ".plain." + tone + "." + x.who.getRandom().nextInt(LINES), name, weapon))));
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

	/** Whether {@code at} is in or within a couple of dozen blocks of swamp the gritshell keeps to. */
	private static boolean nearMud(ServerLevel level, net.minecraft.core.BlockPos at) {
		for (int[] d : new int[][] {{0, 0}, {32, 0}, {-32, 0}, {0, 32}, {0, -32}}) {
			if (level.getBiome(at.offset(d[0], 0, d[1])).is(com.jaymoskingdoms.gritshell.Gritshells.HAS_PIT)) {
				return true;
			}
		}
		return false;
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
