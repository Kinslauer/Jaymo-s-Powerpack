package com.jaymospowers.power.nanite.block;

import com.jaymospowers.power.nanite.server.CocoonServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A Nanite Cocoon (Andy's pick s5, see {@link CocoonServer}): where you died with nanites in you, your nanites closed round
 * everything you carried in a lump of cubes. Nothing breaks it (lava, fire, explosions, withers) and it never goes away. You,
 * or someone on your side, open it with a right-click; anyone else has to hold right-click and cut it open, which takes time.
 */
public class NaniteCocoonBlock extends BaseEntityBlock {
	/** Around its lump of cubes (not a whole block: you can see past it, and aim at what's behind it). */
	private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 13.0, 14.0);

	public NaniteCocoonBlock(final Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		return SHAPE;
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
		return new NaniteCocoonBlockEntity(pos, state);
	}

	/** Opening it, or a moment more of cutting it open (whatever's in hand; held down, the game uses it again and again). */
	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		if (level instanceof ServerLevel server && player instanceof ServerPlayer opener) {
			CocoonServer.use(server, pos, opener);
		}
		return InteractionResult.SUCCESS;
	}
}
