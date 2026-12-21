package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a bird can come into the world without anyone watching it appear (Andy, 2026-12-21: "you can often spot birds
 * spawning in groups in mid air and slowly floating down, they should spawn out of sight and fly up"). A spot in the air
 * over the treetops that no player near can see, behind them or behind the land, in land that is ticking, so the bird
 * made there flies in at once and is first seen on the wing, never popping out of the air in plain view.
 * The same test as the carrion birds' arrivals ({@code wild/HuntWays}).
 */
public final class OutOfView {
	/** Players this near (blocks) are asked whether they could see the spot. */
	public static final double LOOK = 160.0;
	/** Out of a player's view: further round than this from where they look (radians), or behind the land. */
	public static final double VIEW_HALF_ANGLE = Math.toRadians(70.0);

	private OutOfView() {
	}

	/**
	 * A spot {@code far} to {@code far + spread} blocks from {@code from} in any direction, {@code riseMin} to
	 * {@code riseMin + riseSpread - 1} blocks over the treetops there, in entity-ticking land, that no player can see; null
	 * if none turned up in {@code tries}.
	 */
	public static @Nullable Vec3 spot(ServerLevel level, Vec3 from, double far, double spread, int riseMin, int riseSpread, int tries) {
		return find(level, from, far, spread, Heightmap.Types.MOTION_BLOCKING, riseMin, riseSpread, tries);
	}

	/**
	 * A spot on the ground or the water (not up in the trees) {@code far} to {@code far + spread} blocks from
	 * {@code from}, in entity-ticking land, that no player can see; null if none turned up in {@code tries}. For birds
	 * that can't be flown in (a duck walks or swims in from out of view instead).
	 */
	public static @Nullable Vec3 ground(ServerLevel level, Vec3 from, double far, double spread, int tries) {
		return find(level, from, far, spread, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 1, tries);
	}

	private static @Nullable Vec3 find(ServerLevel level, Vec3 from, double far, double spread, Heightmap.Types surface, int riseMin,
			int riseSpread, int tries) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < tries; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double d = far + random.nextDouble() * spread;
			int x = Mth.floor(from.x + Math.cos(a) * d), z = Mth.floor(from.z + Math.sin(a) * d);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int ground = level.getHeight(surface, x, z);
			BlockPos column = new BlockPos(x, ground, z);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			double y = Math.min(ground + riseMin + random.nextInt(Math.max(1, riseSpread)), level.getMaxY() - 2.0);
			Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
			if (unseen(level, at)) {
				return at;
			}
		}
		return null;
	}

	/** No player within {@link #LOOK} could see {@code at}: it's behind them, or the land is in the way. */
	public static boolean unseen(ServerLevel level, Vec3 at) {
		double cos = Math.cos(VIEW_HALF_ANGLE);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.position().distanceToSqr(at) > LOOK * LOOK) {
				continue;
			}
			Vec3 eye = p.getEyePosition();
			Vec3 to = at.subtract(eye);
			if (to.lengthSqr() < 1.0E-4) {
				return false;
			}
			if (p.getLookAngle().dot(to.normalize()) < cos) {
				continue;
			}
			if (level.clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
				return false;
			}
		}
		return true;
	}
}
