package com.jaymoskingdoms;

import com.jaymoskingdoms.WarData.War;
import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's field-battle picks, 2026-12-19) Two hosts in the open field. While a war is on, now and then one side's host
 * marches and the other's comes out to meet it on open ground between their seats, on the defender's side
 * ({@link #plan}): word goes ahead of them ({@link RoadWord}, so the town boards have it), they camp a few hundred blocks
 * apart the evening before ({@link #CAMP_BACK}: tents, a fire, a banner, sentries a player can pick off), and at first
 * light they fight. Win, and the attacker's march goes on to its siege ({@link WarParties#send}); lose, and that side
 * can't march for {@link #REST_TICKS}. A won field counts for more than its kills ({@link #WIN_KILLS}), and a commander
 * brought down counts as a leader killed.
 *
 * <p><b>Seen or not.</b> With a player within {@link #REAL_RANGE} of the field (and it ticking) the battle is fought for
 * real ({@link Live}): both hosts draw up in line {@link #HALF_GAP}x2 apart, foot in the middle (each realm's own stretch),
 * archers behind, horse on both wings, the commander mounted behind the centre with his banner; the archers loose together
 * on the horn, arcing over their own line (now and then one falls short, {@link #STRAY_ONE_IN}); the attacker's foot
 * advance at a walk to the drums, close with a roar, and the lines fight it out holding their places; the horse wait on
 * the wings for the lines to meet (or the other side's horse to go) and charge; reserves come up from behind as the line
 * thins. Nerve goes with losses: about half gone, or a third with the commander down (less if they were flanked), and the
 * host breaks and runs home, the winners' riders cutting down stragglers; then the winners finish some of the downed by
 * their creed and take some captive, and the rest are left where they lie. Unseen, it's fought on paper
 * ({@link #round}), and its fallen are left on the field for whoever comes ({@link Aftermaths}). A player who comes near
 * while it's on paper finds it under way with what's left; one who walks off folds it back onto paper.
 *
 * <p>Battles are saved ({@link #BOOK}); the soldiers in the field aren't (after a restart they're mustered again from
 * what's left). Kingdoms only, no fighter cap and no hour it must stop by (Andy's s2, w7).
 */
public final class FieldBattles {
	// ---- when and where ---------------------------------------------------------------------------------------------
	/** How often wars are looked at for a battle (ticks); the first one this long after the war starts; then one every this long (half in a great war). */
	static final int CHECK = 200;
	static final long FIRST_AFTER = 2400L, EVERY_TICKS = 72000L;
	/** The loser can't march for this long (ticks). */
	static final long REST_TICKS = 72000L;
	/** Word goes out at least this long before they camp (ticks). */
	static final long GATHER_TICKS = 2400L;
	/** Dusk (they camp) and first light (they fight), by the clock's time of day; a camp lasts at most this long whatever the clock does (ticks). */
	static final long DUSK = 11200L, FIRST_LIGHT = 23400L, MORNING_END = 1000L, CAMP_MOST = 14000L;
	/** The field: on the line between the seats, this far from the defender's (or at the middle if nearer), never this near a settlement. */
	static final double FIELD_FROM_DEFENDER = 0.35, FIELD_MIN = 96.0, SETTLEMENT_CLEAR = 96.0;
	/** Looking for the flattest open ground about it: this far either way, at this step; the field sampled this far out along and across. */
	static final int SEARCH = 40, SEARCH_STEP = 10, FIELD_ALONG = 40, FIELD_ACROSS = 24, SAMPLE = 8;
	// ---- the hosts --------------------------------------------------------------------------------------------------
	/** A host's size: ordinary {@code 12 + army/4} kept to 12-20, a great war's {@code 25 + army/4} kept to 25-40; reserves a third more. */
	static final int MEDIUM_MIN = 12, MEDIUM_MAX = 20, LARGE_MIN = 25, LARGE_MAX = 40, ARMY_PER = 4, RESERVE_PART = 3;
	/** Of a host: this part archers; horse by wealth (prosperous, wealthy); sellswords a great war's host takes from its chest. */
	static final float ARCHERS = 0.3F, RIDERS_PROSPEROUS = 0.15F, RIDERS_WEALTHY = 0.25F;
	static final int MERCS = 6;
	// ---- drawn up ---------------------------------------------------------------------------------------------------
	/** The lines start this far either side of the field's middle; the camps this far back. */
	static final double HALF_GAP = 35.0, CAMP_BACK = 110.0;
	/** A foot block's men; blocks this wide; archers this far behind the foot; horse this far out beyond the foot; commander, reserves this far back. */
	static final int BLOCK_MEN = 10;
	static final double BLOCK_WIDE = Formations.LINE_WIDTH * Formations.SPACING + 2.0, ARCHERS_BACK = 7.0, WING_OUT = 9.0, WING_BACK = 3.0,
		COMMANDER_BACK = 18.0, RESERVE_BACK = 26.0, RESERVE_UP = 4.0, ARCHERS_FALL_BACK = 10.0, CHIEF_AHEAD = 3.0, BEASTS_AHEAD = 5.0,
		CROWD_WIDE = 16.0, CROWD_DEEP = 8.0, CROWD_STRAY = 4.0;
	// ---- the fight --------------------------------------------------------------------------------------------------
	/** Real with a player this near the field; folded back onto paper with none this near. */
	static final double REAL_RANGE = 160.0, FOLD_RANGE = 256.0;
	/** Live battles are driven this often (ticks); this many soldiers put in the field a step. */
	static final int TICK = 10, SPAWN_PER_STEP = 8;
	/** Drawing up takes at least this long after the last one is in the field (ticks). */
	static final long DRAW_TICKS = 160L;
	/** Volleys: this many before the advance, this often (ticks), each archer's shot this fast at most; one shot in this many falls among friends. */
	static final int OPENING_VOLLEYS = 3, STRAY_ONE_IN = 10;
	static final long VOLLEY_EVERY = 80L, ADVANCE_VOLLEY_EVERY = 100L;
	static final float SHOT_MAX = 3.0F, SHOT_SPREAD = 5.0F;
	/** The advance: this far a step (blocks); the drums this often (ticks); a host out-shot by this much advances too. */
	static final double ADVANCE_STEP = 0.5;
	static final long DRUM_EVERY = 60L;
	static final float OUTSHOT = 0.7F;
	/** The lines close with a roar this near, and stop closing this near. */
	static final double CLOSE_GAP = 10.0, MEET_GAP = 2.0;
	/** A soldier fights for himself with a foe this near, whatever his place. */
	static final double SELF_DEFENCE = 4.0;
	/** The horse go when the lines meet, the other side's horse go, or this long after the volleys began (ticks). */
	static final long HORSE_WAIT = 800L;
	/** Flanked: an enemy rider this near one of a host's own. */
	static final double FLANK_NEAR = 6.0;
	/** Reserves come up when a host's men in the field fall below this part of those put there. */
	static final float RESERVE_AT = 0.6F;
	/** Nerve: a host breaks at this part fallen; this with its commander down; this less if it was flanked. */
	static final float BREAK = 0.5F, BREAK_NO_COMMANDER = 0.33F, FLANKED = 0.08F;
	/** (Andy's o6) A horde day's dead break only once this much of them is down. */
	static final float DEAD_BREAK = 0.85F;
	/** The rout: the winners' horse ride down stragglers this long, within this (ticks, blocks); then the winners see to the downed. */
	static final long ROUT_TICKS = 400L;
	static final double CHASE = 32.0;
	/** Fleeing or going home: gone once out of sight with no player this near (or with none in sight of the field at all). */
	static final double GONE_RANGE = 48.0;
	/** Captives the winners take at most; how long after the battle those still in the field are looked after (ticks). */
	static final int CAPTIVES = 3;
	static final long WIND_DOWN = 24000L, LIVE_MOST = 24000L;
	// ---- on paper ---------------------------------------------------------------------------------------------------
	/** A paper round this often (ticks); the first rounds are volleys; losses a round. */
	static final long ROUND_TICKS = 100L;
	static final int VOLLEY_ROUNDS = 2;
	static final float VOLLEY_LOSS = 0.12F, MELEE_LOSS = 0.07F, COMMANDER_FALLS = 0.04F, ROUT_LOSS = 0.6F;
	/** Fallen left on the field on paper: at most this many. */
	static final int LEFT_MOST = 24;
	// ---- the score ----------------------------------------------------------------------------------------------------
	/** A won field counts as this many more kills (twice in a great war). */
	static final int WIN_KILLS = 5;
	// ---- engines and field works ----------------------------------------------------------------------------------------
	/**
	 * (Andy's e1-e2) Engines a host brings: none below {@link SiegeTrain#ENGINE_TREASURY}; else 1, 2 with this much in the
	 * lead realm's treasury; a great war's 3, 4, 5 at these.
	 */
	static final long TWO_ENGINES = 1500L, FOUR_ENGINES = 2500L, FIVE_ENGINES = 4000L;
	/** The engines stand this far behind the front, this far apart; their earth bank this far before them; the commander behind them. */
	static final double ENGINES_BACK = 14.0, ENGINES_APART = 8.0, BANK_AHEAD = 2.0;
	/** Field works: stakes this far before the archers, a mantlet to each archer block this far before it. */
	static final double STAKES_AHEAD = 2.0, MANTLET_AHEAD = 1.5;
	/** (Andy's e4) An engine holds fire at anyone with one of its own side this near (blocks): a mixed melee. */
	static final double MIXED = 5.0;
	/** Who stands this near one in the enemy's ranks counts toward how thick they are there. */
	static final double PACKED = 3.0;
	/** On paper an engine is worth this much power, and adds this much to its side's volleys. */
	static final float ENGINE_POWER = 2.5F, ENGINE_VOLLEY = 0.4F;
	// ---- camps ------------------------------------------------------------------------------------------------------
	static final int SENTRIES = 3, TENTS = 3;
	static final double SENTRY_RING = 8.0;
	/** A ruler riding out to lead: taken only with no player this near them. */
	static final double RULER_UNSEEN = 64.0;
	/** Tags: a shot that falls short among friends; a ruler out leading their host. */
	public static final String STRAY_TAG = "jaymoskingdoms.stray_shot", RULER_TAG = "jaymoskingdoms.field_ruler";

	static final int GATHER = 0, CAMP = 1, FIGHT = 2;
	static final int F_REFINED = 1, F_GREAT = 2;
	static final int H_COMMANDER_DOWN = 1, H_FLANKED = 2, H_CAMPED = 4, H_RULER = 8, H_WORKS = 16;
	/** (FieldMusters) A host of risers in townsfolk's clothes and tools; a crowd with no formation, its chief at its front. */
	static final int H_REBELS = 32, H_CROWD = 64;
	/** (FieldMusters, Andy's o6) A horde day's dead: no realm of theirs, zombies and skeletons. */
	static final int H_DEAD = 128;
	/**
	 * (Andy's o1-o7, FieldMusters) What a battle is ({@link Battle#kind}, kept in its flags): one of a war; a greenskin
	 * warhost; two camps' feud; a rising; an illager hold's army; a haven and a purist realm; a horde day; one called.
	 */
	static final int K_WAR = 0, K_WARHOST = 1, K_FEUD = 2, K_REBELLION = 3, K_ILLAGER = 4, K_HAVEN = 5, K_HORDE = 6, K_CHALLENGE = 7, KIND_SHIFT = 8;

	/** One realm's men in a host, still standing (on paper): its own stretch of the line (a vassal's men are their overlord's). */
	static final class Band {
		final int realm;
		int foot, archers, riders;

		Band(int realm, int foot, int archers, int riders) {
			this.realm = realm;
			this.foot = foot;
			this.archers = archers;
			this.riders = riders;
		}

		int standing() {
			return this.foot + this.archers + this.riders;
		}

		static final Codec<Band> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("realm").forGetter(b -> b.realm),
				Codec.INT.fieldOf("foot").forGetter(b -> b.foot),
				Codec.INT.fieldOf("archers").forGetter(b -> b.archers),
				Codec.INT.fieldOf("riders").forGetter(b -> b.riders))
			.apply(i, Band::new));
	}

	/** One side's host: its principal, the realm that leads it, its bands, reserves still back, how many it started with and has lost. */
	static final class Host {
		final int side, lead;
		final List<Band> bands;
		int reserve, start, fallen, casters, flags, engines;
		/** (FieldMusters) Beasts and the like it brings, by letter ('b' war barrel, 'o' ogre, 'f' froglin, 'g' redstone golem, 'r' ravager), still standing. */
		final Map<String, Integer> kit;

		Host(int side, int lead, List<Band> bands, int reserve, int start, int fallen, int casters, int flags, int engines) {
			this(side, lead, bands, reserve, start, fallen, casters, flags, engines, Map.of());
		}

		Host(int side, int lead, List<Band> bands, int reserve, int start, int fallen, int casters, int flags, int engines, Map<String, Integer> kit) {
			this.side = side;
			this.lead = lead;
			this.bands = new ArrayList<>(bands);
			this.reserve = reserve;
			this.start = start;
			this.fallen = fallen;
			this.casters = casters;
			this.flags = flags;
			this.engines = engines;
			this.kit = new HashMap<>(kit);
		}

		int beasts() {
			int n = 0;
			for (int v : this.kit.values()) {
				n += Math.max(0, v);
			}
			return n;
		}

		boolean has(int flag) {
			return (this.flags & flag) != 0;
		}

		void set(int flag) {
			this.flags |= flag;
		}

		int standing() {
			int n = this.reserve;
			for (Band b : this.bands) {
				n += b.standing();
			}
			return n;
		}

		int archers() {
			int n = 0;
			for (Band b : this.bands) {
				n += b.archers;
			}
			return n;
		}

		int riders() {
			int n = 0;
			for (Band b : this.bands) {
				n += b.riders;
			}
			return n;
		}

		/** Fallen this far (0-1) breaks it. */
		float breaksAt() {
			if (this.has(H_DEAD)) {
				// ((Andy's o6) the dead don't lose heart: they come on till nearly all are down)
				return DEAD_BREAK;
			}
			return (this.has(H_COMMANDER_DOWN) ? BREAK_NO_COMMANDER : BREAK) - (this.has(H_FLANKED) ? FLANKED : 0.0F);
		}

		boolean broken() {
			return this.start > 0 && this.fallen >= this.start * this.breaksAt();
		}

		static final Codec<Host> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("side").forGetter(h -> h.side),
				Codec.INT.fieldOf("lead").forGetter(h -> h.lead),
				Band.CODEC.listOf().fieldOf("bands").forGetter(h -> h.bands),
				Codec.INT.optionalFieldOf("reserve", 0).forGetter(h -> h.reserve),
				Codec.INT.fieldOf("start").forGetter(h -> h.start),
				Codec.INT.optionalFieldOf("fallen", 0).forGetter(h -> h.fallen),
				Codec.INT.optionalFieldOf("casters", 0).forGetter(h -> h.casters),
				Codec.INT.optionalFieldOf("flags", 0).forGetter(h -> h.flags),
				Codec.INT.optionalFieldOf("engines", 0).forGetter(h -> h.engines),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("kit", Map.of()).forGetter(h -> h.kit))
			.apply(i, Host::new));
	}

	/** A battle: its war, the attacking and defending realms, where, which way the attacker faces, its clock, its hosts (attacker's first). */
	static final class Battle {
		final int id, war, from, target;
		BlockPos field;
		float yaw;
		final long planned;
		long phaseAt;
		int phase, flags;
		String word;
		final Host a, d;
		int round, winner;
		/** (FieldHeralds) Players asked, and the side and part each took (by their id); a led host's orders ("o0", "o1"). */
		final Map<String, Integer> players;

		Battle(int id, int war, int from, int target, BlockPos field, float yaw, long planned, long phaseAt, int phase, int flags, String word,
			Host a, Host d, int round, int winner, Map<String, Integer> players) {
			this.id = id;
			this.war = war;
			this.from = from;
			this.target = target;
			this.field = field;
			this.yaw = yaw;
			this.planned = planned;
			this.phaseAt = phaseAt;
			this.phase = phase;
			this.flags = flags;
			this.word = word;
			this.a = a;
			this.d = d;
			this.round = round;
			this.winner = winner;
			this.players = new HashMap<>(players);
		}

		Host host(int h) {
			return h == 0 ? this.a : this.d;
		}

		boolean great() {
			return (this.flags & F_GREAT) != 0;
		}

		int kind() {
			return (this.flags >> KIND_SHIFT) & 15;
		}

		/** The way host {@code h} faces. */
		float facing(int h) {
			return h == 0 ? this.yaw : Mth.wrapDegrees(this.yaw + 180.0F);
		}

		/** Where host {@code h}'s front stands to start, and where it camps. */
		Vec3 line(int h) {
			return Vec3.atBottomCenterOf(this.field).subtract(Formations.facing(this.facing(h)).scale(HALF_GAP));
		}

		Vec3 camp(int h) {
			return Vec3.atBottomCenterOf(this.field).subtract(Formations.facing(this.facing(h)).scale(CAMP_BACK));
		}

		static final Codec<Battle> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(b -> b.id),
				Codec.INT.fieldOf("war").forGetter(b -> b.war),
				Codec.INT.fieldOf("from").forGetter(b -> b.from),
				Codec.INT.fieldOf("target").forGetter(b -> b.target),
				BlockPos.CODEC.fieldOf("field").forGetter(b -> b.field),
				Codec.FLOAT.fieldOf("yaw").forGetter(b -> b.yaw),
				Codec.LONG.fieldOf("planned").forGetter(b -> b.planned),
				Codec.LONG.fieldOf("phase_at").forGetter(b -> b.phaseAt),
				Codec.INT.fieldOf("phase").forGetter(b -> b.phase),
				Codec.INT.optionalFieldOf("flags", 0).forGetter(b -> b.flags),
				Codec.STRING.optionalFieldOf("word", "").forGetter(b -> b.word),
				Host.CODEC.fieldOf("a").forGetter(b -> b.a),
				Host.CODEC.fieldOf("d").forGetter(b -> b.d),
				Codec.INT.optionalFieldOf("round", 0).forGetter(b -> b.round),
				Codec.INT.optionalFieldOf("winner", -1).forGetter(b -> b.winner),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("players", Map.of()).forGetter(b -> b.players))
			.apply(i, Battle::new));
	}

	/** Battles planned or under way; when each war may next have one ("war"); until when each side of a war rests ("war|side"). */
	static final class Book {
		final List<Battle> battles;
		final Map<String, Long> next, rest;
		int nextId;

		Book(List<Battle> battles, Map<String, Long> next, Map<String, Long> rest, int nextId) {
			this.battles = new ArrayList<>(battles);
			this.next = new HashMap<>(next);
			this.rest = new HashMap<>(rest);
			this.nextId = nextId;
		}

		static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
				Battle.CODEC.listOf().optionalFieldOf("battles", List.of()).forGetter(b -> b.battles),
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("next", Map.of()).forGetter(b -> b.next),
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("rest", Map.of()).forGetter(b -> b.rest),
				Codec.INT.optionalFieldOf("next_id", 0).forGetter(b -> b.nextId))
			.apply(i, Book::new));
	}

	/** On the Overworld. Saved. */
	static final AttachmentType<Book> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("field_battles"), b -> b.persistent(Book.CODEC));

	// ---- in the world -------------------------------------------------------------------------------------------------

	static final int FOOT = 0, ARCHER = 1, RIDER = 2, COMMANDER = 3, CASTER = 4, SENTRY = 5, RESERVE = 6, CREW = 7, BEAST = 8;
	static final int DRAW = 0, VOLLEYS = 1, ADVANCE = 2, MELEE = 3, ROUT = 4, AFTER = 5;

	/** Where a block of a host stands: so far to the right of the host's front middle, so far back; its kind. */
	record Slot(int host, int kind, double right, double back) {
	}

	/** A soldier in the field: his host, band and kind, his slot; fallen (counted), fled or going home, charging, a foe at him. */
	static final class Unit {
		final UUID id;
		final int host, band;
		int kind, slot;
		/** (a crewman) the engine he works. */
		@Nullable UUID engine;
		/** (a beast, FieldMusters) its letter in its host's kit. */
		char beast;
		boolean fallen, leaving, charging, pressed;
		/** (FieldHeralds) on his way to ask a player which side they're on. */
		boolean herald;
		@Nullable BlockPos last;
		/** (a rider, FieldCavalry) his part in the charge and since when, his charge built, where he rides through to, his horse, whether it bolted, whom he rode down and until when. */
		int ride;
		long rideAt;
		float charge;
		@Nullable Vec3 through;
		@Nullable UUID horse;
		boolean bolted;
		final Map<UUID, Long> hitAt = new HashMap<>();

		Unit(UUID id, int host, int band, int kind, int slot) {
			this.id = id;
			this.host = host;
			this.band = band;
			this.kind = kind;
			this.slot = slot;
		}
	}

	record Pending(int host, int band, int kind, int slot, int engine) {
		Pending(int host, int band, int kind, int slot) {
			this(host, band, kind, slot, -1);
		}
	}

	/** A battle fought where it's seen (or its camps' sentries, or its winding down after). Not saved. */
	static final class Live {
		final int id;
		final List<Unit> units = new ArrayList<>();
		final Map<UUID, Unit> byId = new HashMap<>();
		final List<Slot> slots = new ArrayList<>();
		final Deque<Pending> queue = new ArrayDeque<>();
		final Vec3[] front = new Vec3[2];
		final boolean[] advancing = new boolean[2], closed = new boolean[2], charged = new boolean[2], reserved = new boolean[2];
		final int[] put = new int[2];
		/** (FieldCavalry) when each host's horse may next charge; until when each foot block has its spears set; the time now. */
		final long[] nextCharge = new long[2];
		final Map<Integer, Long> setUntil = new HashMap<>();
		long now;
		/** The engines in the field, and whose; those already counted lost. */
		final List<UUID> engines = new ArrayList<>();
		final List<Integer> engineHost = new ArrayList<>();
		final java.util.Set<UUID> enginesLost = new java.util.HashSet<>();
		/** Whether a host has put its war elephant in the field. */
		final boolean[] elephant = new boolean[2];
		int stage = DRAW, volleys, loser = -1, reserveSlot0 = -1, reserveSlot1 = -1;
		long stageAt, lastPut, nextVolley, nextDrum, began, doneAt = -1;
		/** (FieldHeralds) Each host's parts' orders from a player leading it (-1: the captain's); players who took a side, and their people, by host; whose people are placed; who was there while it was fought; how many each downed; who downed each host's commander; companies placed per host. */
		final int[][] orders = {{-1, -1, -1, -1}, {-1, -1, -1, -1}};
		final Map<UUID, Integer> sides = new HashMap<>(), company = new HashMap<>(), downs = new HashMap<>();
		final java.util.Set<UUID> placed = new java.util.HashSet<>(), fought = new java.util.HashSet<>();
		final UUID[] commanderBy = new UUID[2];
		final int[] companies = new int[2];
		/** A camp's sentries only, not the battle. */
		boolean camp;
		/** Over: those still about go home. */
		boolean done;

		Live(int id, long now) {
			this.id = id;
			this.stageAt = now;
			this.began = now;
		}
	}

	private static final Map<Integer, Live> LIVE = new HashMap<>();
	/** Who is in which battle's field: soldier → battle. */
	private static final Map<UUID, Integer> MEMBERS = new HashMap<>();
	/** Rulers loaded still out from a battle lost to a restart (sent home next tick). */
	private static final List<PathfinderMob> HOME_RULERS = new ArrayList<>();

	private FieldBattles() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FieldBattles::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob ruler && entity.entityTags().contains(RULER_TAG) && !MEMBERS.containsKey(entity.getUUID())) {
				HOME_RULERS.add(ruler);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			MEMBERS.clear();
			HOME_RULERS.clear();
		});
	}

	static Book book(ServerLevel level) {
		Book book = level.getAttached(BOOK);
		if (book == null) {
			book = new Book(List.of(), Map.of(), Map.of(), 0);
			level.setAttached(BOOK, book);
		}
		return book;
	}

	static void save(ServerLevel level, Book book) {
		level.setAttached(BOOK, book);
	}

	// ---- for the rest of the pack -------------------------------------------------------------------------------------

	/** {@code id} is in a battle's field (WarParties leaves him be). */
	static boolean member(UUID id) {
		return MEMBERS.containsKey(id);
	}

	/**
	 * (WarParties) {@code side} of {@code war} sends no party now: a battle of the war is coming or under way (the march is
	 * the battle's), or the side lost its last and is resting.
	 */
	static boolean holds(MinecraftServer server, int war, int side, long now) {
		Book book = book(Factions.level(server));
		for (Battle b : book.battles) {
			if (b.war == war) {
				return true;
			}
		}
		return now < book.rest.getOrDefault(war + "|" + side, Long.MIN_VALUE);
	}

	/** (Skirmishes) {@code player} is near a battle being fought: its music plays. */
	public static boolean heard(ServerPlayer player) {
		for (Live live : LIVE.values()) {
			if (live.camp || live.done || live.stage >= AFTER) {
				continue;
			}
			for (int h = 0; h < 2; h++) {
				Vec3 front = live.front[h];
				if (front != null && Math.hypot(player.getX() - front.x, player.getZ() - front.z) < REAL_RANGE * 0.6) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * (ProjectileAlliesMixin) Whether {@code shot}, loosed by someone in a battle's field, hits {@code target}: false for one
	 * of the shooter's own host (over their heads), true for one that falls short among them ({@link #STRAY_TAG}); null if
	 * it isn't a battle's shot at one of its own (the usual rules).
	 */
	public static @Nullable Boolean shot(Projectile shot, Entity target) {
		Entity owner = shot.getOwner();
		if (owner == null || owner == target) {
			return null;
		}
		Integer battle = MEMBERS.get(owner.getUUID());
		if (battle == null || !battle.equals(MEMBERS.get(target.getUUID())) && !(target instanceof LivingEntity && LIVE.get(battle) != null
			&& FieldHeralds.sideIn(LIVE.get(battle), target.getUUID()) >= 0)) {
			return null;
		}
		Live live = LIVE.get(battle);
		Unit a = live == null ? null : unit(live, owner.getUUID());
		if (a == null) {
			return null;
		}
		// (a player who took this side, or one of their people, counts as one of its own: Andy's p1-p4)
		Unit b = unit(live, target.getUUID());
		int host = b != null ? b.host : FieldHeralds.sideIn(live, target.getUUID());
		if (host != a.host) {
			// ((Andy's o3) the other host's, even of the same realm: a rising's)
			return host >= 0 ? Boolean.TRUE : null;
		}
		return shot.entityTags().contains(STRAY_TAG);
	}

	/**
	 * (WarParties.villagerStep) For one of a battle's soldiers: true while the battle moves him (drawing up, the advance,
	 * horse waiting, the archers' volleys, fleeing, going home); false while he fights for himself; null for one not in a
	 * battle.
	 */
	static @Nullable Boolean step(ServerLevel level, Worker w) {
		Integer battle = MEMBERS.get(w.mob().getUUID());
		if (battle == null) {
			return null;
		}
		Live live = LIVE.get(battle);
		Unit u = live == null ? null : unit(live, w.mob().getUUID());
		if (u == null || Downed.isDowned(w.mob())) {
			return false;
		}
		return held(live, u);
	}

	/** (Workers) {@code mob}, a ruler, is out leading a host. */
	static boolean ridesOut(PathfinderMob mob) {
		return mob.entityTags().contains(RULER_TAG) && MEMBERS.containsKey(mob.getUUID());
	}

	/** (Workers) A ruler out leading a host: held by the battle as its commander (false while fighting for themselves). */
	static boolean rulerStep(ServerLevel level, Worker w) {
		Boolean held = step(level, w);
		return held != null && held;
	}

	private static boolean held(Live live, Unit u) {
		if (u.herald && !u.fallen && !u.leaving) {
			// (walked to a player by FieldHeralds)
			return true;
		}
		if (u.leaving || u.charging && !u.fallen) {
			// (a charging rider rides where he's sent: FieldCavalry)
			return true;
		}
		if (u.pressed || u.fallen) {
			return false;
		}
		if (live.camp) {
			// (a camp's sentry walks his round as a guard does)
			return false;
		}
		return switch (u.kind) {
			case COMMANDER, CREW -> true;
			case RIDER -> live.stage < ROUT;
			// (Andy's p3: archers ordered to charge draw and go in)
			case ARCHER -> !live.closed[u.host] && live.orders[u.host][FieldHeralds.ARCHERS] != FieldHeralds.CHARGE;
			// ((Andy's c3) spearmen with horse coming at them stand braced)
			default -> !live.closed[u.host] || FieldCavalry.setNow(live, u, live.now);
		};
	}

	private static @Nullable Unit unit(Live live, UUID id) {
		return live.byId.get(id);
	}

	/** (FieldHeralds) Battle {@code id}'s field (or camp) where it's seen, or null. */
	static @Nullable Live liveOf(int id) {
		return LIVE.get(id);
	}

	/** (FieldHeralds) The battles planned or under way. */
	static List<Battle> battles(MinecraftServer server) {
		return book(Factions.level(server)).battles;
	}

	/** (FieldCavalry) {@code id}'s place in {@code live}, or null. */
	static @Nullable Unit unitOf(Live live, UUID id) {
		return live.byId.get(id);
	}

	// ---- the clock --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!HOME_RULERS.isEmpty()) {
			List<PathfinderMob> rulers = List.copyOf(HOME_RULERS);
			HOME_RULERS.clear();
			for (PathfinderMob ruler : rulers) {
				if (ruler.isAlive()) {
					rulerHome(level, ruler);
				}
			}
		}
		if (now % CHECK == 7) {
			plan(server, level, now);
		}
		if (now % FieldCavalry.STEP == 0) {
			// (Andy's c2) the horse running down whoever is in the way
			for (Live live : LIVE.values()) {
				if (!live.camp && !live.done && live.stage >= VOLLEYS && live.stage <= ROUT) {
					FieldCavalry.runDown(level, live, now);
				}
			}
		}
		if (now % TICK != 3) {
			return;
		}
		Book book = book(level);
		boolean changed = false;
		for (Iterator<Battle> it = book.battles.iterator(); it.hasNext(); ) {
			Battle b = it.next();
			try {
				if (drive(level, book, b, now)) {
					it.remove();
				}
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("[field] battle {} failed and was given up", b.id, e);
				end(level, b, false);
				it.remove();
			}
			changed = true;
		}
		if (changed) {
			save(level, book);
		}
		// the fields of battles over: those still about go home
		for (Live live : List.copyOf(LIVE.values())) {
			if (live.done) {
				windDown(level, live, now);
			}
		}
	}

	// ---- planning -----------------------------------------------------------------------------------------------------

	/** Each war under way with no battle coming gets one when its time comes. */
	private static void plan(MinecraftServer server, ServerLevel level, long now) {
		Book book = book(level);
		boolean changed = false;
		for (War war : WarData.wars(server)) {
			if (!war.active() || Wars.joined(server, war) || book.battles.stream().anyMatch(b -> b.war == war.id())) {
				continue;
			}
			long next = book.next.getOrDefault(Integer.toString(war.id()), war.startsAt() + FIRST_AFTER);
			if (now < next) {
				continue;
			}
			Battle b = battle(server, level, book, war, now);
			// (none possible now: tried again in a while)
			book.next.put(Integer.toString(war.id()), now + (b == null ? EVERY_TICKS / 8 : EVERY_TICKS));
			if (b != null) {
				book.battles.add(b);
			}
			changed = true;
		}
		// (forget what's kept for wars that are over)
		changed |= book.next.keySet().removeIf(k -> k.chars().allMatch(Character::isDigit) && WarData.war(server, Integer.parseInt(k)) == null);
		// (Andy's o1-o7) battles outside wars: greenskin warhosts (the rest are called by what sets them off)
		changed |= FieldMusters.plan(server, level, book, now);
		changed |= book.rest.entrySet().removeIf(e -> now >= e.getValue());
		if (changed) {
			save(level, book);
		}
	}

	/**
	 * A battle of {@code war}: the side ahead marches (the war's attacker to start with, or when even) from its realm nearest
	 * the other side, on the nearest of the other's; its field on the line between their seats, on the defender's side.
	 */
	private static @Nullable Battle battle(MinecraftServer server, ServerLevel level, Book book, War war, long now) {
		boolean first = !book.next.containsKey(Integer.toString(war.id()));
		int side = first || war.attacker().score() >= war.defender().score() ? war.attacker().principal() : war.defender().principal();
		int enemy = Wars.otherSide(war, side);
		Faction from = null, target = null;
		double best = Double.MAX_VALUE;
		for (Faction f : Wars.members(server, side)) {
			for (Faction t : Wars.members(server, enemy)) {
				if (f.id() == t.id() || Wars.onSide(server, t.id(), side)) {
					continue;
				}
				double d = Raids.horizontal(f.seat(), t.seat());
				if (d < best && d < Raids.NO_ROAD) {
					best = d;
					from = f;
					target = t;
				}
			}
		}
		if (from == null || target == null) {
			return null;
		}
		Vec3 a = Vec3.atBottomCenterOf(from.seat()), d = Vec3.atBottomCenterOf(target.seat());
		double length = Math.sqrt(best);
		if (length < 8.0) {
			return null;
		}
		Vec3 toward = a.subtract(d).normalize();
		double out = length < FIELD_MIN * 2.0 ? length / 2.0 : Math.max(FIELD_MIN, Math.min(length * FIELD_FROM_DEFENDER, length - FIELD_MIN));
		Vec3 spot = d.add(toward.scale(out));
		BlockPos field = BlockPos.containing(spot.x, d.y, spot.z);
		float yaw = Formations.yawTo(a, d);
		boolean great = GreatWars.great(server, war);
		int id = book.nextId++;
		Host attackers = host(server, level, war, side, from, great), defenders = host(server, level, war, enemy, target, great);
		if (attackers.start <= 0 || defenders.start <= 0) {
			return null;
		}
		Battle b = new Battle(id, war.id(), from.id(), target.id(), field, yaw, now, now, GATHER, great ? F_GREAT : 0, "", attackers, defenders, 0, -1, Map.of());
		refine(level, b);
		// (Andy's w5) word goes ahead of them, and the town boards have it; the horns are heard at both seats
		b.word = RoadWord.word(level, "battle_gathering", "@" + from.name(), "", "@" + target.name(), "", b.field, 0);
		for (Faction f : new Faction[] {from, target}) {
			for (ServerPlayer p : Raids.players(level, f.seat(), Raids.ANNOUNCE_RANGE)) {
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 2.0F, 0.8F);
			}
		}
		JaymosKingdoms.LOGGER.info("[field] {} ({}) marches on {} ({}): battle {} at {}", from.name(), attackers.start, target.name(), defenders.start, id, b.field);
		return b;
	}

	/**
	 * (FieldMusters, Andy's o1-o7) Books a battle outside a war: {@code from}'s host {@code a} meets {@code target}'s
	 * {@code d} at {@code field} (null: on the line between their seats, on the target's side), the attacker facing
	 * {@code yaw} there. {@code ref} is what it's about (kept negative in the war's place, so no war takes it for its own).
	 * Word goes ahead of it as of a war's. Null if there's no field to be had.
	 */
	static @Nullable Battle call(ServerLevel level, int kind, int ref, Faction from, Faction target, Host a, Host d, boolean great,
		@Nullable BlockPos field, float yaw) {
		Book book = book(level);
		long now = level.getGameTime();
		if (field == null) {
			Vec3 fa = Vec3.atBottomCenterOf(from.seat()), fd = Vec3.atBottomCenterOf(target.seat());
			double length = fa.distanceTo(fd);
			if (length < 8.0 || length >= Raids.NO_ROAD) {
				return null;
			}
			double out = length < FIELD_MIN * 2.0 ? length / 2.0 : Math.max(FIELD_MIN, Math.min(length * FIELD_FROM_DEFENDER, length - FIELD_MIN));
			Vec3 spot = fd.add(fa.subtract(fd).normalize().scale(out));
			field = BlockPos.containing(spot.x, fd.y, spot.z);
			yaw = Formations.yawTo(fa, fd);
		}
		if (a.start <= 0 || d.start <= 0) {
			return null;
		}
		int id = book.nextId++;
		Battle b = new Battle(id, -2 - ref, from.id(), target.id(), field, yaw, now, now, GATHER, (great ? F_GREAT : 0) | kind << KIND_SHIFT, "", a, d, 0, -1,
			Map.of());
		refine(level, b);
		b.word = RoadWord.word(level, FieldMusters.word(b, -1), "@" + from.name(), "", "@" + target.name(), "", b.field, 0);
		book.battles.add(b);
		save(level, book);
		JaymosKingdoms.LOGGER.info("[field] {} ({}) against {} ({}): battle {} (kind {}) at {}", from.name(), a.start, target.name(), d.start, id, kind, b.field);
		return b;
	}

	/** (FieldMusters) Whether a battle of {@code kind} about {@code ref} is booked or under way. */
	static boolean booked(MinecraftServer server, int kind, int ref) {
		for (Battle b : book(Factions.level(server)).battles) {
			if (b.kind() == kind && b.war == -2 - ref) {
				return true;
			}
		}
		return false;
	}

	/** (FieldMusters) Whether {@code a}'s and {@code b}'s bands are out against each other in a battle (any kind but a war's). */
	static boolean against(MinecraftServer server, int a, int b) {
		for (Battle x : book(Factions.level(server)).battles) {
			if (x.kind() != K_WAR && (x.from == a && x.target == b || x.from == b && x.target == a)) {
				return true;
			}
		}
		return false;
	}

	/** (FieldMusters) One realm's host on its own (no war's pledges): {@code size} men, archers and horse by its wealth. */
	static Host realmHost(MinecraftServer server, int side, Faction lead, int size, boolean great) {
		size += Tempers.warExtra(lead);
		float horse = Wealth.atLeast(server, lead, Wealth.Tier.WEALTHY) ? RIDERS_WEALTHY : Wealth.atLeast(server, lead, Wealth.Tier.PROSPEROUS) ? RIDERS_PROSPEROUS : 0.0F;
		int riders = Math.round(size * horse), archers = Math.round(size * ARCHERS);
		List<Band> bands = List.of(new Band(lead.id(), Math.max(0, size - riders - archers), archers, riders));
		int reserve = size / RESERVE_PART;
		int casters = Math.min(WarParties.CASTERS_MAX, Math.max(0, lead.holdings().count(Sorcery.WIZARD) + lead.holdings().count(Sorcery.NECROMANCER) - 1));
		return new Host(side, lead.id(), bands, reserve, size + reserve, 0, casters, great ? H_RULER : 0, engines(lead, great));
	}

	/** {@code side}'s host, led out by {@code lead}: its size by its army, in bands by realm (pledged realms their own). */
	private static Host host(MinecraftServer server, ServerLevel level, War war, int side, Faction lead, boolean great) {
		int army = Wars.army(server, side);
		int size = great ? Mth.clamp(LARGE_MIN + army / ARMY_PER, LARGE_MIN, LARGE_MAX) : Mth.clamp(MEDIUM_MIN + army / ARMY_PER, MEDIUM_MIN, MEDIUM_MAX);
		size += Tempers.warExtra(lead);
		int mercs = great ? GreatWars.draftMercs(server, war, side, MERCS) : 0;
		// each realm at the head of its own share: the principal (with its vassals), and each realm pledged to it
		Map<Integer, Integer> troops = new HashMap<>();
		int all = 0;
		for (Faction f : Wars.members(server, side)) {
			int own = f.id() != side && f.overlord() < 0 ? f.id() : side;
			int n = f.holdings().count(Folk.GUARD) + f.holdings().count(Folk.ARCHER) + 1;
			troops.merge(own, n, Integer::sum);
			all += n;
		}
		List<Band> bands = new ArrayList<>();
		int given = 0;
		List<Integer> realms = new ArrayList<>(troops.keySet());
		realms.sort((x, y) -> x == side ? -1 : y == side ? 1 : Integer.compare(troops.get(y), troops.get(x)));
		for (int i = 0; i < realms.size(); i++) {
			int realm = realms.get(i);
			Faction f = Factions.get(server, realm);
			if (f == null) {
				continue;
			}
			int n = i == realms.size() - 1 ? size - given : Math.round(size * troops.get(realm) / (float)Math.max(1, all));
			n = Math.max(0, Math.min(n, size - given));
			given += n;
			if (realm == side) {
				n += mercs;
			}
			if (n <= 0) {
				continue;
			}
			float horse = Wealth.atLeast(server, f, Wealth.Tier.WEALTHY) ? RIDERS_WEALTHY : Wealth.atLeast(server, f, Wealth.Tier.PROSPEROUS) ? RIDERS_PROSPEROUS : 0.0F;
			int riders = Math.round(n * horse), archers = Math.round(n * ARCHERS);
			bands.add(new Band(realm, Math.max(0, n - riders - archers), archers, riders));
		}
		int start = 0;
		for (Band b : bands) {
			start += b.standing();
		}
		int reserve = start / RESERVE_PART;
		int casters = Math.min(WarParties.CASTERS_MAX, Math.max(0, lead.holdings().count(Sorcery.WIZARD) + lead.holdings().count(Sorcery.NECROMANCER) - 1));
		int flags = great ? H_RULER : 0;
		return new Host(side, lead.id(), bands, reserve, start + reserve, 0, casters, flags, engines(lead, great));
	}

	/** (Andy's e2) How many engines {@code lead}'s host brings, by its treasury. */
	static int engines(Faction lead, boolean great) {
		long t = lead.treasury();
		if (!lead.type().isRealm() || t < SiegeTrain.ENGINE_TREASURY) {
			return 0;
		}
		return great ? t >= FIVE_ENGINES ? 5 : t >= FOUR_ENGINES ? 4 : 3 : t >= TWO_ENGINES ? 2 : 1;
	}

	/**
	 * (Andy's e1) The engines {@code lead} brings, in order ('c' field gun, 'b' bombard, 'o' mortar, 'v' bolt thrower,
	 * 'a' arrow cart, 'm' mangonel): bolt throwers and arrow carts for any realm that can pay, a
	 * field gun and a mortar first for one that keeps guns, a bombard for the richest, and a mangonel; never a trebuchet
	 * (that's for sieges).
	 */
	static List<Character> train(MinecraftServer server, Faction lead, int count) {
		List<Character> kinds = new ArrayList<>();
		boolean guns = Muskets.afford(lead, Muskets.ARM_TREASURY);
		if (guns) {
			kinds.add('c');
			if (Wealth.atLeast(server, lead, Wealth.Tier.WEALTHY)) {
				kinds.add('b');
			}
			kinds.add('o');
		}
		kinds.add('v');
		kinds.add('a');
		kinds.add('m');
		kinds.add('v');
		kinds.add('a');
		return kinds.subList(0, Math.min(count, kinds.size()));
	}

	/**
	 * (Andy's w3) The flattest open ground about the planned field, once its land is there to look at: not water, not thick
	 * wood, not steep, clear of every settlement. Stays where it was planned if nothing better is found.
	 */
	private static void refine(ServerLevel level, Battle b) {
		if ((b.flags & F_REFINED) != 0) {
			return;
		}
		BlockPos c = b.field;
		int reach = SEARCH + FIELD_ALONG + SAMPLE;
		if (!Loaded.made(level, c.getX() - reach, c.getZ() - reach, c.getX() + reach, c.getZ() + reach)) {
			return;
		}
		b.flags |= F_REFINED;
		MinecraftServer server = level.getServer();
		Vec3 ahead = Formations.facing(b.yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		BlockPos best = null;
		double bestScore = Double.MAX_VALUE;
		for (int dx = -SEARCH; dx <= SEARCH; dx += SEARCH_STEP) {
			for (int dz = -SEARCH; dz <= SEARCH; dz += SEARCH_STEP) {
				BlockPos at = c.offset(dx, 0, dz);
				if (nearSettlement(server, at)) {
					continue;
				}
				int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, wood = 0, wet = 0;
				for (int along = -FIELD_ALONG; along <= FIELD_ALONG; along += SAMPLE * 2) {
					for (int across = -FIELD_ACROSS; across <= FIELD_ACROSS; across += SAMPLE * 2) {
						BlockPos p = BlockPos.containing(at.getX() + ahead.x * along + right.x * across, 0, at.getZ() + ahead.z * along + right.z * across);
						BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p);
						int top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, p).getY();
						lo = Math.min(lo, ground.getY());
						hi = Math.max(hi, ground.getY());
						if (top > ground.getY() + 2) {
							wood++;
						}
						if (!level.getFluidState(ground.below()).isEmpty() || !level.getFluidState(ground).isEmpty()) {
							wet++;
						}
					}
				}
				double score = (hi - lo) + wood * 3.0 + wet * 50.0 + Math.hypot(dx, dz) * 0.05;
				if (score < bestScore) {
					bestScore = score;
					best = at;
				}
			}
		}
		if (best != null) {
			b.field = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, best);
		}
	}

	private static boolean nearSettlement(MinecraftServer server, BlockPos at) {
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) < SETTLEMENT_CLEAR * SETTLEMENT_CLEAR) {
				return true;
			}
		}
		return false;
	}

	// ---- driving ------------------------------------------------------------------------------------------------------

	/** Drives {@code b} on; true once it's over (taken off the book). */
	private static boolean drive(ServerLevel level, Book book, Battle b, long now) {
		MinecraftServer server = level.getServer();
		War war = b.kind() == K_WAR ? WarData.war(server, b.war) : null;
		Faction from = Factions.get(server, b.from), target = Factions.get(server, b.target);
		if (b.kind() != K_WAR ? !FieldMusters.valid(server, b) : war == null || !war.active() || from == null || target == null || from.fallen() || target.fallen()) {
			// (the war is over, or a side gone: everyone goes home)
			end(level, b, false);
			return true;
		}
		long tod = Bands.timeOfDay(level);
		if (b.phase != GATHER) {
			// (Andy's p1-p4) heralds to the players near, their people placed, a led host's orders kept
			FieldHeralds.step(level, b, LIVE.get(b.id), now);
		}
		switch (b.phase) {
			case GATHER -> {
				if (now % CHECK == 3) {
					refine(level, b);
				}
				if (now - b.phaseAt >= GATHER_TICKS && tod >= DUSK && tod < FIRST_LIGHT) {
					b.phase = CAMP;
					b.phaseAt = now;
				}
			}
			case CAMP -> {
				if (now % CHECK == 3) {
					refine(level, b);
				}
				camps(level, b, now);
				if (now - b.phaseAt >= TICK * 6 && (tod >= FIRST_LIGHT || tod < MORNING_END) || now - b.phaseAt > CAMP_MOST) {
					// (Andy's w6) first light: they march out of their camps onto the field
					breakCamps(level, b);
					b.phase = FIGHT;
					b.phaseAt = now;
					b.round = 0;
				}
			}
			default -> {
				return fight(level, book, b, now);
			}
		}
		return false;
	}

	// ---- the camps ---------------------------------------------------------------------------------------------------

	/** (Andy's w6) The evening before: with a player near a camp, its tents, fire and banner put up (once), and its sentries out. */
	private static void camps(ServerLevel level, Battle b, long now) {
		Live live = LIVE.get(b.id);
		for (int h = 0; h < 2; h++) {
			Host host = b.host(h);
			Vec3 at = b.camp(h);
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
			if (!Board.near(level, at, REAL_RANGE) || !level.isPositionEntityTicking(ground)) {
				continue;
			}
			Faction f = Factions.get(level.getServer(), host.lead);
			if (f == null) {
				continue;
			}
			// (Andy's e3) the field works go up the night before
			works(level, b, live, h);
			if (!host.has(H_CAMPED) && !Board.inPlainView(level, ground)) {
				pitch(level, ground, b.facing(h), f.styleColor(level.getServer()));
				host.set(H_CAMPED);
			}
			if (!host.has(H_CAMPED)) {
				continue;
			}
			if (live == null) {
				live = new Live(b.id, now);
				live.camp = true;
				LIVE.put(b.id, live);
			}
			int h0 = h;
			boolean out = live.units.stream().anyMatch(u -> u.host == h0);
			Band band = host.bands.isEmpty() ? null : host.bands.getFirst();
			if (out || band == null || band.foot <= 0 || Board.inPlainView(level, ground)) {
				continue;
			}
			// its sentries: some of its foot, on the watch round the camp
			for (int i = 0; i < Math.min(SENTRIES, band.foot); i++) {
				double turn = Math.PI * 2.0 * i / SENTRIES;
				BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					BlockPos.containing(at.x + Math.cos(turn) * SENTRY_RING, at.y, at.z + Math.sin(turn) * SENTRY_RING));
				Worker w = WarParties.soldier(level, f, spot, (float)Math.toDegrees(turn), ground);
				if (w == null) {
					continue;
				}
				w.mob().setHomeTo(ground, (int)SENTRY_RING + 4);
				enlist(live, new Unit(w.mob().getUUID(), h, 0, SENTRY, -1));
			}
		}
		if (live != null && live.camp) {
			// a sentry picked off is one fewer in the line come morning
			for (Unit u : live.units) {
				Entity e = level.getEntity(u.id);
				if (!u.fallen && (e == null ? gone(level, u) : !e.isAlive() || Downed.isDowned(e))) {
					fall(level, b, live, u);
				} else if (e != null) {
					u.last = e.blockPosition();
				}
			}
		}
	}

	/** At first light the sentries go to the field: those out of sight join their host there (still counted in it). */
	private static void breakCamps(ServerLevel level, Battle b) {
		Live live = LIVE.get(b.id);
		if (live == null || !live.camp) {
			return;
		}
		live.camp = false;
		live.done = true;
		live.doneAt = level.getGameTime();
		for (Unit u : live.units) {
			u.leaving = true;
		}
		LIVE.remove(b.id);
		LIVE.put(-1 - b.id, live);
		for (Unit u : live.units) {
			MEMBERS.put(u.id, -1 - b.id);
		}
	}

	/** A camp at {@code ground}: a few tents of its colour, a fire before them, and its banner. Only into empty air: nothing is knocked down for it. */
	private static void pitch(ServerLevel level, BlockPos ground, float yaw, DyeColor color) {
		Block wool = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(color.getName() + "_wool"));
		Block banner = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(color.getName() + "_banner"));
		Vec3 ahead = Formations.facing(yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		for (int t = 0; t < TENTS; t++) {
			double side = (t - (TENTS - 1) / 2.0) * 6.0;
			BlockPos base = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(ground.getX() + right.x * side - ahead.x * 4.0, ground.getY(), ground.getZ() + right.z * side - ahead.z * 4.0));
			tent(level, base, ahead, wool);
		}
		place(level, ground, Blocks.CAMPFIRE.defaultBlockState());
		BlockPos flag = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			BlockPos.containing(ground.getX() - ahead.x * 2.0 + right.x * 3.0, ground.getY(), ground.getZ() - ahead.z * 2.0 + right.z * 3.0));
		place(level, flag, banner.defaultBlockState());
	}

	/** An A-frame tent four long, its door toward {@code ahead}: a ridge of wool, its two sides sloping to the ground. */
	private static void tent(ServerLevel level, BlockPos base, Vec3 ahead, Block wool) {
		boolean alongX = Math.abs(ahead.x) > Math.abs(ahead.z);
		BlockState w = wool.defaultBlockState();
		for (int l = -1; l <= 2; l++) {
			BlockPos row = alongX ? base.offset(-l, 0, 0) : base.offset(0, 0, -l);
			for (int s = -2; s <= 2; s++) {
				int up = 2 - Math.abs(s);
				BlockPos p = alongX ? row.offset(0, up, s) : row.offset(s, up, 0);
				place(level, p, w);
			}
		}
	}

	private static void place(ServerLevel level, BlockPos p, BlockState state) {
		if (!level.getBlockState(p).canBeReplaced() || !level.getFluidState(p).isEmpty()) {
			return;
		}
		boolean standing = state.is(Blocks.CAMPFIRE) || state.getBlock() instanceof net.minecraft.world.level.block.AbstractBannerBlock;
		if (standing && !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
			return;
		}
		// (a tent's sloping side may hang over the ground's dips)
		level.setBlock(p, state, Block.UPDATE_ALL);
	}

	// ---- the fight ---------------------------------------------------------------------------------------------------

	/** The battle: real while a player is near enough to see it, else on paper. True once it's over. */
	private static boolean fight(ServerLevel level, Book book, Battle b, long now) {
		Live live = LIVE.get(b.id);
		Vec3 field = Vec3.atBottomCenterOf(b.field);
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.field);
		if (live != null && !live.done) {
			if (!Board.near(level, field, FOLD_RANGE) || now - live.began > LIVE_MOST) {
				// (everyone walked off: it goes on on paper with what's left)
				fold(level, live);
				// (its paper rounds go on from here, not all at once to catch up)
				b.phaseAt = now - (long)b.round * ROUND_TICKS;
				return false;
			}
			return live(level, book, b, live, now);
		}
		if (Board.near(level, field, REAL_RANGE) && level.isPositionEntityTicking(ground)
			&& level.isPositionEntityTicking(BlockPos.containing(b.line(0))) && level.isPositionEntityTicking(BlockPos.containing(b.line(1)))) {
			refine(level, b);
			b.flags |= F_REFINED;
			muster(level, b, now);
			return false;
		}
		if (now - b.phaseAt < (long)b.round * ROUND_TICKS) {
			return false;
		}
		round(level, b);
		int loser = b.a.broken() && b.d.broken() ? (b.a.fallen / (float)b.a.start >= b.d.fallen / (float)b.d.start ? 0 : 1)
			: b.a.broken() ? 0 : b.d.broken() ? 1 : -1;
		if (loser < 0 && b.a.standing() > 0 && b.d.standing() > 0) {
			return false;
		}
		if (loser < 0) {
			loser = b.a.standing() <= 0 ? 0 : 1;
		}
		paperRout(level, b, loser);
		decide(level, book, b, 1 - loser, null);
		return true;
	}

	/** (Andy's w4) A paper round: volleys first, then the lines at it; the side with more power deals more. */
	private static void round(ServerLevel level, Battle b) {
		RandomSource random = level.getRandom();
		b.round++;
		Host a = b.a, d = b.d;
		for (Host h : new Host[] {a, d}) {
			// reserves come up as the line thins
			if (h.reserve > 0 && h.standing() - h.reserve < h.start * RESERVE_AT && !h.bands.isEmpty()) {
				h.bands.getFirst().foot += h.reserve;
				h.reserve = 0;
			}
		}
		double lossA, lossD;
		if (b.round <= VOLLEY_ROUNDS) {
			lossA = d.archers() * VOLLEY_LOSS + d.engines * ENGINE_VOLLEY;
			lossD = a.archers() * VOLLEY_LOSS + a.engines * ENGINE_VOLLEY;
		} else {
			lossA = power(d) * MELEE_LOSS;
			lossD = power(a) * MELEE_LOSS;
			for (Host h : new Host[] {a, d}) {
				if (!h.has(H_COMMANDER_DOWN) && random.nextFloat() < COMMANDER_FALLS) {
					h.set(H_COMMANDER_DOWN);
				}
			}
			if (b.round == VOLLEY_ROUNDS + 2) {
				// the side with more horse turns the other's flank
				if (a.riders() > d.riders()) {
					d.set(H_FLANKED);
				} else if (d.riders() > a.riders()) {
					a.set(H_FLANKED);
				}
			}
		}
		lose(a, lossA * (0.6 + random.nextDouble() * 0.8), random);
		lose(d, lossD * (0.6 + random.nextDouble() * 0.8), random);
	}

	private static double power(Host h) {
		double p = 0.0;
		for (Band b : h.bands) {
			p += b.foot + b.archers * 0.7 + b.riders * 1.8;
		}
		p += h.casters * 3.0 + h.engines * ENGINE_POWER;
		for (Map.Entry<String, Integer> e : h.kit.entrySet()) {
			// ((Andy's o1, o4) its beasts: a froglin as a man, an ogre or a ravager as four, a war barrel or a redstone golem as six)
			char letter = e.getKey().isEmpty() ? 'f' : e.getKey().charAt(0);
			p += Math.max(0, e.getValue()) * (letter == 'f' ? 1.0 : letter == 'o' || letter == 'r' ? 4.0 : 6.0);
		}
		return h.has(H_COMMANDER_DOWN) ? p : p * 1.15;
	}

	/** {@code h} loses about {@code loss} men: mostly foot, then archers and horse. */
	private static void lose(Host h, double loss, RandomSource random) {
		int n = (int)loss + (random.nextDouble() < loss - (int)loss ? 1 : 0);
		for (int i = 0; i < n; i++) {
			Band band = null;
			int total = 0;
			for (Band b : h.bands) {
				total += b.standing();
			}
			if (total <= 0) {
				return;
			}
			int pick = random.nextInt(total);
			for (Band b : h.bands) {
				if (pick < b.standing()) {
					band = b;
					break;
				}
				pick -= b.standing();
			}
			if (band == null) {
				return;
			}
			float r = random.nextFloat();
			if (r < 0.7F && band.foot > 0 || band.archers <= 0 && band.riders <= 0) {
				band.foot = Math.max(0, band.foot - 1);
			} else if (r < 0.85F && band.archers > 0 || band.riders <= 0) {
				band.archers--;
			} else {
				band.riders--;
			}
			h.fallen++;
		}
	}

	/** The loser on paper breaks: the winners' horse ride some of them down. */
	private static void paperRout(ServerLevel level, Battle b, int loser) {
		Host lost = b.host(loser), won = b.host(1 - loser);
		lose(lost, Math.min(lost.standing() * 0.3, won.riders() * ROUT_LOSS), level.getRandom());
		// (Andy's w4) the field left with its dead and downed, for whoever comes by
		List<Aftermaths.Lost> left = new ArrayList<>();
		RandomSource random = level.getRandom();
		GreatWars.Creed creed = creed(level, won.lead);
		for (int h = 0; h < 2; h++) {
			Host host = b.host(h);
			for (int i = 0; i < host.fallen && left.size() < LEFT_MOST * (h + 1) / 2; i++) {
				Band band = host.bands.isEmpty() ? null : host.bands.get(random.nextInt(host.bands.size()));
				int realm = band == null ? host.lead : band.realm;
				boolean killed = random.nextFloat() < (h == loser ? 0.3F + finishing(creed) : 0.3F);
				left.add(new Aftermaths.Lost(random.nextFloat() < ARCHERS ? "archer" : "guard", realm, new net.minecraft.nbt.CompoundTag(),
					(killed ? Meetings.Fate.KILLED : Meetings.Fate.DOWNED).name(), false));
			}
		}
		Aftermaths.leave(level, b.field, left, List.of(), false, "", "", level.getGameTime(), b.word);
	}

	// ---- the battle seen ----------------------------------------------------------------------------------------------

	/** Puts both hosts in the field as they stand now (with what's left of them, if it was under way on paper). */
	private static void muster(ServerLevel level, Battle b, long now) {
		Live old = LIVE.remove(b.id);
		if (old != null) {
			// (a camp's sentries: off home, the host comes as a whole)
			old.done = true;
			old.doneAt = now;
			for (Unit u : old.units) {
				u.leaving = true;
			}
			LIVE.put(-1 - b.id, old);
			for (Unit u : old.units) {
				MEMBERS.put(u.id, -1 - b.id);
			}
		}
		Live live = new Live(b.id, now);
		LIVE.put(b.id, live);
		for (int h = 0; h < 2; h++) {
			Host host = b.host(h);
			live.front[h] = b.line(h);
			int feet = 0, bows = 0, horse = 0;
			for (Band band : host.bands) {
				feet += band.foot;
				bows += band.archers;
				horse += band.riders;
			}
			// (Andy's e1-e2) its engines behind the archers, each with its crew from the lead band's foot
			int crews = engines(level, b, live, h);
			// the foot across the front, each realm's own stretch; the archers behind; the horse on the wings; the commander behind the middle
			List<int[]> footBlocks = new ArrayList<>(), bowBlocks = new ArrayList<>();
			for (int bi = 0; bi < host.bands.size(); bi++) {
				Band band = host.bands.get(bi);
				for (int left = band.foot - (bi == 0 ? crews : 0); left > 0; left -= BLOCK_MEN) {
					footBlocks.add(new int[] {bi, Math.min(BLOCK_MEN, left)});
				}
				for (int left = band.archers; left > 0; left -= BLOCK_MEN) {
					bowBlocks.add(new int[] {bi, Math.min(BLOCK_MEN, left)});
				}
			}
			double half = Math.max(1, footBlocks.size()) * BLOCK_WIDE / 2.0;
			for (int i = 0; i < footBlocks.size(); i++) {
				int slot = slot(live, h, FOOT, (i - (footBlocks.size() - 1) / 2.0) * BLOCK_WIDE, 0.0);
				for (int n = 0; n < footBlocks.get(i)[1]; n++) {
					live.queue.add(new Pending(h, footBlocks.get(i)[0], FOOT, slot));
				}
			}
			for (int i = 0; i < bowBlocks.size(); i++) {
				int slot = slot(live, h, ARCHER, (i - (bowBlocks.size() - 1) / 2.0) * BLOCK_WIDE, ARCHERS_BACK);
				for (int n = 0; n < bowBlocks.get(i)[1]; n++) {
					live.queue.add(new Pending(h, bowBlocks.get(i)[0], ARCHER, slot));
				}
			}
			int leftWing = slot(live, h, RIDER, -(half + WING_OUT), WING_BACK), rightWing = slot(live, h, RIDER, half + WING_OUT, WING_BACK);
			int turn = 0;
			for (int bi = 0; bi < host.bands.size(); bi++) {
				for (int n = 0; n < host.bands.get(bi).riders; n++) {
					live.queue.add(new Pending(h, bi, RIDER, turn++ % 2 == 0 ? leftWing : rightWing));
				}
			}
			// ((Andy's o2) a crowd's chief at its front)
			int command = slot(live, h, COMMANDER, 0.0, host.has(H_CROWD) ? -CHIEF_AHEAD : COMMANDER_BACK);
			// (Andy's o1, o4) its beasts: the great ones before the line, the small on the wings
			int before = slot(live, h, BEAST, 0.0, -BEASTS_AHEAD), wingL = slot(live, h, BEAST, -(half + WING_OUT), 0.0), wingR = slot(live, h, BEAST, half + WING_OUT, 0.0);
			int side = 0;
			for (Map.Entry<String, Integer> e : host.kit.entrySet()) {
				char letter = e.getKey().isEmpty() ? 'f' : e.getKey().charAt(0);
				for (int n = 0; n < e.getValue(); n++) {
					live.queue.add(new Pending(h, 0, BEAST, letter == 'f' ? (side++ % 2 == 0 ? wingL : wingR) : before, letter));
				}
			}
			if (!host.has(H_COMMANDER_DOWN)) {
				live.queue.addFirst(new Pending(h, 0, COMMANDER, command));
			}
			for (int n = 0; n < host.casters; n++) {
				live.queue.add(new Pending(h, 0, CASTER, command));
			}
			if (h == 0) {
				live.reserveSlot0 = slot(live, h, RESERVE, 0.0, RESERVE_BACK);
			} else {
				live.reserveSlot1 = slot(live, h, RESERVE, 0.0, RESERVE_BACK);
			}
			// (Andy's e3) its field works, if they weren't put up the night before
			works(level, b, live, h);
			JaymosKingdoms.LOGGER.debug("[field] battle {} host {}: {} foot, {} archers, {} horse, {} back, {} engines", b.id, h, feet, bows, horse, host.reserve,
				host.engines);
		}
		// the horns: both hosts are drawing up
		horn(level, live.front[0], 0.8F);
		horn(level, live.front[1], 0.7F);
	}

	/**
	 * (Andy's e1-e2) Host {@code h}'s engines set down behind its archers, from its start line (they stay where they're
	 * set), and their crews queued (two each, out of the lead band's foot). Returns how many crewmen.
	 */
	private static int engines(ServerLevel level, Battle b, Live live, int h) {
		Host host = b.host(h);
		Faction lead = Factions.get(level.getServer(), host.lead);
		if (lead == null || host.engines <= 0 || host.bands.isEmpty()) {
			return 0;
		}
		List<Character> kinds = train(level.getServer(), lead, host.engines);
		float yaw = b.facing(h);
		Vec3 ahead = Formations.facing(yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		int crews = 0, spare = Math.max(0, host.bands.getFirst().foot - 1);
		for (int i = 0; i < kinds.size(); i++) {
			if (spare - crews < SiegeTrain.CREW) {
				break;
			}
			Vec3 at = b.line(h).add(right.scale((i - (kinds.size() - 1) / 2.0) * ENGINES_APART)).subtract(ahead.scale(ENGINES_BACK));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
			if (!level.getFluidState(ground).isEmpty() || !level.getFluidState(ground.below()).isEmpty()) {
				continue;
			}
			Entity engine = engine(level, kinds.get(i), lead, ground, yaw);
			if (engine == null) {
				continue;
			}
			live.engines.add(engine.getUUID());
			live.engineHost.add(h);
			for (int n = 0; n < SiegeTrain.CREW; n++) {
				live.queue.add(new Pending(h, 0, CREW, -1, live.engines.size() - 1));
				crews++;
			}
		}
		return crews;
	}

	/** One engine of {@code kind} ({@link #train}) of {@code f}'s, set down at {@code at} facing {@code yaw}, for a crew. */
	private static @Nullable Entity engine(ServerLevel level, char kind, Faction f, BlockPos at, float yaw) {
		switch (kind) {
			case 'c' -> {
				Cannon c = Cannon.place(level, f, at, yaw);
				c.haul = new Haul();
				return c;
			}
			case 'o' -> {
				FieldMortar m = new FieldMortar(FieldMortar.TYPE, level);
				m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				return level.addFreshEntity(m) ? m : null;
			}
			case 'm' -> {
				Mangonel m = new Mangonel(Mangonel.TYPE, level);
				m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				return level.addFreshEntity(m) ? m : null;
			}
			default -> {
				SiegeEngine e = kind == 'b' ? new Bombard(Bombard.TYPE, level) : kind == 'a' ? new ArrowCart(ArrowCart.TYPE, level)
					: new BoltThrower(BoltThrower.TYPE, level);
				e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				e.forWar();
				return level.addFreshEntity(e) ? e : null;
			}
		}
	}

	/**
	 * (Andy's e3) Host {@code h}'s field works, once, about its start line: a staggered row of stakes before each archer
	 * block (a man slips between them, a horse can't), a mantlet before it, and a low earth bank before each engine. Only
	 * into empty air, never on water; out of sight of any player. They stay after the battle.
	 */
	private static void works(ServerLevel level, Battle b, @Nullable Live live, int h) {
		Host host = b.host(h);
		Vec3 line = b.line(h);
		BlockPos mid = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(line));
		Faction works = Factions.get(level.getServer(), host.lead);
		if (host.has(H_WORKS) || works == null || !works.type().isRealm() || host.has(H_REBELS) || !level.isPositionEntityTicking(mid)
			|| Board.inPlainView(level, mid)) {
			// ((a camp's band or a rising's townsfolk put up no works))
			return;
		}
		host.set(H_WORKS);
		float yaw = b.facing(h);
		Vec3 ahead = Formations.facing(yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		int bowBlocks = 0;
		for (Band band : host.bands) {
			bowBlocks += (band.archers + BLOCK_MEN - 1) / BLOCK_MEN;
		}
		BlockState stake = Blocks.SPRUCE_FENCE.defaultBlockState();
		for (int i = 0; i < bowBlocks; i++) {
			double across = (i - (bowBlocks - 1) / 2.0) * BLOCK_WIDE;
			Vec3 row = line.add(right.scale(across)).subtract(ahead.scale(ARCHERS_BACK - STAKES_AHEAD));
			for (int k = -(int)(BLOCK_WIDE / 2.0); k <= (int)(BLOCK_WIDE / 2.0); k += 2) {
				// (staggered: every other one a step forward)
				Vec3 at = row.add(right.scale(k)).add(ahead.scale((k / 2) % 2 == 0 ? 0.0 : 1.0));
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
				if (level.getFluidState(ground.below()).isEmpty()) {
					place(level, ground, stake);
				}
			}
			Vec3 front = line.add(right.scale(across)).subtract(ahead.scale(ARCHERS_BACK - MANTLET_AHEAD));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(front));
			if (level.getFluidState(ground).isEmpty() && level.getFluidState(ground.below()).isEmpty()) {
				Mantlet mantlet = new Mantlet(Mantlet.TYPE, level);
				mantlet.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, yaw, 0.0F);
				mantlet.forWar();
				level.addFreshEntity(mantlet);
			}
		}
		BlockState earth = Blocks.COARSE_DIRT.defaultBlockState();
		for (int i = 0; i < host.engines; i++) {
			Vec3 at = line.add(right.scale((i - (host.engines - 1) / 2.0) * ENGINES_APART)).subtract(ahead.scale(ENGINES_BACK - BANK_AHEAD));
			for (int k = -2; k <= 2; k++) {
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.add(right.scale(k))));
				if (level.getFluidState(ground.below()).isEmpty() && level.getBlockState(ground.below()).isFaceSturdy(level, ground.below(), net.minecraft.core.Direction.UP)) {
					place(level, ground, earth);
				}
			}
		}
	}

	/**
	 * Each crewman keeps by his engine, the first of them at it (a gun's sits to it); one whose engine was broken or taken
	 * (by a player of his own side, who mans it now, or one of the other) goes into the line with the foot. A host's engine
	 * lost is one fewer on paper.
	 */
	private static void crews(ServerLevel level, Battle b, Live live) {
		Map<UUID, List<PathfinderMob>> at = new HashMap<>();
		for (Unit u : live.units) {
			if (u.kind != CREW || u.fallen || u.leaving || u.engine == null || !(level.getEntity(u.id) instanceof PathfinderMob hand)) {
				continue;
			}
			Entity engine = level.getEntity(u.engine);
			Haul haul = SiegeTrain.haul(engine);
			if (engine == null || engine.isRemoved() || haul == null || !haul.crew.contains(u.id)) {
				lose(b, live, u.engine);
				SiegeTrain.release(u.id);
				u.engine = null;
				u.kind = FOOT;
				u.slot = thinnest(live, u.host);
				continue;
			}
			hand.setHomeTo(engine.blockPosition(), SiegeTrain.CREW_KEEP);
			if (!hand.isPassenger() && hand.distanceToSqr(engine) > 9.0 && hand.getNavigation().isDone()) {
				hand.getNavigation().moveTo(engine.getX(), engine.getY(), engine.getZ(), 1.0);
			}
			at.computeIfAbsent(u.engine, k -> new ArrayList<>()).add(hand);
		}
		for (Map.Entry<UUID, List<PathfinderMob>> e : at.entrySet()) {
			Entity engine = level.getEntity(e.getKey());
			if (engine != null) {
				SiegeTrain.work(engine, e.getValue());
			}
		}
		// an engine broken where its crew are all down still counts lost
		for (int i = 0; i < live.engines.size(); i++) {
			UUID id = live.engines.get(i);
			if (!live.enginesLost.contains(id) && level.getEntity(id) == null && !at.containsKey(id)) {
				BlockPos spot = BlockPos.containing(b.line(live.engineHost.get(i)));
				if (level.isPositionEntityTicking(spot)) {
					lose(b, live, id);
				}
			}
		}
	}

	private static void lose(Battle b, Live live, @Nullable UUID engine) {
		if (engine == null || !live.enginesLost.add(engine)) {
			return;
		}
		int i = live.engines.indexOf(engine);
		if (i >= 0) {
			Host host = b.host(live.engineHost.get(i));
			host.engines = Math.max(0, host.engines - 1);
		}
	}

	/** Host {@code h}'s foot block with the fewest on their feet. */
	static int thinnest(Live live, int h) {
		int best = -1, fewest = Integer.MAX_VALUE;
		for (int s = 0; s < live.slots.size(); s++) {
			Slot slot = live.slots.get(s);
			if (slot.host() != h || slot.kind() != FOOT) {
				continue;
			}
			int n = 0;
			for (Unit u : live.units) {
				if (u.slot == s && !u.fallen && !u.leaving) {
					n++;
				}
			}
			if (n < fewest) {
				fewest = n;
				best = s;
			}
		}
		return best;
	}

	/**
	 * (Andy's e5, SiegeTakeover) Whether {@code player} may man the battle engine {@code haul} belongs to though its crew
	 * still stand: a player sworn to a realm on its side. Its crew step aside into the line ({@link #crews}).
	 */
	static boolean mans(ServerLevel level, Haul haul, net.minecraft.world.entity.player.Player player) {
		MinecraftServer server = level.getServer();
		Faction theirs = Factions.of(server, player.getUUID());
		if (theirs == null) {
			return false;
		}
		Book book = book(Factions.level(server));
		for (UUID id : haul.crew) {
			Integer battle = MEMBERS.get(id);
			Live live = battle == null ? null : LIVE.get(battle);
			Unit u = live == null ? null : unit(live, id);
			if (u == null || u.kind != CREW) {
				continue;
			}
			for (Battle b : book.battles) {
				if (b.id == live.id && Wars.onSide(server, theirs.id(), b.host(u.host).side)) {
					return true;
				}
			}
		}
		return false;
	}

	/** (SiegeTrain.mark, Cannon) {@code mob} crews an engine in a battle's field. */
	static boolean crewman(LivingEntity mob) {
		Integer battle = MEMBERS.get(mob.getUUID());
		Live live = battle == null ? null : LIVE.get(battle);
		Unit u = live == null ? null : unit(live, mob.getUUID());
		return u != null && u.kind == CREW;
	}

	/**
	 * (Andy's e4) What an engine in a battle's field, worked by {@code operator}, shoots at, between {@code near} and
	 * {@code far} of {@code from}: a bolt thrower at the other side's horse, then its commander; an arrow cart where its
	 * ranks are thickest; a gun, mortar, bombard or mangonel at the other side's engine crews first, then its thickest ranks.
	 * Never at anyone with one of the operator's own side close by (a mixed melee): null then, and it holds its fire.
	 */
	static @Nullable LivingEntity engineMark(ServerLevel level, PathfinderMob operator, Vec3 from, double near, double far) {
		Integer battle = MEMBERS.get(operator.getUUID());
		Live live = battle == null ? null : LIVE.get(battle);
		Unit me = live == null ? null : unit(live, operator.getUUID());
		if (me == null || me.engine == null || !FieldHeralds.looses(live, me.host, FieldHeralds.ENGINES)) {
			// ((Andy's p3) or its engines are told to hold)
			return null;
		}
		Entity engine = level.getEntity(me.engine);
		List<LivingEntity> foes = new ArrayList<>(), ours = new ArrayList<>();
		List<Unit> foeUnits = new ArrayList<>();
		for (Unit u : live.units) {
			if (u.fallen || u.leaving || !(level.getEntity(u.id) instanceof LivingEntity e) || !e.isAlive() || Downed.isDowned(e)) {
				continue;
			}
			if (u.host == me.host) {
				ours.add(e);
			} else {
				double dx = e.getX() - from.x, dz = e.getZ() - from.z, flat = dx * dx + dz * dz;
				if (flat >= near * near && flat <= far * far) {
					foes.add(e);
					foeUnits.add(u);
				}
			}
		}
		LivingEntity best = null;
		double bestScore = -Double.MAX_VALUE;
		boolean bolt = engine instanceof BoltThrower, cart = engine instanceof ArrowCart;
		for (int i = 0; i < foes.size(); i++) {
			LivingEntity e = foes.get(i);
			boolean mixed = false;
			for (LivingEntity o : ours) {
				if (o.distanceToSqr(e) < MIXED * MIXED) {
					mixed = true;
					break;
				}
			}
			if (mixed) {
				continue;
			}
			int kind = foeUnits.get(i).kind;
			int packed = 0;
			for (LivingEntity o : foes) {
				if (o != e && o.distanceToSqr(e) < PACKED * PACKED) {
					packed++;
				}
			}
			double score;
			if (bolt) {
				score = (kind == RIDER ? 1000.0 : kind == COMMANDER ? 500.0 : 0.0) - e.distanceToSqr(from) * 0.001;
			} else if (cart) {
				score = packed * 10.0 - e.distanceToSqr(from) * 0.001;
			} else {
				score = (kind == CREW ? 1000.0 : 0.0) + packed * 10.0 - e.distanceToSqr(from) * 0.001;
			}
			if (score > bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	private static int slot(Live live, int host, int kind, double right, double back) {
		live.slots.add(new Slot(host, kind, right, back));
		return live.slots.size() - 1;
	}

	/** Where {@code slot} stands now: from its host's front. */
	static Vec3 anchor(Battle b, Live live, Slot slot) {
		float yaw = b.facing(slot.host());
		Vec3 ahead = Formations.facing(yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
		return live.front[slot.host()].add(right.scale(slot.right())).subtract(ahead.scale(slot.back()));
	}

	/** Drives a battle being seen. True once it's over. */
	private static boolean live(ServerLevel level, Book book, Battle b, Live live, long now) {
		spawn(level, b, live, now);
		look(level, b, live);
		crews(level, b, live);
		switch (live.stage) {
			case DRAW -> {
				if (live.queue.isEmpty() && now - live.lastPut >= DRAW_TICKS) {
					stage(live, VOLLEYS, now);
					live.nextVolley = now;
				}
			}
			case VOLLEYS -> {
				volley(level, b, live, now, VOLLEY_EVERY);
				if (live.volleys >= OPENING_VOLLEYS) {
					// (Andy's f2) the attacker's foot go forward at a walk, and the defender's too if they're being out-shot
					live.advancing[0] = true;
					live.advancing[1] = b.d.archers() < b.a.archers() * OUTSHOT;
					stage(live, ADVANCE, now);
				}
			}
			case ADVANCE -> {
				volley(level, b, live, now, ADVANCE_VOLLEY_EVERY);
				advance(level, b, live, now);
			}
			case MELEE -> advance(level, b, live, now);
			default -> {
			}
		}
		live.now = now;
		// (Andy's p3) a host a player leads does as they order
		FieldHeralds.apply(level, b, live, now);
		FieldCavalry.looseHorses(level, live);
		if (live.stage >= VOLLEYS && live.stage <= MELEE) {
			// (Andy's c1-c3) the horse on the wings: charges round the line, wheeling back, re-forming; spears set against them
			FieldCavalry.wings(level, b, live, now);
			reserves(level, b, live, now);
		}
		drill(level, b, live);
		if (live.stage < ROUT) {
			int loser = b.a.broken() && b.d.broken() ? (b.a.fallen / (float)b.a.start >= b.d.fallen / (float)b.d.start ? 0 : 1)
				: b.a.broken() ? 0 : b.d.broken() ? 1 : -1;
			if (loser < 0 && live.queue.isEmpty() && (alive(live, 0) == 0 || alive(live, 1) == 0) && live.stage > DRAW) {
				loser = alive(live, 0) == 0 ? 0 : 1;
			}
			if (loser >= 0) {
				rout(level, b, live, loser, now);
			}
		} else if (live.stage == ROUT) {
			chase(level, live);
			if (now - live.stageAt >= ROUT_TICKS) {
				stage(live, AFTER, now);
				after(level, b, live);
				decide(level, book, b, 1 - live.loser, live);
				return true;
			}
		}
		return false;
	}

	private static void stage(Live live, int stage, long now) {
		live.stage = stage;
		live.stageAt = now;
	}

	/** Up to {@link #SPAWN_PER_STEP} more of the hosts put in the field, at their blocks' places. */
	private static void spawn(ServerLevel level, Battle b, Live live, long now) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		for (int i = 0; i < SPAWN_PER_STEP && !live.queue.isEmpty(); i++) {
			Pending p = live.queue.poll();
			Host host = b.host(p.host());
			Band band = p.band() < host.bands.size() ? host.bands.get(p.band()) : null;
			Faction f = Factions.get(server, band != null ? band.realm : host.lead);
			if (f == null || f.fallen()) {
				f = Factions.get(server, host.lead);
			}
			if (f == null) {
				continue;
			}
			Slot slot = live.slots.get(p.slot());
			Vec3 at = anchor(b, live, slot);
			float yaw = b.facing(p.host());
			Vec3 ahead = Formations.facing(yaw), right = new Vec3(-ahead.z, 0.0, ahead.x);
			Vec3 spot = at.add(right.scale((random.nextDouble() - 0.5) * BLOCK_WIDE * 0.8)).subtract(ahead.scale(random.nextDouble() * 3.0));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(spot));
			BlockPos goal = BlockPos.containing(b.line(1 - p.host()));
			if (p.kind() == BEAST) {
				// (Andy's o1, o4) a war barrel, an ogre, a froglin, a redstone golem, a ravager: in the field with its host
				char letter = (char)p.engine();
				PathfinderMob beast = FieldMusters.beast(level, b, host, letter, ground, yaw);
				if (beast != null) {
					Unit u = new Unit(beast.getUUID(), p.host(), p.band(), BEAST, p.slot());
					u.beast = letter;
					live.put[p.host()]++;
					live.lastPut = now;
					enlist(live, u);
				}
				continue;
			}
			PathfinderMob mob;
			if (host.has(H_DEAD)) {
				// (Andy's o6) the dead of a horde day
				mob = FieldMusters.dead(level, p.kind(), ground, yaw, goal);
			} else if (!f.type().isRealm() && f.type() != FactionType.VILLAGE) {
				// (Andy's o1-o2) a camp's: its own kind, a chief at its head
				mob = FieldMusters.member(level, b, host, p.kind(), f, ground, yaw, goal, live.put[p.host()]);
			} else {
				mob = switch (p.kind()) {
					case ARCHER -> archer(level, f, ground, yaw);
					case CASTER -> caster(level, f, ground);
					case COMMANDER -> commander(level, b, host, f, ground, yaw);
					default -> {
						Worker w = WarParties.soldier(level, f, ground, yaw, goal);
						yield w == null ? null : w.mob();
					}
				};
			}
			if (mob == null) {
				continue;
			}
			if (host.has(H_REBELS) && p.kind() != CASTER) {
				// (Andy's o3) the risers come in their own clothes, with what their trade took up
				FieldMusters.rebel(level, mob);
			}
			mob.setHomeTo(ground, Raids.RAID_HOME_RADIUS);
			if (p.kind() == CREW) {
				// (Andy's e1) on his engine's crew
				UUID engine = p.engine() >= 0 && p.engine() < live.engines.size() ? live.engines.get(p.engine()) : null;
				Haul haul = engine == null ? null : SiegeTrain.haul(level.getEntity(engine));
				if (haul != null) {
					SiegeTrain.crewField(haul, mob);
				}
				Unit u = new Unit(mob.getUUID(), p.host(), p.band(), haul != null ? CREW : FOOT, haul != null ? -1 : thinnest(live, p.host()));
				u.engine = haul != null ? engine : null;
				live.put[p.host()]++;
				live.lastPut = now;
				enlist(live, u);
				continue;
			}
			if (p.kind() == RIDER && mob instanceof Worker w) {
				// (Andy's s3) the horse: knights on destriers, horse archers on coursers; one rich desert realm's war elephant
				boolean elephant = !live.elephant[p.host()] && Wealth.atLeast(server, f, Wealth.Tier.WEALTHY) && Cavalry.elephantLand(Climate.at(level, f.seat()));
				if (elephant) {
					live.elephant[p.host()] = true;
					FieldCavalry.mount(level, w, f, Climate.at(level, f.seat()) == Climate.SNOWY ? Breed.WOOLLY_MAMMOTH : Breed.WAR_ELEPHANT);
				} else if (random.nextInt(3) == 0) {
					// a horse archer: one of the archers, mounted
					Worker bow = archerWorker(level, f, ground, yaw);
					if (bow != null) {
						McaCompat.vanish(mob);
						mob = bow.mob();
						mob.setHomeTo(ground, Raids.RAID_HOME_RADIUS);
						FieldCavalry.mount(level, bow, f, null);
					} else {
						FieldCavalry.mount(level, w, f, null);
					}
				} else {
					FieldCavalry.mount(level, w, f, null);
				}
			}
			live.put[p.host()]++;
			live.lastPut = now;
			enlist(live, new Unit(mob.getUUID(), p.host(), p.band(), p.kind(), p.slot()));
		}
	}

	private static void enlist(Live live, Unit u) {
		live.units.add(u);
		live.byId.put(u.id, u);
		MEMBERS.put(u.id, live.id);
	}

	private static @Nullable PathfinderMob archer(ServerLevel level, Faction f, BlockPos at, float yaw) {
		Worker w = archerWorker(level, f, at, yaw);
		return w == null ? null : w.mob();
	}

	/** One of {@code f}'s archers for the field: a folk archer handed over to MCA as its archer. */
	private static @Nullable Worker archerWorker(ServerLevel level, Faction f, BlockPos at, float yaw) {
		Folk folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		folk.setup(Folk.ARCHER, f, at, Raids.RAID_HOME_RADIUS);
		if (!level.addFreshEntity(folk)) {
			return null;
		}
		PathfinderMob mob = McaCompat.handOver(level, folk);
		if (!(mob instanceof Worker w) || !mob.isAlive()) {
			return null;
		}
		w.setTask(WarParties.TASK);
		return w;
	}

	/** One of the realm's court casters, if there's one about its seat it can spare (as a war party takes them). */
	private static @Nullable PathfinderMob caster(ServerLevel level, Faction f, BlockPos at) {
		List<Worker> casters = WarParties.casters(level, f);
		for (Worker c : casters) {
			if (MEMBERS.containsKey(c.mob().getUUID())) {
				continue;
			}
			PathfinderMob mob = c.mob();
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, mob.getYRot(), 0.0F);
			mob.addTag(WarParties.CASTER_TAG);
			return mob;
		}
		return null;
	}

	/**
	 * (Andy's s4) The host's commander: in a great war its ruler rides out (when about the seat and nobody sees them go),
	 * else its best soldier, a leader on horseback with the banner.
	 */
	private static @Nullable PathfinderMob commander(ServerLevel level, Battle b, Host host, Faction f, BlockPos at, float yaw) {
		Faction lead = Factions.get(level.getServer(), host.lead);
		if (host.has(H_RULER) && lead != null) {
			PathfinderMob ruler = Rulers.of(level, lead);
			if (ruler instanceof Worker w && !MEMBERS.containsKey(ruler.getUUID()) && !Downed.isDowned(ruler) && !ruler.isPassenger()
				&& Raids.players(level, ruler.blockPosition(), RULER_UNSEEN).isEmpty()) {
				ruler.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
				ruler.addTag(RULER_TAG);
				Cavalry.mount(level, w, lead, true);
				return ruler;
			}
		}
		Worker w = WarParties.soldier(level, f, at, yaw, BlockPos.containing(b.line(1 - (host == b.a ? 0 : 1))));
		if (w == null) {
			return null;
		}
		Ranks.lead(w.mob());
		Cavalry.mount(level, w, f, true);
		return w.mob();
	}

	/** Who's still on their feet in the field; the fallen counted (dead, downed, or gone). */
	private static void look(ServerLevel level, Battle b, Live live) {
		List<Unit> standing = new ArrayList<>();
		List<Entity> bodies = new ArrayList<>();
		for (Unit u : live.units) {
			if (u.fallen || u.leaving) {
				continue;
			}
			Entity e = level.getEntity(u.id);
			if (e == null ? gone(level, u) : !e.isAlive() || Downed.isDowned(e)) {
				// (Andy's p5) one a player struck down counts for them
				FieldHeralds.credit(live, u, e);
				fall(level, b, live, u);
				continue;
			}
			if (e != null) {
				u.last = e.blockPosition();
				standing.add(u);
				bodies.add(e);
			}
		}
		// a foe at him: he fights for himself
		for (int i = 0; i < standing.size(); i++) {
			Unit u = standing.get(i);
			Entity e = bodies.get(i);
			u.pressed = false;
			for (int j = 0; j < standing.size(); j++) {
				if (standing.get(j).host != u.host && bodies.get(j).distanceToSqr(e) < SELF_DEFENCE * SELF_DEFENCE) {
					u.pressed = true;
					if (e instanceof Mob m && bodies.get(j) instanceof LivingEntity foe && Comrades.target(m) == null) {
						// ((Andy's o1-o3) whoever he'd not go for by himself, a rising's own townsmen, a camp's rivals: the one at him)
						Comrades.aim(m, foe);
					}
					break;
				}
			}
		}
		// (Andy's p1-p4) and those at a player who took a side, or at their people, go for them
		FieldHeralds.look(level, live, standing, bodies);
	}

	/** {@code u} isn't loaded where he was last seen, though the land there is: he's gone (dead, or taken out of the world). */
	private static boolean gone(ServerLevel level, Unit u) {
		return u.last != null && level.isPositionEntityTicking(u.last);
	}

	/** {@code u} fell: one fewer in his band. */
	private static void fall(ServerLevel level, Battle b, Live live, Unit u) {
		u.fallen = true;
		Host host = b.host(u.host);
		if (u.kind == BEAST) {
			// (a beast down is one fewer of it; it doesn't break the host's nerve)
			host.kit.computeIfPresent(String.valueOf(u.beast), (k, v) -> Math.max(0, v - 1));
			return;
		}
		if (u.kind == COMMANDER) {
			host.set(H_COMMANDER_DOWN);
			return;
		}
		if (u.kind == CASTER) {
			host.casters = Math.max(0, host.casters - 1);
			host.fallen++;
			return;
		}
		Band band = u.band < host.bands.size() ? host.bands.get(u.band) : null;
		if (band != null) {
			switch (u.kind) {
				case ARCHER -> band.archers = Math.max(0, band.archers - 1);
				case RIDER -> band.riders = Math.max(0, band.riders - 1);
				default -> band.foot = Math.max(0, band.foot - 1);
			}
		}
		host.fallen++;
	}

	private static int alive(Live live, int host) {
		int n = 0;
		for (Unit u : live.units) {
			if (u.host == host && !u.fallen && !u.leaving) {
				n++;
			}
		}
		return n;
	}

	/** (Andy's f4) On the horn, a host's archers loose together, arcing over their own line at the other's foot. */
	private static void volley(ServerLevel level, Battle b, Live live, long now, long every) {
		if (now < live.nextVolley || gap(b, live) <= CLOSE_GAP + 4.0) {
			return;
		}
		live.nextVolley = now + every;
		live.volleys++;
		RandomSource random = level.getRandom();
		for (int h = 0; h < 2; h++) {
			List<LivingEntity> marks = new ArrayList<>();
			for (Unit u : live.units) {
				if (u.host != h && !u.fallen && !u.leaving && (u.kind == FOOT || u.kind == RESERVE) && level.getEntity(u.id) instanceof LivingEntity e) {
					marks.add(e);
				}
			}
			FieldHeralds.marks(level, live, h, marks);
			if (marks.isEmpty() || !FieldHeralds.looses(live, h, FieldHeralds.ARCHERS)) {
				continue;
			}
			boolean loosed = false;
			for (Unit u : live.units) {
				if (u.host != h || u.kind != ARCHER || u.fallen || u.leaving || u.pressed || !(level.getEntity(u.id) instanceof PathfinderMob archer)
					|| !Formations.archer(archer)) {
					continue;
				}
				// ((Andy's o6) fire against the dead)
				loose(level, archer, marks.get(random.nextInt(marks.size())), random, b.host(1 - h).has(H_DEAD));
				loosed = true;
			}
			if (loosed) {
				horn(level, live.front[h], 1.3F);
			}
		}
	}

	/** One arrow from {@code archer} high over toward {@code mark}; now and then one that falls short among friends. */
	private static void loose(ServerLevel level, PathfinderMob archer, LivingEntity mark, RandomSource random, boolean fire) {
		Arrow arrow = new Arrow(level, archer, new ItemStack(Items.ARROW), null);
		double dx = mark.getX() - archer.getX(), dz = mark.getZ() - archer.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		boolean stray = random.nextInt(STRAY_ONE_IN) == 0;
		double reach = stray ? flat * (0.3 + random.nextDouble() * 0.3) : flat;
		// at about forty degrees, fast enough to carry (a little more than drag-free, for the air)
		double angle = Math.toRadians(40.0);
		float speed = (float)Math.min(SHOT_MAX, Math.sqrt(reach * 0.05 / Math.sin(2.0 * angle)) * 1.12);
		double up = Math.tan(angle) * flat;
		arrow.shoot(dx, up, dz, speed, SHOT_SPREAD);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		if (stray) {
			arrow.addTag(STRAY_TAG);
		}
		if (fire) {
			arrow.igniteForSeconds(100.0F);
		}
		level.addFreshEntity(arrow);
		archer.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.HOSTILE, 1.0F, 0.9F + random.nextFloat() * 0.2F);
	}

	/** How far apart the two fronts are, along the attacker's way. */
	private static double gap(Battle b, Live live) {
		Vec3 ahead = Formations.facing(b.facing(0));
		return live.front[1].subtract(live.front[0]).dot(ahead);
	}

	/** (Andy's f2) The advancing foot walk forward in rank to the drums, and close with a roar. */
	private static void advance(ServerLevel level, Battle b, Live live, long now) {
		double gap = gap(b, live);
		if (gap > MEET_GAP) {
			double step = Math.min(ADVANCE_STEP, (gap - MEET_GAP) / ((live.advancing[0] ? 1 : 0) + (live.advancing[1] ? 1 : 0) + 0.0001));
			for (int h = 0; h < 2; h++) {
				if (live.advancing[h] || live.closed[h]) {
					Vec3 ahead = Formations.facing(b.facing(h));
					Vec3 next = live.front[h].add(ahead.scale(step));
					BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(next));
					live.front[h] = new Vec3(next.x, ground.getY(), next.z);
				}
			}
		}
		if (live.stage == ADVANCE && now >= live.nextDrum) {
			live.nextDrum = now + DRUM_EVERY;
			for (int h = 0; h < 2; h++) {
				if (live.advancing[h]) {
					Vec3 at = live.front[h];
					level.playSound(null, at.x, at.y, at.z, WarDrums.DRUM, SoundSource.HOSTILE, (float)(WarDrums.REACH / 16.0), 0.95F + level.getRandom().nextFloat() * 0.1F);
				}
			}
		}
		if (live.stage == ADVANCE && gap <= CLOSE_GAP) {
			// the shout, and they're at it
			for (int h = 0; h < 2; h++) {
				live.closed[h] = true;
				Vec3 at = live.front[h];
				level.playSound(null, at.x, at.y, at.z, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 3.0F, 0.6F + h * 0.1F);
			}
			live.advancing[0] = true;
			stage(live, MELEE, now);
		}
	}

	/** Half the width of host {@code h}'s foot line, from its blocks. */
	static double halfWidth(Live live, int h) {
		double half = BLOCK_WIDE / 2.0;
		for (Slot slot : live.slots) {
			if (slot.host() == h && slot.kind() == FOOT) {
				half = Math.max(half, Math.abs(slot.right()) + BLOCK_WIDE / 2.0);
			}
		}
		return half;
	}

	/** (Andy's s1) Reserves come up from behind as a host's line thins. */
	private static void reserves(ServerLevel level, Battle b, Live live, long now) {
		for (int h = 0; h < 2; h++) {
			Host host = b.host(h);
			if (live.reserved[h] || host.reserve <= 0 || live.put[h] <= 0 || alive(live, h) >= live.put[h] * RESERVE_AT) {
				continue;
			}
			live.reserved[h] = true;
			int slot = h == 0 ? live.reserveSlot0 : live.reserveSlot1;
			if (host.bands.isEmpty() || slot < 0) {
				continue;
			}
			host.bands.getFirst().foot += host.reserve;
			for (int n = 0; n < host.reserve; n++) {
				live.queue.add(new Pending(h, 0, RESERVE, slot));
			}
			host.reserve = 0;
			horn(level, live.front[h], 1.0F);
		}
	}

	/** Each block kept in its place about its host's front (Formations' line); the reserve's coming up behind the foot. */
	private static void drill(ServerLevel level, Battle b, Live live) {
		for (int s = 0; s < live.slots.size(); s++) {
			Slot slot = live.slots.get(s);
			List<PathfinderMob> members = new ArrayList<>();
			for (Unit u : live.units) {
				if (u.slot == s && !u.fallen && !u.leaving && !u.charging && !u.herald && !(u.kind == RIDER && live.stage >= ROUT)
					&& level.getEntity(u.id) instanceof PathfinderMob m) {
					members.add(m);
				}
			}
			// walked to their places while the battle holds them (drawing up, the advance, horse waiting), by their own feet once at it
			boolean steer = slot.kind() == COMMANDER || slot.kind() == RIDER || !live.closed[slot.host()];
			if (members.isEmpty()) {
				continue;
			}
			Slot where = slot;
			if (slot.kind() == RESERVE && live.stage >= VOLLEYS) {
				// they come up close behind the foot to fill its gaps
				where = new Slot(slot.host(), RESERVE, 0.0, RESERVE_UP);
			} else if (slot.kind() == ARCHER && live.orders[slot.host()][FieldHeralds.ARCHERS] == FieldHeralds.FALL_BACK) {
				// (Andy's p3) the archers drawn back behind the line
				where = new Slot(slot.host(), ARCHER, slot.right(), slot.back() + ARCHERS_FALL_BACK);
			}
			Vec3 anchor = anchor(b, live, where);
			if (b.host(slot.host()).has(H_CROWD) && slot.kind() != COMMANDER) {
				// (Andy's o2) a crowd: each about the place as he likes, no ranks
				if (steer) {
					crowd(members, anchor);
				}
				continue;
			}
			int shape = slot.kind() == COMMANDER ? Formations.COLUMN : Formations.LINE;
			Formations.drill(level, members, shape, anchor, b.facing(slot.host()), steer, anchor);
		}
	}

	/** A crowd's men each walked to his own spot about {@code anchor} (the same each time), when he's strayed from it. */
	private static void crowd(List<PathfinderMob> members, Vec3 anchor) {
		for (PathfinderMob m : members) {
			long h = m.getUUID().getLeastSignificantBits();
			double x = anchor.x + ((h & 0xFF) / 255.0 - 0.5) * CROWD_WIDE, z = anchor.z + (((h >> 8) & 0xFF) / 255.0 - 0.5) * CROWD_DEEP;
			if (m.distanceToSqr(x, m.getY(), z) > CROWD_STRAY * CROWD_STRAY && (m.getNavigation().isDone() || m.tickCount % 40 == 0)) {
				m.getNavigation().moveTo(x, anchor.y, z, 0.9);
			}
		}
	}

	/** (Andy's f5) A host breaks: everyone still on their feet runs for home; the winners blow their horns. */
	private static void rout(ServerLevel level, Battle b, Live live, int loser, long now) {
		live.loser = loser;
		stage(live, ROUT, now);
		for (Unit u : live.units) {
			if (u.host == loser && !u.fallen && level.getEntity(u.id) instanceof PathfinderMob m) {
				u.leaving = true;
				u.charging = false;
				Comrades.stand(m);
			}
		}
		horn(level, live.front[1 - loser], 1.0F);
		horn(level, live.front[1 - loser], 1.2F);
	}

	/** The rout: the fleeing run home; the winners' horse ride down those near; their foot hold (they don't chase far). */
	private static void chase(ServerLevel level, Live live) {
		for (Unit u : live.units) {
			if (u.host != 1 - live.loser || u.kind != RIDER || u.fallen || !(level.getEntity(u.id) instanceof PathfinderMob rider)) {
				continue;
			}
			LivingEntity near = null;
			double best = CHASE * CHASE;
			for (Unit o : live.units) {
				if (o.host == live.loser && o.leaving && !o.fallen && level.getEntity(o.id) instanceof LivingEntity e && !Downed.isDowned(e)) {
					double d = e.distanceToSqr(rider);
					if (d < best) {
						best = d;
						near = e;
					}
				}
			}
			if (near != null) {
				// (his own mind rides them down)
				u.charging = false;
				u.ride = FieldCavalry.FORM;
				Comrades.aim(rider, near);
			}
		}
		for (Unit u : live.units) {
			if (u.leaving && level.getEntity(u.id) instanceof PathfinderMob m) {
				leave(level, live, u, m);
			}
		}
	}

	/**
	 * (Andy's f6) After: the winners finish some of the downed by their creed (none for chivalry and faith, most for
	 * blood) and take a few captive; the rest are left where they lie.
	 */
	private static void after(ServerLevel level, Battle b, Live live) {
		int winner = 1 - live.loser;
		Host won = b.host(winner);
		GreatWars.Creed creed = creed(level, won.lead);
		RandomSource random = level.getRandom();
		PathfinderMob by = null;
		for (Unit u : live.units) {
			if (u.host == winner && !u.fallen && !u.leaving && level.getEntity(u.id) instanceof PathfinderMob m) {
				by = m;
				break;
			}
		}
		int taken = 0, ransomed = 0;
		Faction captor = Factions.get(level.getServer(), won.lead);
		boolean ransoming = captor != null && FieldRansoms.may(level.getServer(), b, winner);
		for (Unit u : live.units) {
			if (u.host != live.loser || !(level.getEntity(u.id) instanceof LivingEntity body) || !body.isAlive() || !Downed.isDowned(body)
				|| body.entityTags().contains(RULER_TAG)) {
				continue;
			}
			Faction home = Factions.get(level.getServer(), u.band < b.host(live.loser).bands.size() ? b.host(live.loser).bands.get(u.band).realm : b.host(live.loser).lead);
			if (ransoming && body instanceof Villager v && home != null && ransomed < FieldRansoms.MOST
				&& (u.kind == COMMANDER || u.kind == RIDER && random.nextFloat() < FieldRansoms.RIDER_TAKEN)) {
				// (Andy's a3) the commander and some of the knights taken for ransom: in chains here, then on to the captors' cells
				PowersCompat.getUp(level, v);
				if (v instanceof Worker w) {
					w.setTask("");
				}
				MEMBERS.remove(u.id);
				u.leaving = false;
				u.fallen = true;
				FieldRansoms.take(level, v, captor, home, u.kind == COMMANDER, b.great());
				ransomed++;
				continue;
			}
			if (taken < CAPTIVES && body instanceof Villager v && home != null && (u.kind == COMMANDER || random.nextInt(3) == 0)) {
				// taken captive: on their feet in chains, out of the battle
				PowersCompat.getUp(level, v);
				if (v instanceof Worker w) {
					w.setTask("");
				}
				MEMBERS.remove(u.id);
				u.leaving = false;
				u.fallen = true;
				Captives.hold(level, v, home);
				taken++;
				continue;
			}
			if (by != null && random.nextFloat() < finishing(creed)) {
				PowersCompat.executeBy(level, body, by);
			}
		}
	}

	/** How many of the downed a winner of {@code creed} finishes. */
	private static float finishing(GreatWars.@Nullable Creed creed) {
		if (creed == null) {
			return 0.15F;
		}
		return switch (creed) {
			case CHIVALRY, FAITH -> 0.0F;
			case CROWN, COIN -> 0.15F;
			case CONQUEST -> 0.35F;
			case BLOOD -> 0.6F;
		};
	}

	private static GreatWars.@Nullable Creed creed(ServerLevel level, int realm) {
		Faction f = Factions.get(level.getServer(), realm);
		return f == null ? null : GreatWars.creed(level.getServer(), f);
	}

	/** Everyone walked off: the soldiers out of sight go (they're counted on paper still), and it goes on on paper. */
	private static void fold(ServerLevel level, Live live) {
		for (UUID id : live.engines) {
			// (its engines with it: they're put back when it's seen again, as many as are left)
			Entity engine = level.getEntity(id);
			if (engine != null && SiegeTrain.haul(engine) != null) {
				engine.ejectPassengers();
				engine.discard();
			}
		}
		for (Unit u : live.units) {
			SiegeTrain.release(u.id);
			if (!u.fallen && level.getEntity(u.id) instanceof PathfinderMob m) {
				goHome(level, m);
			}
			MEMBERS.remove(u.id);
		}
		LIVE.remove(live.id);
	}

	/** The battle decided: the score, the loser's rest, the word, and (the attacker won) the march goes on to its siege. */
	private static void decide(ServerLevel level, Book book, Battle b, int winner, @Nullable Live live) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		b.winner = winner;
		Host won = b.host(winner), lost = b.host(1 - winner);
		War war = b.kind() == K_WAR ? WarData.war(server, b.war) : null;
		if (b.kind() == K_WAR) {
			// (Andy's w8) a won field counts for more than its kills; a commander brought down, as a leader killed
			int bonus = b.great() ? WIN_KILLS * 2 : WIN_KILLS;
			Wars.credit(server, b.war, won.side, lost.fallen + bonus, lost.has(H_COMMANDER_DOWN) ? 1 : 0, 0, 0);
			Wars.credit(server, b.war, lost.side, won.fallen, won.has(H_COMMANDER_DOWN) ? 1 : 0, 0, 0);
			book.rest.put(b.war + "|" + lost.side, now + REST_TICKS);
			if (war != null && GreatWars.great(server, war)) {
				book.next.put(Integer.toString(b.war), now + EVERY_TICKS / 2);
			} else {
				book.next.put(Integer.toString(b.war), now + EVERY_TICKS);
			}
		} else {
			// (Andy's o1-o7) what it settles, outside a war
			FieldMusters.decided(level, book, b, winner, now);
		}
		Faction w = Factions.get(server, won.lead), l = Factions.get(server, lost.lead);
		RoadWord.word(level, FieldMusters.word(b, winner), "@" + (w == null ? "?" : w.name()), "", "@" + (l == null ? "?" : l.name()), "", b.field, won.fallen + lost.fallen);
		JaymosKingdoms.LOGGER.info("[field] battle {} won by {} ({} fell, {} fell){}", b.id, w == null ? "?" : w.name(), won.fallen, lost.fallen,
			live != null ? " (seen)" : "");
		// (Andy's p5) those who fought on the winning side rewarded
		String hero = FieldHeralds.reward(level, b, winner, live);
		// (Andy's a1-a2) the field remembered: an old battlefield in time, and the big ones sung of in the taverns
		FieldLegacy.record(level, b, winner, w == null ? "?" : w.name(), l == null ? "?" : l.name(), won.fallen + lost.fallen, hero);
		FieldHeralds.over(server, b);
		if (live != null) {
			live.done = true;
			live.doneAt = now;
		}
		if (winner == 0 && war != null && war.active()) {
			// (Andy's w1) the attacker's march goes on to the siege
			WarParties.send(level, war, won.side, false);
		}
	}

	/** The battle given up (its war over): everyone in the field goes home. */
	private static void end(ServerLevel level, Battle b, boolean decided) {
		FieldHeralds.over(level.getServer(), b);
		Live live = LIVE.get(b.id);
		if (live != null) {
			live.done = true;
			live.doneAt = level.getGameTime();
		}
		Live camp = LIVE.get(-1 - b.id);
		if (camp != null) {
			camp.done = true;
		}
	}

	/** After a battle: those still on their feet go home, the downed when they come round; forgotten when none are left. */
	private static void windDown(ServerLevel level, Live live, long now) {
		boolean any = false;
		for (Unit u : live.units) {
			if (!MEMBERS.containsKey(u.id)) {
				continue;
			}
			Entity e = level.getEntity(u.id);
			if (e == null) {
				if (gone(level, u) || now - live.doneAt > WIND_DOWN) {
					MEMBERS.remove(u.id);
				} else {
					any = true;
				}
				continue;
			}
			if (!(e instanceof PathfinderMob m) || !m.isAlive()) {
				MEMBERS.remove(u.id);
				SiegeTrain.release(u.id);
				continue;
			}
			any = true;
			if (Downed.isDowned(m)) {
				continue;
			}
			u.leaving = true;
			u.charging = false;
			leave(level, live, u, m);
		}
		if (!any || now - live.doneAt > WIND_DOWN) {
			for (Unit u : live.units) {
				MEMBERS.remove(u.id);
				SiegeTrain.release(u.id);
			}
			LIVE.values().remove(live);
		}
	}

	/** {@code m} walks off from the field toward home; gone once no player is near him or he's out of sight. */
	private static void leave(ServerLevel level, Live live, Unit u, PathfinderMob m) {
		if (Downed.isDowned(m)) {
			return;
		}
		if (!Board.near(level, m.position(), REAL_RANGE)
			|| !Board.near(level, m.position(), GONE_RANGE) && !Board.inPlainView(level, m.blockPosition()) && level.getGameTime() - live.stageAt > ROUT_TICKS / 2) {
			goHome(level, m);
			MEMBERS.remove(u.id);
			u.fallen = true;
			return;
		}
		Vec3 back = m.position().subtract(u.last == null ? m.position() : Vec3.atCenterOf(u.last));
		Vec3 away = live.front[u.host] == null ? back : m.position().subtract(live.front[1 - u.host] == null ? m.position() : live.front[1 - u.host]);
		Vec3 dir = new Vec3(away.x, 0.0, away.z);
		if (dir.lengthSqr() < 1.0E-4) {
			dir = Formations.facing(m.getYRot()).scale(-1.0);
		}
		Vec3 to = m.position().add(dir.normalize().scale(16.0));
		BlockPos goal = Loaded.made(level, BlockPos.containing(to)) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to))
			: BlockPos.containing(to);
		if (m.getNavigation().isDone() || level.getGameTime() % (TICK * 4) == 3) {
			m.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.2);
		}
	}

	/** {@code m} out of the world, as a war party's soldier going home; a court caster or a ruler back home. */
	private static void goHome(ServerLevel level, PathfinderMob m) {
		if (m.entityTags().contains(RULER_TAG)) {
			rulerHome(level, m);
			return;
		}
		if (WarParties.homeCaster(level, m)) {
			return;
		}
		FieldCavalry.dismiss(m);
		Cavalry.dismiss(m);
		level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 1.0, m.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
		McaCompat.vanish(m);
	}

	/** A ruler back from the field: off their horse and home to their hall. */
	private static void rulerHome(ServerLevel level, PathfinderMob ruler) {
		ruler.removeTag(RULER_TAG);
		MEMBERS.remove(ruler.getUUID());
		Entity horse = Cavalry.horse(ruler);
		ruler.stopRiding();
		if (horse != null) {
			McaCompat.vanish(horse);
		}
		Faction f = ruler instanceof Worker w ? Factions.get(level.getServer(), w.factionId()) : null;
		if (f != null) {
			Castle.Keep keep = Factions.keep(level.getServer(), f.id());
			BlockPos hall = keep != null ? keep.hall() : f.seat();
			ruler.snapTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, ruler.getYRot(), 0.0F);
		}
	}

	/** A horn call heard about {@code at}. */
	static void horn(ServerLevel level, @Nullable Vec3 at, float pitch) {
		if (at != null) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 6.0F, pitch);
		}
	}
}
