package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.SoundRay;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Andy (2026-12-25), townsfolk hiding in a cellar and "running scared" with nothing in sight: "too often are npcs running from
 * danger, are they detecting things underground? there was no danger that I could see and they need to keep a realistic
 * sightline to react to". What one of the people can notice of a danger, for everything that sends them running or hiding:
 * <ul>
 * <li><b>Seen</b> ({@link #sees}): a clear line from their eyes, nothing solid between (the ground, a wall, a floor).</li>
 * <li><b>Heard</b> ({@link #hears}): a sound gets to them only as far as the blocks between let it through, by the same walls
 * the monsters hear through ({@link SoundRay}): one block of stone lets about two thirds of it by, so a shout heard 20 blocks
 * in the open is heard from about 13 through a house wall and from only a few blocks down in a cellar.</li>
 * <li><b>A noise's source seen</b> ({@link #seesSource}): Andy's pick for loud noises (blasts, gunshots, roars, crashes, a
 * pounded door, a camp's racket) is that they run only from a noise whose source they can see; the noise alone sends nobody.</li>
 * </ul>
 */
public final class Sightlines {
	/** How far above a noise's spot a clear line still counts as seeing it (blocks). */
	static final double ABOVE = 0.9;

	private Sightlines() {
	}

	/** {@code who} sees the spot {@code at} within {@code range}: nothing solid between its eyes and there. */
	public static boolean sees(ServerLevel level, LivingEntity who, Vec3 at, double range) {
		Vec3 eye = who.getEyePosition();
		return eye.distanceToSqr(at) <= range * range && clear(level, eye, at);
	}

	/** {@code who} sees {@code e} within {@code range}: its eyes or its middle, with nothing solid between. */
	public static boolean sees(ServerLevel level, LivingEntity who, Entity e, double range) {
		Vec3 eye = who.getEyePosition();
		if (eye.distanceToSqr(e.position()) > range * range) {
			return false;
		}
		return clear(level, eye, e.getEyePosition()) || clear(level, eye, e.position().add(0.0, e.getBbHeight() * 0.5, 0.0));
	}

	/**
	 * {@code who} sees where a noise at {@code at} comes from, within {@code range}: nothing solid between its eyes and there, or
	 * only the block the noise is in (a door being pounded, a block being broken), or a clear line to just above the spot (a
	 * monster's feet on the ground, a blast against the floor).
	 */
	public static boolean seesSource(ServerLevel level, LivingEntity who, Vec3 at, double range) {
		Vec3 eye = who.getEyePosition();
		if (eye.distanceToSqr(at) > range * range) {
			return false;
		}
		BlockHitResult hit = level.clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(BlockPos.containing(at))
			|| clear(level, eye, at.add(0.0, ABOVE, 0.0));
	}

	/**
	 * {@code who} hears a sound made at {@code at} that carries {@code reach} blocks in the open: what's left of it after the
	 * way there and the blocks between ({@link SoundRay#through}) is still loud enough to hear ({@link Hearing#FAINTEST}).
	 */
	public static boolean hears(ServerLevel level, LivingEntity who, Vec3 at, double reach) {
		Vec3 ears = who.getEyePosition();
		double d = ears.distanceTo(at);
		if (d >= reach) {
			return false;
		}
		if (d <= Hearing.NO_RAY) {
			return true;
		}
		return reach * SoundRay.through(level, at, ears) - d >= Hearing.FAINTEST;
	}

	/** {@code who} sees the spot {@code at} or hears what happens there ({@code range} either way). */
	public static boolean notices(ServerLevel level, LivingEntity who, Vec3 at, double range) {
		return sees(level, who, at, range) || hears(level, who, at, range);
	}

	/** {@code who} sees {@code e} or hears it ({@code range} either way). */
	public static boolean notices(ServerLevel level, LivingEntity who, Entity e, double range) {
		return sees(level, who, e, range) || hears(level, who, e.getEyePosition(), range);
	}

	/** Nothing solid between {@code from} and {@code to}. */
	static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType()
			== HitResult.Type.MISS;
	}
}
