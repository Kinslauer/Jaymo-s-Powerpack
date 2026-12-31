package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Villagers mind their footing (Andy, 2026-12-07, on the steam fleets' moored ships: "improve their AI to check for falls,
 * and avoid them"). Each step a villager (MCA's included) takes on the ground, it looks at the ground just ahead of it the
 * way it's going; with nothing to land on within {@link #SAFE_DROP} blocks below (no block, no water), it stops at the edge
 * and steps back from it: its path is dropped and it finds another way. Its own pathfinding already keeps a planned route
 * off such drops; this catches the rest (wandering, fleeing, being shoved, MCA's own movement). Not while riding, swimming,
 * climbing or already falling.
 */
public final class Ledges {
	/** The deepest drop a villager will step down (blocks): a fall past this would hurt it. */
	public static final int SAFE_DROP = 3;
	/** How far past its own edge it looks ahead (blocks), and how hard it steps back. */
	static final double LOOK = 0.45, BACK = 0.06;

	private Ledges() {
	}

	/** (From {@code VillagerLedgeMixin}, as it travels.) Stops {@code villager} at a drop it would fall too far from: whether it stopped (its step this tick is then none). */
	public static boolean mind(Villager villager) {
		if (!(villager.level() instanceof ServerLevel level) || !villager.onGround() || villager.isPassenger() || villager.isInWater()
			|| villager.onClimbable() || villager.isSleeping()) {
			return false;
		}
		Vec3 motion = villager.getDeltaMovement();
		double dx = motion.x, dz = motion.z;
		MoveControl move = villager.getMoveControl();
		if (move.hasWanted()) {
			dx = move.getWantedX() - villager.getX();
			dz = move.getWantedZ() - villager.getZ();
		}
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 1.0E-3) {
			return false;
		}
		dx /= length;
		dz /= length;
		double reach = villager.getBbWidth() * 0.5 + LOOK;
		BlockPos ahead = BlockPos.containing(villager.getX() + dx * reach, villager.getY() + 0.01, villager.getZ() + dz * reach);
		if (footing(level, ahead)) {
			return false;
		}
		villager.getNavigation().stop();
		move.setWantedPosition(villager.getX(), villager.getY(), villager.getZ(), 0.0);
		villager.setZza(0.0F);
		villager.setXxa(0.0F);
		villager.setDeltaMovement(-dx * BACK, motion.y, -dz * BACK);
		return true;
	}

	/** Whether there's something to stand on (or water to land in) at {@code at} or within {@link #SAFE_DROP} below it. */
	private static boolean footing(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at)) {
			return true;
		}
		BlockPos.MutableBlockPos p = at.mutable();
		// (its feet's own block, then the floor and down: landing SAFE_DROP blocks lower is the most it steps down)
		for (int down = 0; down <= SAFE_DROP + 1; down++) {
			p.setY(at.getY() - down);
			BlockState state = level.getBlockState(p);
			if (!state.getCollisionShape(level, p).isEmpty() || !state.getFluidState().isEmpty()) {
				// (a wall ahead at its feet is no drop either)
				return true;
			}
		}
		return false;
	}
}
