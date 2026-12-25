package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.Loaded;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Avalanches and landslides (medieval picks, nd-slides). Snow, or loose earth, breaks from a slope above someone and comes
 * down it, gathering speed: the top of the slope is stripped bare where it let go, and below, everything in its path is
 * swept along and buried under what it carried (snow, or dirt and gravel). Blizzards and quakes set them off
 * ({@link Calamities}, {@link Earthquakes}); mountain roads and villages under the slopes are where it hurts.
 * <p>
 * Kept cheap: one front a few blocks wide worked a row at a time, every block through the shared {@link BlockBudget}.
 * <p>
 * (Andy's Disasterpiece picks, q-mud.) On wet ground (in the rain, in a swamp or jungle, by a river or a lake) a slope of
 * earth lets go as mud instead: slower, longer, thicker where it comes to rest, laying mud, and what it catches is mired.
 */
public final class Avalanches {
	/** It breaks from a slope this much higher than whoever it's for, looked for this far round them, this many tries. */
	static final int ABOVE = 10, LOOK = 48, TRIES = 28;
	/** Its width and length by magnitude (blocks: base plus per magnitude). */
	static final int WIDTH = 5, WIDTH_PER_MAGNITUDE = 2, LENGTH = 26, LENGTH_PER_MAGNITUDE = 12;
	/** The share of its length where it lets go (the rest is where it comes to rest); how deep it strips, how deep it buries
	 * (plus one per two magnitudes). */
	static final float RELEASE = 0.35F;
	static final int STRIP = 2, BURY = 1;
	/** How fast it starts and how fast it gets (blocks a tick, times its {@link Magnitude#speed}). */
	static final double START_SPEED = 0.25, TOP_SPEED = 0.9, GATHER = 0.01;
	/** How hard it sweeps what's in its way, how much it hurts (once a second). */
	static final double SWEEP = 0.25;
	static final float HURT = 2.0F;
	/** How much one that someone brought down hurts each body it catches, once. */
	static final float STRIKE = 5.0F;
	/** Falling stones and snow tumbling at its front for looks (at most a tick). */
	static final int TUMBLE = 2;
	/** At most this many at once. */
	static final int MOST = 3;
	/** A mudslide: its speed and length against a landslide's, the more it buries, how far round its top water wets it, and
	 * how long (ticks) what it catches is mired. */
	static final double MUD_SPEED = 0.7, MUD_LONGER = 1.3;
	static final int MUD_BURY = 1, MUD_WET_REACH = 6, MIRED = 60;

	private static final class Slide {
		final Vec3 top, dir, perp;
		final int width, length, magnitude;
		final boolean snow, mud;
		double front, speed;
		int row = -1, carried;
		long nextHurt;
		/** Who brought it down (none: the weather, or a ball), and whom it passes by. */
		@Nullable ServerPlayer by;
		Predicate<LivingEntity> spared = e -> false;
		/** Whom one someone brought down has struck: each once. */
		final Set<UUID> struck = new HashSet<>();

		Slide(Vec3 top, Vec3 dir, int magnitude, boolean snow, boolean mud) {
			this.top = top;
			this.dir = dir;
			this.perp = new Vec3(-dir.z, 0.0, dir.x);
			this.magnitude = magnitude;
			this.width = WIDTH + WIDTH_PER_MAGNITUDE * magnitude;
			this.length = (int)Math.round((LENGTH + LENGTH_PER_MAGNITUDE * magnitude) * (mud ? MUD_LONGER : 1.0));
			this.snow = snow;
			this.mud = mud;
			this.speed = START_SPEED * Magnitude.speed(magnitude) * (mud ? MUD_SPEED : 1.0);
		}

		double topSpeed() {
			return TOP_SPEED * Magnitude.speed(magnitude) * (mud ? MUD_SPEED : 1.0);
		}

		Vec3 at(double along, double across) {
			return top.add(dir.scale(along)).add(perp.scale(across));
		}
	}

	private static final List<Slide> SLIDES = new ArrayList<>();
	private static int ticks;

	private Avalanches() {
	}

	/** Every slide stops where it is. */
	public static void clear() {
		SLIDES.clear();
	}

	/** Whether {@code pos} is in snowy mountains (where avalanches come). */
	static boolean snowyHills(ServerLevel level, BlockPos pos) {
		return Earthquakes.mountainous(level, pos) && level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel());
	}

	private static boolean snowy(BlockState s) {
		return s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW);
	}

	private static boolean loose(BlockState s) {
		return s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(BlockTags.SAND) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.CLAY) || s.is(Blocks.MUD);
	}

	/** Whether the slope at {@code top} is wet: rained on, in a swamp or jungle, or with a river or lake near. */
	static boolean wet(ServerLevel level, BlockPos top) {
		var biome = level.getBiome(top);
		if (level.isRainingAt(top.above()) || biome.is(net.minecraft.world.level.biome.Biomes.SWAMP)
			|| biome.is(net.minecraft.world.level.biome.Biomes.MANGROVE_SWAMP) || biome.is(net.minecraft.tags.BiomeTags.IS_JUNGLE)
			|| biome.is(net.minecraft.tags.BiomeTags.IS_RIVER)) {
			return true;
		}
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -MUD_WET_REACH; dx <= MUD_WET_REACH; dx += 2) {
			for (int dz = -MUD_WET_REACH; dz <= MUD_WET_REACH; dz += 2) {
				for (int dy = -3; dy <= 1; dy++) {
					p.set(top.getX() + dx, top.getY() + dy, top.getZ() + dz);
					if (level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** A slope above {@code p} lets go, as strong as {@code m} (0: by chance). Whether there was one to. */
	static boolean near(ServerLevel level, ServerPlayer p, int m, RandomSource random) {
		return near(level, p.blockPosition(), m, random);
	}

	/** A slope above {@code p} (a spot, as the Last Bell picks one) lets go. */
	static boolean near(ServerLevel level, BlockPos p, int m, RandomSource random) {
		if (SLIDES.size() >= MOST || !level.getGameRules().get(Disasters.DISASTER_DAMAGE)) {
			return false;
		}
		BlockPos best = null;
		for (int i = 0; i < TRIES; i++) {
			int x = p.getX() + random.nextInt(LOOK * 2 + 1) - LOOK, z = p.getZ() + random.nextInt(LOOK * 2 + 1) - LOOK;
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (y < p.getY() + ABOVE || best != null && y <= best.getY()) {
				continue;
			}
			BlockState surface = level.getBlockState(new BlockPos(x, y - 1, z));
			BlockState onTop = level.getBlockState(new BlockPos(x, y, z));
			if (snowy(surface) || snowy(onTop) || loose(surface)) {
				best = new BlockPos(x, y, z);
			}
		}
		if (best == null) {
			return false;
		}
		Vec3 dir = new Vec3(p.getX() + 0.5 - best.getX(), 0.0, p.getZ() + 0.5 - best.getZ());
		if (dir.lengthSqr() < 4.0) {
			return false;
		}
		if (m <= 0) {
			m = Magnitude.roll(level, random, Magnitude.MINOR);
		}
		m = Magnitude.clamp(m);
		BlockState surface = level.getBlockState(best.below());
		boolean snow = snowy(surface) || snowy(level.getBlockState(best));
		boolean mud = !snow && wet(level, best);
		Slide s = new Slide(Vec3.atBottomCenterOf(best), dir.normalize(), m, snow, mud);
		SLIDES.add(s);
		level.playSound(null, best, snow ? SoundEvents.POWDER_SNOW_BREAK : mud ? SoundEvents.MUD_BREAK : SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 6.0F, 0.4F);
		level.playSound(null, best, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 3.0F, 0.3F);
		Vec3 mid = s.at(s.length / 2.0, 0.0);
		com.jaymoskingdoms.DisasterRelief.struck(level, mid.x, mid.z, s.length, snow ? "avalanche" : "landslide", m);
		return true;
	}

	/** A slope a big ball can bring down: how far it looks (blocks) and how far the ground falls in it at least. */
	private static final int LOOSE_REACH = 14, LOOSE_FALL = 6;

	/**
	 * A great snowball comes down at {@code at}: if that's a snowy slope, the snow there lets go and runs down it, away
	 * from whoever is above. Whether it did.
	 */
	public static boolean loose(ServerLevel level, Vec3 at) {
		if (SLIDES.size() >= MOST || level != level.getServer().overworld() || !level.getGameRules().get(Disasters.DISASTER_DAMAGE)) {
			return false;
		}
		BlockPos top = BlockPos.containing(at);
		int here = height(level, top.getX(), top.getZ());
		if (here == Integer.MIN_VALUE || Math.abs(here - top.getY()) > 3) {
			return false;
		}
		BlockPos surface = new BlockPos(top.getX(), here, top.getZ());
		if (!snowy(level.getBlockState(surface)) && !snowy(level.getBlockState(surface.below()))) {
			return false;
		}
		Vec3 down = downhill(level, at, here);
		if (down == null) {
			return false;
		}
		start(level, new Vec3(at.x, here, at.z), down, Magnitude.MINOR, null, e -> false);
		return true;
	}

	/** How far uphill the snow is broken loose (blocks), and how much higher that must be at least. */
	private static final int UPHILL = 14, UPHILL_RISE = 5;
	/** Where a storm looks for a slope round whoever raised it, and how far down it from them the snow goes. */
	private static final int STORM_LOOK = 9;
	/** The ground round whoever brought it down that it leaves alone (blocks). */
	private static final double PARTED = 2.5;

	/**
	 * {@code by} brings a snowy slope down, {@code strength} strong. {@code above}: the snow uphill of them, down past them;
	 * else snow falling away from them somewhere near, so it runs away from where they stand. It parts round them and passes
	 * {@code spared} by. Whether there was a slope to bring down.
	 */
	public static boolean loosen(ServerPlayer by, boolean above, int strength, Predicate<LivingEntity> spared) {
		ServerLevel level = by.level();
		if (SLIDES.size() >= MOST || level != level.getServer().overworld() || !level.getGameRules().get(Disasters.DISASTER_DAMAGE)) {
			return false;
		}
		int magnitude = Magnitude.clamp(strength);
		Vec3 from = by.position();
		if (above) {
			int here = height(level, Mth.floor(from.x), Mth.floor(from.z));
			if (here == Integer.MIN_VALUE || Math.abs(here - Mth.floor(from.y)) > 3) {
				return false;
			}
			Vec3 up = null;
			int highest = here + UPHILL_RISE - 1;
			for (int i = 0; i < 16; i++) {
				Vec3 dir = way(i);
				int half = height(level, Mth.floor(from.x + dir.x * UPHILL / 2.0), Mth.floor(from.z + dir.z * UPHILL / 2.0));
				int x = Mth.floor(from.x + dir.x * UPHILL), z = Mth.floor(from.z + dir.z * UPHILL), far = height(level, x, z);
				// (a slope all the way up, not a cliff's foot or a dip)
				if (half > here && far > half && far > highest && snowLies(level, x, far, z)) {
					highest = far;
					up = dir;
				}
			}
			if (up != null) {
				Vec3 top = from.add(up.scale(UPHILL));
				start(level, new Vec3(top.x, highest, top.z), up.scale(-1.0), magnitude, by, spared);
				return true;
			}
		}
		// at the crest already, or a storm: from the snow that falls away from them
		Vec3 best = null, down = null;
		int drop = LOOSE_FALL - 1;
		for (int i = above ? 16 : 0; i <= 16; i++) {
			Vec3 at = i == 16 ? from : from.add(way(i).scale(STORM_LOOK));
			int here = height(level, Mth.floor(at.x), Mth.floor(at.z));
			if (here == Integer.MIN_VALUE || Math.abs(here - from.y) > STORM_LOOK || !snowLies(level, Mth.floor(at.x), here, Mth.floor(at.z))) {
				continue;
			}
			Vec3 dir = downhill(level, at, here);
			// (away from whoever raised the storm, never back at them)
			if (dir == null || i < 16 && dir.dot(way(i)) < 0.3) {
				continue;
			}
			int fall = here - height(level, Mth.floor(at.x + dir.x * LOOSE_REACH), Mth.floor(at.z + dir.z * LOOSE_REACH));
			if (fall > drop) {
				drop = fall;
				best = new Vec3(at.x, here, at.z);
				down = dir;
			}
		}
		if (best == null) {
			return false;
		}
		start(level, best, down, magnitude, by, spared);
		return true;
	}

	private static Vec3 way(int sixteenth) {
		double turn = sixteenth * Math.PI / 8.0;
		return new Vec3(Math.cos(turn), 0.0, Math.sin(turn));
	}

	/** Whether snow lies on the ground at a column whose top is {@code y}. */
	private static boolean snowLies(ServerLevel level, int x, int y, int z) {
		BlockPos at = new BlockPos(x, y, z);
		return snowy(level.getBlockState(at)) || snowy(level.getBlockState(at.below()));
	}

	/** The way the ground falls most steeply from {@code at} (its top {@code here}), or null if it's no slope. */
	private static @Nullable Vec3 downhill(ServerLevel level, Vec3 at, int here) {
		Vec3 down = null;
		int lowest = here - LOOSE_FALL;
		for (int i = 0; i < 16; i++) {
			Vec3 dir = way(i);
			int half = height(level, Mth.floor(at.x + dir.x * LOOSE_REACH / 2.0), Mth.floor(at.z + dir.z * LOOSE_REACH / 2.0));
			int far = height(level, Mth.floor(at.x + dir.x * LOOSE_REACH), Mth.floor(at.z + dir.z * LOOSE_REACH));
			// a slope, not a rise with a drop behind it
			if (far != Integer.MIN_VALUE && half < here && far < half && far <= lowest) {
				lowest = far - 1;
				down = dir;
			}
		}
		return down;
	}

	private static void start(ServerLevel level, Vec3 top, Vec3 down, int magnitude, @Nullable ServerPlayer by, Predicate<LivingEntity> spared) {
		Slide s = new Slide(top, down, magnitude, true, false);
		s.by = by;
		s.spared = spared;
		SLIDES.add(s);
		level.playSound(null, top.x, top.y, top.z, SoundEvents.POWDER_SNOW_BREAK, SoundSource.BLOCKS, 6.0F, 0.4F);
		level.playSound(null, top.x, top.y, top.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.4F);
		Vec3 mid = s.at(s.length / 2.0, 0.0);
		com.jaymoskingdoms.DisasterRelief.struck(level, mid.x, mid.z, s.length, "avalanche", magnitude);
	}

	private static int height(ServerLevel level, int x, int z) {
		return Loaded.made(level, x, z) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : Integer.MIN_VALUE;
	}

	static void tick(MinecraftServer server) {
		if (SLIDES.isEmpty()) {
			return;
		}
		ServerLevel level = server.overworld();
		ticks++;
		RandomSource random = level.getRandom();
		SLIDES.removeIf(s -> !run(level, s, random));
	}

	/** One tick of a slide; false when it has come to rest. */
	private static boolean run(ServerLevel level, Slide s, RandomSource random) {
		s.speed = Math.min(s.topSpeed(), s.speed + GATHER);
		int target = Mth.floor(s.front + s.speed);
		while (s.row < target && !BlockBudget.empty(BlockBudget.Of.SLIDE)) {
			s.row++;
			row(level, s, s.row, random);
		}
		s.front = Math.min(s.front + s.speed, s.row + 0.999);
		sweep(level, s);
		if (ticks % 10 == 0) {
			Vec3 at = s.at(s.front, 0.0);
			level.playSound(null, at.x, at.y, at.z, s.snow ? SoundEvents.POWDER_SNOW_STEP : s.mud ? SoundEvents.MUD_STEP : SoundEvents.GRAVEL_STEP,
				SoundSource.BLOCKS, 4.0F, 0.3F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ELYTRA_FLYING, SoundSource.BLOCKS, 2.0F, 0.3F);
		}
		return s.row < s.length;
	}

	/** The front reaches row {@code r}: high up it strips the slope; lower down it buries what's there. */
	private static void row(ServerLevel level, Slide s, int r, RandomSource random) {
		boolean release = r < s.length * RELEASE;
		int bury = BURY + s.magnitude / 2 + (s.mud ? MUD_BURY : 0);
		for (int i = 0; i < s.width; i++) {
			Vec3 at = s.at(r, i - s.width / 2.0);
			int x = Mth.floor(at.x), z = Mth.floor(at.z);
			if (!Loaded.made(level, x, z) || parts(s, x + 0.5, z + 0.5)) {
				continue;
			}
			int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (release) {
				for (int d = 0; d < STRIP + 1; d++) {
					BlockPos p = new BlockPos(x, ground - d, z);
					BlockState state = level.getBlockState(p);
					if (state.isAir() || state.is(BlockTags.REPLACEABLE) && !snowy(state)) {
						continue;
					}
					if (!(s.snow ? snowy(state) : loose(state)) || !BlockBudget.set(BlockBudget.Of.SLIDE, level, p, Blocks.AIR.defaultBlockState())) {
						break;
					}
					s.carried++;
				}
			} else if (s.carried > 0) {
				// it comes to rest here, burying what's under it
				int left = Math.max(1, Math.round(bury * (1.0F - (r - s.length * RELEASE) / (s.length * (1.0F - RELEASE)) * 0.6F)));
				for (int d = 0; d < left && s.carried > 0; d++) {
					BlockPos p = new BlockPos(x, ground + d, z);
					BlockState state = level.getBlockState(p);
					if (!state.isAir() && !state.is(BlockTags.REPLACEABLE) && !state.is(BlockTags.FLOWERS) && !state.is(BlockTags.CROPS)) {
						break;
					}
					if (!state.getFluidState().isEmpty()) {
						break;
					}
					BlockState laid = s.snow ? Blocks.SNOW_BLOCK.defaultBlockState()
						: s.mud ? (random.nextInt(3) != 0 ? Blocks.MUD.defaultBlockState() : Blocks.DIRT.defaultBlockState())
						: random.nextInt(3) == 0 ? Blocks.GRAVEL.defaultBlockState() : random.nextBoolean() ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT.defaultBlockState();
					if (!state.isAir() && !BlockBudget.destroy(BlockBudget.Of.SLIDE, level, p, true) || !BlockBudget.set(BlockBudget.Of.SLIDE, level, p, laid)) {
						return;
					}
					s.carried--;
				}
			}
			if (random.nextInt(3) == 0) {
				BlockState look = s.snow ? Blocks.SNOW_BLOCK.defaultBlockState() : s.mud ? Blocks.MUD.defaultBlockState() : Blocks.DIRT.defaultBlockState();
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, look), x + 0.5, ground + 0.5, z + 0.5, 6, 0.6, 0.4, 0.6, 0.1);
				if (s.snow) {
					level.sendParticles(ParticleTypes.SNOWFLAKE, x + 0.5, ground + 1.0, z + 0.5, 4, 0.8, 0.6, 0.8, 0.05);
				}
			}
		}
		// a few stones and clods tumbling at its front
		for (int t = 0; t < TUMBLE && s.carried > 0; t++) {
			Vec3 at = s.at(r, (random.nextDouble() - 0.5) * s.width);
			BlockPos p = BlockPos.containing(at.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(at.x), Mth.floor(at.z)) + 1, at.z);
			if (Loaded.made(level, p) && level.getBlockState(p).isAir() && BlockBudget.spend(BlockBudget.Of.SLIDE)) {
				BlockState look = s.snow ? Blocks.SNOW_BLOCK.defaultBlockState() : s.mud ? Blocks.MUD.defaultBlockState() : Blocks.GRAVEL.defaultBlockState();
				level.setBlock(p, look, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
				FallingBlockEntity tumble = FallingBlockEntity.fall(level, p, look);
				tumble.setDeltaMovement(s.dir.x * s.speed * 1.2, 0.15, s.dir.z * s.speed * 1.2);
				if (s.by == null) {
					tumble.setHurtsEntities(1.0F, 8);
				}
				s.carried--;
			}
		}
	}

	/** Whether it leaves the ground at {@code x}, {@code z} alone: whoever brought it down stands there. */
	private static boolean parts(Slide s, double x, double z) {
		return s.by != null && s.by.isAlive() && Math.abs(s.by.getX() - x) < PARTED && Math.abs(s.by.getZ() - z) < PARTED;
	}

	/** What's in its front is swept along and hurt. */
	private static void sweep(ServerLevel level, Slide s) {
		Vec3 line = s.at(s.front, 0.0);
		// (down where the front is now, not up where it let go)
		int ground = height(level, Mth.floor(line.x), Mth.floor(line.z));
		Vec3 mid = ground == Integer.MIN_VALUE ? line : new Vec3(line.x, ground, line.z);
		boolean hurt = ticks >= s.nextHurt;
		if (hurt) {
			s.nextHurt = ticks + 20;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mid, mid).inflate(s.width / 2.0 + 2.0, 12.0, s.width / 2.0 + 2.0),
			e -> e.isAlive() && e != s.by && !s.spared.test(e))) {
			Vec3 rel = e.position().subtract(s.top);
			double along = rel.dot(s.dir), across = rel.dot(s.perp);
			if (Math.abs(across) > s.width / 2.0 + 1.0 || Math.abs(along - s.front) > 3.0) {
				continue;
			}
			e.push(s.dir.x * SWEEP * s.speed * 3.0, 0.05, s.dir.z * SWEEP * s.speed * 3.0);
			e.syncVelocity = true;
			if (s.mud) {
				// mired: it drags at the legs of whatever it catches
				e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, MIRED, 2, false, false));
			}
			if (s.by != null) {
				if (s.struck.add(e.getUUID())) {
					e.hurtServer(level, level.damageSources().thrown(s.by, s.by), STRIKE * Magnitude.harm(s.magnitude));
				}
			} else if (hurt) {
				e.hurtServer(level, level.damageSources().generic(), HURT * Magnitude.harm(s.magnitude));
			}
		}
	}
}
