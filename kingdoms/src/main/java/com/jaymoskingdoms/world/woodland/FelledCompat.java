package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.fight.blasts.FarHeard;
import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.reflect.Method;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.joml.Vector3d;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.628) Andy: "https://www.curseforge.com/minecraft/mc-mods/felled ... it captures what i wanted for our trees". Felled
 * (Raiiiden, all rights reserved, shipped unchanged from CurseForge with its Zarith physics library) brings a tree down as
 * a real rigid body: it tips over its stump, rolls, snaps on a hard landing, floats, and can be stood on. When it's in the
 * pack, a player's chopping still goes through ours (the cut through the trunk, its cracks and creaks, the stump, a
 * woodcutter's credit: {@link Felling}), but the stroke that cuts it through hands the tree to Felled's
 * {@code FellingHandler.fellFrom} instead of our {@link FallingTree}, pushed the way its notch chose.
 * Everything else that brings trees down (blasts, giants, tornadoes, gatherers, Grimsby's axe) stays ours. Called by
 * reflection only, so Kingdoms runs the same without it.
 */
public final class FelledCompat {
	private static boolean looked;
	private static @Nullable Method fellFrom;

	private FelledCompat() {
	}

	// ---- (0.7.638) knocking on ------------------------------------------------------------------------------------------

	/**
	 * (0.7.638) Andy: "the felled trees NEED to knock each other over still". Since 0.7.628 a player's tree comes down as
	 * Felled's rigid body, and Jolt only ever sees a standing tree as solid blocks, so it came to rest leaning on the next
	 * tree instead of knocking it over the way ours do ({@link FallingTree#knock}). Each tick, a Felled tree still moving
	 * (its top at least {@link #KNOCK_SPEED} blocks a tick, this tick or the last) looks just ahead of each of its logs
	 * along the way it's going ({@link #KNOCK_AHEAD}), and the block under that; a log of a natural tree there, any size,
	 * goes over that way ({@link Trees#knock}: as one of ours, which knocks on in turn); never the stump it was cut from.
	 * Andy: "they should crash through what they hit, one time and straight to the ground". A tree that stopped short,
	 * still leaning with its top {@link #LEANING} blocks or more over its stump, knocks over the tree it rests on too,
	 * for its first {@link #LEAN_LOOK} ticks: slowed to nothing by what it struck, it had stayed propped there.
	 */
	static final double KNOCK_SPEED = 0.06, LEANING = 2.5;
	static final int LEAN_LOOK = 600;
	static final double[] KNOCK_AHEAD = {0.0, 0.6, 1.1};
	/** How far (blocks, sideways) round where its trunk first stood counts as its own stump. */
	static final double STUMP = 1.6;
	/** How far back (blocks) from the trunk Felled is told the stroke came from, when the cut chose the way it falls. */
	static final double PUSH_FROM = 2.0;
	/**
	 * Its landing (the ground's answer, {@link Felling#landed}): once its top has gone at least {@link #FALLING} blocks a
	 * tick, the first tick it's down to {@link #STILL} or less.
	 */
	static final double FALLING = 0.15, STILL = 0.03;

	/** Felled's trees in loaded levels. */
	private static final Set<Entity> TREES = Collections.newSetFromMap(new WeakHashMap<>());
	/** What each was doing last tick. */
	private static final Map<Entity, Motion> MOTION = new WeakHashMap<>();

	private static final class Motion {
		@Nullable Vec3 top, stump, way;
		double speed;
		/** How many logs it had when last counted ({@code -1}: not yet). */
		int logs = -1;
		/** It has been falling fast, and has landed (once). */
		boolean falling, landed;
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (loaded() && groups() && treeClass.isInstance(entity)) {
				TREES.add(entity);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			TREES.remove(entity);
			MOTION.remove(entity);
		});
		ServerTickEvents.END_SERVER_TICK.register(FelledCompat::knockOn);
	}

	private static void knockOn(MinecraftServer server) {
		if (TREES.isEmpty()) {
			return;
		}
		for (Entity tree : List.copyOf(TREES)) {
			if (!tree.isAlive() || !(tree.level() instanceof ServerLevel level)) {
				TREES.remove(tree);
				MOTION.remove(tree);
				continue;
			}
			try {
				knockOn(level, tree);
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't knock on from Felled's tree", e);
				TREES.remove(tree);
			}
		}
	}

	/** {@code tree} (Felled's) knocks over a standing tree just ahead of its moving logs, if there is one. */
	private static void knockOn(ServerLevel level, Entity tree) throws ReflectiveOperationException {
		Motion m = MOTION.computeIfAbsent(tree, t -> new Motion());
		Vec3 top = (Vec3)mTop.invoke(tree);
		if (m.stump == null) {
			m.stump = (Vec3)mStart.invoke(tree);
		}
		if (m.top == null) {
			m.logs = logs(tree);
		}
		double speed = m.top == null ? 0.0 : top.distanceTo(m.top);
		double was = m.speed;
		if (speed >= KNOCK_SPEED) {
			// Andy, downed by a tree out of nowhere while chopping up one he'd felled half a minute before
			// ("what hit me here?"). Felled's trunkTop is its middle log, not a fixed point: chop a log off a tree lying
			// still and the middle moves along the trunk a block or so in one tick. That read as the tree moving fast,
			// so it knocked over the standing tree beside it, which came down on him. A tree that lost logs since we
			// last counted hasn't moved: start again from where its middle is now.
			int logs = logs(tree);
			if (m.logs >= 0 && logs != m.logs) {
				m.logs = logs;
				m.top = top;
				m.speed = 0.0;
				return;
			}
			m.logs = logs;
		}
		if (m.top != null && speed >= KNOCK_SPEED) {
			Vec3 flat = new Vec3(top.x - m.top.x, 0.0, top.z - m.top.z);
			if (flat.lengthSqr() > 1.0E-6) {
				m.way = flat.normalize();
			}
		}
		m.top = top;
		m.speed = speed;
		if (speed >= FALLING) {
			m.falling = true;
		} else if (m.falling && !m.landed && speed <= STILL) {
			m.landed = true;
			landed(level, tree);
		}
		boolean leaning = tree.tickCount < LEAN_LOOK && top.y - m.stump.y >= LEANING;
		if (m.way == null && leaning) {
			// (stopped before it ever got going: it leans the way its top lies from its stump)
			Vec3 lay = new Vec3(top.x - m.stump.x, 0.0, top.z - m.stump.z);
			if (lay.lengthSqr() > 0.04) {
				m.way = lay.normalize();
			}
		}
		if (m.way == null || (Math.max(speed, was) < KNOCK_SPEED && !leaning)) {
			return;
		}
		Object grid = mGrid.invoke(tree);
		IntList ids = (IntList)mLiveIds.invoke(grid);
		List<Vec3> logs = new ArrayList<>();
		Vector3d at = new Vector3d();
		for (int i = 0; i < ids.size(); i++) {
			int id = ids.getInt(i);
			BlockState state = (BlockState)mState.invoke(grid, id);
			if (state != null && state.is(BlockTags.LOGS)) {
				mCellToWorld.invoke(tree, id, at);
				logs.add(new Vec3(at.x, at.y, at.z));
			}
		}
		if (logs.isEmpty()) {
			return;
		}
		float heading = (float)Math.atan2(m.way.z, m.way.x);
		heading = Math.round(heading / Mth.HALF_PI) * Mth.HALF_PI;
		for (Vec3 log : logs) {
			for (double ahead : KNOCK_AHEAD) {
				BlockPos ahead0 = BlockPos.containing(log.x + m.way.x * ahead, log.y, log.z + m.way.z * ahead);
				for (BlockPos pos : new BlockPos[] {ahead0, ahead0.below()}) {
					double sx = pos.getX() + 0.5 - m.stump.x, sz = pos.getZ() + 0.5 - m.stump.z;
					if (sx * sx + sz * sz < STUMP * STUMP || !level.getBlockState(pos).is(BlockTags.LOGS)) {
						continue;
					}
					// (a Felled tree is always one a player cut: what it knocks over is their doing, FallingTree#byPlayer)
					if (Trees.knock(level, pos, heading, null, Trees.FELL_MOST, 0.0F, true) > 0) {
						TreeDeeds.knocked(level, pos);
						level.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 1.4F, 0.5F);
						level.playSound(null, pos, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.2F, 0.6F);
					}
				}
			}
		}
	}

	/** Felled's {@code tree} struck the ground: where its logs lie, and its leaves, for {@link Felling#landed}. */
	private static void landed(ServerLevel level, Entity tree) throws ReflectiveOperationException {
		Object grid = mGrid.invoke(tree);
		IntList ids = (IntList)mLiveIds.invoke(grid);
		List<Vec3> logs = new ArrayList<>();
		BlockState leaf = null;
		Vector3d at = new Vector3d();
		for (int i = 0; i < ids.size(); i++) {
			int id = ids.getInt(i);
			BlockState state = (BlockState)mState.invoke(grid, id);
			if (state == null) {
				continue;
			}
			if (state.is(BlockTags.LOGS)) {
				mCellToWorld.invoke(tree, id, at);
				logs.add(new Vec3(at.x, at.y, at.z));
			} else if (leaf == null && state.is(BlockTags.LEAVES)) {
				leaf = state;
			}
		}
		Felling.landed(level, logs, leaf);
		// heard far off (FarHeard), from the middle of its logs
		if (!logs.isEmpty()) {
			Vec3 middle = Vec3.ZERO;
			for (Vec3 log : logs) {
				middle = middle.add(log);
			}
			FarHeard.thud(level, middle.scale(1.0 / logs.size()), logs.size());
		}
	}

	/** Felled's trees in {@code level} (those loaded), for {@link TreeDeeds}. */
	static List<Entity> trees(ServerLevel level) {
		List<Entity> out = new ArrayList<>();
		for (Entity tree : TREES) {
			if (tree.isAlive() && tree.level() == level) {
				out.add(tree);
			}
		}
		return out;
	}

	/** Whether Felled is loaded (and its felling found). */
	public static boolean loaded() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("felled")) {
				try {
					fellFrom = Class.forName("com.raiiiden.felled.event.FellingHandler")
						.getMethod("fellFrom", ServerLevel.class, BlockPos.class, net.minecraft.world.entity.player.Player.class, Vec3.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Felled is loaded but its felling wasn't found; trees fall our way", e);
				}
			}
		}
		return fellFrom != null;
	}

	/**
	 * {@code player}'s stroke at {@code cut} fells the tree (its {@code logs} over the cut, already standing on its stump):
	 * Felled takes it, as it would a log broken whole. Any chopped logs in it are made whole again first (Felled only knows
	 * logs). Felled pushes a tree over away from where its stroke came from: from {@code way}'s other side when the cut
	 * chose its way ({@link Felling#way}), else from the player. How many logs came down, or 0 if Felled didn't take it
	 * (too big for it, no physics): then the tree is left standing, for ours to fell.
	 */
	static int fell(ServerLevel level, BlockPos cut, List<BlockPos> logs, ServerPlayer player, @Nullable Float way) {
		if (!loaded()) {
			return 0;
		}
		mend(level, cut);
		for (BlockPos p : logs) {
			mend(level, p);
		}
		Vec3 from = player.getEyePosition();
		if (way != null) {
			from = new Vec3(cut.getX() + 0.5 - Mth.cos(way) * PUSH_FROM, player.getEyeY(), cut.getZ() + 0.5 - Mth.sin(way) * PUSH_FROM);
		}
		Felling.flush(level, Trees.leavesOf(level, logs));
		int felled;
		try {
			felled = (int)fellFrom.invoke(null, level, cut, player, from);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Felled couldn't fell the tree at {}; it falls our way", cut, e);
			return 0;
		}
		if (felled > 0 && level.getBlockState(cut).is(BlockTags.LOGS)) {
			level.destroyBlock(cut, true, player);
		}
		return felled;
	}

	/**
	 * (0.7.628) Andy: "so if a player cuts a tree down and a giant tried to grab it it wouldnt work?" The nearest tree Felled
	 * brought down within {@code reach} of {@code at}, of no more than {@code mostLogs} logs, for a giant's grab; null if none.
	 */
	static @Nullable Entity near(ServerLevel level, Vec3 at, double reach, int mostLogs) {
		if (!loaded() || !groups()) {
			return null;
		}
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		// (its own box may be only its middle: Zarith's solid bounds are the whole tree)
		for (Entity e : level.getEntities((Entity)null, new AABB(at, at).inflate(reach + REACH_MORE), e -> e.isAlive() && treeClass.isInstance(e))) {
			double d = bounds(e).distanceToSqr(at);
			if (d <= reach * reach && d < bestD && logs(e) > 0 && logs(e) <= mostLogs) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/**
	 * (0.7.628) Felled's {@code tree} made one of ours ({@link FallingTree#adopt}), so a giant can hold and throw it: its blocks
	 * as they stood (Felled keeps them in the tree's own upright grid), turned the way its trunk lay. Felled's is gone.
	 */
	static @Nullable FallingTree adopt(ServerLevel level, Entity tree) {
		try {
			Object grid = mGrid.invoke(tree);
			IntList ids = (IntList)mLiveIds.invoke(grid);
			List<BlockState> states = new ArrayList<>();
			List<int[]> at = new ArrayList<>();
			int footY = Integer.MAX_VALUE, footX = 0, footZ = 0, top = Integer.MIN_VALUE;
			for (int i = 0; i < ids.size(); i++) {
				int id = ids.getInt(i);
				BlockState state = (BlockState)mState.invoke(grid, id);
				int[] xyz = {(int)mX.invoke(grid, id), (int)mY.invoke(grid, id), (int)mZ.invoke(grid, id)};
				if (state == null || state.isAir()) {
					continue;
				}
				states.add(state);
				at.add(xyz);
				if (state.is(BlockTags.LOGS)) {
					if (xyz[1] < footY) {
						footY = xyz[1];
						footX = xyz[0];
						footZ = xyz[2];
					}
					top = Math.max(top, xyz[1]);
				}
			}
			if (footY == Integer.MAX_VALUE) {
				return null;
			}
			int middle = footY + (top - footY + 1) / 2;
			List<FallingTree.Piece> pieces = new ArrayList<>();
			for (int i = 0; i < states.size(); i++) {
				int[] xyz = at.get(i);
				pieces.add(new FallingTree.Piece(Block.getId(states.get(i)), xyz[0] - footX, xyz[1] - middle, xyz[2] - footZ));
			}
			Vec3 lay = (Vec3)mTrunk.invoke(tree);
			float heading = lay.horizontalDistanceSqr() < 1.0E-4 ? 0.0F : (float)Math.atan2(lay.z, lay.x);
			Vec3 from = bounds(tree).getCenter();
			FallingTree ours = FallingTree.adopt(level, from, pieces, heading);
			if (ours != null) {
				tree.discard();
			}
			return ours;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't take Felled's tree for a giant", e);
			return null;
		}
	}

	/** How much further than a giant's reach to look for a Felled tree's middle. */
	private static final double REACH_MORE = 16.0;

	private static AABB bounds(Entity tree) {
		try {
			return (AABB)mBounds.invoke(tree);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return tree.getBoundingBox();
		}
	}

	/** How many logs Felled's {@code tree} still has. */
	private static int logs(Entity tree) {
		try {
			Object grid = mGrid.invoke(tree);
			IntList ids = (IntList)mLiveIds.invoke(grid);
			int n = 0;
			for (int i = 0; i < ids.size(); i++) {
				if (((BlockState)mState.invoke(grid, ids.getInt(i))).is(BlockTags.LOGS)) {
					n++;
				}
			}
			return n;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	// ---- Sable Trees picks: rot, log hooks, saws -----------------------------------------------------------------------

	private static boolean lookedBodies;
	private static @Nullable Method mCellAt, mSetCell, mBody, mMass, mImpulse, mVelocity, mActivate;

	/** Zarith's cells and bodies, for rot, log hooks and saws. */
	private static boolean bodies() {
		if (!lookedBodies) {
			lookedBodies = true;
			if (!loaded() || !groups()) {
				return false;
			}
			try {
				Class<?> group = Class.forName("com.raiiiden.zarith.group.BlockGroupEntity");
				Class<?> body = Class.forName("com.raiiiden.zarith.core.physics.PhysicsBody");
				mCellAt = group.getMethod("cellAt", double.class, double.class, double.class);
				mSetCell = group.getMethod("setCellState", ServerLevel.class, int.class, BlockState.class);
				mBody = group.getMethod("body");
				mMass = group.getMethod("mass");
				mImpulse = body.getMethod("addImpulse", float.class, float.class, float.class, double.class, double.class, double.class);
				mVelocity = body.getMethod("linearVelocity", org.joml.Vector3f.class);
				mActivate = body.getMethod("activate");
			} catch (ReflectiveOperationException | LinkageError e) {
				mCellAt = null;
				JaymosKingdoms.LOGGER.warn("Zarith's cells weren't found; Felled's trees don't rot, hook or saw", e);
			}
		}
		return mCellAt != null;
	}

	/** Whether {@code e} is one of Felled's trees. */
	static boolean isTree(Entity e) {
		return loaded() && groups() && treeClass.isInstance(e);
	}

	/** One of a Felled tree's log cells. */
	record Cell(Entity tree, int id) {
	}

	/** The log cell of a Felled tree that {@code at} is in; null if none. */
	static @Nullable Cell logAt(ServerLevel level, Vec3 at) {
		if (!bodies()) {
			return null;
		}
		for (Entity tree : trees(level)) {
			if (!bounds(tree).inflate(0.5).contains(at)) {
				continue;
			}
			try {
				int id = (int)mCellAt.invoke(tree, at.x, at.y, at.z);
				if (id >= 0 && state(tree, id).is(BlockTags.LOGS)) {
					return new Cell(tree, id);
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				return null;
			}
		}
		return null;
	}

	/** What's in {@code tree}'s cell {@code id} (air once it's gone). */
	static BlockState state(Entity tree, int id) {
		try {
			Object grid = mGrid.invoke(tree);
			BlockState state = (BlockState)mState.invoke(grid, id);
			return state == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : state;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		}
	}

	/** Where {@code cell}'s middle is now; null once its tree is gone. */
	static @Nullable Vec3 at(Cell cell) {
		if (!cell.tree().isAlive() || !bodies()) {
			return null;
		}
		try {
			Vector3d at = new Vector3d();
			mCellToWorld.invoke(cell.tree(), cell.id(), at);
			return new Vec3(at.x, at.y, at.z);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Puts {@code state} in {@code tree}'s cell {@code id} (air takes the cell out). */
	static boolean setCell(ServerLevel level, Entity tree, int id, BlockState state) {
		if (!bodies()) {
			return false;
		}
		try {
			mSetCell.invoke(tree, level, id, state);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't change a cell of Felled's tree", e);
			return false;
		}
	}

	/** Every log cell of {@code tree}. */
	static List<Integer> logCells(Entity tree) {
		List<Integer> out = new ArrayList<>();
		try {
			Object grid = mGrid.invoke(tree);
			IntList ids = (IntList)mLiveIds.invoke(grid);
			for (int i = 0; i < ids.size(); i++) {
				if (((BlockState)mState.invoke(grid, ids.getInt(i))).is(BlockTags.LOGS)) {
					out.add(ids.getInt(i));
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// none
		}
		return out;
	}

	/**
	 * A log hook pulls {@code cell} toward {@code way} (length 1): enough push at that cell each tick to bring it up to
	 * {@code speed} blocks a second that way, at most {@code most} blocks a second gained a tick, all of it less the more
	 * logs past {@code fullLogs} the tree has. False if it couldn't be pushed.
	 */
	static boolean pull(Cell cell, Vec3 way, double speed, double most, int fullLogs) {
		Vec3 at = at(cell);
		if (at == null) {
			return false;
		}
		try {
			Object body = mBody.invoke(cell.tree());
			if (body == null) {
				return false;
			}
			float mass = (float)mMass.invoke(cell.tree());
			int logs = Math.max(1, logCells(cell.tree()).size());
			double share = Math.min(1.0, (double)fullLogs / logs);
			org.joml.Vector3f v = (org.joml.Vector3f)mVelocity.invoke(body, new org.joml.Vector3f());
			double along = v.x * way.x + v.y * way.y + v.z * way.z;
			double gain = Mth.clamp(speed * share - along, 0.0, most * share);
			if (gain <= 0.0) {
				return true;
			}
			double impulse = mass * gain;
			mActivate.invoke(body);
			mImpulse.invoke(body, (float)(way.x * impulse), (float)(way.y * impulse), (float)(way.z * impulse), at.x, at.y, at.z);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** {@code tree} crumbles away (rotted): dust of its wood, and it's gone. */
	static void crumble(ServerLevel level, Entity tree) {
		List<Integer> logs = logCells(tree);
		for (int i = 0; i < logs.size(); i += 2) {
			Vec3 at = at(new Cell(tree, logs.get(i)));
			if (at != null) {
				level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
					state(tree, logs.get(i))), at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.02);
			}
		}
		level.playSound(null, tree.getX(), tree.getY(), tree.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
		tree.discard();
	}

	/** {@code tree}'s bark sloughs off as it rots: every log cell stripped. */
	static void strip(ServerLevel level, Entity tree) {
		if (!bodies()) {
			return;
		}
		for (int id : logCells(tree)) {
			BlockState stripped = TrunkRot.stripped(state(tree, id));
			if (stripped != null) {
				setCell(level, tree, id, stripped);
			}
		}
	}

	private static boolean lookedGroups;
	private static @Nullable Class<?> treeClass;
	private static @Nullable Method mGrid, mLiveIds, mState, mX, mY, mZ, mTrunk, mBounds, mTop, mStart, mCellToWorld;

	/** Felled's tree and Zarith's block grid, for giants. */
	private static boolean groups() {
		if (!lookedGroups) {
			lookedGroups = true;
			try {
				treeClass = Class.forName("com.raiiiden.felled.entity.FallingTreeEntity");
				Class<?> grid = Class.forName("com.raiiiden.zarith.group.BlockGrid");
				mGrid = treeClass.getMethod("grid");
				mTrunk = treeClass.getMethod("trunkDirection");
				mBounds = treeClass.getMethod("solidBounds");
				mTop = treeClass.getMethod("trunkTop");
				mStart = treeClass.getMethod("trunkStart");
				mCellToWorld = treeClass.getMethod("cellToWorld", int.class, Vector3d.class);
				mLiveIds = grid.getMethod("liveIds");
				mState = grid.getMethod("state", int.class);
				mX = grid.getMethod("x", int.class);
				mY = grid.getMethod("y", int.class);
				mZ = grid.getMethod("z", int.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				treeClass = null;
				JaymosKingdoms.LOGGER.warn("Felled's trees weren't found; giants can't take them", e);
			}
		}
		return treeClass != null;
	}

	/** A chopped log back to the whole log it was. */
	private static void mend(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.is(ChoppedLog.BLOCK)) {
			level.setBlock(pos, ChoppedLog.real(level, pos, state), Block.UPDATE_ALL);
		}
	}
}
