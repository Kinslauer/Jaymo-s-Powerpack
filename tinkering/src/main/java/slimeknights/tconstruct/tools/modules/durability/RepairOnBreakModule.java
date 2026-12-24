package slimeknights.tconstruct.tools.modules.durability;

import net.minecraft.world.level.block.state.BlockState;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.block.BlockPredicate;
import slimeknights.tconstruct.library.json.LevelingValue;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.mining.BlockBreakModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.context.ToolHarvestContext;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/**
 * Module giving a chance to restore a point of durability for each matching block broken
 * @param blocks     Blocks that mend the tool
 * @param chance     Chance of mending per block
 * @param condition  Conditions on the tool
 */
public record RepairOnBreakModule(IJsonPredicate<BlockState> blocks, LevelingValue chance, ModifierCondition<ToolStackView> condition) implements ModifierModule, BlockBreakModifierHook, ConditionalModule<ToolStackView> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<RepairOnBreakModule>defaultHooks(ModifierHooks.BLOCK_BREAK);
  public static final RecordLoadable<RepairOnBreakModule> LOADER = RecordLoadable.create(
    BlockPredicate.LOADER.defaultField("blocks", RepairOnBreakModule::blocks),
    LevelingValue.LOADABLE.requiredField("chance", RepairOnBreakModule::chance),
    ModifierCondition.TOOL_FIELD,
    RepairOnBreakModule::new);

  public RepairOnBreakModule(IJsonPredicate<BlockState> blocks, LevelingValue chance) {
    this(blocks, chance, ModifierCondition.ANY_TOOL);
  }

  @Override
  public RecordLoadable<RepairOnBreakModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void afterBlockBreak(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context) {
    // a tool worn out by this very block stays broken
    if (tool.getDamage() > 0 && !tool.isBroken() && condition.matches(tool, modifier) && blocks.matches(context.getState())
        && Modifier.RANDOM.nextFloat() < chance.compute(modifier.getEffectiveLevel())) {
      ToolDamageUtil.repair(tool, 1);
    }
  }
}
