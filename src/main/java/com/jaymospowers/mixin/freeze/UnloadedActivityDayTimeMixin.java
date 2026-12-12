package com.jaymospowers.mixin.freeze;

import com.jaymospowers.core.DayTimeCache;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Unloaded Activity (Moono, LGPLv3; shipped unchanged, nothing of it copied) asks {@code GameUtils.getDayTime} for every
 * ticking chunk every tick, and each ask looks the level's clock up through the registries. The answer is now kept per
 * server level for the rest of the tick, or until a server clock moves ({@link DayTimeCache}), so a level looks it up
 * about once a tick and every chunk gets the same number as before. Only on the server thread: chunk loading and saving also ask, on worker threads, and those
 * go straight to Unloaded Activity as before. Skipped when Unloaded Activity isn't there.
 */
@Pseudo
@Mixin(targets = "dev.moono.unloadedactivity.GameUtils", remap = false)
abstract class UnloadedActivityDayTimeMixin {
	@WrapMethod(method = "getDayTime(Lnet/minecraft/world/level/Level;)J", require = 0)
	private static long jaymospowers$keptDayTime(Level level, Operation<Long> original) {
		if (!(level instanceof ServerLevel server) || !(level instanceof DayTimeCache.Kept kept) || !server.getServer().isSameThread()
			|| !DayTimeCache.usable()) {
			return original.call(level);
		}
		long moved = DayTimeCache.moved();
		int tick = server.getServer().getTickCount();
		if (kept.jaymospowers$dayTimeMoved() == moved && kept.jaymospowers$dayTimeTick() == tick) {
			return kept.jaymospowers$dayTime();
		}
		long dayTime = original.call(level);
		kept.jaymospowers$keepDayTime(moved, tick, dayTime);
		return dayTime;
	}
}
