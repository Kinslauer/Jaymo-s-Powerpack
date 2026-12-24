package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Primal's cassowary in the pack (Andy's pick {@code po_casso}, 2026-12-23; Primal is MIT, see licenses/primal-MIT.txt): the
 * bird ({@link Cassowary}), its nest on the jungle floor ({@link CassowaryNest}, put out by {@link CassowaryGrounds}), its egg
 * and the fruit it cracks stones for ({@link OddFruits}).
 */
public final class PrimalCassowary {
	static final TagKey<Biome> HOME = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_cassowary"));
	public static EntityType<Cassowary> CASSOWARY;
	public static CassowaryNest NEST;
	public static CassowaryEgg EGG;
	static SoundEvent IDLE, LUNGE, HURT, DEATH, EAT;

	private PrimalCassowary() {
	}

	public static void register() {
		IDLE = PrimalDeer.sound("cassowary.idle");
		LUNGE = PrimalDeer.sound("cassowary.lunge");
		HURT = PrimalDeer.sound("cassowary.hurt");
		DEATH = PrimalDeer.sound("cassowary.death");
		EAT = PrimalDeer.sound("cassowary.eat");
		CASSOWARY = Beasts.type("cassowary", EntityType.Builder.of(Cassowary::new, MobCategory.CREATURE).sized(1.15F, 1.85F).eyeHeight(1.7F)
			.clientTrackingRange(10), Cassowary.createAttributes());
		NEST = PrimalDeer.block("cassowary_nest", CassowaryNest::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.5F).sound(SoundType.AZALEA)
			.noOcclusion().randomTicks().ignitedByLava().pushReaction(PushReaction.POPPED));
		EGG = PrimalDeer.block("cassowary_egg", CassowaryEgg::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(0.5F)
			.sound(SoundType.METAL).noOcclusion().randomTicks().pushReaction(PushReaction.POPPED));
		OddFruits.register();
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("cassowary_nest"), CassowaryGrounds.CODEC);
		BiomeModifications.addFeature(context -> context.hasTag(HOME), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id("cassowary_nest")));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(NEST);
			output.accept(EGG);
		});
	}
}
