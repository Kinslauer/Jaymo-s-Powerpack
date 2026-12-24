package slimeknights.tconstruct.library.tools.part;

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import slimeknights.mantle.client.SafeClientAccess;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.stats.IMaterialStats;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.util.ModifierTooltip;
import slimeknights.tconstruct.library.tools.helper.TooltipUtil;

import java.util.List;

/**
 * Extension of {@link MaterialItem} which adds stats to the tooltip and has a set stat type
 */
public class ToolPartItem extends MaterialItem implements IToolPart {
  private static final Component MISSING_INFO = TConstruct.makeTranslation("tooltip", "part.missing_info");
  private static final String MISSING_MATERIAL_KEY = TConstruct.makeTranslationKey("tooltip", "part.missing_material");
  private static final String MISSING_STATS_KEY = TConstruct.makeTranslationKey("tooltip", "part.missing_stats");
  public static final String MATERIAL_KEY = TConstruct.makeTranslationKey("tooltip", "part.material_id");

  public final MaterialStatsId materialStatId;

  public ToolPartItem(Properties properties, MaterialStatsId id) {
    super(properties);

    this.materialStatId = id;
  }

  @Override
  public MaterialStatsId getStatType() {
    return this.materialStatId;
  }

  /** Helper to append the tooltip for this part. */
  public static void appendHoverText(IToolPart self, ItemStack stack, Consumer<Component> tooltip, TooltipFlag flag) {
    if (TooltipUtil.isDisplay(stack)) {
      return;
    }
    MaterialVariant material = self.getMaterial(stack);
    if (material.isPresent()) {
      // internal material ID
      if (flag.isAdvanced()) {
        tooltip.accept((Component.translatable(MATERIAL_KEY, material.toString())).withStyle(ChatFormatting.DARK_GRAY));
      }
      if (self.canUseMaterial(material.holder())) {
        // add all valid traits
        TooltipKey key = SafeClientAccess.getTooltipKey();
        for (ModifierEntry entry : material.getTraits(self.getStatType())) {
          if (!entry.isBound() || !entry.getModifier().shouldDisplay(ModifierTooltip.TOOL_PART)) {
            continue;
          }
          Component name = entry.getDisplayName();
          if (flag.isAdvanced() && Config.CLIENT.modifiersIDsInAdvancedTooltips.get()) {
            tooltip.accept(Component.translatable(TooltipUtil.KEY_ID_FORMAT, name, Component.literal(entry.getModifier().id().toString())).withStyle(ChatFormatting.DARK_GRAY));
          } else {
            tooltip.accept(name);
          }
          // holding control shows descriptions for traits
          if (key == TooltipKey.CONTROL) {
            // skip the flavor line, trait name will take its spot instead
            List<Component> description = entry.getModifier().getDescriptionList(entry.getLevel());
            for (int i = 1; i < description.size(); i++) {
              tooltip.accept(description.get(i).plainCopy().withStyle(ChatFormatting.GRAY));
            }
          }
        }
        // add stats on shift
        if (key == TooltipKey.SHIFT || key == TooltipKey.UNKNOWN) {
          IMaterialStats stats = material.getStats(self.getStatType());
          // shouldn't be null, but might as well be safe
          if (stats != null) {
            List<Component> text = stats.getLocalizedInfo();
            if (!text.isEmpty()) {
              tooltip.accept(Component.empty());
              tooltip.accept(stats.getLocalizedName().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE));
              text.forEach(tooltip);
            }
          }
        } else if (key != TooltipKey.CONTROL) {
          // info tooltip for detailed and component info
          tooltip.accept(Component.empty());
          tooltip.accept(TooltipUtil.TOOLTIP_HOLD_SHIFT);
          tooltip.accept(TooltipUtil.TOOLTIP_HOLD_CTRL);
        }
      } else {
        // is the material missing, or is it not valid for this stat type?
        if (material.isBound()) {
          tooltip.accept(Component.translatable(MISSING_STATS_KEY, self.getStatType()).withStyle(ChatFormatting.GRAY));
        } else {
          tooltip.accept(Component.translatable(MISSING_MATERIAL_KEY, material.material()));
        }
      }
    }
    // mod handled by getCreatorModId
  }

  @Override
  public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
    appendHoverText(this, stack, tooltip, flag);
  }
}
