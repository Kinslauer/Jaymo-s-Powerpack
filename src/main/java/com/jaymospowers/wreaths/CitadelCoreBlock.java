package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Star-Iron Citadel Core: the heart of a Farwatch hall ({@code FarwatchStation}). Within {@link WreathBlocks#CORE_REACH}
 * blocks it refills every worn sigil wreath and empowers every wreath beacon within reach so any wreath draws from it.
 */
public final class CitadelCoreBlock extends Block implements EntityBlock {
	static final int COLOR = 0xFFF2C9;

	CitadelCoreBlock(Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CitadelCoreEntity(pos, state);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) {
			return InteractionResult.SUCCESS;
		}
		SigilWreath worn = SigilWreaths.working(sp);
		if (worn == null) {
			return InteractionResult.PASS;
		}
		ItemStack stack = SigilWreaths.worn(sp, worn);
		SigilWreaths.addCharge(stack, WreathBlocks.BEACON_GAIN * 2);
		MagicFx.stroke(server, Vec3.atCenterOf(pos), WreathWork.chest(sp), new Vec3(0.0, 0.8, 0.0), 0.2F, COLOR, 14);
		server.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7F, 1.4F);
		sp.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.left", stack.getHoverName(), SigilWreathItem.percent(stack))
			.withColor(worn.color));
		return InteractionResult.SUCCESS;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(3) == 0) {
			level.addParticle(MagicFx.wisp(COLOR, 0.85F),
				pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5,
				pos.getY() + 0.5 + (random.nextDouble() - 0.5) * 0.5,
				pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.5,
				0.0, 0.025, 0.0);
		}
	}
}
