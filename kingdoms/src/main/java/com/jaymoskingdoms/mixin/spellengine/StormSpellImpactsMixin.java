package com.jaymoskingdoms.mixin.spellengine;

import com.jaymoskingdoms.storm.StormCloudEntity;
import com.jaymoskingdoms.storm.StormPerks;
import com.jaymoskingdoms.storm.StoredCharge;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.impact.SpellImpacts;
import net.spell_engine.utils.WorldScheduler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The Thunderstorm's cloud strikes a column, not a ball: Spell Engine looks for a cloud's targets round its ground point,
 * which misses what hovers over the ground. For a {@link StormCloudEntity} the search runs wider and is then cut to the
 * column from the ground up to the cloud, and to the spell's {@code max_targets} ({@link StormCloudEntity#columnTargets}).
 * Forked Spark's arc ({@code jaymoskingdoms:forked_spark}) jumps only to the foe nearest the one struck
 * ({@link StormPerks#nearestOnly}). Every other area strike is left alone.
 * <p>
 * Stored Charge: a task Spell Engine schedules while a discharging Lightning Bolt hits (a hit's later triggers) is wrapped,
 * so the Amber Lightning Staff's passive can tell the hit came from the discharge ({@link StoredCharge#wrapScheduled}).
 * Ported from Stormcaller's SpellImpactsMixin (MIT, Drehverschluss).
 */
@Mixin(SpellImpacts.class)
abstract class StormSpellImpactsMixin {
	@WrapOperation(
		method = "lookupAndPerformAreaImpact(Lnet/spell_engine/api/spell/Spell$AreaImpact;Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Ljava/util/List;Lnet/spell_engine/internals/SpellExecution$ImpactContext;ZLjava/lang/Float;)Z",
		at = @At(value = "INVOKE",
			target = "Lnet/spell_engine/utils/TargetHelper;targetsFromArea(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;FLnet/spell_engine/api/spell/Spell$Target$Area;Ljava/util/function/Predicate;)Ljava/util/List;"))
	private static List<Entity> jaymoskingdoms$cloudColumn(Level world, Entity center, Vec3 origin, Vec3 look, float range, Spell.Target.Area area,
		Predicate<Entity> predicate, Operation<List<Entity>> original, @Local(argsOnly = true) Holder<Spell> spell,
		@Local(argsOnly = true) LivingEntity caster) {
		if (center instanceof StormCloudEntity cloud) {
			return cloud.columnTargets(origin, range, r -> original.call(world, center, origin, look, r, area, predicate), spell, caster);
		}
		if (StormPerks.nearestOnly(spell)) {
			return StormPerks.nearestOnly(caster, center, origin, original.call(world, center, origin, look, range, area, predicate));
		}
		return original.call(world, center, origin, look, range, area, predicate);
	}

	@WrapOperation(method = "performImpact",
		at = @At(value = "INVOKE", target = "Lnet/spell_engine/utils/WorldScheduler;schedule(ILjava/lang/Runnable;)V"))
	private static void jaymoskingdoms$dischargeTask(WorldScheduler scheduler, int ticks, Runnable task, Operation<Void> original) {
		original.call(scheduler, ticks, StoredCharge.wrapScheduled(task));
	}
}
