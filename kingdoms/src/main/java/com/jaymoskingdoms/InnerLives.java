package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * People have something going on inside (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior"). Four
 * more conversations of their own ({@link TalkThreads}), opened as small talk is ({@link SmallTalk#open}: now and then when
 * their talk opens with nothing weightier between you, never by itself), each read off something real about them, said in
 * their temper, and ending in something that sticks:
 * <ul>
 * <li><b>Their name day</b>: everyone has one day of the year ({@link Feasts#dayOfYear}) that is theirs. On it they tell
 * you so; wish them well, or hand them what you're holding as a present (worth what a gift is to them, {@link Likes}, and
 * more today). In the street their friends wish them well as they pass.</li>
 * <li><b>Last night's dream</b>: in the early morning they tell what they dreamt, and it comes from their life: the storm
 * in the night, an empty belly, the dead the town is mourning, you (well or ill, by how they bear toward you), or one of
 * the old ones (falling, flying, the sea, teeth). Call it a good sign, only a dream, or a dark omen: their spirits go
 * with it.</li>
 * <li><b>How they are today</b>: why they're in the mood they're in ({@code McaCompat.mood}): the town in mourning, a
 * festival, rain they love or hate (each has their own mind about weather), glad to see you, or just low or high.</li>
 * <li><b>What they want from life</b>: once they're warm to you, the one thing they've always wanted (the sea, a horse,
 * a shop of their own, to read, to travel, a quiet life). Encourage it or scoff: they remember which.</li>
 * </ul>
 * And it shows in the street: the high-spirited whistle as they walk, the low sigh with their eyes on the ground.
 * <p>
 * Cost: nothing ticks but the street look, every {@link #EVERY} ticks a player (one box query); the talks cost only
 * when a talk opens.
 */
public final class InnerLives {
	public static final String KIND = "inner";
	static final int WEIGHT = 15;
	static final String KEY = "inner.jaymoskingdoms.";
	/** Bearing marks: the day each was last had ({@link Recollections.Bearing#talks}). */
	static final String MARK = "#inner_";
	static final String[] DREAMS = { "falling", "flying", "sea", "teeth" };
	static final String[] WANTS = { "sea", "horse", "shop", "letters", "travel", "peace" };
	/** Dreams are told before this time of day; how warm they must be to you to say what they want from life. */
	static final long DREAM_UNTIL = 3000L;
	static final int WANT_WARMTH = 3;
	/** MCA's mood (-15..15) this far from even is worth talking of, and shows in the street. */
	static final int MOOD_MARKED = 4;
	static final int NAMEDAY_HEARTS = 3, WISH_HEARTS = 1;
	static final int EVERY = 60;
	static final long SHOW_GAP = 20L * 200, WISH_GAP = 24000L;

	private InnerLives() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
		ServerTickEvents.END_SERVER_TICK.register(InnerLives::tick);
	}

	// ---- what's real about them ---------------------------------------------------------------------------------------

	/** Whether today is {@code v}'s name day: one day of the game year, always the same one. */
	static boolean nameDay(ServerLevel level, Villager v) {
		return Math.floorMod(v.getUUID().getMostSignificantBits() ^ 0x4E414D45L, (long)Feasts.YEAR_DAYS) == Feasts.dayOfYear(level);
	}

	/** How {@code v} takes rain: 1 loves it, -1 can't abide it, 0 doesn't care; theirs for life. */
	static int rainTaste(Villager v) {
		return (int)Math.floorMod(v.getUUID().getLeastSignificantBits() ^ 0x5241494EL, 3L) - 1;
	}

	static String want(Villager v) {
		return WANTS[(int)Math.floorMod(v.getUUID().getLeastSignificantBits() ^ 0x57414E54L, (long)WANTS.length)];
	}

	/** Why {@code v} is in the mood they're in, the weightiest reason first, or null with nothing to say of it. */
	static @Nullable String moodCause(ServerLevel level, ServerPlayer player, Villager v) {
		if (Vigils.hushed(level, v.position())) {
			return "mourning";
		}
		Faction f = StreetFolk.town(level, v.blockPosition());
		if (f != null && Festivals.keeping(level, f)) {
			return "festival";
		}
		int mood = McaCompat.mood(v);
		boolean wet = level.isRaining() && level.precipitationAt(v.blockPosition()) == net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
		int taste = rainTaste(v);
		if (wet && taste > 0) {
			return "rain_glad";
		}
		if (wet && taste < 0) {
			return "rain_sour";
		}
		if (mood <= -MOOD_MARKED) {
			return "low";
		}
		if (Bearings.fond(v, player) && mood >= 0) {
			return "fond";
		}
		if (mood >= MOOD_MARKED) {
			return "high";
		}
		return null;
	}

	/** What {@code v} dreamt last night, out of their own life first. */
	static String dream(ServerLevel level, ServerPlayer player, Villager v) {
		List<String> real = new ArrayList<>();
		if (WeatherLife.stormLastNight(level)) {
			real.add("storm");
		}
		if (Needs.pressing(v) == Needs.Need.HUNGER) {
			real.add("feast");
		}
		if (Vigils.hushed(level, v.position())) {
			real.add("dead");
		}
		if (Bearings.fond(v, player)) {
			real.add("you_fond");
		} else if (Bearings.cold(v, player)) {
			real.add("you_cold");
		}
		long seed = v.getUUID().getLeastSignificantBits() ^ Deeds.today(level.getServer()) * 0x9E3779B97F4A7C15L;
		// (most nights it's from their life when there's something; the old dreams come the rest)
		if (!real.isEmpty() && Math.floorMod(seed, 4L) != 0) {
			return real.get((int)Math.floorMod(seed >> 8, (long)real.size()));
		}
		return DREAMS[(int)Math.floorMod(seed >> 16, (long)DREAMS.length)];
	}

	// ---- opening ------------------------------------------------------------------------------------------------------

	/** (From {@link SmallTalk#open}) One of these started and put, when there's one to have today; whether it was. */
	static boolean open(ServerPlayer player, Villager v, Consumer<Component> first) {
		if (!(v.level() instanceof ServerLevel level) || v.isBaby()) {
			return false;
		}
		long today = Deeds.today(level.getServer());
		Map<String, Long> had = Recollections.bearingOf(v, player).talks();
		String about = null;
		if (nameDay(level, v) && !today(had, "nameday", today)) {
			about = "nameday";
		} else if (level.getOverworldClockTime() % 24000L < DREAM_UNTIL && !today(had, "dream", today) && v.getRandom().nextInt(3) == 0) {
			about = "dream";
		} else if (!had.containsKey(MARK + "want") && Bearings.warmth(v, player) >= WANT_WARMTH && v.getRandom().nextInt(3) == 0) {
			about = "want";
		} else if (!today(had, "mood", today) && v.getRandom().nextInt(3) == 0 && moodCause(level, player, v) != null) {
			about = "mood";
		}
		if (about == null) {
			return false;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, v, player, WEIGHT);
		if (t == null) {
			return false;
		}
		t.data.put("about", about);
		if (about.equals("dream")) {
			t.data.put("what", dream(level, player, v));
		} else if (about.equals("mood")) {
			t.data.put("what", moodCause(level, player, v));
		} else if (about.equals("want")) {
			t.data.put("what", want(v));
		}
		mark(player, v, about, today);
		TalkThreads.put(t, player, first);
		return true;
	}

	private static boolean today(Map<String, Long> had, String about, long today) {
		Long last = had.get(MARK + about);
		return last != null && last == today;
	}

	private static void mark(ServerPlayer player, Villager v, String about, long today) {
		Recollections.bear(v, player, b -> {
			Map<String, Long> m = new HashMap<>(b.talks());
			m.put(MARK + about, today);
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
	}

	// ---- the talks ----------------------------------------------------------------------------------------------------

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			String about = t.get("about");
			if (about == null || !t.step.equals("start") || !(t.who instanceof Villager v)) {
				return null;
			}
			String tone = SharedHistory.toneNoGreed(v).key();
			Component name = Recollections.nameTo(player, v);
			String what = t.get("what");
			String set = KEY + about + ".";
			List<TalkThreads.Answer> answers = new ArrayList<>();
			Component words;
			switch (about) {
				case "nameday" -> {
					words = Component.translatable(set + tone + "." + v.getRandom().nextInt(2), name);
					answers.add(TalkThreads.Answer.of(set + "a.wish", x -> {
						McaCompat.hearts(v, player, WISH_HEARTS);
						McaCompat.cheer(v, 2);
						Bearings.move(v, player, 0, 0, 1);
						x.end(Component.translatable(set + "wish." + tone, name));
					}));
					ItemStack held = player.getMainHandItem();
					if (!held.isEmpty() && !held.has(net.minecraft.core.component.DataComponents.WEAPON) && !held.has(net.minecraft.core.component.DataComponents.TOOL)) {
						answers.add(TalkThreads.Answer.of(set + "a.give", x -> {
							ItemStack now = player.getMainHandItem();
							if (now.isEmpty()) {
								x.end(Component.translatable(set + "wish." + tone, name));
								return;
							}
							ItemStack gift = now.copyWithCount(1);
							Component thing = gift.getHoverName().copy();
							now.shrink(1);
							player.getInventory().setChanged();
							McaCompat.stow(v, gift.copy());
							player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
							player.level().playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.6F, 1.1F);
							McaCompat.hearts(v, player, NAMEDAY_HEARTS);
							// (what the present is to them, as any gift: the right kind is worth more, and it's found out)
							Likes.gifted(v, player, gift, NAMEDAY_HEARTS);
							McaCompat.cheer(v, 4);
							Bearings.move(v, player, 0, 0, 2);
							Chats.emote((ServerLevel)v.level(), v, Chats.Emote.CLAP);
							x.end(Component.translatable(set + "given." + tone, name, thing));
						}));
					}
					answers.add(TalkThreads.Answer.of(set + "a.plain", x -> x.end(Component.translatable(set + "plain." + tone, name))));
				}
				case "dream" -> {
					words = Component.translatable(set + what + "." + tone, name);
					answers.add(TalkThreads.Answer.of(set + "a.good", x -> {
						McaCompat.cheer(v, 2);
						Bearings.move(v, player, 0, 0, 1);
						x.end(Component.translatable(set + "good." + tone, name));
					}));
					answers.add(TalkThreads.Answer.of(set + "a.plain", x -> x.end(Component.translatable(set + "plain." + tone, name))));
					answers.add(TalkThreads.Answer.of(set + "a.dark", x -> {
						McaCompat.cheer(v, -2);
						Opinions.move(v, player, 1, 0);
						if (tone.equals("hard")) {
							Hails.nudge(v, player, 0.5F);
						}
						Chats.emote((ServerLevel)v.level(), v, tone.equals("soft") ? Chats.Emote.GASP : Chats.Emote.SHAKE);
						x.end(Component.translatable(set + "dark." + tone, name));
					}));
				}
				case "mood" -> {
					words = Component.translatable(set + what + "." + tone, name);
					boolean low = "mourning".equals(what) || "low".equals(what) || "rain_sour".equals(what);
					answers.add(TalkThreads.Answer.of(set + (low ? "a.comfort" : "a.glad"), x -> {
						McaCompat.cheer(v, low ? 2 : 1);
						Bearings.move(v, player, 0, 0, 1);
						x.end(Component.translatable(set + (low ? "comfort." : "glad.") + tone, name));
					}));
					answers.add(TalkThreads.Answer.of(set + "a.plain", x -> x.end(Component.translatable(set + "plain." + tone, name))));
				}
				case "want" -> {
					words = Component.translatable(set + what + "." + tone, name);
					answers.add(TalkThreads.Answer.of(set + "a.cheer", x -> {
						McaCompat.cheer(v, 2);
						McaCompat.hearts(v, player, 1);
						Bearings.move(v, player, 1, 0, 2);
						x.end(Component.translatable(set + "cheer." + tone, name));
					}));
					answers.add(TalkThreads.Answer.of(set + "a.plain", x -> x.end(Component.translatable(set + "plain." + tone, name))));
					answers.add(TalkThreads.Answer.of(set + "a.scoff", x -> {
						McaCompat.cheer(v, -2);
						Bearings.move(v, player, 0, 0, -2);
						Hails.nudge(v, player, 1.0F);
						x.end(Component.translatable(set + "scoff." + tone, name));
					}));
				}
				default -> {
					return null;
				}
			}
			return new TalkThreads.Step(words, List.of(), answers);
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public void walked(TalkThreads.Thread t, ServerPlayer player) {
			t.end(null);
		}
	}

	// ---- how it shows in the street -----------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel level = Factions.level(server);
		for (ServerPlayer player : level.players()) {
			if ((tick + player.getId()) % EVERY != 0 || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			show(level, player);
		}
	}

	private static void show(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		List<Villager> near = StreetFolk.near(level, player.position(), 10.0, player, v -> !v.isBaby());
		for (Villager v : near) {
			if (!v.getNavigation().isInProgress() || StreetFolk.held(v) || StreetFolk.guard(v)) {
				continue;
			}
			if (nameDay(level, v)) {
				// (a friend passing wishes them their day)
				for (Villager friend : near) {
					if (friend != v && friend.distanceTo(v) <= 4.0 && Neighbours.regard(friend, v) > 0
						&& StreetFolk.due("wish", friend.getUUID(), v.getUUID(), now, WISH_GAP)) {
						StreetFolk.face(friend, v, 40);
						Chats.say(level, friend, StreetFolk.line(KEY + "wish", friend), Chats.colour(level.getRandom()), Chats.Emote.GESTURE);
						Chats.emote(level, v, Chats.Emote.NOD);
						McaCompat.cheer(v, 1);
						return;
					}
				}
			}
			int mood = McaCompat.mood(v);
			if (Math.abs(mood) < MOOD_MARKED || v.getRandom().nextInt(4) != 0 || !StreetFolk.due("mood_show", v.getUUID(), null, now, SHOW_GAP)) {
				continue;
			}
			if (mood > 0) {
				// (whistling as they go: three notes of whatever's in their head)
				Chats.emote(level, v, Chats.Emote.HUM);
				int start = Math.floorMod(v.getUUID().hashCode(), 5);
				for (int i = 0; i < 3; i++) {
					float pitch = (float)Math.pow(2.0, (StreetScenes.TUNE[start + i] - 6) / 12.0);
					ErrandScenes.later(level, i * 6, () -> {
						if (v.isAlive()) {
							level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 0.25F, pitch);
						}
					});
				}
			} else {
				Chats.emote(level, v, Chats.Emote.LOOK_DOWN);
				StreetFolk.aloud(level, v, KEY + "sigh", StreetFolk.MILD);
			}
			return;
		}
	}
}
