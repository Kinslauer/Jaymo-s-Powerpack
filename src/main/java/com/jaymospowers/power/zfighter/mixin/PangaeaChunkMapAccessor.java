package com.jaymospowers.power.zfighter.mixin;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which chunks a level still holds, and what it remembers of those on the disk, for the lands' joining ({@code PangaeaSwitch}). */
@Mixin(ChunkMap.class)
public interface PangaeaChunkMapAccessor {
	@Accessor("visibleChunkMap")
	Long2ObjectLinkedOpenHashMap<ChunkHolder> jaymospowers$visible();

	@Accessor("pendingUnloads")
	Long2ObjectLinkedOpenHashMap<ChunkHolder> jaymospowers$unloading();

	@Accessor("chunkTypeCache")
	Long2ByteMap jaymospowers$kinds();
}
