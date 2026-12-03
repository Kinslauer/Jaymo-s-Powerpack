package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Corpses;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): bodies "should be able to block paths, giving dragging bodies more of a reason", and of how solid:
 * "You can't walk through. A single body you climb over slowly; a heap, or a big body (horse, bear), needs a jump", "you
 * should be able to vault like fences instead of a jump"; mobs and villagers walk round them; small bodies (chickens,
 * rabbits) don't block.
 * <p>
 * A dead body (a corpse lying as a ragdoll) is solid to the living as its points are (each a box), so a walker steps up
 * onto a lone body and goes over it at {@link #CLIMB_SPEED} of its pace, and is stopped by a heap (a body lying on
 * another) or a big body ({@link #BIG} wide or more): it can't step up those, only jump them, or vault them (Jaymo's
 * Powers' vault sees them through {@link #vaultable}). The one dragging a body isn't stopped by it. Bodies carried,
 * slung, pinned to a wall or on a hook don't block, nor do the downed and the knocked limp (they get up again).
 * <p>
 * Players are stopped by their own game (their client moves them; the server takes where they say they are), mobs by
 * the server. Mobs' paths go round bodies ({@link #onBody}): a body's ground is a danger to a walking mob's path finder,
 * crossed only when there's no other way (guards still go to bodies to clear them).
 */
public final class BodyBlocks {
	/** Each point of a body is solid as a box this share of its size (as bodies are to each other). */
	private static final double SHARE = 0.9;
	/** A body whose standing size is under this both ways (blocks) is walked over: chickens, rabbits, cats. */
	private static final float SMALL = 0.9F;
	/** A body this wide standing (blocks) or more is a big one, jumped, not stepped up: horses, bears. */
	private static final float BIG = 1.2F;
	/** How far from its entity a body's points can lie (blocks), for finding the bodies near a walker. */
	private static final double REACH = 2.5;
	/** A body whose middle lies this much higher (blocks) than another's under it is lying on it: a heap. */
	private static final double HEAP_RISE = 0.1;
	/** How far two bodies' lengths must lie across each other (blocks, along the ground) to be one on the other. */
	private static final double HEAP_OVERLAP = 0.1;
	/** A walker standing on a body goes at this share of its pace. */
	public static final float CLIMB_SPEED = 0.5F;
	/** How near a body's top a walker's feet are (blocks) to be standing on it. */
	private static final double ON_GAP = 0.06;
	/** How often (ticks) the server notes which ground bodies lie on, for paths. */
	private static final int CELLS_EVERY = 20;

	private BodyBlocks() {
	}

	/** Whether bodies stop {@code mover} here: the living, not a body itself, moved by this side. */
	private static boolean stopped(Entity mover) {
		if (!(mover instanceof LivingEntity) || mover.isSpectator() || mover.noPhysics || !mover.isAlive()
			|| MobRagdolls.isLimp(mover) || LivingRagdolls.isLimp(mover) || LevelRagdollWorld.downed(mover)) {
			return false;
		}
		// (a player's own client stops them, and a horse they ride: the server going over the same bodies as it
		// knows them would only set them back where they'd already gone)
		return mover.level().isClientSide() || !(mover instanceof Player) && !(mover.getControllingPassenger() instanceof Player);
	}

	/** Whether {@code body} lies where it blocks the living: on the ground, not carried, hung or pinned. */
	private static boolean blocking(CorpseEntity body) {
		return body.isAlive() && !body.isPassenger() && body.carrier() == null && body.pinned() < 0 && !body.onHook();
	}

	/** Under {@link #SMALL} both ways standing: walked over. */
	private static boolean small(RagdollRig rig) {
		return rig.width < SMALL && rig.height < SMALL;
	}

	/** A body near a walker as this side knows it. */
	private record Body(CorpseEntity entity, LevelRagdollWorld.Laid laid, double minX, double minZ, double maxX, double maxZ,
		double middle, boolean[] tall) {
	}

	/** The bodies near {@code area} that block {@code mover}, each marked tall if it's big or in a heap. */
	private static List<Body> near(Level level, @Nullable Entity mover, AABB area) {
		List<Body> found = new ArrayList<>();
		for (CorpseEntity corpse : level.getEntitiesOfClass(CorpseEntity.class, area.inflate(REACH),
			c -> blocking(c) && (mover == null || c.dragger() != mover))) {
			LevelRagdollWorld.Laid laid = LevelRagdollWorld.laid(corpse);
			if (laid == null || small(laid.rig())) {
				continue;
			}
			double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
			double[] xyz = laid.xyz();
			for (int i = 0; i < laid.rig().count; i++) {
				if (Double.isNaN(xyz[i * 3 + 1])) {
					continue;
				}
				double r = laid.rig().radius[i] * SHARE;
				minX = Math.min(minX, xyz[i * 3] - r);
				maxX = Math.max(maxX, xyz[i * 3] + r);
				minZ = Math.min(minZ, xyz[i * 3 + 2] - r);
				maxZ = Math.max(maxZ, xyz[i * 3 + 2] + r);
			}
			if (minX > maxX) {
				continue;
			}
			found.add(new Body(corpse, laid, minX, minZ, maxX, maxZ, laid.middleY(), new boolean[] {laid.rig().width >= BIG}));
		}
		// a heap: two bodies lying across each other, one's middle higher than the other's
		for (int a = 0; a < found.size(); a++) {
			Body one = found.get(a);
			for (int b = a + 1; b < found.size(); b++) {
				Body two = found.get(b);
				double acrossX = Math.min(one.maxX, two.maxX) - Math.max(one.minX, two.minX);
				double acrossZ = Math.min(one.maxZ, two.maxZ) - Math.max(one.minZ, two.minZ);
				if (acrossX > HEAP_OVERLAP && acrossZ > HEAP_OVERLAP && Math.abs(one.middle - two.middle) > HEAP_RISE) {
					one.tall[0] = true;
					two.tall[0] = true;
				}
			}
		}
		return found;
	}

	/**
	 * (Entity.collide, through the mixin) {@code others}, the entities' shapes {@code mover} runs into this move in
	 * {@code area}, with the bodies' it can't go through. Notes on {@code mover} how high it may step up this move
	 * (below the lowest top of a heap or big body in its way) and whether it's standing on a body.
	 */
	public static List<VoxelShape> collisions(Entity mover, AABB area, List<VoxelShape> others) {
		if (!(mover instanceof BodyWalker walker)) {
			return others;
		}
		walker.jaymoskitchen$setStepCap(Float.NaN);
		if (!stopped(mover)) {
			return others;
		}
		List<Body> bodies = near(mover.level(), mover, area);
		if (bodies.isEmpty()) {
			return others;
		}
		AABB own = mover.getBoundingBox();
		AABB inside = own.deflate(1.0E-3);
		double feet = own.minY;
		double cap = Double.NaN;
		boolean on = false;
		List<VoxelShape> out = new ArrayList<>(others);
		for (Body body : bodies) {
			double[] xyz = body.laid.xyz();
			RagdollRig rig = body.laid.rig();
			for (int i = 0; i < rig.count; i++) {
				double r = rig.radius[i] * SHARE, x = xyz[i * 3], y = xyz[i * 3 + 1], z = xyz[i * 3 + 2];
				if (r <= 0.0 || Double.isNaN(y)) {
					continue;
				}
				AABB box = new AABB(x - r, y - r, z - r, x + r, y + r, z + r);
				boolean under = box.minX < own.maxX && box.maxX > own.minX && box.minZ < own.maxZ && box.maxZ > own.minZ;
				if (under && Math.abs(box.maxY - feet) <= ON_GAP) {
					on = true;
				}
				// (a body that came down on the walker: it gets out of it, not stuck in it)
				if (!box.intersects(area) || box.intersects(inside)) {
					continue;
				}
				out.add(Shapes.create(box));
				if (body.tall[0] && box.maxY > feet + 0.02) {
					double up = box.maxY - feet - 0.02;
					cap = Double.isNaN(cap) ? up : Math.min(cap, up);
				}
			}
		}
		if (!Double.isNaN(cap)) {
			walker.jaymoskitchen$setStepCap((float) Math.max(0.0, cap));
		}
		if (on) {
			walker.jaymoskitchen$setOnBodyAt(mover.tickCount);
		}
		return out;
	}

	/** (Entity.move, through the mixin) {@code factor}, the ground's pace for {@code mover}, slowed if it's on a body. */
	public static float speedFactor(Entity mover, float factor) {
		if (mover instanceof BodyWalker walker && mover.tickCount - walker.jaymoskitchen$onBodyAt() <= 1
			&& mover.tickCount >= walker.jaymoskitchen$onBodyAt()) {
			return factor * CLIMB_SPEED;
		}
		return factor;
	}

	/**
	 * Whether a heap of bodies or a big body is in {@code box} (Jaymo's Powers' vault: what's waist-high ahead to go
	 * over). A lone body lying flat is stepped over, not vaulted.
	 */
	public static boolean vaultable(Level level, Entity mover, AABB box) {
		for (Body body : near(level, mover, box)) {
			if (!body.tall[0]) {
				continue;
			}
			double[] xyz = body.laid.xyz();
			RagdollRig rig = body.laid.rig();
			for (int i = 0; i < rig.count; i++) {
				double r = rig.radius[i] * SHARE, x = xyz[i * 3], y = xyz[i * 3 + 1], z = xyz[i * 3 + 2];
				if (r > 0.0 && !Double.isNaN(y) && new AABB(x - r, y - r, z - r, x + r, y + r, z + r).intersects(box)) {
					return true;
				}
			}
		}
		return false;
	}

	// ---- paths ------------------------------------------------------------------------------------------------------

	/** By dimension: the ground (block cells, as BlockPos.asLong) that bodies lie on, as the server last noted it. */
	private static final Map<ResourceKey<Level>, LongSet> CELLS = new ConcurrentHashMap<>();

	/** Whether a body lies in cell {@code x y z} of {@code level} (a walking mob's path goes round it). */
	public static boolean onBody(Level level, int x, int y, int z) {
		LongSet cells = CELLS.get(level.dimension());
		return cells != null && !cells.isEmpty() && cells.contains(BlockPos.asLong(x, y, z));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BodyBlocks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CELLS.clear());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CELLS_EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			LongSet cells = new LongOpenHashSet();
			for (CorpseEntity corpse : level.getEntities(Corpses.CORPSE, BodyBlocks::blocking)) {
				// (one being dragged moves: its dragger and the rest go round it as they meet it)
				if (corpse.dragger() != null) {
					continue;
				}
				LevelRagdollWorld.Laid laid = LevelRagdollWorld.laid(corpse);
				if (laid == null || small(laid.rig())) {
					continue;
				}
				double[] xyz = laid.xyz();
				for (int i = 0; i < laid.rig().count; i++) {
					if (!Double.isNaN(xyz[i * 3 + 1])) {
						cells.add(BlockPos.asLong(Mth.floor(xyz[i * 3]), Mth.floor(xyz[i * 3 + 1]), Mth.floor(xyz[i * 3 + 2])));
					}
				}
			}
			if (cells.isEmpty()) {
				CELLS.remove(level.dimension());
			} else {
				CELLS.put(level.dimension(), LongSets.unmodifiable(cells));
			}
		}
	}
}
