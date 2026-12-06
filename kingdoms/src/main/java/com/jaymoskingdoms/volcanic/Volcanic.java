package com.jaymoskingdoms.volcanic;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.lands.LandBlocks;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * The Volcanic family (otherworld-12a): the cinder fields and smoking crags ({@code lands.Lands}), the cinder cones that
 * rise in them ({@link VolcanicFeatures}), the cinderfowl that lives there ({@link Cinderfowl}), its buried clutch
 * ({@link CinderfowlEgg}), the warm egg it gives, and the Anvil-Father's vent forge (data only:
 * {@code worldgen/structure/vent_forge}).
 */
public final class Volcanic {
	public static Block CINDERFOWL_EGG;
	public static Item WARM_EGG;
	public static EntityType<Cinderfowl> CINDERFOWL;

	/** Heat within reach of a buried egg: how far down and out the warm blocks may lie. */
	static final int HEAT_DEPTH = 3, HEAT_REACH = 2;
	/** A clutch hatches on a random tick this often (1 in n): in warm ground, and in cold ground (slow, but never lost). */
	static final int HATCH_WARM_ONE_IN = 6, HATCH_COLD_ONE_IN = 40;
	/** A fowl with no warm ground within reach buries a clutch in cold ground this rarely (1 in n tries). */
	static final int COLD_BURY_ONE_IN = 4;
	/** Clutches within this many blocks of a new one, at most this many (a mound is a few eggs, not a field of them). */
	static final double CLUTCH_SPACING = 4.0;
	static final long MOUND_MAX = 4;
	/** The warm egg: what it feeds, and how long it keeps fire off (ticks). */
	static final int EGG_NUTRITION = 5, FIRE_PROOF_TICKS = 1200;
	static final float EGG_SATURATION = 0.6F;

	private Volcanic() {
	}

	public static void register() {
		ResourceKey<Block> eggKey = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("cinderfowl_egg"));
		CINDERFOWL_EGG = Registry.register(BuiltInRegistries.BLOCK, eggKey, new CinderfowlEgg(BlockBehaviour.Properties.of().setId(eggKey)
			.mapColor(MapColor.COLOR_ORANGE).strength(0.4F).sound(SoundType.GRAVEL).noOcclusion().randomTicks()));
		ResourceKey<Item> eggItem = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("warm_egg"));
		WARM_EGG = Registry.register(BuiltInRegistries.ITEM, eggItem, new Item(new Item.Properties().setId(eggItem)
			.food(new FoodProperties.Builder().nutrition(EGG_NUTRITION).saturationModifier(EGG_SATURATION).build(),
				Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, FIRE_PROOF_TICKS, 0))).build())));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> output.insertAfter(Items.EGG, WARM_EGG));
		CINDERFOWL = Beasts.type("cinderfowl", EntityType.Builder.of(Cinderfowl::new, MobCategory.CREATURE).sized(0.6F, 1.1F).clientTrackingRange(8),
			Cinderfowl.createAttributes());
		SpawnPlacements.register(CINDERFOWL, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Cinderfowl::checkSpawn);
		VolcanicFeatures.register();
	}

	/** How much heat the ground under (and round) {@code pos} holds: the count of magma, smoldering basalt and lava blocks within reach. */
	public static int heat(LevelReader level, BlockPos pos) {
		int heat = 0;
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-HEAT_REACH, -HEAT_DEPTH, -HEAT_REACH), pos.offset(HEAT_REACH, 0, HEAT_REACH))) {
			var state = level.getBlockState(p);
			if (state.is(Blocks.MAGMA_BLOCK) || state.is(LandBlocks.SMOLDERING_BASALT) || state.is(Blocks.LAVA)) {
				heat++;
			}
		}
		return heat;
	}
}
