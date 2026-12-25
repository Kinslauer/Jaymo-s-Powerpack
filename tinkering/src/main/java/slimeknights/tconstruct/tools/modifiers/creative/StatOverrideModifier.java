package slimeknights.tconstruct.tools.modifiers.creative;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ModifierRemovalHook;
import slimeknights.tconstruct.library.modifiers.hook.build.ToolStatsModifierHook;
import slimeknights.tconstruct.library.modifiers.impl.NoLevelsModifier;
import slimeknights.tconstruct.library.modifiers.util.ModifierTooltip;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.tools.component.CollectionComponent;
import slimeknights.tconstruct.library.tools.component.StatMultipliers;
import slimeknights.tconstruct.library.tools.component.StatValues;
import slimeknights.tconstruct.library.tools.stack.ToolContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.INumericToolStat;
import slimeknights.tconstruct.library.tools.stat.IToolStat;
import slimeknights.tconstruct.library.tools.stat.ModifierStatsBuilder;
import slimeknights.tconstruct.library.utils.Util;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Modifier to directly modify a tool's stats */
public class StatOverrideModifier extends NoLevelsModifier implements ToolStatsModifierHook, ModifierRemovalHook {
  /** Prefix for adding bonuses to the tooltip */
  private static final Component BONUSES = TConstruct.makeTranslation("modifier", "stat_override.bonuses").withStyle(ChatFormatting.UNDERLINE);
  /** Prefix for adding multipliers to the tooltip */
  private static final Component MULTIPLIERS = TConstruct.makeTranslation("modifier", "stat_override.multipliers").withStyle(ChatFormatting.UNDERLINE);

  @Override
  protected void registerHooks(Builder hookBuilder) {
    super.registerHooks(hookBuilder);
    hookBuilder.addHook(this, ModifierHooks.TOOL_STATS, ModifierHooks.REMOVE);
  }

  @Override
  public boolean shouldDisplay(ModifierTooltip context) {
    return context.isTable();
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    tool.remove(TinkerData.CREATIVE_STATS);
    tool.remove(TinkerData.CREATIVE_MULTIPLIERS);
    return null;
  }

  /** Generic friendly update method for stats */
  private static <T> void update(ModifierStatsBuilder builder, IToolStat<T> stat, StatValues stats) {
    stat.update(builder, stats.get(stat));
  }

  @Override
  public void addToolStats(ToolContext context, ModifierEntry modifier, ModifierStatsBuilder builder) {
    StatValues stats = context.get(TinkerData.CREATIVE_STATS.get());
    if (stats != null) {
      for (IToolStat<?> stat : stats.getContainedStats()) {
        update(builder, stat, stats);
      }
    }
    StatMultipliers multipliers = context.get(TinkerData.CREATIVE_MULTIPLIERS.get());
    if (multipliers != null) {
      for (INumericToolStat<?> stat : multipliers.getContainedStats()) {
        stat.multiply(builder, multipliers.get(stat));
      }
    }
  }

  /** Adds the given stat to the tooltip */
  private static <T> void addToTooltip(StatValues stats, IToolStat<T> stat, List<Component> tooltip) {
    tooltip.add(Component.literal("* ").append(stat.formatValue(stats.get(stat))));
  }

  @Override
  public List<Component> getDescriptionList(ToolStackView tool, ModifierEntry entry) {
    List<Component> defaultList = getDescriptionList(entry.getLevel());
    // skip if no data
    StatValues stats = tool.get(TinkerData.CREATIVE_STATS);
    StatMultipliers multipliers = tool.get(TinkerData.CREATIVE_MULTIPLIERS);
    if (stats == null && multipliers == null) {
      return defaultList;
    }
    // start forming the list
    // save memory allocation computing the size ahead of time
    int size = defaultList.size();
    if (stats != null) {
      size += stats.getContainedStats().size() + 1;
    }
    if (multipliers != null) {
      size += multipliers.getContainedStats().size() + 1;
    }
    List<Component> computedList = new ArrayList<>(size);
    computedList.addAll(defaultList);
    if (stats != null) {
      computedList.add(BONUSES);
      for (IToolStat<?> stat : stats.getContainedStats()) {
        // if numeric, want to display as +something or -something
        if (stat instanceof INumericToolStat<?>) {
          computedList.add(Component.literal("* ").append(stat.getPrefix()).append(Util.BONUS_FORMAT.format(stats.get(stat))));
        } else {
          // otherwise display the value directly
          addToTooltip(stats, stat, computedList);
        }
      }
    }
    if (multipliers != null) {
      computedList.add(MULTIPLIERS);
      for (INumericToolStat<?> stat : multipliers.getContainedStats()) {
        computedList.add(Component.literal("* ").append(stat.getPrefix()).append(Util.MULTIPLIER_FORMAT.format(multipliers.get(stat))));
      }
    }
    return computedList;
  }

  /* Helpers */

  /**
   * Sets the bonus for the stat to the given value
   * @param tool   Tool
   * @param stat   Stat to set
   * @param value  New value
   */
  public static <T> boolean set(ToolStackView tool, IToolStat<T> stat, T value) {
    StatValues stats = tool.getOrDefault(TinkerData.CREATIVE_STATS, StatValues.EMPTY);
    if (Objects.equals(stats.get(stat), value)) {
      return false;
    }
    tool.set(TinkerData.CREATIVE_STATS, stats.with(stat, value));
    return true;
  }

  /**
   * Adds the given value to the current stat bonus
   * @param tool   Tool
   * @param stat   Stat to update
   * @param bonus  Value to add to current bonus
   */
  public static <T extends Number> boolean addBonus(ToolStackView tool, INumericToolStat<T> stat, float bonus) {
    if (bonus != 0) {
      StatValues stats = tool.getOrDefault(TinkerData.CREATIVE_STATS, StatValues.EMPTY);
      tool.set(TinkerData.CREATIVE_STATS, stats.with(stat, stat.convert(stats.get(stat).floatValue() + bonus)));
      return true;
    }
    return false;
  }

  /**
   * Sets the bonus for the modifier to the given value
   * @param tool        Tool
   * @param stat        Stat to set
   * @param multiplier  New multiplier
   */
  public static boolean setMultiplier(ToolStackView tool, INumericToolStat<?> stat, float multiplier) {
    StatMultipliers multipliers = tool.getOrDefault(TinkerData.CREATIVE_MULTIPLIERS, StatMultipliers.EMPTY);
    if (multipliers.get(stat) != multiplier) {
      CollectionComponent.set(tool, TinkerData.CREATIVE_MULTIPLIERS, multipliers.with(stat, multiplier));
      return true;
    }
    return false;
  }

  /**
   * Multiplies the tool's multiplier by the given value
   * @param tool   Tool
   * @param stat   Stat to set
   * @param value  New multiplier
   */
  public static boolean multiply(ToolStackView tool, INumericToolStat<?> stat, float value) {
    if (value != 1) {
      StatMultipliers multipliers = tool.getOrDefault(TinkerData.CREATIVE_MULTIPLIERS, StatMultipliers.EMPTY);
      CollectionComponent.set(tool, TinkerData.CREATIVE_MULTIPLIERS, multipliers.with(stat, multipliers.get(stat) * value));
      return true;
    }
    return false;
  }

  /** Removes the given stat from the bonuses */
  public static boolean remove(ToolStackView tool, IToolStat<?> stat) {
    StatValues stats = tool.get(TinkerData.CREATIVE_STATS);
    if (stats == null || !stats.hasStat(stat)) {
      return false;
    }
    CollectionComponent.set(tool, TinkerData.CREATIVE_STATS, stats.without(stat));
    return true;
  }
}
