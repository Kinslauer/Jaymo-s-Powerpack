package com.jaymoskingdoms.savage;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * The Savage family (otherworld-12b): the thornwild and the mound veld ({@code lands.Lands}), the termite mounds that rise
 * in them ({@link TermiteMound}, {@link SavageFeatures}), the aardvark that opens them ({@link Aardvark}), the hyena that hunts it ({@link Hyena}), the Sunken Larder (data only), and the Last
 * Picket, a Retaking outpost the wild took back (data only: {@code worldgen/structure/last_picket}).
 */
public final class Savage {
	public static Block TERMITE_MOUND;
	public static EntityType<Aardvark> AARDVARK;
	public static EntityType<Hyena> HYENA;

	/** A mound's stock runs 0 (an empty shell) to this; a new one grown by the termites starts at {@link #STOCK_NEW}, one a hand sets down at {@link #STOCK_PLACED}. */
	static final int STOCK_MAX = 3, STOCK_NEW = 1, STOCK_PLACED = 2;
	/** A mound with this much stock or more is worth an aardvark's while, and its soil is kept good. */
	static final int STOCK_RICH = 2;

	private Savage() {
	}

	public static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("termite_mound"));
		TERMITE_MOUND = Registry.register(BuiltInRegistries.BLOCK, key, new TermiteMound(BlockBehaviour.Properties.of().setId(key)
			.mapColor(MapColor.COLOR_ORANGE).strength(1.0F).sound(SoundType.ROOTED_DIRT).randomTicks()));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("termite_mound"));
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(TERMITE_MOUND, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.insertAfter(Items.COARSE_DIRT, TERMITE_MOUND.asItem()));
		AARDVARK = Beasts.type("aardvark", EntityType.Builder.of(Aardvark::new, MobCategory.CREATURE).sized(0.9F, 0.8F).clientTrackingRange(8),
			Aardvark.createAttributes());
		SpawnPlacements.register(AARDVARK, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Aardvark::checkSpawn);
		HYENA = Beasts.type("hyena", EntityType.Builder.of(Hyena::new, MobCategory.CREATURE).sized(0.9F, 1.0F).clientTrackingRange(8),
			Hyena.createAttributes());
		SpawnPlacements.register(HYENA, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Hyena::checkSpawn);
		SavageFeatures.register();
		HyenaDen.register();
	}
}
