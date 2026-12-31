package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The board's own roaming bands (Andy's A-Life picks b3-b5, 2026-12-18): realm patrols, adventurer parties, bandit
 * bands, hunters, pilgrims, merchants and monster packs, going from {@link BoardPlaces place} to place whether anyone
 * sees them or not.
 * <ul>
 * <li><b>Who</b> (b3): each kind founded up to its share of the land ({@link #wanted}): two patrols for a kingdom and
 * one for a fiefdom, a band for each bandit camp, hunters for every second town, pilgrims, merchants and adventurers for
 * every fourth, monster packs for every third (wolves, or the dead walking). At most {@link #MOST} in all. A band is
 * names on paper ({@link BandKits}) until it is first seen; after that it is its own people, kept whole while unseen.</li>
 * <li><b>Staying</b> (b4): at a place a quarter to half a game day ({@link #STAY_LEAST}, {@link #STAY_MORE}), then it
 * chooses again. From dusk, people make for a night place: home if it's near, else the nearest town, inn or tavern
 * (bandits their camp, or out in the wild), and stay till morning. The dead walk only by night and hole up in a ruin
 * by day; wolves lie up by day and go out from dusk.</li>
 * <li><b>Choosing</b> (b5, {@link #choose}): each place scored by what the kind likes ({@link BandKind#weights}), times
 * the leader's temper (greedy bands like loot, dutiful ones their roads) or, for patrols, the realm's creed; the hour,
 * the weather (rain sends people under a roof), war (patrols toward an enemy's border, merchants and pilgrims away from
 * the fighting), and how far it is. The pick is at random among the best few (STALKER's top third).</li>
 * <li><b>Seen</b>: within {@link Board#APPEAR} they walk in from out of sight ({@link Board#walkIn}) and go on for real:
 * the leader along the road, the rest after him; at a place they keep about it. Back on paper with no player within
 * {@link Board#LEAVE}; those down or in chains are left behind, and a band with nobody left is gone.</li>
 * </ul>
 * Joined up with the rest (Andy's b1 note): patrols favour the roads where caravans are passing, so a caravan on a
 * dangerous road often has the realm's men about it; the two Blossom clans' patrols ride, lie in wait and fight each other
 * ({@link ClanPatrols}); hunters carry their game back and sell it to their town's stores.
 */
final class Bands {
	/** All bands at most, and the most founded at one look. */
	static final int MOST = 56, FOUND_AT_ONCE = 2;
	/** How often missing bands are founded, and the live ones in the world looked after (ticks). */
	static final int FOUND_EVERY = 1200, LIVE_EVERY = 20;
	/** A stay at a place (ticks): at least, and up to this much more. */
	static final long STAY_LEAST = 6000L, STAY_MORE = 6000L;
	/** Home counts as near enough for the night within this (blocks); a night place is looked for within this. */
	static final double NIGHT_HOME = 600.0, NIGHT_REACH = 600.0;
	/** Arrived this close (blocks); seen at a place, they keep within this of it. */
	static final double ARRIVE = 10.0;
	static final int KEEP_ABOUT = 12;
	/** Seen, the rest keep within this of their leader (blocks); further off than this they're left behind on going unseen. */
	static final double FOLLOW = 6.0, STRAY = 64.0;
	/** Seen and making no headway for this long (ticks), the leader is helped over what's in the way: this far on. */
	static final int STUCK_TICKS = 240;
	static final double HOP = 6.0;
	/** Scores within this share of the best are all in the draw (and at least this many). */
	static final double TOP_SHARE = 0.3;
	static final int TOP_LEAST = 3;
	/** Hunters carry this much game home from a hunting ground (pieces, least and more). */
	static final int GAME_LEAST = 4, GAME_MORE = 6;
	/** Times of day: dusk, night's start and end, morning. */
	static final long DUSK = 11500L, NIGHT = 13000L, DAWN = 23000L, MORNING = 1000L;

	/** A villager's pace on the road, and in the saddle (a share of the horse's own speed, which is less than a man's on paper). */
	static final float WALK = 0.6F, RIDE = 1.0F;

	/** On the road this long since setting out (ticks) before a band stops at another's fire by day. */
	static final long ROAD_LEAST = 2400L;

	static final int TRAVEL = 0, STAY = 1;
	/** A member who is a road trader's beast: kept with him, never made from paper nor steered. */
	static final String PACK = "pack";

	enum BandKind {
		//               SEAT VILL CAMP RUIN LAND TAVN INN  SHRN HUNT MINE WELL CROS
		PATROL(new double[] {1, 2, 1, 0, 1, 1, 2, 1, 0, 1, 2, 3}, 600.0, true, 0.12),
		ADVENTURERS(new double[] {1, 1, 2, 3, 2, 3, 2, 1, 1, 1, 0, 1}, 1500.0, false, 0.12),
		BANDITS(new double[] {0, 0, 0, 1, 1, 0, 1, 0, 1, 1, 1, 3}, 600.0, true, 0.13),
		HUNTERS(new double[] {1, 1, 0, 0, 0, 0, 1, 0, 4, 0, 0, 0}, 400.0, true, 0.12),
		PILGRIMS(new double[] {1, 1, 0, 0, 2, 0, 2, 5, 0, 0, 1, 0}, 2000.0, false, 0.1),
		MERCHANTS(new double[] {3, 3, 0, 0, 0, 2, 2, 1, 0, 1, 1, 1}, 1500.0, false, 0.1),
		MONSTERS(new double[] {0, 0, 0, 2, 0, 0, 0, 0, 3, 0, 0, 1}, 400.0, true, 0.15),
		/** Mohknee's masterless swords ({@link RoadRonin}) and its road bandits ({@link Highwaymen}), who serve no camp. */
		RONIN(new double[] {1, 2, 0, 1, 2, 2, 3, 2, 0, 0, 2, 4}, 1500.0, true, 0.1),
		HIGHWAYMEN(new double[] {0, 0, 0, 1, 2, 0, 0, 0, 1, 1, 2, 4}, 700.0, true, 0.12),
		/** A named party ({@link NamedParties}): the whole land, town to tavern to ruin; founded by NamedParties, not here. */
		NAMED(new double[] {3, 2, 2, 2, 2, 3, 2, 1, 1, 1, 0, 1}, 2500.0, false, 0.12);

		/** What it likes, by {@link BoardPlaces.Kind}; how far it goes; whether that's from home (else from where it is); its pace unseen. */
		final double[] weights;
		final double range;
		final boolean fromHome;
		final double speed;

		BandKind(double[] weights, double range, boolean fromHome, double speed) {
			this.weights = weights;
			this.range = range;
			this.fromHome = fromHome;
			this.speed = speed;
		}

		String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		static @Nullable BandKind of(String key) {
			for (BandKind k : values()) {
				if (k.key().equals(key)) {
					return k;
				}
			}
			return null;
		}
	}

	/**
	 * One of a band: what they are ({@link BandKits}), their id once they've been made ({@code ""} while only a name on
	 * paper), their whole saved self while the band is out of the world (empty while they're in it), how strong.
	 */
	record Member(String kind, String uuid, CompoundTag body, int power) {
		static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("kind").forGetter(Member::kind),
				Codec.STRING.optionalFieldOf("uuid", "").forGetter(Member::uuid),
				CompoundTag.CODEC.optionalFieldOf("body", new CompoundTag()).forGetter(Member::body),
				Codec.INT.optionalFieldOf("power", 1).forGetter(Member::power))
			.apply(i, Member::new));

		boolean paper() {
			return this.uuid.isEmpty();
		}

		boolean inWorld() {
			return !this.uuid.isEmpty() && this.body.isEmpty();
		}
	}

	/**
	 * A band: its id and kind, its home (faction id or -1, the place's key and spot), where it is, where it's going (and
	 * that place's key), travelling (since {@code until}) or staying (till {@code until}, when it chooses again), its leader's temper, its members,
	 * when it was founded, and what it carries (a hunters' band, its game).
	 */
	record Band(String id, String kind, int home, String homeKey, BlockPos homePos, BlockPos at, BlockPos goal, String goalKey, int phase, long until,
		String temper, List<Member> members, long born, int load) {
		static final Codec<Band> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Band::id),
				Codec.STRING.fieldOf("kind").forGetter(Band::kind),
				Codec.INT.optionalFieldOf("home", -1).forGetter(Band::home),
				Codec.STRING.optionalFieldOf("home_key", "").forGetter(Band::homeKey),
				BlockPos.CODEC.fieldOf("home_pos").forGetter(Band::homePos),
				BlockPos.CODEC.fieldOf("at").forGetter(Band::at),
				BlockPos.CODEC.fieldOf("goal").forGetter(Band::goal),
				Codec.STRING.optionalFieldOf("goal_key", "").forGetter(Band::goalKey),
				Codec.INT.optionalFieldOf("phase", STAY).forGetter(Band::phase),
				Codec.LONG.optionalFieldOf("until", 0L).forGetter(Band::until),
				Codec.STRING.optionalFieldOf("temper", "").forGetter(Band::temper),
				Member.CODEC.listOf().fieldOf("members").forGetter(Band::members),
				Codec.LONG.optionalFieldOf("born", 0L).forGetter(Band::born),
				Codec.INT.optionalFieldOf("load", 0).forGetter(Band::load))
			.apply(i, Band::new));

		@Nullable BandKind kindOf() {
			return BandKind.of(this.kind);
		}

		Band at(BlockPos at) {
			return new Band(this.id, this.kind, this.home, this.homeKey, this.homePos, at.immutable(), this.goal, this.goalKey, this.phase, this.until,
				this.temper, this.members, this.born, this.load);
		}

		Band going(BlockPos goal, String goalKey, int phase, long until) {
			return new Band(this.id, this.kind, this.home, this.homeKey, this.homePos, this.at, goal.immutable(), goalKey, phase, until, this.temper,
				this.members, this.born, this.load);
		}

		Band members(List<Member> members) {
			return new Band(this.id, this.kind, this.home, this.homeKey, this.homePos, this.at, this.goal, this.goalKey, this.phase, this.until,
				this.temper, List.copyOf(members), this.born, this.load);
		}

		Band load(int load) {
			return new Band(this.id, this.kind, this.home, this.homeKey, this.homePos, this.at, this.goal, this.goalKey, this.phase, this.until,
				this.temper, this.members, this.born, load);
		}

		/** None of it is in the world: it's on paper. */
		boolean out() {
			for (Member m : this.members) {
				if (m.inWorld()) {
					return false;
				}
			}
			return true;
		}

		/** The dead walking (they keep out of the sun). */
		boolean undead() {
			return !this.members.isEmpty() && (this.members.getFirst().kind().equals("zombie") || this.members.getFirst().kind().equals("skeleton"));
		}

		String side() {
			BandKind k = this.kindOf();
			if (k == BandKind.MONSTERS) {
				return "wild";
			}
			if (k == BandKind.HIGHWAYMEN) {
				// (outlaws of no camp)
				return "camp:-1";
			}
			return this.home >= 0 ? (k == BandKind.BANDITS ? "camp:" : "f:") + this.home : "road";
		}
	}

	/** On the Overworld: every band, by id. Saved. */
	static final AttachmentType<Map<String, Band>> BANDS = AttachmentRegistry.create(JaymosKingdoms.id("board_bands"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Band.CODEC)));
	/** On a band's member in the world: the band's id. Saved with them. */
	static final AttachmentType<String> BAND_OF = AttachmentRegistry.create(JaymosKingdoms.id("board_band_of"),
		builder -> builder.persistent(Codec.STRING));

	/** Bands with someone in the world just now. */
	private static final Set<String> LIVE = new HashSet<>();
	/** Out-of-date copies of members who are back on paper (left in a chunk when it unloaded): put away next look. */
	private static final Set<Entity> STALE = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Members being taken out by us just now (so it isn't taken for their chunk unloading). */
	private static final Set<UUID> TAKING = new HashSet<>();
	/** Seen leaders: their best distance to the goal so far, and when it last got better. */
	private static final Map<String, double[]> PROGRESS = new HashMap<>();

	static final Board.Traveller TRAVELLER = new Board.Fights() {
		@Override
		public String kind() {
			return "band";
		}

		@Override
		public List<Board.Fighter> fighters(ServerLevel level, String id) {
			Band b = bands(level.getServer()).get(id);
			if (b == null || !b.out()) {
				return List.of();
			}
			List<Board.Fighter> out = new ArrayList<>();
			for (Member m : b.members()) {
				if (!m.kind().equals(PACK)) {
					out.add(new Board.Fighter(m.kind(), m.body().isEmpty() ? Math.max(1, m.power()) : Meetings.power(level, m.body(), m.power()), b.home()));
				}
			}
			return out;
		}

		@Override
		public List<Board.Fallen> fall(ServerLevel level, String id, List<Integer> which) {
			Band b = bands(level.getServer()).get(id);
			if (b == null) {
				return List.of();
			}
			List<Board.Fallen> out = new ArrayList<>();
			List<Member> next = new ArrayList<>();
			int n = 0;
			boolean anyone = false;
			for (Member m : b.members()) {
				if (m.kind().equals(PACK)) {
					next.add(m);
					continue;
				}
				if (which.contains(n++)) {
					out.add(new Board.Fallen(m.kind(), b.home(), m.body(), List.of()));
				} else {
					next.add(m);
					anyone = true;
				}
			}
			if (!anyone) {
				// (nobody left of it: a trader's beasts wander off; its home waits for it in vain, Andy's w2)
				drop(level.getServer(), id);
				BandKind k = b.kindOf();
				// (a named party's end is word of its own: NamedParties)
				if (k != null && k != BandKind.BANDITS && k != BandKind.HIGHWAYMEN && k != BandKind.MONSTERS && k != BandKind.NAMED) {
					RoadWord.neverBack(level, k.key(), b.home(), b.homePos());
				}
			} else {
				put(level.getServer(), b.members(next));
			}
			return out;
		}

		@Override
		public void won(ServerLevel level, String id) {
			Band b = bands(level.getServer()).get(id);
			if (b == null) {
				return;
			}
			List<Member> next = new ArrayList<>();
			for (Member m : b.members()) {
				if (m.kind().equals(PACK)) {
					next.add(m);
				} else if (m.body().isEmpty()) {
					next.add(new Member(m.kind(), m.uuid(), m.body(), Meetings.grown(m.kind(), m.power())));
				} else {
					next.add(new Member(m.kind(), m.uuid(), Meetings.grown(level, m.body()), m.power()));
				}
			}
			put(level.getServer(), b.members(next));
		}

		@Override
		public void fled(ServerLevel level, String id) {
			Band b = bands(level.getServer()).get(id);
			if (b != null) {
				// (beaten: back home to lick their wounds)
				put(level.getServer(), b.going(b.homePos(), b.homeKey(), TRAVEL, 0L));
			}
		}

		@Override
		public List<net.minecraft.world.item.ItemStack> robbed(ServerLevel level, String id) {
			Band b = bands(level.getServer()).get(id);
			if (b == null || b.load() <= 0) {
				return List.of();
			}
			// (hunters lose their game)
			List<net.minecraft.world.item.ItemStack> out = new ArrayList<>();
			for (Map.Entry<String, Integer> e : game(level, b.load()).entrySet()) {
				net.minecraft.world.item.Item item = Caravans.item(e.getKey());
				if (item != null) {
					out.add(new net.minecraft.world.item.ItemStack(item, e.getValue()));
				}
			}
			put(level.getServer(), b.load(0));
			return out;
		}

		@Override
		public void each(MinecraftServer server, Consumer<Board.Unseen> out) {
			for (Band b : bands(server).values()) {
				if (b.out()) {
					out.accept(new Board.Unseen(this, b.id(), b.at(), b.phase() == TRAVEL ? b.goal() : b.at(), b.side(), b.members().size()));
				}
			}
		}

		@Override
		public void step(ServerLevel level, String id, int dt) {
			Band b = bands(level.getServer()).get(id);
			if (b != null && b.out()) {
				travel(level, b, dt);
			}
		}
	};

	private Bands() {
	}

	static void register() {
		Board.join(TRAVELLER);
		ServerEntityEvents.ENTITY_LOAD.register(Bands::loaded);
		ServerEntityEvents.ENTITY_UNLOAD.register(Bands::unloaded);
		ServerTickEvents.END_SERVER_TICK.register(Bands::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			STALE.clear();
			TAKING.clear();
			PROGRESS.clear();
		});
	}

	// ---- the record -----------------------------------------------------------------------------------------------------

	static Map<String, Band> bands(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(BANDS, Map.of());
	}

	static int count(MinecraftServer server) {
		return bands(server).size();
	}

	static void put(MinecraftServer server, Band b) {
		Map<String, Band> all = new HashMap<>(bands(server));
		all.put(b.id(), b);
		Factions.level(server).setAttached(BANDS, Map.copyOf(all));
	}

	/** Band {@code id} is no more (nobody left of it). */
	static void drop(MinecraftServer server, String id) {
		Map<String, Band> all = new HashMap<>(bands(server));
		Band gone = all.remove(id);
		if (gone != null) {
			Factions.level(server).setAttached(BANDS, Map.copyOf(all));
			// (l2) a beast pack's den is left empty a while
			BoardLairs.emptied(Factions.level(server), gone);
		}
		LIVE.remove(id);
		PROGRESS.remove(id);
	}

	/**
	 * {@code e} leaves its band for good (hired away, {@link Drifters#takeOn}): out of the record, the band going on
	 * without them.
	 */
	static void leave(MinecraftServer server, Entity e) {
		String id = e.getAttached(BAND_OF);
		if (id == null) {
			return;
		}
		e.removeAttached(BAND_OF);
		Band b = bands(server).get(id);
		Member m = b == null ? null : member(b, e.getUUID());
		if (m != null) {
			settle(server, replace(b, m, null));
		}
	}

	/**
	 * (A-Life c5, {@link RideAlong}) Band {@code b}, in the world, is set down about {@code to} (its people a few blocks apart,
	 * on the ground there): someone riding with it slept the way. False if none of it is in the world.
	 */
	static boolean carry(ServerLevel level, Band b, Vec3 to) {
		boolean any = false;
		int n = 0;
		for (Member m : b.members()) {
			if (!m.inWorld() || !(level.getEntity(UUID.fromString(m.uuid())) instanceof Mob mob) || !mob.isAlive()) {
				continue;
			}
			double a = n++ * 1.3;
			BlockPos spot = BlockPos.containing(to.x + Math.cos(a) * 3.0, to.y, to.z + Math.sin(a) * 3.0);
			BlockPos ground = Construction.standable(level, level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot), 3);
			mob.getNavigation().stop();
			// (a rider with his horse)
			mob.getRootVehicle().teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			any = true;
		}
		if (any) {
			put(level.getServer(), b.at(BlockPos.containing(to)));
			PROGRESS.remove(b.id());
		}
		return any;
	}

	/** The bands with someone in the world now. */
	static List<Band> inWorld(MinecraftServer server) {
		List<Band> out = new ArrayList<>();
		for (String id : LIVE) {
			Band b = bands(server).get(id);
			if (b != null) {
				out.add(b);
			}
		}
		return out;
	}

	/** Those of band {@code b} in the world and alive (not a trader's beasts). */
	static List<Mob> here(ServerLevel level, Band b) {
		List<Mob> out = new ArrayList<>();
		for (Member m : b.members()) {
			if (m.inWorld() && !PACK.equals(m.kind()) && level.getEntity(UUID.fromString(m.uuid())) instanceof Mob mob && mob.isAlive() && !mob.isRemoved()) {
				out.add(mob);
			}
		}
		return out;
	}

	/** The band {@code e} belongs to, if it's one of a board band's people. */
	static @Nullable Band of(Entity e) {
		String id = e.getAttached(BAND_OF);
		return id == null || !(e.level() instanceof ServerLevel level) ? null : bands(level.getServer()).get(id);
	}

	// ---- in and out of the world -------------------------------------------------------------------------------------

	private static void loaded(Entity entity, ServerLevel level) {
		String id = entity.getAttached(BAND_OF);
		if (id == null) {
			return;
		}
		Band b = bands(level.getServer()).get(id);
		Member m = b == null ? null : member(b, entity.getUUID());
		if (m == null) {
			// (its band is gone, or let it go: it's on its own now)
			entity.removeAttached(BAND_OF);
			return;
		}
		if (!m.inWorld()) {
			// (a copy left behind in a chunk: the band goes on with the one on paper)
			STALE.add(entity);
			return;
		}
		LIVE.add(id);
	}

	private static void unloaded(Entity entity, ServerLevel level) {
		String id = entity.getAttached(BAND_OF);
		if (id == null || TAKING.contains(entity.getUUID())) {
			return;
		}
		MinecraftServer server = level.getServer();
		Band b = bands(server).get(id);
		Member m = b == null ? null : member(b, entity.getUUID());
		if (m == null || !m.inWorld()) {
			return;
		}
		Entity.RemovalReason why = entity.getRemovalReason();
		if (why == Entity.RemovalReason.UNLOADED_TO_CHUNK || why == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
			// (their chunk went with them: they go on on paper, and the chunk's copy is put away when it loads)
			CompoundTag body = save(level, entity);
			b = replace(b, m, body != null ? new Member(m.kind(), m.uuid(), body, m.power()) : null);
			if (b.out()) {
				b = b.at(entity.blockPosition());
			}
		} else {
			// (killed, or taken by something else: they're out of the band)
			b = replace(b, m, null);
		}
		settle(server, b);
	}

	/** A band after a change: kept, or dropped with nobody left; off the live list once it's all on paper. */
	private static void settle(MinecraftServer server, Band b) {
		if (b.members().isEmpty()) {
			JaymosKingdoms.LOGGER.debug("[board] the {} band {} is no more", b.kind(), b.id());
			drop(server, b.id());
			return;
		}
		put(server, b);
		if (b.out()) {
			LIVE.remove(b.id());
		}
	}

	private static @Nullable Member member(Band b, UUID id) {
		String key = id.toString();
		for (Member m : b.members()) {
			if (m.uuid().equals(key)) {
				return m;
			}
		}
		return null;
	}

	/** {@code b} with {@code old} replaced by {@code now} (null: taken out of the band). */
	private static Band replace(Band b, Member old, @Nullable Member now) {
		List<Member> next = new ArrayList<>();
		for (Member m : b.members()) {
			if (m == old) {
				if (now != null) {
					next.add(now);
				}
			} else {
				next.add(m);
			}
		}
		return b.members(next);
	}

	private static @Nullable CompoundTag save(ServerLevel level, Entity e) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		return e.saveAsPassenger(out) ? out.buildResult() : null;
	}

	/** Band {@code b} comes into the world at {@code ground}: its people made (the first time) or put back. True if any are. */
	private static boolean appear(ServerLevel level, Band b, BlockPos ground) {
		if (level.getChunkSource().getChunkNow(ground.getX() >> 4, ground.getZ() >> 4) == null) {
			level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(ground), 0);
			return false;
		}
		RandomSource random = level.getRandom();
		List<Member> next = new ArrayList<>();
		boolean any = false;
		for (Member m : b.members()) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ground.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
			Entity e = null;
			if (m.paper()) {
				e = BandKits.make(level, b, m.kind(), at);
			} else if (!m.body().isEmpty()) {
				Entity there = level.getEntity(UUID.fromString(m.uuid()));
				if (there != null && !there.isRemoved()) {
					// (their old copy is still about: it takes up the road)
					STALE.remove(there);
					there.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
					e = there;
				} else {
					Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), m.body()), level,
						EntitySpawnReason.LOAD, x -> {
							x.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, x.getYRot(), x.getXRot());
							return x;
						});
					if (loaded != null && level.addFreshEntity(loaded)) {
						e = loaded;
					}
				}
			}
			if (e == null) {
				if (!m.paper()) {
					// (couldn't be put back now: kept on paper for the next try)
					next.add(m);
				}
				continue;
			}
			e.setAttached(BAND_OF, b.id());
			if (e instanceof Mob mob) {
				mob.setPersistenceRequired();
			}
			// (a clan's patrol: dressed, its riders in the saddle)
			ClanPatrols.appeared(level, b, m.kind(), e);
			next.add(new Member(m.kind(), e.getUUID().toString(), new CompoundTag(), m.power()));
			any = true;
		}
		if (next.isEmpty()) {
			// (none of them could be made here: the band was only ever names)
			drop(level.getServer(), b.id());
			return false;
		}
		put(level.getServer(), b.members(next).at(ground));
		if (any) {
			LIVE.add(b.id());
			PROGRESS.remove(b.id());
		}
		return any;
	}

	/** Band {@code b} goes back on paper: those with it saved, those left behind (down, in chains, astray) out of it. */
	private static void takeOut(ServerLevel level, Band b, @Nullable Mob lead) {
		Vec3 by = lead != null ? lead.position() : Vec3.atBottomCenterOf(b.at());
		List<Member> next = new ArrayList<>();
		List<Entity> going = new ArrayList<>();
		for (Member m : b.members()) {
			if (!m.inWorld()) {
				next.add(m);
				continue;
			}
			Entity e = level.getEntity(UUID.fromString(m.uuid()));
			if (!(e instanceof Mob mob) || !mob.isAlive() || Downed.isDowned(mob) || Captives.bound(mob) || mob.position().distanceTo(by) > STRAY) {
				if (e != null) {
					e.removeAttached(BAND_OF);
				}
				continue;
			}
			// (a patrol's rider: the horse lent for the ride goes with him, and a fresh one comes with him next time)
			Cavalry.dismiss(mob);
			mob.stopRiding();
			CompoundTag body = save(level, mob);
			if (body == null) {
				mob.removeAttached(BAND_OF);
				continue;
			}
			next.add(new Member(m.kind(), m.uuid(), body, m.power()));
			going.add(mob);
		}
		// a road trader's mule and llamas go with him
		for (Entity e : List.copyOf(going)) {
			RoadTraders.State s = e.getAttached(RoadTraders.STATE);
			if (s == null) {
				continue;
			}
			for (net.minecraft.world.entity.animal.equine.AbstractHorse beast : level.getEntitiesOfClass(net.minecraft.world.entity.animal.equine.AbstractHorse.class,
				e.getBoundingBox().inflate(16.0), h -> h.isAlive() && !going.contains(h) && (h.getLeashHolder() == e || s.mule().map(h.getUUID()::equals).orElse(false)))) {
				beast.dropLeash();
				CompoundTag body = save(level, beast);
				if (body != null) {
					next.add(new Member(PACK, beast.getUUID().toString(), body, 0));
					going.add(beast);
				}
			}
		}
		for (Entity e : going) {
			TAKING.add(e.getUUID());
			e.discard();
			TAKING.remove(e.getUUID());
		}
		LIVE.remove(b.id());
		PROGRESS.remove(b.id());
		settle(level.getServer(), b.members(next).at(BlockPos.containing(by)));
	}

	// ---- the tick ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % LIVE_EVERY == 0) {
			ServerLevel level = Factions.level(server);
			for (Entity stale : new ArrayList<>(STALE)) {
				if (!stale.isRemoved()) {
					TAKING.add(stale.getUUID());
					stale.discard();
					TAKING.remove(stale.getUUID());
				}
			}
			STALE.clear();
			for (String id : List.copyOf(LIVE)) {
				Band b = bands(server).get(id);
				if (b == null || b.out()) {
					LIVE.remove(id);
					continue;
				}
				live(level, b);
			}
		}
		if (t % FOUND_EVERY == 0) {
			found(Factions.level(server));
		}
	}

	/** A band on paper: on along the way, into the world if someone's near, arrived, or off somewhere new. */
	private static void travel(ServerLevel level, Band b, int dt) {
		long now = level.getGameTime();
		BandKind kind = b.kindOf();
		if (kind == null) {
			drop(level.getServer(), b.id());
			return;
		}
		boolean dark = night(level);
		// (the dead don't come out into the sun: by day they're in their hole, on paper)
		boolean shows = !b.undead() || dark;
		BlockPos toward = b.phase() == TRAVEL ? b.goal() : b.at();
		if (shows) {
			BlockPos in = Board.walkIn(level, b.at(), toward);
			if (in != null) {
				appear(level, b, in);
				return;
			}
		}
		if (b.phase() == STAY) {
			if (now >= b.until()) {
				next(level, b, kind);
			}
			return;
		}
		if (shows && Board.shouldHold(level, b.at(), b.goal())) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(b.at());
		if (Board.flat(b.at(), b.goal()) <= ARRIVE) {
			arrive(level, b, kind);
			return;
		}
		put(level.getServer(), b.at(BlockPos.containing(Board.move(level, at, b.goal(), kind.speed * dt))));
	}

	/** Band {@code b} has got where it was going: a stay there, and whatever its business is. */
	private static void arrive(ServerLevel level, Band b, BandKind kind) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		BoardPlaces.Place place = b.goalKey().isEmpty() ? null : BoardPlaces.get(server, b.goalKey());
		Band next = b;
		// (b1) hunters carry their game home and sell it to the town's stores; out at a hunting ground they take some
		if (kind == BandKind.HUNTERS && place != null) {
			if (place.kind() == BoardPlaces.Kind.HUNTING) {
				next = next.load(next.load() + GAME_LEAST + level.getRandom().nextInt(GAME_MORE + 1));
			} else if (place.kind().town() && place.faction() >= 0 && next.load() > 0) {
				Faction f = Factions.get(server, place.faction());
				if (f != null && !f.fallen()) {
					sell(level, f, next.load());
					next = next.load(0);
				}
			}
		}
		long until = stayUntil(level, next, place);
		put(server, next.going(next.goal(), next.goalKey(), STAY, until));
		if (kind == BandKind.NAMED) {
			NamedParties.arrived(level, next, place);
		}
	}

	/** The game a hunters' band brings into {@code f}'s stores. */
	private static void sell(ServerLevel level, Faction f, int pieces) {
		Caravans.deliver(level, f, game(level, pieces));
	}

	/** {@code pieces} of a hunters' band's game: meat, hides and feathers, by item id. */
	static Map<String, Integer> game(ServerLevel level, int pieces) {
		String[] game = {"minecraft:beef", "minecraft:porkchop", "minecraft:mutton", "minecraft:rabbit", "minecraft:leather", "minecraft:rabbit_hide",
			"minecraft:feather"};
		Map<String, Integer> goods = new HashMap<>();
		for (int i = 0; i < pieces; i++) {
			goods.merge(game[level.getRandom().nextInt(game.length)], 1, Integer::sum);
		}
		return goods;
	}

	/**
	 * Whether band {@code id} would stop by day at a fire on the road: travelling, a good way since it last set out
	 * ({@link #ROAD_LEAST}), and not all but there. Those resting at a place aren't kept there by whoever else is about, and
	 * those setting out from it aren't caught by those still resting, or a busy town would never let a band go.
	 */
	static boolean wouldStop(ServerLevel level, String id) {
		Band b = bands(level.getServer()).get(id);
		return b != null && b.out() && b.phase() == TRAVEL && level.getGameTime() - b.until() >= ROAD_LEAST && !nearlyThere(b);
	}

	/** Travelling, with where it's going within a meeting's reach: it goes on in, and does its business there ({@link #arrive}). */
	private static boolean nearlyThere(Band b) {
		return b.phase() == TRAVEL && Board.flat(b.at(), b.goal()) <= Meetings.MEET + ARRIVE;
	}

	/**
	 * (Andy's m4) Band {@code id} shares a fire with others met at {@code at}: it stops there till {@code until}, or (-1) the
	 * night through. False if it doesn't stop for it (all but where it's going, or already staying that long).
	 */
	static boolean shareFire(ServerLevel level, String id, BlockPos at, long until) {
		Band b = bands(level.getServer()).get(id);
		if (b == null || !b.out() || nearlyThere(b)) {
			return false;
		}
		long tod = timeOfDay(level);
		long end = until >= 0 ? until : level.getGameTime() + Math.floorMod(24000L + MORNING - tod, 24000L);
		if (b.phase() == STAY && b.until() >= end) {
			return false;
		}
		put(level.getServer(), b.at(at).going(at, b.goalKey(), STAY, end));
		return true;
	}

	/** How long a band stays where it's come to: the night through at a night place, a quarter to half a day elsewhere. */
	private static long stayUntil(ServerLevel level, Band b, BoardPlaces.@Nullable Place place) {
		long now = level.getGameTime();
		long tod = timeOfDay(level);
		if (b.undead() && !night(level)) {
			// (holed up till nightfall)
			return now + Math.floorMod(NIGHT - tod, 24000L);
		}
		boolean nightPlace = place != null && (b.homeKey().equals(place.key()) || place.kind().shelter() || b.kindOf() == BandKind.BANDITS && place.kind() == BoardPlaces.Kind.CAMP);
		if (!monsters(b) && evening(level) && nightPlace) {
			return now + Math.floorMod(24000L + MORNING - tod, 24000L);
		}
		return now + STAY_LEAST + level.getRandom().nextInt((int)STAY_MORE + 1);
	}

	/** It's time to move on: somewhere new, chosen. */
	private static void next(ServerLevel level, Band b, BandKind kind) {
		BoardPlaces.Place to = choose(level, b, kind);
		if (to == null) {
			put(level.getServer(), b.going(b.at(), b.goalKey(), STAY, level.getGameTime() + STAY_LEAST));
			return;
		}
		put(level.getServer(), b.going(to.pos(), to.key(), TRAVEL, level.getGameTime()));
	}

	// ---- choosing (b4, b5) ---------------------------------------------------------------------------------------------

	static long timeOfDay(ServerLevel level) {
		return level.getOverworldClockTime() % 24000L;
	}

	static boolean night(ServerLevel level) {
		long tod = timeOfDay(level);
		return tod >= NIGHT && tod < DAWN;
	}

	/** From dusk to dawn: time people looked for a bed. */
	static boolean evening(ServerLevel level) {
		long tod = timeOfDay(level);
		return tod >= DUSK && tod < DAWN;
	}

	private static boolean monsters(Band b) {
		return b.kindOf() == BandKind.MONSTERS;
	}

	/** Where band {@code b} goes next, or null if nowhere will do. */
	static BoardPlaces.@Nullable Place choose(ServerLevel level, Band b, BandKind kind) {
		MinecraftServer server = level.getServer();
		boolean dark = night(level);
		// people at dusk, or in a great storm, a blood moon or a quake (BoardLand, Andy's c2): a night place
		if (kind != BandKind.MONSTERS && (evening(level) || BoardLand.hazard(level, b.at()) != null)) {
			return nightPlace(server, b, kind);
		}
		// (l1) beasts go to ground in a thunderstorm
		if (kind == BandKind.MONSTERS && BoardLairs.sheltering(level, b)) {
			return home(server, b);
		}
		// the dead by day: a hole to lie up in; wolves by day: their den
		if (kind == BandKind.MONSTERS && !dark && !evening(level)) {
			if (b.undead()) {
				BoardPlaces.Place hole = BoardPlaces.nearest(server, b.at(), kind.range, p -> p.kind() == BoardPlaces.Kind.RUIN);
				return hole != null ? hole : home(server, b);
			}
			return home(server, b);
		}
		Faction home = b.home() >= 0 ? Factions.get(server, b.home()) : null;
		GreatWars.Creed creed = kind == BandKind.PATROL && home != null ? GreatWars.creed(server, home) : null;
		Temperaments.Temperament temper = temper(b);
		boolean wet = level.isRaining() || level.isThundering();
		List<Faction> enemies = home != null ? Relations.enemies(server, home) : List.of();
		boolean anyWar = WarData.wars(server).stream().anyMatch(WarData.War::active);
		List<Board.Unseen> caravans = new ArrayList<>();
		if (kind == BandKind.PATROL) {
			for (Board.Unseen u : Board.unseen()) {
				if (u.by().kind().equals("caravan")) {
					caravans.add(u);
				}
			}
		}
		BlockPos from = kind.fromHome ? b.homePos() : b.at();
		boolean clan = kind == BandKind.PATROL && ClanPatrols.clan(server, b.home()) != null;
		double range = clan ? ClanPatrols.RANGE : kind.range;
		List<Object[]> scored = new ArrayList<>();
		for (BoardPlaces.Place p : BoardPlaces.all(server)) {
			double w = kind.weights[p.kind().ordinal()];
			if (w <= 0.0 || p.key().equals(b.goalKey()) || p.dist(from) > range) {
				continue;
			}
			Faction owner = p.faction() >= 0 ? Factions.get(server, p.faction()) : null;
			boolean enemy = owner != null && enemies.contains(owner);
			switch (kind) {
				case PATROL -> {
					if (p.kind() == BoardPlaces.Kind.CAMP && !BanditCamps.is(server, p.faction())) {
						continue;
					}
					if (enemy && p.kind().town()) {
						continue;
					}
					if (clan) {
						w *= ClanPatrols.pull(server, b, p);
					}
				}
				case BANDITS, MONSTERS -> {
					// ((l1) beasts keep to their territory)
					if (p.kind() == BoardPlaces.Kind.CAMP || kind == BandKind.MONSTERS && !BoardLairs.inTerritory(b, p)) {
						continue;
					}
				}
				case HIGHWAYMEN -> {
					if (!Highwaymen.lonely(server, p)) {
						continue;
					}
				}
				case MERCHANTS, PILGRIMS -> {
					if (enemy) {
						w *= 0.2;
					}
				}
				case NAMED -> {
					// (a camp only a bandits' one; an enemy's town not for a party fighting for a realm)
					if (p.kind() == BoardPlaces.Kind.CAMP && !BanditCamps.is(server, p.faction()) || enemy && p.kind().town()) {
						continue;
					}
					w *= NamedParties.weight(server, b, p);
				}
				default -> {
				}
			}
			// the leader's temper
			if (temper != null) {
				w *= switch (temper) {
					case GREEDY -> p.kind() == BoardPlaces.Kind.MINE ? 2.0 : p.kind() == BoardPlaces.Kind.RUIN || p.kind() == BoardPlaces.Kind.CAMP ? 1.5
						: p.kind() == BoardPlaces.Kind.TAVERN ? 1.3 : 1.0;
					case DUTIFUL -> p.kind() == BoardPlaces.Kind.CROSSROADS || p.kind() == BoardPlaces.Kind.WELL ? 1.5
						: p.faction() == b.home() && p.kind().town() ? 1.5 : 1.0;
					case DEVOUT -> p.kind() == BoardPlaces.Kind.SHRINE ? 2.0 : 1.0;
					case TIMID -> p.kind().wild() || p.kind() == BoardPlaces.Kind.CAMP ? 0.5 : p.kind().shelter() ? 1.5 : 1.0;
					case BRAVE, HOTHEADED -> p.kind() == BoardPlaces.Kind.CAMP ? 2.0 : p.kind() == BoardPlaces.Kind.RUIN ? 1.5 : 1.0;
					case CHEERFUL -> p.kind() == BoardPlaces.Kind.TAVERN || p.kind() == BoardPlaces.Kind.INN ? 1.5 : 1.0;
					case KINDHEARTED -> p.kind() == BoardPlaces.Kind.VILLAGE ? 1.3 : 1.0;
					default -> 1.0;
				};
			}
			// a patrol's realm's creed
			if (creed != null) {
				w *= switch (creed) {
					case CHIVALRY -> p.kind() == BoardPlaces.Kind.CAMP ? 2.0 : 1.0;
					case FAITH -> p.kind() == BoardPlaces.Kind.SHRINE ? 2.0 : 1.0;
					case COIN -> p.kind() == BoardPlaces.Kind.CROSSROADS || p.kind() == BoardPlaces.Kind.INN || p.kind() == BoardPlaces.Kind.MINE ? 1.5 : 1.0;
					case CROWN -> p.faction() == b.home() && p.kind().town() ? 1.5 : 1.0;
					case BLOOD -> p.kind() == BoardPlaces.Kind.CAMP ? 1.5 : 1.0;
					default -> 1.0;
				};
			}
			// war: a patrol toward the enemy's border; bandits make the most of the roads in the trouble
			if (kind == BandKind.PATROL && !enemies.isEmpty()) {
				for (Faction e : enemies) {
					if (p.dist(e.seat()) < 300.0) {
						w *= creed == GreatWars.Creed.CONQUEST || creed == GreatWars.Creed.BLOOD ? 3.0 : 2.0;
						break;
					}
				}
			}
			if (kind == BandKind.BANDITS && anyWar && p.kind() == BoardPlaces.Kind.CROSSROADS) {
				w *= 1.5;
			}
			// (b1) a patrol keeps to the roads where the caravans are passing
			if (kind == BandKind.PATROL) {
				for (Board.Unseen c : caravans) {
					if (p.dist(c.at()) < 300.0) {
						w *= 1.5;
						break;
					}
				}
			}
			// hunters with game to sell: home
			if (kind == BandKind.HUNTERS && b.load() > 0 && p.key().equals(b.homeKey())) {
				w *= 4.0;
			}
			// the hour and the weather
			if (dark && kind == BandKind.MONSTERS && (p.kind() == BoardPlaces.Kind.HUNTING || p.kind() == BoardPlaces.Kind.CROSSROADS)) {
				w *= 2.0;
			}
			if (wet && kind != BandKind.MONSTERS) {
				w *= p.kind().shelter() ? 2.0 : p.kind().wild() ? 0.5 : 1.0;
			}
			if (wet && kind == BandKind.MONSTERS && !b.undead()) {
				w *= p.kind() == BoardPlaces.Kind.RUIN ? 2.0 : 0.5;
			}
			// how far
			w /= 1.0 + p.dist(b.at()) / 300.0;
			if (w > 0.0) {
				scored.add(new Object[] {p, w});
			}
		}
		if (scored.isEmpty()) {
			return null;
		}
		scored.sort(Comparator.comparingDouble((Object[] o) -> -(double)o[1]));
		double best = (double)scored.getFirst()[1];
		int top = 0;
		while (top < scored.size() && (top < TOP_LEAST || (double)scored.get(top)[1] >= best * (1.0 - TOP_SHARE))) {
			top++;
		}
		return (BoardPlaces.Place)scored.get(level.getRandom().nextInt(top))[0];
	}

	/** At dusk: home if near, else the nearest roof (bandits: their camp, else out in the wild). */
	static BoardPlaces.@Nullable Place nightPlace(MinecraftServer server, Band b, BandKind kind) {
		BoardPlaces.Place home = home(server, b);
		if (home != null && home.dist(b.at()) <= NIGHT_HOME) {
			return home;
		}
		Faction f = b.home() >= 0 ? Factions.get(server, b.home()) : null;
		List<Faction> enemies = f != null ? Relations.enemies(server, f) : List.of();
		if (kind == BandKind.BANDITS || kind == BandKind.HIGHWAYMEN) {
			BoardPlaces.Place wild = BoardPlaces.nearest(server, b.at(), NIGHT_REACH, p -> p.kind() == BoardPlaces.Kind.RUIN || p.kind() == BoardPlaces.Kind.HUNTING);
			return wild != null ? wild : home;
		}
		BoardPlaces.Place roof = BoardPlaces.nearest(server, b.at(), NIGHT_REACH, p -> {
			if (!p.kind().shelter()) {
				return false;
			}
			Faction owner = p.faction() >= 0 ? Factions.get(server, p.faction()) : null;
			return owner == null || !enemies.contains(owner) && !ClanPatrols.foes(server, b.home(), owner.id());
		});
		return roof != null ? roof : home;
	}

	private static BoardPlaces.@Nullable Place home(MinecraftServer server, Band b) {
		BoardPlaces.Place p = b.homeKey().isEmpty() ? null : BoardPlaces.get(server, b.homeKey());
		return p != null ? p : new BoardPlaces.Place(BoardPlaces.Kind.HUNTING, b.homePos(), b.home(), "", "home");
	}

	private static Temperaments.@Nullable Temperament temper(Band b) {
		try {
			return b.temper().isEmpty() ? null : Temperaments.Temperament.valueOf(b.temper());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	// ---- seen: in the world --------------------------------------------------------------------------------------------

	/** A band in the world: on its way for real, about its place, or back on paper with nobody near. */
	private static void live(ServerLevel level, Band b) {
		// (a trader's beasts keep with him on their own)
		List<Mob> here = here(level, b);
		Mob lead = null;
		for (Mob m : here) {
			if (!Downed.isDowned(m) && !Captives.bound(m)) {
				lead = m;
				break;
			}
		}
		if (lead == null) {
			if (here.isEmpty()) {
				// (all of them gone from the world some way we didn't see: what's left goes on on paper)
				List<Member> next = new ArrayList<>();
				for (Member m : b.members()) {
					if (!m.inWorld()) {
						next.add(m);
					}
				}
				settle(level.getServer(), b.members(next));
			}
			return;
		}
		if (Board.gone(level, lead.position())) {
			takeOut(level, b, lead);
			return;
		}
		put(level.getServer(), b.at(lead.blockPosition()));
		for (Mob m : here) {
			if (m.getTarget() != null || Comrades.target(m) != null || Rulers.target(m) != null) {
				// (in a fight: they see to it themselves)
				return;
			}
		}
		BandKind kind = b.kindOf();
		long now = level.getGameTime();
		if (kind == BandKind.RONIN && RoadRonin.holds(level, b, here)) {
			// (one of them has stopped a traveller, or is in a bout with one)
			PROGRESS.remove(b.id());
			return;
		}
		if (b.phase() == STAY) {
			if (now >= b.until() && kind != null) {
				next(level, b, kind);
				return;
			}
			if (LyingInWait.settle(level, b, here)) {
				return;
			}
			for (Mob m : here) {
				if (m instanceof PathfinderMob pm) {
					pm.setHomeTo(b.goal(), KEEP_ABOUT);
				}
				if (m.position().distanceTo(Vec3.atBottomCenterOf(b.goal())) > KEEP_ABOUT * 1.5 || m.getNavigation().isDone() && m.getRandom().nextInt(10) == 0) {
					BlockPos spot = b.goal().offset(m.getRandom().nextInt(KEEP_ABOUT) - KEEP_ABOUT / 2, 0, m.getRandom().nextInt(KEEP_ABOUT) - KEEP_ABOUT / 2);
					go(level, m, Vec3.atBottomCenterOf(spot));
				}
			}
			return;
		}
		Vec3 goal = Vec3.atBottomCenterOf(b.goal());
		double d = Math.hypot(lead.getX() - goal.x, lead.getZ() - goal.z);
		if (d <= ARRIVE && kind != null) {
			arrive(level, b.at(lead.blockPosition()), kind);
			return;
		}
		if (kind == BandKind.NAMED && NamedParties.waiting(level, b, lead) || RideAlong.holds(level, RideAlong.BAND, b.id(), lead)) {
			// (a named party waits for the one walking with it; any band for one who paid to ride along: RideAlong)
			PROGRESS.remove(b.id());
			return;
		}
		double[] best = PROGRESS.computeIfAbsent(b.id(), id -> new double[] {Double.MAX_VALUE, now});
		if (d < best[0] - 1.0) {
			best[0] = d;
			best[1] = now;
		}
		Vec3 next = Board.move(level, lead.position(), b.goal(), Board.WAYPOINT);
		if (now - (long)best[1] > STUCK_TICKS) {
			Vec3 hop = lead.position().add(next.subtract(lead.position()).multiply(1.0, 0.0, 1.0).normalize().scale(HOP));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(hop));
			if (!Board.inPlainView(level, ground)) {
				lead.getRootVehicle().teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			}
			best[1] = now;
			return;
		}
		if (lead instanceof PathfinderMob pm) {
			pm.setHomeTo(BlockPos.containing(next), 24);
		}
		go(level, lead, next);
		for (Mob m : here) {
			if (m != lead && !Downed.isDowned(m) && m.distanceTo(lead) > FOLLOW) {
				if (m instanceof PathfinderMob pm) {
					pm.setHomeTo(lead.blockPosition(), 24);
				}
				go(level, m, lead.position());
			}
		}
	}

	/** {@code m} walks to {@code to}: by its brain's walk target if it's a villager, else its own feet. */
	private static void go(ServerLevel level, Mob m, Vec3 to) {
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to));
		RoadTraders.State trader = m.getAttached(RoadTraders.STATE);
		if (trader != null) {
			// (a road trader walks himself and his animals: he's told where)
			m.setAttached(RoadTraders.STATE, trader.withTarget(at));
			return;
		}
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, at, Cavalry.mounted(v) ? RIDE : WALK, 1);
		} else {
			m.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.0);
		}
	}

	// ---- founding (b3) -------------------------------------------------------------------------------------------------

	/** A band wanted at a home place: its kind, home faction and the place. */
	private record Want(BandKind kind, int faction, BoardPlaces.Place home) {
	}

	/** The bands the land should have: by kind, at which homes. */
	private static List<Want> wanted(MinecraftServer server) {
		List<Want> out = new ArrayList<>();
		List<BoardPlaces.Place> villages = new ArrayList<>(), towns = new ArrayList<>(), taverns = new ArrayList<>(), wilds = new ArrayList<>();
		for (BoardPlaces.Place p : BoardPlaces.all(server)) {
			switch (p.kind()) {
				case SEAT -> {
					towns.add(p);
					Faction f = Factions.get(server, p.faction());
					int n = f != null && f.type() == FactionType.KINGDOM ? 2 : 1;
					for (int i = 0; i < n; i++) {
						out.add(new Want(BandKind.PATROL, p.faction(), p));
					}
				}
				case VILLAGE -> {
					towns.add(p);
					villages.add(p);
				}
				case CAMP -> {
					if (BanditCamps.is(server, p.faction())) {
						out.add(new Want(BandKind.BANDITS, p.faction(), p));
					}
				}
				case TAVERN, INN -> taverns.add(p);
				case RUIN -> wilds.add(p);
				case HUNTING -> {
					if ("wild".equals(p.sort())) {
						wilds.add(p);
					}
				}
				default -> {
				}
			}
		}
		// (a Blossom clan's sworn villages keep its roads too: ClanPatrols)
		for (BoardPlaces.Place p : ClanPatrols.villages(server, villages)) {
			out.add(new Want(BandKind.PATROL, p.faction(), p));
		}
		// (Mohknee's ronin and road bandits)
		if (McaCompat.LOADED) {
			for (BoardPlaces.Place p : RoadRonin.homes(server)) {
				out.add(new Want(BandKind.RONIN, -1, p));
			}
			for (BoardPlaces.Place p : Highwaymen.homes(server)) {
				out.add(new Want(BandKind.HIGHWAYMEN, -1, p));
			}
		}
		if (towns.isEmpty()) {
			return out;
		}
		// (spread by a fixed order, so the same towns are home to the same bands from one look to the next)
		towns.sort(Comparator.comparing(BoardPlaces.Place::key));
		wilds.sort(Comparator.comparing(BoardPlaces.Place::key));
		taverns.sort(Comparator.comparing(BoardPlaces.Place::key));
		int n = towns.size();
		for (int i = 0; i < n; i += 2) {
			out.add(new Want(BandKind.HUNTERS, towns.get(i).faction(), towns.get(i)));
		}
		int quarter = Math.max(1, n / 4);
		for (int i = 0; i < quarter; i++) {
			BoardPlaces.Place a = towns.get((i * 4 + 1) % n), c = towns.get((i * 4 + 2) % n);
			out.add(new Want(BandKind.PILGRIMS, a.faction(), a));
			out.add(new Want(BandKind.MERCHANTS, c.faction(), c));
			BoardPlaces.Place t = taverns.isEmpty() ? towns.get((i * 4 + 3) % n) : taverns.get(i % taverns.size());
			out.add(new Want(BandKind.ADVENTURERS, -1, t));
		}
		if (!wilds.isEmpty()) {
			int packs = Math.max(2, n / 3);
			for (int i = 0; i < packs; i++) {
				out.add(new Want(BandKind.MONSTERS, -1, wilds.get(i * 7 % wilds.size())));
			}
		}
		return out;
	}

	/** Missing bands founded at home, a few at a time, out of everyone's sight. */
	private static void found(ServerLevel level) {
		MinecraftServer server = level.getServer();
		// (named parties are NamedParties' to found, and don't count against the land's own bands)
		Map<String, Band> all = new HashMap<>(bands(server));
		all.values().removeIf(b -> b.kindOf() == BandKind.NAMED);
		if (all.size() >= MOST) {
			return;
		}
		// what stands now, counted by kind and home
		Map<String, Integer> have = new HashMap<>();
		for (Band b : all.values()) {
			have.merge(b.kind() + "@" + b.homeKey(), 1, Integer::sum);
		}
		Map<String, Integer> seen = new HashMap<>();
		int made = 0;
		RandomSource random = level.getRandom();
		for (Want w : wanted(server)) {
			String key = w.kind().key() + "@" + w.home().key();
			int n = seen.merge(key, 1, Integer::sum);
			if (n <= have.getOrDefault(key, 0)) {
				continue;
			}
			if (made >= FOUND_AT_ONCE || all.size() + made >= MOST) {
				break;
			}
			if (Board.near(level, Vec3.atBottomCenterOf(w.home().pos()), Board.APPEAR)) {
				continue;
			}
			// ((l2) a den left empty stays so a while, then takes a pack only with nobody near)
			if (w.kind() == BandKind.MONSTERS && !BoardLairs.mayFound(level, w.home())) {
				continue;
			}
			List<Member> members = new ArrayList<>();
			boolean clan = w.kind() == BandKind.PATROL && ClanPatrols.clan(server, w.faction()) != null;
			for (String k : clan ? ClanPatrols.roll(random) : BandKits.roll(w.kind(), random)) {
				members.add(new Member(k, "", new CompoundTag(), BandKits.power(k)));
			}
			Temperaments.Temperament[] tempers = Temperaments.Temperament.values();
			String temper = w.kind() == BandKind.MONSTERS ? "" : tempers[random.nextInt(tempers.length)].name();
			long now = level.getGameTime();
			String id = w.kind().key() + "-" + Long.toString(now, 36) + "-" + Integer.toString(random.nextInt(1 << 20), 36);
			put(server, new Band(id, w.kind().key(), w.faction(), w.home().key(), w.home().pos(), w.home().pos(), w.home().pos(), w.home().key(), STAY,
				now + random.nextInt((int)STAY_LEAST), temper, members, now, 0));
			if (w.kind() == BandKind.MONSTERS) {
				BoardLairs.founded(server, w.home().key(), members.size());
			}
			made++;
		}
		if (made > 0) {
			JaymosKingdoms.LOGGER.debug("[board] {} new band(s) on the board", made);
		}
	}

	/** Counts of the bands by kind (for the board's daily line). */
	static Map<BandKind, Integer> counts(MinecraftServer server) {
		Map<BandKind, Integer> out = new EnumMap<>(BandKind.class);
		for (Band b : bands(server).values()) {
			BandKind k = b.kindOf();
			if (k != null) {
				out.merge(k, 1, Integer::sum);
			}
		}
		return out;
	}
}
