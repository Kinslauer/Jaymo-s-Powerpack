package com.jaymoskitchen.mixin;

import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How far along each of a campfire's four foods is, and how long each takes. */
@Mixin(CampfireBlockEntity.class)
public interface CampfireCookingAccessor {
	@Accessor("cookingProgress")
	int[] jaymoskitchen$progress();

	@Accessor("cookingTime")
	int[] jaymoskitchen$total();
}
