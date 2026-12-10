package com.jaymoskitchen.mixin;

import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Registers a point of interest the way vanilla does (Fabric's PointOfInterestHelper is gone on 26.4). */
@Mixin(PoiTypes.class)
public interface PoiTypesInvoker {
	@Invoker("register")
	static Holder<PoiType> jaymoskitchen$register(ResourceKey<PoiType> key, Set<BlockState> states, int maxTickets, int validRange) {
		throw new AssertionError();
	}
}
