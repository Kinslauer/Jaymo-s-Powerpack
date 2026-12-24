package slimeknights.tconstruct.tools.modifiers.melee;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;
import slimeknights.mantle.util.CombatHelper;
import slimeknights.tconstruct.common.TinkerDamageTypes;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.armor.OnAttackedModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.behavior.EnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.EntityLootEnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.MeleeHitModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.MonsterMeleeHitModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileHitModifierHook;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.context.EquipmentContext;
import slimeknights.tconstruct.library.tools.context.ToolAttackContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.modules.armor.CounterModule;

import javax.annotation.Nullable;
import java.util.Optional;

public class LaceratingModifier extends Modifier implements ProjectileHitModifierHook, MeleeHitModifierHook, MonsterMeleeHitModifierHook.RedirectAfter, OnAttackedModifierHook {
  /** Applies the effect to the target */
  private static void applyEffect(ToolStackView tool, @Nullable LivingEntity holder, LivingEntity target, int level, @Nullable EquipmentSlot slot) {
    // determine looting
    int looting = 0;
    // need the enchantment to query the tool
    Optional<Holder.Reference<Enchantment>> optional = target.registryAccess().holder(Enchantments.LOOTING);
    if (optional.isPresent()) {
      Holder<Enchantment> enchantment = optional.get();
      // base looting level
      looting = EnchantmentModifierHook.getEnchantmentLevel(tool, enchantment);
      // equipment looting level
      if (holder != null) {
        DamageSource source = CombatHelper.damageSource(TinkerDamageTypes.BLEEDING, target);
        looting = EntityLootEnchantmentModifierHook.getEnchantmentLevel(holder, slot, target, source, enchantment, looting);
      }
    }
    applyEffect(target, level, looting, holder);
  }

  /** Applies the effect to the target */
  private static void applyEffect(LivingEntity target, int level, int looting, @Nullable Entity cause) {
    // 81 ticks will do about 4 damage
    int duration = level * 2 * 20;
    MobEffectInstance existing = target.getEffect(TinkerEffects.bleeding);
    if (existing != null && existing.getAmplifier() == looting) {
      duration += existing.getDuration();
    } else {
      // add a small delay so first damage happens in about a second
      // skip when already present so we continue on the same clock and don't repeat a damage
      duration += 19;
    }
    target.addEffect(new MobEffectInstance(TinkerEffects.bleeding, duration, looting), cause);
  }


    @Override
  protected void registerHooks(Builder hookBuilder) {
    hookBuilder.addHook(this, ModifierHooks.PROJECTILE_HIT, ModifierHooks.MELEE_HIT, ModifierHooks.MONSTER_MELEE_HIT, ModifierHooks.ON_ATTACKED);
  }

  @Override
  public void afterMeleeHit(ToolStackView tool, ModifierEntry modifier, ToolAttackContext context, float damageDealt) {
    // 50% chance of applying
    LivingEntity target = context.getLivingTarget();
    if (target != null && context.isFullyCharged() && target.isAlive()) {
      // set entity so the potion is attributed as a player kill
      target.setLastHurtMob(context.getAttacker());
      applyEffect(tool, context.getAttacker(), target, modifier.getLevel(), context.getSlotType());
    }
  }

  @Override
  public boolean unblockedProjectileHitEntity(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target) {
    if (target != null && (!(projectile instanceof AbstractArrow arrow) || arrow.isCritArrow()) && target.isAlive()) {
      Entity owner = projectile.getOwner();
      if (owner != null) {
        target.setLastHurtMob(owner);
      }
      // determine looting
      int looting = 0;
      // need the enchantment to query the hook
      Optional<Holder.Reference<Enchantment>> optional = target.registryAccess().holder(Enchantments.LOOTING);
      if (optional.isPresent()) {
        Holder<Enchantment> enchantment = optional.get();
        DamageSource source = CombatHelper.damageSource(TinkerDamageTypes.BLEEDING, target);
        for (ModifierEntry entry : modifiers) {
          looting = entry.getHook(ModifierHooks.PROJECTILE_ENCHANTMENT).projectileEnchantmentLevel(projectile, modifiers, entry, target, source, enchantment, looting);
        }
      }
      applyEffect(target, modifier.getLevel(), looting, projectile.getEffectSource());
    }
    return false;
  }

  @Override
  public void onAttacked(ToolStackView tool, ModifierEntry modifier, EquipmentContext context, EquipmentSlot slotType, DamageSource source, float amount, boolean isDirectDamage) {
    // this works like vanilla, damage is capped due to the hurt immunity mechanics, so if multiple pieces apply thorns between us and vanilla, damage is capped at 4
    if (isDirectDamage && tool.hasTag(TinkerTags.Items.ARMOR) && source.getEntity() instanceof LivingEntity attacker) {
      // 25% chance of working, doubled chance on shields
      float chance = 0.25f;
      if (CounterModule.isBlocking(tool, slotType, context.getEntity())) {
        chance *= 2;
      }
      if (RANDOM.nextFloat() < chance) {
        applyEffect(tool, context.getEntity(), attacker, modifier.getLevel(), slotType);
      }
    }
  }
}
