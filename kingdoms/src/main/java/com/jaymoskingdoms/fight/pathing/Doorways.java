package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Audiences;
import com.jaymoskingdoms.Locks;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.198) Andy: "Guard got stuck leading me to the queen." MCA plans a villager's paths through wooden doors and fence
 * gates and leaves the opening to its brain ({@code SmarterOpenDoorsTask}). While our work stands in for that brain
 * ({@link Workers#step}: a guard leading you to the ruler, the ruler's escort, a ruler on their round), nothing opened
 * them, so the villager walked up to a shut gate and stood there. Now the doors and gates on the path just ahead are
 * opened as they come to them, and shut again once they and whoever follows them ({@code follower}) are through.
 * <p>
 * A wooden trapdoor in the way is opened the same way (the fighting AI's doors, {@link Passages}): one at head height on the
 * path, or one in a floor or a ceiling the path climbs or drops through; never one it would only walk across.
 */
public final class Doorways {
	/** Path nodes looked at: the one they're leaving and this many ahead. */
	static final int AHEAD = 2;
	/** They shut what they opened once they (and whoever follows) are this far from it. */
	static final double CLOSE_RANGE = 2.5;
	/** Left open longer than this (ticks: they went another way), it's shut anyway when nobody's in it. */
	static final int FORGET_TICKS = 20 * 30;

	/** Mob → the doors and gates they opened, and when. */
	private static final Map<UUID, Map<BlockPos, Long>> OPENED = new HashMap<>();

	private Doorways() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OPENED.clear());
	}

	/**
	 * A villager's step (from {@code VillagerWorkMixin}): {@code driving} is true when our work walks them this tick (their
	 * brain, which opens its own doors, is waiting), so the doors and gates ahead on their path are opened. Either way,
	 * the ones they opened and have left behind are shut.
	 */
	public static void tick(ServerLevel level, PathfinderMob mob, boolean driving) {
		Map<BlockPos, Long> opened = OPENED.get(mob.getUUID());
		if (driving && mob.isAlive() && !mob.isSleeping() && !mob.isPassenger()) {
			Path path = mob.getNavigation().getPath();
			if (path != null && !path.isDone()) {
				int from = Math.max(0, path.getNextNodeIndex() - 1);
				int to = Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + AHEAD);
				for (int i = from; i <= to; i++) {
					BlockPos at = path.getNodePos(i);
					BlockPos hatch = hatchOn(level, path, i);
					if (open(level, mob, at) || open(level, mob, at.above()) || hatch != null && openHatch(level, mob, hatch)) {
						if (opened == null) {
							opened = new HashMap<>();
							OPENED.put(mob.getUUID(), opened);
						}
						opened.put(at.immutable(), level.getGameTime());
					}
				}
			}
		}
		if (opened == null || mob.tickCount % 5 != 0) {
			return;
		}
		Entity follower = Audiences.follower(level, mob);
		long now = level.getGameTime();
		for (Iterator<Map.Entry<BlockPos, Long>> it = opened.entrySet().iterator(); it.hasNext();) {
			Map.Entry<BlockPos, Long> e = it.next();
			BlockPos at = e.getKey();
			boolean stale = !mob.isAlive() || now - e.getValue() > FORGET_TICKS;
			boolean passed = away(mob, at) && (follower == null || away(follower, at));
			if ((passed || stale) && !occupied(level, at)) {
				if (!close(level, mob, at)) {
					close(level, mob, at.above());
				}
				it.remove();
			}
		}
		if (opened.isEmpty()) {
			OPENED.remove(mob.getUUID());
		}
	}

	private static boolean away(Entity e, BlockPos at) {
		return e.position().distanceTo(Vec3.atBottomCenterOf(at)) > CLOSE_RANGE;
	}

	/** Someone stands in the doorway: it isn't shut on them. */
	private static boolean occupied(ServerLevel level, BlockPos at) {
		return !level.getEntitiesOfClass(LivingEntity.class, new AABB(at).expandTowards(0.0, 1.0, 0.0), LivingEntity::isAlive).isEmpty();
	}

	/**
	 * Opens the shut wooden door or fence gate at {@code at}: true if it opened one (one already open is left as it is, and
	 * isn't shut after: someone else left it so).
	 */
	private static boolean open(ServerLevel level, PathfinderMob mob, BlockPos at) {
		// (0.7.497) a locked door or gate they've no key to stays shut; fence gates skip DoorBlock.setOpen
		if (Locks.barred(level, at, mob)) {
			return false;
		}
		BlockState s = level.getBlockState(at);
		if (s.is(BlockTags.MOB_INTERACTABLE_DOORS) && s.getBlock() instanceof DoorBlock door) {
			if (door.isOpen(s)) {
				return false;
			}
			door.setOpen(mob, level, s, at, true);
			return true;
		}
		if (s.is(BlockTags.FENCE_GATES) && s.hasProperty(FenceGateBlock.OPEN)) {
			if (s.getValue(FenceGateBlock.OPEN)) {
				return false;
			}
			level.setBlock(at, s.setValue(FenceGateBlock.OPEN, true), 10);
			level.playSound(null, at, SoundEvents.FENCE_GATE_OPEN, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
			level.gameEvent(mob, GameEvent.BLOCK_OPEN, at);
			return true;
		}
		return false;
	}

	/** Path nodes looked back at, from the one being walked to, for the ladder under a hatch {@link #inUse}. */
	static final int BEHIND = 2;

	/**
	 * The trapdoor at {@code at} is over a ladder (or vine) that {@code mob} is still going through: its path still takes it
	 * down or up that ladder, or it's on the ladder right under it. MCA's door task (from {@code McaHatchHeldMixin}) shut such a
	 * hatch whenever the villager stood beside the hole rather than in it, and opened it again only when its very next step was
	 * the drop: a guard on a tower top (Andy, 2026-12-11, Stamen) walked up to the hatch over the tower ladder as it shut, stood
	 * on it, turned back, and never got down.
	 */
	public static boolean inUse(LivingEntity mob, BlockPos at) {
		BlockState s = mob.level().getBlockState(at);
		BlockPos under = at.below();
		if (!(s.getBlock() instanceof TrapDoorBlock) || !mob.level().getBlockState(under).is(BlockTags.CLIMBABLE)) {
			return false;
		}
		if (mob.onClimbable() && mob.getBlockX() == at.getX() && mob.getBlockZ() == at.getZ() && mob.getBlockY() < at.getY()
			&& mob.getBlockY() >= at.getY() - 3) {
			return true;
		}
		if (!(mob instanceof net.minecraft.world.entity.Mob m)) {
			return false;
		}
		Path path = m.getNavigation().getPath();
		if (path == null || path.isDone()) {
			return false;
		}
		for (int i = Math.max(0, path.getNextNodeIndex() - BEHIND); i < path.getNodeCount(); i++) {
			BlockPos n = path.getNodePos(i);
			if (n.equals(under) || n.equals(at)) {
				return true;
			}
		}
		return false;
	}

	/** A shut wooden trapdoor. */
	private static boolean shutHatch(BlockState s) {
		return s.is(BlockTags.WOODEN_TRAPDOORS) && s.hasProperty(TrapDoorBlock.OPEN) && !s.getValue(TrapDoorBlock.OPEN);
	}

	/**
	 * The shut trapdoor in the way at path node {@code i}: at head height, or where its feet go if the path climbs up into it or
	 * drops down through it (one in a floor it only walks across is left shut). Null if there's none.
	 */
	private static @org.jspecify.annotations.Nullable BlockPos hatchOn(ServerLevel level, Path path, int i) {
		BlockPos at = path.getNodePos(i);
		if (shutHatch(level.getBlockState(at.above()))) {
			return at.above();
		}
		if (!shutHatch(level.getBlockState(at))) {
			return null;
		}
		boolean through = i > 0 && path.getNodePos(i - 1).getY() < at.getY() || i + 1 < path.getNodeCount() && path.getNodePos(i + 1).getY() < at.getY();
		return through ? at : null;
	}

	/** Opens the shut trapdoor at {@code at} (not one locked against it): true if it did. */
	private static boolean openHatch(ServerLevel level, PathfinderMob mob, BlockPos at) {
		if (Locks.barred(level, at, mob)) {
			return false;
		}
		BlockState s = level.getBlockState(at);
		level.setBlock(at, s.setValue(TrapDoorBlock.OPEN, true), 10);
		level.playSound(null, at, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
		level.gameEvent(mob, GameEvent.BLOCK_OPEN, at);
		return true;
	}

	/** Shuts the door, gate or trapdoor at {@code at}: true if there was one. */
	private static boolean close(ServerLevel level, PathfinderMob mob, BlockPos at) {
		BlockState s = level.getBlockState(at);
		if (s.is(BlockTags.MOB_INTERACTABLE_DOORS) && s.getBlock() instanceof DoorBlock door) {
			if (door.isOpen(s)) {
				door.setOpen(mob, level, s, at, false);
			}
			return true;
		}
		if (s.is(BlockTags.FENCE_GATES) && s.hasProperty(FenceGateBlock.OPEN)) {
			if (s.getValue(FenceGateBlock.OPEN)) {
				level.setBlock(at, s.setValue(FenceGateBlock.OPEN, false), 10);
				level.playSound(null, at, SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
				level.gameEvent(mob, GameEvent.BLOCK_CLOSE, at);
			}
			return true;
		}
		if (s.is(BlockTags.WOODEN_TRAPDOORS) && s.hasProperty(TrapDoorBlock.OPEN)) {
			if (s.getValue(TrapDoorBlock.OPEN)) {
				level.setBlock(at, s.setValue(TrapDoorBlock.OPEN, false), 10);
				level.playSound(null, at, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
				level.gameEvent(mob, GameEvent.BLOCK_CLOSE, at);
			}
			return true;
		}
		return false;
	}

}
