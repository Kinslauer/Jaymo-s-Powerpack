package com.jaymospowers.implant;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Meditate;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Dege's pick (2026-12-13, "chair: menu"): the fitting chair. A brass and dark-oak chair with a high back, in
 * {@code #jaymospowers:seats}, so you sit in it with an empty hand as on any seat ({@link com.jaymospowers.core.Sitting}).
 * Sitting down in it opens the fitting menu ({@link Fitting}): a smith or the Mad Tinkerer near fits you for coin, a
 * skilled hand fits themselves, anyone else sees what's in. A fitting in it is gentle. Crafted (copper, planks, iron).
 */
public class FittingChair extends HorizontalDirectionalBlock {
	public static Block BLOCK;

	/** The seat and legs, then the back behind the sitter (it faces the way {@code FACING} says, the back on the other side). */
	private static final VoxelShape SEAT = Block.box(1, 0, 1, 15, 10, 15);
	private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

	static {
		SHAPES.put(Direction.NORTH, Shapes.or(SEAT, Block.box(1, 10, 13, 15, 16, 15)));
		SHAPES.put(Direction.SOUTH, Shapes.or(SEAT, Block.box(1, 10, 1, 15, 16, 3)));
		SHAPES.put(Direction.EAST, Shapes.or(SEAT, Block.box(1, 10, 1, 3, 16, 15)));
		SHAPES.put(Direction.WEST, Shapes.or(SEAT, Block.box(13, 10, 1, 15, 16, 15)));
	}

	public FittingChair(Block.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("fitting_chair"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new FittingChair(BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.COLOR_ORANGE)
			.strength(2.0F, 4.0F).sound(SoundType.COPPER).noOcclusion()));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("fitting_chair"));
		Item item = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(BLOCK, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(item));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	/** It faces whoever set it down, so they sit facing the way they came from. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.getOrDefault(state.getValue(FACING), SEAT);
	}

	/** Where {@code player} sits in a fitting chair now (its block), or null. */
	public static @Nullable BlockPos sitsIn(ServerPlayer player) {
		if (BLOCK == null || !Meditate.seated(player)) {
			return null;
		}
		BlockPos at = player.blockPosition();
		if (player.level().getBlockState(at).is(BLOCK)) {
			return at;
		}
		return player.level().getBlockState(at.below()).is(BLOCK) ? at.below() : null;
	}
}
