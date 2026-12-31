package com.jaymoskingdoms;

import com.jaymoskingdoms.Likes.Thing;
import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.night.undead.Reaper;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Wayfarers (Andy's Traveller NPC picks, docs/TravellerNPCs-Plan.md, patch 1; lore "Wayfarers"). Named folk between homes
 * who come up the path to a player's Home landmark ({@link Landmarks}) now and then, by day, and look the place over for
 * {@link #VISIT_TICKS}. Talk with them, give them what they like, and once they think well enough of you
 * ({@link #STAY_HEARTS}) ask them to stay on the hail wheel ({@link Hails.Act#ASK_STAY}): with a free bed near your Home
 * landmark, they take it and move in. Otherwise, at the end of their visit, they walk on.
 * <p>
 * Each is one of a fixed cast ({@link #CAST}: a name, a voice, MCA's personality, a temperament, what they like and their
 * calling), and each comes to a world once at a time: a wayfarer who walked on may come back after {@link #RETURN_DAYS}; one
 * who died is gone for good. Those who moved in spend their free hours ({@link Routines#freeOf}) at their host's other
 * landmarks, and talk about them by name.
 * <p>
 * What each calling does for their host: {@link WayfarerHelp}, {@link WayfarerNecromancer}, {@link WayfarerBreeds} and
 * {@link WayfarerCallings}. Each of the cast has a fixed look ({@link WayfarerLooks}), put on when they first come.
 */
public final class Wayfarers {
	// ===== the knobs ================================================================================================
	/** How often arrivals are looked at (ticks), and the chance each look for each player with a Home landmark near. */
	static final int ARRIVE_EVERY = 1200;
	static final float ARRIVE_CHANCE = 0.2F;
	/** Days between one wayfarer and the next at one player's home (the least, then up to {@link #ARRIVE_SPREAD} more), and before the first. */
	static final int ARRIVE_DAYS = 2, ARRIVE_SPREAD = 2, FIRST_DAYS = 1;
	/** How near their Home landmark a player must be for anyone to come (blocks), and how far off a wayfarer turns up. */
	static final double NEAR_HOME = 64.0;
	static final int COME_FROM = 28, COME_TO = 40;
	/** How long a visit lasts (ticks), how far a visitor wanders from the Home landmark before heading back. */
	static final long VISIT_TICKS = 24000L * 3;
	static final double VISIT_ROAM = 16.0;
	/** Days before one who walked on may come back. */
	static final int RETURN_DAYS = 10;
	/** (Andy's pick r3) The most who live at one Home landmark, beds permitting. */
	static final int HOME_MOST = 8;
	/** MCA's hearts a wayfarer must have for you before they'll stay. */
	static final int STAY_HEARTS = 20;
	/** Hearts the move itself is worth. */
	static final int MOVED_HEARTS = 5;
	/** How far from their home a settled wayfarer goes to a landmark (blocks), how near is there, how long they stay (ticks). */
	static final double LIFE_RANGE = 96.0, AT = 3.0;
	static final long OUTING_TICKS = 1800L;
	/** One check in this many, a visitor or a settled wayfarer near a player says something unasked. */
	static final int IDLE_ODDS = 90;
	/** How far their words carry, and how near a player must be to be greeted on arrival. */
	static final double SPEECH_RANGE = 12.0, GREET_RANGE = 10.0;
	/** The chance a wayfarer already carries their gift when they first come (Andy, 2026-12-06: "15%"). */
	static final float CARRY_CHANCE = 0.15F;
	/** One check in this many (a check a second), one who stays with you and lacks their gift grows into it: about one day in 20. */
	static final int GROW_ODDS = 24000;
	/** The level a spirit starts at in a wayfarer who carries or grows into it, and the Valor they wake with. */
	static final int GIFT_SPIRIT_LEVEL = 1;
	static final float GIFT_VALOR = ValorFolk.COMMON_MIN;
	// ================================================================================================================

	static final String TAG = "jaymoskingdoms.wayfarer";
	/** Lines each kind of moment has, by voice ({@code wayfarer.jaymoskingdoms.<voice>.<moment>.<n>}). */
	static final int IDLE = 4, YES = 3, NOT_YET = 3, NO_BED = 2, REFUSE = 2, AGAIN = 2, MENTION = 4, FULL = 2;
	/** Lines each kind of landmark has ({@code wayfarer.jaymoskingdoms.at.<kind>.<n>}). */
	static final int AT_LINES = 3;

	/** How they talk (Andy, 2026-12-06: the video's personalities are the wayfarers' voices, Sassy in). */
	public enum Voice {
		SUNNY, ELEGANT, NIGHT_OWL, TOUGH, ENERGETIC, STUPID, SASSY;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/**
	 * What a wayfarer may carry, or grow into while they stay with you (Andy's notes on the voices, 2026-12-06): one of the five
	 * spirits ({@link com.jaymoskingdoms.spirits.Spirits}), a Valor of their own ({@link Valor}), or the Reaper ({@link Reaper}).
	 */
	public enum Gift {
		GRIMSBY, VARRO, AMBROSE, THESSALY, QUIET, VALOR, REAPER;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		static @Nullable Gift of(String key) {
			for (Gift g : values()) {
				if (g.key().equals(key)) {
					return g;
				}
			}
			return null;
		}

		/** The spirit's kind ({@link com.jaymoskingdoms.spirits.Spirits#GRIMSBY}...), or -1 for Valor and the Reaper. */
		int spirit() {
			return switch (this) {
				case GRIMSBY -> com.jaymoskingdoms.spirits.Spirits.GRIMSBY;
				case VARRO -> com.jaymoskingdoms.spirits.Spirits.VARRO;
				case AMBROSE -> com.jaymoskingdoms.spirits.Spirits.AMBROSE;
				case THESSALY -> com.jaymoskingdoms.spirits.Spirits.THESSALY;
				case QUIET -> com.jaymoskingdoms.spirits.Spirits.QUIET;
				case VALOR, REAPER -> -1;
			};
		}
	}

	/**
	 * One of the cast: id, name, a woman or not, voice, MCA's personality, temperament, calling, what they like, the gifts
	 * they may carry or grow into (one of them, picked at random), and whether they always carry one.
	 */
	record Wayfarer(String id, String name, boolean female, Voice voice, String personality, Temperament temperament, String calling,
		Likes.Profile likes, List<Gift> gifts, boolean born) {
	}

	/** The cast. Their voices' lines are Claude's, approved by Andy voice by voice (2026-12-06 answer 3). */
	static final List<Wayfarer> CAST = List.of(
		new Wayfarer("bertrand", "Bertrand Ashe", false, Voice.TOUGH, "crabby", Temperament.BRAVE, "champion",
			new Likes.Profile(Thing.ARMOURED, Thing.CALM, Thing.FLIRTY, Thing.FINE, Thing.FOOD, Thing.DRINK),
			List.of(Gift.VARRO), false),
		new Wayfarer("maud", "Maud Fennick", true, Voice.SUNNY, "friendly", Temperament.KINDHEARTED, "nurse",
			new Likes.Profile(Thing.CALM, Thing.PLAIN, Thing.SCARY, Thing.ARMOURED, Thing.FLOWERS, Thing.SWEETS),
			List.of(Gift.THESSALY, Gift.AMBROSE), false),
		new Wayfarer("corwin", "Corwin Vale", false, Voice.ENERGETIC, "extroverted", Temperament.CHEERFUL, "explorer",
			new Likes.Profile(Thing.FUNNY, Thing.PLAIN, Thing.CALM, Thing.FINE, Thing.TOOLS, Thing.FOOD),
			List.of(Gift.VALOR, Gift.GRIMSBY), false),
		new Wayfarer("rosamund", "Rosamund Thorne", true, Voice.ELEGANT, "peaceful", Temperament.PROUD, "guide",
			new Likes.Profile(Thing.FINE, Thing.CALM, Thing.SCARY, Thing.PLAIN, Thing.BOOKS, Thing.FINERY),
			List.of(Gift.VALOR, Gift.QUIET), false),
		new Wayfarer("wren", "Wren Halloway", true, Voice.NIGHT_OWL, "relaxed", Temperament.DUTIFUL, "dog_whisperer",
			new Likes.Profile(Thing.CALM, Thing.PLAIN, Thing.SCARY, Thing.FINE, Thing.FOOD, Thing.TOYS),
			List.of(), false),
		new Wayfarer("margery", "Margery Crowle", true, Voice.SASSY, "playful", Temperament.HOTHEADED, "necromancer",
			new Likes.Profile(Thing.FUNNY, Thing.SCARY, Thing.CALM, Thing.PLAIN, Thing.GEMS, Thing.DRINK),
			// (Andy: the Necromancer "has a reaper spirit, and death magic")
			List.of(Gift.REAPER), true),
		// (Andy's patch 6 pick d5: the Cat Fanatic, "a woman who has lost count of her cats", in the Stupid voice: a sweet
		// scatterbrain, never mocked)
		new Wayfarer("tansy", "Tansy Purcell", true, Voice.STUPID, "odd", Temperament.CHEERFUL, "cat_fanatic",
			new Likes.Profile(Thing.FUNNY, Thing.CALM, Thing.SCARY, Thing.ARMOURED, Thing.FOOD, Thing.TOYS),
			List.of(), false),
		// (Andy's patch 8 picks r1-r4: the cast to 24, spread over the seven voices; six new callings, each with its help
		// (WayfarerCallings), the rest sharing the first seven)
		new Wayfarer("linnet", "Linnet Ashby", true, Voice.ENERGETIC, "extroverted", Temperament.CHEERFUL, "musician",
			new Likes.Profile(Thing.FUNNY, Thing.FLIRTY, Thing.SCARY, Thing.ARMOURED, Thing.FINERY, Thing.SWEETS),
			List.of(), false),
		new Wayfarer("odo", "Odo Pellham", false, Voice.SUNNY, "friendly", Temperament.KINDHEARTED, "cook",
			new Likes.Profile(Thing.CALM, Thing.PLAIN, Thing.SCARY, Thing.FINE, Thing.FOOD, Thing.DRINK),
			List.of(), false),
		new Wayfarer("hazel", "Hazel Ditchley", true, Voice.SUNNY, "peaceful", Temperament.CHEERFUL, "gardener",
			new Likes.Profile(Thing.CALM, Thing.PLAIN, Thing.ARMOURED, Thing.SCARY, Thing.FLOWERS, Thing.TOOLS),
			List.of(), false),
		new Wayfarer("gideon", "Gideon Clay", false, Voice.TOUGH, "introverted", Temperament.DUTIFUL, "mender",
			new Likes.Profile(Thing.CALM, Thing.PLAIN, Thing.FLIRTY, Thing.FINE, Thing.TOOLS, Thing.GEMS),
			List.of(), false),
		new Wayfarer("aldous", "Aldous Penwright", false, Voice.ELEGANT, "peaceful", Temperament.DEVOUT, "storyteller",
			new Likes.Profile(Thing.FUNNY, Thing.CALM, Thing.ARMOURED, Thing.PLAIN, Thing.BOOKS, Thing.DRINK),
			List.of(Gift.AMBROSE), false),
		new Wayfarer("brennan", "Brennan Hobb", false, Voice.NIGHT_OWL, "introverted", Temperament.SUSPICIOUS, "hunter",
			new Likes.Profile(Thing.CALM, Thing.ARMOURED, Thing.FLIRTY, Thing.FINE, Thing.FOOD, Thing.TOOLS),
			List.of(Gift.GRIMSBY), false),
		new Wayfarer("agnes", "Agnes Stoutwell", true, Voice.TOUGH, "upbeat", Temperament.BRAVE, "champion",
			new Likes.Profile(Thing.ARMOURED, Thing.FUNNY, Thing.FLIRTY, Thing.FINE, Thing.DRINK, Thing.FOOD),
			List.of(Gift.VARRO), false),
		new Wayfarer("rowena", "Rowena Blackwood", true, Voice.SASSY, "flirty", Temperament.HOTHEADED, "champion",
			new Likes.Profile(Thing.ARMOURED, Thing.FLIRTY, Thing.CALM, Thing.PLAIN, Thing.FINERY, Thing.DRINK),
			List.of(Gift.VALOR), false),
		new Wayfarer("elspeth", "Elspeth Moor", true, Voice.NIGHT_OWL, "sensitive", Temperament.KINDHEARTED, "nurse",
			new Likes.Profile(Thing.CALM, Thing.PLAIN, Thing.SCARY, Thing.FUNNY, Thing.FLOWERS, Thing.BOOKS),
			List.of(Gift.THESSALY), false),
		new Wayfarer("piers", "Piers Cotton", false, Voice.STUPID, "friendly", Temperament.KINDHEARTED, "nurse",
			new Likes.Profile(Thing.FUNNY, Thing.CALM, Thing.SCARY, Thing.FINE, Thing.SWEETS, Thing.TOYS),
			List.of(), false),
		new Wayfarer("kit", "Kit Farrow", true, Voice.ENERGETIC, "upbeat", Temperament.BRAVE, "explorer",
			new Likes.Profile(Thing.FUNNY, Thing.ARMOURED, Thing.CALM, Thing.FINE, Thing.TOOLS, Thing.FOOD),
			List.of(Gift.VALOR), false),
		new Wayfarer("lambert", "Lambert Quill", false, Voice.SASSY, "greedy", Temperament.GREEDY, "explorer",
			new Likes.Profile(Thing.FUNNY, Thing.FINE, Thing.PLAIN, Thing.CALM, Thing.GEMS, Thing.DRINK),
			List.of(), false),
		new Wayfarer("beatrix", "Beatrix Lowe", true, Voice.ELEGANT, "introverted", Temperament.PROUD, "guide",
			new Likes.Profile(Thing.FINE, Thing.CALM, Thing.FUNNY, Thing.ARMOURED, Thing.BOOKS, Thing.GEMS),
			List.of(Gift.QUIET), false),
		new Wayfarer("edmund", "Edmund Tarr", false, Voice.TOUGH, "crabby", Temperament.SUSPICIOUS, "guide",
			new Likes.Profile(Thing.PLAIN, Thing.ARMOURED, Thing.FLIRTY, Thing.FUNNY, Thing.DRINK, Thing.BOOKS),
			List.of(), false),
		new Wayfarer("jory", "Jory Pike", false, Voice.STUPID, "upbeat", Temperament.CHEERFUL, "dog_whisperer",
			new Likes.Profile(Thing.FUNNY, Thing.PLAIN, Thing.FINE, Thing.SCARY, Thing.FOOD, Thing.TOYS),
			List.of(), false),
		new Wayfarer("mabel", "Mabel Thistlewood", true, Voice.SUNNY, "relaxed", Temperament.TIMID, "cat_fanatic",
			new Likes.Profile(Thing.CALM, Thing.FUNNY, Thing.SCARY, Thing.ARMOURED, Thing.SWEETS, Thing.TOYS),
			List.of(), false),
		// (a second necromancer: like Margery, he always carries the Reaper)
		new Wayfarer("silas", "Silas Grimshaw", false, Voice.NIGHT_OWL, "gloomy", Temperament.GLOOMY, "necromancer",
			new Likes.Profile(Thing.SCARY, Thing.CALM, Thing.FUNNY, Thing.FINE, Thing.GEMS, Thing.BOOKS),
			List.of(Gift.REAPER), true));

	/** Where each of the cast stands in this world. */
	static final int VISITING = 1, STAYING = 2, GONE = 3, DEAD = 4;

	/**
	 * One wayfarer's state: {@code state}, their body ("" none), their host ("" none), the host's Home landmark, since when,
	 * the gift they carry ({@link Gift#key}, "" none; "-" not yet weighed), kept between visits, and (once {@link #DEAD}) the
	 * state they died in, for if they're raised ({@link RisenSelves}).
	 */
	record Stay(int state, String body, String host, BlockPos home, long since, String gift, int was) {
		Stay(int state, String body, String host, BlockPos home, long since, String gift) {
			this(state, body, host, home, since, gift, 0);
		}

		static final Codec<Stay> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("state").forGetter(Stay::state),
				Codec.STRING.optionalFieldOf("body", "").forGetter(Stay::body),
				Codec.STRING.optionalFieldOf("host", "").forGetter(Stay::host),
				BlockPos.CODEC.optionalFieldOf("home", BlockPos.ZERO).forGetter(Stay::home),
				Codec.LONG.optionalFieldOf("since", 0L).forGetter(Stay::since),
				Codec.STRING.optionalFieldOf("gift", "-").forGetter(Stay::gift),
				Codec.INT.optionalFieldOf("was", 0).forGetter(Stay::was))
			.apply(i, Stay::new));

		@Nullable UUID bodyId() {
			try {
				return this.body.isEmpty() ? null : UUID.fromString(this.body);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
	}

	/** Each of the cast met in this world, by id. Kept on the Overworld. */
	static final AttachmentType<Map<String, Stay>> STAYS = AttachmentRegistry.create(JaymosKingdoms.id("wayfarers"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Stay.CODEC)));
	/** When each player's home may next have a wayfarer come (game time), by player id. Kept on the Overworld. */
	static final AttachmentType<Map<String, Long>> NEXT = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_next"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** A settled wayfarer's outing: the landmark, when they reached it (-1 on the way), and whether it's to keep a feast. */
	private record Outing(BlockPos post, long reached, boolean feast) {
		Outing(BlockPos post, long reached) {
			this(post, reached, false);
		}
	}

	private static final Map<UUID, Outing> OUTINGS = new HashMap<>();
	/** Visitors who have greeted their host. */
	private static final Set<UUID> GREETED = new HashSet<>();
	/** "player|wayfarer" → the day they were last asked to stay. */
	private static final Map<String, Long> ASKED = new HashMap<>();

	private Wayfarers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			int tick = server.getTickCount();
			if (tick % 20 != 0) {
				return;
			}
			ServerLevel level = Factions.level(server);
			if (level.players().isEmpty()) {
				return;
			}
			WayfarerHelp.refresh(level);
			lives(level);
			WayfarerCallings.tick(level);
			WayfarerBonds.tick(level, tick);
			if (tick % WayfarerHelp.REACHED_EVERY == 0) {
				for (ServerPlayer player : level.players()) {
					WayfarerHelp.reached(player);
				}
			}
			if (tick % ARRIVE_EVERY == 0) {
				arrivals(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OUTINGS.clear();
			GREETED.clear();
			WayfarerHelp.clear();
			WayfarerNecromancer.clear();
			WayfarerCallings.clear();
			ASKED.clear();
		});
		// one who dies is gone for good (Andy's pick "NPCs die for good"; the downed aren't dead), unless the Necromancer raises
		// them: their body's id and the state they died in are kept for that ({@link #cameBack})
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (is(entity) && entity.level() instanceof ServerLevel level) {
				Wayfarer w = cast(entity);
				Stay s = w == null ? null : stays(level).get(w.id());
				if (s != null && entity.getUUID().equals(s.bodyId()) && s.state() != DEAD) {
					set(level, w.id(), new Stay(DEAD, s.body(), s.host(), s.home(), level.getGameTime(), s.gift(), s.state()));
					OUTINGS.remove(entity.getUUID());
					GREETED.remove(entity.getUUID());
					JaymosKingdoms.LOGGER.info("The wayfarer {} has died", w.name());
					// (their friends mourn them: WayfarerBonds)
					WayfarerBonds.died(level, w);
				}
			}
		});
		// a wayfarer's body that isn't the one the world keeps for them (a copy from an old save) walks out of it
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (!is(entity) || !(world instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
				return;
			}
			Wayfarer w = cast(entity);
			Stay s = w == null ? null : stays(level).get(w.id());
			if (s == null || !entity.getUUID().equals(s.bodyId()) || s.state() == GONE || s.state() == DEAD) {
				McaCompat.vanish(entity);
			} else if (entity instanceof Villager v) {
				WayfarerDays.tidy(v);
				// (one who came before their look was fixed puts it on now)
				WayfarerLooks.dress(level, v, w);
			}
		});
	}

	// ---- who they are ----------------------------------------------------------------------------------------------

	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** Which of the cast {@code e} is, or null. */
	static @Nullable Wayfarer cast(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(TAG + ".")) {
				return byId(tag.substring(TAG.length() + 1));
			}
		}
		return null;
	}

	static @Nullable Wayfarer byId(String id) {
		for (Wayfarer w : CAST) {
			if (w.id().equals(id)) {
				return w;
			}
		}
		return null;
	}

	/** What a wayfarer likes ({@link Likes}): their own, fixed in the cast; null for anyone else. */
	static Likes.@Nullable Profile likes(LivingEntity who) {
		if (!is(who)) {
			return null;
		}
		Wayfarer w = cast(who);
		return w == null ? null : w.likes();
	}

	static Map<String, Stay> stays(ServerLevel level) {
		Map<String, Stay> m = level.getAttached(STAYS);
		return m == null ? Map.of() : m;
	}

	private static void set(ServerLevel level, String id, Stay stay) {
		Map<String, Stay> m = new HashMap<>(stays(level));
		m.put(id, stay);
		level.setAttached(STAYS, Map.copyOf(m));
	}

	private static long nextFor(ServerLevel level, UUID player) {
		Map<String, Long> m = level.getAttached(NEXT);
		Long at = m == null ? null : m.get(player.toString());
		return at == null ? -1L : at;
	}

	private static void setNext(ServerLevel level, UUID player, long at) {
		Map<String, Long> m = level.getAttached(NEXT);
		Map<String, Long> out = m == null ? new HashMap<>() : new HashMap<>(m);
		out.put(player.toString(), at);
		level.setAttached(NEXT, Map.copyOf(out));
	}

	private static long days(RandomSource random, int least, int spread) {
		return 24000L * least + (spread > 0 ? random.nextInt(24000 * spread) : 0);
	}

	// ---- coming ----------------------------------------------------------------------------------------------------

	/** By day, now and then, a wayfarer comes up the path to the Home landmark of a player near it. */
	private static void arrivals(ServerLevel level) {
		if (!level.isBrightOutside()) {
			return;
		}
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (player.isCreative() || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Landmarks.Mark home = nearestHome(level, player);
			if (home == null) {
				continue;
			}
			long next = nextFor(level, player.getUUID());
			if (next < 0L) {
				// (the first time they've a home: someone comes in a day or so)
				setNext(level, player.getUUID(), now + days(random, FIRST_DAYS, 1));
				continue;
			}
			if (now < next || random.nextFloat() >= ARRIVE_CHANCE || visiting(level, player.getUUID())) {
				continue;
			}
			Wayfarer w = pick(level, now, random);
			if (w == null) {
				continue;
			}
			if (come(level, w, player, home, random)) {
				setNext(level, player.getUUID(), now + days(random, ARRIVE_DAYS, ARRIVE_SPREAD));
				return;
			}
		}
	}

	private static Landmarks.@Nullable Mark nearestHome(ServerLevel level, ServerPlayer player) {
		Landmarks.Mark best = null;
		double bestD = NEAR_HOME * NEAR_HOME;
		for (Landmarks.Mark m : Landmarks.homes(level, player.getUUID())) {
			double d = m.pos().distSqr(player.blockPosition());
			if (d <= bestD) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	/** Someone is visiting {@code player}'s home now. */
	private static boolean visiting(ServerLevel level, UUID player) {
		for (Stay s : stays(level).values()) {
			if (s.state() == VISITING && s.host().equals(player.toString())) {
				return true;
			}
		}
		return false;
	}

	/** One of the cast free to come: never met first, then those who walked on long enough ago. */
	private static @Nullable Wayfarer pick(ServerLevel level, long now, RandomSource random) {
		Map<String, Stay> stays = stays(level);
		List<Wayfarer> fresh = new ArrayList<>(), back = new ArrayList<>();
		for (Wayfarer w : CAST) {
			Stay s = stays.get(w.id());
			if (s == null) {
				fresh.add(w);
			} else if (s.state() == GONE && now - s.since() >= 24000L * RETURN_DAYS) {
				back.add(w);
			}
		}
		List<Wayfarer> from = fresh.isEmpty() ? back : fresh;
		return from.isEmpty() ? null : from.get(random.nextInt(from.size()));
	}

	private static boolean come(ServerLevel level, Wayfarer w, ServerPlayer host, Landmarks.Mark home, RandomSource random) {
		BlockPos at = null;
		for (int tries = 0; tries < 8 && at == null; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = COME_FROM + random.nextInt(COME_TO - COME_FROM);
			BlockPos column = BlockPos.containing(home.pos().getX() + Math.cos(angle) * r, home.pos().getY(), home.pos().getZ() + Math.sin(angle) * r);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (level.getFluidState(ground.below()).isEmpty() && Math.abs(ground.getY() - home.pos().getY()) < 24) {
				at = ground;
			}
		}
		if (at == null) {
			return false;
		}
		Villager v = McaCompat.wayfarer(level, Vec3.atBottomCenterOf(at), w.name(), w.female(), w.personality());
		if (v == null) {
			return false;
		}
		v.addTag(TAG);
		v.addTag(TAG + "." + w.id());
		v.setAttached(Temperaments.TEMPERAMENT, w.temperament().key());
		// (Valor comes to them only as their gift, never by the villagers' own weighing)
		v.addTag(ValorFolk.ROLLED);
		BehaviorUtils.setWalkAndLookTargetMemories(v, home.pos(), 0.5F, 2);
		Stay was = stays(level).get(w.id());
		String gift = was == null ? "-" : was.gift();
		if ("-".equals(gift)) {
			// (first time here: weighed once, and kept between visits)
			gift = w.born() || random.nextFloat() < CARRY_CHANCE ? pickGift(w, random) : "";
		}
		bestow(level, v, Gift.of(gift));
		// (their own fixed look: Andy's pick r2)
		WayfarerLooks.dress(level, v, w);
		set(level, w.id(), new Stay(VISITING, v.getUUID().toString(), host.getUUID().toString(), home.pos(), level.getGameTime(), gift));
		JaymosKingdoms.LOGGER.info("The wayfarer {} comes up the road to {}'s home", w.name(), host.getName().getString());
		return true;
	}

	// ---- their days ------------------------------------------------------------------------------------------------

	private static void lives(ServerLevel level) {
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		for (Map.Entry<String, Stay> e : stays(level).entrySet()) {
			Stay s = e.getValue();
			Wayfarer w = byId(e.getKey());
			UUID id = s.bodyId();
			if (w == null || id == null || (s.state() != VISITING && s.state() != STAYING)) {
				continue;
			}
			if (!(level.getEntity(id) instanceof Villager v) || !v.isAlive()) {
				// (unloaded: they keep where they are till it loads again)
				continue;
			}
			if (s.state() == VISITING) {
				visit(level, w, s, v, now);
			} else {
				grow(level, w, s, v);
				// (the Dog Whisperer and the Cat Fanatic bring their host a young one once a week)
				WayfarerBreeds.week(level, w, v, host(level, s));
				// (the Necromancer fights a monster on the home before anything else)
				if ("necromancer".equals(w.calling()) && WayfarerNecromancer.fight(level, v, s, now)) {
					endOuting(v);
					continue;
				}
				// (the cook's meals, the gardener's tending, the hunter's day out, in their working hours)
				if (WayfarerCallings.work(level, w, s, v, now, t)) {
					endOuting(v);
					continue;
				}
				settled(level, w, s, v, now, t);
			}
		}
	}

	/** A visitor looks the place over, greets their host, keeps near the Home landmark, and walks on when their time is up. */
	private static void visit(ServerLevel level, Wayfarer w, Stay s, Villager v, long now) {
		ServerPlayer host = host(level, s);
		if (now - s.since() > VISIT_TICKS && level.getNearestPlayer(v, 24.0) == null) {
			set(level, w.id(), new Stay(GONE, "", s.host(), s.home(), now, s.gift()));
			GREETED.remove(v.getUUID());
			McaCompat.vanish(v);
			JaymosKingdoms.LOGGER.info("The wayfarer {} walks on", w.name());
			return;
		}
		if (!Routines.idle(v)) {
			return;
		}
		if (host != null && !GREETED.contains(v.getUUID()) && v.distanceToSqr(host) < GREET_RANGE * GREET_RANGE) {
			GREETED.add(v.getUUID());
			v.getLookControl().setLookAt(host);
			if (!Introductions.wary(host, v)) {
				Speech.sayTo(level, v, host, Component.translatable("wayfarer.jaymoskingdoms." + w.id() + ".hello"), Speech.WHITE);
				return;
			}
		}
		WayfarerFeasts.tell(level, w, s, v);
		Feasts.Feast feast = WayfarerFeasts.keeping(level);
		if (feast != null && Landmarks.at(level, s.home()) != null) {
			// (a visitor keeps the feast at the Home landmark with the rest)
			if (v.position().closerThan(Vec3.atBottomCenterOf(s.home()), WayfarerFeasts.AT_FEAST)) {
				WayfarerFeasts.keep(level, w, s, v, feast, s.home());
			} else if (v.getNavigation().isDone()) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, Construction.standable(level, s.home(), 3), 0.5F, 2);
			}
			return;
		}
		if (!v.position().closerThan(Vec3.atBottomCenterOf(s.home()), VISIT_ROAM) && v.getNavigation().isDone()) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, Construction.standable(level, s.home(), 3), 0.5F, 2);
		} else if (level.getRandom().nextInt(IDLE_ODDS) == 0 && level.getNearestPlayer(v, SPEECH_RANGE) != null) {
			say(level, v, w, "idle", IDLE);
		}
	}

	/**
	 * (from {@link RisenSelves#raise}) {@code body}, raised from the body of {@code was}: if that was a wayfarer who died and the
	 * body lost who they were (it kept only its id), they're marked as that wayfarer again, and named.
	 */
	public static void knownBy(ServerLevel level, Entity body, UUID was) {
		if (is(body)) {
			return;
		}
		for (Map.Entry<String, Stay> e : stays(Factions.level(level.getServer())).entrySet()) {
			Wayfarer w = byId(e.getKey());
			if (w != null && e.getValue().state() == DEAD && was.equals(e.getValue().bodyId())) {
				body.addTag(TAG);
				body.addTag(TAG + "." + w.id());
				if (!body.hasCustomName()) {
					body.setCustomName(Component.literal(w.name()));
				}
				body.setAttached(Temperaments.TEMPERAMENT, w.temperament().key());
				return;
			}
		}
	}

	/**
	 * (from {@link RisenSelves#raise}, before the body is added) A wayfarer raised from their body takes up their place in the
	 * world again, as it was when they died: living with their host, or visiting (a fresh visit). Anyone else: nothing.
	 */
	public static void cameBack(ServerLevel level, Entity body) {
		if (!is(body)) {
			return;
		}
		ServerLevel home = Factions.level(level.getServer());
		Wayfarer w = cast(body);
		Stay s = w == null ? null : stays(home).get(w.id());
		if (s == null || s.state() != DEAD) {
			return;
		}
		int state = s.was() == STAYING || s.was() == 0 && !s.host().isEmpty() ? STAYING : VISITING;
		set(home, w.id(), new Stay(state, body.getUUID().toString(), s.host(), s.home(), home.getGameTime(), s.gift()));
		JaymosKingdoms.LOGGER.info("The wayfarer {} is back, Reaper-risen", w.name());
	}

	// ---- their gifts -------------------------------------------------------------------------------------------------

	/** One of {@code w}'s gifts, at random, as its key ("" if they have none). */
	private static String pickGift(Wayfarer w, RandomSource random) {
		return w.gifts().isEmpty() ? "" : w.gifts().get(random.nextInt(w.gifts().size())).key();
	}

	/**
	 * One who stays with you and doesn't carry their gift yet grows into it in time ({@link #GROW_ODDS}; Andy: "can develop it
	 * if they stay with you").
	 */
	private static void grow(ServerLevel level, Wayfarer w, Stay s, Villager v) {
		if (w.gifts().isEmpty() || Gift.of(s.gift()) != null || level.getRandom().nextInt(GROW_ODDS) != 0) {
			return;
		}
		String gift = pickGift(w, level.getRandom());
		bestow(level, v, Gift.of(gift));
		set(level, w.id(), new Stay(s.state(), s.body(), s.host(), s.home(), s.since(), gift));
		JaymosKingdoms.LOGGER.info("The wayfarer {} grows into {}", w.name(), gift);
	}

	/** Gives {@code v} the gift, if they don't carry it already: a spirit at {@link #GIFT_SPIRIT_LEVEL}, a fresh Valor, or the Reaper. */
	private static void bestow(ServerLevel level, Villager v, @Nullable Gift gift) {
		if (gift == null) {
			return;
		}
		if (gift.spirit() >= 0) {
			if (v.getAttached(com.jaymoskingdoms.spirits.Spirits.SPIRIT) == null) {
				v.setAttached(com.jaymoskingdoms.spirits.Spirits.SPIRIT, com.jaymoskingdoms.spirits.SpiritState.fresh(gift.spirit(), 50)
					.withLevel(GIFT_SPIRIT_LEVEL, 0).withOut(false));
			}
		} else if (gift == Gift.VALOR) {
			if (v.getAttached(Valor.VALOR) == null) {
				v.setAttached(Valor.VALOR, ValorFolk.born(level, v, GIFT_VALOR));
				ValorFolk.track(v);
			}
		} else if (!Reaper.has(v)) {
			v.setAttached(Reaper.REAPER, new Reaper.State(0, Production.day(level.getServer()), -1L, 0, 0L, 0, 0L));
		}
	}

	/** A settled wayfarer goes to their host's landmarks in their free hours, and talks of them. */
	private static void settled(ServerLevel level, Wayfarer w, Stay s, Villager v, long now, long t) {
		Outing o = OUTINGS.get(v.getUUID());
		WayfarerFeasts.tell(level, w, s, v);
		// (a feast takes the day off work, and Midsummer's runs on after dark: WayfarerFeasts)
		Feasts.Feast feast = WayfarerFeasts.keeping(level);
		boolean feasting = feast != null && Landmarks.at(level, s.home()) != null;
		if (!feasting && (!Routines.freeOf(v, t) || !level.isBrightOutside()) || HearthDays.busy(v)) {
			endOuting(v);
			return;
		}
		RandomSource random = level.getRandom();
		if (o != null && (Landmarks.at(level, o.post()) == null || feasting != o.feast())) {
			// (the post was taken down; or a feast began or ended, and they go to it or leave it)
			endOuting(v);
			o = null;
		}
		if (o == null && feasting) {
			// (on a feast day, everyone gathers at the Home landmark)
			o = new Outing(s.home(), -1L, true);
			OUTINGS.put(v.getUUID(), o);
		}
		if (o == null) {
			UUID host = hostId(s);
			List<Landmarks.Mark> marks = host == null ? List.of() : Landmarks.owned(level, host, s.home(), LIFE_RANGE, null);
			marks.removeIf(m -> m.pos().closerThan(v.blockPosition(), AT * 2));
			if (marks.isEmpty()) {
				if (random.nextInt(IDLE_ODDS) == 0 && level.getNearestPlayer(v, SPEECH_RANGE) != null) {
					say(level, v, w, "idle", IDLE);
				}
				return;
			}
			// (a Musician goes to play at the music hall, mostly; WayfarerCallings)
			Landmarks.Mark to = null;
			if ("musician".equals(w.calling()) && random.nextInt(4) != 0) {
				for (Landmarks.Mark m : marks) {
					if (m.kind() == Landmarks.Kind.MUSIC_HALL) {
						to = m;
						break;
					}
				}
			}
			// (to a friend's or sweetheart's landmark, mostly; never to a foe's: WayfarerBonds)
			if (to == null) {
				to = WayfarerBonds.prefer(level, w, marks);
			}
			if (to == null) {
				if (marks.isEmpty()) {
					return;
				}
				to = marks.get(random.nextInt(marks.size()));
			}
			o = new Outing(to.pos(), -1L);
			OUTINGS.put(v.getUUID(), o);
		}
		Landmarks.Mark mark = Landmarks.at(level, o.post());
		if (mark == null) {
			return;
		}
		if (o.reached() < 0L) {
			if (v.position().closerThan(Vec3.atBottomCenterOf(o.post()), feasting ? WayfarerFeasts.AT_FEAST : AT)) {
				OUTINGS.put(v.getUUID(), new Outing(o.post(), now, o.feast()));
				v.getNavigation().stop();
				if (!feasting && !WayfarerBonds.mourns(level, w.id())) {
					// (one mourning a friend takes up no pastime)
					WayfarerDays.start(level, v, w.voice(), mark.kind(), o.post());
				}
			} else {
				BehaviorUtils.setWalkAndLookTargetMemories(v, Construction.standable(level, o.post(), 3), 0.5F, 2);
			}
			return;
		}
		if (feasting) {
			// (keeping the feast: they stay at it as long as it's kept)
			WayfarerFeasts.keep(level, w, s, v, feast, o.post());
			return;
		}
		if (now - o.reached() > OUTING_TICKS) {
			endOuting(v);
			return;
		}
		// there: at their pastime, now and then a word about the place, or about another of the host's places
		int doing = WayfarerDays.step(level, v) ? WayfarerDays.doing(v) : WayfarerDays.NONE;
		if (doing == WayfarerDays.PLAY) {
			// (a player keeps to their tune; a Musician's at the music hall is its real song, heard round it)
			if ("musician".equals(w.calling()) && mark.kind() == Landmarks.Kind.MUSIC_HALL) {
				WayfarerCallings.played(level, v, mark, now);
			}
			return;
		}
		if (doing == WayfarerDays.NONE && random.nextInt(4) == 0) {
			v.getLookControl().setLookAt(o.post().getX() + random.nextInt(9) - 4, v.getEyeY(), o.post().getZ() + random.nextInt(9) - 4);
		}
		if (random.nextInt(IDLE_ODDS / 2) == 0 && level.getNearestPlayer(v, SPEECH_RANGE) != null) {
			if (random.nextBoolean()) {
				Speech.say(level, v, Component.translatable("wayfarer.jaymoskingdoms.at." + mark.type() + "." + random.nextInt(AT_LINES), mark.called()),
					Speech.WHITE, SPEECH_RANGE);
			} else {
				mention(level, w, s, v, mark);
			}
		}
	}

	/** The landmark {@code v} is out at (or on the way to) just now, or null. */
	static @Nullable BlockPos outingPost(Villager v) {
		Outing o = OUTINGS.get(v.getUUID());
		return o == null ? null : o.post();
	}

	/** (from {@link WayfarerBonds}: unhappy where they live) {@code w} leaves their host and walks on; they may come back in time. */
	static void walkOn(ServerLevel level, Wayfarer w, Stay s, Villager v) {
		set(level, w.id(), new Stay(GONE, "", s.host(), s.home(), level.getGameTime(), s.gift()));
		endOuting(v);
		GREETED.remove(v.getUUID());
		McaCompat.vanish(v);
		JaymosKingdoms.LOGGER.info("The wayfarer {} is unhappy and walks on", w.name());
	}

	/** A settled wayfarer's outing ends: they leave off their pastime. */
	private static void endOuting(Villager v) {
		OUTINGS.remove(v.getUUID());
		WayfarerDays.stop(v);
	}

	/** A word in {@code w}'s own voice about another of the host's landmarks (not {@code here}). */
	private static void mention(ServerLevel level, Wayfarer w, Stay s, Villager v, Landmarks.Mark here) {
		UUID host = hostId(s);
		if (host == null) {
			return;
		}
		List<Landmarks.Mark> others = Landmarks.owned(level, host, s.home(), LIFE_RANGE, null);
		others.removeIf(m -> m.pos().equals(here.pos()) || m.kind() == Landmarks.Kind.HOME);
		if (others.isEmpty()) {
			return;
		}
		Landmarks.Mark m = others.get(level.getRandom().nextInt(others.size()));
		Speech.say(level, v, Component.translatable(voiceKey(w, "mention", level.getRandom().nextInt(MENTION)), m.called()),
			Speech.WHITE, SPEECH_RANGE);
	}

	static @Nullable UUID hostId(Stay s) {
		try {
			return s.host().isEmpty() ? null : UUID.fromString(s.host());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static @Nullable ServerPlayer host(ServerLevel level, Stay s) {
		UUID id = hostId(s);
		return id == null ? null : level.getServer().getPlayerList().getPlayer(id);
	}

	/**
	 * Lines of a voice that are the first of the cast in it's own (Tansy's cats, Margery's dead, Maud's bandages...): anyone
	 * else of that voice says the line's other wording instead ({@link #voiceKey}).
	 */
	static final Set<String> OWN = Set.of(
		"sunny.idle.2", "sunny.yes.0", "sunny.mention.2",
		"energetic.yes.0", "energetic.yes.2",
		"elegant.mention.2",
		"night_owl.mention.1",
		"sassy.idle.2", "sassy.idle.3", "sassy.no_bed.0", "sassy.refuse.0", "sassy.mention.1", "sassy.feast.sowing.0", "sassy.feast.midsummer.0",
		"sassy.feast.wicked_harvest.0", "sassy.feast.midwinter.0", "sassy.feast.halloween.0", "sassy.piece.1", "sassy.gift.1", "sassy.feud.barb.1",
		"sassy.jealous.0", "sassy.unhappy.food.0", "sassy.mourn.1",
		"stupid.idle.0", "stupid.idle.1", "stupid.idle.2", "stupid.idle.3", "stupid.yes.0", "stupid.yes.1", "stupid.no_bed.0", "stupid.refuse.0",
		"stupid.mention.0", "stupid.mention.3", "stupid.feast.wicked_harvest.0", "stupid.feast.midwinter.0", "stupid.feast.halloween.0",
		"stupid.feast.christmas.0", "stupid.feast.new_year.0", "stupid.gift.1", "stupid.feud.barb.0", "stupid.feud.barb.2", "stupid.gift_scorn.0",
		"stupid.unhappy.food.0", "stupid.leave.0");

	/**
	 * The key of line {@code n} of {@code moment} in {@code w}'s voice ({@code wayfarer.jaymoskingdoms.<voice>.<moment>.<n>}),
	 * or its other wording ({@code <voice>.alt.<moment>.<n>}) where the line is the first in that voice's own ({@link #OWN}).
	 */
	static String voiceKey(Wayfarer w, String moment, int n) {
		String key = w.voice().key() + "." + moment + "." + n;
		if (OWN.contains(key)) {
			for (Wayfarer first : CAST) {
				if (first.voice() == w.voice()) {
					if (first != w) {
						key = w.voice().key() + ".alt." + moment + "." + n;
					}
					break;
				}
			}
		}
		return "wayfarer.jaymoskingdoms." + key;
	}

	/**
	 * The key of {@code v}'s help lines for {@code moment} (without the line's number): a calling's lines are in the voice of the
	 * first of the cast who had it ({@code wayfarer.jaymoskingdoms.help.<moment>}); one who shares it in another voice has
	 * their own ({@code wayfarer.jaymoskingdoms.help.<voice>.<moment>}).
	 */
	static String helpKey(Entity v, String moment) {
		Wayfarer w = cast(v);
		if (w != null) {
			for (Wayfarer first : CAST) {
				if (first.calling().equals(w.calling())) {
					if (first.voice() != w.voice()) {
						return "wayfarer.jaymoskingdoms.help." + w.voice().key() + "." + moment;
					}
					break;
				}
			}
		}
		return "wayfarer.jaymoskingdoms.help." + moment;
	}

	private static void say(ServerLevel level, Villager v, Wayfarer w, String moment, int lines) {
		Speech.say(level, v, Component.translatable(voiceKey(w, moment, level.getRandom().nextInt(lines))),
			Speech.WHITE, SPEECH_RANGE);
	}

	static void sayTo(ServerLevel level, Villager v, ServerPlayer player, Wayfarer w, String moment, int lines) {
		Speech.sayTo(level, v, player,
			Component.translatable(voiceKey(w, moment, level.getRandom().nextInt(lines))), Speech.WHITE);
	}

	// ---- asking them to stay ---------------------------------------------------------------------------------------

	/** How many of the cast (but {@code but}) live at the Home landmark at {@code home}. */
	static int housed(ServerLevel level, BlockPos home, String but) {
		int n = 0;
		for (Map.Entry<String, Stay> e : stays(level).entrySet()) {
			if (!e.getKey().equals(but) && e.getValue().state() == STAYING && e.getValue().home().equals(home)) {
				n++;
			}
		}
		return n;
	}

	/** The hail wheel offers Will you stay? to a visiting wayfarer near a Home landmark of {@code player}'s. */
	static boolean offered(ServerPlayer player, Mob mob) {
		if (!is(mob) || !(mob.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return false;
		}
		Wayfarer w = cast(mob);
		Stay s = w == null ? null : stays(level).get(w.id());
		return s != null && s.state() == VISITING && mob.getUUID().equals(s.bodyId()) && homeNear(level, player, mob.blockPosition()) != null;
	}

	private static Landmarks.@Nullable Mark homeNear(ServerLevel level, ServerPlayer player, BlockPos at) {
		Landmarks.Mark best = null;
		double bestD = NEAR_HOME * NEAR_HOME;
		for (Landmarks.Mark m : Landmarks.homes(level, player.getUUID())) {
			double d = m.pos().distSqr(at);
			if (d <= bestD) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * {@code player} asks {@code mob} to stay (once a day each). Someone wary of them, or who can't stand them, won't; someone
	 * who doesn't yet think well enough of them ({@link #STAY_HEARTS}) wants longer; with no free bed near the player's Home
	 * landmark there's nowhere to stay. Otherwise they take the bed and move in.
	 */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!offered(player, mob) || !(mob instanceof Villager v)) {
			return;
		}
		Wayfarer w = cast(v);
		Landmarks.Mark home = homeNear(level, player, v.blockPosition());
		if (w == null || home == null) {
			return;
		}
		long day = Deeds.today(level.getServer());
		String key = player.getUUID() + "|" + w.id();
		Long was = ASKED.get(key);
		if (was != null && was == day) {
			sayTo(level, v, player, w, "again", AGAIN);
			return;
		}
		ASKED.put(key, day);
		if (Introductions.wary(player, v) || Recollections.rememberer(v) && Recollections.refuses(v, player)) {
			sayTo(level, v, player, w, "refuse", REFUSE);
			return;
		}
		if (McaCompat.isMca(v) && McaCompat.heartsOf(v, player) < STAY_HEARTS) {
			sayTo(level, v, player, w, "not_yet", NOT_YET);
			return;
		}
		if (housed(level, home.pos(), w.id()) >= HOME_MOST) {
			// (Andy's pick r3: up to 8 at one home)
			sayTo(level, v, player, w, "full", FULL);
			return;
		}
		if (!McaCompat.homeAt(v, level, home.pos())) {
			sayTo(level, v, player, w, "no_bed", NO_BED);
			return;
		}
		Stay stay = stays(level).get(w.id());
		set(level, w.id(), new Stay(STAYING, v.getUUID().toString(), player.getUUID().toString(), home.pos(), level.getGameTime(),
			stay == null ? "-" : stay.gift()));
		GREETED.remove(v.getUUID());
		McaCompat.hearts(v, player, MOVED_HEARTS);
		sayTo(level, v, player, w, "yes", YES);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getEyeY() + 0.3, v.getZ(), 8, 0.4, 0.3, 0.4, 0.0);
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		JaymosKingdoms.LOGGER.info("The wayfarer {} moves in with {}", w.name(), player.getName().getString());
	}
}
