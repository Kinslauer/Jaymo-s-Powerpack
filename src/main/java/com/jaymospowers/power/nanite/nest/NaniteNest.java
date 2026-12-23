package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The nest wild nanites raise where they fell (Andy's nanite mob pick s6, 2026-12-22): no biome, just a crater. Every fallen
 * star that carries wild nanites ({@link com.jaymospowers.power.nanite.wild.WildNanites#fallen}) gets one. It mirrors the
 * symbiotes' hive ({@code WebHive}), in cubes.
 * <ul>
 * <li><b>The spire.</b> A {@link NestBlocks#HEART heart} settles on the star, and a slim dark spire ringed with Lattice
 * grows up over it, a block at a time.</li>
 * <li><b>The moss.</b> Bloom Moss creeps over the natural ground round it, one block next to one it already holds, out to a
 * reach that grows with how much it holds ({@link #MASS_PER_RADIUS}), at most {@link #MAX_RADIUS} blocks. Cube Blooms come
 * up on it here and there.</li>
 * <li><b>Its creatures.</b> Lurkers settle on the moss at any hour; at night Shardlings and a Sentry or two come up out of
 * it. The more moss, the more of them. Round an old nest come gentle ones too: Tumblers by day, Glimmers by night.</li>
 * <li><b>Killing it.</b> Nothing mines the heart. Cold does it: powder snow against its open sides, or ice or snow on all
 * four ({@link #coldness}), kept there for {@link #FREEZE_STEPS} seconds while its creatures come to stop you. Then the
 * heart breaks (leaving a Swarm Heart and what else it was made of, and the star under it), the cold runs out through the nest and freezes its
 * creatures, the spire falls in from the top and the moss goes back to the ground it grew on.</li>
 * </ul>
 * It grows, and breeds, only with a player near; nothing of it is looked at on land that isn't loaded.
 */
public final class NaniteNest {
	// ---- tuning ----
	/** The spire over the heart: at least this tall, and up to this much more (blocks). */
	static final int SPIRE_LEAST = 9, SPIRE_MORE = 4;
	/** The moss's reach: starts at this, grows a block per this many blocks it holds, never past the most (blocks). */
	static final int BASE_RADIUS = 4, MASS_PER_RADIUS = 12;
	public static final int MAX_RADIUS = 28;
	/** It spreads this often (ticks): one try, plus one per this many blocks it holds, up to the most. The spire grows a block each time too. */
	static final int SPREAD_EVERY = 60, MASS_PER_TRY = 40, MAX_TRIES = 6;
	/** A Cube Bloom comes up on moss it already holds, one try in this many, never this near another (blocks). */
	static final int BLOOM_ONE_IN = 4, BLOOM_APART = 3;
	/** A nest grows and breeds only with a player this near (blocks). */
	static final double PLAYERS_NEAR = 96.0;
	/** One of its creatures comes up this often (ticks). */
	static final int BREED_EVERY = 400;
	/** One more of each kind for this much moss, and the most of each. */
	static final int MASS_PER_LURKER = 60, MASS_PER_SHARDLING = 80, MASS_PER_SENTRY = 200;
	static final int MOST_LURKERS = 4, MOST_SHARDLINGS = 3, MOST_SENTRIES = 2;
	/**
	 * An old nest: this much moss. Its moss brings gentle creatures out too, Tumblers by day and Glimmers by night, up to so
	 * many round it (a tamed Tumbler isn't counted). They're no part of the nest: they don't fight for it, and its death leaves
	 * them be.
	 */
	static final int OLD = 90, MOST_TUMBLERS = 2, MOST_GLIMMERS = 6, FLOCK = 3;
	/** Nothing comes up nearer than this to a player (blocks). */
	static final double UNSEEN = 12.0;
	/** Its creatures wander this far past the moss at most (blocks). */
	static final int LEASH = 12;
	/** The heart is felt this often (ticks); this much cold on it ({@link #coldness}) freezes it a step, less thaws it one. */
	static final int COLD_EVERY = 20;
	public static final int COLD_NEEDED = 4, FREEZE_STEPS = 8;
	/** While it's freezing, its Shardlings come for whoever's this near it (blocks). */
	static final double DEFENDS = 24.0;
	/** Dying, a layer of the spire or this many columns of moss go this often (ticks); how far below and above the heart it looks. */
	static final int DIE_EVERY = 4, DIE_COLUMNS = 32, DIE_BELOW = 16, DIE_ABOVE = 24;

	/**
	 * One nest: its heart, the moss it holds, how tall its spire is and will be, how far it's frozen (steps), and how far
	 * its dying has got (-1: alive).
	 */
	public record Nest(BlockPos heart, int mass, int height, int tall, int frost, int dying) {
		static final Codec<Nest> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("heart").forGetter(Nest::heart),
			Codec.INT.fieldOf("mass").forGetter(Nest::mass),
			Codec.INT.fieldOf("height").forGetter(Nest::height),
			Codec.INT.fieldOf("tall").forGetter(Nest::tall),
			Codec.INT.optionalFieldOf("frost", 0).forGetter(Nest::frost),
			Codec.INT.optionalFieldOf("dying", -1).forGetter(Nest::dying)
		).apply(i, Nest::new));

		static String key(final BlockPos heart) {
			return Long.toString(heart.asLong());
		}

		Nest grown(final int mass, final int height) {
			return new Nest(this.heart, mass, height, this.tall, this.frost, this.dying);
		}

		Nest frost(final int frost) {
			return new Nest(this.heart, this.mass, this.height, this.tall, frost, this.dying);
		}

		Nest dying(final int dying) {
			return new Nest(this.heart, this.mass, this.height, this.tall, this.frost, dying);
		}
	}

	/** On a world: every nest in it, by its heart. */
	public static final AttachmentType<Map<String, Nest>> NESTS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nests"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Nest.CODEC).xmap(HashMap::new, map -> map))
	);
	/** On a creature: the heart of the nest it came up out of. */
	public static final AttachmentType<Long> NEST_OF = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nest_of"),
		builder -> builder.persistent(Codec.LONG)
	);

	private NaniteNest() {
	}

	public static void init() {
		NestBlocks.init();
		NestMobs.init();
		ServerTickEvents.END_SERVER_TICK.register(NaniteNest::tick);
	}

	// ---------------------------------------------------------------- taking root

	/** A nest takes root on the star at {@code star} (the fallen star's place in its crater; or the debug command, any ground). */
	public static boolean seed(final ServerLevel level, final BlockPos star) {
		final BlockPos heart = star.above().immutable();
		if (level.dimension() != Level.OVERWORLD || !clear(level, heart)) {
			return false;
		}
		level.setBlock(heart, NestBlocks.HEART.defaultBlockState(), Block.UPDATE_ALL);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			// (its four sides open, for whoever brings the cold)
			final BlockPos open = heart.relative(side);
			if (natural(level.getBlockState(open))) {
				level.removeBlock(open, false);
			}
		}
		for (int x = -1; x <= 1; x += 2) {
			for (int z = -1; z <= 1; z += 2) {
				if (clear(level, heart.offset(x, 0, z))) {
					level.setBlock(heart.offset(x, 0, z), Blocks.DEEPSLATE_TILES.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		// and the crater floor round the star already its own
		int mass = 0;
		for (BlockPos p : BlockPos.betweenClosed(star.offset(-2, -1, -2), star.offset(2, 0, 2))) {
			if (!p.equals(star) && natural(level.getBlockState(p)) && !level.getBlockState(p.above()).isSolid()) {
				level.setBlock(p, NestBlocks.BLOOM_MOSS.defaultBlockState(), Block.UPDATE_ALL);
				mass++;
			}
		}
		final Nest nest = new Nest(heart, mass, 0, SPIRE_LEAST + level.getRandom().nextInt(SPIRE_MORE + 1), 0, -1);
		put(level, nest);
		final Vec3 at = Vec3.atCenterOf(heart);
		level.sendParticles(new DustParticleOptions(NaniteMobs.AMETHYST, 1.2F), at.x, at.y, at.z, 40, 1.0, 0.8, 1.0, 0.05);
		level.playSound(null, at.x, at.y, at.z, NanoSounds.LATTICE_CHARGE, SoundSource.HOSTILE, 2.0F, 0.7F);
		NaniteBody.event("a nanite nest took root at {}", heart.toShortString());
		return true;
	}

	/** May the nest build here (air, or something soft, or the land's own ground)? */
	private static boolean clear(final ServerLevel level, final BlockPos pos) {
		final BlockState state = level.getBlockState(pos);
		return state.isAir() || state.canBeReplaced() || state.is(BlockTags.LEAVES) || natural(state);
	}

	/** Ground the moss can take: earth, sand, gravel and the land's own stone (and a crater's), nothing anyone built or tilled. */
	static boolean natural(final BlockState state) {
		return !state.is(NestBlocks.BLOOM_MOSS) && !state.is(Blocks.FARMLAND)
			&& (state.is(BlockTags.DIRT) || state.is(BlockTags.GRASS_BLOCKS) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND)
				|| state.is(Blocks.GRAVEL) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.BASALT) || state.is(Blocks.MAGMA_BLOCK));
	}

	// ---------------------------------------------------------------- living

	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % DIE_EVERY != 0) {
			return;
		}
		final ServerLevel level = server.overworld();
		final Map<String, Nest> all = level.getAttached(NESTS);
		if (all == null || all.isEmpty()) {
			return;
		}
		final int now = server.getTickCount();
		for (Nest nest : new ArrayList<>(all.values())) {
			if (nest.dying() >= 0) {
				die(level, nest);
			} else if (now % COLD_EVERY == 0) {
				live(level, nest, now % SPREAD_EVERY == 0, now % BREED_EVERY == 0);
			}
		}
	}

	/** One look over a living nest, every {@link #COLD_EVERY} ticks: its heart, then (with a player near) its growing and breeding. */
	static void live(final ServerLevel level, final Nest nest, final boolean spread, final boolean breed) {
		final BlockPos heart = nest.heart();
		if (!Loaded.made(level, heart)) {
			return;
		}
		if (!level.getBlockState(heart).is(NestBlocks.HEART)) {
			// (its heart gone some other way: a creative player, a command) it dies all the same
			put(level, nest.dying(0));
			return;
		}
		final Nest felt = feel(level, nest);
		if (felt.dying() >= 0 || !spread && !breed
			|| level.getNearestPlayer(heart.getX() + 0.5, heart.getY() + 0.5, heart.getZ() + 0.5, PLAYERS_NEAR, false) == null) {
			return;
		}
		// (a freezing heart does nothing but hold on)
		final Nest grown = spread && felt.frost() == 0 ? grow(level, felt) : felt;
		if (breed) {
			breed(level, grown);
			gentle(level, grown);
		}
	}

	/** The spire a block taller, till it's done, and a few tries at taking more ground. */
	public static Nest grow(final ServerLevel level, final Nest nest) {
		final int height = nest.height() < nest.tall() ? raise(level, nest) : nest.height();
		final int mass = nest.mass() + spread(level, nest, Math.min(MAX_TRIES, 1 + nest.mass() / MASS_PER_TRY));
		if (mass == nest.mass() && height == nest.height()) {
			return nest;
		}
		final Nest grown = nest.grown(mass, height);
		put(level, grown);
		return grown;
	}

	/** Its reach now (blocks). It never shrinks, so all its moss is always inside it. */
	public static int radius(final Nest nest) {
		return Math.min(MAX_RADIUS, BASE_RADIUS + nest.mass() / MASS_PER_RADIUS);
	}

	/** The spire a layer taller: its new height. */
	private static int raise(final ServerLevel level, final Nest nest) {
		final int y = nest.height() + 1;
		final BlockPos middle = nest.heart().above(y);
		final BlockState tiles = Blocks.DEEPSLATE_TILES.defaultBlockState(), lattice = NestBlocks.LATTICE.defaultBlockState();
		final boolean top = y == nest.tall();
		build(level, middle, top || y % 4 == 3 ? lattice : tiles);
		// a cap over the heart, then a ring of Lattice every few blocks
		final boolean cap = y == 1, ring = y > 2 && y % 4 == 2 && y < nest.tall() - 1;
		if (cap || ring) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					if ((x != 0 || z != 0) && (cap || x == 0 || z == 0 || level.getRandom().nextBoolean())) {
						build(level, middle.offset(x, 0, z), cap ? tiles : lattice);
					}
				}
			}
		}
		level.sendParticles(new DustParticleOptions(NaniteMobs.AMETHYST, 1.0F), middle.getX() + 0.5, middle.getY() + 0.5, middle.getZ() + 0.5, 10, 0.5, 0.4, 0.5, 0.02);
		level.playSound(null, middle, NanoSounds.GATHER, SoundSource.HOSTILE, 0.8F, 0.8F + 0.05F * y);
		return y;
	}

	private static void build(final ServerLevel level, final BlockPos pos, final BlockState state) {
		if (clear(level, pos)) {
			level.setBlock(pos, state, Block.UPDATE_ALL);
		}
	}

	/** {@code tries} tries at the ground's top within reach, next to moss it holds; how many blocks it took. */
	static int spread(final ServerLevel level, final Nest nest, final int tries) {
		final RandomSource random = level.getRandom();
		final BlockPos heart = nest.heart();
		final int r = radius(nest);
		int took = 0;
		for (int i = 0; i < tries; i++) {
			final int dx = random.nextInt(r * 2 + 1) - r, dz = random.nextInt(r * 2 + 1) - r;
			final int x = heart.getX() + dx, z = heart.getZ() + dz;
			if (dx * dx + dz * dz > r * r || !Loaded.made(level, x - 1, z - 1, x + 1, z + 1)) {
				continue;
			}
			BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
			if (!level.getFluidState(ground).isEmpty()) {
				continue;
			}
			for (int k = 0; k < 2 && level.getBlockState(ground).canBeReplaced(); k++) {
				ground = ground.below();
			}
			final BlockState there = level.getBlockState(ground), above = level.getBlockState(ground.above());
			if (there.is(NestBlocks.BLOOM_MOSS)) {
				if (above.isAir() && random.nextInt(BLOOM_ONE_IN) == 0 && !bloomNear(level, ground.above())) {
					level.setBlock(ground.above(), NestBlocks.CUBE_BLOOM.defaultBlockState(), Block.UPDATE_ALL);
				}
				continue;
			}
			if (!natural(there) || !level.getFluidState(ground.above()).isEmpty() || !touches(level, ground)) {
				continue;
			}
			level.setBlock(ground, NestBlocks.BLOOM_MOSS.defaultBlockState(), Block.UPDATE_ALL);
			if (!above.isAir() && above.canBeReplaced()) {
				level.removeBlock(ground.above(), false);
			}
			level.sendParticles(new DustParticleOptions(random.nextBoolean() ? NaniteMobs.AMETHYST : NaniteMobs.BLACK, 1.0F), x + 0.5, ground.getY() + 1.05, z + 0.5,
				6, 0.3, 0.05, 0.3, 0.0);
			took++;
		}
		return took;
	}

	/** Moss (or the heart's own floor) beside {@code pos}, a block up or down. */
	private static boolean touches(final ServerLevel level, final BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
			if (level.getBlockState(p).is(NestBlocks.BLOOM_MOSS)) {
				return true;
			}
		}
		return false;
	}

	private static boolean bloomNear(final ServerLevel level, final BlockPos pos) {
		if (!Loaded.made(level, pos.getX() - BLOOM_APART, pos.getZ() - BLOOM_APART, pos.getX() + BLOOM_APART, pos.getZ() + BLOOM_APART)) {
			return true;
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-BLOOM_APART, -1, -BLOOM_APART), pos.offset(BLOOM_APART, 1, BLOOM_APART))) {
			if (level.getBlockState(p).is(NestBlocks.CUBE_BLOOM)) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- its creatures

	/** The creatures of the nest at {@code heart} that are about. */
	public static List<Mob> creatures(final ServerLevel level, final Nest nest) {
		final long key = nest.heart().asLong();
		return level.getEntitiesOfClass(Mob.class, new AABB(nest.heart()).inflate(radius(nest) + LEASH + 12.0),
			mob -> mob.isAlive() && NestMobs.is(mob) && mob.getAttachedOrElse(NEST_OF, Long.MIN_VALUE) == key);
	}

	/** Up out of the moss: whichever kind it's short of (Lurkers at any hour, the rest at night). */
	static void breed(final ServerLevel level, final Nest nest) {
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return;
		}
		int lurkers = 0, shardlings = 0, sentries = 0;
		for (Mob mob : creatures(level, nest)) {
			if (mob instanceof Lurker) {
				lurkers++;
			} else if (mob instanceof Shardling) {
				shardlings++;
			} else {
				sentries++;
			}
		}
		final List<EntityType<? extends Mob>> wanted = new ArrayList<>();
		if (lurkers < Math.min(MOST_LURKERS, 1 + nest.mass() / MASS_PER_LURKER)) {
			wanted.add(NestMobs.LURKER);
		}
		if (level.isDarkOutside()) {
			if (shardlings < Math.min(MOST_SHARDLINGS, 1 + nest.mass() / MASS_PER_SHARDLING)) {
				wanted.add(NestMobs.SHARDLING);
			}
			if (sentries < Math.min(MOST_SENTRIES, 1 + nest.mass() / MASS_PER_SENTRY)) {
				wanted.add(NestMobs.SENTRY);
			}
		}
		if (!wanted.isEmpty()) {
			comeUp(level, nest, wanted.get(level.getRandom().nextInt(wanted.size())));
		}
	}

	/** Round an old nest: a Tumbler out of the moss by day, a few Glimmers over it by night, till there are enough. */
	public static void gentle(final ServerLevel level, final Nest nest) {
		if (nest.mass() < OLD) {
			return;
		}
		final AABB round = new AABB(nest.heart()).inflate(radius(nest) + LEASH + 12.0);
		if (level.isDarkOutside()) {
			final int about = level.getEntitiesOfClass(Glimmer.class, round, Mob::isAlive).size();
			for (int i = about; i < Math.min(MOST_GLIMMERS, about + FLOCK); i++) {
				comeUp(level, nest, NestMobs.GLIMMER, false);
			}
		} else if (level.getEntitiesOfClass(Tumbler.class, round, mob -> mob.isAlive() && !mob.isTame()).size() < MOST_TUMBLERS) {
			comeUp(level, nest, NestMobs.TUMBLER, false);
		}
	}

	/** One of the nest's own creatures comes up: it guards the moss, and stays by it. */
	public static @Nullable Mob comeUp(final ServerLevel level, final Nest nest, final EntityType<? extends Mob> type) {
		return comeUp(level, nest, type, true);
	}

	/** One of {@code type} comes up somewhere on the moss, if there's a clear spot out of players' way. */
	private static @Nullable Mob comeUp(final ServerLevel level, final Nest nest, final EntityType<? extends Mob> type, final boolean its) {
		final RandomSource random = level.getRandom();
		final BlockPos heart = nest.heart();
		final int r = radius(nest);
		for (int i = 0; i < 12; i++) {
			final int x = heart.getX() + random.nextInt(r * 2 + 1) - r, z = heart.getZ() + random.nextInt(r * 2 + 1) - r;
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
			if (!level.getBlockState(at.below()).is(NestBlocks.BLOOM_MOSS) || !level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()
				|| level.getNearestPlayer(x + 0.5, at.getY() + 0.5, z + 0.5, UNSEEN, false) != null) {
				continue;
			}
			final Mob mob = type.create(level, EntitySpawnReason.EVENT);
			if (mob == null) {
				return null;
			}
			mob.snapTo(x + 0.5, at.getY(), z + 0.5, random.nextFloat() * 360.0F, 0.0F);
			if (!level.noCollision(mob)) {
				continue;
			}
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			if (its) {
				mob.setAttached(NEST_OF, heart.asLong());
			}
			if (!(mob instanceof Glimmer)) { // (a Tumbler keeps to these parts till it's tamed)
				mob.setHomeTo(heart, r + LEASH);
			}
			if (!level.addFreshEntity(mob)) {
				return null;
			}
			if (!(mob instanceof Lurker)) { // (nobody sees a Lurker settle)
				level.sendParticles(new DustParticleOptions(NaniteMobs.AMETHYST, 1.0F), x + 0.5, at.getY() + 0.3, z + 0.5, 20, 0.4, 0.3, 0.4, 0.03);
				level.playSound(null, at, NanoSounds.GATHER, SoundSource.HOSTILE, 0.9F, 0.7F);
			}
			return mob;
		}
		return null;
	}

	// ---------------------------------------------------------------- the cold

	/**
	 * How cold the heart's four open sides are: powder snow or blue ice counts two, any other ice or a block of snow one.
	 * {@link #COLD_NEEDED} freezes it: two buckets of powder snow, or ice or snow on every side.
	 */
	public static int coldness(final ServerLevel level, final BlockPos heart) {
		int cold = 0;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			final BlockState state = level.getBlockState(heart.relative(side));
			if (state.is(Blocks.POWDER_SNOW) || state.is(Blocks.BLUE_ICE)) {
				cold += 2;
			} else if (state.is(BlockTags.ICE) || state.is(Blocks.SNOW_BLOCK)) {
				cold++;
			}
		}
		return cold;
	}

	/** The heart feels the cold on it: a step nearer frozen, or thawing a step. Frozen through, it breaks. */
	public static Nest feel(final ServerLevel level, final Nest nest) {
		final BlockPos heart = nest.heart();
		final int was = nest.frost();
		final int frost = Loaded.made(level, heart.getX() - 1, heart.getZ() - 1, heart.getX() + 1, heart.getZ() + 1)
			&& coldness(level, heart) >= COLD_NEEDED ? was + 1 : Math.max(0, was - 1);
		if (frost == was) {
			return nest;
		}
		final Vec3 at = Vec3.atCenterOf(heart);
		if (frost >= FREEZE_STEPS) {
			return shatter(level, nest);
		}
		final int shows = Math.min(3, (frost * 3 + FREEZE_STEPS - 1) / FREEZE_STEPS);
		final BlockState state = level.getBlockState(heart);
		if (state.getValue(NestHeartBlock.FROST) != shows) {
			level.setBlock(heart, state.setValue(NestHeartBlock.FROST, shows), Block.UPDATE_ALL);
		}
		if (frost > was) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 16, 0.8, 0.6, 0.8, 0.02);
			level.playSound(null, heart, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.HOSTILE, 1.2F, 0.6F + 0.08F * frost);
			if (was == 0) {
				defend(level, nest);
			}
		}
		final Nest next = nest.frost(frost);
		put(level, next);
		return next;
	}

	/** The first touch of cold: the heart cries out, its Lurkers wake and its Shardlings come for whoever's nearest. */
	private static void defend(final ServerLevel level, final Nest nest) {
		final BlockPos heart = nest.heart();
		level.playSound(null, heart, NanoSounds.SENTRY_ALARM, SoundSource.HOSTILE, 2.0F, 0.6F);
		final Player near = level.getNearestPlayer(heart.getX() + 0.5, heart.getY() + 0.5, heart.getZ() + 0.5, DEFENDS, true);
		if (near == null) {
			return;
		}
		for (Mob mob : creatures(level, nest)) {
			if (mob instanceof Lurker lurker) {
				lurker.wakeUp(near);
			} else {
				mob.setTarget(near);
			}
		}
	}

	/** Frozen through: the heart breaks, leaving what it was made of; the cold runs out through all that's its. */
	static Nest shatter(final ServerLevel level, final Nest nest) {
		final BlockPos heart = nest.heart();
		final Vec3 at = Vec3.atCenterOf(heart);
		for (Mob mob : creatures(level, nest)) {
			mob.removeAttached(NEST_OF);
			mob.clearHome();
			NaniteCold.chill(level, mob);
		}
		level.removeBlock(heart, false);
		final RandomSource random = level.getRandom();
		Block.popResource(level, heart, new ItemStack(NanoItems.SWARM_HEART));
		Block.popResource(level, heart, new ItemStack(NanoItems.SEED_NANITES, 6 + random.nextInt(7)));
		Block.popResource(level, heart, new ItemStack(Gadgets.GLOW_NANITES, 2 + random.nextInt(3)));
		Block.popResource(level, heart, new ItemStack(NestBlocks.LATTICE_SEEDLING_ITEM, 1 + random.nextInt(2)));
		Block.popResource(level, heart, new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD, 4 + random.nextInt(5)));
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 80, 1.5, 1.0, 1.5, 0.15);
		level.sendParticles(new DustParticleOptions(NaniteMobs.AMETHYST, 1.4F), at.x, at.y, at.z, 60, 1.0, 0.8, 1.0, 0.1);
		level.playSound(null, heart, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 2.0F, 0.5F);
		level.playSound(null, heart, NanoSounds.POWER_DOWN, SoundSource.HOSTILE, 2.0F, 0.7F);
		final Nest dying = nest.dying(0);
		put(level, dying);
		NaniteBody.event("the nanite nest at {} froze", heart.toShortString());
		return dying;
	}

	// ---------------------------------------------------------------- dying back

	/** A dead nest goes: the spire a layer at a time from the top, then the moss a few columns at a time, wherever it's loaded. */
	public static void die(final ServerLevel level, final Nest nest) {
		final BlockPos heart = nest.heart();
		int step = nest.dying();
		if (step <= nest.height()) {
			if (!Loaded.made(level, heart.getX() - 1, heart.getZ() - 1, heart.getX() + 1, heart.getZ() + 1)) {
				return;
			}
			final int y = nest.height() - step;
			for (BlockPos p : BlockPos.betweenClosed(heart.offset(-1, y, -1), heart.offset(1, y, 1))) {
				final BlockState state = level.getBlockState(p);
				if (state.is(NestBlocks.LATTICE) || state.is(Blocks.DEEPSLATE_TILES)) {
					level.destroyBlock(p, false);
				}
			}
			if (y % 3 == 0) {
				level.playSound(null, heart.above(y), NanoSounds.LATTICE_FADE, SoundSource.BLOCKS, 1.0F, 0.7F);
			}
			put(level, nest.dying(step + 1));
			return;
		}
		final int r = radius(nest), side = r * 2 + 1, first = nest.height() + 1;
		int column = step - first;
		for (int n = 0; n < DIE_COLUMNS && column < side * side; n++, column++) {
			final int x = heart.getX() + column % side - r, z = heart.getZ() + column / side - r;
			if (!Loaded.made(level, x - 1, z - 1, x + 1, z + 1)) {
				break; // (land not loaded yet: it waits, and goes on from here)
			}
			for (int y = heart.getY() - DIE_BELOW; y <= heart.getY() + DIE_ABOVE; y++) {
				final BlockPos p = new BlockPos(x, y, z);
				if (level.getBlockState(p).is(NestBlocks.BLOOM_MOSS)) {
					back(level, p);
				}
			}
		}
		if (column >= side * side) {
			final Map<String, Nest> all = new HashMap<>(level.getAttachedOrElse(NESTS, Map.of()));
			all.remove(Nest.key(heart));
			level.setAttached(NESTS, all);
		} else if (first + column != step) {
			put(level, nest.dying(first + column));
		}
	}

	/** Moss back to the ground it grew on: sand on sand, stone on stone, else grass in the open and dirt under cover. */
	private static void back(final ServerLevel level, final BlockPos pos) {
		if (level.getBlockState(pos.above()).is(NestBlocks.CUBE_BLOOM)) {
			level.removeBlock(pos.above(), false);
		}
		final BlockState below = level.getBlockState(pos.below());
		final boolean ground = below.is(BlockTags.SAND) || below.is(Blocks.GRAVEL) || below.is(BlockTags.BASE_STONE_OVERWORLD);
		level.setBlock(pos, ground ? below : level.canSeeSky(pos.above()) ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getRandom().nextInt(4) == 0) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 2, 0.3, 0.1, 0.3, 0.01);
		}
	}

	private static void put(final ServerLevel level, final Nest nest) {
		final Map<String, Nest> all = new HashMap<>(level.getAttachedOrElse(NESTS, Map.of()));
		all.put(Nest.key(nest.heart()), nest);
		level.setAttached(NESTS, all);
	}

	/** (Kingdoms asks) Has a nest ever taken root in this world? */
	public static boolean known(final ServerLevel level) {
		return level.hasAttached(NESTS);
	}

	/** Is there a living nest's heart within {@code range} blocks of {@code pos}? */
	public static boolean near(final ServerLevel level, final BlockPos pos, final double range) {
		for (Nest nest : level.getAttachedOrElse(NESTS, Map.<String, Nest>of()).values()) {
			if (nest.dying() < 0 && nest.heart().closerThan(pos, range)) {
				return true;
			}
		}
		return false;
	}

	/** The nest whose heart is at {@code heart}, alive or dying, or null. */
	public static @Nullable Nest at(final ServerLevel level, final BlockPos heart) {
		return level.getAttachedOrElse(NESTS, Map.of()).get(Nest.key(heart));
	}
}
