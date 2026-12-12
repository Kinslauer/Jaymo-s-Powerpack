package com.jaymospowers.mixin.freeze;

import com.jaymospowers.core.DayTimeCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Where a server level keeps Unloaded Activity's day time ({@link DayTimeCache}). */
@Mixin(ServerLevel.class)
abstract class ServerLevelDayTimeMixin implements DayTimeCache.Kept {
	@Unique
	private long jaymospowers$dayTimeMoved = -1L;
	@Unique
	private int jaymospowers$dayTimeTick;
	@Unique
	private long jaymospowers$dayTime;

	@Override
	public long jaymospowers$dayTimeMoved() {
		return this.jaymospowers$dayTimeMoved;
	}

	@Override
	public int jaymospowers$dayTimeTick() {
		return this.jaymospowers$dayTimeTick;
	}

	@Override
	public long jaymospowers$dayTime() {
		return this.jaymospowers$dayTime;
	}

	@Override
	public void jaymospowers$keepDayTime(long moved, int tick, long dayTime) {
		this.jaymospowers$dayTimeMoved = moved;
		this.jaymospowers$dayTimeTick = tick;
		this.jaymospowers$dayTime = dayTime;
	}
}
