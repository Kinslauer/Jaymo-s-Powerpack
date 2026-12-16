package com.jaymoskingdoms.bomd;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the Void Blossom sleeps (Bosses of Mass Destruction's {@code VoidBlossomSummonBlock}; LGPL-3.0, miyo6032): an
 * unseen, unbreakable block on its cavern's floor that looks, once a second, for a player within forty blocks; when one
 * comes, the Void Blossom rises there and the block is gone. The old mod's block entity is a scheduled tick here.
 */
public final class VoidBlossomSummonBlock extends Block {
	static final int EVERY = 20;
	static final double REACH = 40.0;

	public VoidBlossomSummonBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (!oldState.is(this)) {
			level.scheduleTick(pos, this, EVERY);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(REACH), p -> !p.isSpectator() && p.isAlive()).isEmpty()) {
			level.scheduleTick(pos, this, EVERY);
			return;
		}
		level.removeBlock(pos, false);
		VoidBlossom.rise(level, new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5), null);
	}
}
