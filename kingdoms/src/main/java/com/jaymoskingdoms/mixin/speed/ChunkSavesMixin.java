package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.SpreadSave;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.util.Util;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The chunk map's part of an autosave, a chunk at a time, for {@link SpreadSave}. */
@Mixin(ChunkMap.class)
abstract class ChunkSavesMixin implements SpreadSave.Chunks {
	@Shadow
	private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> visibleChunkMap;
	@Shadow
	@Final
	private Long2LongMap nextChunkSaveTime;

	@Shadow
	@Nullable
	protected abstract ChunkHolder getVisibleChunkIfPresent(long key);

	@Shadow
	private boolean saveChunkIfNeeded(ChunkHolder chunk, long now) {
		throw new AssertionError();
	}

	@Override
	public LongArrayList jaymoskingdoms$changed() {
		this.nextChunkSaveTime.clear();
		LongArrayList changed = new LongArrayList();
		for (ChunkHolder holder : this.visibleChunkMap.values()) {
			ChunkAccess chunk = holder.getLatestChunk();
			if (chunk != null && chunk.isUnsaved()) {
				changed.add(holder.getPos().pack());
			}
		}
		return changed;
	}

	@Override
	public void jaymoskingdoms$saveOne(long chunk) {
		ChunkHolder holder = this.getVisibleChunkIfPresent(chunk);
		if (holder != null) {
			this.saveChunkIfNeeded(holder, Util.getMillis());
		}
	}
}
