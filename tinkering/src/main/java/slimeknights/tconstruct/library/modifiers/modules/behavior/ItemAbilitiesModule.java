package slimeknights.tconstruct.library.modifiers.modules.behavior;

import com.google.common.collect.ImmutableSet;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import com.jaymostinkering.neo.common.ItemAbility;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.ItemAbilityModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModuleBuilder;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;
import java.util.Set;

/**
 * Module that allows a modifier to perform tool actions
 */
public record ItemAbilitiesModule(Set<ItemAbility> abilities, ModifierCondition<ToolStackView> condition) implements ItemAbilityModifierHook, ModifierModule, ConditionalModule<ToolStackView> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ItemAbilitiesModule>defaultHooks(ModifierHooks.ITEM_ABILITY);
  public static final RecordLoadable<ItemAbilitiesModule> LOADER = RecordLoadable.create(
    Loadables.ITEM_ABILITY.set().requiredField("abilities", ItemAbilitiesModule::abilities),
    ModifierCondition.TOOL_FIELD,
    ItemAbilitiesModule::new);

  public ItemAbilitiesModule(ItemAbility... actions) {
    this(ImmutableSet.copyOf(actions), ModifierCondition.ANY_TOOL);
  }

  @Override
  public boolean canPerformAction(ToolStackView tool, ModifierEntry modifier, ItemAbility ability) {
    return condition.matches(tool, modifier) && abilities.contains(ability);
  }

  @Override
  public RecordLoadable<ItemAbilitiesModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }


  /* Builder */

  /** Creates a builder for the given actions */
  public static Builder actions(ItemAbility... actions) {
    return new Builder(ImmutableSet.copyOf(actions));
  }

  /** Builder instance */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class Builder extends ModuleBuilder.Stack<Builder> {
    private final Set<ItemAbility> abilities;

    /** Builds the final module */
    public ItemAbilitiesModule build() {
      return new ItemAbilitiesModule(abilities, condition);
    }
  }
}
