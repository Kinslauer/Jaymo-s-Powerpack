package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.NightLights;
import com.jaymoskingdoms.player.skills.RogueExtras;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's stealth pick b3 (2026-12-17, from the Assassin's Creed AI video): bodies are found by the same sight rules as you.
 * How far one is seen comes down by the light where it lies ({@link #LIGHT_MIN} of the reach in the dark, a light in the
 * looker's hand lighting it close by), down in tall grass, bushes or leaves ({@link #COVER}) and under water ({@link #WATER});
 * the looker must have it in front of them (half round, as people see you, {@link #CONE}); and nothing may stand between, a
 * closed door included (an open one, glass, a fence's gaps don't hide it: the block's look, not its collision). A body carried
 * off and left in the dark can lie unfound. Used by the townsfolk who cry a body ({@link DeadWord}) and the guards and camp
 * fighters who come to it ({@link BodyFound}).
 */
public final class BodySight {
	/** A body in full dark is seen at this share of the reach; in cover and in water at these. */
	static final double LIGHT_MIN = 0.25, COVER = 0.5, WATER = 0.4;
	/** The looker's view: the cosine of the half-angle (0: half round them); a body this near is noticed whatever way they face. */
	static final double CONE = 0.0, CLOSE = 2.0;
	/** A light in hand lights a body within this (blocks) as this much light. */
	static final double HELD_REACH = 8.0;
	static final int HELD_LIGHT = 12;

	private BodySight() {
	}

	/** How far (blocks) {@code body} is seen by {@code looker}, of {@code reach} in good light out in the open. */
	static double reach(ServerLevel level, LivingEntity looker, Entity body, double reach) {
		BlockPos at = body.blockPosition();
		int light = level.getMaxLocalRawBrightness(at);
		if (looker.distanceTo(body) <= HELD_REACH && (NightLights.isLight(looker.getMainHandItem()) || NightLights.isLight(looker.getOffhandItem()))) {
			light = Math.max(light, HELD_LIGHT);
		}
		double r = reach * (LIGHT_MIN + (1.0 - LIGHT_MIN) * light / 15.0);
		if (covered(level, at)) {
			r *= COVER;
		}
		if (body.isInWater() || level.getFluidState(at).is(FluidTags.WATER)) {
			r *= WATER;
		}
		return r;
	}

	/** Tall grass, a bush or leaves where it lies. */
	static boolean covered(ServerLevel level, BlockPos at) {
		if (RogueExtras.grassy(level.getBlockState(at)) || RogueExtras.grassy(level.getBlockState(at.above()))) {
			return true;
		}
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1))) {
			if (level.getBlockState(p).is(BlockTags.LEAVES)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (Andy's stealth pick b5) Whether {@code looker} sees the spot {@code at} (blood on the ground), of {@code reach} in good
	 * light: the light there, in front of them, nothing in between.
	 */
	static boolean seesSpot(ServerLevel level, LivingEntity looker, Vec3 at, double reach) {
		int light = level.getMaxLocalRawBrightness(BlockPos.containing(at));
		if (NightLights.isLight(looker.getMainHandItem()) || NightLights.isLight(looker.getOffhandItem())) {
			light = Math.max(light, HELD_LIGHT);
		}
		double d = looker.getEyePosition().distanceTo(at);
		if (d > reach * (LIGHT_MIN + (1.0 - LIGHT_MIN) * light / 15.0)) {
			return false;
		}
		Vec3 way = at.subtract(looker.getEyePosition()).multiply(1.0, 0.0, 1.0);
		Vec3 facing = Vec3.directionFromRotation(0.0F, looker.getYHeadRot());
		if (d > CLOSE && way.lengthSqr() > 1.0E-4 && way.normalize().dot(facing) < CONE) {
			return false;
		}
		return level.clip(new ClipContext(looker.getEyePosition(), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, looker)).getType() == HitResult.Type.MISS;
	}

	/** Whether {@code looker} sees {@code body}, of {@code reach} in good light out in the open. */
	public static boolean sees(ServerLevel level, LivingEntity looker, Entity body, double reach) {
		double d = looker.distanceTo(body);
		if (d > reach(level, looker, body, reach)) {
			return false;
		}
		Vec3 to = body.position().add(0.0, 0.3, 0.0);
		if (d > CLOSE) {
			Vec3 way = to.subtract(looker.getEyePosition()).multiply(1.0, 0.0, 1.0);
			Vec3 facing = Vec3.directionFromRotation(0.0F, looker.getYHeadRot());
			if (way.lengthSqr() > 1.0E-4 && way.normalize().dot(facing) < CONE) {
				return false;
			}
		}
		return level.clip(new ClipContext(looker.getEyePosition(), to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, looker)).getType() == HitResult.Type.MISS;
	}
}
