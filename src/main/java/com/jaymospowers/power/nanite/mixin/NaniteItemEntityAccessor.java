package com.jaymospowers.power.nanite.mixin;

import java.util.UUID;
import net.minecraft.world.entity.item.ItemEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether a swarm shot may bring something lying around back: who alone may pick it up, and how long till anyone can. */
@Mixin(ItemEntity.class)
public interface NaniteItemEntityAccessor {
	@Accessor("target")
	@Nullable UUID jaymospowers$target();

	@Accessor("pickupDelay")
	int jaymospowers$pickupDelay();
}
