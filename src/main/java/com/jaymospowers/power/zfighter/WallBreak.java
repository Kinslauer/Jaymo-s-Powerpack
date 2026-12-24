package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Debris;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Someone thrown by one of the {@link Solmeri} goes through the wall they meet instead of stopping at it (Andy, 2026-12-23), in
 * any world, a town's walls too: a hole a little bigger than their body, as deep as the thrower's strength
 * ({@link Solmeri#walls}; a player's with their Gravitas, {@link SolmereArms#walls}) makes it, the blocks dropped. Out the other side they fly on, into the next wall. Nothing that holds
 * anything (a chest, a sign, a spawner) and nothing as hard as obsidian breaks, and nothing at all with {@code mobGriefing} off.
 */
public final class WallBreak {
	/** The hardest block that breaks (iron is 5, obsidian 50). */
	static final float HARDEST = 10.0F;
	/** How much wider than the body the hole is, on each side; how much deeper than the number of walls they go through one wall may be. */
	static final double WIDER = 0.35;
	static final int DEEPER = 1;
	/** They fly on out of the hole at this speed, lifted this much. */
	static final double ON = 1.3, LIFT = 0.2;
	static final float SHAKE = 0.6F;

	private WallBreak() {
	}

	/** How many walls whoever {@code by} throws goes through. */
	static int walls(@Nullable Entity by) {
		return Math.max(Solmeri.walls(by), SolmereArms.walls(by));
	}

	static boolean breaks(ServerLevel level, BlockPos pos, BlockState state) {
		float hard = state.getDestroySpeed(level, pos);
		return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && hard >= 0.0F && hard <= HARDEST;
	}

	/** One of the Solmeri goes {@code into} what stands in their way, and out the other side if it is no thicker than {@code deep}. */
	public static void burst(ServerLevel level, LivingEntity body, Vec3 into, int deep) {
		through(level, body, into, deep, body);
	}

	/**
	 * {@code body} has met a wall, going {@code into} it (level): the hole is made, up to {@code strength} + {@link #DEEPER} blocks
	 * deep. True if it goes right through, and the body flies on.
	 */
	static boolean through(ServerLevel level, LivingEntity body, Vec3 into, int strength, @Nullable Entity by) {
		if (strength <= 0 || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return false;
		}
		// (off the ground, so it is the wall that goes and not the floor)
		AABB box = body.getBoundingBox();
		box = new AABB(box.minX - WIDER, box.minY + 0.1, box.minZ - WIDER, box.maxX + WIDER, box.maxY + WIDER, box.maxZ + WIDER);
		boolean struck = false, clear = false;
		for (int deep = 0; deep <= strength + DEEPER; deep++) {
			AABB here = box.move(into.scale(deep + 0.5));
			boolean any = false;
			for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(here.minX, here.minY, here.minZ), BlockPos.containing(here.maxX, here.maxY, here.maxZ))) {
				BlockState state = level.getBlockState(at);
				if (state.getCollisionShape(level, at).isEmpty()) {
					continue;
				}
				any = true;
				if (breaks(level, at, state)) {
					BlockPos pos = at.immutable();
					Debris.puff(level, pos, state, 0.8F);
					level.destroyBlock(pos, true, by);
					struck = true;
				}
			}
			if (struck && !any) {
				clear = true;
				break;
			}
		}
		if (!struck) {
			return false;
		}
		Vec3 at = body.getBoundingBox().getCenter();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 0.9F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.PLAYERS, 0.5F, 0.6F);
		Shakes.around(level, at, ZFighterImpact.SHAKE_RANGE, SHAKE);
		if (clear) {
			ZFighterKi.push(body, into, ON, LIFT);
		}
		return clear;
	}
}
