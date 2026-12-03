package com.jaymospowers.mixin.comboclash;

import com.jaymospowers.combat.OwnSparks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combo Clash's blows are worked out as their striker's own ({@link OwnSparks}): a string's blow ({@code m1Hit}), its
 * sweep ({@code sweep}) and any blow landing ({@code hit}, the striker its first argument). The sparks they throw on our
 * side (off armour, a guard, a blade) and its sweep aren't shown to the player who struck. Combo Clash is "Combo Clash"
 * by HanHoYoung, shipped unmodified; nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.combat.CombatManager", remap = false)
abstract class CombatManagerOwnSparksMixin {
	private static final String M1_HIT = "m1Hit(Lnet/minecraft/server/level/ServerPlayer;Lcom/comboclash/combat/CombatState;)V";
	private static final String SWEEP = "sweep(Lnet/minecraft/server/level/ServerPlayer;I)V";
	private static final String HIT = "hit(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Lcom/comboclash/combat/HitSpec;Lnet/minecraft/world/phys/Vec3;)Z";

	@Inject(method = M1_HIT, at = @At("HEAD"))
	private static void jaymospowers$m1Begin(ServerPlayer player, @Coerce Object state, CallbackInfo ci) {
		OwnSparks.begin(player);
	}

	@Inject(method = M1_HIT, at = @At("RETURN"))
	private static void jaymospowers$m1End(ServerPlayer player, @Coerce Object state, CallbackInfo ci) {
		OwnSparks.end();
	}

	@Inject(method = SWEEP, at = @At("HEAD"))
	private static void jaymospowers$sweepBegin(ServerPlayer player, int reach, CallbackInfo ci) {
		OwnSparks.begin(player);
	}

	@Inject(method = SWEEP, at = @At("RETURN"))
	private static void jaymospowers$sweepEnd(ServerPlayer player, int reach, CallbackInfo ci) {
		OwnSparks.end();
	}

	@Inject(method = HIT, at = @At("HEAD"))
	private static void jaymospowers$hitBegin(LivingEntity attacker, LivingEntity target, @Coerce Object spec, Vec3 knock,
		CallbackInfoReturnable<Boolean> cir) {
		OwnSparks.begin(attacker);
	}

	@Inject(method = HIT, at = @At("RETURN"))
	private static void jaymospowers$hitEnd(LivingEntity attacker, LivingEntity target, @Coerce Object spec, Vec3 knock,
		CallbackInfoReturnable<Boolean> cir) {
		OwnSparks.end();
	}
}
