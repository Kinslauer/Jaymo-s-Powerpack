package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The climate patch's house blocks: the rain barrel ({@link RainBarrelBlock}) and the wall air gauge ({@link GaugeBlock}); and
 * the water picks' bark rain catcher, sun still and dew cloth ({@link BarkCatcherBlock}, {@link SunStillBlock}, {@link DewClothBlock}).
 * (The climate stove, {@link RegulatorBlock}, is registered with the hearth it shares its block entity with: {@link Warmth}.)
 */
public final class HouseBlocks {
	public static RainBarrelBlock RAIN_BARREL;
	public static GaugeBlock GAUGE;
	public static Item RAIN_BARREL_ITEM, GAUGE_ITEM;
	public static Block BARK_CATCHER, SUN_STILL, DEW_CLOTH;

	private HouseBlocks() {
	}

	/** A block and its item, by id. */
	private static Block block(String id, java.util.function.Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id(id));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(itemKey)));
		return block;
	}

	static void register() {
		// wood, so a builder crew pays for one as for any plank (Kingdoms' Materials reads the note-block instrument)
		ResourceKey<Block> barrelKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("rain_barrel"));
		RAIN_BARREL = Registry.register(BuiltInRegistries.BLOCK, barrelKey, new RainBarrelBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS).strength(2.0F).sound(BlockSoundSets.WOOD).ignitedByLava().noOcclusion().setId(barrelKey)));
		ResourceKey<Item> barrelItem = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("rain_barrel"));
		RAIN_BARREL_ITEM = Registry.register(BuiltInRegistries.ITEM, barrelItem, new BlockItem(RAIN_BARREL,
			new Item.Properties().useBlockDescriptionPrefix().setId(barrelItem)));
		ResourceKey<Block> gaugeKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("air_gauge"));
		GAUGE = Registry.register(BuiltInRegistries.BLOCK, gaugeKey, new GaugeBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.GOLD).strength(1.0F).sound(BlockSoundSets.COPPER).noOcclusion().pushReaction(PushReaction.POPPED).setId(gaugeKey)));
		ResourceKey<Item> gaugeItem = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("air_gauge"));
		GAUGE_ITEM = Registry.register(BuiltInRegistries.ITEM, gaugeItem, new BlockItem(GAUGE,
			new Item.Properties().useBlockDescriptionPrefix().setId(gaugeItem)));
		// (water picks) the bark rain catcher, the sun still and the dew cloth
		BARK_CATCHER = block("bark_catcher", BarkCatcherBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.instrument(NoteBlockInstrument.BASS).strength(1.0F).sound(BlockSoundSets.WOOD).ignitedByLava().noOcclusion());
		SUN_STILL = block("sun_still", SunStillBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.NONE)
			.strength(0.5F).sound(BlockSoundSets.GLASS).noOcclusion().pushReaction(PushReaction.POPPED));
		DEW_CLOTH = block("dew_cloth", DewClothBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOL)
			.strength(0.2F).sound(BlockSoundSets.WOOL).ignitedByLava().noOcclusion().pushReaction(PushReaction.POPPED));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(RAIN_BARREL_ITEM);
			output.accept(BARK_CATCHER);
			output.accept(SUN_STILL);
			output.accept(DEW_CLOTH);
			output.accept(GAUGE_ITEM);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(output -> output.accept(GAUGE_ITEM));
	}
}
