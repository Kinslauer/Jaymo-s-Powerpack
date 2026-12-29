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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Farwatch brazier of dark star iron holding a floating flame or stone of its element: standing within
 * {@link WreathBlocks#BEACON_REACH} blocks refills the matching sigil wreath (or Indigo Mercy at any beacon, or any
 * wreath when boosted by a nearby {@link CitadelCoreBlock}).
 */
public final class WreathBeaconBlock extends Block implements EntityBlock {
	private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 12.0, 14.0);

	public final SigilWreath wreath;

	WreathBeaconBlock(Properties properties, SigilWreath wreath) {
		super(properties);
		this.wreath = wreath;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new WreathBeaconEntity(pos, state);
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
		boolean boosted = WreathBlocks.coreNear(server, pos);
		if (worn != this.wreath && worn != SigilWreath.MERCY && !boosted) {
			return InteractionResult.PASS;
		}
		ItemStack stack = SigilWreaths.worn(sp, worn);
		int gain = boosted && worn == this.wreath ? WreathBlocks.BEACON_GAIN * 2 : WreathBlocks.BEACON_GAIN;
		SigilWreaths.addCharge(stack, gain);
		Vec3 from = Vec3.atCenterOf(pos).add(0.0, 0.35, 0.0);
		MagicFx.stroke(server, from, WreathWork.chest(sp), new Vec3(0.0, 0.6, 0.0), 0.16F, this.wreath.color, 12);
		server.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6F, 1.35F);
		sp.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.left", stack.getHoverName(), SigilWreathItem.percent(stack))
			.withColor(worn.color));
		return InteractionResult.SUCCESS;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(3) == 0) {
			level.addParticle(MagicFx.wisp(this.wreath.color, 0.75F),
				pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.25,
				pos.getY() + 0.78 + random.nextDouble() * 0.15,
				pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.25,
				0.0, 0.02, 0.0);
		}
	}
}
