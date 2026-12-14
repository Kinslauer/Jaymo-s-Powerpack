package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (Andy, 2026-12-11: apes get the kaiju's destruction) Every Great Ape, wild or a Z Fighter's own, smashes the soft blocks
 * just ahead of it as it goes ({@link #SMASHES}: wood, leaves, glass, wool, fences), from its feet up, with mobGriefing on.
 * Blocks that hold something (chests, beds, signs) are left whole and nothing drops. Called with the stomp, every
 * {@link ZFighterLineage#APE_STOMP_EVERY} ticks.
 */
public final class ApeBreak {
	static final TagKey<Block> SMASHES = TagKey.create(Registries.BLOCK, JaymosPowers.id("ape_breaks"));
	/** How far ahead of its box it smashes (blocks), and the most blocks one smash breaks. */
	static final double AHEAD = 1.5;
	static final int MAX = 48;

	private ApeBreak() {
	}

	/**
	 * (Andy's tail fighting picks, 2026-12-14: the Great Ape's tail "breaks blocks it connects with as well") The soft blocks
	 * round {@code struck}'s box as a Great Ape's tail blow lands on it, with mobGriefing on.
	 */
	public static void tailHit(LivingEntity ape, LivingEntity struck, ServerLevel level) {
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		AABB box = struck.getBoundingBox().inflate(0.75, 0.0, 0.75);
		int broken = 0;
		for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY + 0.01), Mth.floor(box.minZ),
			Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !state.is(SMASHES) || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0.0F) {
				continue;
			}
			level.destroyBlock(pos, false, ape);
			if (++broken >= MAX) {
				return;
			}
		}
	}

	static void smash(LivingEntity ape, ServerLevel level) {
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		Vec3 move = ape.getKnownMovement().multiply(1.0, 0.0, 1.0);
		if (move.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 ahead = move.normalize().scale(AHEAD);
		AABB box = ape.getBoundingBox().move(ahead.x, 0.0, ahead.z).inflate(0.25, 0.0, 0.25);
		int broken = 0;
		for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY + 0.01), Mth.floor(box.minZ),
			Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !state.is(SMASHES) || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0.0F) {
				continue;
			}
			level.destroyBlock(pos, false, ape);
			if (++broken >= MAX) {
				return;
			}
		}
	}
}
