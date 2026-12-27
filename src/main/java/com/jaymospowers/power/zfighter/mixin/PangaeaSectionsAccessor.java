package com.jaymospowers.power.zfighter.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Optional;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a level remembers of its places of work and beds, for the lands' joining ({@code PangaeaSwitch}). */
@Mixin(SectionStorage.class)
public interface PangaeaSectionsAccessor {
	@Accessor("storage")
	Long2ObjectMap<Optional<?>> jaymospowers$sections();

	@Accessor("loadedChunks")
	LongSet jaymospowers$read();
}
