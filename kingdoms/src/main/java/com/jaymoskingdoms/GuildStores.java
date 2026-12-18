package com.jaymoskingdoms;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Andy's Taverns &amp; Adventurers pick g10 (2026-12-18), the guild's furniture, part two: the guild's stores, our own
 * names and art.
 * <ul>
 * <li><b>Spoils barrels</b>, banded in iron (three rows), gold (four) or diamond (six): a guild's trips bring their
 * spoils home to these first, the biggest first ({@link TavernTrips}), then to plain barrels.</li>
 * <li><b>The supply crate</b>: three rows; a party setting out takes its food from the house's crates first.</li>
 * <li><b>The gold hoard</b>: a pile of coin and bars that grows four steps high, each step a gold block's worth. The
 * tavern's takings go on it ({@link TavernRooms#take}): a hoard by a chest or barrel makes a treasury just as a gold
 * block does, the pile rises before a new one is begun, and a new pile is a hoard. Broken, it gives nine gold ingots
 * a step.</li>
 * </ul>
 */
final class GuildStores {
	static Block IRON_SPOILS, GOLD_SPOILS, DIAMOND_SPOILS, SUPPLY_CRATE, HOARD;
	static Item IRON_SPOILS_ITEM, GOLD_SPOILS_ITEM, DIAMOND_SPOILS_ITEM, SUPPLY_CRATE_ITEM, HOARD_ITEM;
	static BlockEntityType<Store> STORE;
	/** The hoard's height, in gold blocks' worth. */
	static final IntegerProperty PILE = IntegerProperty.create("pile", 1, 4);
	static final int PILES = 4;

	private GuildStores() {
	}

	enum Kind {
		IRON_SPOILS(3, "iron_spoils_barrel"), GOLD_SPOILS(4, "gold_spoils_barrel"), DIAMOND_SPOILS(6, "diamond_spoils_barrel"),
		SUPPLY(3, "supply_crate");

		final int rows;
		final String name;

		Kind(int rows, String name) {
			this.rows = rows;
			this.name = name;
		}

		boolean spoils() {
			return this != SUPPLY;
		}
	}

	static void register() {
		IRON_SPOILS = store(Kind.IRON_SPOILS);
		GOLD_SPOILS = store(Kind.GOLD_SPOILS);
		DIAMOND_SPOILS = store(Kind.DIAMOND_SPOILS);
		SUPPLY_CRATE = store(Kind.SUPPLY);
		ResourceKey<Block> hoardKey = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("gold_hoard"));
		HOARD = Registry.register(BuiltInRegistries.BLOCK, hoardKey, new Hoard(BlockBehaviour.Properties.of().setId(hoardKey).mapColor(MapColor.GOLD)
			.strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
		STORE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("guild_store"),
			new BlockEntityType<>(Store::new, java.util.Set.of(IRON_SPOILS, GOLD_SPOILS, DIAMOND_SPOILS, SUPPLY_CRATE)));
		IRON_SPOILS_ITEM = item(Kind.IRON_SPOILS.name, IRON_SPOILS);
		GOLD_SPOILS_ITEM = item(Kind.GOLD_SPOILS.name, GOLD_SPOILS);
		DIAMOND_SPOILS_ITEM = item(Kind.DIAMOND_SPOILS.name, DIAMOND_SPOILS);
		SUPPLY_CRATE_ITEM = item(Kind.SUPPLY.name, SUPPLY_CRATE);
		HOARD_ITEM = item("gold_hoard", HOARD);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(SUPPLY_CRATE_ITEM);
			output.accept(IRON_SPOILS_ITEM);
			output.accept(GOLD_SPOILS_ITEM);
			output.accept(DIAMOND_SPOILS_ITEM);
			output.accept(HOARD_ITEM);
		});
	}

	private static Block store(Kind kind) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(kind.name));
		return Registry.register(BuiltInRegistries.BLOCK, key, new StoreBlock(BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.WOOD)
			.strength(2.5F).sound(SoundType.WOOD), kind));
	}

	private static Item item(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	/** Whether {@code state} is one of the guild's stores (any kind). */
	static boolean store(BlockState state) {
		return state.getBlock() instanceof StoreBlock;
	}

	/** {@code state}'s rows if it's a spoils barrel; 0 if it isn't. */
	static int spoilsRows(BlockState state) {
		return state.getBlock() instanceof StoreBlock b && b.kind.spoils() ? b.kind.rows : 0;
	}

	static boolean supply(BlockState state) {
		return state.getBlock() instanceof StoreBlock b && b.kind == Kind.SUPPLY;
	}

	static boolean hoard(BlockState state) {
		return state.is(HOARD);
	}

	// ---- the stores ----------------------------------------------------------------------------------------------------

	static final class StoreBlock extends BaseEntityBlock {
		final Kind kind;

		StoreBlock(BlockBehaviour.Properties properties, Kind kind) {
			super(properties);
			this.kind = kind;
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new Store(pos, state);
		}

		@Override
		protected RenderShape getRenderShape(BlockState state) {
			return RenderShape.MODEL;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof Store box) {
				sp.openMenu(box);
				level.playSound(null, pos, this.kind == Kind.SUPPLY ? SoundEvents.CHEST_OPEN : SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5F,
					0.9F + level.getRandom().nextFloat() * 0.1F);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected boolean hasAnalogOutputSignal(BlockState state) {
			return true;
		}

		@Override
		protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, net.minecraft.core.Direction direction) {
			return net.minecraft.world.inventory.AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
		}
	}

	public static final class Store extends BaseContainerBlockEntity {
		private NonNullList<ItemStack> items;

		public Store(BlockPos pos, BlockState state) {
			super(STORE, pos, state);
			this.items = NonNullList.withSize(size(state), ItemStack.EMPTY);
		}

		private static int size(BlockState state) {
			return state.getBlock() instanceof StoreBlock b ? b.kind.rows * 9 : 27;
		}

		private Kind kind() {
			return this.getBlockState().getBlock() instanceof StoreBlock b ? b.kind : Kind.SUPPLY;
		}

		@Override
		public int getContainerSize() {
			return this.items.size();
		}

		@Override
		protected NonNullList<ItemStack> getItems() {
			return this.items;
		}

		@Override
		protected void setItems(NonNullList<ItemStack> items) {
			this.items = items;
		}

		@Override
		protected Component getDefaultName() {
			return Component.translatable("container.jaymoskingdoms." + this.kind().name);
		}

		@Override
		protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
			return switch (this.kind().rows) {
				case 4 -> new ChestMenu(MenuType.GENERIC_9x4, id, inventory, this, 4);
				case 6 -> ChestMenu.sixRows(id, inventory, this);
				default -> ChestMenu.threeRows(id, inventory, this);
			};
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.items = NonNullList.withSize(size(this.getBlockState()), ItemStack.EMPTY);
			ContainerHelper.loadAllItems(input, this.items);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			ContainerHelper.saveAllItems(output, this.items);
		}
	}

	// ---- the hoard -----------------------------------------------------------------------------------------------------

	static final class Hoard extends Block {
		private static final VoxelShape[] SHAPES = {
			Block.box(2, 0, 2, 14, 4, 14), Block.box(1, 0, 1, 15, 7, 15), Block.box(1, 0, 1, 15, 11, 15), Block.box(0, 0, 0, 16, 14, 16)};

		Hoard(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.defaultBlockState().setValue(PILE, 1));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(PILE);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPES[state.getValue(PILE) - 1];
		}
	}
}
