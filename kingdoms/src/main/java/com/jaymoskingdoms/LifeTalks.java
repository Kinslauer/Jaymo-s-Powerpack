package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick b12 (2026-12-15), the rest of the first wave of conversations of their own ({@link TalkThreads}), each fed by
 * something real round them (b4) and said in their temper (b6), and each ending in something real (b3):
 * <ul>
 * <li><b>Lost</b>: they've lost a keepsake somewhere near. Say you'll look and it's out there on the ground, their name on it;
 * bring it back and they're overjoyed, and pay you for it.</li>
 * <li><b>Trouble</b>: what's wrong in their town ({@link TownTroubles}), how bad, and who in town is asking for help.</li>
 * <li><b>Festival</b>: the town's festival day: why it's kept, and a toast with them.</li>
 * <li><b>Want</b>: the one thing of their own they'd pay well for ({@link OwnWants}); hand them one if you have it.</li>
 * <li><b>News</b>: any word from the road? Tell them what you carry ({@link News#tell}).</li>
 * </ul>
 * Opened in place of small talk ({@link SmallTalk#open}) when there's something like this to say, the weightier first (b5), and
 * a lost thing also hails you of itself now and then. None repeats on the same day (b8), and a lost thing only once in a while.
 */
public final class LifeTalks {
	public static final String KIND = "life";
	static final int WEIGHT = 20, LOST_WEIGHT = 30;
	static final int LINES = 3;
	static final String KEY = "talk_thread.jaymoskingdoms.life.";
	/** A lost keepsake's mark (the owner's UUID); where it lies from them (blocks). */
	static final String LOST_TAG = "jk_lost_of";
	static final int LOST_MIN = 12, LOST_MAX = 32;
	/** How many days between lost things for one villager and player; the chance a lost thing hails you each look. */
	static final long LOST_EVERY_DAYS = 3;
	static final float LOST_HAIL = 0.02F;
	static final int LOOK_EVERY = 20 * 30;
	static final double LOOK_RANGE = 10.0;
	/** What finding it pays: copper bits' worth (thousandths), and hearts. */
	static final long FOUND_PAY = com.jaymoskingdoms.money.Money.worth(1) / 2;
	static final int FOUND_HEARTS = 3, WANT_HEARTS = 2, TOAST_HEARTS = 1;
	/** The keepsakes, and what each looks like. */
	static final String[] THINGS = { "ring", "locket", "comb", "whistle", "knife", "spoon" };
	static final Item[] LOOKS = { Items.GOLD_NUGGET, Items.AMETHYST_SHARD, Items.BONE, Items.STICK, Items.IRON_NUGGET, Items.IRON_NUGGET };
	/** Bearing marks: the day each kind was last had. */
	static final String MARK = "#life_";

	private LifeTalks() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
		ServerTickEvents.END_SERVER_TICK.register(LifeTalks::tick);
	}

	/** (From {@link SmallTalk#open}) Something weightier than small talk, started and put; whether it was. */
	static boolean open(ServerPlayer player, Villager v, Consumer<Component> first) {
		String about = about(player, v);
		if (about == null) {
			return false;
		}
		TalkThreads.Thread t = start(player, v, about, WEIGHT);
		if (t == null) {
			return false;
		}
		TalkThreads.put(t, player, first);
		return true;
	}

	private static TalkThreads.@Nullable Thread start(ServerPlayer player, Villager v, String about, int weight) {
		TalkThreads.Thread t = TalkThreads.start(KIND, v, player, weight);
		if (t == null) {
			return null;
		}
		t.data.put("about", about);
		if (about.equals("lost")) {
			t.data.put("thing", v.getRandom().nextInt(THINGS.length));
		}
		mark(player, v, about);
		return t;
	}

	/** What's on {@code v}'s mind worth a conversation with {@code player}, weightiest first, or null. */
	private static @Nullable String about(ServerPlayer player, Villager v) {
		if (!(v.level() instanceof ServerLevel level) || v.isBaby()) {
			return null;
		}
		long today = Deeds.today(level.getServer());
		Faction f = Factions.at(level.getServer(), level, v.blockPosition());
		List<String> topics = new ArrayList<>();
		if (f != null && !TownTroubles.of(level.getServer(), f.id()).isEmpty()) {
			topics.add("trouble");
		}
		if (lostDue(player, v, today)) {
			topics.add("lost");
		}
		if (f != null && Festivals.keeping(level, f)) {
			topics.add("festival");
		}
		topics.add("want");
		if (News.offered(player, v) && News.carries(player)) {
			topics.add("news");
		}
		for (String about : topics) {
			Long last = Recollections.bearingOf(v, player).talks().get(MARK + about);
			if (last != null && last == today) {
				continue;
			}
			if (about.equals("want") && v.getRandom().nextFloat() > 0.3F) {
				// (their want is brought up now and then, not every time)
				continue;
			}
			return about;
		}
		return null;
	}

	private static boolean lostDue(ServerPlayer player, Villager v, long today) {
		Long last = Recollections.bearingOf(v, player).talks().get(MARK + "lost");
		return (last == null || today - last >= LOST_EVERY_DAYS) && v.getRandom().nextFloat() < 0.25F;
	}

	private static void mark(ServerPlayer player, Villager v, String about) {
		long today = Deeds.today(player.level().getServer());
		Recollections.bear(v, player, b -> {
			Map<String, Long> m = new HashMap<>(b.talks());
			m.put(MARK + about, today);
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
	}

	/** A lost thing hails you of itself, now and then, when you pass someone in town. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		long today = Deeds.today(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive() || player.getRandom().nextFloat() >= LOST_HAIL) {
				continue;
			}
			for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(LOOK_RANGE),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && TalkThreads.of(v, player) == null && !Downed.isDowned(v)
					&& Recollections.rememberer(v) && Languages.understands(player, v) && !Introductions.wary(player, v))) {
				if (lostDue(player, v, today) && DownCauses.inTown(v)) {
					start(player, v, "lost", LOST_WEIGHT);
					break;
				}
			}
		}
	}

	// ---- the conversations --------------------------------------------------------------------------------------------

	private static String tone(TalkThreads.Thread t) {
		return SharedHistory.toneNoGreed(t.who).key();
	}

	private static Component line(TalkThreads.Thread t, ServerPlayer player, String set, Object... more) {
		Object[] args = new Object[more.length + 1];
		args[0] = Recollections.nameTo(player, t.who);
		System.arraycopy(more, 0, args, 1, more.length);
		return Component.translatable(KEY + set + "." + t.who.getRandom().nextInt(LINES), args);
	}

	private static TalkThreads.Answer answer(String key, Consumer<TalkThreads.Thread> then) {
		return TalkThreads.Answer.of(KEY + "a." + key, then);
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			String about = t.get("about");
			if (about == null || !(t.who instanceof Villager v) || !(v.level() instanceof ServerLevel level)) {
				return null;
			}
			return switch (about) {
				case "lost" -> lost(t, player, level);
				case "trouble" -> trouble(t, player, level);
				case "festival" -> festival(t, player);
				case "want" -> want(t, player, v);
				case "news" -> news(t, player, level, v);
				default -> null;
			};
		}

		@Override
		public boolean coldWhenWalked(TalkThreads.Thread t) {
			return false;
		}

		@Override
		public void walked(TalkThreads.Thread t, ServerPlayer player) {
			// (only a lost thing you said you'd look for is kept; the rest is said another day)
			if (!"lost".equals(t.get("about"))) {
				t.end(null);
			}
		}
	}

	// ---- lost ---------------------------------------------------------------------------------------------------------

	private static String thing(TalkThreads.Thread t) {
		Integer i = t.get("thing");
		return THINGS[i == null ? 0 : i];
	}

	private static Component thingName(TalkThreads.Thread t) {
		return Component.translatable(KEY + "lost.thing." + thing(t), CharacterNames.nameOf(t.who));
	}

	private static TalkThreads.@Nullable Step lost(TalkThreads.Thread t, ServerPlayer player, ServerLevel level) {
		String tone = tone(t);
		Component what = thingName(t);
		return switch (t.step) {
			case "start" -> TalkThreads.Step.of(line(t, player, "lost.open." + thing(t)),
				answer("lost.look", x -> look(x, player, level, tone)),
				answer("lost.where", x -> x.go("where")),
				answer("lost.luck", x -> x.end(line(x, player, "lost.luck." + tone))));
			case "where" -> TalkThreads.Step.of(line(t, player, "lost.where." + tone),
				answer("lost.look", x -> look(x, player, level, tone)),
				answer("lost.luck", x -> x.end(line(x, player, "lost.luck." + tone))));
			case "found" -> TalkThreads.Step.of(line(t, player, "lost.found." + tone, what),
				answer("lost.give", x -> {
					if (!takeFrom(player, x)) {
						x.end(line(x, player, "lost.gone." + tone));
						return;
					}
					com.jaymoskingdoms.money.Money.pay(player, Factions.at(level.getServer(), level, x.who.blockPosition()), FOUND_PAY);
					McaCompat.hearts(x.who, player, FOUND_HEARTS);
					Bearings.move(x.who, player, 2, 1, 2);
					level.playSound(null, x.who.getX(), x.who.getY(), x.who.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.0F);
					x.end(line(x, player, "lost.thanks." + tone));
				}),
				answer("lost.no_pay", x -> {
					if (!takeFrom(player, x)) {
						x.end(line(x, player, "lost.gone." + tone));
						return;
					}
					McaCompat.hearts(x.who, player, FOUND_HEARTS + 1);
					Bearings.move(x.who, player, 2, 2, 3);
					x.end(line(x, player, "lost.thanks_free." + tone));
				}));
			default -> null;
		};
	}

	/** You'll look: it's out there now, on the ground, waiting; they bring it up when you have it on you. */
	private static void look(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, String tone) {
		BlockPos at = Moments.open(level, t.who.blockPosition(), LOST_MIN, LOST_MAX, 0);
		if (at == null) {
			t.end(line(t, player, "lost.luck." + tone));
			return;
		}
		ItemStack keepsake = new ItemStack(LOOKS[t.get("thing") == null ? 0 : (Integer)t.get("thing")]);
		keepsake.set(DataComponents.CUSTOM_NAME, thingName(t));
		String owner = t.who.getUUID().toString();
		CustomData.update(DataComponents.CUSTOM_DATA, keepsake, tag -> tag.putString(LOST_TAG, owner));
		ItemEntity item = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, keepsake);
		item.setUnlimitedLifetime();
		item.setDeltaMovement(0, 0, 0);
		level.addFreshEntity(item);
		t.after(() -> {
			if (item.isAlive()) {
				item.discard();
			}
		});
		Bearings.move(t.who, player, 1, 0, 1);
		t.await("found", line(t, player, "lost.thank_you." + tone), () -> carries(player, owner));
	}

	private static boolean carries(ServerPlayer player, String owner) {
		return slot(player, owner) >= 0;
	}

	private static int slot(ServerPlayer player, String owner) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			CustomData data = s.get(DataComponents.CUSTOM_DATA);
			if (data != null && owner.equals(data.copyTag().getStringOr(LOST_TAG, ""))) {
				return i;
			}
		}
		return -1;
	}

	private static boolean takeFrom(ServerPlayer player, TalkThreads.Thread t) {
		int slot = slot(player, t.who.getUUID().toString());
		if (slot < 0) {
			return false;
		}
		player.getInventory().removeItem(slot, 1);
		player.getInventory().setChanged();
		return true;
	}

	// ---- trouble ------------------------------------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step trouble(TalkThreads.Thread t, ServerPlayer player, ServerLevel level) {
		Faction f = Factions.at(level.getServer(), level, t.who.blockPosition());
		List<String> troubles = f == null ? List.of() : TownTroubles.of(level.getServer(), f.id());
		if (troubles.isEmpty()) {
			return null;
		}
		String kind = troubles.getFirst();
		String tone = tone(t);
		if (t.step.startsWith(TroubleTalk.PREFIX)) {
			// (Andy's pick t1) what needs doing, and it's yours
			return TroubleTalk.step(t, player, x -> line(x, player, "trouble.hope." + tone));
		}
		// (the trouble's sides: the rival town of a feud or a war, or bad blood's two households)
		String[] sides = TownTroubles.parties(level.getServer(), f.id(), kind);
		String one = sides.length > 0 ? sides[0] : "", two = sides.length > 1 ? sides[1] : "";
		return switch (t.step) {
			case "start" -> TalkThreads.Step.of(line(t, player, "trouble." + kind, f.name(), one, two),
				answer("trouble.help", x -> help(x, player, f, tone)),
				answer("trouble.how", x -> x.go("how")),
				answer("trouble.not_mine", x -> {
					Bearings.move(x.who, player, -1, 0, -1);
					x.end(line(x, player, "trouble.not_mine." + tone));
				}));
			case "how" -> TalkThreads.Step.of(line(t, player, "trouble.how." + kind, f.name(), one, two),
				answer("trouble.help", x -> help(x, player, f, tone)),
				answer("trouble.hope", x -> {
					Bearings.move(x.who, player, 0, 0, 1);
					x.end(line(x, player, "trouble.hope." + tone));
				}));
			default -> null;
		};
	}

	/** You'll help: they've something for you to do about it ({@link TroubleTalk}), or, if there's nothing to give, thanks. */
	private static void help(TalkThreads.Thread t, ServerPlayer player, Faction f, String tone) {
		Bearings.move(t.who, player, 1, 1, 1);
		if (!TroubleTalk.begin(t, player)) {
			t.end(line(t, player, "trouble.help." + tone, f.name()));
		}
	}

	// ---- festival -----------------------------------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step festival(TalkThreads.Thread t, ServerPlayer player) {
		String tone = tone(t);
		return switch (t.step) {
			case "start" -> TalkThreads.Step.of(line(t, player, "festival.open." + tone),
				answer("festival.toast", x -> toast(x, player, tone)),
				answer("festival.why", x -> x.go("why")),
				answer("festival.pass", x -> x.end(line(x, player, "festival.pass." + tone))));
			case "why" -> TalkThreads.Step.of(line(t, player, "festival.why"),
				answer("festival.toast", x -> toast(x, player, tone)),
				answer("festival.pass", x -> x.end(line(x, player, "festival.pass." + tone))));
			default -> null;
		};
	}

	private static void toast(TalkThreads.Thread t, ServerPlayer player, String tone) {
		McaCompat.hearts(t.who, player, TOAST_HEARTS);
		Bearings.move(t.who, player, 0, 0, 2);
		player.level().playSound(null, t.who.getX(), t.who.getY(), t.who.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.7F, 1.1F);
		t.end(line(t, player, "festival.toasted." + tone));
	}

	// ---- want ---------------------------------------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step want(TalkThreads.Thread t, ServerPlayer player, Villager v) {
		OwnWants.Want want = OwnWants.of(v);
		Component name = new ItemStack(want.item()).getHoverName();
		String tone = tone(t);
		List<TalkThreads.Answer> answers = new ArrayList<>();
		int slot = player.getInventory().findSlotMatchingItem(new ItemStack(want.item()));
		if (slot >= 0) {
			answers.add(TalkThreads.Answer.of(KEY + "a.want.give", x -> {
				int at = player.getInventory().findSlotMatchingItem(new ItemStack(want.item()));
				if (at < 0) {
					x.end(line(x, player, "want.none." + tone));
					return;
				}
				player.getInventory().removeItem(at, 1);
				player.getInventory().setChanged();
				McaCompat.hearts(x.who, player, WANT_HEARTS);
				Bearings.move(x.who, player, 1, 0, 3);
				x.end(line(x, player, "want.given." + tone, name));
			}, name));
		}
		answers.add(answer("want.why", x -> x.end(line(x, player, "want.why." + tone, name))));
		answers.add(answer("want.look", x -> {
			Bearings.move(x.who, player, 0, 0, 1);
			x.end(line(x, player, "want.look." + tone, name));
		}));
		return t.step.equals("start") ? new TalkThreads.Step(line(t, player, "want.open." + tone, name), List.of(), answers) : null;
	}

	// ---- news ---------------------------------------------------------------------------------------------------------

	private static TalkThreads.@Nullable Step news(TalkThreads.Thread t, ServerPlayer player, ServerLevel level, Villager v) {
		String tone = tone(t);
		return t.step.equals("start") ? TalkThreads.Step.of(line(t, player, "news.open." + tone),
			answer("news.tell", x -> {
				x.end(null);
				News.tell(level, player, v);
			}),
			answer("news.none", x -> x.end(line(x, player, "news.none." + tone)))) : null;
	}
}
