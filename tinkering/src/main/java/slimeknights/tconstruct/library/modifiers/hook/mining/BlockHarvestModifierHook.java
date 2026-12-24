package slimeknights.tconstruct.library.modifiers.hook.mining;

import net.minecraft.util.Unit;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.context.ToolHarvestContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/**
 * Hook called before a tool harvests any blocks and after it finishes AOE.
 * TODO 1.21: rename to distinguish from {@link slimeknights.tconstruct.library.modifiers.hook.special.PlantHarvestModifierHook}
 * <br>
 * Alternatives:
 * <ul>
 *   <li>{@link BlockBreakModifierHook}: Called after each individual block is broken.</li>
 * </ul>
 */
public interface BlockHarvestModifierHook {
  /**
   * Called when a tool is about to break blocks to allow setting markers on the tool for hooks with less context (such as {@link slimeknights.tconstruct.library.modifiers.hook.behavior.EnchantmentModifierHook}).
   * @param tool      Tool used
   * @param modifier  Modifier level
   * @param context   Harvest context
   */
  default void startHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context) {}

  /**
   * Called after all blocks are broken on the target block. Use to perform effects or to cleanup changes from {@link #startHarvest(ToolStackView, ModifierEntry, ToolHarvestContext)}.
   * @param tool       Tool used
   * @param modifier   Modifier level
   * @param context    Harvest context
   * @param harvested  Number of blocks harvested
   */
  void finishHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context, int harvested);

  /** Merger that runs all submodules */
  record AllMerger(Collection<BlockHarvestModifierHook> modules) implements BlockHarvestModifierHook {
    @Override
    public void startHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context) {
      for (BlockHarvestModifierHook module : modules) {
        module.startHarvest(tool, modifier, context);
      }
    }

    @Override
    public void finishHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context, int harvested) {
      for (BlockHarvestModifierHook module : modules) {
        module.finishHarvest(tool, modifier, context, harvested);
      }
    }
  }

  /**
   * Implementation that simply marks we are harvesting in the tools persistent data.
   * Not a problem if multiple modifiers use the default impl as it just sets the flag and clears it multiple times.
   * @see slimeknights.tconstruct.library.modifiers.modules.technical.MarkHarvestingModule
   */
  interface MarkHarvesting extends BlockHarvestModifierHook {
    @Override
    default void startHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context) {
      tool.set(TinkerData.TOOL_HARVESTING, Unit.INSTANCE);
    }

    @Override
    default void finishHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context, int harvested) {
      tool.remove(TinkerData.TOOL_HARVESTING);
    }

    /** Checks if we are presently harvesting */
    static boolean isHarvesting(ToolStackView tool) {
      return tool.has(TinkerData.TOOL_HARVESTING);
    }
  }
}
