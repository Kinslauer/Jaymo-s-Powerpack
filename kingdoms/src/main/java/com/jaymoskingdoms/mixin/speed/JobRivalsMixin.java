package com.jaymoskingdoms.mixin.speed;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.PoiCompetitorScan;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A villager with a workplace looks every tick, among everyone near, for another with the same one, to settle who keeps
 * it. That's nearly never so: a plain look comes first, and the settling only when there is one.
 */
@Mixin(PoiCompetitorScan.class)
abstract class JobRivalsMixin {
	@WrapOperation(method = "lambda$create$2", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/ai/village/poi/PoiManager;getType(Lnet/minecraft/core/BlockPos;)Ljava/util/Optional;"))
	private static Optional<Holder<PoiType>> jaymoskingdoms$anyRival(PoiManager jobs, BlockPos pos, Operation<Optional<Holder<PoiType>>> original,
		@Local(argsOnly = true) Villager body, @Local GlobalPos workplace) {
		List<LivingEntity> near = body.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of());
		for (int i = 0; i < near.size(); i++) {
			if (near.get(i) instanceof Villager other && other != body && other.isAlive()) {
				Optional<GlobalPos> theirs = other.getBrain().getMemory(MemoryModuleType.JOB_SITE);
				if (theirs.isPresent() && workplace.equals(theirs.get())) {
					return original.call(jobs, pos);
				}
			}
		}
		return Optional.empty();
	}
}
