package com.jaymoskitchen.olive;

import com.jaymoskitchen.JaymosKitchen;
import java.util.List;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.material.MapColor;

/**
 * Marble (k7, C4; Mythos and Mortals' idea, our own art): the white stone the Pillared folk built their temples and halls
 * of. Marble itself lies in seams under the warm grasslands and the hills ({@code worldgen/feature/ore_marble.json});
 * sympathy: it is limestone the earth's heat has worked, so calcite fired in a furnace turns to it too. It is cut into
 * bricks and pillars, smoothed in a furnace, and smooth marble inlaid with gold makes gold-veined marble. Kingdoms builds
 * the Pillared ruins of it, and the warm towns' masons sell it.
 */
public final class Marble {
	public static Block MARBLE, MARBLE_BRICKS, MARBLE_PILLAR, SMOOTH_MARBLE, GOLD_VEINED_MARBLE;

	private Marble() {
	}

	static void register() {
		MARBLE = Olives.block("marble", Block::new, stone(MapColor.QUARTZ));
		MARBLE_BRICKS = Olives.block("marble_bricks", Block::new, stone(MapColor.QUARTZ));
		MARBLE_PILLAR = Olives.block("marble_pillar", RotatedPillarBlock::new, stone(MapColor.QUARTZ));
		SMOOTH_MARBLE = Olives.block("smooth_marble", Block::new, stone(MapColor.QUARTZ));
		GOLD_VEINED_MARBLE = Olives.block("gold_veined_marble", Block::new, stone(MapColor.QUARTZ));
		List<Item> items = List.of(Olives.blockItem("marble", MARBLE), Olives.blockItem("marble_bricks", MARBLE_BRICKS),
			Olives.blockItem("marble_pillar", MARBLE_PILLAR), Olives.blockItem("smooth_marble", SMOOTH_MARBLE),
			Olives.blockItem("gold_veined_marble", GOLD_VEINED_MARBLE));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> items.forEach(i -> output.accept(new ItemStack(i))));

		// seams under the warm grasslands, the hills and the badlands, like diorite's
		BiomeModifications.addFeature(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW, Biomes.SAVANNA,
				Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA, Biomes.WINDSWEPT_HILLS, Biomes.BADLANDS, Biomes.WOODED_BADLANDS),
			GenerationStep.Decoration.UNDERGROUND_ORES, ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("ore_marble")));
	}

	/** Stone like quartz: as hard as stone to mine (a pickaxe for drops). */
	private static BlockBehaviour.Properties stone(MapColor color) {
		return BlockBehaviour.Properties.of().mapColor(color).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops()
			.strength(1.5F, 6.0F).sound(BlockSoundSets.STONE);
	}
}
