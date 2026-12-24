package slimeknights.tconstruct.tools.modules.interaction;

import net.minecraft.world.item.component.SwingAnimation;
import com.jaymostinkering.neo.common.CommonHooks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.common.IShearable;
import com.jaymostinkering.neo.common.ItemAbilities;
import com.jaymostinkering.neo.common.ItemAbility;
import com.jaymostinkering.neo.common.util.TriState;
import slimeknights.mantle.data.loadable.primitive.FloatLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.events.TinkerToolEvent.ToolShearEvent;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.ItemAbilityModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.EntityInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.InteractionSource;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.component.VolatileIntegers;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/** Module implementing shearing on kamas, scythes, and swords */
public record ShearsModule(float flatBonus, float perLevelBonus, float expandedBonus, ModifierCondition<ToolStackView> condition) implements ModifierModule, EntityInteractionModifierHook, ItemAbilityModifierHook, ConditionalModule<ToolStackView> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ShearsModule>defaultHooks(ModifierHooks.ENTITY_INTERACT, ModifierHooks.ITEM_ABILITY);
  public static final RecordLoadable<ShearsModule> LOADER = RecordLoadable.create(
    FloatLoadable.FROM_ZERO.defaultField("flat", 0f, ShearsModule::flatBonus),
    FloatLoadable.FROM_ZERO.defaultField("per_level", 0f, ShearsModule::perLevelBonus),
    FloatLoadable.FROM_ZERO.defaultField("expanded", 0f, ShearsModule::expandedBonus),
    ModifierCondition.TOOL_FIELD,
    ShearsModule::new);

  public ShearsModule(float flatBonus, float perLevelBonus, float expandedBonus) {
    this(flatBonus, perLevelBonus, expandedBonus, ModifierCondition.ANY_TOOL);
  }

  @Override
  public RecordLoadable<ShearsModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public boolean canPerformAction(ToolStackView tool, ModifierEntry modifier, ItemAbility ability) {
    return condition.matches(tool, modifier) && (
      ability == ItemAbilities.SHEARS_DIG ||
      ability == ItemAbilities.SHEARS_HARVEST ||
      ability == ItemAbilities.SHEARS_CARVE ||
      ability == ItemAbilities.SHEARS_DISARM);
  }

  /** Runs the hook after shearing an entity */
  private static void runShearHook(ToolStackView tool, Player player, Entity entity, boolean isTarget) {
    for (ModifierEntry entry : tool.getModifierList()) {
      entry.getHook(ModifierHooks.SHEAR_ENTITY).afterShearEntity(tool, entry, player, entity, isTarget);
    }
  }

  /**
   * Tries to shear an given entity, returns false if it fails and true if it succeeds
   *
   * @param itemStack the current item stack
   * @param world the current world
   * @param player the current player
   * @param entity the entity to try to shear
   * @return if the sheering of the entity was performed or not
   */
  private static boolean shearEntity(ItemStack itemStack, ToolStackView tool, Level world, Player player, Entity entity) {
    // event to override entity shearing
    TriState result = new ToolShearEvent(itemStack, tool, world, player, entity).fire();
    if (!result.isDefault()) {
      return result.isTrue();
    }
    // fallback to neo shearable
    if (entity instanceof IShearable target && target.isShearable(player, itemStack, world, entity.blockPosition())) {
      if (!world.isClientSide()) {
        target.onSheared(player, itemStack, world, entity.blockPosition())
          .forEach(stack -> ModifierUtil.dropItem(entity, stack));
      }
      return true;
    }
    return false;
  }

  @Override
  public InteractionResult beforeEntityUse(ToolStackView tool, ModifierEntry modifier, Player player, Entity target, InteractionHand hand, InteractionSource source) {
    if (tool.isBroken() || !tool.getHook(ToolHooks.INTERACTION).canInteract(tool, modifier.id(), source) || !condition.matches(tool, modifier)) {
      return InteractionResult.PASS;
    }
    EquipmentSlot slotType = source.getSlot(hand);
    ItemStack stack = player.getItemBySlot(slotType);
    Level world = player.level();
    if (shearEntity(stack, tool, world, player, target)) {
      boolean broken = ToolDamageUtil.damageAnimated(tool, 1, player, slotType, modifier.id());
      player.swing(hand, SwingAnimation.DEFAULT, false);
      CommonHooks.sweepAttack(player);
      runShearHook(tool, player, target, true);

      // AOE shearing
      if (!broken) {
        // includes a flat bonus (legacy AOE), a level bonus (subtract 1 so it starts at level 2), and expanded
        float expanded = flatBonus + perLevelBonus * (modifier.getEffectiveLevel() - 1) + expandedBonus * VolatileIntegers.get(tool, VolatileIntegers.EXPANDED);
        if (expanded > 0) {
          for (LivingEntity aoeTarget : player.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(expanded, 0.25D, expanded))) {
            if (aoeTarget != player && aoeTarget != target && (!(aoeTarget instanceof ArmorStand) || !((ArmorStand)aoeTarget).isMarker())) {
              if (shearEntity(stack, tool, world, player, aoeTarget)) {
                broken = ToolDamageUtil.damageAnimated(tool, 1, player, slotType, modifier.id());
                runShearHook(tool, player, aoeTarget, false);
                if (broken) {
                  break;
                }
              }
            }
          }
        }
      }

      return InteractionResult.SUCCESS;
    }

    return InteractionResult.PASS;
  }
}
