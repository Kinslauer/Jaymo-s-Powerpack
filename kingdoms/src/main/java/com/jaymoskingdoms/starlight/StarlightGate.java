package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a Starlight Portal sends you (upstream's {@code ESTeleporter}): from the Starlight to the overworld, from anywhere
 * else to the Starlight, at the same x and z. You come out of the nearest portal there (its middle block, within
 * {@link #SEARCH} blocks across), or, if there is none, out of a new small one built near the ground.
 */
public final class StarlightGate {
	/** How far across (x and z, each way) to look for a portal to come out of. */
	public static final int SEARCH = 16;
	/** How far out (x and z, each way) to look for room to build a new one, and how far above and below the ground. */
	public static final int BUILD_REACH = 32, BUILD_DEPTH = 10;

	private StarlightGate() {
	}

	static @Nullable TeleportTransition destination(ServerLevel level, Entity entity, BlockPos entrance) {
		ResourceKey<Level> to = level.dimension() == Starlight.STARLIGHT ? Starlight.RETURN : Starlight.STARLIGHT;
		ServerLevel dest = level.getServer().getLevel(to);
		if (dest == null) {
			return null;
		}
		BlockPos at = BlockPos.containing(entity.getX(), entity.getY(), entity.getZ());
		BlockPos exit = existing(dest, at);
		if (exit == null) {
			Direction.Axis axis = level.getBlockState(entrance).getOptionalValue(StarlightPortalBlock.AXIS).orElse(Direction.Axis.X);
			exit = make(dest, at, axis);
		}
		if (exit == null) {
			return null;
		}
		return new TeleportTransition(dest, Vec3.atBottomCenterOf(exit), Vec3.ZERO, entity.getYRot(), entity.getXRot(), TeleportTransition.DO_NOTHING);
	}

	/** The middle block of a portal near {@code at}, or null. */
	static @Nullable BlockPos existing(ServerLevel level, BlockPos at) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = at.getX() - SEARCH; x <= at.getX() + SEARCH; x++) {
			for (int z = at.getZ() - SEARCH; z <= at.getZ() + SEARCH; z++) {
				for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
					p.set(x, y, z);
					BlockState state = level.getBlockState(p);
					if (state.is(Starlight.STARLIGHT_PORTAL) && state.getValue(StarlightPortalBlock.CENTER) && level.getWorldBorder().isWithinBounds(p)) {
						return p.immutable();
					}
				}
			}
		}
		return null;
	}

	/** Builds a new portal near {@code at}, ring by ring outwards, near the ground first: its lowest inside block, or null. */
	static @Nullable BlockPos make(ServerLevel level, BlockPos at, Direction.Axis axis) {
		for (int ring = 0; ring <= BUILD_REACH; ring++) {
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
						continue;
					}
					BlockPos column = at.offset(dx, 0, dz);
					if (!level.getWorldBorder().isWithinBounds(column)) {
						continue;
					}
					int ground = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).getY();
					int from = Math.max(level.getMinY(), ground - BUILD_DEPTH), to = Math.min(level.getMaxY() - 5, ground + BUILD_DEPTH);
					for (int y = from; y < to; y++) {
						BlockPos bottom = new BlockPos(column.getX(), y, column.getZ());
						if (StarlightPortalBlock.build(level, bottom, axis)) {
							return bottom.above();
						}
					}
				}
			}
		}
		return null;
	}
}
