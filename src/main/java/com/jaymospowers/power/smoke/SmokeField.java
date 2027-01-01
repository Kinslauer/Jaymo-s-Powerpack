package com.jaymospowers.power.smoke;

import com.jaymospowers.core.Powers;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Smoke as a real gas, block by block (our own take on volumetric smoke; Physics Mod's is closed). Every block of air
 * holds some amount of smoke (1 is thick enough that you can't see through it). Every {@link #STEP} ticks each block's
 * smoke:
 * <ul>
 * <li>rises: a share climbs into the block above, so it pools under ceilings and fills rooms from the top down;</li>
 * <li>spreads: it flows toward thinner neighbours, sideways freely and downward a little;</li>
 * <li>leaks: full blocks stop it, water kills it, and doors, slabs, fences, bars and the like let a quarter through
 * (leaves half);</li>
 * <li>drifts: under the open sky the wind carries it (the wind wanders, stronger in rain and storms), and Wind users
 * flying through it scatter it;</li>
 * <li>fades: a little goes every step, faster under the sky and much faster in the rain;</li>
 * <li>follows its path (after Advanced Chimneys' smoke): it gets sootier and thicker passing through fire, cleaner
 * through leaves, and rides Advanced Chimneys' chimneys, ducts and pipes up and out of their vents
 * ({@link ChimneyCompat}). Smoke made by a fire is thicker and darker ({@link SmokeHeat}).</li>
 * </ul>
 * Thick smoke hides: a mob can't take (or keep) a target when the line between their eyes runs through enough of it
 * ({@link #blocksSight}). Each player is sent the smoke near them ({@link SmokeNet.Field}); the client draws it as soft
 * volume and greys out your view when your head is in it (not your own smoke: a Smoke user sees through that).
 * Not saved: smoke is gone after a restart.
 * <p>(0.14.0) <b>Freezing fog.</b> Cryokinesis' cold (Frost Breath, Ice Shards, Flash Freeze, the Blizzard) turns any
 * smoke it touches, anyone's, into freezing fog ({@link #freeze}): it stops rising, spreading and drifting and just hangs,
 * glittering pale blue on the client; whatever stands in it is slowed and freezes, and frost (snow layers) settles on the
 * ground beneath. It thaws back into plain smoke after {@link #FROZEN_TICKS}, or at once when fire reaches it (a fire,
 * lava or a lit campfire in or under the cell, a burning creature in it, or {@link #thaw} from a flame). Andy: the Ice
 * power's synergy is "with smoke instead of fire".
 */
public final class SmokeField {
	// ---- tuning ----
	/** Ticks between simulation steps. */
	static final int STEP = 2;
	/** Thinner than this and it's gone. */
	static final float MIN = 0.03F;
	/** The most smoke one block holds; more spills into the blocks around it. */
	static final float CAP = 3.0F;
	/**
	 * Every Smoke user's move puts out this many times the smoke its own numbers say (Andy: double, 2026-10-15; then
	 * "far more overwhelming" so people can't just walk out of it, 2026-10-15: 4).
	 */
	static final float MOVE_SMOKE = 4.0F;
	/** A puff fills the blocks around it this thick first (enough to hide in), then tops them up toward {@link #CAP}. */
	static final float BILLOW = 1.0F;
	/** How many blocks one puff may reach out to fill. */
	static final int PUFF_REACH = 2400;
	/** Share of a block's smoke that climbs into the block above each step. */
	static final float RISE = 0.2F;
	/** (0.15.31) In winter (Kitchen's seasons): the share of its fading smoke keeps (slower), and of its rising. */
	static final float WINTER_LINGER = 0.6F, WINTER_RISE = 0.5F;
	/** Share of the difference that flows to a thinner neighbour beside it, and below it, each step. */
	static final float SPREAD = 0.1F;
	static final float SINK = 0.035F;
	/**
	 * Lost each step: a share, plus a little more indoors, more under the sky, a lot in the rain. Smoke in a sealed space
	 * (no open way out within {@link #VENT_REACH} blocks) barely fades at all: it lingers for minutes (Andy, 2026-10-15).
	 */
	static final float FADE = 0.003F;
	static final float DECAY = 0.004F;
	static final float OPEN_DECAY = 0.011F;
	static final float RAIN_DECAY = 0.035F;
	static final float SEALED_FADE = 0.0003F;
	static final float SEALED_DECAY = 0.0003F;
	/** A Smoke user's smoke (anything with an owner) fades this many times slower than a fire's (Andy: "the smoke should linger for double the time it does now"). */
	static final float LINGER = 2.0F;
	/** Power parity 7 (Andy's pick, 2026-12-09): each Flourish tier of the owner makes their smoke fade this much slower again. */
	static final float FLOURISH_LINGER_PER_TIER = 0.2F;
	/**
	 * Ventilation: indoor smoke within this many blocks (through open blocks) of the open sky, a vent or an open block
	 * under the sky counts as ventilated, and each step this share of it is drawn toward each neighbour nearer the way out.
	 * Closed doors, trapdoors, panes and the like don't ventilate (smoke still seeps through them slowly).
	 */
	static final int VENT_REACH = 16;
	static final float DRAUGHT = 0.12F;
	/** Share carried downwind each step under the sky, at full wind. */
	static final float DRIFT = 0.16F;
	/** How much gets through a part block (doors, slabs, fences, bars), and through leaves. */
	static final float LEAK = 0.25F;
	static final float LEAVES = 0.5F;
	/** Inside an Advanced Chimneys chimney, duct, pipe or pump, this share is drawn up (or along) each step. */
	static final float DRAFT = 0.6F;
	/** Smoke passing through fire comes out this much thicker and sootier; through leaves it comes out cleaner. */
	static final float FIRE_FEED = 1.15F;
	static final float FIRE_SOOT = 0.3F;
	static final float LEAF_CLEAN = 0.8F;
	/** How dark powder smoke is (0 pale to 1 black). */
	static final float POWDER_SOOT = 0.1F;
	/** Kinds of block, for the path smoke takes (kept with each block's leak in the step's cache). */
	static final int PLAIN = 0;
	static final int CONDUIT = 1;
	static final int VENT = 2;
	static final int HOT = 3;
	static final int FILTER = 4;
	/** Cells kept per dimension; past this it fades three times as fast until it's back under. */
	static final int MAX_CELLS = 36000;
	/** Smoke this thick at your head hides you; the line between two pairs of eyes is blocked by this much in all. */
	public static final float THICK = 0.5F;
	static final float SIGHT_BLOCKED = 1.6F;
	/** Closer than this, a mob still makes you out through smoke. */
	static final double SEE_THROUGH = 3.0;
	/** Ticks between sending players the smoke near them, how far (blocks) and how many cells at most. */
	static final int SYNC = 4;
	static final int SYNC_RANGE = 48;
	static final int SYNC_MAX = 6000;
	/** Ticks between making mobs lose targets they can't see. */
	static final int SIGHT_EVERY = 10;
	/** A Wind user scatters smoke within this many blocks when flying faster than {@link #SCATTER_SPEED} blocks a tick. */
	static final double SCATTER_RADIUS = 2.5;
	static final double SCATTER_SPEED = 0.6;
	/** Movers drag smoke: how often (ticks), how fast they must go (blocks a tick), how thick it must be, how far round and how much. */
	static final int DRAG_EVERY = 4;
	static final double DRAG_SPEED = 0.12, DRAG_RADIUS = 1.0;
	static final float DRAG_LEAST = 0.1F, DRAG_SHARE = 0.15F;
	/** (0.14.0) Freezing fog: how long a cell stays frozen once the cold touches it (20 s), and the share it loses a step. */
	static final int FROZEN_TICKS = 400;
	static final float FROZEN_FADE = 0.0008F;
	/** Ticks between thawing frozen cells that fire has reached, chilling what stands in the fog, and frost settling. */
	static final int THAW_EVERY = 5;
	static final int FOG_EVERY = 10;
	static final int FROST_EVERY = 20;
	/**
	 * What the fog does to those standing in it, every {@link #FOG_EVERY} ticks: Slowness II this long, and this much
	 * freezing (up to this far past frozen through).
	 */
	static final int FOG_SLOW_TICKS = 30;
	static final int FOG_FREEZE = 30;
	static final int FOG_FREEZE_OVER = 60;
	/** Frost: how many frozen cells try to drop a snow layer every {@link #FROST_EVERY} ticks, and how far it falls. */
	static final int FROST_TRIES = 6;
	static final int FROST_DROP = 4;
	/** A burning creature thaws the fog this far round it (blocks). */
	static final double BURNING_THAW = 1.5;

	/** One dimension's smoke: density and who made it (a player's entity id; 0 for nobody), and the wind. */
	static final class Field {
		Long2FloatOpenHashMap density = new Long2FloatOpenHashMap();
		Long2IntOpenHashMap owner = new Long2IntOpenHashMap();
		/** How sooty each block's smoke is, 0 (pale grey) to 1 (black), from what made it and what it passed through. */
		Long2FloatOpenHashMap soot = new Long2FloatOpenHashMap();
		/** (0.14.0) Freezing fog: until when (game time) each frozen block stays frozen. */
		Long2LongOpenHashMap frozen = new Long2LongOpenHashMap();
		double windAngle = Math.random() * Math.PI * 2.0;
		double wind = 0.3;
		boolean crowded;
	}

	private static final Map<ResourceKey<Level>, Field> FIELDS = new HashMap<>();
	/** Players who were last sent some smoke: they get one empty field when it's all gone or out of range. */
	private static final Set<UUID> SENT = new HashSet<>();
	/** Mastered Smokescreen's bank: until when (game time) each owner's (entity id) smoke ignores the wind and fades slowly. */
	private static final Map<Integer, Long> BANKED = new HashMap<>();
	/** A banked cloud fades this many times slower. */
	static final float BANK_SLOWER = 3.0F;
	/** Smog (a corrupted Smoke user's smoke): until when (game time) each owner's (entity id) smoke counts as smog. */
	private static final Map<Integer, Long> SMOG = new HashMap<>();
	/** Smog clings: it fades this many times slower, and only this share of the rain's washing touches it. */
	static final float SMOG_SLOWER = 2.0F;
	static final float SMOG_RAIN = 0.3F;
	/** Smog is always at least this sooty (dark yellow-brown on the client). */
	static final float SMOG_SOOT = 0.8F;

	private SmokeField() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeField::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			FIELDS.clear();
			SENT.clear();
			BANKED.clear();
			SMOG.clear();
			CLOUD.clear();
		});
	}

	// ---------------------------------------------------------------- reading

	/** How thick the smoke is in the block at {@code pos} (0 for none). */
	public static float density(Level level, BlockPos pos) {
		Field field = FIELDS.get(level.dimension());
		return field == null ? 0.0F : field.density.get(pos.asLong());
	}

	/** The player (entity id) whose smoke fills the block at {@code pos}, or 0. */
	static int owner(Level level, BlockPos pos) {
		Field field = FIELDS.get(level.dimension());
		return field == null ? 0 : field.owner.get(pos.asLong());
	}

	/** Whether there's any smoke in this dimension (cheap; checked before anything costly). */
	static boolean any(Level level) {
		Field field = FIELDS.get(level.dimension());
		return field != null && !field.density.isEmpty();
	}

	/**
	 * Whether smoke stands between two points: the smoke along the line (sampled every half block) adds up to
	 * {@link #SIGHT_BLOCKED}, or the far end is buried in it. Up close ({@link #SEE_THROUGH}) never.
	 */
	public static boolean blocksSight(Level level, Vec3 from, Vec3 to) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || field.density.isEmpty()) {
			return false;
		}
		double distance = from.distanceTo(to);
		if (distance < SEE_THROUGH) {
			return false;
		}
		if (field.density.get(BlockPos.containing(to).asLong()) >= THICK * 2.0F) {
			return true;
		}
		int samples = Math.min(128, Mth.ceil(distance * 2.0));
		float sum = 0.0F;
		long last = Long.MIN_VALUE;
		for (int i = 1; i <= samples; i++) {
			long key = BlockPos.containing(from.lerp(to, i / (double)samples)).asLong();
			if (key == last) {
				continue;
			}
			last = key;
			sum += field.density.get(key);
			if (sum >= SIGHT_BLOCKED) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code looker} can't make {@code target} out through smoke. */
	public static boolean hidden(LivingEntity looker, LivingEntity target) {
		return blocksSight(looker.level(), looker.getEyePosition(), target.getEyePosition());
	}

	// ---------------------------------------------------------------- making smoke

	/** Cloud (an ascended Smoke user's smoke): until when (game time) each owner's smoke shrugs off the rain. */
	private static final Map<Integer, Long> CLOUD = new HashMap<>();

	/** Marks {@code owner}'s smoke as cloud until game time {@code until} (refreshed every tick while they're ascended). */
	static void markCloud(Entity owner, long until) {
		CLOUD.put(owner.getId(), until);
	}

	/** Like {@link #puff}, but pure white cloud (soot 0) whatever the heat. */
	static void puffCloud(ServerLevel level, Vec3 at, float amount, @org.jspecify.annotations.Nullable Entity owner) {
		add(level, at, owner instanceof ServerPlayer ? amount * MOVE_SMOKE : amount, owner, 0.0F, false);
	}

	/** Marks {@code owner}'s smoke as smog until game time {@code until} (refreshed every tick while they're corrupted). */
	static void markSmog(Entity owner, long until) {
		SMOG.put(owner.getId(), until);
	}

	/** Whether the smoke {@code owner} (an entity id) made is smog. */
	static boolean smog(int owner) {
		return owner != 0 && !SMOG.isEmpty() && SMOG.containsKey(owner);
	}

	/**
	 * Hands {@code visit} the blocks within {@code radius} of {@code center} holding at least {@code least} of
	 * {@code owner}'s smoke, until it returns false.
	 */
	static void forEachOwned(Level level, int owner, BlockPos center, int radius, float least, java.util.function.BiPredicate<BlockPos, Float> visit) {
		Field field = FIELDS.get(level.dimension());
		if (field == null) {
			return;
		}
		for (Long2FloatMap.Entry entry : field.density.long2FloatEntrySet()) {
			long key = entry.getLongKey();
			if (entry.getFloatValue() < least || field.owner.get(key) != owner || Math.abs(BlockPos.getX(key) - center.getX()) > radius
				|| Math.abs(BlockPos.getY(key) - center.getY()) > radius || Math.abs(BlockPos.getZ(key) - center.getZ()) > radius) {
				continue;
			}
			if (!visit.test(BlockPos.of(key), entry.getFloatValue())) {
				return;
			}
		}
	}

	/** How sooty the smoke in the block at {@code pos} is (0 pale grey to 1 black). */
	static float soot(Level level, BlockPos pos) {
		Field field = FIELDS.get(level.dimension());
		return field == null ? 0.0F : field.soot.get(pos.asLong());
	}

	/** Banks {@code owner}'s smoke until game time {@code until}: it stays put (no wind) and fades {@link #BANK_SLOWER}x slower. */
	static void bank(Entity owner, long until) {
		BANKED.merge(owner.getId(), until, Math::max);
	}

	/**
	 * Adds {@code amount} of smoke at {@code at}, made by {@code owner} (or null). What the block can't hold spills
	 * outward into open blocks nearby, so a big puff makes a cloud at once.
	 */
	public static void puff(ServerLevel level, Vec3 at, float amount, @org.jspecify.annotations.Nullable Entity owner) {
		// a Smoke user by a fire makes more smoke, and darker ({@link SmokeHeat})
		float soot = SmokeHeat.BASE_SOOT;
		if (owner instanceof ServerPlayer player) {
			amount *= SmokeHeat.boost(player) * MOVE_SMOKE;
			soot = SmokeHeat.soot(player);
			if (com.jaymospowers.core.Fate.isCorrupted(player)) {
				soot = Math.max(soot, SMOG_SOOT);
			} else if (SmokeCloudshaper.cloudy(player)) {
				soot = 0.0F;
			}
		}
		add(level, at, amount, owner, soot, false);
	}

	/** A gun's powder smoke: pale, just the {@code amount} given whatever powers its {@code owner} has, and nobody's cloud is taken over. */
	public static void powder(ServerLevel level, Vec3 at, float amount, @org.jspecify.annotations.Nullable Entity owner) {
		add(level, at, amount, owner, POWDER_SOOT, true);
	}

	/**
	 * {@code keepOthers}: (0.14.0) never take a block from another owner (an Emberborn's flame smoke and a flashover's
	 * ash, so a flashover only ever burns its maker's own cloud).
	 */
	private static void add(ServerLevel level, Vec3 at, float amount, @org.jspecify.annotations.Nullable Entity owner, float soot,
		boolean keepOthers) {
		if (amount <= 0.0F) {
			return;
		}
		Field field = FIELDS.computeIfAbsent(level.dimension(), k -> new Field());
		int ownerId = owner == null ? 0 : owner.getId();
		BlockPos start = BlockPos.containing(at);
		if (leak(level, start) <= 0.0F) {
			start = start.above();
			if (leak(level, start) <= 0.0F) {
				return;
			}
		}
		// fill outward from the start, breadth first, through open blocks
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		LongOpenHashSet seen = new LongOpenHashSet();
		long first = start.asLong();
		queue.enqueue(first);
		seen.add(first);
		// first everything in reach gets thick enough to hide in, so a big pour billows out wide at once; what's left
		// then thickens the cloud from the middle out
		it.unimi.dsi.fastutil.longs.LongArrayList filled = new it.unimi.dsi.fastutil.longs.LongArrayList();
		float left = amount;
		while (left > 0.0F && !queue.isEmpty()) {
			long key = queue.dequeueLong();
			filled.add(key);
			left = fill(field, key, BILLOW, left, ownerId, soot, keepOthers);
			for (Direction direction : Direction.values()) {
				long next = BlockPos.offset(key, direction);
				if (seen.size() < PUFF_REACH && seen.add(next) && leak(level, BlockPos.of(next)) > 0.0F) {
					queue.enqueue(next);
				}
			}
		}
		for (int i = 0; i < filled.size() && left > 0.0F; i++) {
			left = fill(field, filled.getLong(i), CAP, left, ownerId, soot, keepOthers);
		}
	}

	/** Fills the block {@code key} up to {@code upTo} from {@code left}; returns what's left. */
	private static float fill(Field field, long key, float upTo, float left, int ownerId, float soot, boolean keepOthers) {
		float now = field.density.get(key);
		float room = upTo - now;
		if (room <= 0.0F) {
			return left;
		}
		float put = Math.min(room, left);
		field.density.put(key, now + put);
		field.soot.put(key, (field.soot.get(key) * now + soot * put) / (now + put));
		int had = field.owner.get(key);
		if (keepOthers && had != 0 && had != ownerId) {
			// (0.14.0) someone else's smoke stays theirs
		} else if (ownerId != 0 || now < put) {
			field.owner.put(key, ownerId);
		}
		return left - put;
	}

	/** Blows the smoke within {@code radius} of {@code at} away along {@code push} (blocks; its length is how far). */
	public static void blow(ServerLevel level, Vec3 at, double radius, Vec3 push) {
		blow(level, at, radius, push, 0.7F);
	}

	/** Like {@link #blow(ServerLevel, Vec3, double, Vec3)}, moving only {@code share} of each block's smoke. */
	static void blow(ServerLevel level, Vec3 at, double radius, Vec3 push, float share) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || field.density.isEmpty()) {
			return;
		}
		int r = Mth.ceil(radius);
		BlockPos center = BlockPos.containing(at);
		List<long[]> moves = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
			long key = pos.asLong();
			float d = field.density.get(key);
			if (d <= 0.0F || Vec3.atCenterOf(pos).distanceToSqr(at) > radius * radius || field.frozen.containsKey(key)) {
				continue; // (freezing fog doesn't blow away)
			}
			BlockPos to = BlockPos.containing(Vec3.atCenterOf(pos).add(push));
			if (!to.equals(pos) && leak(level, to) > 0.0F) {
				moves.add(new long[] {key, to.asLong()});
			}
		}
		for (long[] move : moves) {
			float d = field.density.get(move[0]) * share;
			if (d <= 0.0F) {
				continue;
			}
			field.density.addTo(move[0], -d);
			field.density.put(move[1], Math.min(CAP, field.density.get(move[1]) + d));
			field.owner.put(move[1], field.owner.get(move[0]));
			field.soot.put(move[1], field.soot.get(move[0]));
		}
	}

	/** Takes {@code share} of the smoke within {@code radius} of {@code at} away (a wind scattering it). */
	public static void thin(ServerLevel level, Vec3 at, double radius, float share) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || field.density.isEmpty()) {
			return;
		}
		int r = Mth.ceil(radius);
		BlockPos center = BlockPos.containing(at);
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
			long key = pos.asLong();
			float d = field.density.get(key);
			if (d <= 0.0F || Vec3.atCenterOf(pos).distanceToSqr(at) > radius * radius) {
				continue;
			}
			if (d * (1.0F - share) < 0.02F) {
				field.density.remove(key);
			} else {
				field.density.put(key, d * (1.0F - share));
			}
		}
	}

	/** Clears every block of smoke within {@code radius} of {@code at}. */
	static void clear(ServerLevel level, Vec3 at, double radius) {
		Field field = FIELDS.get(level.dimension());
		if (field == null) {
			return;
		}
		double r2 = radius * radius;
		field.density.long2FloatEntrySet().removeIf(e -> Vec3.atCenterOf(BlockPos.of(e.getLongKey())).distanceToSqr(at) <= r2);
	}

	// ---------------------------------------------------------------- the simulation

	/**
	 * How much smoke gets into the block at {@code pos}: 1 for open air (and anything you can walk through), 0 for full
	 * blocks, water or lava, and unloaded or out-of-world blocks; leaves and part blocks let some through.
	 */
	static float leak(Level level, BlockPos pos) {
		float cell = cell(level, pos);
		return cell - kindOf(cell) * 10.0F;
	}

	/**
	 * The block at {@code pos} for the step: its leak (0-1) plus ten times its kind ({@link #PLAIN}, {@link #CONDUIT},
	 * {@link #VENT}, {@link #HOT}, {@link #FILTER}). Advanced Chimneys' chimneys, ducts, pipes and pumps are hollow to
	 * smoke ({@link ChimneyCompat}).
	 */
	static float cell(Level level, BlockPos pos) {
		if (level.isOutsideBuildHeight(pos) || !com.jaymospowers.core.Loaded.made(level, pos)) {
			return 0.0F;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return 1.0F;
		}
		if (!state.getFluidState().isEmpty()) {
			return 0.0F;
		}
		if (ChimneyCompat.conduit(state)) {
			return 1.0F + CONDUIT * 10.0F;
		}
		if (ChimneyCompat.vent(state)) {
			return 1.0F + VENT * 10.0F;
		}
		if (state.is(BlockTags.LEAVES)) {
			return LEAVES + FILTER * 10.0F;
		}
		int kind = SmokeHeat.hot(state) ? HOT : PLAIN;
		if (state.getCollisionShape(level, pos).isEmpty()) {
			return 1.0F + kind * 10.0F;
		}
		return state.isCollisionShapeFullBlock(level, pos) ? 0.0F : LEAK + kind * 10.0F;
	}

	static int kindOf(float cell) {
		return (int)(cell / 10.0F);
	}

	private static void tick(MinecraftServer server) {
		if (FIELDS.isEmpty()) {
			if (!SENT.isEmpty()) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					sync(player, null);
				}
			}
			return;
		}
		long time = server.overworld().getGameTime();
		for (ServerLevel level : server.getAllLevels()) {
			Field field = FIELDS.get(level.dimension());
			if (field == null) {
				continue;
			}
			if (time % STEP == 0) {
				scatter(level);
				step(level, field);
			}
			if (time % SIGHT_EVERY == 0 && !field.density.isEmpty()) {
				loseSight(level);
			}
			if (!field.frozen.isEmpty()) {
				fog(level, field, time);
			}
		}
		FIELDS.values().removeIf(field -> field.density.isEmpty());
		if (time % SYNC == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				sync(player, FIELDS.get(player.level().dimension()));
			}
		}
	}

	/** One step of rising, spreading, drifting and fading, into fresh maps. */
	/** How many times slower than a fire's the smoke of the entity with this id fades: {@link #LINGER}, more for a Flourish. */
	private static float linger(ServerLevel level, int owner) {
		return level.getEntity(owner) instanceof Player player
			? LINGER * (1.0F + FLOURISH_LINGER_PER_TIER * 0) : LINGER;
	}

	private static void step(ServerLevel level, Field field) {
		// the wind wanders, and blows harder in rain and storms
		field.windAngle += (level.getRandom().nextDouble() - 0.5) * 0.08;
		double target = level.isThundering() ? 1.0 : level.isRaining() ? 0.7 : 0.3;
		field.wind += (target - field.wind) * 0.01;
		float windX = (float)(Math.cos(field.windAngle) * field.wind);
		float windZ = (float)(Math.sin(field.windAngle) * field.wind);
		Direction downwindX = windX >= 0 ? Direction.EAST : Direction.WEST;
		Direction downwindZ = windZ >= 0 ? Direction.SOUTH : Direction.NORTH;
		float decayScale = field.crowded ? 3.0F : 1.0F;
		// (0.15.31) in winter (Kitchen's seasons) smoke hangs low in the cold air and lingers
		boolean winter = com.jaymospowers.core.Seasons.of(level) == com.jaymospowers.core.Seasons.Season.WINTER;
		if (winter) {
			decayScale *= WINTER_LINGER;
		}
		float rise = winter ? RISE * WINTER_RISE : RISE;
		long now = level.getGameTime();
		BANKED.values().removeIf(until -> until < now);
		SMOG.values().removeIf(until -> until < now);
		CLOUD.values().removeIf(until -> until < now);

		Long2FloatOpenHashMap from = field.density;
		Long2FloatOpenHashMap next = new Long2FloatOpenHashMap(from.size() * 2);
		Long2IntOpenHashMap owners = new Long2IntOpenHashMap(from.size() * 2);
		Long2FloatOpenHashMap sootMass = new Long2FloatOpenHashMap(from.size() * 2);
		Long2FloatOpenHashMap cells = new Long2FloatOpenHashMap(from.size() * 3);
		cells.defaultReturnValue(-1.0F);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		Long2ByteOpenHashMap skies = new Long2ByteOpenHashMap(from.size() * 2);
		Long2IntOpenHashMap vent = ventilation(level, from, cells, skies, cursor);
		// up, the five other sides, two downwind and the draught toward the way out (onto those six): eight at most
		long[] to = new long[8];
		float[] flow = new float[8];
		int[] kinds = new int[8];
		// each owner's linger (their Flourish tier), looked up once a step
		it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap lingers = new it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap();
		for (Long2FloatMap.Entry entry : from.long2FloatEntrySet()) {
			long key = entry.getLongKey();
			float d = entry.getFloatValue();
			float here = cellAt(level, cells, key, cursor);
			if (here <= 0.0F) {
				continue; // filled in, or flooded: the smoke there is gone
			}
			boolean duct = kindOf(here) == CONDUIT;
			cursor.set(key);
			boolean open = !duct && sky(level, skies, key, cursor);
			// how far (blocks) the way out is; -1 when there's none near: sealed in, it lingers
			int out = vent.get(key);
			int owner = field.owner.get(key);
			// freezing fog hangs where it is: no rising, spreading, drifting or draught, and it barely fades until it thaws
			if (!field.frozen.isEmpty() && field.frozen.get(key) >= now) {
				add(next, owners, sootMass, key, d * (1.0F - FROZEN_FADE), owner, field.soot.get(key));
				continue;
			}
			// a banked cloud (mastered Smokescreen) fades slower and the wind leaves it be
			boolean banked = owner != 0 && !BANKED.isEmpty() && BANKED.containsKey(owner);
			// smog clings: slower to fade, and the rain only thins it
			boolean smog = smog(owner);
			float scaleHere = (banked ? decayScale / BANK_SLOWER : decayScale) / (smog ? SMOG_SLOWER : 1.0F) / (owner != 0 ? lingers.computeIfAbsent(owner, id -> linger(level, id)) : 1.0F);
			// a cloudshaper's cloud isn't washed out by the rain at all
			boolean cloud = !smog && owner != 0 && !CLOUD.isEmpty() && CLOUD.containsKey(owner);
			float rain = cloud ? 0.0F : RAIN_DECAY * (smog ? SMOG_RAIN : 1.0F);
			boolean sealed = out < 0 && !open && !duct && !field.crowded;
			float decay = sealed ? SEALED_DECAY : DECAY + (open ? OPEN_DECAY + (level.isRainingAt(cursor.set(key)) ? rain : 0.0F) : 0.0F);
			float keep = d * (1.0F - (sealed ? SEALED_FADE : FADE) * scaleHere) - decay * scaleHere;
			if (keep <= 0.0F) {
				continue;
			}
			float soot = field.soot.get(key);
			int n = 0;
			// up: inside a chimney it's drawn up hard
			long up = BlockPos.offset(key, Direction.UP);
			float cellUp = cellAt(level, cells, up, cursor);
			if (cellUp > 0.0F) {
				to[n] = up;
				kinds[n] = kindOf(cellUp);
				flow[n++] = keep * (duct ? DRAFT : rise) * open(cellUp);
			}
			// sideways and down, toward thinner smoke (inside a chimney, only along it or out of a vent)
			for (Direction direction : Direction.values()) {
				if (direction == Direction.UP) {
					continue;
				}
				long side = BlockPos.offset(key, direction);
				float cell = cellAt(level, cells, side, cursor);
				int kind = kindOf(cell);
				float diff = keep - from.get(side);
				if (cell <= 0.0F || diff <= 0.0F || duct && kind != CONDUIT && kind != VENT) {
					continue;
				}
				to[n] = side;
				kinds[n] = kind;
				float share = duct && kind == CONDUIT ? DRAFT * 0.5F : direction == Direction.DOWN ? SINK : SPREAD;
				flow[n++] = diff * share * open(cell);
			}
			// downwind, under the sky
			if (open && !banked) {
				long x = BlockPos.offset(key, downwindX);
				float cellX = cellAt(level, cells, x, cursor);
				if (cellX > 0.0F) {
					to[n] = x;
					kinds[n] = kindOf(cellX);
					flow[n++] = keep * DRIFT * Math.abs(windX) * open(cellX);
				}
				long z = BlockPos.offset(key, downwindZ);
				float cellZ = cellAt(level, cells, z, cursor);
				if (cellZ > 0.0F) {
					to[n] = z;
					kinds[n] = kindOf(cellZ);
					flow[n++] = keep * DRIFT * Math.abs(windZ) * open(cellZ);
				}
			}
			// ventilated: drawn toward the way out (onto the flows already headed that way, or as new ones)
			if (out > 0 && !duct) {
				for (Direction direction : Direction.values()) {
					long side = BlockPos.offset(key, direction);
					float cell = cellAt(level, cells, side, cursor);
					if (open(cell) < 1.0F || kindOf(cell) == CONDUIT) {
						continue;
					}
					int there = vent.containsKey(side) ? vent.get(side) : sky(level, skies, side, cursor) ? 0 : -1;
					if (there < 0 || there >= out) {
						continue;
					}
					float draught = keep * DRAUGHT;
					int at = 0;
					while (at < n && to[at] != side) {
						at++;
					}
					if (at < n) {
						flow[at] += draught;
					} else if (n < to.length) {
						to[n] = side;
						kinds[n] = kindOf(cell);
						flow[n++] = draught;
					}
				}
			}
			float total = 0.0F;
			for (int i = 0; i < n; i++) {
				total += flow[i];
			}
			float scale = total > keep * 0.8F ? keep * 0.8F / total : 1.0F;
			add(next, owners, sootMass, key, keep - total * scale, owner, soot);
			for (int i = 0; i < n; i++) {
				// what it passes through changes it: fire feeds it and blackens it, leaves clean it
				float amount = flow[i] * scale;
				float carried = soot;
				if (kinds[i] == HOT) {
					amount *= FIRE_FEED;
					carried = Math.min(1.0F, soot + FIRE_SOOT);
				} else if (kinds[i] == FILTER) {
					carried = soot * LEAF_CLEAN;
				}
				add(next, owners, sootMass, to[i], amount, owner, carried);
			}
		}
		next.long2FloatEntrySet().removeIf(e -> e.getFloatValue() < MIN);
		Long2FloatOpenHashMap soots = new Long2FloatOpenHashMap(next.size() * 2);
		for (Long2FloatMap.Entry entry : next.long2FloatEntrySet()) {
			soots.put(entry.getLongKey(), Mth.clamp(sootMass.get(entry.getLongKey()) / entry.getFloatValue(), 0.0F, 1.0F));
			if (entry.getFloatValue() > CAP) {
				entry.setValue(CAP);
			}
		}
		owners.keySet().retainAll(next.keySet());
		// frozen cells whose time is up, or whose smoke is gone, are frozen no more
		field.frozen.long2LongEntrySet().removeIf(e -> e.getLongValue() < now || !next.containsKey(e.getLongKey()));
		field.density = next;
		field.owner = owners;
		field.soot = soots;
		field.crowded = next.size() > MAX_CELLS;
	}

	/**
	 * How far (blocks, through fully open blocks holding smoke) each block of smoke is from a way out: 0 under the open
	 * sky or in a chimney vent, 1 beside an open block under the sky, and so on up to {@link #VENT_REACH}. Blocks with
	 * no way out that near are missing (sealed in).
	 */
	private static Long2IntOpenHashMap ventilation(ServerLevel level, Long2FloatOpenHashMap smoke, Long2FloatOpenHashMap cells,
			Long2ByteOpenHashMap skies, BlockPos.MutableBlockPos cursor) {
		Long2IntOpenHashMap dist = new Long2IntOpenHashMap(smoke.size() * 2);
		dist.defaultReturnValue(-1);
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		// open to the sky first, then beside it, so the layers come off the queue in order
		for (long key : smoke.keySet()) {
			float here = cellAt(level, cells, key, cursor);
			int kind = kindOf(here);
			if (here > 0.0F && (kind == VENT || kind != CONDUIT && sky(level, skies, key, cursor))) {
				dist.put(key, 0);
				queue.enqueue(key);
			}
		}
		for (long key : smoke.keySet()) {
			float here = cellAt(level, cells, key, cursor);
			if (here <= 0.0F || dist.containsKey(key) || open(here) < 1.0F || kindOf(here) == CONDUIT) {
				continue;
			}
			for (Direction direction : Direction.values()) {
				long side = BlockPos.offset(key, direction);
				float cell = cellAt(level, cells, side, cursor);
				if (open(cell) >= 1.0F && kindOf(cell) != CONDUIT && !smoke.containsKey(side) && sky(level, skies, side, cursor)) {
					dist.put(key, 1);
					queue.enqueue(key);
					break;
				}
			}
		}
		while (!queue.isEmpty()) {
			long key = queue.dequeueLong();
			int d = dist.get(key);
			if (d >= VENT_REACH) {
				continue;
			}
			for (Direction direction : Direction.values()) {
				long side = BlockPos.offset(key, direction);
				if (!smoke.containsKey(side) || dist.containsKey(side)) {
					continue;
				}
				float cell = cellAt(level, cells, side, cursor);
				if (open(cell) >= 1.0F && kindOf(cell) != CONDUIT) {
					dist.put(side, d + 1);
					queue.enqueue(side);
				}
			}
		}
		return dist;
	}

	/** Whether the block {@code key} is under the open sky (cached for the step). */
	private static boolean sky(Level level, Long2ByteOpenHashMap cache, long key, BlockPos.MutableBlockPos cursor) {
		byte known = cache.getOrDefault(key, (byte)-1);
		if (known < 0) {
			known = (byte)(level.canSeeSky(cursor.set(key)) ? 1 : 0);
			cache.put(key, known);
		}
		return known == 1;
	}

	/** The leak (0-1) part of a {@link #cell} value. */
	private static float open(float cell) {
		return cell - kindOf(cell) * 10.0F;
	}

	private static float cellAt(Level level, Long2FloatOpenHashMap cache, long key, BlockPos.MutableBlockPos cursor) {
		float cell = cache.get(key);
		if (cell < 0.0F) {
			cell = cell(level, cursor.set(key));
			cache.put(key, cell);
		}
		return cell;
	}

	/** Adds smoke to a cell of the next step; the owner of the bigger share wins it, and the soot mixes by amount. */
	private static void add(Long2FloatOpenHashMap next, Long2IntOpenHashMap owners, Long2FloatOpenHashMap sootMass, long key, float amount,
			int owner, float soot) {
		if (amount <= 0.0F) {
			return;
		}
		float before = next.addTo(key, amount);
		sootMass.addTo(key, amount * soot);
		if (amount >= before) {
			owners.put(key, owner);
		}
	}

	/** Wind users flying fast through smoke scatter it ahead of them. */
	private static void scatter(ServerLevel level) {
		if (level.getGameTime() % DRAG_EVERY == 0) {
			drag(level);
		}
		var wind = Powers.byName("wind");
		if (wind == null) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!Powers.has(player, wind)) {
				continue;
			}
			Vec3 moved = player.position().subtract(player.xo, player.yo, player.zo);
			if (moved.lengthSqr() < SCATTER_SPEED * SCATTER_SPEED) {
				continue;
			}
			blow(level, player.getBoundingBox().getCenter(), SCATTER_RADIUS, moved.normalize().scale(2.5));
		}
	}

	/**
	 * Movers drag smoke (Andy's pick, 2026-12-02): anything alive moving through smoke faster than {@link #DRAG_SPEED}
	 * carries {@link #DRAG_SHARE} of the smoke round it along with it, so a runner leaves a trail and a cloud thins where a
	 * crowd keeps moving through it. Wind users scatter it much harder ({@link #scatter}).
	 */
	private static void drag(ServerLevel level) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || field.density.isEmpty()) {
			return;
		}
		for (Entity entity : level.getAllEntities()) {
			if (!(entity instanceof LivingEntity) || !entity.isAlive() || entity.isSpectator()) {
				continue;
			}
			Vec3 middle = entity.getBoundingBox().getCenter();
			if (field.density.get(BlockPos.containing(middle).asLong()) < DRAG_LEAST) {
				continue;
			}
			Vec3 moved = entity.position().subtract(entity.xo, entity.yo, entity.zo);
			if (moved.lengthSqr() < DRAG_SPEED * DRAG_SPEED) {
				continue;
			}
			blow(level, middle, DRAG_RADIUS, moved.normalize(), DRAG_SHARE);
		}
	}

	/** Mobs lose any target they can't see for smoke. */
	private static void loseSight(ServerLevel level) {
		for (Entity entity : level.getAllEntities()) {
			if (entity instanceof Mob mob && mob.isAlive() && mob.getTarget() != null && hidden(mob, mob.getTarget())) {
				mob.setTarget(null);
				mob.getNavigation().stop();
			}
		}
	}

	// ---------------------------------------------------------------- freezing fog (0.14.0)

	/**
	 * Turns the smoke within {@code radius} of {@code at} (anyone's) into freezing fog for {@link #FROZEN_TICKS} (a cell
	 * already frozen starts its time again). Returns how many blocks of smoke froze. For Cryokinesis' cold.
	 */
	public static int freeze(ServerLevel level, Vec3 at, double radius) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || field.density.isEmpty()) {
			return 0;
		}
		long until = level.getGameTime() + FROZEN_TICKS;
		double r2 = radius * radius;
		int r = Mth.ceil(radius);
		long cube = (2L * r + 1L) * (2L * r + 1L) * (2L * r + 1L);
		int count = 0;
		if (cube < field.density.size()) {
			BlockPos center = BlockPos.containing(at);
			for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
				long key = pos.asLong();
				if (field.density.get(key) >= MIN && Vec3.atCenterOf(pos).distanceToSqr(at) <= r2) {
					field.frozen.put(key, until);
					count++;
				}
			}
		} else {
			for (Long2FloatMap.Entry entry : field.density.long2FloatEntrySet()) {
				long key = entry.getLongKey();
				if (entry.getFloatValue() >= MIN && Vec3.atCenterOf(BlockPos.of(key)).distanceToSqr(at) <= r2) {
					field.frozen.put(key, until);
					count++;
				}
			}
		}
		return count;
	}

	/**
	 * Thaws the freezing fog within {@code radius} of {@code at} back into plain smoke at once (fire reached it: a flame,
	 * a fireball). Public for the other powers' and heritages' fire.
	 */
	public static void thaw(ServerLevel level, Vec3 at, double radius) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || field.frozen.isEmpty()) {
			return;
		}
		double r2 = radius * radius;
		int before = field.frozen.size();
		field.frozen.long2LongEntrySet().removeIf(e -> Vec3.atCenterOf(BlockPos.of(e.getLongKey())).distanceToSqr(at) <= r2);
		if (field.frozen.size() < before) {
			hiss(level, at);
		}
	}

	/** Whether the smoke in the block at {@code pos} is freezing fog. */
	public static boolean frozen(Level level, BlockPos pos) {
		Field field = FIELDS.get(level.dimension());
		return field != null && field.frozen.containsKey(pos.asLong());
	}

	/** The fog's own work: fire thaws it, it chills what stands in it, and frost settles under it. */
	private static void fog(ServerLevel level, Field field, long time) {
		if (time % THAW_EVERY == 0) {
			thawByFire(level, field);
		}
		if (time % FOG_EVERY == 0 && !field.frozen.isEmpty()) {
			chill(level, field);
		}
		if (time % FROST_EVERY == 0 && !field.frozen.isEmpty()) {
			frost(level, field);
		}
	}

	/** A fire, lava or a lit campfire in (or right under) a frozen cell, or a burning creature in one, thaws it. */
	private static void thawByFire(ServerLevel level, Field field) {
		LongArrayList hot = new LongArrayList();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (long key : field.frozen.keySet()) {
			cursor.set(key);
			if (!com.jaymospowers.core.Loaded.made(level, cursor)) {
				continue;
			}
			if (SmokeHeat.hot(level.getBlockState(cursor)) || SmokeHeat.hot(level.getBlockState(cursor.move(Direction.DOWN)))) {
				hot.add(key);
			}
		}
		for (int i = 0; i < hot.size(); i++) {
			long key = hot.getLong(i);
			if (field.frozen.containsKey(key)) {
				field.frozen.remove(key);
				hiss(level, Vec3.atCenterOf(BlockPos.of(key)));
			}
		}
		if (field.frozen.isEmpty()) {
			return;
		}
		for (Entity entity : level.getAllEntities()) {
			if (entity.isOnFire() && entity.isAlive() && (field.frozen.containsKey(entity.blockPosition().asLong())
				|| field.frozen.containsKey(BlockPos.containing(entity.getEyePosition()).asLong()))) {
				thaw(level, entity.getBoundingBox().getCenter(), BURNING_THAW);
			}
		}
	}

	/**
	 * Everything standing in freezing fog (feet or eyes) is slowed and freezes, but whoever made that smoke, any
	 * Cryokinesis user, creative players and spectators.
	 */
	private static void chill(ServerLevel level, Field field) {
		var cryo = Powers.byName("cryo");
		for (Entity entity : level.getAllEntities()) {
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) {
				continue;
			}
			long feet = living.blockPosition().asLong();
			long eye = BlockPos.containing(living.getEyePosition()).asLong();
			long key = field.frozen.containsKey(feet) ? feet : field.frozen.containsKey(eye) ? eye : Long.MIN_VALUE;
			if (key == Long.MIN_VALUE || field.owner.get(key) == living.getId()) {
				continue;
			}
			if (living instanceof Player player && (player.isCreative() || cryo != null && Powers.has(player, cryo))) {
				continue;
			}
			living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FOG_SLOW_TICKS, 1));
			if (living.canFreeze()) {
				living.setTicksFrozen(Math.min(living.getTicksRequiredToFreeze() + FOG_FREEZE_OVER, living.getTicksFrozen() + FOG_FREEZE));
			}
			// (Frostbite) the fog bites too
			com.jaymospowers.power.cryo.CryoFrostbite.bite(living, null, 1);
			if (level.getRandom().nextInt(3) == 0) {
				level.sendParticles(ParticleTypes.SNOWFLAKE, living.getX(), living.getY() + living.getBbHeight() * 0.5, living.getZ(), 3, 0.3,
					0.4, 0.3, 0.01);
			}
		}
	}

	/**
	 * Frost settles: a few frozen cells drop a snow layer onto the first ground below them (at most {@link #FROST_DROP}
	 * blocks down), only into air and onto a full top face. Nothing is broken or replaced.
	 */
	private static void frost(ServerLevel level, Field field) {
		long[] keys = field.frozen.keySet().toLongArray();
		if (keys.length == 0) {
			return;
		}
		BlockState snow = Blocks.SNOW.defaultBlockState();
		for (int i = 0; i < FROST_TRIES; i++) {
			BlockPos pos = BlockPos.of(keys[level.getRandom().nextInt(keys.length)]);
			if (!com.jaymospowers.core.Loaded.made(level, pos) || !level.getBlockState(pos).isAir() || !level.canSeeSky(pos)) {
				continue;
			}
			for (int drop = 0; drop < FROST_DROP && level.getBlockState(pos.below()).isAir(); drop++) {
				pos = pos.below();
			}
			BlockPos floor = pos.below();
			if (level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) && snow.canSurvive(level, pos)) {
				level.setBlockAndUpdate(pos, snow);
			}
		}
	}

	/** Fog thawing: a hiss and a breath of steam. */
	private static void hiss(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 4, 0.4, 0.3, 0.4, 0.01);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3F, 1.6F);
	}

	// ---------------------------------------------------------------- sending it

	/** Sends {@code player} the smoke within {@link #SYNC_RANGE} of them (an empty field once when there's none). */
	private static void sync(ServerPlayer player, @org.jspecify.annotations.Nullable Field field) {
		BlockPos origin = player.blockPosition();
		List<Long> cells = new ArrayList<>();
		if (field != null) {
			int ox = origin.getX();
			int oy = origin.getY();
			int oz = origin.getZ();
			for (Long2FloatMap.Entry entry : field.density.long2FloatEntrySet()) {
				long key = entry.getLongKey();
				if (Math.abs(BlockPos.getX(key) - ox) <= SYNC_RANGE && Math.abs(BlockPos.getY(key) - oy) <= SYNC_RANGE
					&& Math.abs(BlockPos.getZ(key) - oz) <= SYNC_RANGE) {
					cells.add(key);
				}
			}
			if (cells.size() > SYNC_MAX) {
				// too much to send: the nearest first
				cells.sort(java.util.Comparator.comparingInt(key -> Math.abs(BlockPos.getX(key) - ox) + Math.abs(BlockPos.getY(key) - oy)
					+ Math.abs(BlockPos.getZ(key) - oz)));
				cells.subList(SYNC_MAX, cells.size()).clear();
			}
		}
		if (cells.isEmpty()) {
			if (SENT.remove(player.getUUID())) {
				SmokeNet.send(player, new SmokeNet.Field(origin.asLong(), new byte[0]));
			}
			return;
		}
		SENT.add(player.getUUID());
		byte[] data = new byte[cells.size() * SmokeNet.Field.STRIDE];
		int i = 0;
		int self = player.getId();
		for (long key : cells) {
			data[i++] = (byte)(BlockPos.getX(key) - origin.getX());
			data[i++] = (byte)(BlockPos.getY(key) - origin.getY());
			data[i++] = (byte)(BlockPos.getZ(key) - origin.getZ());
			data[i++] = (byte)Mth.clamp(Math.round(field.density.get(key) / CAP * 255.0F), 1, 255);
			int soot = Math.round(Mth.clamp(field.soot.get(key), 0.0F, 1.0F) * 127.0F);
			data[i++] = (byte)(soot << 1 | (field.owner.get(key) == self ? SmokeNet.Field.YOURS : 0));
			data[i++] = (byte)((smog(field.owner.get(key)) ? SmokeNet.Field.SMOG : 0) | (field.frozen.containsKey(key) ? SmokeNet.Field.FROZEN : 0));
		}
		SmokeNet.send(player, new SmokeNet.Field(origin.asLong(), data));
	}

	static void forget(ServerPlayer player) {
		SENT.remove(player.getUUID());
	}

	// ---- Emberborn flashover (Track A) ----

	/**
	 * (0.14.0) How thick {@code owner}'s (an entity id) smoke is in the block {@code key} ({@link BlockPos#asLong}): 0
	 * when there's none or it's someone else's. An Emberborn's flame sets their own smoke alight (power.ember.EmberFlashover).
	 */
	public static float ownedDensity(Level level, long key, int owner) {
		Field field = FIELDS.get(level.dimension());
		if (field == null || owner == 0 || field.owner.get(key) != owner) {
			return 0.0F;
		}
		return field.density.get(key);
	}

	/** (0.14.0) Burns the smoke in the block {@code key} away (a flashover): returns how much there was. */
	public static float burnAway(Level level, long key) {
		Field field = FIELDS.get(level.dimension());
		if (field == null) {
			return 0.0F;
		}
		float was = field.density.remove(key);
		field.owner.remove(key);
		field.soot.remove(key);
		return was;
	}

	/**
	 * (0.14.0) Like {@link #puff}, but at least {@code leastSoot} sooty (0-1): an Emberborn's flame leaves sooty smoke,
	 * and a flashover's ash goes up black. With no {@code owner}, {@code amount} is taken as it is.
	 */
	public static void puffSooty(ServerLevel level, Vec3 at, float amount, @org.jspecify.annotations.Nullable Entity owner, float leastSoot) {
		float soot = leastSoot;
		if (owner instanceof ServerPlayer player) {
			amount *= SmokeHeat.boost(player) * MOVE_SMOKE;
			soot = Math.max(soot, SmokeHeat.soot(player));
			if (com.jaymospowers.core.Fate.isCorrupted(player)) {
				soot = Math.max(soot, SMOG_SOOT);
			}
		}
		add(level, at, amount, owner, Math.min(1.0F, soot), true);
	}
}
