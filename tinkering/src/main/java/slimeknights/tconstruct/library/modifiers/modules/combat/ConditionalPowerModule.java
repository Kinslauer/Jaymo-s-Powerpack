package slimeknights.tconstruct.library.modifiers.modules.combat;

import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.entity.LivingEntityPredicate;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.IntRange;
import slimeknights.tconstruct.library.json.math.ModifierFormula;
import slimeknights.tconstruct.library.json.predicate.EntityTargetPredicate;
import slimeknights.tconstruct.library.json.predicate.TinkerPredicate;
import slimeknights.tconstruct.library.json.predicate.tool.ToolStackPredicate;
import slimeknights.tconstruct.library.json.variable.VariableFormula;
import slimeknights.tconstruct.library.json.variable.power.PowerFormula;
import slimeknights.tconstruct.library.json.variable.power.PowerVariable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.entity.ProjectileWithPower;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileHitModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileShootModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.special.sling.SlingForceModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ConditionalStatTooltip;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.INumericToolStat;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * Implementation of projectile power conditioned on the attacker or target's properties.
 * It's better to use {@link slimeknights.tconstruct.library.modifiers.modules.behavior.ConditionalStatModule} unless you need the target condition.
 * @param target        Target condition
 * @param holder        Condition on entity using bow
 * @param formula       Power formula
 * @param modifierLevel Modifier level condition
 */
public record ConditionalPowerModule(EntityTargetPredicate target, IJsonPredicate<LivingEntity> holder, PowerFormula formula, IntRange modifierLevel) implements ModifierModule, ProjectileShootModifierHook, ProjectileHitModifierHook, SlingForceModifierHook, ConditionalStatTooltip {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ConditionalPowerModule>defaultHooks(ModifierHooks.PROJECTILE_LAUNCH, ModifierHooks.PROJECTILE_SHOT, ModifierHooks.PROJECTILE_HIT, ModifierHooks.SLING_FORCE, ModifierHooks.TOOLTIP);
  public static final RecordLoadable<ConditionalPowerModule> LOADER = RecordLoadable.create(
    EntityTargetPredicate.defaultField(ConditionalPowerModule::target),
    LivingEntityPredicate.LOADER.defaultField("holder", ConditionalPowerModule::holder),
    PowerFormula.LOADER.directField(ConditionalPowerModule::formula),
    ModifierEntry.VALID_LEVEL.defaultField("modifier_level", ConditionalPowerModule::modifierLevel),
    ConditionalPowerModule::new);

  /** @apiNote Internal constructor, use {@link #builder()} */
  @Internal
  public ConditionalPowerModule {}

  @Override
  public boolean percent() {
    return formula.percent();
  }

  @Nullable
  @Override
  public Integer getPriority() {
    // run multipliers a bit later
    return percent() ? 75 : null;
  }

  @Override
  public RecordLoadable<ConditionalPowerModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void onProjectileShoot(ToolStackView tool, ModifierEntry modifier, @Nullable LivingEntity shooter, ItemStack ammo, Projectile projectile, @Nullable AbstractArrow arrow, boolean primary) {
    // copy projectile multiplier into the arrow damage so we can use it later
    // we use a separate key for ammo vs bow as those may mismatch. But for the same weapon its fine if multiple modifiers reuse it
    projectile.setData(tool.hasTag(TinkerTags.Items.AMMO) ? TinkerData.AMMO_POWER_MULTIPLIER : TinkerData.BOW_POWER_MULTIPLIER, tool.getMultiplier(ToolStats.PROJECTILE_DAMAGE));
  }

  @Override
  public boolean unblockedProjectileHitEntity(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target) {
    ModifierId key = modifier.id();
    // if we already boosted power from an entity, don't boost again
    // minimizes issues with projectile bounces and piercing
    Set<ModifierId> computed = projectile.getData(TinkerData.COMPUTED_POWER);
    if (modifierLevel.test(modifier.getLevel()) && !computed.contains(key)) {
      // as soon as we attempt to boost, mark this modifier as having run
      // means the second entity will not get to apply its boost if the first did not apply it
      computed.add(key);
      if (this.target.matches(hit.getEntity(), target) && TinkerPredicate.matches(this.holder, attacker)) {
        float multiplier = projectile.getData(TinkerData.BOW_POWER_MULTIPLIER) * projectile.getData(TinkerData.AMMO_POWER_MULTIPLIER);
        if (projectile instanceof AbstractArrow arrow) {
          arrow.setBaseDamage(formula.apply(modifiers, modifier, projectile, hit, attacker, target, arrow.getBaseDamage(), multiplier));
        } else if (projectile instanceof ProjectileWithPower withPower) {
          withPower.setPower(formula.apply(modifiers, modifier, projectile, hit, attacker, target, withPower.getPower(), multiplier));
        }
      }
    }
    return false;
  }

  @Override
  public float modifySlingForce(ToolStackView tool, ModifierEntry modifier, LivingEntity holder, LivingEntity target, ModifierEntry slingSource, float force, float multiplier) {
    if (modifierLevel.test(modifier.getLevel()) && ToolStats.PROJECTILE_DAMAGE.supports(tool.getItem()) && this.holder.matches(holder) && this.target.matches(target)) {
      return formula.apply(tool.getModifiers(), modifier, null, null, holder, target, force, multiplier * tool.getMultiplier(ToolStats.PROJECTILE_DAMAGE));
    }
    return force;
  }

  @Override
  public INumericToolStat<?> stat() {
    return ToolStats.PROJECTILE_DAMAGE;
  }

  @Override
  public ModifierCondition<ToolStackView> condition() {
    return new ModifierCondition<>(ToolStackPredicate.ANY, modifierLevel);
  }

  @Override
  public boolean matchesTool(ToolStackView tool, ModifierEntry entry) {
    return modifierLevel.test(entry.getLevel());
  }

  @Override
  public float computeTooltipValue(ToolStackView tool, ModifierEntry entry, @Nullable Player player) {
    return formula.apply(tool.getModifiers(), entry, null, null, player, null, 1, tool.getMultiplier(ToolStats.PROJECTILE_DAMAGE));
  }


  /* Builder */

  /** Creates a builder instance */
  public static Builder builder() {
    return new Builder();
  }

  /** Builder class */
  @Setter
  @Accessors(fluent = true)
  public static class Builder extends VariableFormula.Builder<ConditionalPowerModule.Builder,ConditionalPowerModule, PowerVariable> implements EntityTargetPredicate.Builder<Builder> {
    private EntityTargetPredicate target = EntityTargetPredicate.ANY;
    private IJsonPredicate<LivingEntity> holder = LivingEntityPredicate.ANY;

    private Builder() {
      super(PowerFormula.VARIABLES);
    }

    @Override
    protected ConditionalPowerModule build(ModifierFormula formula) {
      return new ConditionalPowerModule(target, holder, new PowerFormula(formula, variables, percent), condition.modifierLevel());
    }
  }
}
