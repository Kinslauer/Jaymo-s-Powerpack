package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Spots on the ground in a line or in rings, for what the bosses call up out of it one after another (Soulslike Weaponry's
 * {@code WeaponUtil.doConsumerOnLine} and {@code doConsumerOnCircle}, rewritten): each spot is found by looking down from
 * above it to the first ground that will hold it, and comes with a delay that grows along the line or out through the rings.
 */
final class Spots {
	private Spots() {
	}

	/** What's done at each spot: its place on the ground, its delay (ticks) and its facing. */
	interface Spot {
		void at(Vec3 pos, int warmup, float yaw);
	}

	/** Does `spot` at `amount` points along a line out from `start` at `yaw`, `spacing` apart, each on the ground there. */
	static void line(Level level, float yaw, Vec3 start, double maxY, int amount, float spacing, Spot spot) {
		float f = (float) Math.toRadians(yaw);
		for (int i = 0; i < amount; i++) {
			double h = spacing * (i + 1.0);
			ground(level, start.x + Mth.cos(f) * h, start.z + Mth.sin(f) * h, start.y - maxY, start.y + maxY, -6 + i * 2, yaw, spot);
		}
	}

	/** Does `spot` in `ripples` rings round `start`, each ring `grow` wider (and more crowded) than the last and later. */
	static void circle(Level level, float yaw, Vec3 start, double maxY, int ripples, float radius, float grow, Spot spot) {
		float rad = (float) Math.toRadians(yaw);
		for (int wave = 0; wave < ripples; wave++) {
			double dist = radius + wave * grow;
			int step = Mth.floor(80.0F / (wave + 1.0F));
			for (int deg = 0; deg < 360; deg += step) {
				float angle = rad + deg * Mth.DEG_TO_RAD;
				ground(level, start.x + dist * Math.cos(angle), start.z + dist * Math.sin(angle), start.y - maxY, start.y + maxY, 3 * (wave + 1),
					yaw + deg, spot);
			}
		}
	}

	/** Does `spot` on the ground at x, z, looking down from `maxY` to `minY`; nothing if there's none. */
	static void ground(Level level, double x, double z, double minY, double maxY, int warmup, float yaw, Spot spot) {
		BlockPos pos = BlockPos.containing(x, maxY, z);
		do {
			BlockPos below = pos.below();
			BlockState under = level.getBlockState(below);
			if (under.isFaceSturdy(level, below, Direction.UP)) {
				double lift = 0.0;
				if (!level.getBlockState(pos).isAir()) {
					VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
					if (!shape.isEmpty()) {
						lift = shape.max(Direction.Axis.Y);
					}
				}
				spot.at(new Vec3(x, pos.getY() + lift, z), warmup, yaw);
				return;
			}
			pos = below;
		} while (pos.getY() >= Mth.floor(minY) - 1);
	}
}
