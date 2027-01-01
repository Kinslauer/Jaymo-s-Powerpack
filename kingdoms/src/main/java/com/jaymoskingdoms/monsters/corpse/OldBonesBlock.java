package com.jaymoskingdoms.monsters.corpse;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Old bones (Hunter's Road 3, row F2; kingdoms/art/old_skeleton and fallen_warrior): the dead nobody came for, a skeleton
 * slumped against the rock or a warrior still kneeling in his armour, lying in the caves ({@link OldBonesFeature}). Now and
 * then one still has his blade ({@link #BLADE}): take it with an empty hand, an old and worn one (a stone sword from the
 * skeleton, an iron one from the warrior). The bones come away as bone meal and bones; the warrior's harness gives a little iron.
 */
public class OldBonesBlock extends Block {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty BLADE = BooleanProperty.create("blade");
	/** How worn a blade taken from the dead is: at least and at most this share of it gone. */
	static final float WORN_LEAST = 0.55F, WORN_MOST = 0.9F;

	static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 12.0, 15.0);

	public OldBonesBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(BLADE, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, BLADE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return net.minecraft.world.phys.shapes.Shapes.empty();
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!state.getValue(BLADE)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			ItemStack blade = com.jaymoskingdoms.player.gear.Crude.stack(this == CorpseEaters.FALLEN_WARRIOR ? Items.IRON_SWORD : Items.STONE_SWORD);
			float worn = WORN_LEAST + server.getRandom().nextFloat() * (WORN_MOST - WORN_LEAST);
			blade.setDamageValue((int) (blade.getMaxDamage() * worn));
			if (!player.getInventory().add(blade)) {
				player.drop(blade, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			server.setBlockAndUpdate(pos, state.setValue(BLADE, false));
			server.playSound(null, pos, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.8F, 0.7F);
		}
		return InteractionResult.SUCCESS;
	}

	/** A random standing for one lying in the world: facing any way, with its blade at {@code bladeChance}. */
	static BlockState lying(Block block, net.minecraft.util.RandomSource random, float bladeChance) {
		return block.defaultBlockState().setValue(FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random))
			.setValue(BLADE, random.nextFloat() < bladeChance);
	}
}
