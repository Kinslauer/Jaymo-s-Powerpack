package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.blasts.Strikes;
import com.jaymoskingdoms.monsters.Sightings;
import com.jaymoskingdoms.night.vampires.Vampires;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.11) Townsfolk notice the abnormal. Jaymo's Powers tags whatever is strange ({@code jaymospowers_odd:<kind>}),
 * and the people of the world (vanilla and MCA villagers, a realm's folk) react to it:
 * <ul>
 * <li>a meteor or a falling star in the sky: those out of doors stop and stare up at it, and some cry out; where it
 * comes down, everyone near runs from the spot;</li>
 * <li>a power used in front of them: they stare, and say what they saw (the children want it again);</li>
 * <li>the symbiote's blob, or a mob it has poured itself into: a monster, so they run ({@link Frights}) and the guards
 * hunt it ({@link #hunted}; not a villager it's got into, whom they only shout about);</li>
 * <li>a player in the symbiote's suit, walking as a shade, or changed into an alien: a monster, unless they saw the
 * change ({@link Aliens});</li>
 * <li>a strange moon: those out at night remark on it ({@link Moons});</li>
 * <li>a changed player they know (they saw the change): now and then someone remarks on it, unafraid;</li>
 * <li>(0.7.76) a neighbour back from the dead (Darktide's Necromancy raised them as themselves): they go about their day
 * as if nothing happened, but now and then someone sees it, says so, and may panic and run, and the rest with them.</li>
 * </ul>
 * And it gets talked about: for days after, a villager's gossip may be of the star that fell to the north, or of the
 * traveller who called the wind down on the square ({@link #gossip}).
 */
public final class Oddities {
	/** Powers' tag prefix, and the kinds it marks. */
	static final String PREFIX = "jaymospowers_odd:";
	/** Powers' mark of whose a strange thing is (a meteor's caster). */
	static final String BY = "jaymospowers_by:";
	/** The lines there are of a meteor whose caster the talk names. */
	static final int METEOR_BY_LINES = 4;
	static final String METEOR = "meteor", STAR = "star", SYMBIOTE = "symbiote", SHADE = "shade", POWER = "power/";
	/**
	 * Powers' marks beside {@link #SYMBIOTE} on a player in the red or the white suit: the people tell them from the black
	 * one, and the white puts them in mind of the quiet warrior of the old songs (Andy, 2026-11-25). Their lines are
	 * {@code symbiote_red} and {@code symbiote_white} where the black one's are {@code symbiote}.
	 */
	static final String SYMBIOTE_RED = "symbiote_red", SYMBIOTE_WHITE = "symbiote_white";
	/** (0.7.76) A villager raised by Darktide as itself, back at its life. */
	static final String RISEN = "risen";
	/** The symbiote without a host (an entity type, not a tag). */
	static final String BLOB = "jaymospowers:web_symbiote_blob";
	/** The powers with lines of their own; any other gets the plain ones. */
	static final Set<String> POWERS = Set.of("wind", "web", "gravity", "chrono", "arsenal", "resonance", "darktide", "xenoform");

	// ---- tuning ----
	/** How often townsfolk look about them for strange things (ticks). */
	static final int EVERY = 10;
	/** A rock in the sky is seen by those out of doors this far off (blocks, across the ground); this many cry out. */
	static final double SKY_SEEN = 112.0;
	static final int SKY_CRIERS = 2;
	/** Where one comes down, those this near run from it; one this near says so after. */
	static final double IMPACT_FRIGHT = 36.0, IMPACT_TALK = 72.0;
	/** A power in use is seen this far off (blocks, in sight); its user is remarked on at most this often (ticks). */
	static final double POWER_SEEN = 24.0;
	static final int POWER_TALK_GAP = 400;
	/** No one person says something strange more often than this (ticks). */
	static final int TALK_GAP = 600;
	/** A player changed in front of people who know it's them: now and then one says so, unafraid. */
	private static void knownSeen(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		if (REMARKED.containsKey(player.getUUID())) {
			return;
		}
		for (String kind : Aliens.KINDS) {
			if (!Aliens.is(player, kind)) {
				continue;
			}
			for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(POWER_SEEN),
				e -> person(server, e) && e.hasLineOfSight(player))) {
				Faction f = Aliens.factionOf(server, p);
				if (f == null || !Aliens.known(player, f.id(), kind) || !free(p, now) || level.getRandom().nextFloat() >= KNOWN_TALK) {
					continue;
				}
				REMARKED.put(player.getUUID(), now + KNOWN_TALK_GAP);
				say(level, p, p.isBaby() ? "child" : "known." + strain(player, kind), Speech.WHITE, now);
				return;
			}
		}
	}

	/**
	 * (0.7.76) The risen are seen this far off (blocks, in sight). Each person near one notices something wrong with this
	 * chance per look; one who does panics (cries out and runs) with this chance, and those this near who can see run too,
	 * each with this chance. Any one risen is remarked on at most this often (ticks); now and then it talks to itself.
	 */
	static final double RISEN_SEEN = 16.0, PANIC_SPREAD = 12.0;
	static final float RISEN_NOTICE = 0.015F, RISEN_PANIC = 0.3F, PANIC_FOLLOW = 0.6F, RISEN_SELF_TALK = 0.004F;
	static final int RISEN_TALK_GAP = 900;
	/** What the risen say to themselves is said flat and grey. */
	static final int RISEN_VOICE = 0xA9AEB8;

	/** Under a strange moon, each person out at night remarks on it with this chance per look. */
	static final float MOON_TALK = 0.002F;
	/** Those who know a changed player (they saw the change) remark on it with this chance per look, at most this often. */
	static final float KNOWN_TALK = 0.05F;
	static final int KNOWN_TALK_GAP = 1200;
	/** How many lines there are for each sight; each is said once, in a shuffled order, before any comes round again. */
	static final int LINES = 12;
	/** How long the strange is talked about (ticks; three days), how many are remembered, and from how far. */
	static final long NEWS_TICKS = 72000L;
	static final int MAX_NEWS = 24;
	static final double NEWS_RANGE = 1000.0;
	/** How often a gossip's talk is of something strange, when there's news near. */
	static final float GOSSIP_CHANCE = 0.45F;

	/** A rock coming down: what it is, where it was last, and who has cried out already. */
	private static final class Rock {
		final String kind;
		Vec3 at;
		long seen;
		final Set<UUID> criers = new HashSet<>();
		/** Whose it is (Powers marks a meteor with its caster, {@link #BY}), or null. */
		@Nullable UUID by;

		Rock(String kind, Vec3 at) {
			this.kind = kind;
			this.at = at;
		}
	}

	/** Something strange that happened: what, where, when, and (a power) whose. */
	record News(String kind, BlockPos pos, long time, @Nullable Component who) {
	}

	private static final Map<UUID, Rock> ROCKS = new HashMap<>();
	private static final Map<UUID, Long> SPOKE = new HashMap<>();
	private static final Map<UUID, Long> REMARKED = new HashMap<>();
	private static final List<News> NEWS = new ArrayList<>();
	private static final Map<String, Deque<Integer>> DECKS = new HashMap<>();
	private static final Map<String, Integer> LAST = new HashMap<>();

	private Oddities() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Oddities::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ROCKS.clear();
			SPOKE.clear();
			REMARKED.clear();
			NEWS.clear();
			DECKS.clear();
			LAST.clear();
		});
	}

	// ---- what's strange ------------------------------------------------------------------------------------------------

	static boolean has(Entity e, String kind) {
		return e.entityTags().contains(PREFIX + kind);
	}

	/** Whose {@code e} is, by Powers' mark ({@link #BY}), or null. */
	static @Nullable UUID by(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(BY)) {
				try {
					return UUID.fromString(tag.substring(BY.length()));
				} catch (IllegalArgumentException ex) {
					return null;
				}
			}
		}
		return null;
	}

	/** The power {@code e} (a player) just used, by id path, or null. */
	static @Nullable String power(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(PREFIX + POWER)) {
				return tag.substring(PREFIX.length() + POWER.length());
			}
		}
		return null;
	}

	/** A symbiote that isn't a player's: its blob, or a mob it's poured itself into (a behemoth, an inhabited beast). */
	static boolean monstrous(Entity e) {
		return !(e instanceof Player) && (has(e, SYMBIOTE) || BLOB.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()));
	}

	/** A guard goes for it: a {@link #monstrous} thing, unless it's one of the villagers it's got into. */
	public static boolean hunted(Entity e) {
		return e.isAlive() && monstrous(e) && !(e instanceof Villager);
	}

	/** One of the world's people, who'd notice: a villager (MCA's too), or a realm's folk. */
	private static boolean person(MinecraftServer server, LivingEntity e) {
		if (!e.isAlive() || e.isSleeping()) {
			return false;
		}
		if (e instanceof Villager) {
			// (0.7.76) the risen don't notice the strange: they are it
			return !has(e, RISEN);
		}
		if (e instanceof Folk folk) {
			Faction f = Factions.get(server, folk.factionId());
			return f != null && !f.fallen() && f.type().isRealm() && !Assault.attacker(folk);
		}
		return false;
	}

	// ---- looking about -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		NEWS.removeIf(n -> now - n.time() > NEWS_TICKS);
		SPOKE.values().removeIf(t -> t < now);
		REMARKED.values().removeIf(t -> t < now);
		List<Villager> risen = new ArrayList<>();
		sky(server, level, now, risen);
		for (Villager r : risen) {
			risenSeen(server, level, r, now);
		}
		for (ServerPlayer player : level.players()) {
			String power = power(player);
			if (power != null && !player.isSpectator()) {
				powerSeen(server, level, player, power, now);
			}
			if (!player.isSpectator()) {
				knownSeen(server, level, player, now);
			}
		}
		moon(server, level);
	}

	/** The rocks in the sky: stared at while they fall, run from where they land. */
	private static void sky(MinecraftServer server, ServerLevel level, long now, List<Villager> risen) {
		for (Entity e : level.getAllEntities()) {
			if (e instanceof Villager v && v.isAlive() && has(e, RISEN)) {
				risen.add(v);
				continue;
			}
			String kind = has(e, METEOR) ? METEOR : has(e, STAR) ? STAR : null;
			if (kind != null && e.isAlive()) {
				Rock rock = ROCKS.computeIfAbsent(e.getUUID(), id -> {
					Rock r = new Rock(kind, e.position());
					r.by = by(e);
					return r;
				});
				rock.at = e.position();
				rock.seen = now;
				watchSky(server, level, e, rock, now);
			}
		}
		for (var it = ROCKS.entrySet().iterator(); it.hasNext(); ) {
			Rock rock = it.next().getValue();
			if (rock.seen < now) {
				it.remove();
				landed(server, level, rock, now);
			}
		}
	}

	private static void watchSky(MinecraftServer server, ServerLevel level, Entity rock, Rock seen, long now) {
		AABB box = new AABB(rock.getX() - SKY_SEEN, level.getMinY(), rock.getZ() - SKY_SEEN, rock.getX() + SKY_SEEN, level.getMaxY(), rock.getZ() + SKY_SEEN);
		for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, box, e -> person(server, e))) {
			if (!level.canSeeSky(BlockPos.containing(p.getEyePosition()))) {
				continue;
			}
			lookAt(p, rock);
			// (Andy's destruction pick b2) watching it come down with its caster in sight, they know whose it is
			if (seen.by != null && !(p instanceof Player) && server.getPlayerList().getPlayer(seen.by) instanceof ServerPlayer caster
				&& caster.level() == level && caster.distanceToSqr(p) <= Strikes.TIE_RANGE * Strikes.TIE_RANGE && p.hasLineOfSight(caster)) {
				Strikes.tie(caster, p, now);
			}
			if (seen.criers.size() < SKY_CRIERS && !seen.criers.contains(p.getUUID()) && free(p, now)) {
				seen.criers.add(p.getUUID());
				say(level, p, p.isBaby() ? "child" : seen.kind, Speech.YELLOW, now);
			}
		}
	}

	/** It came down: those near run from the spot, one says where, and it's talked about. */
	private static void landed(MinecraftServer server, ServerLevel level, Rock rock, long now) {
		news(new News(rock.kind, BlockPos.containing(rock.at), now, Strikes.tiedName(server, rock.by, now)));
		LivingEntity talker = null;
		for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(rock.at)).inflate(IMPACT_TALK), e -> person(server, e))) {
			double d = p.position().distanceTo(rock.at);
			if (d < IMPACT_FRIGHT && p instanceof Villager v) {
				Frights.scare(level, v, rock.at);
			}
			if (talker == null && free(p, now)) {
				talker = p;
			}
		}
		if (talker != null) {
			say(level, talker, "landed", Speech.YELLOW, now);
		}
	}

	/** A power used where people can see it: they stare, and someone says what they saw. */
	private static void powerSeen(MinecraftServer server, ServerLevel level, ServerPlayer player, String power, long now) {
		LivingEntity talker = null;
		List<LivingEntity> saw = new ArrayList<>();
		for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(POWER_SEEN),
			e -> person(server, e) && e.hasLineOfSight(player))) {
			saw.add(p);
			lookAt(p, player);
			if (talker == null && free(p, now) && !(p instanceof Folk folk && folk.combatant() && folk.getTarget() != null)) {
				talker = p;
			}
		}
		// (Andy's pick D8) folk who know them take a side
		CrowdSides.seen(level, player, saw);
		if (talker == null || REMARKED.containsKey(player.getUUID())) {
			return;
		}
		REMARKED.put(player.getUUID(), now + POWER_TALK_GAP);
		String line = talker.isBaby() ? "child" : POWERS.contains(power) ? "power." + power : "power";
		say(level, talker, line, Speech.WHITE, now);
		news(new News(POWER + power, player.blockPosition(), now, Identities.shownName(player)));
	}

	/**
	 * (0.7.76) A neighbour back from the dead, going about their day: now and then someone sees something is wrong and
	 * says so; some panic, cry out and run, and the people around who see it run with them. It's talked about for days.
	 */
	private static void risenSeen(MinecraftServer server, ServerLevel level, Villager risen, long now) {
		RandomSource random = level.getRandom();
		if (!REMARKED.containsKey(risen.getUUID())) {
			for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, risen.getBoundingBox().inflate(RISEN_SEEN),
				e -> e != risen && person(server, e) && e.hasLineOfSight(risen))) {
				if (random.nextFloat() >= RISEN_NOTICE || !free(p, now)) {
					continue;
				}
				REMARKED.put(risen.getUUID(), now + RISEN_TALK_GAP);
				lookAt(p, risen);
				Component name = risen.getDisplayName();
				if (p.isBaby()) {
					sayOf(level, p, "risen.child", name, Speech.WHITE, now);
				} else if (p instanceof Villager v && random.nextFloat() < RISEN_PANIC) {
					sayOf(level, p, "fear.risen", name, Speech.RED, now);
					Frights.scare(level, v, risen.position());
					for (Villager other : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(PANIC_SPREAD),
						o -> o != v && o != risen && person(server, o) && o.hasLineOfSight(risen))) {
						if (random.nextFloat() < PANIC_FOLLOW) {
							Frights.scare(level, other, risen.position());
						}
					}
				} else {
					sayOf(level, p, "risen", name, Speech.WHITE, now);
				}
				news(new News(RISEN, risen.blockPosition(), now, name));
				return;
			}
		}
		if (!risen.isSleeping() && random.nextFloat() < RISEN_SELF_TALK && free(risen, now)) {
			// it doesn't know, or won't say
			say(level, risen, "risen.self", RISEN_VOICE, now);
		}
	}

	/** Under a strange moon, those out at night remark on it now and then. */
	private static void moon(MinecraftServer server, ServerLevel level) {
		Moons.Moon moon = Moons.now(server);
		if (moon == Moons.Moon.NONE || !level.isDarkOutside()) {
			return;
		}
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(32.0), e -> person(server, e))) {
				if (random.nextFloat() < MOON_TALK && free(p, now) && level.canSeeSky(BlockPos.containing(p.getEyePosition()))) {
					say(level, p, "moon." + moon.id(), Speech.WHITE, now);
				}
			}
		}
	}

	/**
	 * A villager just took fright at {@code monster}: if it's one of the strange ones (a symbiote, a shade, an alien), it
	 * cries out what it is, and that's talked about.
	 */
	static void cry(ServerLevel level, Villager v, LivingEntity monster, Faction f) {
		long now = level.getGameTime();
		if (!free(v, now)) {
			return;
		}
		String kind = null;
		if (monster instanceof ServerPlayer player) {
			kind = Aliens.fearedAs(player, f.id());
			if (kind == null && Tails.feared(player, v)) {
				// (0.7.10) a tail: a werewolf, surely, or worse
				say(level, v, "fear.tail", Speech.RED, now);
				return;
			}
		} else if (monstrous(monster)) {
			kind = monster instanceof Villager ? "host" : SYMBIOTE;
		} else if (Vampires.exposed(monster)) {
			// (0.7.0) a neighbour out hunting with red eyes
			Speech.say(level, v, Component.translatable(line("talk.jaymoskingdoms.vampire.cry", level.getRandom()), monster.getDisplayName()), Speech.RED, 24.0);
			SPOKE.put(v.getUUID(), now + TALK_GAP);
			return;
		}
		if (kind == null) {
			return;
		}
		if ("host".equals(kind)) {
			Speech.say(level, v, Component.translatable(line("talk.jaymoskingdoms.odd.fear.host", level.getRandom()), monster.getDisplayName()), Speech.RED, 24.0);
			SPOKE.put(v.getUUID(), now + TALK_GAP);
		} else {
			say(level, v, "fear." + strain(monster, kind), Speech.RED, now);
		}
		if (!Aliens.ALIEN.equals(kind)) {
			news(new News(SYMBIOTE.equals(kind) || "host".equals(kind) ? strain(monster, SYMBIOTE) : kind, monster.blockPosition(), now, null));
		}
	}

	/** {@code kind}, or for a symbiote the red or the white one's lines where Powers marks it so ({@link #SYMBIOTE_RED}). */
	static String strain(Entity e, String kind) {
		if (!SYMBIOTE.equals(kind)) {
			return kind;
		}
		return has(e, SYMBIOTE_RED) ? SYMBIOTE_RED : has(e, SYMBIOTE_WHITE) ? SYMBIOTE_WHITE : SYMBIOTE;
	}

	// ---- talk ----------------------------------------------------------------------------------------------------------

	/** A line of gossip about the nearest strange thing to {@code villager}, or null if nothing strange is near. */
	static @Nullable Component gossip(ServerLevel level, LivingEntity villager) {
		if (level.getRandom().nextFloat() >= GOSSIP_CHANCE) {
			return null;
		}
		News best = null;
		double bestD = NEWS_RANGE * NEWS_RANGE;
		for (News n : NEWS) {
			double d = n.pos().distSqr(villager.blockPosition());
			if (d < bestD) {
				bestD = d;
				best = n;
			}
		}
		if (best == null) {
			return null;
		}
		int blocks = Math.max(50, Math.round((float)Math.sqrt(bestD) / 50.0F) * 50);
		Component way = Sightings.direction(villager.blockPosition(), best.pos());
		if (best.kind().startsWith(POWER)) {
			String power = best.kind().substring(POWER.length());
			String family = POWERS.contains(power) ? "talk.jaymoskingdoms.gossip.odd.power." + power : "talk.jaymoskingdoms.gossip.odd.power";
			return Component.translatable(Rulers.herHere(line(family, level.getRandom()), villager), best.who() == null ? Component.literal("?") : best.who());
		}
		if (METEOR.equals(best.kind()) && best.who() != null) {
			// (Andy's destruction pick b2) they know whose it was
			return Component.translatable("talk.jaymoskingdoms.gossip.odd.meteor_by." + level.getRandom().nextInt(METEOR_BY_LINES), blocks, way, best.who());
		}
		return Component.translatable(line("talk.jaymoskingdoms.gossip.odd." + best.kind(), level.getRandom()), blocks, way);
	}

	private static void news(News news) {
		// one bit of news of a kind for each place: a second meteor in the same crater is the same story
		NEWS.removeIf(n -> n.kind().equals(news.kind()) && n.pos().closerThan(news.pos(), 48.0));
		NEWS.add(news);
		while (NEWS.size() > MAX_NEWS) {
			NEWS.removeFirst();
		}
	}

	private static boolean free(LivingEntity p, long now) {
		return !SPOKE.containsKey(p.getUUID()) || SPOKE.get(p.getUUID()) < now;
	}

	private static void say(ServerLevel level, LivingEntity p, String what, int color, long now) {
		SPOKE.put(p.getUUID(), now + TALK_GAP);
		Speech.say(level, p, Component.translatable(Rulers.herHere(line("talk.jaymoskingdoms.odd." + what, level.getRandom()), p)), color, 32.0);
	}

	/** A line about {@code who} (their name in it). */
	private static void sayOf(ServerLevel level, LivingEntity p, String what, Component who, int color, long now) {
		SPOKE.put(p.getUUID(), now + TALK_GAP);
		Speech.say(level, p, Component.translatable(Rulers.herHere(line("talk.jaymoskingdoms.odd." + what, level.getRandom()), p), who), color, 32.0);
	}

	/**
	 * The next line of {@code family} (its key, {@code .0} to {@code .11} after it): the lines are dealt like a shuffled
	 * deck, so each is said once before any is said again, and a new round never starts with the line just said.
	 */
	public static String line(String family, RandomSource random) {
		Deque<Integer> deck = DECKS.computeIfAbsent(family, f -> new ArrayDeque<>());
		if (deck.isEmpty()) {
			int[] order = new int[LINES];
			for (int i = 0; i < LINES; i++) {
				order[i] = i;
			}
			for (int i = LINES - 1; i > 0; i--) {
				int j = random.nextInt(i + 1);
				int t = order[i];
				order[i] = order[j];
				order[j] = t;
			}
			Integer last = LAST.get(family);
			if (last != null && order[0] == last) {
				order[0] = order[LINES - 1];
				order[LINES - 1] = last;
			}
			for (int i : order) {
				deck.add(i);
			}
		}
		int next = deck.poll();
		LAST.put(family, next);
		return family + "." + next;
	}

	/** {@code p} turns to stare at {@code at}. */
	private static void lookAt(LivingEntity p, Entity at) {
		if (p instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(at, true));
		} else if (p instanceof Mob mob) {
			mob.getLookControl().setLookAt(at, 30.0F, 30.0F);
		}
	}
}
