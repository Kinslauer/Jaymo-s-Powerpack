package com.jaymospowers.power.zfighter.mixin;

import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The way to {@link PangaeaEntitiesAccessor}. */
@Mixin(PersistentEntitySectionManager.class)
public interface PangaeaEntityManagerAccessor {
	@Accessor("permanentStorage")
	EntityPersistentStorage<?> jaymospowers$storage();
}
