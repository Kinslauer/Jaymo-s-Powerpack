package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The games of the Midwinter and Christmas feasts, where there's snow at the square, or someone gifted with cold to make it:
 * <ul>
 * <li><b>The snowball fight</b>: once in the afternoon, with a player about, somebody calls it. Stand in the ring when it
 * starts and you're in. Everyone for themselves: snowed under ({@link #OUT_AT}) or frozen, or out of the ring, and you're
 * out; the last one standing takes the purse. Time called, it goes to whoever has the least snow on them.</li>
 * <li><b>The snowman contest</b>: called in the morning, judged at dusk. Every snowman standing in the square is in it, the
 * children's too: height, dressing and variety count, and a little the judge's own taste. Be there to be paid. Somebody
 * gifted with cold, if the town has one, then wakes the winner.</li>
 * </ul>
 * Cost: a feast's towns with a player near are looked at every {@link #THINK} ticks; a fight steps while it lasts, under two
 * minutes. Nothing without Kitchen ({@link SnowBridge}).
 */
public final class MidwinterGames {
	static final String KEY = "midwinter.jaymoskingdoms.";
	static final int THINK = 100;
	/** When the contest is called and the fight may be (time of day), and when the snowmen are judged. */
	static final long CONTEST_FROM = 1500L, FIGHT_FROM = 8000L, FIGHT_TO = 11000L, JUDGE_FROM = 11700L;
	static final double SQUARE = 40.0, YARD = 26.0, RING = 7.0, OUT_OF_RING = 15.0;
	static final int MOST_FOLK = 6, FEWEST_FOLK = 3, MOST_CHILDREN = 2;
	static final int CALL_TICKS = 20 * 12, FIGHT_TICKS = 20 * 90, THROW_EVERY = 34, RUN_EVERY = 40;
	/** This much snow on you (of 6) and you're out. */
	static final float OUT_AT = 5.5F;
	static final long PURSE = Money.worth(5), PRIZE = Money.worth(5);
	static final int REPUTATION = 3;

	private static final class Bout {
		final ServerLevel level;
		final int faction;
		final Villager caller;
		final BlockPos middle;
		final long started;
		/** Everyone still in it. */
		final Map<UUID, LivingEntity> in = new LinkedHashMap<>();
		final List<Villager> folk;
		final Set<UUID> played = new HashSet<>();
		final Map<UUID, Long> next = new HashMap<>();
		boolean off;
		long over = -1L;

		Bout(ServerLevel level, int faction, Villager caller, BlockPos middle, List<Villager> folk, long now) {
			this.level = level;
			this.faction = faction;
			this.caller = caller;
			this.middle = middle;
			this.folk = folk;
			this.started = now;
		}

		/** Whether {@code who} began it with the others, or called it. */
		boolean has(LivingEntity who) {
			return who instanceof Villager v ? v == caller || folk.contains(v) : played.contains(who.getUUID());
		}
	}

	/** A snowman that won, to be woken by one gifted with cold. */
	private record Waking(ServerLevel level, net.minecraft.world.entity.Entity foot, Villager by, long at) {
	}

	private static final List<Bout> BOUTS = new ArrayList<>();
	private static final List<Waking> WAKINGS = new ArrayList<>();
	/** Realm → the day its fight was held, its contest called and judged. */
	private static final Map<Integer, Long> FOUGHT = new HashMap<>(), CALLED = new HashMap<>(), JUDGED = new HashMap<>();

	private MidwinterGames() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MidwinterGames::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BOUTS.clear();
			WAKINGS.clear();
			FOUGHT.clear();
			CALLED.clear();
			JUDGED.clear();
		});
	}

	/** Whether {@code f} keeps Midwinter or Christmas just now, with snow at its square or someone who can make it. */
	static boolean day(ServerLevel level, Faction f) {
		Feasts.Feast feast = Feasts.today(level);
		return SnowBridge.present() && feast != null && feast.giving() && Festivals.keeping(level, f)
			&& (snowy(level, f) || cold(level, f.seat(), false) != null);
	}

	private static boolean snowy(ServerLevel level, Faction f) {
		return Loaded.made(level, f.seat()) && SnowBridge.snowLies(level, f.seat());
	}

	/** Someone about {@code at} gifted with cold, one who doesn't hide it if there is one (or nobody else, {@code openly}). */
	private static @Nullable Villager cold(ServerLevel level, BlockPos at, boolean openly) {
		Villager hidden = null;
		for (Villager v : StreetFolk.near(level, Vec3.atCenterOf(at), 30.0, null, SnowFights::coldGifted)) {
			if (PowersCompat.giftOpen(v)) {
				return v;
			}
			hidden = v;
		}
		return openly ? null : hidden;
	}

	private static void tick(MinecraftServer server) {
		if (!SnowBridge.present()) {
			return;
		}
		if (server.getTickCount() % THINK == 0) {
			think(Factions.level(server));
		}
		for (Iterator<Bout> it = BOUTS.iterator(); it.hasNext();) {
			Bout b = it.next();
			if (step(b, b.level.getGameTime())) {
				b.folk.forEach(StreetFolk::release);
				StreetFolk.release(b.caller);
				it.remove();
			}
		}
		for (Iterator<Waking> it = WAKINGS.iterator(); it.hasNext();) {
			Waking w = it.next();
			if (w.foot.isRemoved() || !StreetFolk.aware(w.by, null)) {
				StreetFolk.release(w.by);
				it.remove();
			} else if (w.level.getGameTime() >= w.at) {
				wake(w);
				it.remove();
			}
		}
	}

	private static void think(ServerLevel level) {
		long time = level.getOverworldClockTime() % 24000L, day = Festivals.day(level), now = level.getGameTime();
		Set<Integer> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Faction f = StreetFolk.town(level, player.blockPosition());
			if (f == null || !seen.add(f.id()) || !player.blockPosition().closerThan(f.seat(), SQUARE) || !day(level, f)) {
				continue;
			}
			if (time >= CONTEST_FROM && time < FIGHT_TO && !Long.valueOf(day).equals(CALLED.get(f.id())) && announce(level, f)) {
				CALLED.put(f.id(), day);
			}
			if (time >= FIGHT_FROM && time <= FIGHT_TO && !Long.valueOf(day).equals(FOUGHT.get(f.id())) && BOUTS.isEmpty() && !FestivalGames.racing()
				&& call(level, f, now)) {
				FOUGHT.put(f.id(), day);
			}
			if (time >= JUDGE_FROM && !Long.valueOf(day).equals(JUDGED.get(f.id())) && judge(level, f, now)) {
				JUDGED.put(f.id(), day);
			}
		}
	}

	private static @Nullable Villager voice(ServerLevel level, Faction f) {
		Villager one = null;
		for (Villager v : StreetFolk.near(level, Vec3.atCenterOf(f.seat()), 30.0, null, v -> !v.isBaby() && !StreetFolk.held(v))) {
			Temperaments.Temperament t = Temperaments.of(v);
			if (!StreetFolk.guard(v) && (t == Temperaments.Temperament.DUTIFUL || t == Temperaments.Temperament.PROUD || t == Temperaments.Temperament.CHEERFUL)) {
				return v;
			}
			one = one == null || StreetFolk.guard(one) ? v : one;
		}
		return one;
	}

	// ---- the snowball fight -------------------------------------------------------------------------------------------

	/** A fight is called at {@code f}'s square, when there's room and the people for it; whether it was. */
	static boolean call(ServerLevel level, Faction f, long now) {
		BlockPos middle = Construction.standable(level, f.seat().offset(-4, 0, 0), 4);
		List<Villager> about = StreetFolk.near(level, Vec3.atCenterOf(f.seat()), 30.0, null, v -> !StreetFolk.guard(v) && !StreetFolk.held(v) && !StreetScenes.in(v)
			&& !SnowFights.fighting(v) && (Festivals.going(v) || StreetFolk.free(v, null)));
		return call(level, f.id(), middle, about, now);
	}

	static boolean call(ServerLevel level, int faction, BlockPos middle, List<Villager> about, long now) {
		Villager caller = null;
		for (Villager v : about) {
			// (whoever wouldn't play calls it, if there's one)
			if (!v.isBaby() && (caller == null || !SnowFights.coldGifted(v) && !SnowFights.good(v))) {
				caller = v;
			}
		}
		if (caller == null) {
			return false;
		}
		List<Villager> folk = new ArrayList<>();
		int children = 0;
		for (int pass = 0; pass < 2; pass++) {
			for (Villager v : about) {
				Temperaments.Temperament t = Temperaments.of(v);
				boolean keen = SnowFights.good(v) || SnowFights.coldGifted(v);
				if (v == caller || folk.contains(v) || folk.size() >= MOST_FOLK || pass == 0 && !keen || v.isBaby() && children >= MOST_CHILDREN
					|| !v.isBaby() && (t == Temperaments.Temperament.GLOOMY || t == Temperaments.Temperament.TIMID)) {
					continue;
				}
				folk.add(v);
				children += v.isBaby() ? 1 : 0;
			}
		}
		if (folk.size() < FEWEST_FOLK) {
			return false;
		}
		Bout b = new Bout(level, faction, caller, middle, folk, now);
		BOUTS.add(b);
		int hold = CALL_TICKS + FIGHT_TICKS + 300;
		Festivals.excuse(caller);
		StreetFolk.hold(caller, hold);
		StreetFolk.walk(caller, middle.offset(0, 0, -(int)RING - 2), 0.6F, 0);
		for (int i = 0; i < folk.size(); i++) {
			Villager v = folk.get(i);
			Festivals.excuse(v);
			StreetFolk.hold(v, hold);
			double a = i * Math.PI * 2.0 / folk.size();
			BlockPos at = middle.offset((int)Math.round(Math.cos(a) * 5.0), 0, (int)Math.round(Math.sin(a) * 5.0));
			StreetFolk.walk(v, Loaded.made(level, at) ? Construction.standable(level, at, 2) : middle, 0.65F, 0);
		}
		Chats.say(level, caller, StreetFolk.line(KEY + "fight.call", caller), Chats.colour(level.getRandom()), Chats.Emote.LIFT);
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(middle, SQUARE) && !Hails.foe(caller, p)) {
				Speech.sayTo(level, caller, p, StreetFolk.line(KEY + "fight.ask", caller, Recollections.nameTo(p, caller)), Speech.GOLD);
			}
		}
		return true;
	}

	/** One tick of {@code b}; true once it's over. */
	private static boolean step(Bout b, long now) {
		ServerLevel level = b.level;
		Villager caller = b.caller;
		if (!caller.isAlive() || caller.level() != level || level.getNearestPlayer(caller, 64.0) == null) {
			return true;
		}
		if (b.over >= 0L) {
			return now >= b.over;
		}
		long into = now - b.started;
		if (!b.off) {
			if (into >= CALL_TICKS) {
				begin(b, now);
			}
			return false;
		}
		// (who's down)
		for (LivingEntity who : List.copyOf(b.in.values())) {
			boolean gone = who.isRemoved() || !who.isAlive() || who.level() != level || !who.blockPosition().closerThan(b.middle, OUT_OF_RING)
				|| who instanceof Villager v && !StreetFolk.aware(v, null) || who instanceof ServerPlayer p && (p.isSpectator() || p.isFallFlying() || p.getAbilities().flying);
			if (gone || SnowBridge.frozen(who) || SnowBridge.coat(who) >= OUT_AT) {
				b.in.remove(who.getUUID());
				out(b, who);
			}
		}
		if (b.in.size() <= 1 || into >= CALL_TICKS + FIGHT_TICKS) {
			finish(b, now);
			return false;
		}
		for (Villager v : b.folk) {
			if (!b.in.containsKey(v.getUUID())) {
				if ((now + v.getId()) % 60L == 0L) {
					StreetFolk.face(v, b.middle, 60);
					Chats.emote(level, v, Chats.Emote.CLAP);
				}
				continue;
			}
			if (now >= b.next.getOrDefault(v.getUUID(), 0L)) {
				b.next.put(v.getUUID(), now + (SnowFights.coldGifted(v) ? THROW_EVERY - 10 : THROW_EVERY - 8 + v.getRandom().nextInt(22)));
				List<LivingEntity> others = new ArrayList<>(b.in.values());
				others.remove(v);
				LivingEntity to = others.get(v.getRandom().nextInt(others.size()));
				if (v.hasLineOfSight(to)) {
					SnowFights.toss(level, v, to, now);
				} else {
					StreetFolk.walk(v, to.blockPosition(), 0.75F, 4);
				}
			} else if ((now + v.getId()) % RUN_EVERY == 0L) {
				SnowFights.run(level, v, Vec3.atCenterOf(b.middle), RING);
			}
		}
		return false;
	}

	private static void begin(Bout b, long now) {
		ServerLevel level = b.level;
		b.off = true;
		for (Villager v : b.folk) {
			if (StreetFolk.aware(v, null)) {
				b.in.put(v.getUUID(), v);
				b.next.put(v.getUUID(), now + 10 + v.getRandom().nextInt(30));
			}
		}
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive() && !p.isPassenger() && p.blockPosition().closerThan(b.middle, RING + 1.0) && !Hails.foe(b.caller, p)) {
				b.in.put(p.getUUID(), p);
				b.played.add(p.getUUID());
			}
		}
		b.in.values().forEach(SnowBridge::brush);
		StreetFolk.stop(b.caller);
		StreetFolk.face(b.caller, b.middle, 100);
		Speech.urgent(level, b.caller, StreetFolk.line(KEY + "fight.go", b.caller), Speech.GOLD, 24.0, CutTalks.Cause.OTHER);
		Chats.emote(level, b.caller, Chats.Emote.POINT);
		level.playSound(null, b.middle, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 1.0F);
	}

	/** {@code who} is snowed under, or has left the ring: off to the side with them. */
	private static void out(Bout b, LivingEntity who) {
		if (b.in.isEmpty() || !who.isAlive()) {
			return;
		}
		if (who instanceof Villager v) {
			Chats.emote(b.level, v, v.getRandom().nextBoolean() ? Chats.Emote.LAUGH : Chats.Emote.RUB_HEAD);
			Vec3 away = v.position().subtract(Vec3.atCenterOf(b.middle)).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			BlockPos side = BlockPos.containing(Vec3.atCenterOf(b.middle).add(away.scale(RING + 3.0)));
			if (Loaded.made(b.level, side)) {
				StreetFolk.walk(v, Construction.standable(b.level, side, 2), 0.6F, 0);
			}
		} else if (who instanceof ServerPlayer p) {
			Speech.sayTo(b.level, b.caller, p, StreetFolk.line(KEY + "fight.out", b.caller, Recollections.nameTo(p, b.caller)), Speech.GOLD);
		}
	}

	private static void finish(Bout b, long now) {
		ServerLevel level = b.level;
		b.over = now + 20L * 6;
		LivingEntity won = null;
		for (LivingEntity who : b.in.values()) {
			won = won == null || SnowBridge.coat(who) < SnowBridge.coat(won) ? who : won;
		}
		if (won == null) {
			Chats.say(level, b.caller, StreetFolk.line(KEY + "fight.none", b.caller), Speech.GOLD, Chats.Emote.SHAKE);
			return;
		}
		Faction f = Factions.get(level.getServer(), b.faction);
		level.playSound(null, b.middle, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 1.3F);
		List<Villager> crowd = StreetFolk.near(level, Vec3.atCenterOf(b.middle), 16.0, null, v -> true);
		crowd.forEach(v -> Chats.emote(level, v, Chats.Emote.CLAP));
		if (won instanceof ServerPlayer p) {
			Speech.sayTo(level, b.caller, p, StreetFolk.line(KEY + "fight.won.you", b.caller, Recollections.nameTo(p, b.caller), Money.text(f, PURSE)), Speech.GOLD);
			reward(level, f, p, PURSE, crowd);
			return;
		}
		Villager v = (Villager)won;
		Chats.emote(level, v, Chats.Emote.LAUGH);
		McaCompat.cheer(v, 3);
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(b.middle, 24.0)) {
				Speech.sayTo(level, b.caller, p, StreetFolk.line(KEY + (b.played.contains(p.getUUID()) ? "fight.lost.you" : "fight.won"), b.caller,
					Introductions.called(p, v), Recollections.nameTo(p, b.caller)), Speech.GOLD);
			}
		}
	}

	private static void reward(ServerLevel level, @Nullable Faction f, ServerPlayer p, long purse, List<Villager> crowd) {
		Money.pay(p, f, purse);
		if (f != null) {
			Reputation.change(p, f, REPUTATION);
		}
		crowd.stream().limit(6).forEach(v -> Bearings.move(v, p, 0, 1, 0));
	}

	/** Whether {@code v} is in the ring of a fight that's on. */
	static boolean playing(Villager v) {
		return BOUTS.stream().anyMatch(b -> b.off && b.over < 0L && b.in.containsKey(v.getUUID()));
	}

	/** Whether {@code by} and {@code target} are both in a called fight, out of it by now or not: till the last of it is over, it's all a game. */
	static boolean together(LivingEntity by, LivingEntity target) {
		return BOUTS.stream().anyMatch(b -> b.off && b.has(by) && b.has(target));
	}

	/** {@code player}'s snowball hit {@code v} in a called fight: all in the game. */
	static boolean pelted(ServerPlayer player, Villager v) {
		if (!together(player, v)) {
			return false;
		}
		if (v.getRandom().nextInt(3) == 0) {
			Chats.emote(player.level(), v, v.getRandom().nextBoolean() ? Chats.Emote.LAUGH : Chats.Emote.GASP);
		}
		return true;
	}

	// ---- the snowman contest ------------------------------------------------------------------------------------------

	/** The contest is called, to every player at the square; whether there was someone to call it. */
	private static boolean announce(ServerLevel level, Faction f) {
		Villager caller = voice(level, f);
		if (caller == null) {
			return false;
		}
		Chats.emote(level, caller, Chats.Emote.GESTURE);
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(f.seat(), SQUARE) && !Hails.foe(caller, p)) {
				Speech.sayTo(level, caller, p, StreetFolk.line(KEY + "contest.call", caller, Recollections.nameTo(p, caller)), Speech.GOLD);
			}
		}
		return true;
	}

	/** What a judge makes of {@code s}: its height, how much is on it, and how many different things. */
	static float score(SnowBridge.Standing s) {
		return Math.min(4.0F, s.height()) + s.balls() * 0.3F + Math.min(10, s.pieces()) * 0.15F + Math.min(6, s.kinds()) * 0.7F;
	}

	/** Dusk at {@code f}'s square: the best snowman standing in it wins. False if there's nobody to judge yet. */
	static boolean judge(ServerLevel level, Faction f, long now) {
		Villager judge = voice(level, f);
		if (judge == null) {
			return false;
		}
		judge(level, f, f.seat(), judge, now);
		return true;
	}

	/** {@code judge} looks over the snowmen about {@code square}; the winner's foot, or null if there were none. */
	static net.minecraft.world.entity.@Nullable Entity judge(ServerLevel level, @Nullable Faction f, BlockPos square, Villager judge, long now) {
		RandomSource random = level.getRandom();
		SnowBridge.Standing best = null;
		ServerPlayer bestBy = null;
		float most = -1.0F;
		Set<ServerPlayer> entered = new HashSet<>();
		for (SnowBridge.Standing s : SnowBridge.standing(level, Vec3.atCenterOf(square), YARD)) {
			ServerPlayer by = s.builder() == null ? null : level.getServer().getPlayerList().getPlayer(s.builder());
			boolean child = s.builder() != null && level.getEntity(s.builder()) instanceof Villager;
			if (by == null && !child && s.builder() != null || by != null && (by.level() != level || !by.blockPosition().closerThan(square, SQUARE))) {
				// (whoever made it isn't here to be paid)
				continue;
			}
			if (by != null) {
				entered.add(by);
			}
			float marks = score(s) + random.nextFloat() * 0.5F;
			if (marks > most) {
				most = marks;
				best = s;
				bestBy = by;
			}
		}
		if (best == null) {
			return null;
		}
		StreetFolk.face(judge, best.foot(), 100);
		Chats.emote(level, judge, Chats.Emote.POINT);
		level.playSound(null, square, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.2F, 0.9F);
		List<Villager> crowd = StreetFolk.near(level, best.foot().position(), 20.0, null, v -> v != judge);
		for (Villager v : crowd) {
			StreetFolk.face(v, best.foot(), 80);
			Chats.emote(level, v, Chats.Emote.CLAP);
		}
		if (bestBy != null) {
			Speech.sayTo(level, judge, bestBy, StreetFolk.line(KEY + "contest.won.you", judge, Recollections.nameTo(bestBy, judge), Money.text(f, PRIZE)), Speech.GOLD);
			reward(level, f, bestBy, PRIZE, crowd);
		} else if (best.builder() != null && level.getEntity(best.builder()) instanceof Villager child) {
			Chats.emote(level, child, Chats.Emote.LAUGH);
			McaCompat.cheer(child, 3);
		}
		for (ServerPlayer p : level.players()) {
			if (p != bestBy && !p.isSpectator() && p.blockPosition().closerThan(square, SQUARE)) {
				Component name = Recollections.nameTo(p, judge);
				Speech.sayTo(level, judge, p, StreetFolk.line(KEY + (entered.contains(p) ? "contest.lost.you" : "contest.won"), judge, name), Speech.GOLD);
			}
		}
		Villager gifted = cold(level, square, false);
		if (gifted != null && gifted != judge) {
			StreetFolk.hold(gifted, 200);
			StreetFolk.walk(gifted, best.foot().blockPosition(), 0.65F, 2);
			WAKINGS.add(new Waking(level, best.foot(), gifted, now + 100));
		}
		return best.foot();
	}

	/** The winner wakes. One who doesn't hide their gift makes a show of it; one who does, lets people wonder. */
	private static void wake(Waking w) {
		StreetFolk.release(w.by);
		boolean openly = PowersCompat.giftOpen(w.by);
		if (openly) {
			StreetFolk.face(w.by, w.foot, 60);
			Chats.emote(w.level, w.by, Chats.Emote.LIFT);
		}
		Vec3 at = w.foot.position();
		if (!SnowBridge.wake(w.foot, w.by)) {
			return;
		}
		if (openly) {
			StreetFolk.aloud(w.level, w.by, KEY + "contest.wake", StreetFolk.MILD);
		}
		for (Villager v : StreetFolk.near(w.level, at, 16.0, null, v -> v != w.by)) {
			Chats.emote(w.level, v, v.isBaby() ? Chats.Emote.CLAP : Chats.Emote.GASP);
		}
	}

	/** (Tests) How many are still in the ring; -1 if no fight is on. */
	static int standing() {
		return BOUTS.isEmpty() || !BOUTS.getFirst().off ? -1 : BOUTS.getFirst().in.size();
	}
}
