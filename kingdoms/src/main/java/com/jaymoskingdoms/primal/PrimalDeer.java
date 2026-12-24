package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

/**
 * Primal's deer in the pack (Andy's picks, 2026-12-23; Primal is MIT, see licenses/primal-MIT.txt): the four breeds
 * ({@link BreedDeer}), their antlers as things to set down ({@link AntlerBlock}), wear on a helmet
 * ({@link HelmetAntlersRecipe}) or bind into a dreamcatcher ({@link DreamcatcherBlock}). Where the breeds come is
 * {@code ShyDeer.registerHerds}' business: they share the herds the land already had.
 */
public final class PrimalDeer {
	private static final Map<DeerBreed, EntityType<BreedDeer>> TYPES = new EnumMap<>(DeerBreed.class);
	private static final Map<DeerBreed, AntlerBlock> ANTLERS = new EnumMap<>(DeerBreed.class);
	public static DreamcatcherBlock DREAMCATCHER;
	public static BlockEntityType<DreamcatcherEntity> DREAMCATCHER_ENTITY;
	public static DataComponentType<HelmetAntlers> HELMET_ANTLERS;
	public static SoundEvent IDLE, HURT, DEATH, EAT, RAM, ANTLER_BREAK, DREAMCATCHER_STRIKE;

	private PrimalDeer() {
	}

	public static void register() {
		IDLE = sound("deer.idle");
		HURT = sound("deer.hurt");
		DEATH = sound("deer.death");
		EAT = sound("deer.eat");
		RAM = sound("deer.ram");
		ANTLER_BREAK = sound("deer.antler_break");
		DREAMCATCHER_STRIKE = sound("dreamcatcher.strike");
		for (DeerBreed breed : DeerBreed.values()) {
			EntityType<BreedDeer> type = Beasts.type(breed.id, EntityType.Builder.<BreedDeer>of((t, level) -> new BreedDeer(t, level, breed), MobCategory.CREATURE)
				.sized(0.85F, 1.75F).eyeHeight(1.6F).clientTrackingRange(8), BreedDeer.createAttributes(breed));
			TYPES.put(breed, type);
			SpawnPlacements.register(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BreedDeer::mayStand);
			if (breed.antlered) {
				ANTLERS.put(breed, block(breed.antler(), AntlerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SAND).instabreak().noOcclusion()
					.noCollision().sound(SoundType.BONE_BLOCK).pushReaction(PushReaction.POPPED)));
			}
		}
		DREAMCATCHER = block("dreamcatcher", DreamcatcherBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SAND).instabreak().noOcclusion()
			.noCollision().sound(SoundType.BONE_BLOCK).pushReaction(PushReaction.POPPED));
		DREAMCATCHER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("dreamcatcher"),
			new BlockEntityType<>(DreamcatcherEntity::new, Set.of(DREAMCATCHER)));
		HELMET_ANTLERS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("helmet_antlers"),
			DataComponentType.<HelmetAntlers>builder().persistent(HelmetAntlers.CODEC).networkSynchronized(HelmetAntlers.STREAM_CODEC).build());
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, JaymosKingdoms.id("helmet_antlers"), HelmetAntlersRecipe.SERIALIZER);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			ANTLERS.values().forEach(output::accept);
			output.accept(DREAMCATCHER);
		});
		DeerAntlers.register();
	}

	public static EntityType<BreedDeer> type(DeerBreed breed) {
		return TYPES.get(breed);
	}

	/** Whether {@code type} is one of the four breeds. */
	public static boolean is(EntityType<?> type) {
		return TYPES.containsValue(type);
	}

	/** {@code breed}'s antler (null for the musk deer). */
	public static AntlerBlock antler(DeerBreed breed) {
		return ANTLERS.get(breed);
	}

	/** Whose antler {@code stack} is, or null if it isn't one. */
	static @Nullable DeerBreed breedOf(ItemStack stack) {
		for (Map.Entry<DeerBreed, AntlerBlock> e : ANTLERS.entrySet()) {
			if (stack.is(e.getValue().asItem())) {
				return e.getKey();
			}
		}
		return null;
	}

	static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("primal." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Registers a block and its item. */
	static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		B block = Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(block, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		return block;
	}
}
