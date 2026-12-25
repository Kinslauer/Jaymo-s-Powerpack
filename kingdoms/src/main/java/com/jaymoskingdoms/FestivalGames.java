package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Games on a festival day (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior"; festivals were on his
 * list). {@link Festivals} already has the dancing, the feast, the toasts, the music and the fireworks; this adds the two
 * things a fair has that you can take part in:
 * <ul>
 * <li><b>The footrace</b>: once in the afternoon, with a player at the square, someone calls a race: to a post some way
 * off and back. A handful of townsfolk toe the line. Stand on it with them when "Go!" is called and you're in: round the
 * post (a bell tells you you've turned it) and back first, and the purse is yours, with the town's good opinion; run and
 * lose and you're thanked for the sport. The crowd claps the runners home either way.</li>
 * <li><b>The raffle</b>: through the day people sell you a ticket in passing talk ({@link SmallTalk#open}), up to
 * {@link #MOST_TICKETS}. It's drawn at dusk at the square: be there to win the pot (every ticket sold, and the town's own
 * stake); a winner who isn't there loses it to the next ticket drawn.</li>
 * </ul>
 * Cost: a festival day's realms with players are looked at every {@link #THINK} ticks; a race steps every {@link #STEP}
 * ticks for under a minute. Tickets aren't kept over a restart (the day's raffle is simply not drawn).
 */
public final class FestivalGames {
	public static final String KIND = "festival_game";
	static final String KEY = "festival_game.jaymoskingdoms.";
	static final String MARK = "#raffle";
	static final int THINK = 100, STEP = 5;
	static final long RACE_FROM = 6500L, RACE_TO = 10500L, DRAW_FROM = 11500L;
	static final double SQUARE = 40.0, COURSE = 26.0, LINE_REACH = 3.5, POST_REACH = 3.0;
	static final int RUNNERS = 4, CALL_TICKS = 20 * 10, READY_TICKS = 20 * 13, RUN_TICKS = 20 * 50;
	static final long PURSE = com.jaymoskingdoms.money.Money.worth(5), TICKET = com.jaymoskingdoms.money.Money.worth(1);
	static final int MOST_TICKETS = 3, TOWN_TICKETS = 10, WIN_REPUTATION = 3;

	private static final class Race {
		final int faction;
		final Villager starter;
		final List<Villager> runners = new ArrayList<>();
		final Map<Villager, Float> pace = new HashMap<>();
		/** 0 out, 1 back, 2 home. */
		final Map<UUID, Integer> leg = new HashMap<>();
		final Set<UUID> players = new HashSet<>();
		final BlockPos line, post;
		final long started;
		boolean ready, off;
		@Nullable UUID winner;
		boolean playerWon;
		long over = -1L;

		Race(int faction, Villager starter, BlockPos line, BlockPos post, long now) {
			this.faction = faction;
			this.starter = starter;
			this.line = line;
			this.post = post;
			this.started = now;
		}
	}

	private static final List<Race> RACES = new ArrayList<>();
	/** Realm → the day its race was run, and the day its raffle was drawn. */
	private static final Map<Integer, Long> RACED = new HashMap<>(), DRAWN = new HashMap<>();
	/** Realm → who holds how many tickets today. */
	private static final Map<Integer, Map<UUID, Integer>> TICKETS = new HashMap<>();
	private static final Map<Integer, Long> TICKET_DAY = new HashMap<>();

	private FestivalGames() {
	}

	static void register() {
		TalkThreads.script(KIND, new Script());
		ServerTickEvents.END_SERVER_TICK.register(FestivalGames::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RACES.clear();
			RACED.clear();
			DRAWN.clear();
			TICKETS.clear();
			TICKET_DAY.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		int tick = server.getTickCount();
		if (tick % THINK == 0) {
			think(level);
		}
		if (RACES.isEmpty() || tick % STEP != 0) {
			return;
		}
		long now = level.getGameTime();
		for (Iterator<Race> it = RACES.iterator(); it.hasNext();) {
			Race r = it.next();
			if (step(level, r, now)) {
				for (Villager v : r.runners) {
					StreetFolk.release(v);
				}
				StreetFolk.release(r.starter);
				it.remove();
			}
		}
	}

	private static void think(ServerLevel level) {
		long time = level.getOverworldClockTime() % 24000L;
		long day = Festivals.day(level);
		long now = level.getGameTime();
		Set<Integer> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Faction f = StreetFolk.town(level, player.blockPosition());
			if (f == null || !seen.add(f.id()) || !Festivals.keeping(level, f) || !player.blockPosition().closerThan(f.seat(), SQUARE)) {
				continue;
			}
			if (time >= RACE_FROM && time <= RACE_TO && !Long.valueOf(day).equals(RACED.get(f.id())) && RACES.isEmpty() && !level.isRaining()) {
				if (call(level, f, now)) {
					RACED.put(f.id(), day);
				}
			}
			if (time >= DRAW_FROM && !Long.valueOf(day).equals(DRAWN.get(f.id())) && Long.valueOf(day).equals(TICKET_DAY.get(f.id()))) {
				DRAWN.put(f.id(), day);
				draw(level, f);
			}
		}
	}

	// ---- the footrace -------------------------------------------------------------------------------------------------

	/** A race is called at {@code f}'s square, when there's a course and the people for it; whether it was. */
	static boolean call(ServerLevel level, Faction f, long now) {
		RandomSource random = level.getRandom();
		BlockPos seat = f.seat();
		BlockPos line = Construction.standable(level, seat.offset(3, 0, 0), 3);
		if (line == null) {
			return false;
		}
		BlockPos post = null;
		int turn = random.nextInt(8);
		for (int i = 0; i < 8 && post == null; i++) {
			double angle = (turn + i) * Math.PI / 4.0;
			BlockPos at = Construction.standable(level, line.offset((int)Math.round(Math.cos(angle) * COURSE), 0, (int)Math.round(Math.sin(angle) * COURSE)), 4);
			if (at != null && Math.abs(at.getY() - line.getY()) <= 5 && level.getFluidState(at).isEmpty() && level.canSeeSky(at.above())) {
				post = at;
			}
		}
		if (post == null) {
			return false;
		}
		List<Villager> folk = StreetFolk.near(level, Vec3.atCenterOf(seat), 30.0, null, v -> !v.isBaby() && !StreetFolk.guard(v) && !GroundSeats.sitting(v)
			&& !StreetFolk.held(v) && !StreetScenes.in(v) && (Festivals.going(v) || StreetFolk.free(v, null)));
		if (folk.size() < 3) {
			return false;
		}
		// (whoever is dutiful or proud enough calls it; the rest run)
		Villager starter = folk.getFirst();
		for (Villager v : folk) {
			Temperaments.Temperament t = Temperaments.of(v);
			if (t == Temperaments.Temperament.DUTIFUL || t == Temperaments.Temperament.PROUD || t == Temperaments.Temperament.CHEERFUL) {
				starter = v;
				break;
			}
		}
		Race r = new Race(f.id(), starter, line, post, now);
		for (Villager v : folk) {
			Temperaments.Temperament t = Temperaments.of(v);
			if (v == starter || r.runners.size() >= RUNNERS || t == Temperaments.Temperament.GLOOMY || t == Temperaments.Temperament.TIMID) {
				continue;
			}
			r.runners.add(v);
			// (each runs at their own best: the brave and the hot-headed a little faster)
			float pace = 0.78F + random.nextFloat() * 0.2F + (t == Temperaments.Temperament.BRAVE || t == Temperaments.Temperament.HOTHEADED ? 0.05F : 0.0F);
			r.pace.put(v, pace);
		}
		if (r.runners.size() < 2) {
			return false;
		}
		RACES.add(r);
		int hold = READY_TICKS + RUN_TICKS + 200;
		Festivals.excuse(starter);
		StreetFolk.hold(starter, hold);
		StreetFolk.walk(starter, line.offset(0, 0, -3), 0.6F, 0);
		int lane = 0;
		for (Villager v : r.runners) {
			Festivals.excuse(v);
			StreetFolk.hold(v, hold);
			StreetFolk.walk(v, line.offset(0, 0, lane++ - 1), 0.6F, 0);
		}
		Chats.say(level, starter, StreetFolk.line(KEY + "race.call", starter), Chats.colour(random), Chats.Emote.CLAP);
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(line, SQUARE) && !Hails.foe(starter, p)) {
				Speech.sayTo(level, starter, p, StreetFolk.line(KEY + "race.ask", starter, Recollections.nameTo(p, starter)), Speech.GOLD);
			}
		}
		return true;
	}

	static boolean racing() {
		return !RACES.isEmpty();
	}

	/** One step of {@code r}; true once it's over. */
	private static boolean step(ServerLevel level, Race r, long now) {
		Villager starter = r.starter;
		if (!starter.isAlive() || starter.level() != level || level.getNearestPlayer(starter, 64.0) == null) {
			return true;
		}
		long into = now - r.started;
		if (r.over >= 0) {
			return now >= r.over;
		}
		if (!r.ready && into >= CALL_TICKS) {
			r.ready = true;
			StreetFolk.stop(starter);
			StreetFolk.face(starter, r.post, 100);
			Chats.say(level, starter, StreetFolk.line(KEY + "race.ready", starter), Speech.GOLD, Chats.Emote.LIFT);
			for (Villager v : r.runners) {
				StreetFolk.face(v, r.post, 100);
			}
			return false;
		}
		if (!r.off && into >= READY_TICKS) {
			r.off = true;
			Speech.urgent(level, starter, Component.translatable(KEY + "race.go"), Speech.GOLD, 24.0, CutTalks.Cause.OTHER);
			Chats.emote(level, starter, Chats.Emote.POINT);
			level.playSound(null, r.line, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 1.0F);
			for (Villager v : r.runners) {
				r.leg.put(v.getUUID(), 0);
				StreetFolk.walk(v, r.post, r.pace.get(v), 1);
			}
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator() && p.isAlive() && !p.isPassenger() && p.blockPosition().closerThan(r.line, LINE_REACH)) {
					r.players.add(p.getUUID());
					r.leg.put(p.getUUID(), 0);
				}
			}
			return false;
		}
		if (!r.off) {
			return false;
		}
		// (the runners)
		for (Villager v : r.runners) {
			int leg = r.leg.getOrDefault(v.getUUID(), 2);
			if (leg == 2 || !v.isAlive()) {
				continue;
			}
			BlockPos to = leg == 0 ? r.post : r.line;
			if (v.blockPosition().closerThan(to, leg == 0 ? POST_REACH : 2.2)) {
				r.leg.put(v.getUUID(), leg + 1);
				if (leg == 0) {
					StreetFolk.walk(v, r.line, r.pace.get(v), 1);
				} else {
					home(level, r, v.getUUID(), false, now);
				}
			} else if (into % 20 == 0) {
				StreetFolk.walk(v, to, r.pace.get(v), 1);
			}
		}
		for (UUID id : r.players) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			int leg = r.leg.getOrDefault(id, 2);
			if (p == null || leg == 2 || p.level() != level) {
				continue;
			}
			if (p.isPassenger() || p.isFallFlying() || p.getAbilities().flying) {
				// (on your own two feet, or not at all)
				r.leg.put(id, 2);
				continue;
			}
			if (leg == 0 && p.blockPosition().closerThan(r.post, POST_REACH)) {
				r.leg.put(id, 1);
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_BELL, SoundSource.NEUTRAL,
					p.getX(), p.getY(), p.getZ(), 1.0F, 1.6F, level.getRandom().nextLong()));
			} else if (leg == 1 && p.blockPosition().closerThan(r.line, 2.5)) {
				r.leg.put(id, 2);
				home(level, r, id, true, now);
			}
		}
		// (the crowd)
		if (into % 40 == 0) {
			for (Villager v : StreetFolk.near(level, Vec3.atCenterOf(r.line), 14.0, null, v -> !r.runners.contains(v))) {
				if (v.getRandom().nextInt(3) == 0) {
					StreetFolk.face(v, r.post, 40);
					Chats.emote(level, v, Chats.Emote.CLAP);
				}
			}
		}
		if (into >= READY_TICKS + RUN_TICKS) {
			if (r.winner == null) {
				Chats.say(level, starter, StreetFolk.line(KEY + "race.none", starter), Speech.GOLD, Chats.Emote.SHAKE);
			}
			return true;
		}
		return false;
	}

	/** {@code id} is home: the first home wins it. */
	private static void home(ServerLevel level, Race r, UUID id, boolean player, long now) {
		if (r.winner != null) {
			return;
		}
		r.winner = id;
		r.playerWon = player;
		// (the rest are given a few seconds to come in)
		r.over = now + 20L * 8;
		Villager starter = r.starter;
		Faction f = Factions.get(level.getServer(), r.faction);
		Chats.emote(level, starter, Chats.Emote.CLAP);
		level.playSound(null, r.line, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 1.3F);
		List<Villager> crowd = StreetFolk.near(level, Vec3.atCenterOf(r.line), 14.0, null, v -> true);
		for (Villager v : crowd) {
			Chats.emote(level, v, Chats.Emote.CLAP);
		}
		if (player) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p == null) {
				return;
			}
			Speech.sayTo(level, starter, p, StreetFolk.line(KEY + "race.won.you", starter, Recollections.nameTo(p, starter),
				com.jaymoskingdoms.money.Money.text(f, PURSE)), Speech.GOLD);
			com.jaymoskingdoms.money.Money.pay(p, f, PURSE);
			if (f != null) {
				Reputation.change(p, f, WIN_REPUTATION);
			}
			int thought = 0;
			for (Villager v : crowd) {
				if (thought++ < 6) {
					Bearings.move(v, p, 0, 1, 0);
				}
			}
			return;
		}
		Villager won = null;
		for (Villager v : r.runners) {
			if (v.getUUID().equals(id)) {
				won = v;
			}
		}
		if (won == null) {
			return;
		}
		Chats.emote(level, won, Chats.Emote.LAUGH);
		McaCompat.cheer(won, 3);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.blockPosition().closerThan(r.line, 24.0)) {
				continue;
			}
			boolean ran = r.players.contains(p.getUUID());
			Speech.sayTo(level, starter, p, StreetFolk.line(KEY + (ran ? "race.lost.you" : "race.won"), starter, Introductions.called(p, won),
				Recollections.nameTo(p, starter)), Speech.GOLD);
		}
	}

	// ---- the raffle ---------------------------------------------------------------------------------------------------

	static int tickets(int faction, UUID player) {
		return TICKETS.getOrDefault(faction, Map.of()).getOrDefault(player, 0);
	}

	/** (From {@link SmallTalk#open}) On a festival day, a ticket offered in passing; whether the talk was started and put. */
	static boolean open(ServerPlayer player, Villager v, Consumer<Component> first) {
		if (!(v.level() instanceof ServerLevel level) || v.isBaby() || StreetFolk.guard(v)) {
			return false;
		}
		Faction f = StreetFolk.town(level, v.blockPosition());
		long time = level.getOverworldClockTime() % 24000L;
		if (f == null || !Festivals.keeping(level, f) || time >= DRAW_FROM || v.getRandom().nextBoolean()) {
			return false;
		}
		long day = Festivals.day(level);
		if (!Long.valueOf(day).equals(TICKET_DAY.get(f.id()))) {
			TICKET_DAY.put(f.id(), day);
			TICKETS.remove(f.id());
		}
		Long asked = Recollections.bearingOf(v, player).talks().get(MARK);
		if (tickets(f.id(), player.getUUID()) >= MOST_TICKETS || asked != null && asked == day) {
			return false;
		}
		TalkThreads.Thread t = TalkThreads.start(KIND, v, player, InnerLives.WEIGHT);
		if (t == null) {
			return false;
		}
		t.data.put("faction", f.id());
		Recollections.bear(v, player, b -> {
			Map<String, Long> m = new HashMap<>(b.talks());
			m.put(MARK, day);
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
		TalkThreads.put(t, player, first);
		return true;
	}

	private static final class Script implements TalkThreads.Script {
		@Override
		public TalkThreads.@Nullable Step step(TalkThreads.Thread t, ServerPlayer player) {
			Integer faction = t.get("faction");
			if (faction == null || !t.step.equals("start")) {
				return null;
			}
			Faction f = Factions.get(player.level().getServer(), faction);
			String tone = SharedHistory.toneNoGreed(t.who).key();
			Component name = Recollections.nameTo(player, t.who);
			Component price = com.jaymoskingdoms.money.Money.text(f, TICKET);
			return TalkThreads.Step.of(Component.translatable(KEY + "raffle.offer." + tone, name, price),
				TalkThreads.Answer.of(KEY + "raffle.a.buy", x -> {
					if (!com.jaymoskingdoms.money.Money.charge(player, f, TICKET)) {
						x.end(Component.translatable(KEY + "raffle.poor." + tone, name));
						return;
					}
					TICKETS.computeIfAbsent(faction, k -> new HashMap<>()).merge(player.getUUID(), 1, Integer::sum);
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7F, 1.2F);
					x.end(Component.translatable(KEY + "raffle.bought." + tone, name));
				}),
				TalkThreads.Answer.of(KEY + "raffle.a.no", x -> x.end(Component.translatable(KEY + "raffle.no." + tone, name))));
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

	/** Dusk: the raffle is drawn at the square. A ticket-holder there can win it; one who isn't loses it to the next drawn. */
	static void draw(ServerLevel level, Faction f) {
		Map<UUID, Integer> held = TICKETS.remove(f.id());
		if (held == null || held.isEmpty()) {
			return;
		}
		Villager caller = null;
		for (Villager v : StreetFolk.near(level, Vec3.atCenterOf(f.seat()), 24.0, null, v -> !v.isBaby())) {
			caller = v;
			if (!StreetFolk.guard(v)) {
				break;
			}
		}
		if (caller == null) {
			return;
		}
		int sold = 0;
		for (int n : held.values()) {
			sold += n;
		}
		long pot = TICKET * (sold + TOWN_TICKETS) / 2;
		// (only tickets whose holder is at the square can win; the town holds the rest of the hat)
		List<ServerPlayer> hat = new ArrayList<>();
		List<ServerPlayer> there = new ArrayList<>();
		for (Map.Entry<UUID, Integer> e : held.entrySet()) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
			if (p != null && p.level() == level && p.blockPosition().closerThan(f.seat(), SQUARE)) {
				there.add(p);
				for (int i = 0; i < e.getValue(); i++) {
					hat.add(p);
				}
			}
		}
		int pick = level.getRandom().nextInt(hat.size() + TOWN_TICKETS);
		ServerPlayer winner = pick < hat.size() ? hat.get(pick) : null;
		Chats.emote(level, caller, Chats.Emote.LIFT);
		level.playSound(null, f.seat(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 0.9F);
		for (Villager v : StreetFolk.near(level, caller.position(), 12.0, null, v -> true)) {
			StreetFolk.face(v, caller, 60);
		}
		for (ServerPlayer p : there) {
			if (p == winner) {
				Speech.sayTo(level, caller, p, StreetFolk.line(KEY + "raffle.won", caller, Recollections.nameTo(p, caller),
					com.jaymoskingdoms.money.Money.text(f, pot)), Speech.GOLD);
				com.jaymoskingdoms.money.Money.pay(p, f, pot);
			} else {
				Speech.sayTo(level, caller, p, StreetFolk.line(KEY + "raffle.lost", caller, Recollections.nameTo(p, caller)), Speech.WHITE);
			}
		}
		if (winner != null) {
			for (Villager v : StreetFolk.near(level, caller.position(), 12.0, null, v -> true)) {
				Chats.emote(level, v, Chats.Emote.CLAP);
			}
		}
	}

	/** (Tests) {@code player} holds {@code n} of {@code f}'s tickets today. */
	static void hold(ServerLevel level, Faction f, UUID player, int n) {
		TICKET_DAY.put(f.id(), Festivals.day(level));
		TICKETS.computeIfAbsent(f.id(), k -> new HashMap<>()).put(player, n);
	}
}
