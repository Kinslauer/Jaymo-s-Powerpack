package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import java.util.Set;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jspecify.annotations.Nullable;

/** The hollow logs of the world, for the snakes to find. */
public final class HollowLogs {
	public static final ResourceKey<PoiType> POI = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, JaymosKingdoms.id("hollow_log"));
	/** How far off a snake knows of one (blocks). */
	static final int LOOK = 24;
	static BlockEntityType<HollowLogEntity> ENTITY;

	private HollowLogs() {
	}

	static void register() {
		Set<Block> logs = Set.copyOf(PrimalSnake.HOLLOWS.values());
		ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKingdoms.id("hollow_log"), new BlockEntityType<>(HollowLogEntity::new, logs));
		PoiHelper.register(POI.identifier(), 0, 1, logs.toArray(Block[]::new));
	}

	/** The nearest log to {@code from} with room in it, or null. */
	static @Nullable BlockPos nearest(ServerLevel level, BlockPos from) {
		if (!Loaded.poiReady(level, from, LOOK)) {
			return null;
		}
		return level.getPoiManager().findClosest(type -> type.is(POI), p -> level.getBlockEntity(p) instanceof HollowLogEntity log && log.room(), from, LOOK,
			PoiManager.Occupancy.ANY).orElse(null);
	}
}
