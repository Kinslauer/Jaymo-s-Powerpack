package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.pathing.Grounded;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Somewhere to sit in the square (Andy's pick, 2026-12-21: "The town builds some": "Builders set out two or three benches and
 * a table near the bell, in the town's own wood, paid for from its stores. Never on top of something you placed."). A town
 * whose square has hardly a seat has one of its builders fetch logs from the store and set out a table with a bench along
 * each side; and by the square's fire, a bench drawn up to it. A square with no fire to cook on ({@link SharedPot}) gets a
 * campfire with that bench, if the store has the coal for it.
 * <p>
 * Each piece goes on flat open ground with clear ground all round it, off the paths where it can. It's done once to a town
 * ({@link #DONE}): benches somebody takes away afterwards aren't put back.
 */
public final class SquareSeats {
	// ---- tuning ----
	/** The builder's think, and how often a town's square is looked at for want of seats (ticks). */
	static final int EVERY = 10, LOOK_EVERY = 200;
	/** Fewer seats than this about the square, and it wants some. */
	static final int ENOUGH = 4;
	/** A player this near for it to be done; how far from the bell the pieces go (blocks, least and most); a fire this near it is the square's. */
	static final double WATCHED = 80.0;
	static final int NEAR_LEAST = 4, NEAR_MOST = 14, FIRE_REACH = 18;
	/** Places tried each look. */
	static final int TRIES = 24;
	/** Logs for the table and its benches, for the bench by the fire, and for the fire (with a coal). */
	static final int TABLE_LOGS = 2, BENCH_LOGS = 1, FIRE_LOGS = 4;
	/** A block set every so often (ticks), from this near; given up after this long. */
	static final int PLACE_TICKS = 25, GIVE_UP = 4800;
	static final double REACH = 3.5;
	static final float WALK = 0.55F;

	/** On the chunk of the town's seat, saved: which of its pieces are set out (1 the table, 2 the bench by the fire). */
	static final AttachmentType<Integer> DONE = AttachmentRegistry.create(JaymosKingdoms.id("square_seats"), builder -> builder.persistent(Codec.INT));
	private static final int TABLE = 1, FIRESIDE = 2;

	private record Piece(BlockPos at, BlockState state) {
	}

	private static final class Job {
		final Worker builder;
		final int faction;
		final int which;
		final List<Piece> pieces;
		final int logs;
		final boolean coal;
		final long started;
		boolean loaded;
		int laid;
		long nextAt;

		Job(Worker builder, int faction, int which, List<Piece> pieces, int logs, boolean coal, long now) {
			this.builder = builder;
			this.faction = faction;
			this.which = which;
			this.pieces = pieces;
			this.logs = logs;
			this.coal = coal;
			this.started = now;
		}
	}

	private static final Map<Integer, Job> JOBS = new HashMap<>();

	private SquareSeats() {
	}

	static void register() {
		java.util.Objects.requireNonNull(DONE);
		ServerTickEvents.END_SERVER_TICK.register(SquareSeats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> JOBS.clear());
	}

	/** {@code e} is a builder setting out the square's seats. */
	public static boolean busy(Entity e) {
		for (Job j : JOBS.values()) {
			if (j.builder.mob() == e) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Job j : new ArrayList<>(JOBS.values())) {
			Faction f = Factions.get(server, j.faction);
			if (f == null || f.fallen() || !step(level, f, j, now)) {
				// (whatever logs he still has in his arms he takes back to the store himself: Construction)
				JOBS.remove(j.faction);
			}
		}
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		if (t < Routines.WORK_FROM || t >= Routines.WORK_TO) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() || f.type() == FactionType.BARBARIAN || JOBS.containsKey(f.id()) || !level.isPositionEntityTicking(f.seat())
				|| !Economy.atPeace(server, f) || !Storage.loaded(level, f)
				|| level.players().stream().noneMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(f.seat(), WATCHED))) {
				continue;
			}
			begin(level, f, now);
		}
	}

	// ---- what's wanted, and where ---------------------------------------------------------------------------------------

	private static void begin(ServerLevel level, Faction f, long now) {
		BlockPos seat = f.seat();
		if (!Loaded.made(level, seat.offset(-NEAR_MOST - 3, 0, -NEAR_MOST - 3), seat.offset(NEAR_MOST + 3, 0, NEAR_MOST + 3))) {
			return;
		}
		int done = level.getChunkAt(seat).getAttachedOrElse(DONE, 0);
		if (done == (TABLE | FIRESIDE)) {
			return;
		}
		int seats = 0;
		for (SitDownTalks.Place p : SitDownTalks.square(level, f)) {
			for (SitDownTalks.Seat s : p.seats()) {
				seats += s.height() >= 0.0 ? 1 : 0;
			}
		}
		BlockPos fire = TownFiresides.nearestFire(level, f);
		if (fire != null && !fire.closerThan(seat, FIRE_REACH)) {
			fire = null;
		}
		boolean table = (done & TABLE) == 0 && seats < ENOUGH;
		// (once the table's out there are seats enough: the fire's bench goes by whether anyone could sit at it)
		boolean fireside = (done & FIRESIDE) == 0 && (fire == null || !seatBy(level, f, fire));
		if (!table && !fireside) {
			return;
		}
		Worker builder = null;
		for (Worker w : Builders.crew(level, f)) {
			if (!w.isCarrying() && !w.mob().isPassenger() && w.mob().hurtTime == 0 && w.mob().getTarget() == null) {
				builder = w;
				break;
			}
		}
		if (builder == null) {
			return;
		}
		Block bench = furniture(level, seat, "_bench"), top = furniture(level, seat, "_table");
		if (bench == null || top == null) {
			return;
		}
		List<Piece> pieces = null;
		int which, logs;
		boolean coal = false;
		if (table) {
			which = TABLE;
			logs = TABLE_LOGS;
			if (has(level, f, logs)) {
				pieces = table(level, f, bench.defaultBlockState(), top.defaultBlockState());
			}
		} else {
			which = FIRESIDE;
			coal = fire == null;
			logs = BENCH_LOGS + (coal ? FIRE_LOGS : 0);
			if (has(level, f, logs) && (!coal || Storage.count(level, f, s -> s.is(net.minecraft.tags.ItemTags.COALS)) > 0)) {
				pieces = coal ? hearth(level, f, bench.defaultBlockState()) : bench(level, f, fire, bench.defaultBlockState());
			}
		}
		if (pieces != null) {
			JOBS.put(f.id(), new Job(builder, f.id(), which, pieces, logs, coal, now));
			Courses.fresh(builder.mob());
		}
	}

	private static boolean has(ServerLevel level, Faction f, int logs) {
		return Storage.count(level, f, Production.logItem(level, f)) >= logs;
	}

	/** Somebody could sit by {@code fire} on a bench or the like already. */
	private static boolean seatBy(ServerLevel level, Faction f, BlockPos fire) {
		for (SitDownTalks.Place p : SitDownTalks.square(level, f)) {
			for (SitDownTalks.Seat s : p.seats()) {
				if (s.height() >= 0.0 && s.pos().closerThan(fire, SitDownTalks.FIRE_NEAR + 1.5)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The carpenter's bench or table in the town's own wood (oak, where its wood has none). */
	private static @Nullable Block furniture(ServerLevel level, BlockPos seat, String kind) {
		String wood = BuiltInRegistries.BLOCK.getKey(Palette.at(level, seat).planks().getBlock()).getPath().replace("_planks", "");
		Block own = com.jaymoskingdoms.carpentry.Carpentry.BLOCKS.get(wood + kind);
		return own != null ? own : com.jaymoskingdoms.carpentry.Carpentry.BLOCKS.get("oak" + kind);
	}

	/** A table two long with a bench two long down each side, on open ground near the bell; null if there's no room (this look). */
	private static @Nullable List<Piece> table(ServerLevel level, Faction f, BlockState bench, BlockState table) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < TRIES; i++) {
			BlockPos at = spot(level, f, random);
			Direction along = random.nextBoolean() ? Direction.EAST : Direction.SOUTH, side = along.getClockWise();
			if (at == null) {
				continue;
			}
			List<Piece> out = new ArrayList<>();
			for (int a = 0; a < 2; a++) {
				BlockPos t = at.relative(along, a);
				out.add(new Piece(t, table));
				out.add(new Piece(t.relative(side), bench));
				out.add(new Piece(t.relative(side.getOpposite()), bench));
			}
			if (clear(level, f, out, i < TRIES / 2, null)) {
				return out;
			}
		}
		return null;
	}

	/** A campfire with a bench drawn up to it. */
	private static @Nullable List<Piece> hearth(ServerLevel level, Faction f, BlockState bench) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < TRIES; i++) {
			BlockPos at = spot(level, f, random);
			if (at == null) {
				continue;
			}
			Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(random);
			List<Piece> out = new ArrayList<>(List.of(new Piece(at, Blocks.CAMPFIRE.defaultBlockState())));
			out.addAll(drawnUp(at, d, bench));
			if (clear(level, f, out, i < TRIES / 2, null) && nothingToBurn(level, at)) {
				return out;
			}
		}
		return null;
	}

	/** A bench drawn up to {@code fire}, on whichever side has room. */
	private static @Nullable List<Piece> bench(ServerLevel level, Faction f, BlockPos fire, BlockState bench) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			List<Piece> out = drawnUp(fire, d, bench);
			if (clear(level, f, out, false, fire)) {
				return out;
			}
		}
		return null;
	}

	private static List<Piece> drawnUp(BlockPos fire, Direction d, BlockState bench) {
		BlockPos b = fire.relative(d, 2);
		return List.of(new Piece(b, bench), new Piece(b.relative(d.getClockWise()), bench));
	}

	/** Open ground under the sky a few steps from the bell. */
	private static @Nullable BlockPos spot(ServerLevel level, Faction f, RandomSource random) {
		int dx = random.nextInt(NEAR_MOST * 2 + 1) - NEAR_MOST, dz = random.nextInt(NEAR_MOST * 2 + 1) - NEAR_MOST;
		if (Math.max(Math.abs(dx), Math.abs(dz)) < NEAR_LEAST) {
			return null;
		}
		BlockPos at = Grounded.skyGround(level, f.seat().offset(dx, 0, dz));
		return at != null && Math.abs(at.getY() - f.seat().getY()) <= 3 ? at : null;
	}

	/** No roof, tent or haystack within a few blocks of where a fire goes. */
	private static boolean nothingToBurn(ServerLevel level, BlockPos fire) {
		for (BlockPos p : BlockPos.betweenClosed(fire.offset(-1, 0, -1), fire.offset(1, 4, 1))) {
			if (level.getBlockState(p).ignitedByLava()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Every piece of {@code out} on flat ground in the open, on nothing a player put there, no crop, nobody's building and no
	 * building site; and the ground clear all round, so no door or way is blocked ({@code fire}, a fire already there, aside).
	 * {@code offPath}: not on a trodden path either.
	 */
	private static boolean clear(ServerLevel level, Faction f, List<Piece> out, boolean offPath, @Nullable BlockPos fire) {
		int y = out.getFirst().at().getY();
		Set<BlockPos> round = new HashSet<>();
		for (Piece p : out) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					round.add(p.at().offset(dx, 0, dz));
				}
			}
		}
		for (BlockPos p : round) {
			if (p.equals(fire)) {
				continue;
			}
			if (!Loaded.made(level, p) || p.getY() != y || !p.equals(Grounded.skyGround(level, p))) {
				return false;
			}
			BlockState there = level.getBlockState(p), ground = level.getBlockState(p.below());
			if (!there.canBeReplaced() || !there.getFluidState().isEmpty() || Placed.any(level, p) || Placed.any(level, p.below())
				|| ground.is(Blocks.FARMLAND)) {
				return false;
			}
		}
		for (Piece p : out) {
			BlockState ground = level.getBlockState(p.at().below());
			if (!ground.isFaceSturdy(level, p.at().below(), Direction.UP) && !ground.is(Blocks.DIRT_PATH) || offPath && ground.is(Blocks.DIRT_PATH)
				|| ground.is(BlockTags.LEAVES)) {
				return false;
			}
		}
		Works.Site site = Works.of(level.getServer(), f.id());
		BlockPos middle = out.getFirst().at();
		for (Works.Built b : site.built()) {
			if (inside(middle, b.min(), b.max(), 2) && !b.entry().equals("road")) {
				return false;
			}
		}
		for (Works.Plot p : site.plots()) {
			if (inside(middle, p.min(), p.max(), 2)) {
				return false;
			}
		}
		return site.projects().stream().noneMatch(p -> p.origin().closerThan(middle, 20.0));
	}

	private static boolean inside(BlockPos p, BlockPos min, BlockPos max, int margin) {
		return p.getX() >= min.getX() - margin && p.getX() <= max.getX() + margin && p.getZ() >= min.getZ() - margin && p.getZ() <= max.getZ() + margin;
	}

	// ---- setting it out -------------------------------------------------------------------------------------------------

	/** One think of the builder's; false once it's done, or can't be. */
	private static boolean step(ServerLevel level, Faction f, Job j, long now) {
		Mob b = j.builder.mob();
		if (!b.isAlive() || b.isRemoved() || b.hurtTime > 0 || b.getTarget() != null || b.isSleeping() || now - j.started > GIVE_UP
			|| !Economy.atPeace(level.getServer(), f)) {
			return false;
		}
		if (!j.loaded) {
			BlockPos depot = Builders.depot(f);
			if (!Courses.there(b, depot, depot, Construction.DEPOT_REACH)) {
				return walk(b, depot, Construction.DEPOT_REACH);
			}
			// (paid for from the store, all of it or none)
			if (!has(level, f, j.logs)) {
				return false;
			}
			if (j.coal && Storage.take(level, f, s -> s.is(net.minecraft.tags.ItemTags.COALS), 1).isEmpty()) {
				return false;
			}
			Item log = Production.logItem(level, f);
			j.builder.setCarried(Storage.take(level, f, log, j.logs));
			j.builder.setTask("setting out benches");
			level.playSound(null, depot, net.minecraft.sounds.SoundEvents.BARREL_OPEN, SoundSource.NEUTRAL, 0.5F, 1.0F);
			j.loaded = true;
			Courses.fresh(b);
			return true;
		}
		Piece p = j.pieces.get(j.laid);
		if (b.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p.at())) > REACH * REACH) {
			return walk(b, p.at(), REACH);
		}
		b.getNavigation().stop();
		b.getLookControl().setLookAt(p.at().getX() + 0.5, p.at().getY() + 0.5, p.at().getZ() + 0.5);
		if (now < j.nextAt) {
			return true;
		}
		BlockState there = level.getBlockState(p.at());
		if (!there.canBeReplaced() || Placed.any(level, p.at())) {
			// (something's been put there since: left be)
			return false;
		}
		if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(p.at()), LivingEntity::isAlive).isEmpty()) {
			// (somebody's stood there: he waits for them; himself, he steps back)
			if (b.getBoundingBox().intersects(new AABB(p.at()))) {
				BlockPos off = p.at().relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()), 2);
				b.getNavigation().moveTo(off.getX() + 0.5, off.getY(), off.getZ() + 0.5, 1.0);
			}
			return true;
		}
		if (j.laid == 0) {
			var chunk = level.getChunkAt(f.seat());
			chunk.setAttached(DONE, chunk.getAttachedOrElse(DONE, 0) | j.which);
		}
		level.setBlock(p.at(), Block.updateFromNeighbourShapes(p.state(), level, p.at()), Block.UPDATE_ALL);
		b.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		SoundType sound = p.state().getSoundType();
		level.playSound(null, p.at(), sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
		j.laid++;
		j.nextAt = now + PLACE_TICKS;
		// (what he's carrying goes down as it's used, and is gone with the last piece)
		int left = j.laid >= j.pieces.size() ? 0 : Math.max(1, j.logs - j.logs * j.laid / j.pieces.size());
		ItemStack load = j.builder.carried();
		if (left == 0) {
			j.builder.setCarried(ItemStack.EMPTY);
		} else if (load.getCount() > left) {
			j.builder.setCarried(load.copyWithCount(left));
		}
		if (left == 0) {
			SitDownTalks.lookAgain(f);
			TownFiresides.lookAgain(f);
			return false;
		}
		return true;
	}

	private static boolean walk(Mob b, BlockPos to, double arrive) {
		if (Courses.noWay(b, to, to, arrive)) {
			return false;
		}
		Courses.keep(b, to, WALK, 1);
		return true;
	}
}
