package com.jaymoskingdoms.mixin;

import net.minecraft.world.entity.raid.Raid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A raid's whole health for its bar, so a Night Bleeder villager who joins it counts its own ({@code NpcVampires}). */
@Mixin(Raid.class)
public interface RaidAccessor {
	@Accessor("totalHealth")
	void jaymoskingdoms$setTotalHealth(float health);
}
