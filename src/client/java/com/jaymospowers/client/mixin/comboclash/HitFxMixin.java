package com.jaymospowers.client.mixin.comboclash;

import com.jaymospowers.combat.OwnSparks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Combo Clash's own hit sparks (its crit and enchanted-hit bursts, {@code HitFx.spawn}) aren't made for a blow you struck:
 * a player's own blow throws no sparks in their view ({@link OwnSparks}). Whoever else watches still sees them, and you
 * keep its dust, chips and shield bits. Combo Clash is "Combo Clash" by HanHoYoung, shipped unmodified; nothing of it is
 * copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.fx.HitFx", remap = false)
abstract class HitFxMixin {
	private static final String SPAWN = "spawn(Lcom/comboclash/net/S2CHit;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V";

	/** Whether the blow whose effects are being made is this player's own. */
	private static boolean jaymospowers$own;

	@Inject(method = SPAWN, at = @At("HEAD"))
	private static void jaymospowers$whose(@Coerce Object hit, Entity attacker, Entity target, CallbackInfo ci) {
		jaymospowers$own = attacker != null && attacker == Minecraft.getInstance().player;
	}

	@Inject(method = SPAWN, at = @At("RETURN"))
	private static void jaymospowers$done(@Coerce Object hit, Entity attacker, Entity target, CallbackInfo ci) {
		jaymospowers$own = false;
	}

	@WrapOperation(method = SPAWN, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/client/fx/HitFx;burst(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;IDD)V"))
	private static void jaymospowers$burst(ClientLevel level, RandomSource random, ParticleOptions particle, Vec3 at, Vec3 dir, int count,
		double speed, double spread, Operation<Void> original) {
		if (!jaymospowers$own || !OwnSparks.spark(particle.getType())) {
			original.call(level, random, particle, at, dir, count, speed, spread);
		}
	}

	@WrapOperation(method = SPAWN, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/ParticleEngine;createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V"))
	private static void jaymospowers$emitter(ParticleEngine engine, Entity entity, ParticleOptions particle, Operation<Void> original) {
		if (!jaymospowers$own || !OwnSparks.spark(particle.getType())) {
			original.call(engine, entity, particle);
		}
	}
}
