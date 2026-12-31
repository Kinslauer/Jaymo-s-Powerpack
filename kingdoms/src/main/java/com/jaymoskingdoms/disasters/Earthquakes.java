package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.fight.blasts.Collapse;
import com.jaymoskingdoms.world.animals.Herds;
import com.jaymoskingdoms.Loaded;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.31) Natural disasters, stage 3: earthquakes, mostly near mountains. A quake is a {@link Calamity} of kind
 * {@link Calamity#QUAKE} (so the clients shake and rumble with it), magnitude 1 to 5 ({@link Magnitude}). While it
 * lasts, anyone standing staggers; loose blocks and cave ceilings round each player shake free and fall (on heads, too); a
 * strong one opens cracks in the ground, and the strongest can swallow a patch of it in a sinkhole. Breaking blocks
 * waits on {@link Disasters#DISASTER_DAMAGE}; a settlement puts its buildings back up in time ({@code Rebuilds}).
 * <p>
 * (Andy's Disasterpiece picks: ideas only, our own code.) It starts quiet: pets fret ({@link #PRELUDE} ticks ahead), then
 * one sharp jolt ({@link #JOLT} ticks ahead) sets the herds bolting ({@link Herds#dread}), the bells ringing and the
 * lanterns swinging, and then the real shaking comes. Its cracks run across the ground over seconds, a block or two a
 * tick (you can outrun one, or fall in), and tear wider pass by pass, their lips crumbling in as falling blocks; a
 * catastrophic one opens a ravine. Cracks open on lake and sea floors too, and a lake over one drains into it, leaving a
 * muddy bed. Strong ones shake down badly braced buildings ({@link Collapse#shaken}; beams hold), shake the world indoors
 * ({@link QuakeWorld}) and turn wet ground by water soft ({@link SoftGround}); a strong one comes back as weaker
 * aftershocks over the next day. Storm-proof blocks ({@link Disasters#STORM_PROOF}) never crack or fall.
 */
public final class Earthquakes {
	/** By magnitude (1..5, {@link Magnitude}): how far it's felt, blocks shaken loose a tick round each player, cracks
	 * opened in all. */
	static final float[] RADIUS = {0.0F, 50.0F, 75.0F, 105.0F, 145.0F, 200.0F};
	static final int[] LOOSE = {0, 1, 2, 4, 6, 9}, CRACKS = {0, 0, 1, 2, 4, 6};
	/** (nd-chains) A quake this strong under the sea sends a wave inland ({@link Tsunamis}); one this strong may shake a
	 * slope loose ({@link Avalanches}), with these odds. */
	static final int TSUNAMI_FROM = 3, SLIDE_FROM = 3;
	static final float SLIDE_CHANCE = 0.5F;
	/** The odds the strongest swallows a patch of ground (once); a sinkhole's radius and depth. */
	static final float SINKHOLE = 0.35F;
	static final int SINK_RADIUS_MIN = 3, SINK_RADIUS_MAX = 5, SINK_DEPTH_MIN = 6, SINK_DEPTH_MAX = 10;
	/**
	 * A crack, by magnitude: its length range, how far it tears either side of its line at its middle (0: one block wide),
	 * its depth (a range, plus so much per magnitude over moderate), how fast its head runs (blocks a tick, plus so much per
	 * magnitude), and the ticks between its widening passes.
	 */
	static final int[] CRACK_SHORTEST = {0, 6, 8, 12, 18, 24}, CRACK_LONGEST = {0, 10, 16, 22, 30, 40}, CRACK_HALF_WIDTH = {0, 0, 0, 1, 1, 2};
	static final int CRACK_DEPTH_MIN = 3, CRACK_DEPTH_MAX = 6, CRACK_DEPTH_PER = 2;
	static final double CRACK_SPEED = 0.2, CRACK_SPEED_PER = 0.04;
	static final int WIDEN_GAP = 25;
	/** How much a crack's line wanders each block (radians, either way), a ravine's. */
	static final double CRACK_WANDER = 0.4, RAVINE_WANDER = 0.25;
	/** The top of a widening crack's lip crumbles in as falling blocks (this many blocks of it) rather than just opening. */
	static final int CRUMBLE_TOP = 2;
	/** A catastrophic quake's ravine: the odds it opens one (halfway through), its length range, how far it tears either
	 * side of its line, its depth range and how fast it runs. */
	static final float RAVINE_CHANCE = 0.6F;
	static final int RAVINE_SHORTEST = 36, RAVINE_LONGEST = 56, RAVINE_HALF_WIDTH = 4, RAVINE_DEPTH_MIN = 20, RAVINE_DEPTH_MAX = 32;
	static final double RAVINE_SPEED = 0.3;
	/** A lake over a crack drains into it: the most water a lake holds that drains (more is a sea, and stays), and the odds
	 * each block of its bared bed turns to mud. */
	static final int DRAIN_MOST = 6000;
	static final float MUDDY_BED = 0.6F;
	/** The quiet before: pets fret this long before the shaking starts (ticks), the jolt comes this long before it, and the
	 * herds within this far of someone (blocks) bolt at the jolt. How hard the jolt throws someone, per magnitude. */
	public static final int PRELUDE = 90, JOLT = 70;
	static final double DREAD_RANGE = 48.0, JOLT_PUSH = 0.08;
	/** From this magnitude a quake comes back as weaker aftershocks (one per magnitude over moderate), each this long after
	 * it ends (a range, ticks: up to a day), within this far of it. */
	static final int AFTER_FROM = 3, AFTER_SOONEST = 1200, AFTER_LATEST = 24000;
	static final double AFTER_WANDER = 40.0;
	/** From this magnitude, every so often (ticks) a quake shakes the buildings round each player in it ({@link Collapse}),
	 * a box as a blast of this radius somewhere within this far of them, throwing what falls this fast. */
	static final int BUILDINGS_FROM = 3, BUILDINGS_EVERY = 50;
	static final double BUILDINGS_RADIUS = 7.0, BUILDINGS_NEAR = 10.0, BUILDINGS_THROW = 0.12;
	/** How long it lasts (ticks), and how fast it comes on and dies away. */
	static final int LIFE_MIN = 300, LIFE_MAX = 600, GATHER = 60;
	/** Blocks shaken loose are found this far round (and below, above) a player; the hardest that can come loose. */
	static final int LOOSE_RANGE = 20, LOOSE_BELOW = 16, LOOSE_ABOVE = 10;
	static final float LOOSE_HARDEST = 3.0F;
	/** A falling block hurts this much per block fallen, at most this. */
	static final float FALL_HURT = 1.0F;
	static final int FALL_HURT_MOST = 6;
	/** How hard it staggers anyone standing (per magnitude), every few ticks. */
	static final double STAGGER = 0.06;
	/** The odds a land disaster near mountains is a quake instead; elsewhere. */
	static final float MOUNTAINS = 0.5F, ELSEWHERE = 0.05F;
	/** The ground this high above the sea counts as mountains too. */
	static final int HIGH = 50;

	private Earthquakes() {
	}

	/** The magnitude of a quake ({@link Magnitude}). */
	static int magnitude(Calamity c) {
		return c.magnitude;
	}

	/** Whether {@code pos} is in or by the mountains. */
	static boolean mountainous(ServerLevel level, BlockPos pos) {
		if (level.getBiome(pos).is(BiomeTags.IS_MOUNTAIN)) {
			return true;
		}
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) > level.getSeaLevel() + HIGH;
	}

	/** A quake of {@code magnitude} (0: by chance, stronger in the mountains) somewhere near {@code near}. */
	static @Nullable Calamity start(ServerLevel level, Vec3 near, int magnitude, RandomSource random) {
		return start(level, near, magnitude, random, false);
	}

	/** (Medieval picks) The same, {@code quiet}: no word of it (a volcano's tremors, the world's ending: the ground speaks
	 * for itself). */
	static @Nullable Calamity start(ServerLevel level, Vec3 near, int magnitude, RandomSource random, boolean quiet) {
		if (magnitude <= 0) {
			// stronger in the mountains (nd-tiers: the Blood Moon's step is in the roll)
			boolean hills = mountainous(level, BlockPos.containing(near));
			magnitude = Magnitude.clamp(Magnitude.roll(level, random, Magnitude.MINOR) + (hills ? 1 : 0));
		} else if (Calamities.bloodMoon(level)) {
			magnitude = Magnitude.clamp(magnitude + 1);
		}
		return begin(level, near, magnitude, random, quiet, false);
	}

	/**
	 * (A world falling on this one, {@link LastDay}) A shock of just {@code magnitude}: no word of it, and none of its own to follow, so nothing is left to
	 * come once that world is gone.
	 */
	static void sky(ServerLevel level, Vec3 near, int magnitude, RandomSource random) {
		begin(level, near, Magnitude.clamp(magnitude), random, true, true);
	}

	/** Whether a quake is coming or going on at (x, z). */
	static boolean shaking(double x, double z) {
		for (Calamity c : Calamities.SERVER) {
			if (c.kind == Calamity.QUAKE && c.age < c.life && near(c, x, z, 1.0)) {
				return true;
			}
		}
		return false;
	}

	/** A quake of {@code magnitude} begins near {@code near}: its prelude first, the shaking after. */
	private static Calamity begin(ServerLevel level, Vec3 near, int magnitude, RandomSource random, boolean quiet, boolean aftershock) {
		double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * 30.0;
		Calamity c = new Calamity(Storms.nextId(), Calamity.QUAKE, near.x + Math.cos(a) * d, near.z + Math.sin(a) * d, 0.0, 0.0,
			RADIUS[magnitude], -PRELUDE, Math.round(Mth.nextInt(random, LIFE_MIN, LIFE_MAX) * Magnitude.length(magnitude)), -1).magnitude(magnitude);
		c.aftershock = aftershock;
		Calamities.SERVER.add(c);
		// the old three warnings, by how bad it is
		int said = magnitude <= Magnitude.MODERATE ? 1 : magnitude == Magnitude.SEVERE ? 2 : 3;
		// (no words in chat: the shaking is felt, and whoever's by cries it)
		List<ServerPlayer> felt = quiet ? List.of() : level.players().stream()
			.filter(p -> near(c, p.getX(), p.getZ(), 1.0) || p.position().distanceToSqr(c.x, p.getY(), c.z) < Calamities.NEWS_RANGE * Calamities.NEWS_RANGE).toList();
		com.jaymoskingdoms.Heard.remark(level, felt, p -> net.minecraft.network.chat.Component.translatable("heard.jaymoskingdoms.quake." + said), com.jaymoskingdoms.Speech.RED);
		// (nd-chains) a strong one under the sea sends a wave inland (an aftershock doesn't send another)
		if (!aftershock && magnitude >= TSUNAMI_FROM && Tsunamis.atSea(level, c.x, c.z)) {
			Tsunamis.start(level, new Vec3(c.x, level.getSeaLevel(), c.z), magnitude, 1);
		}
		return c;
	}

	/** Whether (x, z) is within {@code share} of the quake's reach (whatever its strength now). */
	private static boolean near(Calamity c, double x, double z, double share) {
		double r = c.radius * share;
		return (x - c.x) * (x - c.x) + (z - c.z) * (z - c.z) <= r * r;
	}

	// ---- the work: blocks opened, crumbled and drained as the shared budget allows ---------------------------------

	/** A block to change, done as the shared budget allows. */
	private record Work(BlockPos pos, int kind) {
	}

	/** Opened (a crack or the plant on its lip), dug out of a sinkhole, rubble laid on a sinkhole's floor, a crack's lip
	 * crumbling in, a lake's water drained, its bared bed turned to mud. */
	private static final int CRACK = 0, SINK = 1, RUBBLE = 2, CRUMBLE = 3, DRAIN = 4, MUD = 5;
	private static final ArrayDeque<Work> WORK = new ArrayDeque<>();
	/** Draining lakes wait behind everything else (they're big, and nothing hangs on them). */
	private static final ArrayDeque<Work> DRAINS = new ArrayDeque<>();

	/** A strong quake's aftershock, to come at {@code at} (game time). */
	private record Aftershock(long at, double x, double z, int magnitude) {
	}

	private static final List<Aftershock> AFTERSHOCKS = new ArrayList<>();

	/** A crack running across the ground: its head, the line it has run, and which widening pass it's on. */
	private static final class Crack {
		double x, z, heading, run;
		final int length, half, depth, magnitude;
		final double speed, wander;
		/** Each block of its line: x, z, heading there, and how far into its middle it is (0 at the ends, 1 halfway). */
		final List<double[]> line = new ArrayList<>();
		int pass;
		long nextPass;
		boolean drained, stopped;

		Crack(double x, double z, double heading, int length, int half, int depth, int magnitude, double speed, double wander) {
			this.x = x;
			this.z = z;
			this.heading = heading;
			this.length = length;
			this.half = half;
			this.depth = depth;
			this.magnitude = magnitude;
			this.speed = speed;
			this.wander = wander;
		}
	}

	private static final List<Crack> RUNNING = new ArrayList<>();

	/** The cracks run and widen, the sinkholes and lakes open and drain, a share of their blocks a tick ({@link BlockBudget});
	 * on loaded land only. Aftershocks come when they're due; soft ground settles back. */
	static void work(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (!AFTERSHOCKS.isEmpty()) {
			for (Iterator<Aftershock> it = AFTERSHOCKS.iterator(); it.hasNext();) {
				Aftershock a = it.next();
				if (now >= a.at()) {
					it.remove();
					begin(level, new Vec3(a.x(), level.getSeaLevel(), a.z()), a.magnitude(), level.getRandom(), true, true);
				}
			}
		}
		if (!RUNNING.isEmpty()) {
			RUNNING.removeIf(c -> !run(level, c, now, level.getRandom()));
		}
		SoftGround.settleBack(level, now);
		if (WORK.isEmpty() && DRAINS.isEmpty()) {
			return;
		}
		while (!WORK.isEmpty() && !BlockBudget.empty(BlockBudget.Of.QUAKE)) {
			Work w = WORK.removeFirst();
			if (Loaded.made(level, w.pos())) {
				change(level, w, level.getRandom());
			}
		}
		while (!DRAINS.isEmpty() && !BlockBudget.empty(BlockBudget.Of.QUAKE)) {
			Work w = DRAINS.removeFirst();
			if (Loaded.made(level, w.pos())) {
				change(level, w, level.getRandom());
			}
		}
	}

	/** One block of work. */
	private static void change(ServerLevel level, Work w, RandomSource random) {
		BlockState state = level.getBlockState(w.pos());
		switch (w.kind()) {
			case CRACK -> {
				if (!state.isAir() && (carvable(state) || state.is(BlockTags.REPLACEABLE) && state.getFluidState().isEmpty())
					&& BlockBudget.spend(BlockBudget.Of.QUAKE)) {
					level.destroyBlock(w.pos(), false);
				}
			}
			case CRUMBLE -> {
				if (!state.isAir() && carvable(state) && BlockBudget.spend(BlockBudget.Of.QUAKE)) {
					if (level.getBlockState(w.pos().below()).isAir()) {
						// the lip breaks off and tumbles in
						FallingBlockEntity falling = FallingBlockEntity.fall(level, w.pos(), state);
						falling.setHurtsEntities(FALL_HURT, FALL_HURT_MOST);
					} else {
						level.destroyBlock(w.pos(), false);
					}
				}
			}
			case SINK -> {
				if (!state.isAir() && (ground(state) || loose(level, w.pos(), state))) {
					BlockBudget.set(BlockBudget.Of.QUAKE, level, w.pos(), Blocks.AIR.defaultBlockState());
				}
			}
			case DRAIN -> {
				if (state.is(Blocks.WATER) || state.is(BlockTags.REPLACEABLE) && state.getFluidState().is(FluidTags.WATER)) {
					BlockBudget.set(BlockBudget.Of.QUAKE, level, w.pos(), Blocks.AIR.defaultBlockState());
				}
			}
			case MUD -> {
				if ((state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) && !state.hasBlockEntity() || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY))
					&& level.getBlockState(w.pos().above()).isAir()) {
					BlockBudget.set(BlockBudget.Of.QUAKE, level, w.pos(), Blocks.MUD.defaultBlockState());
				}
			}
			default -> {
				if (state.isAir()) {
					BlockBudget.set(BlockBudget.Of.QUAKE, level, w.pos(), Blocks.GRAVEL.defaultBlockState());
				}
			}
		}
	}

	/** The server stopped: what was still to open is left as it is, and the aftershocks don't come. */
	static void clearWork() {
		WORK.clear();
		DRAINS.clear();
		RUNNING.clear();
		AFTERSHOCKS.clear();
	}

	/** The server is stopping: soft ground sets back as it was before the world is saved. */
	static void stopping(ServerLevel level) {
		SoftGround.settleAll(level);
	}

	// ---- a quake's ticks ---------------------------------------------------------------------------------------------

	/** One tick of a quake. */
	static void tick(ServerLevel level, Calamity c, RandomSource random, long now, boolean damage) {
		int m = magnitude(c);
		if (c.age < 0) {
			prelude(level, c, m, random);
			return;
		}
		if (c.age == c.life - 1) {
			if (m >= AFTER_FROM && !c.aftershock) {
				aftershocks(level, c, m, random);
			}
			// it's over: folk call out to their neighbours
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator() && near(c, p.getX(), p.getZ(), 1.0)) {
					QuakeFolk.after(level, p);
				}
			}
		}
		float s = c.strength();
		ServerPlayer shaken = null;
		for (ServerPlayer p : level.players()) {
			float here = c.over(p.getX(), p.getZ());
			if (here <= 0.1F || p.isSpectator()) {
				continue;
			}
			shaken = p;
			if (now % 6 == 0 && p.onGround() && !p.isCreative()) {
				double push = STAGGER * m * here;
				p.push((random.nextDouble() - 0.5) * push, 0.02 * m * here, (random.nextDouble() - 0.5) * push);
				p.syncVelocity = true;
			}
			// bells, shelves, frames and cauldrons (and, doing damage, glass and old stonework)
			QuakeWorld.shake(level, p, m, here, random, now, damage);
			// (n-open) the folk run out of doors
			QuakeFolk.out(level, p, now, false);
			if (damage) {
				int loose = Math.round(LOOSE[m] * here);
				for (int i = 0; i < loose; i++) {
					loosen(level, p.blockPosition(), random);
				}
				SoftGround.shake(level, p, m, here, now);
				if (m >= BUILDINGS_FROM && here > 0.5F && (now + p.getId()) % BUILDINGS_EVERY == 0) {
					buildings(level, p, m, random);
				}
			}
		}
		if (damage) {
			// (medieval picks, mm-collapse) the mineshafts' unshored ceilings
			com.jaymoskingdoms.mineshafts.ShaftCollapse.quake(level, c, m, random, now);
		}
		if (!damage || shaken == null || s < 0.8F) {
			return;
		}
		if (CRACKS[m] > 0 && random.nextFloat() < CRACKS[m] / (float)c.life) {
			crack(level, shaken.blockPosition(), m, random);
		}
		if (m >= Magnitude.CATASTROPHIC && c.age == c.life / 2 && random.nextFloat() < RAVINE_CHANCE) {
			ravine(level, shaken.blockPosition(), random);
		}
		if (m >= Magnitude.GREAT && (c.age == c.life / 2 || m >= Magnitude.CATASTROPHIC && c.age == c.life / 3) && random.nextFloat() < SINKHOLE) {
			double a = random.nextDouble() * Math.PI * 2.0, d = 8.0 + random.nextDouble() * 14.0;
			sinkhole(level, shaken.blockPosition().offset((int)(Math.cos(a) * d), 0, (int)(Math.sin(a) * d)), random);
		}
		// (nd-slides, nd-chains) a strong one shakes a slope loose above someone (mud, on wet ground)
		if (m >= SLIDE_FROM && c.age == c.life / 3 && random.nextFloat() < SLIDE_CHANCE) {
			Avalanches.near(level, shaken, m - 1, random);
		}
	}

	/** Before the shaking: the pets fret, then the jolt (the herds bolt, the bells ring, the lanterns swing on clients). */
	private static void prelude(ServerLevel level, Calamity c, int m, RandomSource random) {
		boolean fret = c.age == -PRELUDE + 1, jolt = c.age == -JOLT;
		if (!fret && !jolt) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !near(c, p.getX(), p.getZ(), 1.0)) {
				continue;
			}
			if (fret) {
				// dogs, cats and horses know before anyone
				for (Mob pet : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(DREAD_RANGE / 2.0),
					e -> e.isAlive() && (e instanceof TamableAnimal || e instanceof AbstractHorse))) {
					pet.playAmbientSound();
				}
				continue;
			}
			double far = Math.sqrt(p.distanceToSqr(c.x, p.getY(), c.z)) / c.radius;
			float felt = (float)Math.max(0.2, 1.0 - far);
			level.playSound(null, p.getX(), p.getY() - 6.0, p.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, 1.2F + felt, 0.3F);
			if (p.onGround() && !p.isCreative()) {
				double a = random.nextDouble() * Math.PI * 2.0, push = JOLT_PUSH * m * felt;
				p.push(Math.cos(a) * push, 0.06 * felt, Math.sin(a) * push);
				p.syncVelocity = true;
			}
			Herds.dread(level, p.position(), new Vec3(c.x, p.getY(), c.z), DREAD_RANGE, PRELUDE + GATHER);
			QuakeWorld.jolt(level, p, random);
			QuakeFolk.out(level, p, level.getGameTime(), true);
		}
	}

	/** A strong quake ends: one weaker aftershock per magnitude over moderate is to come, over the next day. */
	private static void aftershocks(ServerLevel level, Calamity c, int m, RandomSource random) {
		long now = level.getGameTime();
		for (int i = 0; i < m - Magnitude.MODERATE; i++) {
			int after = Math.max(Magnitude.MINOR, m - 1 - (i == 0 ? 0 : 1 + random.nextInt(2)));
			double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * AFTER_WANDER;
			AFTERSHOCKS.add(new Aftershock(now + Mth.nextInt(random, AFTER_SOONEST, AFTER_LATEST), c.x + Math.cos(a) * d, c.z + Math.sin(a) * d, after));
		}
	}

	/** The buildings round {@code p} shake: what's badly braced comes down, and builds on soft ground by water go first. */
	private static void buildings(ServerLevel level, ServerPlayer p, int m, RandomSource random) {
		double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * BUILDINGS_NEAR, b = random.nextDouble() * Math.PI * 2.0;
		Vec3 centre = p.position().add(Math.cos(a) * d, 0.0, Math.sin(a) * d);
		Collapse.Look look = Collapse.shaken(level, centre, BUILDINGS_RADIUS, m >= Magnitude.CATASTROPHIC ? 2 : 1,
			Math.cos(b) * BUILDINGS_THROW, Math.sin(b) * BUILDINGS_THROW);
		if (look == null) {
			return;
		}
		SoftGround.settle(level, BlockPos.containing(centre), m);
		Collapse.after(look);
	}

	/** A block near {@code near} hanging over open air (a cave ceiling, an overhang, a roof) shakes free and falls. */
	private static void loosen(ServerLevel level, BlockPos near, RandomSource random) {
		BlockPos.MutableBlockPos at = near.offset(random.nextInt(LOOSE_RANGE * 2 + 1) - LOOSE_RANGE,
			random.nextInt(LOOSE_BELOW + LOOSE_ABOVE + 1) - LOOSE_BELOW, random.nextInt(LOOSE_RANGE * 2 + 1) - LOOSE_RANGE).mutable();
		if (!Loaded.made(level, at)) {
			return;
		}
		// up through the open air to what's over it
		for (int i = 0; i < 10 && level.getBlockState(at).isAir(); i++) {
			at.move(0, 1, 0);
		}
		BlockState state = level.getBlockState(at);
		if (state.isAir() || !level.getBlockState(at.below()).isAir() || !loose(level, at, state) || !BlockBudget.spend(BlockBudget.Of.QUAKE)) {
			return;
		}
		FallingBlockEntity falling = FallingBlockEntity.fall(level, at.immutable(), state);
		falling.setHurtsEntities(FALL_HURT, FALL_HURT_MOST);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 6, 0.4, 0.1, 0.4, 0.05);
	}

	/** Whether {@code state} can shake loose: a plain, whole, not-too-hard block (no chests, no trees, no bedrock, nothing
	 * storm-proof). */
	private static boolean loose(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.is(BlockTags.FEATURES_CANNOT_REPLACE)
			|| state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Disasters.STORM_PROOF)) {
			return false;
		}
		float hardness = state.getDestroySpeed(level, pos);
		return hardness >= 0.0F && hardness <= LOOSE_HARDEST && state.isCollisionShapeFullBlock(level, pos);
	}

	/** Whether the ground's own (stone, dirt, sand, gravel) is at {@code pos}: what cracks and sinkholes open in. */
	private static boolean ground(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW) || state.is(BlockTags.REPLACEABLE);
	}

	/** What a crack tears through: the ground, and the ore, clay and terracotta in it (never anything storm-proof, nor a
	 * block that keeps things). */
	private static boolean carvable(BlockState state) {
		if (state.hasBlockEntity() || state.is(Disasters.STORM_PROOF) || state.is(BlockTags.FEATURES_CANNOT_REPLACE)) {
			return false;
		}
		return ground(state) && state.getFluidState().isEmpty() || state.is(ConventionalBlockTags.ORES) || state.is(Blocks.CLAY)
			|| state.is(BlockTags.TERRACOTTA) || state.is(Blocks.MUD) || state.is(Blocks.PACKED_MUD);
	}

	// ---- cracks and ravines --------------------------------------------------------------------------------------------

	/** A crack starts somewhere near {@code near}, as long, wide and deep as the magnitude, and runs. */
	private static void crack(ServerLevel level, BlockPos near, int m, RandomSource random) {
		double a = random.nextDouble() * Math.PI * 2.0, d = 6.0 + random.nextDouble() * 18.0;
		double x = near.getX() + Math.cos(a) * d, z = near.getZ() + Math.sin(a) * d;
		int depth = Mth.nextInt(random, CRACK_DEPTH_MIN, CRACK_DEPTH_MAX) + CRACK_DEPTH_PER * Math.max(0, m - Magnitude.MODERATE);
		RUNNING.add(new Crack(x, z, random.nextDouble() * Math.PI * 2.0, Mth.nextInt(random, CRACK_SHORTEST[m], CRACK_LONGEST[m]),
			CRACK_HALF_WIDTH[m], depth, m, CRACK_SPEED + CRACK_SPEED_PER * m, CRACK_WANDER));
		level.playSound(null, BlockPos.containing(x, near.getY(), z), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.5F, 0.4F);
	}

	/** A catastrophic quake tears a ravine open near {@code near}. */
	private static void ravine(ServerLevel level, BlockPos near, RandomSource random) {
		double a = random.nextDouble() * Math.PI * 2.0, d = 16.0 + random.nextDouble() * 16.0;
		double x = near.getX() + Math.cos(a) * d, z = near.getZ() + Math.sin(a) * d;
		// it runs past them, not at them
		double heading = a + Math.PI / 2.0 + (random.nextDouble() - 0.5);
		RUNNING.add(new Crack(x, z, heading, Mth.nextInt(random, RAVINE_SHORTEST, RAVINE_LONGEST), RAVINE_HALF_WIDTH,
			Mth.nextInt(random, RAVINE_DEPTH_MIN, RAVINE_DEPTH_MAX), Magnitude.CATASTROPHIC, RAVINE_SPEED, RAVINE_WANDER));
		BlockPos at = BlockPos.containing(x, near.getY(), z);
		level.playSound(null, at, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4.0F, 0.2F);
		level.playSound(null, at, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 2.0F, 0.3F);
	}

	/** One tick of a crack: its head runs on; once it has run its length, it tears wider a pass at a time. False when done. */
	private static boolean run(ServerLevel level, Crack c, long now, RandomSource random) {
		if (c.pass == 0) {
			c.run += c.speed;
			while (c.line.size() < Math.min(c.length, Mth.floor(c.run))) {
				int i = c.line.size();
				c.heading += (random.nextDouble() - 0.5) * 2.0 * c.wander;
				c.x += Math.cos(c.heading);
				c.z += Math.sin(c.heading);
				if (!Loaded.made(level, Mth.floor(c.x), Mth.floor(c.z))) {
					// it runs off into land nobody's near: it stops there
					c.stopped = true;
					break;
				}
				float middle = 1.0F - Math.abs(i - c.length / 2.0F) / (c.length / 2.0F);
				double[] point = {c.x, c.z, c.heading, middle};
				c.line.add(point);
				open(level, c, point, 0, random);
				if (i % 3 == 0) {
					BlockPos head = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(c.x, 0, c.z));
					level.playSound(null, head, random.nextBoolean() ? SoundEvents.GRAVEL_BREAK : SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS,
						1.6F, 0.4F + random.nextFloat() * 0.2F);
					BlockState under = level.getBlockState(head.below());
					if (!under.isAir()) {
						level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), c.x, head.getY() + 0.2, c.z, 14, 0.6, 0.3, 0.6, 0.15);
					}
					level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, head.getY() + 0.3, c.z, 2, 0.4, 0.1, 0.4, 0.01);
				}
			}
			if (c.line.size() >= c.length || c.stopped) {
				c.pass = 1;
				c.nextPass = now + WIDEN_GAP;
			}
			return true;
		}
		if (now < c.nextPass) {
			return true;
		}
		if (c.pass > c.half || c.line.isEmpty()) {
			return false;
		}
		// a pass: it tears one block wider either side, as far along as it's wide enough there; the lips crumble in
		for (double[] point : c.line) {
			if (c.pass <= c.half * Math.sqrt(point[3]) + 0.5) {
				open(level, c, point, c.pass, random);
				open(level, c, point, -c.pass, random);
			}
		}
		double[] mid = c.line.get(c.line.size() / 2);
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(mid[0], 0, mid[1]));
		level.playSound(null, at, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.2F, 0.3F + random.nextFloat() * 0.1F);
		c.pass++;
		c.nextPass = now + WIDEN_GAP;
		return true;
	}

	/**
	 * The crack opens at {@code point}, {@code offset} blocks to its side: the ground under it (under the water, on a lake
	 * or sea floor), deepest in the middle of its line and of its width. The core opens top down; a widening lip opens from
	 * the bottom up, its top crumbling in. A lake over it drains into it.
	 */
	private static void open(ServerLevel level, Crack c, double[] point, int offset, RandomSource random) {
		double heading = point[2];
		int x = Mth.floor(point[0] - Math.sin(heading) * offset), z = Mth.floor(point[1] + Math.cos(heading) * offset);
		if (!Loaded.made(level, x, z)) {
			return;
		}
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		boolean wet = false;
		// down through any water to its floor
		while (y > level.getMinY() && !level.getFluidState(new BlockPos(x, y, z)).isEmpty()) {
			y--;
			wet = true;
		}
		BlockPos top = new BlockPos(x, y, z);
		float middle = (float)point[3];
		float across = c.half <= 0 ? 0.0F : Math.abs(offset) / (c.half + 1.0F);
		int depth = Math.max(1, Math.round(Mth.lerp(middle, 1, c.depth) * (1.0F - across * across)));
		List<BlockPos> column = new ArrayList<>();
		for (int d = 0; d < depth; d++) {
			BlockPos q = top.below(d);
			if (!carvable(level.getBlockState(q))) {
				break;
			}
			column.add(q);
		}
		if (offset == 0) {
			for (BlockPos q : column) {
				WORK.addLast(new Work(q, CRACK));
			}
		} else {
			for (int i = column.size() - 1; i >= 0; i--) {
				WORK.addLast(new Work(column.get(i), i < CRUMBLE_TOP ? CRUMBLE : CRACK));
			}
		}
		// a plant on the crack's lip falls in
		if (!wet && level.getBlockState(top.above()).is(BlockTags.REPLACEABLE)) {
			WORK.addLast(new Work(top.above(), CRACK));
		}
		if (wet && !c.drained && !column.isEmpty()) {
			c.drained = true;
			drain(level, top.above(), random);
		}
	}

	/**
	 * A crack opened under water at {@code from}: if it's a lake (not the sea, a river or a beach, and not too big), it
	 * drains into the crack from the top down, and the bed it bares is left part mud. The fish are left where they lie.
	 */
	private static void drain(ServerLevel level, BlockPos from, RandomSource random) {
		var biome = level.getBiome(from);
		if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)) {
			return;
		}
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		List<BlockPos> water = new ArrayList<>();
		open.add(from);
		seen.add(from);
		while (!open.isEmpty()) {
			BlockPos p = open.poll();
			if (!Loaded.made(level, p)) {
				return;
			}
			BlockState state = level.getBlockState(p);
			if (!state.getFluidState().is(FluidTags.WATER)) {
				continue;
			}
			water.add(p);
			if (water.size() > DRAIN_MOST) {
				// a sea, not a lake: it stays
				return;
			}
			for (Direction dir : Direction.values()) {
				BlockPos n = p.relative(dir);
				if (seen.add(n)) {
					open.add(n);
				}
			}
		}
		Set<BlockPos> wet = new HashSet<>(water);
		water.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
		for (BlockPos p : water) {
			DRAINS.addLast(new Work(p, DRAIN));
		}
		for (BlockPos p : water) {
			BlockPos bed = p.below();
			if (!wet.contains(bed) && random.nextFloat() < MUDDY_BED) {
				DRAINS.addLast(new Work(bed, MUD));
			}
		}
		level.playSound(null, from, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 3.0F, 0.3F);
		level.playSound(null, from, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.BLOCKS, 3.0F, 0.5F);
	}

	/** The ground at {@code center} gives way: a round pit, its sides crumbling in. */
	private static void sinkhole(ServerLevel level, BlockPos center, RandomSource random) {
		if (!Loaded.made(level, center)) {
			return;
		}
		int radius = Mth.nextInt(random, SINK_RADIUS_MIN, SINK_RADIUS_MAX), depth = Mth.nextInt(random, SINK_DEPTH_MIN, SINK_DEPTH_MAX);
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center);
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				double r = Math.sqrt(dx * dx + dz * dz);
				if (r > radius + 0.3) {
					continue;
				}
				// a bowl: deepest in the middle
				int down = (int)Math.round(depth * (1.0 - (r / (radius + 1.0)) * (r / (radius + 1.0))));
				BlockPos column = top.offset(dx, 0, dz);
				int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
				for (int y = ground + 1; y >= top.getY() - down; y--) {
					WORK.addLast(new Work(new BlockPos(column.getX(), y, column.getZ()), SINK));
				}
				// a little rubble on the floor
				if (random.nextInt(3) == 0) {
					WORK.addLast(new Work(new BlockPos(column.getX(), top.getY() - down, column.getZ()), RUBBLE));
				}
			}
		}
		level.playSound(null, top, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 3.0F, 0.3F);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 30, radius, 1.0, radius, 0.02);
	}
}
