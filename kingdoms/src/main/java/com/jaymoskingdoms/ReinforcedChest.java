package com.jaymoskingdoms;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;

/**
 * The Reinforced Chest: an illager cache, an iron-bound chest. Andy's Immersive Pillagers pick (2026-12-24): "Add it.
 * Illager caches become reinforced chests, and picking the lock still works at the same level". The block, its look
 * (Conczin's texture, textures/entity/chest/reinforced_chest.png) and its unlock sound come from Conczin's Immersive
 * Pillagers (GPL-3.0, with his permission); the lock is ours ({@link Lockpicking}): the labs' caches
 * ({@link IllagerBuildings#lab}) are reinforced chests locked as their chests were, at {@link RaiderGear#KEY_LEVEL}, so a
 * rusty key turns it (with its own sound, {@link #UNLOCK}) and a lockpick picks it as before. It shrugs off blasts, and it
 * stands alone: two side by side don't join into a double chest. Broken once open, it drops itself.
 */
public final class ReinforcedChest {
	public static Block BLOCK;
	public static Item ITEM;
	public static BlockEntityType<Entity> ENTITY;
	/** A rusty key turning in one. */
	public static final SoundEvent UNLOCK = sound("block.reinforced_chest.unlock");

	private ReinforcedChest() {
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("reinforced_chest"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new ChestBlockType(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.strength(2.5F, 1200.0F).sound(SoundType.WOOD).setId(key)));
		ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("reinforced_chest"),
			new BlockEntityType<>(Entity::new, java.util.Set.of(BLOCK)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("reinforced_chest"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(BLOCK, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.insertAfter(Items.TRAPPED_CHEST, ITEM));
	}

	/** The block: a chest of its own kind that never joins a neighbour. */
	static final class ChestBlockType extends ChestBlock {
		ChestBlockType(BlockBehaviour.Properties properties) {
			super(() -> ENTITY, SoundEvents.CHEST_OPEN, SoundEvents.CHEST_CLOSE, properties);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			return this.defaultBlockState()
				.setValue(FACING, context.getHorizontalDirection().getOpposite())
				.setValue(TYPE, ChestType.SINGLE)
				.setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new Entity(pos, state);
		}
	}

	/** Its block entity: a chest's. */
	public static final class Entity extends ChestBlockEntity {
		public Entity(BlockPos pos, BlockState state) {
			super(ENTITY, pos, state);
		}

		@Override
		protected void signalOpenCount(Level level, BlockPos pos, BlockState state, int oldOpenCount, int openCount) {
			super.signalOpenCount(level, pos, state, oldOpenCount, openCount);
			if (oldOpenCount != openCount) {
				level.updateNeighborsAt(pos, state.getBlock());
			}
		}
	}
}
