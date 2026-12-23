package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

/**
 * Primal's eagles in the pack (Andy's picks, 2026-12-23; Primal is MIT, see licenses/primal-MIT.txt): the harpy and the
 * Philippine eagle ({@link WildEagle}), their nests ({@link EagleNest}, put out by {@link EagleEyrie}) and eggs. What an
 * eagle does is {@link EagleMind}'s, for these and for the eagles other mods bring.
 */
public final class PrimalEagles {
	private static final Map<EagleBreed, EntityType<WildEagle>> TYPES = new EnumMap<>(EagleBreed.class);
	private static final Map<EagleBreed, EagleEggBlock> EGGS = new EnumMap<>(EagleBreed.class);
	public static EagleNest NEST;
	public static SoundEvent IDLE, HURT, DEATH, EAT, FLAP, SCREECH;

	private PrimalEagles() {
	}

	public static void register() {
		IDLE = PrimalDeer.sound("eagle.idle");
		HURT = PrimalDeer.sound("eagle.hurt");
		DEATH = PrimalDeer.sound("eagle.death");
		EAT = PrimalDeer.sound("eagle.eat");
		FLAP = PrimalDeer.sound("eagle.flap");
		SCREECH = PrimalDeer.sound("eagle.screech");
		for (EagleBreed breed : EagleBreed.values()) {
			TYPES.put(breed, Beasts.type(breed.id, EntityType.Builder.<WildEagle>of((t, level) -> new WildEagle(t, level, breed), MobCategory.CREATURE)
				.sized(0.9F, 1.25F).eyeHeight(1.1F).clientTrackingRange(10), WildEagle.createAttributes()));
			EGGS.put(breed, PrimalDeer.block(breed.egg(), p -> new EagleEggBlock(p, breed), BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(0.5F)
				.sound(SoundType.METAL).noOcclusion().randomTicks().pushReaction(PushReaction.POPPED)));
		}
		NEST = PrimalDeer.block("eagle_nest", EagleNest::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.5F).sound(SoundType.AZALEA)
			.noOcclusion().randomTicks().ignitedByLava().pushReaction(PushReaction.POPPED));
		EagleNests.register();
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("eagle_nest"), EagleEyrie.CODEC);
		// (last of all, so that the trees it nests on stand)
		BiomeModifications.addFeature(BiomeSelectors.tag(EagleBreed.HARPY.home).or(BiomeSelectors.tag(EagleBreed.PHILIPPINE.home)),
			GenerationStep.Decoration.TOP_LAYER_MODIFICATION, ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id("eagle_nest")));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(NEST);
			EGGS.values().forEach(output::accept);
		});
	}

	public static EntityType<WildEagle> type(EagleBreed breed) {
		return TYPES.get(breed);
	}

	static EagleEggBlock egg(EagleBreed breed) {
		return EGGS.get(breed);
	}

	/** Whose egg {@code stack} is, or null if it isn't one. */
	static @Nullable EagleBreed breedOf(ItemStack stack) {
		return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof EagleEggBlock egg ? egg.breed : null;
	}

	/** The mind of {@code mob}, or null if it's no eagle of these ways. */
	static @Nullable EagleMind mind(Mob mob) {
		return mob instanceof WildEagle eagle ? eagle.mind : null;
	}
}
