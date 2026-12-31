package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.Courses;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A villager on an errand keeps its course ({@link Courses#holding}): while its brain ticks, its idle behaviours (strolls,
 * play, wandering up to whoever it looks at) can't set it a walk of their own, nor clear the errand's when a path gives out.
 * Our errands set and clear their walks outside the brain's tick, so they're untouched.
 */
@Mixin(Brain.class)
abstract class CourseBrainMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymoskingdoms$tickStart(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		Courses.brainTicking(body);
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void jaymoskingdoms$tickEnd(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		Courses.brainTicking(null);
	}

	@Inject(method = "setMemoryInternal(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$keepWalk(MemoryModuleType<?> type, Object value, CallbackInfo ci) {
		if (type == MemoryModuleType.WALK_TARGET && Courses.heldNow()) {
			ci.cancel();
		}
	}

	@Inject(method = "setMemoryInternal(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/lang/Object;J)V", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$keepWalkTimed(MemoryModuleType<?> type, Object value, long ttl, CallbackInfo ci) {
		if (type == MemoryModuleType.WALK_TARGET && Courses.heldNow()) {
			ci.cancel();
		}
	}

	@Inject(method = "eraseMemory", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$keepWalkErase(MemoryModuleType<?> type, CallbackInfo ci) {
		if (type == MemoryModuleType.WALK_TARGET && Courses.heldNow()) {
			ci.cancel();
		}
	}
}
