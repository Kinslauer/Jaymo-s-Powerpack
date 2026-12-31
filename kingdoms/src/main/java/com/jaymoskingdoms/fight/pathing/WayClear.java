package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Arrests;
import com.jaymoskingdoms.Assault;
import com.jaymoskingdoms.Attention;
import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Caravans;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.KeepingCells;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Overgrowth;
import com.jaymoskingdoms.fight.combat.HeldFast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-30, a clip of Keldale): "they should be able to break or place blocks that get in their way". A villager
 * on the way home or to work, or one of our folk out of a fight, whose path keeps giving out short of there ({@link #PATIENCE})
 * opens the way where it gives out: a wall up to {@link #THICK} thick is broken through, a step is set under it at a wall
 * two high it has to get over, and a plank is laid over a gap. ({@link Unstick} never saw these: a path that gives out is
 * walked to its end, so it isn't stuck along it.)
 *
 * <p>What's broken out of a building, and steps set down, are put back once nobody is by them ({@link #MEND_TICKS}), so a
 * town isn't worn away; a wall broken {@link #LEFT_OPEN} times is left open, and the land's own (earth, leaves) isn't put
 * back. Never touched: anything near what a player placed, block entities, doors, logs, ladders, beds, anything harder than
 * {@link #HARDEST}.
 */
final class WayClear {
	/** Short of where it's going on a path that can't get there, at the end of it, for this long in all (ticks): it opens the way. */
	static final int PATIENCE = 60;
	/** After opening the way (or finding nothing to open), this long before it's tried again (ticks). */
	static final int REST = 100;
	/** At the path's end within this (blocks); a wall at most this thick; the hardest block broken (stone bricks 1.5, planks 2). */
	static final double AT_END = 1.8;
	static final int THICK = 2;
	static final float HARDEST = 3.0F;
	/** A drop this deep is a gap to lay a plank over. */
	static final int GAP = 3;
	/** Where it's going is its home or job site within this (blocks). */
	static final double OWN = 4.0;
	/** Put back after this long (ticks), once nobody is this near (blocks); broken this many times, it's left open. */
	static final long MEND_TICKS = 200L;
	static final double MEND_CLEAR = 2.0;
	static final int LEFT_OPEN = 3;
	/** A chaser's foe is at least this far (blocks); it cuts its next step this soon after the last (ticks). */
	static final double CHASE_FAR = 5.0;
	static final int CHASE_STEP = 15;

	/** One walker's patience with a path that gives out, kept with its headway. */
	static final class State {
		int waited;
		long rest;
		@Nullable BlockPos target;
	}

	private record Mend(ServerLevel level, BlockPos at, BlockState was, BlockState now, long due) {
	}

	private static final List<Mend> MENDS = new ArrayList<>();
	private static final Map<BlockPos, Integer> BROKEN = new HashMap<>();

	private WayClear() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WayClear::mend);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Mend m : MENDS) {
				putBack(m);
			}
			MENDS.clear();
			BROKEN.clear();
		});
	}

	/** Every tick of its navigation, walking or not (from {@link Unstick#shortOf}). */
	static void tick(ServerLevel level, Mob mob, PathNavigation nav, State s, double speed, int reach) {
		Path path = nav.getPath();
		BlockPos target = nav.getTargetPos();
		if (path == null || target == null || path.canReach() || path.getNodeCount() == 0 || !(nav instanceof GroundPathNavigation)) {
			return;
		}
		long now = level.getGameTime();
		BlockPos end = path.getEndNode().asBlockPos();
		// (a foe being chased moves about: for a chaser it's the spot it's held up at that counts)
		BlockPos mark = chasing(mob) ? end : target;
		if (s.target == null || !s.target.closerThan(mark, OWN)) {
			s.target = mark;
			s.waited = 0;
		}
		if (now < s.rest || !mob.onGround() || !end.closerToCenterThan(mob.position(), AT_END) || ++s.waited < PATIENCE) {
			return;
		}
		s.waited = 0;
		s.rest = now + REST;
		if (may(level, mob, target) && open(level, mob, end, target)) {
			if (chasing(mob)) {
				// (up the rest of the bank, a step at a time)
				s.waited = PATIENCE - CHASE_STEP;
				s.rest = now + CHASE_STEP;
			}
			nav.moveTo(nav.createPath(target, reach), speed);
		}
	}

	/** Free to open its own way: a grown villager going home or to work, or one of our folk out of a fight; nobody holding it. */
	private static boolean may(ServerLevel level, Mob mob, BlockPos target) {
		boolean chasing = chasing(mob);
		if (mob.isBaby() || mob.isPassenger() || mob.isLeashed() || mob.isNoAi() || mob.getTarget() != null && !chasing
			|| mob.hasAttached(Captives.CAPTIVE) || HeldFast.locked(mob) || Downed.isDowned(mob) || Arrests.held(mob) || Attention.held(mob)
			|| ShutIn.playerBuilt(level, mob.blockPosition())) {
			return false;
		}
		if (chasing) {
			return true;
		}
		if (mob instanceof Folk folk) {
			return !Assault.attacker(folk) && !Caravans.isCaravanFolk(folk);
		}
		return mob instanceof Villager v && !KeepingCells.kept(v) && (own(level, v, MemoryModuleType.HOME, target)
			|| own(level, v, MemoryModuleType.JOB_SITE, target)
			|| McaCompat.home(v).filter(h -> h.dimension() == level.dimension() && h.pos().closerThan(target, OWN)).isPresent());
	}

	/** A guard after a foe it isn't at blows with: it climbs out of a pit and over a gap, but breaks through nothing built. */
	private static boolean chasing(Mob mob) {
		LivingEntity foe = mob instanceof Villager v && Downed.isGuard(v) ? Comrades.target(mob) : null;
		return foe != null && foe.distanceToSqr(mob) > CHASE_FAR * CHASE_FAR && !Comrades.justHurt(mob);
	}

	private static boolean own(ServerLevel level, Villager v, MemoryModuleType<GlobalPos> type, BlockPos target) {
		java.util.Optional<GlobalPos> at = v.getBrain().getMemoryInternal(type);
		return at != null && at.filter(p -> p.dimension() == level.dimension() && p.pos().closerThan(target, OWN)).isPresent();
	}

	/** Opens the way on from {@code end} toward {@code target}; false if there's nothing it can do there. */
	private static boolean open(ServerLevel level, Mob mob, BlockPos end, BlockPos target) {
		int dx = target.getX() - end.getX(), dz = target.getZ() - end.getZ();
		if (dx == 0 && dz == 0) {
			return false;
		}
		Direction x = dx >= 0 ? Direction.EAST : Direction.WEST, z = dz >= 0 ? Direction.SOUTH : Direction.NORTH;
		Direction first = Math.abs(dx) >= Math.abs(dz) ? x : z;
		return open(level, mob, end, target, first)
			|| (first == x ? dz : dx) != 0 && open(level, mob, end, target, first == x ? z : x);
	}

	private static boolean open(ServerLevel level, Mob mob, BlockPos end, BlockPos target, Direction d) {
		BlockPos feet = end.relative(d);
		if (clear(level, feet) && clear(level, feet.above())) {
			return plank(level, mob, feet);
		}
		// a wall two high, the top open and where it's going higher: a step up
		if (target.getY() > end.getY() && !clear(level, feet) && !clear(level, feet.above()) && clear(level, feet.above(2))
			&& clear(level, feet.above(3)) && clear(level, end.above(2)) && level.getBlockState(end).isAir() && mob.blockPosition().equals(end)) {
			set(level, mob, end, Blocks.COBBLESTONE.defaultBlockState(), true);
			mob.teleportTo(end.getX() + 0.5, end.getY() + 1.0, end.getZ() + 0.5);
			return true;
		}
		// a bank higher than that, of the land's own: a step cut into it
		if (target.getY() > end.getY() && mob.blockPosition().equals(end) && !clear(level, feet) && !clear(level, feet.above())) {
			List<BlockPos> cut = new ArrayList<>();
			boolean can = true;
			for (BlockPos p : List.of(end.above(2), feet.above(2), feet.above())) {
				if (!clear(level, p)) {
					can &= earth(level.getBlockState(p)) && breakable(level, p);
					cut.add(p);
				}
			}
			if (can) {
				for (BlockPos p : cut) {
					take(level, mob, p.immutable());
				}
				return true;
			}
		}
		if (chasing(mob)) {
			return false;
		}
		// through it, when there's room on the other side
		List<BlockPos> out = new ArrayList<>();
		BlockPos at = feet;
		for (int i = 0; i <= THICK; i++, at = at.relative(d)) {
			boolean low = clear(level, at), high = clear(level, at.above());
			if (low && high) {
				break;
			}
			if (i == THICK || !low && !breakable(level, at) || !high && !breakable(level, at.above())) {
				return false;
			}
			if (!low) {
				out.add(at);
			}
			if (!high) {
				out.add(at.above());
			}
		}
		// (from the top down)
		out.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
		for (BlockPos p : out) {
			take(level, mob, p.immutable());
		}
		return !out.isEmpty();
	}

	/** A plank at {@code feet}'s floor, when there's a drop of {@link #GAP} or more there. */
	private static boolean plank(ServerLevel level, Mob mob, BlockPos feet) {
		for (int dy = 1; dy <= GAP; dy++) {
			BlockPos p = feet.below(dy);
			if (!clear(level, p) || !level.getFluidState(p).isEmpty()) {
				return false;
			}
		}
		if (!level.getBlockState(feet.below()).canBeReplaced() || ShutIn.playerBuilt(level, feet)) {
			return false;
		}
		set(level, mob, feet.below(), Blocks.OAK_PLANKS.defaultBlockState(), false);
		return true;
	}

	private static boolean clear(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
	}

	/** The land's own: earth, stone, sand, gravel or clay. */
	private static boolean earth(BlockState s) {
		return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Blocks.GRASS_BLOCK)
			|| s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY);
	}

	private static boolean breakable(ServerLevel level, BlockPos at) {
		BlockState s = level.getBlockState(at);
		float hard = s.getDestroySpeed(level, at);
		if (hard < 0.0F || hard > HARDEST || s.hasBlockEntity() || !s.getFluidState().isEmpty() || s.getBlock() instanceof DoorBlock
			|| s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof LadderBlock || s.getBlock() instanceof TrapDoorBlock
			|| s.getBlock() instanceof BedBlock || s.is(BlockTags.LOGS) || ShutIn.playerBuilt(level, at)) {
			return false;
		}
		// (nothing let in on them, or brought down: water or lava beside it, sand or gravel over it)
		for (Direction d : Direction.values()) {
			if (!level.getFluidState(at.relative(d)).isEmpty()) {
				return false;
			}
		}
		return !(level.getBlockState(at.above()).getBlock() instanceof FallingBlock);
	}

	private static void take(ServerLevel level, Mob mob, BlockPos at) {
		BlockState was = level.getBlockState(at);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Overgrowth.clear(level, at, was);
		if (!Overgrowth.natural(was) && BROKEN.merge(at, 1, Integer::sum) < LEFT_OPEN) {
			MENDS.add(new Mend(level, at, was, Blocks.AIR.defaultBlockState(), level.getGameTime() + MEND_TICKS));
		}
	}

	private static void set(ServerLevel level, Mob mob, BlockPos at, BlockState block, boolean mended) {
		BlockPos p = at.immutable();
		BlockState was = level.getBlockState(p);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.setBlock(p, block, Block.UPDATE_ALL);
		level.playSound(null, p, block.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.9F);
		if (mended) {
			MENDS.add(new Mend(level, p, was, block, level.getGameTime() + MEND_TICKS));
		}
	}

	private static void mend(MinecraftServer server) {
		if (MENDS.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		for (Iterator<Mend> it = MENDS.iterator(); it.hasNext();) {
			Mend m = it.next();
			if (m.level.getGameTime() >= m.due && Loaded.made(m.level, m.at)
				&& m.level.getEntitiesOfClass(LivingEntity.class, new AABB(m.at).inflate(MEND_CLEAR), LivingEntity::isAlive).isEmpty()) {
				putBack(m);
				it.remove();
			}
		}
	}

	/** Back as it was, unless someone has since built or dug there. */
	private static void putBack(Mend m) {
		if (m.level.getBlockState(m.at).is(m.now.getBlock())) {
			m.level.setBlock(m.at, m.was, Block.UPDATE_ALL);
		}
	}
}
