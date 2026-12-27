package com.jaymospowers.power.zfighter.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The way to {@link PangaeaEntityManagerAccessor}. */
@Mixin(ServerLevel.class)
public interface PangaeaLevelAccessor {
	@Accessor("entityManager")
	PersistentEntitySectionManager<Entity> jaymospowers$entities();
}
