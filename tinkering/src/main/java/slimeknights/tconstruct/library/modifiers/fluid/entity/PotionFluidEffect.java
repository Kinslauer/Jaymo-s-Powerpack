package slimeknights.tconstruct.library.modifiers.fluid.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.component.DataComponentExactPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.alchemy.PotionContents;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import slimeknights.mantle.data.loadable.primitive.FloatLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.modifiers.fluid.EffectLevel;
import slimeknights.tconstruct.library.modifiers.fluid.FluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.FluidEffectContext;

/** Spilling effect that pulls the potion from a NBT potion fluid and applies it */
public record PotionFluidEffect(float scale, DataComponentExactPredicate predicate) implements FluidEffect<FluidEffectContext.Entity> {
  public static final RecordLoadable<PotionFluidEffect> LOADER = RecordLoadable.create(
    FloatLoadable.FROM_ZERO.requiredField("scale", PotionFluidEffect::scale),
    TinkerLoadables.DATA_COMPONENT_PREDICATE.defaultField("components", DataComponentExactPredicate.EMPTY, PotionFluidEffect::predicate),
    PotionFluidEffect::new);

  @Override
  public RecordLoadable<PotionFluidEffect> getLoader() {
    return LOADER;
  }

  @Override
  public float apply(FluidStack fluid, EffectLevel level, FluidEffectContext.Entity context, FluidAction action) {
    LivingEntity target = context.getLivingTarget();
    // must match the tag predicate
    if (target != null && predicate.test(fluid)) {
      PotionContents potion = fluid.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
      if (potion.hasEffects()) {
        LivingEntity attacker = context.getEntity();
        Entity directSource = context.getDirectSource();
        Entity effectSource = context.getEffectSource();
        // prevent effects like instant damage from hitting hurt resistance
        int oldInvulnerableTime = target.damageCooldownTime;
        // report whichever effect used the most
        float used = 0;
        for (MobEffectInstance instance : potion.getAllEffects()) {
          Holder<MobEffect> holder = instance.getEffect();
          MobEffect effect = holder.value();
          if (effect.isInstantaneous()) {
            // instant effects just apply full value always
            used = level.value();
            if (action.execute()) {
              target.damageCooldownTime = 0;
              if (target.level() instanceof ServerLevel server) {
                effect.applyInstantaneousEffect(server, directSource, attacker, target, instance.getAmplifier(), used * scale);
              }
            }
          } else {
            // if the potion already exists, we scale up the existing time
            MobEffectInstance existingEffect = target.getEffect(holder);
            int duration;
            if (existingEffect != null && existingEffect.getAmplifier() >= instance.getAmplifier()) {
              // if the existing level is larger, just skip, would be a cheese to increase said level
              // lower levels we treat as not having the effect, must be exact match to extend
              if (existingEffect.getAmplifier() > instance.getAmplifier()) {
                continue;
              }
              float existingLevel = existingEffect.getDuration() / scale / instance.getDuration();
              float effective = level.effective(existingLevel);
              // no potion to add? just save effort and stop here
              if (effective <= existingLevel) {
                continue;
              }
              duration = (int) (instance.getDuration() * scale * effective);
              // update how much we used, which is likely less than our max possible
              used = Math.max(used, effective - existingLevel);
            } else {
              // no relevant effect? just compute duration directly
              used = level.value();
              duration = (int) (instance.getDuration() * scale * used);
            }
            if (action.execute()) {
              target.addEffect(new MobEffectInstance(holder, duration, instance.getAmplifier(), instance.isAmbient(), instance.isVisible(), instance.showIcon()), effectSource);
            }
          }
        }
        target.damageCooldownTime = oldInvulnerableTime;
        return used;
      }
    }
    return 0;
  }
}
