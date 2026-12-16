package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy's picks t1, t2 and t5 (2026-12-16): say you'll help with a town's trouble in talk ({@link LifeTalks}, or the
 * rescue talk's pointer to the town, {@link RescueTalk}) and they give you something to do there and then, from the
 * trouble's own asks ({@link TownTroubles}).
 * <ul>
 * <li>The fighting ask comes first (hunt the raiders, their chief, the rearguard and its officer, bring back the one
 * carried off, a beating for the other house); "Something else?" shows the rest, up to three.</li>
 * <li>If someone in town is already asking it (their gold mark), they send you to that person (which way they are), and
 * that person's mark glows for you a while ({@link QuestNet.Point}). An ask that's one person's own (a household head's
 * grudge) is theirs to give: they're sent for too.</li>
 * <li>Otherwise it's theirs to give, and it's your quest at once.</li>
 * </ul>
 * Its steps are {@link #ASK} and {@link #ELSE} in whichever talk it's part of; that talk's script hands them here.
 */
final class TroubleTalk {
	static final String PREFIX = "t_", ASK = "t_ask", ELSE = "t_else";
	static final String KEY = "talk_thread.jaymoskingdoms.trouble.";
	static final int LINES = 3;
	/** How many other asks "Something else?" shows; how long a pointed-to asker's mark glows (ticks). */
	static final int MORE = 3, GLOW_TICKS = 20 * 60;

	private TroubleTalk() {
	}

	/** {@code t} goes on to the asks of the worst trouble where its speaker stands. False if there are none to give. */
	static boolean begin(TalkThreads.Thread t, ServerPlayer player) {
		if (!(t.who.level() instanceof ServerLevel level)) {
			return false;
		}
		Faction f = Factions.at(level.getServer(), level, t.who.blockPosition());
		if (f == null) {
			return false;
		}
		for (String kind : TownTroubles.of(level.getServer(), f.id())) {
			List<TownTroubles.Ask> asks = TownTroubles.asks(level, f, kind);
			if (asks.isEmpty()) {
				continue;
			}
			// (t1: the fight first, then the rest)
			List<String> order = new ArrayList<>();
			for (TownTroubles.Ask a : asks) {
				if (a.fight() && !order.contains(a.template())) {
					order.add(a.template());
				}
			}
			for (TownTroubles.Ask a : asks) {
				if (!order.contains(a.template())) {
					order.add(a.template());
				}
			}
			t.data.put("t_kind", kind);
			t.data.put("t_town", f.id());
			t.data.put("t_asks", order);
			t.go(ASK);
			return true;
		}
		return false;
	}

	/** The step {@code t} is on, if it's one of these. {@code bye} is their line for "not now". */
	static TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player, Function<TalkThreads.Thread, Component> bye) {
		List<String> asks = t.get("t_asks");
		String kind = t.get("t_kind");
		if (asks == null || kind == null || asks.isEmpty()) {
			return null;
		}
		String tone = SharedHistory.toneNoGreed(t.who).key();
		if (t.step.equals(ASK)) {
			String first = asks.getFirst();
			List<TalkThreads.Answer> answers = new ArrayList<>();
			answers.add(TalkThreads.Answer.of(KEY + "a.take", x -> give(x, player, first)));
			if (asks.size() > 1) {
				answers.add(TalkThreads.Answer.of(KEY + "a.else", x -> x.go(ELSE)));
			}
			answers.add(TalkThreads.Answer.of(KEY + "a.later", x -> x.end(bye.apply(x))));
			return TalkThreads.Step.of(line(t, player, "ask." + name(first)), answers.toArray(TalkThreads.Answer[]::new));
		}
		if (t.step.equals(ELSE)) {
			List<TalkThreads.Answer> answers = new ArrayList<>();
			for (String other : asks.subList(1, Math.min(asks.size(), MORE + 1))) {
				answers.add(TalkThreads.Answer.of(KEY + "pick." + name(other), x -> give(x, player, other)));
			}
			answers.add(TalkThreads.Answer.of(KEY + "a.later", x -> x.end(bye.apply(x))));
			return TalkThreads.Step.of(line(t, player, "else." + tone), answers.toArray(TalkThreads.Answer[]::new));
		}
		return null;
	}

	/** What an ask's words are kept under: {@code <kind>.<what>} ({@code raid.chief}, {@code bad_blood.beating}). */
	static String name(String template) {
		if (template.startsWith("trouble.")) {
			return template.substring("trouble.".length());
		}
		return template.startsWith("grudge.beat") ? TownTroubles.BAD_BLOOD + ".beating" : template;
	}

	/** A line of theirs, with the town's name, and the trouble's sides (a rival town, or two households' heads). */
	private static Component line(TalkThreads.Thread t, ServerPlayer player, String set) {
		Object[] args = {Recollections.nameTo(player, t.who), "", "", ""};
		Integer town = t.get("t_town");
		String kind = t.get("t_kind");
		if (town != null && kind != null) {
			Faction f = Factions.get(player.level().getServer(), town);
			args[1] = f == null ? "" : f.name();
			String[] sides = TownTroubles.parties(player.level().getServer(), town, kind);
			for (int i = 0; i < sides.length && i < 2; i++) {
				args[2 + i] = sides[i];
			}
		}
		return Component.translatable(KEY + set + "." + t.who.getRandom().nextInt(LINES), args);
	}

	/** {@code player} will take on {@code template}: from them, or from whoever's asking it (t2). */
	private static void give(TalkThreads.Thread t, ServerPlayer player, String template) {
		String kind = t.get("t_kind");
		Integer town = t.get("t_town");
		if (kind == null || town == null || !(t.who.level() instanceof ServerLevel level)) {
			t.end(null);
			return;
		}
		String tone = SharedHistory.toneNoGreed(t.who).key();
		Faction f = Factions.get(level.getServer(), town);
		TownTroubles.Ask ask = null;
		if (f != null) {
			for (TownTroubles.Ask a : TownTroubles.asks(level, f, kind)) {
				if (a.template().equals(template)) {
					ask = a;
					break;
				}
			}
		}
		if (f == null || ask == null) {
			// (it's been seen to, or there's nobody left to ask it of)
			t.end(line(t, player, "gone." + tone));
			return;
		}
		Bearings.move(t.who, player, 1, 1, 1);
		LivingEntity asker = TownTroubles.offering(level, f, kind, template);
		if (asker == null && ask.by() != null && !ask.by().equals(t.who.getUUID())) {
			// (it's someone's own to ask: they're asked to, and you're sent to them)
			if (level.getEntity(ask.by()) instanceof Villager own && own.isAlive()) {
				Quest q = ask.make().apply(giver(own, f));
				if (q != null) {
					Quests.offerNow(level, own, q);
					TownTroubles.asking(level, f, kind, own);
					asker = own;
				}
			}
			if (asker == null) {
				t.end(line(t, player, "gone." + tone));
				return;
			}
		}
		if (asker != null && asker != t.who) {
			point(t, player, asker);
			return;
		}
		Quest q = asker == t.who ? Quests.offer(t.who) : ask.make().apply(giver(t.who, f));
		if (q == null) {
			t.end(line(t, player, "gone." + tone));
			return;
		}
		if (asker != t.who) {
			Quests.offerNow(level, t.who, q);
			TownTroubles.asking(level, f, kind, t.who);
		}
		Quests.acceptQuietly(level, player, t.who, q.id());
		boolean taken = Quests.quest(player, q.id()) != null;
		t.end(line(t, player, (taken ? "given." : "full.") + tone));
	}

	private static Quest.Giver giver(LivingEntity v, Faction f) {
		return new Quest.Giver(v.getUUID(), v.getName().getString(), f.id(), false, QuestBoard.job(v));
	}

	/** (t2) They send you to {@code asker}, which way they are from here, and {@code asker}'s mark glows for you. */
	private static void point(TalkThreads.Thread t, ServerPlayer player, LivingEntity asker) {
		double dx = asker.getX() - t.who.getX(), dz = asker.getZ() - t.who.getZ();
		String way = dx * dx + dz * dz < 12.0 * 12.0 ? "here" : compass(dx, dz);
		Component where = Component.translatable(KEY + "way." + way);
		Object[] args = {Recollections.nameTo(player, t.who), asker.getDisplayName(), where};
		ServerPlayNetworking.send(player, new QuestNet.Point(asker.getUUID(), GLOW_TICKS));
		t.end(Component.translatable(KEY + "point." + t.who.getRandom().nextInt(LINES), args));
	}

	/** The way {@code (dx, dz)} points, as one of eight: north, northeast, ... (north is -z). */
	static String compass(double dx, double dz) {
		String[] ways = {"south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast"};
		double deg = Math.toDegrees(Math.atan2(-dx, dz));
		int i = (int)Math.floorMod(Math.round(deg / 45.0), 8);
		return ways[i];
	}
}
