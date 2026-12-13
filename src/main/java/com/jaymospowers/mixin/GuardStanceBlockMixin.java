package com.jaymospowers.mixin;

import com.jaymospowers.combat.ClashFx;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.IncomingBlows;
import com.jaymospowers.combat.ShieldCraft;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import org.spongepowered.asm.mixin.Shadow;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A raised weapon guard stops all of a blow on its stance's line and little of one on any other ({@link GuardStances#blocked}); a shield stops every line from the front, and on its stance's line takes no wear and gives back feathers ({@link Guard#shieldMatched}); the incoming-blow cue is told how it went. */
@Mixin(LivingEntity.class)
abstract class GuardStanceBlockMixin {
	@Shadow
	protected abstract void blockUsingItem(ServerLevel level, LivingEntity attacker, DamageSource source, float damage, boolean fullyBlocked);

	@WrapMethod(method = "applyItemBlocking")
	private float jaymospowers$shieldFace(ServerLevel level, DamageSource source, float damage, Operation<Float> original) {
		if (damage <= 0 || !((Object) this instanceof ServerPlayer player)) {
			return original.call(level, source, damage);
		}
		ItemStack shield = player.getItemBlockingWith();
		BlocksAttacks blocks = shield == null ? null : shield.get(DataComponents.BLOCKS_ATTACKS);
		if (blocks == null || !ShieldCraft.isShield(shield) || !Guard.shieldFaces(player, source)
			// what no shield stops (the Warden's sonic boom, ...) and piercing arrows go through, as in vanilla
			|| blocks.bypassedBy().map(set -> set.contains(source.typeHolder())).orElse(false)
			|| source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0) {
			return original.call(level, source, damage);
		}
		// Save the shield for impact effects even if this hit breaks it.
		ItemStack struck = shield.copy();
		// (Andy, 2026-12-13) a shield stops every line whole; met on its stance's line the block costs it nothing and gives
		// back feathers (Guard.shieldMatched)
		if (!Guard.shieldMatched(player, source)) {
			blocks.hurtBlockingItem(level, shield, player, player.getUsedItemHand(), damage);
		}
		if (!source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof LivingEntity attacker) {
			blockUsingItem(level, attacker, source, damage, true);
			Guard.repelShieldBlow(player, attacker, source);
		}
		ClashFx.blocked(player, level, source, struck, damage);
		IncomingBlows.blocked(player, source, damage, damage);
		return damage;
	}

	@ModifyReturnValue(method = "applyItemBlocking", at = @At("RETURN"))
	private float jaymospowers$guardLine(float blocked, @Local(argsOnly = true) DamageSource source, @Local(argsOnly = true) float damage) {
		float stopped = GuardStances.blocked((LivingEntity) (Object) this, source, damage, blocked);
		// how the blow met the guard, for the incoming-blow cue
		IncomingBlows.blocked((LivingEntity) (Object) this, source, damage, stopped);
		return stopped;
	}
}
