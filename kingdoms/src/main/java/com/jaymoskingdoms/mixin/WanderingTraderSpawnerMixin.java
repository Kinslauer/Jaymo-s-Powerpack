package com.jaymoskingdoms.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The wandering trader the game sends near a player is noted as he comes ({@link com.jaymoskingdoms.RoadTraders#sent}):
 * with MCA he becomes a road trader at the end of the tick, once the game has set his spot, his time and his llamas.
 */
@Mixin(WanderingTraderSpawner.class)
abstract class WanderingTraderSpawnerMixin {
	@WrapOperation(method = "spawn", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/EntityType;spawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/EntitySpawnReason;)Lnet/minecraft/world/entity/Entity;"))
	private Entity jaymoskingdoms$roadTrader(EntityType<?> type, ServerLevel level, BlockPos pos, EntitySpawnReason reason, Operation<Entity> original) {
		Entity trader = original.call(type, level, pos, reason);
		com.jaymoskingdoms.RoadTraders.sent(trader);
		return trader;
	}
}
