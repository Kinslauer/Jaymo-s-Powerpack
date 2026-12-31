package com.jaymoskingdoms.mixin.speed;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.function.LongPredicate;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Water, leaves and the like whose time has come in land too far off to run wait there till somebody comes near. The game
 * asks every such chunk again every tick whether it runs now; here it rests, and is asked twice a second.
 */
@Mixin(LevelTicks.class)
abstract class RestingTicksMixin<T> {
	/** Ticks between two times the resting chunks are asked. */
	@Unique
	private static final int JAYMOSKINGDOMS$ASK_EVERY = 10;

	@Shadow
	@Final
	private Long2ObjectMap<LevelChunkTicks<T>> allContainers;
	@Shadow
	@Final
	private Long2LongMap nextTickForContainer;

	@Unique
	private final LongOpenHashSet jaymoskingdoms$resting = new LongOpenHashSet();
	@Unique
	private int jaymoskingdoms$ticks;

	@Inject(method = "sortContainersToTick", at = @At("HEAD"))
	private void jaymoskingdoms$askAgain(long currentTick, CallbackInfo ci) {
		if (++this.jaymoskingdoms$ticks % JAYMOSKINGDOMS$ASK_EVERY != 0 || this.jaymoskingdoms$resting.isEmpty()) {
			return;
		}
		for (LongIterator it = this.jaymoskingdoms$resting.iterator(); it.hasNext();) {
			long chunk = it.nextLong();
			LevelChunkTicks<T> container = this.allContainers.get(chunk);
			ScheduledTick<T> next = container == null ? null : container.peek();
			if (next != null) {
				this.nextTickForContainer.put(chunk, next.triggerTick());
			}
		}
		this.jaymoskingdoms$resting.clear();
	}

	@WrapOperation(method = "sortContainersToTick", at = @At(value = "INVOKE", target = "Ljava/util/function/LongPredicate;test(J)Z"))
	private boolean jaymoskingdoms$rest(LongPredicate runs, long chunk, Operation<Boolean> original, @Local ObjectIterator<?> it) {
		if (original.call(runs, chunk)) {
			return true;
		}
		it.remove();
		this.jaymoskingdoms$resting.add(chunk);
		return false;
	}

	@Inject(method = "removeContainer", at = @At("HEAD"))
	private void jaymoskingdoms$gone(ChunkPos pos, CallbackInfo ci) {
		this.jaymoskingdoms$resting.remove(pos.pack());
	}
}
