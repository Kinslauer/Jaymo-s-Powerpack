package com.jaymoskingdoms;

import com.jaymoskingdoms.PeopleLedger.Person;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Habits you can learn and use (Andy's "Foes for every NPC" picks d1 to d3, after enRAGE's officers who keep a week:
 * the idea, our own code and words). Beside {@link Habits} (what a wanted notice says an outlaw has been seen doing).
 * <ul>
 * <li><b>Who</b> (d1): your foes, your rivals, captains you've dealt with and anyone with a price on their head get two
 * habits, from what's really theirs: their town's tavern of an evening, the road out of their town at dusk, a visit to
 * their family, or the place they were standing at that time of day. Each is kept every second, third or fourth day
 * ({@link Habit#every}). While they're loaded and free, they go and do it.</li>
 * <li><b>Learning one</b> (d2): see them at it twice, question one of their side or family ({@link Questioning}), hear it
 * from someone fond of you who knows them ({@link #gossip}), or take their wanted notice ({@link #notice}). What you
 * know is on the People page.</li>
 * <li><b>Ambushed</b> (d3): strike them while they're at one and they drop it for another, which you don't know.</li>
 * </ul>
 * Looked at only for people already found near a player by {@link Foes}' scan.
 */
public final class FoeHabits {
	/** How many habits each has. */
	static final int EACH = 2;
	/** Seen at it this often, you know it. */
	static final int SEEN_TWICE = 2;
	/** "At it": within this far of the spot (blocks); they set off for it from within this far. */
	static final double AT = 8.0, WALKS = 96.0;
	/** A player must be this near, with them in sight, to have seen them at it. */
	static final double SIGHT = 24.0;
	/** The road spot is this far out of town. */
	static final int ROAD_OUT = 48;
	/** How often someone fond of you lets one slip when greeted. */
	static final float GOSSIP_CHANCE = 0.25F;

	/** One habit: what, the time of day ({@link Habits#part}), where, and how often (every {@code every} days, on day {@code on} of them). */
	record Habit(String kind, String part, BlockPos at, int every, int on, String with) {
		static @Nullable Habit parse(String s) {
			String[] p = s.split("\\|", -1);
			if (p.length < 6) {
				return null;
			}
			try {
				return new Habit(p[0], p[1], BlockPos.of(Long.parseLong(p[2])), Integer.parseInt(p[3]), Integer.parseInt(p[4]), p[5]);
			} catch (NumberFormatException bad) {
				return null;
			}
		}

		String text() {
			return String.join("|", kind, part, Long.toString(at.asLong()), Integer.toString(every), Integer.toString(on), with.replace('|', ' '));
		}

		boolean today(long day) {
			return Math.floorMod(day, every) == on;
		}
	}

	/** On a player: the habits they've seen or know, "person#index#spot" to how often seen ({@link #SEEN_TWICE} or more: known). Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("foe_habits_known"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** The most a player keeps. */
	static final int MOST_KNOWN = 200;

	/** Person → the day and habit a player last saw them at (so one sighting counts once a day). Not kept. */
	private static final Map<String, Long> SIGHTED = new HashMap<>();

	private FoeHabits() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("foe habits attachment: {}", KNOWN);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> SIGHTED.clear());
	}

	static List<Habit> of(Person p) {
		List<Habit> out = new ArrayList<>();
		for (String s : p.habits()) {
			Habit h = Habit.parse(s);
			if (h != null) {
				out.add(h);
			}
		}
		return out;
	}

	private static boolean has(Person p, ServerLevel level, @Nullable Mob mob) {
		return p.is(PeopleLedger.FOE) || p.is(PeopleLedger.RIVAL) || p.is(PeopleLedger.CAPTAIN) || mob != null && Bounties.anyOn(level.getServer(), mob) != null;
	}

	/** {@code id}'s habits, made now if they're owed them and have none (d1): from {@code mob} if they're here, else from what their row says. */
	static List<Habit> ensure(ServerLevel level, PeopleLedger ledger, UUID id, @Nullable Mob mob) {
		Person p = ledger.person(id);
		if (p == null) {
			return List.of();
		}
		List<Habit> have = of(p);
		if (have.size() >= EACH || p.dead() || !has(p, level, mob)) {
			return have;
		}
		RandomSource random = level.getRandom();
		List<Habit> out = new ArrayList<>(have);
		List<Habit> could = could(level, p, mob, random);
		while (out.size() < EACH && !could.isEmpty()) {
			Habit pick = could.remove(random.nextInt(could.size()));
			if (out.stream().noneMatch(h -> h.kind().equals(pick.kind()))) {
				out.add(pick);
			}
		}
		if (out.size() != have.size()) {
			ledger.put(id, p.withHabits(out.stream().map(Habit::text).toList()));
		}
		return out;
	}

	/** What {@code p} could have for a habit, from what's really theirs. */
	private static List<Habit> could(ServerLevel level, Person p, @Nullable Mob mob, RandomSource random) {
		List<Habit> out = new ArrayList<>();
		MinecraftServer server = level.getServer();
		Faction town = p.side().startsWith("f:") ? faction(server, p.side()) : Factions.at(server, level, p.home());
		BlockPos seat = town != null && town.seat() != null ? town.seat() : p.home();
		if (town != null) {
			BlockPos tavern = Meals.tavern(level, town);
			if (tavern != null) {
				out.add(make("tavern", random.nextBoolean() ? "evening" : "night", tavern, random, town.name()));
			}
		}
		// (the road out of their place, at dusk)
		double turn = random.nextDouble() * Math.PI * 2.0;
		BlockPos road = seat.offset((int)Math.round(Math.cos(turn) * ROAD_OUT), 0, (int)Math.round(Math.sin(turn) * ROAD_OUT));
		out.add(make("road", "evening", road, random, town == null ? "" : town.name()));
		if (mob != null) {
			for (String[] kin : McaCompat.family(mob)) {
				Entity e;
				try {
					e = level.getEntity(UUID.fromString(kin[0]));
				} catch (IllegalArgumentException bad) {
					continue;
				}
				if (e instanceof LivingEntity l && l.isAlive() && l.distanceTo(mob) > AT) {
					out.add(make("kin", random.nextBoolean() ? "morning" : "afternoon", l.blockPosition(), random, kin[1]));
					break;
				}
			}
			// (and where they are at this time of day, as they're living it)
			out.add(make("haunt", Habits.part(level), mob.blockPosition(), random, town == null ? "" : town.name()));
		} else {
			out.add(make("haunt", "afternoon", p.home(), random, town == null ? "" : town.name()));
		}
		return out;
	}

	private static Habit make(String kind, String part, BlockPos at, RandomSource random, String with) {
		int every = 2 + random.nextInt(3);
		return new Habit(kind, part, at.immutable(), every, random.nextInt(every), with);
	}

	private static @Nullable Faction faction(MinecraftServer server, String side) {
		try {
			return Factions.get(server, Integer.parseInt(side.substring(2)));
		} catch (NumberFormatException bad) {
			return null;
		}
	}

	private static String key(UUID id, Habit h) {
		return id + "#" + h.kind() + "#" + h.at().asLong();
	}

	// ---- living it, and being seen at it (d1, d2) -------------------------------------------------------------------------

	/**
	 * (From {@link Foes}' scan) {@code mob}, with row {@code p}, is near {@code player}: if it's the hour of one of their
	 * habits they go to it, and at it, in the player's sight, that's a sighting.
	 */
	static void seen(ServerLevel level, ServerPlayer player, Mob mob, Person p) {
		if (!has(p, level, mob)) {
			return;
		}
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		List<Habit> habits = ensure(level, ledger, mob.getUUID(), mob);
		if (habits.isEmpty()) {
			return;
		}
		long today = Deeds.today(level.getServer());
		String part = Habits.part(level);
		for (Habit h : habits) {
			if (!h.part().equals(part) || !h.today(today)) {
				continue;
			}
			double far = Math.sqrt(mob.distanceToSqr(h.at().getX() + 0.5, h.at().getY(), h.at().getZ() + 0.5));
			if (far > AT) {
				if (far <= WALKS && free(mob)) {
					if (mob instanceof Villager v) {
						BehaviorUtils.setWalkAndLookTargetMemories(v, h.at(), 0.5F, 3);
					} else {
						mob.getNavigation().moveTo(h.at().getX() + 0.5, h.at().getY(), h.at().getZ() + 0.5, 0.8);
					}
				}
				return;
			}
			if (player.distanceTo(mob) <= SIGHT && player.hasLineOfSight(mob)) {
				String key = key(mob.getUUID(), h);
				String once = player.getUUID() + "|" + key;
				Long last = SIGHTED.get(once);
				if (last == null || last != today) {
					SIGHTED.put(once, today);
					learn(player, key, 1, mob.getUUID(), p, h);
				}
			}
			return;
		}
	}

	private static boolean free(Mob mob) {
		return !mob.isSleeping() && !mob.isPassenger() && !Downed.isDowned(mob) && Comrades.target(mob) == null && !Retaliation.brawling(mob)
			&& !Approaches.talking(mob);
	}

	/** {@code player} has seen (or been told) {@code key} {@code by} more times; when that makes it known, it's noted on the People page. */
	private static void learn(ServerPlayer player, String key, int by, UUID id, Person p, Habit h) {
		Map<String, Integer> known = new HashMap<>(player.getAttachedOrElse(KNOWN, Map.of()));
		int was = known.getOrDefault(key, 0);
		if (was >= SEEN_TWICE) {
			return;
		}
		if (known.size() >= MOST_KNOWN && !known.containsKey(key)) {
			known.remove(known.keySet().iterator().next());
		}
		known.put(key, Math.min(SEEN_TWICE, was + by));
		player.setAttached(KNOWN, Map.copyOf(known));
		if (was + by >= SEEN_TWICE) {
			Crumbs.person(player, id.toString(), p.name(), Component.translatable("journal.jaymoskingdoms.people.habit.learned"));
			player.sendOverlayMessage(Component.translatable("journal.jaymoskingdoms.people.habit.noted", p.name()));
		}
	}

	/** {@code player} is told one of {@code id}'s habits outright (questioning, gossip, a notice): the first they don't know. True if there was one. */
	static boolean tell(ServerLevel level, ServerPlayer player, UUID id) {
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		Person p = ledger.person(id);
		if (p == null || p.dead()) {
			return false;
		}
		Entity e = level.getEntity(id);
		Map<String, Integer> known = player.getAttachedOrElse(KNOWN, Map.of());
		for (Habit h : ensure(level, ledger, id, e instanceof Mob m ? m : null)) {
			String key = key(id, h);
			if (known.getOrDefault(key, 0) < SEEN_TWICE) {
				learn(player, key, SEEN_TWICE, id, p, h);
				return true;
			}
		}
		return false;
	}

	/** What {@code h} is, in words: for the People page and for whoever tells it. */
	static Component words(Habit h) {
		return Component.translatable("habit.jaymoskingdoms." + h.kind(), Component.translatable("habit.jaymoskingdoms.part." + h.part()),
			Component.translatable("habit.jaymoskingdoms.every." + Math.clamp(h.every(), 2, 4)), h.with().isEmpty() ? Component.literal(h.at().getX() + ", " + h.at().getZ())
				: Component.literal(h.with()), h.at().getX(), h.at().getZ());
	}

	/** (d2: gossip) {@code mob}, greeted by {@code player} and fond of them, may let slip a habit of a foe of theirs they're close to. */
	static void gossip(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager teller) || Recollections.leaning(mob, player) < Recollections.WARM || level.getRandom().nextFloat() >= GOSSIP_CHANCE) {
			return;
		}
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		UUID life = Recollections.life(player);
		for (Villager v : level.getEntitiesOfClass(Villager.class, mob.getBoundingBox().inflate(WALKS), v -> v.isAlive() && v != mob)) {
			Person p = ledger.person(v.getUUID());
			PeopleLedger.Tie t = p == null ? null : p.ties().get(life);
			if (t == null || t.step() <= 0 && !p.is(PeopleLedger.RIVAL)) {
				continue;
			}
			if (McaCompat.kin(teller, v) == McaCompat.STRANGERS && Neighbours.regard(teller, v) < Foes.FRIEND_REGARD) {
				continue;
			}
			Map<String, Integer> known = player.getAttachedOrElse(KNOWN, Map.of());
			for (Habit h : ensure(level, ledger, v.getUUID(), v)) {
				if (known.getOrDefault(key(v.getUUID(), h), 0) < SEEN_TWICE) {
					Speech.sayTo(level, mob, player, Component.translatable("habit.jaymoskingdoms.gossip." + level.getRandom().nextInt(3),
						Component.literal(p.name()), words(h)), Speech.WHITE);
					learn(player, key(v.getUUID(), h), SEEN_TWICE, v.getUUID(), p, h);
					return;
				}
			}
		}
	}

	/** (d2: a wanted notice) {@code player} took the notice on {@code target}: what's known of their habits goes with it. */
	static void notice(ServerLevel level, ServerPlayer player, String target) {
		try {
			tell(level, player, UUID.fromString(target));
		} catch (IllegalArgumentException notAPerson) {
			// (a player's or a band's notice)
		}
	}

	// ---- ambushed (d3) ------------------------------------------------------------------------------------------------

	/** {@code player} struck {@code who}: if they were at one of their habits, they drop it for another the player doesn't know. */
	static void ambushed(ServerLevel level, LivingEntity who, ServerPlayer player) {
		PeopleLedger ledger = PeopleLedger.get(level.getServer());
		Person p = ledger.person(who.getUUID());
		if (p == null || p.habits().isEmpty()) {
			return;
		}
		long today = Deeds.today(level.getServer());
		String part = Habits.part(level);
		List<Habit> habits = of(p);
		for (int i = 0; i < habits.size(); i++) {
			Habit h = habits.get(i);
			if (!h.part().equals(part) || !h.today(today) || who.distanceToSqr(h.at().getX() + 0.5, h.at().getY(), h.at().getZ() + 0.5) > AT * AT) {
				continue;
			}
			List<Habit> could = could(level, p, who instanceof Mob m ? m : null, level.getRandom());
			could.removeIf(c -> habits.stream().anyMatch(x -> x.kind().equals(c.kind())));
			if (could.isEmpty()) {
				// (nothing else of theirs to take up: the same thing at another hour)
				String other = part.equals("evening") ? "morning" : "evening";
				could.add(new Habit(h.kind(), other, h.at(), h.every(), (h.on() + 1) % h.every(), h.with()));
			}
			List<Habit> next = new ArrayList<>(habits);
			next.set(i, could.get(level.getRandom().nextInt(could.size())));
			ledger.put(who.getUUID(), p.withHabits(next.stream().map(Habit::text).toList()));
			return;
		}
	}

	// ---- the People page ----------------------------------------------------------------------------------------------

	/** The habits of {@code id} that {@code player} knows, in words. */
	static List<Component> page(ServerPlayer player, UUID id, Person p) {
		if (p.habits().isEmpty()) {
			return List.of();
		}
		Map<String, Integer> known = player.getAttachedOrElse(KNOWN, Map.of());
		List<Component> out = new ArrayList<>();
		for (Habit h : of(p)) {
			if (known.getOrDefault(key(id, h), 0) >= SEEN_TWICE) {
				out.add(Component.translatable("journal.jaymoskingdoms.people.habit", words(h)));
			}
		}
		return out;
	}
}
