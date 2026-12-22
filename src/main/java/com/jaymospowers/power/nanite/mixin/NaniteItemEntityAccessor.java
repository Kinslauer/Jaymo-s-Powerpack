package com.jaymospowers.power.nanite.mixin;

import java.util.UUID;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether nanites may take something lying around: who threw it, who alone may pick it up, and how long till anyone can. */
@Mixin(ItemEntity.class)
public interface NaniteItemEntityAccessor {
	@Accessor("target")
	@Nullable UUID jaymospowers$target();

	@Accessor("pickupDelay")
	int jaymospowers$pickupDelay();

	@Accessor("thrower")
	@Nullable EntityReference<Entity> jaymospowers$thrower();

	@Accessor("thrower")
	void jaymospowers$setThrower(@Nullable EntityReference<Entity> thrower);
}
