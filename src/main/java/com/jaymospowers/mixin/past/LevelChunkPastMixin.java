package com.jaymospowers.mixin.past;

import com.jaymospowers.past.PastChanges;
import com.jaymospowers.past.PastDays;
import com.jaymospowers.past.PastMark;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What's about to change is copied first, once a day ({@link PastDays}). */
@Mixin(LevelChunk.class)
abstract class LevelChunkPastMixin implements PastMark {
	@Unique private int jaymospowers$day = Integer.MIN_VALUE;
	/** A bit for each section that needs no more copies today. */
	@Unique private long[] jaymospowers$kept = new long[0];

	@Override
	public int jaymospowers$pastDay() {
		return this.jaymospowers$day;
	}

	@Override
	public void jaymospowers$pastTurn(int day, boolean none) {
		this.jaymospowers$day = day;
		int words = ((LevelChunk) (Object) this).getSectionsCount() + 63 >> 6;
		if (this.jaymospowers$kept.length != words) {
			this.jaymospowers$kept = new long[words];
		}
		Arrays.fill(this.jaymospowers$kept, none ? -1L : 0L);
	}

	@Override
	public boolean jaymospowers$pastKept(int index) {
		return (this.jaymospowers$kept[index >> 6] >>> index & 1L) != 0L;
	}

	@Override
	public void jaymospowers$pastKeep(int index) {
		this.jaymospowers$kept[index >> 6] |= 1L << index;
	}

	@Inject(method = "setBlockState", at = @At("HEAD"))
	private void jaymospowers$keepPast(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> cir) {
		PastDays.changing((LevelChunk) (Object) this, pos, state);
		PastChanges.changing((LevelChunk) (Object) this, pos, state);
	}
}
