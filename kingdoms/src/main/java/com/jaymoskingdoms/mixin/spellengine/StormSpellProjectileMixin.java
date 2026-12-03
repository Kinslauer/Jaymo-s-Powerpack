package com.jaymoskingdoms.mixin.spellengine;

import com.jaymoskingdoms.storm.StormSpellHooks;
import com.jaymoskingdoms.storm.StoredCharge;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.entity.SpellProjectile;
import net.spell_engine.internals.SpellExecution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The storm's ricochetting bolts (Spark, Lightning Bolt, Chain Lightning), and the Lightning Strike's landing. Ported from
 * Stormcaller's SpellProjectileMixin (MIT, Drehverschluss).
 * <ul>
 * <li>After a ricochet Spell Engine still moves the bolt a whole step that tick without looking for a hit, so a close next
 * target was flown through: the step is skipped, as Spell Engine does after a bounce off a block.</li>
 * <li>The search for the next target is centred on the one just hit, not on the bolt still a step short of it.</li>
 * <li>A tick's hit check skips what the bolt has already struck, so an earlier target in the way doesn't hide the next.</li>
 * <li>The arc from the old target to the new one, and the Lightning Strike's bolt from the sky as it lands
 * ({@link StormSpellHooks}).</li>
 * <li>A discharging Lightning Bolt's hits (the Amber Lightning Staff's Stored Charge) are marked while they run
 * ({@link StoredCharge#beginImpacts}).</li>
 * </ul>
 * Every other spell's projectile is left alone.
 */
@Mixin(SpellProjectile.class)
abstract class StormSpellProjectileMixin {
	@Shadow
	private boolean skipTravel;
	@Shadow
	protected Set<Integer> impactHistory;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getHitResultOnMoveVector(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Lnet/minecraft/world/phys/HitResult;"))
	private HitResult jaymoskingdoms$skipStruck(Entity projectile, Predicate<Entity> filter, Operation<HitResult> original) {
		SpellProjectile self = (SpellProjectile)(Object)this;
		if (!self.level().isClientSide() && this.impactHistory != null && !this.impactHistory.isEmpty()
			&& StormSpellHooks.ricochetFix(self.getSpellEntry())) {
			Set<Integer> struck = this.impactHistory;
			filter = filter.and(entity -> !struck.contains(entity.getId()));
		}
		return original.call(projectile, filter);
	}

	@WrapOperation(method = "ricochetFrom", at = @At(value = "INVOKE",
		target = "Lnet/spell_engine/entity/SpellProjectile;getBoundingBox()Lnet/minecraft/world/phys/AABB;", ordinal = 0))
	private AABB jaymoskingdoms$searchFromStruck(SpellProjectile self, Operation<AABB> original, @Local(argsOnly = true) Entity target) {
		AABB box = original.call(self);
		if (!StormSpellHooks.ricochetFix(self.getSpellEntry())) {
			return box;
		}
		// where Spell Engine moves the bolt right after this search
		Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
		return box.move(center.subtract(self.position()));
	}

	@Inject(method = "ricochetFrom", at = @At("RETURN"))
	private void jaymoskingdoms$afterRicochet(Entity target, LivingEntity caster, CallbackInfoReturnable<Boolean> cir) {
		SpellProjectile self = (SpellProjectile)(Object)this;
		if (!cir.getReturnValueZ() || self.level().isClientSide()) {
			return;
		}
		if (StormSpellHooks.ricochetFix(self.getSpellEntry())) {
			this.skipTravel = true;
		}
		StormSpellHooks.onRicochet(self.getSpellEntry(), target, self.getFollowedTarget());
	}

	@Inject(method = "finishFalling", at = @At("HEAD"))
	private void jaymoskingdoms$beforeFallImpact(CallbackInfo ci) {
		SpellProjectile self = (SpellProjectile)(Object)this;
		if (!self.level().isClientSide()) {
			StormSpellHooks.onFallFinished(self.getSpellEntry(), self, self.position());
		}
	}

	@WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lnet/spell_engine/internals/impact/SpellImpacts;projectileImpact(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/spell_engine/internals/SpellExecution$ImpactContext;)Z"))
	private boolean jaymoskingdoms$dischargeHits(LivingEntity caster, Entity projectile, Entity target, Holder<Spell> spell,
		SpellExecution.ImpactContext context, Operation<Boolean> original) {
		boolean discharge = StoredCharge.isDischarge(projectile);
		StoredCharge.beginImpacts(discharge);
		try {
			return original.call(caster, projectile, target, spell, context);
		} finally {
			StoredCharge.endImpacts(discharge);
		}
	}
}
