package com.jaymoskingdoms.sailing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.490) What a cannon shot does where it lands: it explodes, and the blast breaks blocks the way TNT's does, by their
 * blast resistance. Whatever's loose (soil, sand, plants, leaves) always goes; anything harder breaks if the blast is
 * still strong enough where it stands, strongest at the middle and weaker toward the edge, so a heavy shell takes
 * stone, brick, timber and players' builds alike, and the heavier shot strip loose soil below on down to the rock.
 * Nothing is broken at the moment of impact: the crater is queued and worked off a little each tick, outward from the
 * middle, only near players, at most {@link #BLOCKS_PER_TICK} blocks a tick for everything shelled at once, the way the
 * flood is spread ({@code Calamities}). Most of what's destroyed drops nothing. Never touched: bedrock and what's as
 * hard as obsidian, anything with a block entity (so chests and their loot survive), and, from a mob's gun, anything at
 * all while mob griefing is off.
 */
public final class Bombardment {
	/** Blocks removed per tick, over all craters; blocks looked at per tick at most; columns waiting at most. */
	static final int BLOCKS_PER_TICK = 80, LOOKS_PER_TICK = 400, MOST_PENDING = 5000;
	/** A crater with no player within this far (blocks) waits; it's dropped after waiting this long (ticks). */
	static final double NEAR = 128.0;
	static final int MOST_WAIT = 200;
	/** A crater's deep stripping goes this far below its floor through loose soil, to the stone, and over this share of its radius. */
	static final int STRIP_DEEP = 10;
	static final double STRIP_SHARE = 0.7;
	/** Nothing this tough (explosion resistance, like obsidian's) breaks. */
	public static final float TOUGHEST = 1200.0F;
	/** At a crater's edge its blast keeps this share of its strength; each block's blast is jittered by this share either way. */
	static final float EDGE_STRENGTH = 0.35F, JITTER = 0.2F;
	/** The share of broken blocks that fling up dust, and the number of blocks between thuds. */
	static final float DUST = 0.12F;
	static final int THUD_EVERY = 25;

	/** How much a crater takes. */
	public enum Strip {
		/** Only loose soil, sand, gravel, snow, plants and leaves (chain and grape: they tear, they don't explode). */
		SOFT,
		/** An explosion: anything whose blast resistance its blast still beats where it stands. */
		STRUCTURES,
		/** The same, for the heavy shot and shells (kept apart for their names in {@code ShotKind}). */
		MASONRY,
		/** Only timber: logs, planks and wooden doors, fences, stairs and slabs (the stone ball: nothing else, not even loose ground). */
		TIMBER,
		/** Breaks nothing: where it lands it sets fires (the fire ball). */
		FIRE
	}

	/** A fire ball lights each free spot within its radius with this chance, at most {@link #MOST_FIRES} of them. */
	static final float FIRE_CHANCE = 0.4F;
	static final int MOST_FIRES = 10;
	/** A shell leaves at most this many fires on the outer ring of its crater (0.7 to 1.05 of its radius out), tried this many times. */
	static final int MOST_EMBERS = 4, EMBER_TRIES = 24;
	static final double EMBER_INNER = 0.7, EMBER_OUTER = 1.05;
	/**
	 * Water soaks up a blast: a crater set off under water reaches only this share as far, and breaks at most
	 * {@link #UNDERWATER_MOST} blocks. A ship struck under her waterline loses each plank past the first only with this
	 * chance ({@link ShipShot}). Vanilla explosions under water are left as they are: they break nothing (Andy, 2026-11-30).
	 */
	public static final float UNDERWATER_REACH = 0.6F;
	public static final int UNDERWATER_MOST = 40;
	/**
	 * A shell throws this many real blocks out of its crater (the rest are broken as ever), each one taken from the top of
	 * a column as it's dug, with this chance, nearest the middle first.
	 */
	static final int THROWN = 6;
	static final float THROW_CHANCE = 0.2F;
	/** A thrown block's speed (blocks a tick): heavy stone low and short, wood, soil and the like higher; this much either way. */
	static final double HEAVY_OUT = 0.38, HEAVY_UP = 0.38, LIGHT_OUT = 0.34, LIGHT_UP = 0.7, THROW_JITTER = 0.08;
	/** At least this blast resistance makes a block heavy (stone and cobble are 6, dirt and wood 0.5 to 3). */
	static final float HEAVY = 3.5F;
	/** Kinetic wall-breach parameters: entry spall speed, exit blast cone speed, vertical lift, spread, and max flying debris per breach. */
	static final double BREACH_ENTRY_SPEED = 0.34, BREACH_EXIT_SPEED = 0.72, BREACH_UP = 0.24, BREACH_SPREAD = 0.28;
	static final int BREACH_EXIT_DEBRIS = 4;
	/** Starting kinetic penetration energy for each solid shot kind (0 = explosive/non-penetrating). */
	public static float kineticEnergy(@org.jspecify.annotations.Nullable ShotKind kind) {
		if (kind == null) {
			return 18.0F;
		}
		return switch (kind) {
			case ROUND -> 20.0F;
			case HEAVY -> 36.0F;
			case STONE -> 14.0F;
			default -> 0.0F;
		};
	}

	/**
	 * A crater's shape: its radius, how far it goes down and up (blocks), its blast strength at the middle (the blast
	 * resistance it beats there: stone and cobble are 6, TNT's own blast is about 4 near the middle), what it takes, how
	 * many blocks it destroys per one that drops its items, and whether it strips the soil below its floor on down to the stone.
	 */
	public record Crater(double radius, int down, int up, float reach, Strip strip, int dropEvery, boolean stripDown) {
	}

	/** A field cannon's ball: a small blast, about a TNT's. */
	public static final Crater FIELD = new Crater(2.6, 2, 2, 6.5F, Strip.STRUCTURES, 16, false);

	private static final class Job {
		final ServerLevel level;
		final BlockPos centre;
		final Crater crater;
		final List<int[]> columns;
		int column, y = Integer.MIN_VALUE, wait, removed;
		/** What held round it before it was blasted, so what it undercuts comes down after ({@link com.jaymoskingdoms.fight.blasts.Collapse}). */
		com.jaymoskingdoms.fight.blasts.Collapse.@org.jspecify.annotations.Nullable Look look;
		/** (0.7.490) this column kept a solid block inside the crater below the centre, so nothing under it is stripped. */
		boolean kept;
		/** The most blocks it may break (under water, {@link #UNDERWATER_MOST}); whether a shell's embers are set once it's dug. */
		int most = Integer.MAX_VALUE;
		boolean embers;
		/** How many more real blocks a shell's crater throws ({@link #THROWN}). */
		int throwsLeft;
		/** (siege-wall-wear) a siege engine's shot (its entity id): built blocks crack before they break ({@link WallWear}); 0: they just break. */
		int shot;

		Job(ServerLevel level, BlockPos centre, Crater crater, List<int[]> columns) {
			this.level = level;
			this.centre = centre;
			this.crater = crater;
			this.columns = columns;
		}
	}

	private static final ArrayDeque<Job> JOBS = new ArrayDeque<>();
	private static int pending;

	private Bombardment() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			tick();
			WallWear.tick(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			pending = 0;
			WallWear.clear();
		});
	}

	/** Loose ground and growth ({@link #soft}): where a solid ball bores in at most {@link #boreDepth} blocks. */
	public static boolean looseGround(Level level, BlockPos pos, BlockState state) {
		return soft(level, pos, state);
	}

	/** How many blocks of loose ground a solid ball bores through when it lands: 1 to 4, at random (Andy 2026-12-16: "up to 4 blocks, randomly"). */
	public static int boreDepth(net.minecraft.util.RandomSource random) {
		return 1 + random.nextInt(4);
	}

	/**
	 * Kinetic cannonball wall-breach: punches through {@code struck} along {@code travelDir} if {@code energy} beats
	 * the block's resistance, throwing tumbling {@link com.jaymoskingdoms.fight.blasts.ThrownBlock} debris back off the entry face
	 * and blasting a fast directional cone of debris out the far side of the wall when the ball exits into open air.
	 * Writes leftover kinetic energy to {@code remainingOut[0]} (> 0 means the ball penetrated and keeps flying).
	 */
	public static boolean breach(ServerLevel level, BlockPos struck, Vec3 travelDir, float energy, Entity by, boolean heavy, boolean timberOnly,
		boolean bore, float[] remainingOut) {
		return breach(level, struck, travelDir, energy, by, heavy, timberOnly, bore, remainingOut, 0);
	}

	/**
	 * As above; {@code shot}: a siege engine's shot (its entity id), so a built block it strikes only cracks until it has
	 * been hit enough ({@link WallWear}). A crack stops the ball. 0: as before.
	 */
	public static boolean breach(ServerLevel level, BlockPos struck, Vec3 travelDir, float energy, Entity by, boolean heavy, boolean timberOnly,
		boolean bore, float[] remainingOut, int shot) {
		remainingOut[0] = 0.0F;
		if (energy <= 0.0F || !(by instanceof Player) && !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return false;
		}
		if (!com.jaymoskingdoms.Loaded.made(level, struck)) {
			return false;
		}
		BlockState state = level.getBlockState(struck);
		if (state.isAir() || state.getBlock() instanceof LiquidBlock || !allowed(level, struck, state)) {
			return false;
		}
		// (loose ground and growth: a ball bores in only as deep as its shot's {@link #boreDepth} lets it, then scuffs the ground)
		boolean loose = soft(level, struck, state);
		if (loose ? !bore : timberOnly && !timber(state)) {
			return false;
		}
		float res = state.getBlock().getExplosionResistance();
		float hard = Math.max(0.2F, state.getDestroySpeed(level, struck));
		float cost = loose ? 1.5F : Math.max(2.5F, res * 1.35F + hard * 0.8F);
		Vec3 dir = travelDir.lengthSqr() > 1.0E-4 ? travelDir.normalize() : new Vec3(1.0, 0.0, 0.0);
		// entry-face spall particles even if the block stops the ball
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
			struck.getX() + 0.5 - dir.x * 0.45, struck.getY() + 0.5 - dir.y * 0.45, struck.getZ() + 0.5 - dir.z * 0.45,
			10, 0.25, 0.25, 0.25, 0.16);
		if (energy < cost) {
			return false;
		}
		if (shot != 0 && !loose && !WallWear.hit(level, struck, state, shot)) {
			// (siege-wall-wear) the wall only cracks this time
			level.playSound(null, struck, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.2F, 0.6F + level.getRandom().nextFloat() * 0.2F);
			return false;
		}
		var look = com.jaymoskingdoms.fight.blasts.Collapse.before(level, Vec3.atCenterOf(struck), heavy ? 2.5 : 1.8);
		// check whether the block immediately ahead along travelDir is open air (meaning this is the exit face of a wall)
		BlockPos ahead = BlockPos.containing(struck.getX() + 0.5 + dir.x * 1.15, struck.getY() + 0.5 + dir.y * 1.15, struck.getZ() + 0.5 + dir.z * 1.15);
		boolean exiting = level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty();
		// break the core block and scatter debris on entry or exit side
		breachBlock(level, struck, state, dir, exiting, true);
		float left = energy - cost;
		// widen the hole on the exit face (or for heavy shot) and throw bilateral debris chunks
		int thrown = 1;
		int maxThrown = heavy ? BREACH_EXIT_DEBRIS + 1 : BREACH_EXIT_DEBRIS;
		BlockPos[] ring = {struck.above(), struck.below(), struck.north(), struck.south(), struck.east(), struck.west()};
		for (BlockPos npos : ring) {
			if (left < 2.0F || !com.jaymoskingdoms.Loaded.made(level, npos)) {
				continue;
			}
			BlockState nstate = level.getBlockState(npos);
			if (nstate.isAir() || nstate.getBlock() instanceof LiquidBlock || !allowed(level, npos, nstate)) {
				continue;
			}
			if (timberOnly && !timber(nstate) && !soft(level, npos, nstate)) {
				continue;
			}
			float ncost = soft(level, npos, nstate) ? 1.2F : Math.max(2.0F, nstate.getBlock().getExplosionResistance() * 1.1F);
			boolean take = heavy ? left >= ncost * 0.85F : (exiting && left >= ncost && level.getRandom().nextFloat() < 0.65F);
			if (!take || shot != 0 && !soft(level, npos, nstate) && !WallWear.hit(level, npos, nstate, shot)) {
				continue;
			}
			boolean launch = thrown < maxThrown && level.getRandom().nextFloat() < (exiting ? 0.85F : 0.45F);
			// alternate entry-side rebound spall and exit-side forward blast so debris flies off BOTH sides of the wall
			boolean forward = exiting && (thrown % 3 != 0);
			breachBlock(level, npos, nstate, dir, forward, launch);
			if (launch) {
				thrown++;
			}
			left = Math.max(0.0F, left - ncost * 0.35F);
		}
		if (exiting) {
			// exit-side splinter and dust cone
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
				struck.getX() + 0.5 + dir.x * 0.75, struck.getY() + 0.5 + dir.y * 0.75, struck.getZ() + 0.5 + dir.z * 0.75,
				14, 0.35, 0.35, 0.35, 0.22);
		}
		level.playSound(null, struck, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.4F, 0.75F + level.getRandom().nextFloat() * 0.25F);
		com.jaymoskingdoms.fight.blasts.Collapse.after(look);
		remainingOut[0] = left;
		return true;
	}

	/**
	 * (siege-covered-ram) A ram's blow {@code blow} (a number of its own, so each blow counts once) on the block at
	 * {@code pos}, driving along {@code dir}: a built block cracks until it's been struck enough ({@link WallWear}),
	 * wooden doors, gates, trapdoors, fences and loose ground go at once (an iron door cracks like stone). True if it broke. Nothing if the blow is a mob's and
	 * mob griefing is off, or the block is one no shot may break.
	 */
	public static boolean batter(ServerLevel level, BlockPos pos, Vec3 dir, Entity by, int blow) {
		if (!(by instanceof Player) && !level.getGameRules().get(GameRules.MOB_GRIEFING) || !com.jaymoskingdoms.Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || state.getBlock() instanceof LiquidBlock || !allowed(level, pos, state)) {
			return false;
		}
		// (walled-city pick s4) a player's ram (or theirs) on a realm's wall, not at war with it: a crime
		com.jaymoskingdoms.WallCrimes.struck(level, pos, by);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5 - dir.x * 0.5, pos.getY() + 0.5, pos.getZ() + 0.5 - dir.z * 0.5,
			12, 0.3, 0.3, 0.3, 0.15);
		boolean once = soft(level, pos, state) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.FENCE_GATES)
			|| state.is(BlockTags.WOODEN_TRAPDOORS) || state.is(BlockTags.WOODEN_FENCES);
		if (!once && !WallWear.hit(level, pos, state, blow)) {
			return false;
		}
		var look = com.jaymoskingdoms.fight.blasts.Collapse.before(level, Vec3.atCenterOf(pos), 1.8);
		level.playSound(null, pos, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.4F, 0.7F);
		breachBlock(level, pos, state, dir, true, false);
		com.jaymoskingdoms.fight.blasts.Collapse.after(look);
		return true;
	}

	/** Whether a ram's blow would do anything to the block at {@code pos}: a block no shot is barred from. */
	public static boolean batterable(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.isAir() && !(state.getBlock() instanceof LiquidBlock) && allowed(level, pos, state);
	}

	/** Removes one block in a kinetic breach and optionally launches it as a tumbling {@link com.jaymoskingdoms.fight.blasts.ThrownBlock}. */
	private static void breachBlock(ServerLevel level, BlockPos pos, BlockState state, Vec3 dir, boolean forward, boolean launch) {
		WallWear.gone(level, pos);
		com.jaymoskingdoms.Sieges.broken(level, pos, state);
		if (com.jaymoskingdoms.fight.blasts.WardMend.warded(level, pos) && com.jaymoskingdoms.fight.blasts.WardMend.take(level, pos, state)) {
			return;
		}
		BlockState left = state.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : state.getFluidState().createLegacyBlock();
		level.setBlock(pos, left, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		if (launch && state.getFluidState().isEmpty() && !state.is(BlockTags.LEAVES)) {
			double speed = forward ? BREACH_EXIT_SPEED : BREACH_ENTRY_SPEED;
			double sign = forward ? 1.0 : -1.0;
			double vx = dir.x * speed * sign + level.getRandom().triangle(0.0, BREACH_SPREAD);
			double vy = dir.y * speed * sign + BREACH_UP + level.getRandom().triangle(0.0, 0.14);
			double vz = dir.z * speed * sign + level.getRandom().triangle(0.0, BREACH_SPREAD);
			if (com.jaymoskingdoms.fight.blasts.ThrownBlock.launch(level, pos, state, new Vec3(vx, vy, vz), false) != null) {
				return;
			}
		}
		if (level.getRandom().nextFloat() < 0.2F) {
			Block.dropResources(state, level, pos);
		}
	}

	/**
	 * {@code crater} is to be blasted at {@code at}, by {@code by} (whose gun it was). Queued, then worked off over the next
	 * few seconds. Nothing if the shot is a mob's and mob griefing is off, no player is near, or too much is waiting already.
	 */
	public static void crater(ServerLevel level, Vec3 at, Crater crater, Entity by) {
		crater(level, at, crater, by, false);
	}

	/**
	 * As above; {@code shell}: an explosive shell's, so it throws a few real blocks out on arcs as it's dug ({@link #thrown})
	 * and, once it's dug, leaves a few fires burning on its outer ring, only where fire may spread ({@link #embers}). Under
	 * water the crater is smaller ({@link #UNDERWATER_REACH}) and capped, and nothing burns or is thrown.
	 */
	public static void crater(ServerLevel level, Vec3 at, Crater crater, Entity by, boolean shell) {
		crater(level, at, crater, by, shell, 0);
	}

	/**
	 * As above; {@code shot}: a siege engine's shot (its entity id), so the built blocks in the crater only crack until
	 * they've been hit enough, stone longer than timber ({@link WallWear}). 0: they break as before.
	 */
	public static void crater(ServerLevel level, Vec3 at, Crater crater, Entity by, boolean shell, int shot) {
		if (!(by instanceof Player) && !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		if (crater.strip() != Strip.FIRE) {
			// (walled-city pick s1) a shot that lands at the front of a besieged city's wall batters it toward a breach
			com.jaymoskingdoms.CitySieges.struck(level, at, by);
			// (pick s4) a player's shot on a realm's wall or land, not at war with it: a crime
			com.jaymoskingdoms.WallCrimes.struck(level, BlockPos.containing(at), by);
		}
		if (crater.strip() == Strip.FIRE) {
			ignite(level, at, crater.radius());
			return;
		}
		boolean near = false;
		for (ServerPlayer p : level.players()) {
			near |= p.distanceToSqr(at) <= NEAR * NEAR;
		}
		if (!near || pending > MOST_PENDING) {
			return;
		}
		BlockPos centre = BlockPos.containing(at);
		boolean under = underwater(level, centre);
		if (under) {
			crater = new Crater(crater.radius() * UNDERWATER_REACH, (int)Math.round(crater.down() * UNDERWATER_REACH),
				(int)Math.round(crater.up() * UNDERWATER_REACH), crater.reach(), crater.strip(), crater.dropEvery(), crater.stripDown());
		}
		int reach = (int)Math.ceil(crater.radius());
		List<int[]> columns = new ArrayList<>();
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (Math.sqrt(dx * dx + dz * dz) <= crater.radius()) {
					columns.add(new int[] {centre.getX() + dx, centre.getZ() + dz});
				}
			}
		}
		if (columns.isEmpty()) {
			return;
		}
		// outward from the middle, the way a blast spreads
		columns.sort(Comparator.comparingDouble(c -> Math.hypot(c[0] - centre.getX(), c[1] - centre.getZ())));
		Job job = new Job(level, centre, crater, columns);
		if (under) {
			job.most = UNDERWATER_MOST;
		}
		job.embers = shell && !under;
		job.throwsLeft = shell && !under ? THROWN : 0;
		job.shot = shot;
		job.look = com.jaymoskingdoms.fight.blasts.Collapse.before(level, at, crater.radius());
		JOBS.add(job);
		pending += columns.size();
	}

	/**
	 * A fire ball's landing at {@code at}: fires are set on the free spots within {@code radius} that a fire can burn on
	 * (as a flint and steel would), only where the game lets fire spread ({@code fire_spread_radius_around_player}: 0 is
	 * vanilla's no fire tick).
	 */
	private static void ignite(ServerLevel level, Vec3 at, double radius) {
		BlockPos centre = BlockPos.containing(at);
		int reach = (int)Math.ceil(radius);
		int lit = 0;
		for (int dy = -1; dy <= 2 && lit < MOST_FIRES; dy++) {
			for (int dx = -reach; dx <= reach && lit < MOST_FIRES; dx++) {
				for (int dz = -reach; dz <= reach && lit < MOST_FIRES; dz++) {
					BlockPos pos = centre.offset(dx, dy, dz);
					if (dx * dx + dz * dz > radius * radius || level.getRandom().nextFloat() >= FIRE_CHANCE
						|| !com.jaymoskingdoms.Loaded.made(level, pos) || !level.canSpreadFireAround(pos)
						|| !BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)) {
						continue;
					}
					level.setBlock(pos, BaseFireBlock.getState(level, pos), Block.UPDATE_ALL);
					lit++;
				}
			}
		}
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.5, at.z, 20, radius * 0.4, 0.3, radius * 0.4, 0.04);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.2F, 0.8F);
	}

	/** Whether a blast at {@code centre} goes off under water: water in or just over it. */
	public static boolean underwater(Level level, BlockPos centre) {
		return level.getFluidState(centre).is(FluidTags.WATER) || level.getFluidState(centre.above()).is(FluidTags.WATER);
	}

	/**
	 * A shell's embers: at most {@link #MOST_EMBERS} fires on the outer ring of its dug crater, each on the top of whatever is
	 * left there, and only where fire may spread (the same rule as {@link #ignite}).
	 */
	private static void embers(ServerLevel level, BlockPos centre, Crater crater) {
		int lit = 0;
		for (int t = 0; t < EMBER_TRIES && lit < MOST_EMBERS; t++) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			double out = crater.radius() * (EMBER_INNER + level.getRandom().nextDouble() * (EMBER_OUTER - EMBER_INNER));
			int x = centre.getX() + (int)Math.round(Math.cos(angle) * out), z = centre.getZ() + (int)Math.round(Math.sin(angle) * out);
			for (int y = centre.getY() + crater.up(); y >= centre.getY() - crater.down() - 2; y--) {
				BlockPos pos = new BlockPos(x, y, z);
				BlockState state = level.getBlockState(pos);
				if (!state.isAir()) {
					// the first thing it meets coming down: the fire goes on top of it, or not at all
					BlockPos over = pos.above();
					if (com.jaymoskingdoms.Loaded.made(level, over) && level.canSpreadFireAround(over)
						&& BaseFireBlock.canBePlacedAt(level, over, Direction.UP)) {
						level.setBlock(over, BaseFireBlock.getState(level, over), Block.UPDATE_ALL);
						lit++;
					}
					break;
				}
			}
		}
	}

	private static void tick() {
		if (JOBS.isEmpty()) {
			return;
		}
		int budget = BLOCKS_PER_TICK, looks = LOOKS_PER_TICK;
		for (Iterator<Job> it = JOBS.iterator(); it.hasNext() && budget > 0 && looks > 0;) {
			Job job = it.next();
			boolean near = false;
			for (ServerPlayer p : job.level.players()) {
				near |= p.distanceToSqr(job.centre.getX(), job.centre.getY(), job.centre.getZ()) <= NEAR * NEAR;
			}
			if (!near || !com.jaymoskingdoms.Loaded.made(job.level, job.centre)) {
				if (++job.wait > MOST_WAIT) {
					pending -= job.columns.size() - job.column;
					it.remove();
				}
				continue;
			}
			job.wait = 0;
			int before = job.column;
			int[] spent = work(job, budget, looks);
			budget -= spent[0];
			looks -= spent[1];
			pending -= job.column - before;
			if (job.column >= job.columns.size()) {
				it.remove();
				// (blasted: the building over the hole comes down if nothing holds it now)
				if (job.removed > 0) {
					com.jaymoskingdoms.fight.blasts.Collapse.after(job.look);
				}
				if (job.embers) {
					embers(job.level, job.centre, job.crater);
				}
			}
		}
		if (JOBS.isEmpty()) {
			pending = 0;
		}
	}

	/** Works {@code job} until it has removed {@code budget} blocks or looked at {@code looks}; the blocks removed and looked at. */
	private static int[] work(Job job, int budget, int looks) {
		ServerLevel level = job.level;
		Crater c = job.crater;
		int removed = 0, looked = 0;
		int top = job.centre.getY() + c.up();
		int bottom = Math.max(level.getMinY(), job.centre.getY() - c.down() - (c.stripDown() ? STRIP_DEEP : 0));
		while (job.column < job.columns.size() && removed < budget && looked < looks) {
			if (job.removed >= job.most) {
				// (under water: it has broken all the sea lets it)
				job.column = job.columns.size();
				break;
			}
			int[] col = job.columns.get(job.column);
			if (job.y == Integer.MIN_VALUE) {
				job.y = top;
			}
			double flat = Math.hypot(col[0] - job.centre.getX(), col[1] - job.centre.getZ());
			boolean done = false;
			while (job.y >= bottom && removed < budget && looked < looks) {
				BlockPos pos = new BlockPos(col[0], job.y, col[1]);
				job.y--;
				looked++;
				if (!com.jaymoskingdoms.Loaded.made(level, pos)) {
					continue;
				}
				BlockState state = level.getBlockState(pos);
				int dy = pos.getY() - job.centre.getY();
				double span = dy < 0 ? Math.max(1, c.down()) : Math.max(1, c.up());
				double r = flat / c.radius(), v = dy / span;
				if (r * r + v * v <= 1.0) {
					if (breaks(level, pos, state, c, Math.sqrt(r * r + v * v))) {
						if (job.shot != 0 && !soft(level, pos, state) && !WallWear.hit(level, pos, state, job.shot)) {
							// (siege-wall-wear) cracked, not broken: it still stands, and shields what's below it
							if (dy < 0) {
								job.kept = true;
							}
						} else {
							remove(level, pos, state, job, job.removed++);
							removed++;
						}
					} else if (dy < 0 && !state.isAir() && !(state.getBlock() instanceof LiquidBlock)) {
						// (0.7.490) a kept floor or stone below the centre shields what lies under it: no stripping beneath
						job.kept = true;
					}
				} else if (job.kept) {
					done = true;
					break;
				} else if (c.stripDown() && dy < 0 && flat <= c.radius() * STRIP_SHARE) {
					// below the floor: loose soil goes on down to the stone, and there it stops
					if (state.isAir() || state.getBlock() instanceof LiquidBlock) {
						continue;
					}
					if (soft(level, pos, state) && allowed(level, pos, state)) {
						remove(level, pos, state, job, job.removed++);
						removed++;
					} else {
						done = true;
						break;
					}
				}
			}
			if (done || job.y < bottom) {
				job.column++;
				job.y = Integer.MIN_VALUE;
				job.kept = false;
			}
		}
		return new int[] {removed, looked};
	}

	private static void remove(ServerLevel level, BlockPos pos, BlockState state, Job job, int nth) {
		Crater c = job.crater;
		WallWear.gone(level, pos);
		// (am-sieges) a breach in a besieged seat's walls, kept for its masons
		com.jaymoskingdoms.Sieges.broken(level, pos, state);
		if (com.jaymoskingdoms.fight.blasts.WardMend.warded(level, pos) && com.jaymoskingdoms.fight.blasts.WardMend.take(level, pos, state)) {
			// inside a ward the crater mends itself: taken whole (nothing dropped or thrown), to come back
			return;
		}
		if (job.throwsLeft > 0 && throwable(level, pos, state) && level.getRandom().nextFloat() < THROW_CHANCE && thrown(level, pos, state, job)) {
			return;
		}
		if (nth % Math.max(1, c.dropEvery()) == 0) {
			Block.dropResources(state, level, pos);
		}
		BlockState left = state.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : state.getFluidState().createLegacyBlock();
		level.setBlock(pos, left, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		if (level.getRandom().nextFloat() < DUST) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.4, 0.4, 0.4, 0.1);
		}
		if (nth % THUD_EVERY == 0) {
			level.playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.4F);
		}
	}

	/** Whether a shell may throw the block at {@code pos} whole: a full solid block, at the top of what's left (open above). */
	private static boolean throwable(ServerLevel level, BlockPos pos, BlockState state) {
		return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, pos) && !state.is(BlockTags.LEAVES)
			&& level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
	}

	/**
	 * A shell throws the block at {@code pos} out of its crater, whole, on an arc away from the middle: heavy stone low and
	 * short, wood, soil and sand higher. It flies tumbling and lands as a block where there's room, or drops as its item
	 * where there isn't ({@link com.jaymoskingdoms.fight.blasts.ThrownBlock}, the same as every blast's thrown blocks). Nothing mends
	 * the hole it leaves, as nothing mends the rest of the crater: mending is only for the great ultimates, a meteor's
	 * craters (Andy, 2026-11-30). False if too many blocks are in the air already: then it's broken as the rest are.
	 */
	private static boolean thrown(ServerLevel level, BlockPos pos, BlockState state, Job job) {
		boolean heavy = state.getBlock().getExplosionResistance() >= HEAVY;
		double out = (heavy ? HEAVY_OUT : LIGHT_OUT) + level.getRandom().triangle(0.0, THROW_JITTER);
		double up = (heavy ? HEAVY_UP : LIGHT_UP) + level.getRandom().triangle(0.0, THROW_JITTER);
		double dx = pos.getX() - job.centre.getX(), dz = pos.getZ() - job.centre.getZ();
		double flat = Math.hypot(dx, dz);
		double angle = flat < 0.5 ? level.getRandom().nextDouble() * Math.PI * 2.0
			: Math.atan2(dz, dx) + level.getRandom().triangle(0.0, 0.4);
		BlockState left = state.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : state.getFluidState().createLegacyBlock();
		if (com.jaymoskingdoms.fight.blasts.ThrownBlock.launch(level, pos, state, new Vec3(Math.cos(angle) * out, up, Math.sin(angle) * out), false) == null) {
			return false;
		}
		level.setBlock(pos, left, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		job.throwsLeft--;
		return true;
	}

	// ---- what breaks --------------------------------------------------------------------------------------------------

	/**
	 * Whether the crater {@code c} takes the block at {@code pos}, {@code out} of the way from its middle to its edge (0 to
	 * 1): loose ground always, anything else if the blast there (weaker toward the edge, a little random) beats its blast
	 * resistance, the way TNT's does.
	 */
	static boolean breaks(Level level, BlockPos pos, BlockState state, Crater c, double out) {
		if (state.isAir() || state.getBlock() instanceof LiquidBlock || !allowed(level, pos, state)) {
			return false;
		}
		if (c.strip() == Strip.TIMBER) {
			return timber(state) && state.getBlock().getExplosionResistance() <= c.reach();
		}
		if (soft(level, pos, state)) {
			return true;
		}
		if (c.strip() == Strip.SOFT) {
			return false;
		}
		double blast = c.reach() * (1.0 - (1.0 - EDGE_STRENGTH) * Math.min(1.0, out)) * (1.0 + JITTER * (level.getRandom().nextFloat() * 2.0F - 1.0F));
		return state.getBlock().getExplosionResistance() <= blast;
	}

	/** Whatever no shot may break: the unbreakable, the as-tough-as-obsidian, a block entity (a chest keeps its loot). */
	private static boolean allowed(Level level, BlockPos pos, BlockState state) {
		return state.getDestroySpeed(level, pos) >= 0.0F && state.getBlock().getExplosionResistance() < TOUGHEST
			&& !(state.getBlock() instanceof EntityBlock);
	}

	/** Timber: logs, planks and the wooden doors, fences, gates, stairs, slabs and trapdoors (the stone ball takes only these). */
	private static boolean timber(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_FENCES)
			|| state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
			|| state.is(BlockTags.WOODEN_TRAPDOORS);
	}

	/** Loose ground and growth: soil, sand, gravel, snow, plants, leaves. */
	private static boolean soft(Level level, BlockPos pos, BlockState state) {
		return state.is(BlockTags.MINEABLE_WITH_SHOVEL) || state.is(BlockTags.LEAVES) || state.is(BlockTags.REPLACEABLE)
			|| state.is(BlockTags.CROPS) || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS)
			|| state.is(BlockTags.MINEABLE_WITH_HOE) && state.getDestroySpeed(level, pos) <= 1.0F;
	}
}
