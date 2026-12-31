package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.WalkSearches;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Where a villager's walk is searched for ({@link WalkSearches}): a walk to a block, or after someone, whose search just
 * failed fails at once, without the search or the game's fallback search for somewhere on the way; a walk after someone is
 * searched for at most once a second. The search itself is only watched ({@code createPath} wrapped, as MCA's own {@code MixinMoveToTargetSink}
 * wraps it too: the two chain), never cut off midway, so MCA's notes before and after a search see every search that's made.
 */
@Mixin(MoveToTargetSink.class)
abstract class WalkSearchSinkMixin {
	@Shadow
	private int remainingCooldown;

	@Shadow
	private boolean reachedTarget(Mob body, WalkTarget walk) {
		throw new AssertionError();
	}

	/** Before a walk is started: turned away without a search if {@link WalkSearches#ask} says so. */
	@Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;)Z", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$holdSearch(ServerLevel level, Mob body, CallbackInfoReturnable<Boolean> cir) {
		if (this.remainingCooldown > 0) {
			return; // (the game's own wait: no search either way)
		}
		Brain<?> brain = body.getBrain();
		Optional<WalkTarget> walk = brain.getMemoryInternal(MemoryModuleType.WALK_TARGET);
		if (walk == null || walk.isEmpty() || this.reachedTarget(body, walk.get())) {
			return;
		}
		long now = level.getGameTime();
		WalkSearches.Ask ask = WalkSearches.ask(body, walk.get(), now);
		if (ask == WalkSearches.Ask.SEARCH) {
			return;
		}
		if (ask == WalkSearches.Ask.FAILED) {
			// as the failed search left it: the walk dropped, its note that it can't be reached kept
			brain.eraseMemory(MemoryModuleType.WALK_TARGET);
			if (!brain.hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE)) {
				brain.setMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, WalkSearches.failedSince(body, walk.get(), now));
			}
		}
		// (WAIT: the walk is kept, and asked about again next tick)
		cir.setReturnValue(false);
	}

	/** Following someone who moved: not searched for again yet if {@link WalkSearches#ask} says so (the way it has is kept). */
	@WrapOperation(method = "tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;J)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/ai/behavior/MoveToTargetSink;tryComputePath(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/ai/memory/WalkTarget;J)Z"))
	private boolean jaymoskingdoms$holdFollow(MoveToTargetSink sink, Mob body, WalkTarget walk, long now, Operation<Boolean> original) {
		if (WalkSearches.ask(body, walk, now) != WalkSearches.Ask.SEARCH) {
			return false;
		}
		return original.call(sink, body, walk, now);
	}

	/** Each search made: noted, whether it found a way that gets there. */
	@WrapOperation(method = "tryComputePath(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/ai/memory/WalkTarget;J)Z", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;createPath(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/pathfinder/Path;"))
	private @Nullable Path jaymoskingdoms$noteSearch(PathNavigation navigation, BlockPos to, int reach, Operation<Path> original, Mob body, WalkTarget walk, long now) {
		Path path = original.call(navigation, to, reach);
		WalkSearches.searched(body, walk, to, path, now);
		return path;
	}
}
