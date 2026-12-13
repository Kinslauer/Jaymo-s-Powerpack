package com.jaymoskingdoms;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Gas lamps (Dege's implant picks, 2026-12-13, "street: gas lamps that light at dusk"): a steam town's streets are lined
 * with them ({@link #line}), and they light themselves at dusk and go out at dawn ({@link GasLampBlock}). Anyone can craft
 * one (a lantern on an iron post on blackstone) for their own street.
 */
public final class GasLamps {
	// ===== the knobs ================================================================================================
	/** How far apart (blocks) the lamps stand along a street, on each side (the sides take turns). */
	static final int EVERY = 9;
	/** No lamp this near the square round the bell (blocks from it, along the street). */
	static final int SQUARE = 4;
	// ================================================================================================================

	public static Block LAMP;
	public static Item LAMP_ITEM;

	private GasLamps() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("gas_lamp"));
		LAMP = Registry.register(BuiltInRegistries.BLOCK, key, new GasLampBlock(BlockBehaviour.Properties.of().setId(key)
			.mapColor(MapColor.METAL).strength(3.0F).sound(SoundType.LANTERN).noOcclusion().pushReaction(PushReaction.DESTROY)
			.lightLevel(state -> state.getValue(GasLampBlock.LIT) ? GasLampBlock.LIGHT : 0)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("gas_lamp"));
		LAMP_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(LAMP, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(LAMP_ITEM));
	}

	/**
	 * (From {@link SteamTowns#found}) Lamps along a new town's street, {@code x0..x1} by {@code z0..z1} in the town's
	 * frame: down both sides, taking turns, {@link #EVERY} apart, wherever there's room for one beside the road.
	 */
	static void line(ServerLevel level, CampBuildings.Placer frame, int[] street) {
		boolean alongZ = street[3] - street[1] >= street[2] - street[0];
		int from = alongZ ? street[1] : street[0], to = alongZ ? street[3] : street[2];
		boolean dark = GasLampBlock.dark(level);
		int n = 0;
		for (int along = from + 1; along < to; along += EVERY) {
			if (Math.abs(along) <= SQUARE) {
				continue;
			}
			// one side, then the other
			int side = n++ % 2 == 0 ? (alongZ ? street[0] : street[1]) - 1 : (alongZ ? street[2] : street[3]) + 1;
			BlockPos at = alongZ ? frame.at(side, 0, along) : frame.at(along, 0, side);
			if (room(level, at)) {
				level.setBlock(at, LAMP.defaultBlockState().setValue(GasLampBlock.LIT, dark), Block.UPDATE_ALL);
			}
		}
	}

	/** Whether a lamp fits at {@code at}: open air for it and its head, on solid ground. */
	private static boolean room(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
			&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
	}
}
