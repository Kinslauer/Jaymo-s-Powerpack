package com.jaymoskitchen.pw.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A body's attack charge, set full for a blow of the combat mode's string ({@code CombatMode}), whose own pace stands in for it. */
@Mixin(LivingEntity.class)
public interface AttackTickerAccessor {
	@Accessor("attackStrengthTicker")
	void jaymoskitchen$setAttackStrengthTicker(int ticks);
}
