package com.jaymospowers.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Mobs and NPCs aren't sent flying by blows. Andy (2026-12-02, a clip of zombies shot in a car park): "these enemies have
 * real weight to their animation, and also dont fly as far from knockback". Every knockback a body that isn't a player
 * takes is cut to {@link #SHARE} of its strength, which lowers the hop the game gives it off the ground too (that's the
 * strength, up to 0.4). Players keep theirs (Kingdoms' Poise already stands them through blows). Blasts push without a
 * knockback and are left as they are.
 */
@Mixin(LivingEntity.class)
abstract class MobKnockbackMixin {
	/** The share of a blow's knockback a mob or NPC still takes. */
	private static final double SHARE = 0.55;

	@ModifyVariable(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double jaymospowers$heavyMobs(double power) {
		return (Object) this instanceof Player ? power : power * SHARE;
	}
}
