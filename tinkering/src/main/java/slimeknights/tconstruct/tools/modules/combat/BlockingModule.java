package slimeknights.tconstruct.tools.modules.combat;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemUseAnimation;
import com.jaymostinkering.neo.common.ItemAbilities;
import com.jaymostinkering.neo.common.ItemAbility;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.loadable.record.SingletonLoader;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.ItemAbilityModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.InteractionSource;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/** Module implementing {@link slimeknights.tconstruct.tools.data.ModifierIds#blocking} */
public enum BlockingModule implements ModifierModule, GeneralInteractionModifierHook, ItemAbilityModifierHook {
  INSTANCE;

  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<BlockingModule>defaultHooks(ModifierHooks.GENERAL_INTERACT, ModifierHooks.ITEM_ABILITY);
  public static final RecordLoadable<BlockingModule> LOADER = new SingletonLoader<>(INSTANCE);

  @Override
  public RecordLoadable<BlockingModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public Integer getPriority() {
    // late as many modifiers have special blocking interactions
    return 50;
  }

  @Override
  public boolean canPerformAction(ToolStackView tool, ModifierEntry entry, ItemAbility ability) {
    return ability == ItemAbilities.SHIELD_BLOCK;
  }

  @Override
  public InteractionResult onToolUse(ToolStackView tool, ModifierEntry modifier, Player player, InteractionHand hand, InteractionSource source) {
    if (source == InteractionSource.RIGHT_CLICK && !tool.isBroken()) {
      GeneralInteractionModifierHook.startUsing(tool, modifier.id(), player, hand);
      return InteractionResult.CONSUME;
    }
    return InteractionResult.PASS;
  }

  @Override
  public int getUseDuration(ToolStackView tool, ModifierEntry modifier) {
    return 72000;
  }

  @Override
  public ItemUseAnimation getUseAction(ToolStackView tool, ModifierEntry modifier) {
    return ItemUseAnimation.BLOCK;
  }
}
