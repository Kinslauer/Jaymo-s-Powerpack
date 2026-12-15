package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.ClashFx;
import com.jaymoskitchen.pw.combat.Guard;
import com.jaymoskitchen.pw.combat.GuardStances;
import com.jaymoskitchen.pw.combat.IncomingBlows;
import com.jaymoskitchen.pw.combat.ShieldCraft;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import org.spongepowered.asm.mixin.Shadow;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A raised guard on a line of its own stops all of a blow on that line and the weapon's own share of one on the line it leaves open ({@link GuardStances#blocked}); a shield stops piercing arrows too; the incoming-blow cue is told how it went. */
@Mixin(LivingEntity.class)
abstract class GuardStanceBlockMixin {
	@Shadow
	protected abstract void blockUsingItem(ServerLevel level, LivingEntity attacker, DamageSource source, float damage, boolean fullyBlocked);

	@WrapMethod(method = "applyItemBlocking")
	private java.util.Optional<Float> jaymoskitchen$shieldFace(ServerLevel level, DamageSource source, float damage, Operation<java.util.Optional<Float>> original) {
		if (damage <= 0 || !((Object) this instanceof ServerPlayer player)) {
			return original.call(level, source, damage);
		}
		ItemStack shield = player.getItemBlockingWith();
		BlocksAttacks blocks = shield == null ? null : shield.get(DataComponents.BLOCKS_ATTACKS);
		if (blocks == null || !ShieldCraft.isShield(shield) || !Guard.shieldFaces(player, source)
			// what no shield stops (the Warden's sonic boom, ...) goes through, as in vanilla; a piercing arrow or bolt
			// doesn't (Andy, 2026-12-14: "shields should block arrows"; vanilla lets those through any shield)
			|| blocks.bypassedBy().map(set -> set.contains(source.typeHolder())).orElse(false)) {
			return original.call(level, source, damage);
		}
		// Save the shield for impact effects even if this hit breaks it.
		ItemStack struck = shield.copy();
		blocks.hurtBlockingItem(level, shield, player, player.getUsedItemHand(), damage);
		if (!source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof LivingEntity attacker) {
			blockUsingItem(level, attacker, source, damage, true);
			Guard.repelShieldBlow(player, attacker, source);
		}
		ClashFx.blocked(player, level, source, struck, damage);
		IncomingBlows.blocked(player, source, damage, damage);
		return java.util.Optional.of(damage);
	}

	@ModifyReturnValue(method = "applyItemBlocking", at = @At("RETURN"))
	private java.util.Optional<Float> jaymoskitchen$guardLine(java.util.Optional<Float> blocked, @Local(argsOnly = true) DamageSource source, @Local(argsOnly = true) float damage) {
		float lined = GuardStances.blocked((LivingEntity) (Object) this, source, damage, blocked.orElse(0.0F));
		// how the blow met the guard, for the incoming-blow cue
		IncomingBlows.blocked((LivingEntity) (Object) this, source, damage, lined);
		return blocked.isEmpty() && lined <= 0.0F ? blocked : java.util.Optional.of(lined);
	}
}
