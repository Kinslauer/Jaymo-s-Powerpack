package slimeknights.tconstruct.shared.effect;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import slimeknights.tconstruct.common.TinkerDamageTypes;
import slimeknights.tconstruct.library.tools.helper.ToolAttackUtil;
import slimeknights.tconstruct.tools.modifiers.melee.LaceratingModifier;

/**
 * Potion effect from {@link LaceratingModifier}.
 */
public class BleedingEffect extends NoMilkEffect {
  public BleedingEffect() {
    super(MobEffectCategory.HARMFUL, 0xa80000);
  }

  @Override
  public boolean shouldApplyEffectTickThisTick(int tick, int amplifier) {
    // every half second
    return tick > 0 && tick % 20 == 0;
  }

  @Override
  public boolean applyEffectTick(ServerLevel serverLevel, LivingEntity target, int level) {
    // attribute to player kill
    LivingEntity lastAttacker = target.getLastHurtMob();
    DamageSource source = TinkerDamageTypes.source(target.level().registryAccess(), TinkerDamageTypes.BLEEDING, lastAttacker);

    // perform damage
    int hurtResistantTime = target.damageCooldownTime;
    ToolAttackUtil.attackEntitySecondary(source, 1, target, target, true);
    target.damageCooldownTime = hurtResistantTime;

    // damage particles
    if (target.level() instanceof ServerLevel particleLevel) {
      particleLevel.sendParticles(ParticleTypes.DAMAGE_INDICATOR, target.getX(), target.getY(0.5), target.getZ(), 1, 0.1, 0, 0.1, 0.2);
    }
    return true;
  }
}
