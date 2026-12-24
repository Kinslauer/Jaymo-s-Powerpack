package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Primal's snake in the pack (Andy's pick {@code po_snake}, 2026-12-23; Primal is MIT, see licenses/primal-MIT.txt), the log
 * snake to tell it from the other mods' snakes: the creature ({@link LogSnake}), the hollow trunks it lives in
 * ({@link HollowLog}, put out by {@link HollowTrees}) and its ride round its owner's neck ({@link NeckSnake}).
 */
public final class PrimalSnake {
	static final TagKey<Biome> WOODS = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_hollow_logs")),
		OPEN = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_log_snake"));
	/** How often one is about where there are no logs (beside a rabbit's 4 in a desert). */
	private static final int WEIGHT = 2;
	/** A log's own odds of catching fire and burning up. */
	private static final int CATCHES = 5, BURNS = 5;
	public static EntityType<LogSnake> SNAKE;
	/** Each trunk that may be hollow, and what it is then. */
	static final Map<Block, HollowLog> HOLLOWS = new LinkedHashMap<>();
	static SoundEvent IDLE, HURT, DEATH, EAT, SNORE, LOG_IN, LOG_OUT, SHED;

	private PrimalSnake() {
	}

	public static void register() {
		IDLE = PrimalDeer.sound("snake.idle");
		HURT = PrimalDeer.sound("snake.hurt");
		DEATH = PrimalDeer.sound("snake.death");
		EAT = PrimalDeer.sound("snake.eat");
		SNORE = PrimalDeer.sound("snake.snore");
		LOG_IN = PrimalDeer.sound("snake.log_in");
		LOG_OUT = PrimalDeer.sound("snake.log_out");
		SHED = PrimalDeer.sound("snake.shed");
		SNAKE = Beasts.type("log_snake", EntityType.Builder.of(LogSnake::new, MobCategory.CREATURE).sized(LogSnake.WIDE, LogSnake.TALL).eyeHeight(0.6F)
			.clientTrackingRange(8), LogSnake.createAttributes());
		SpawnPlacements.register(SNAKE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, level, reason, pos, random) -> true);
		BiomeModifications.addSpawn(context -> context.hasTag(OPEN), MobCategory.CREATURE, SNAKE, WEIGHT, 1, 1);
		hollow("oak", Blocks.OAK_LOG);
		hollow("spruce", Blocks.SPRUCE_LOG);
		hollow("birch", Blocks.BIRCH_LOG);
		hollow("jungle", Blocks.JUNGLE_LOG);
		hollow("acacia", Blocks.ACACIA_LOG);
		hollow("dark_oak", Blocks.DARK_OAK_LOG);
		hollow("mangrove", Blocks.MANGROVE_LOG);
		HollowLogs.register();
		NeckSnake.register();
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("hollow_log"), HollowTrees.CODEC);
		// (last of all, so that the trees stand)
		BiomeModifications.addFeature(context -> context.hasTag(WOODS), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id("hollow_log")));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> HOLLOWS.values().forEach(output::accept));
	}

	private static void hollow(String wood, Block log) {
		HollowLog hollow = PrimalDeer.block("hollow_" + wood + "_log", HollowLog::new, BlockBehaviour.Properties.ofFullCopy(log).strength(HollowLog.HARD));
		FlammableBlockRegistry.getDefaultInstance().add(hollow, CATCHES, BURNS);
		HOLLOWS.put(log, hollow);
	}
}
