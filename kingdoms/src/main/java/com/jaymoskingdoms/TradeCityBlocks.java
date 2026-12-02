package com.jaymoskingdoms;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A trade city's own blocks ({@link TradeCities}), their models and textures Celestial Ascent's by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): the bank counter ({@link CityBank}), the market stall ({@link ShopStalls}), the
 * order board ({@link CityOrders}), the relic pedestal, the celestial crystal that crowns the Star Spire, and the titan
 * anvil of the Titansmith's forge ({@link Titansmiths}). All but the crystal are the city's, and can't be broken out of it
 * (as the titans' altars can't).
 */
public final class TradeCityBlocks {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

	/** What a block does when used. */
	enum Kind {
		BANK_COUNTER, SHOP_STALL, QUEST_BOARD, RELIC_PEDESTAL, CELESTIAL_CRYSTAL, TITAN_ANVIL
	}

	public static Block BANK_COUNTER, SHOP_STALL, QUEST_BOARD, RELIC_PEDESTAL, CELESTIAL_CRYSTAL, TITAN_ANVIL;
	public static BlockEntityType<ShopStallEntity> STALL_ENTITY;

	private TradeCityBlocks() {
	}

	static void register() {
		BANK_COUNTER = block("bank_counter", Kind.BANK_COUNTER, MapColor.QUARTZ, SoundType.WOOD, 0,
			Shapes.or(Shapes.box(0, 0, 0.125, 1, 0.875, 1), Shapes.box(0, 0.875, 0, 1, 1, 1)), CityBlock::new);
		SHOP_STALL = block("shop_stall", Kind.SHOP_STALL, MapColor.WOOD, SoundType.WOOD, 0,
			Shapes.or(Shapes.box(0, 0, 0, 1, 0.75, 1), Shapes.box(0, 0.75, 0.75, 1, 1, 1)), StallBlock::new);
		QUEST_BOARD = block("quest_board", Kind.QUEST_BOARD, MapColor.WOOD, SoundType.WOOD, 0, Shapes.box(0, 0, 0.75, 1, 1, 1), CityBlock::new);
		RELIC_PEDESTAL = block("relic_pedestal", Kind.RELIC_PEDESTAL, MapColor.COLOR_PURPLE, SoundType.AMETHYST, 10,
			Shapes.or(Shapes.box(0.125, 0, 0.125, 0.875, 0.1875, 0.875), Shapes.box(0.25, 0.1875, 0.25, 0.75, 0.75, 0.75),
				Shapes.box(0.125, 0.75, 0.125, 0.875, 0.875, 0.875)), CityBlock::new);
		CELESTIAL_CRYSTAL = block("celestial_crystal", Kind.CELESTIAL_CRYSTAL, MapColor.COLOR_LIGHT_BLUE, SoundType.AMETHYST, 15,
			Shapes.box(0.125, 0, 0.125, 0.875, 0.1875, 0.875), CityBlock::new);
		TITAN_ANVIL = block("titan_anvil", Kind.TITAN_ANVIL, MapColor.METAL, SoundType.ANVIL, 0,
			Shapes.or(Shapes.box(0.125, 0, 0.125, 0.875, 0.25, 0.875), Shapes.box(0.25, 0.25, 0.3125, 0.75, 0.625, 0.6875),
				Shapes.box(0, 0.625, 0.1875, 1, 1, 0.8125)), CityBlock::new);
		STALL_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("shop_stall"),
			new BlockEntityType<>(ShopStallEntity::new, Set.of(SHOP_STALL)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			for (Block b : new Block[] {BANK_COUNTER, SHOP_STALL, QUEST_BOARD, RELIC_PEDESTAL, CELESTIAL_CRYSTAL, TITAN_ANVIL}) {
				output.accept(b);
			}
		});
	}

	/** What a block is made from: its properties, what it does, and its shape facing north. */
	@FunctionalInterface
	interface Maker {
		Block make(BlockBehaviour.Properties properties, Kind kind, VoxelShape north);
	}

	private static Block block(String name, Kind kind, MapColor color, SoundType sound, int light, VoxelShape north, Maker maker) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(color).sound(sound).noOcclusion().lightLevel(s -> light);
		// the crystal can be prised off its spire; the rest are the city's
		p = kind == Kind.CELESTIAL_CRYSTAL ? p.strength(1.5F, 6.0F) : p.strength(-1.0F, 3600000.0F);
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, maker.make(p.setId(key), kind, north));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, key.identifier());
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}

	/** {@code shape}, made facing north, turned to face {@code to}. */
	static VoxelShape turn(VoxelShape shape, Direction to) {
		VoxelShape[] out = {Shapes.empty()};
		int times = (to.get2DDataValue() - Direction.NORTH.get2DDataValue() + 4) % 4;
		shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
			double ax1 = x1, az1 = z1, ax2 = x2, az2 = z2;
			for (int i = 0; i < times; i++) {
				double nx1 = 1 - az2, nz1 = ax1, nx2 = 1 - az1, nz2 = ax2;
				ax1 = nx1;
				az1 = nz1;
				ax2 = nx2;
				az2 = nz2;
			}
			out[0] = Shapes.or(out[0], Shapes.box(ax1, y1, az1, ax2, y2, az2));
		});
		return out[0];
	}

	/** One of the city's blocks: it faces the way it was set, and does its {@link Kind}'s work when used. */
	public static class CityBlock extends Block {
		final Kind kind;
		private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

		CityBlock(BlockBehaviour.Properties properties, Kind kind, VoxelShape north) {
			super(properties);
			this.kind = kind;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				this.shapes.put(d, turn(north, d));
			}
			this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}

		@Override
		protected BlockState rotate(BlockState state, Rotation rotation) {
			return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
		}

		@Override
		protected BlockState mirror(BlockState state, Mirror mirror) {
			return state.rotate(mirror.getRotation(state.getValue(FACING)));
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return this.shapes.getOrDefault(state.getValue(FACING), Shapes.block());
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (this.kind == Kind.CELESTIAL_CRYSTAL || this.kind == Kind.RELIC_PEDESTAL) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				switch (this.kind) {
					case BANK_COUNTER -> CityBank.atCounter(server, sp, pos);
					case SHOP_STALL -> ShopStalls.use(server, sp, pos);
					case QUEST_BOARD -> CityOrders.open(server, sp, pos);
					case TITAN_ANVIL -> Titansmiths.atAnvil(server, sp, pos);
					default -> {
					}
				}
			}
			return InteractionResult.SUCCESS;
		}
	}

	/** The market stall, which holds what's for sale ({@link ShopStallEntity}). */
	public static class StallBlock extends CityBlock implements EntityBlock {
		StallBlock(BlockBehaviour.Properties properties, Kind kind, VoxelShape north) {
			super(properties, kind, north);
		}

		@Override
		public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new ShopStallEntity(pos, state);
		}
	}
}
