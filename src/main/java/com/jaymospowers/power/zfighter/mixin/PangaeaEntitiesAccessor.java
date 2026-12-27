package com.jaymospowers.power.zfighter.mixin;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which chunks a level remembers as having no creatures, for the lands' joining ({@code PangaeaSwitch}). */
@Mixin(EntityStorage.class)
public interface PangaeaEntitiesAccessor {
	@Accessor("emptyChunks")
	LongSet jaymospowers$empty();
}
