package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Ancient Carved Blackstone (Bosses of Mass Destruction's {@code GauntletBlackstoneBlock}; LGPL-3.0, miyo6032): five
 * stand in a cross at the heart of the Gauntlet's arena, red sparks drifting off them. Break one of the four round the
 * middle and the Nether Gauntlet rises out of the middle one, and the sealed shrine round it crumbles away.
 */
public final class GauntletBlackstoneBlock extends Block {
	public GauntletBlackstoneBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (level instanceof ServerLevel server) {
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				BlockPos middle = pos.relative(dir);
				if (server.getBlockState(middle).is(this)) {
					rise(server, middle);
					break;
				}
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	/** The Gauntlet comes out of the shrine whose middle stone is at {@code middle}, and the shrine crumbles, layer by layer. */
	static void rise(ServerLevel level, BlockPos middle) {
		NetherGauntlet gauntlet = NetherArena.NETHER_GAUNTLET.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
		if (gauntlet != null) {
			gauntlet.snapTo(middle.getX() + 0.5, middle.getY() - 0.5, middle.getZ() + 0.5, 0.0F, 0.0F);
			level.addFreshEntity(gauntlet);
		}
		Events events = Events.of(level);
		for (int y = -1; y <= 4; y++) {
			int layer = y;
			events.add(10 + y * 5, () -> {
				for (int x = -1; x <= 1; x++) {
					for (int z = -1; z <= 1; z++) {
						BlockPos p = middle.offset(x, layer, z);
						if (!level.getBlockState(p).isAir()) {
							level.destroyBlock(p, false);
						}
					}
				}
			});
		}
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		Vec3 at = Vec3.atCenterOf(pos).add(BomdMath.randVec(random).normalize());
		level.addParticle(Fx.spark(NetherGauntlet.RED, 0.5F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
	}
}
