package slimeknights.tconstruct.tools.modifiers;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.TinkerTags.Items;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.ModifierManager;
import slimeknights.tconstruct.library.modifiers.hook.build.ToolStatsModifierHook;
import slimeknights.tconstruct.library.modifiers.impl.DurabilityShieldModifier;
import slimeknights.tconstruct.library.modifiers.modules.capacity.OverslimeModule;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.tools.stack.ToolContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.ModifierStatsBuilder;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

import javax.annotation.Nullable;

/** @deprecated use helpers from {@link OverslimeModule} if possible. */
@Deprecated
public class OverslimeModifier extends DurabilityShieldModifier implements ToolStatsModifierHook {
  @Override
  protected void registerHooks(Builder hookBuilder) {
    super.registerHooks(hookBuilder);
    hookBuilder.addHook(this, ModifierHooks.TOOL_STATS);
  }

  @Override
  public Component getDisplayName(int level) {
    // display name without the level
    return super.getDisplayName();
  }

  @Override
  public int getPriority() {
    // higher than reinforced, reinforced does not protect overslime
    return 150;
  }


  /* Tool building */

  @Override
  public void addToolStats(ToolContext context, ModifierEntry modifier, ModifierStatsBuilder builder) {
    // TODO 1.21: encode stat debuffs using JSON?
    OverslimeModule.OVERSLIME_STAT.add(builder, 50);
    if (!context.getModifiers().has(TinkerTags.Modifiers.OVERSLIME_FRIEND)) {
      if (context.hasTag(Items.MELEE)) {
        ToolStats.ATTACK_DAMAGE.multiply(builder, 0.9f);
      }
      if (context.hasTag(Items.HARVEST)) {
        ToolStats.MINING_SPEED.multiply(builder, 0.9f);
      }
      if (context.hasTag(TinkerTags.Items.ARMOR)) {
        ToolStats.ARMOR.add(builder, -0.5f);
      }
      if (context.hasTag(TinkerTags.Items.RANGED)) {
        ToolStats.VELOCITY.multiply(builder, 0.9f);
      }
    }
  }


  /* Display */

  @Nullable
  @Override
  public Boolean showDurabilityBar(ToolStackView tool, ModifierEntry modifier) {
    // only show as fully repaired if overslime is full
    return getAmount(tool) < getCapacity(tool, modifier) ? true : null;
  }

  @Override
  public int getDurabilityRGB(ToolStackView tool, ModifierEntry modifier) {
    if (getAmount(tool) > 0) {
      // just always display light blue, not much point in color changing really
      return 0x00A0FF;
    }
    return -1;
  }


  /* Shield implementation */

  @Override
  public int beforeDamageTool(ToolStackView tool, ModifierEntry modifier, int amount, @Nullable LivingEntity holder, ItemStack stack, ModifierId cause) {
    // allow overslime bypass
    if (!ModifierManager.isInTag(cause, TinkerTags.Modifiers.BYPASS_OVERSLIME)) {
      return super.beforeDamageTool(tool, modifier, amount, holder, stack, cause);
    }
    return amount;
  }

  @Override
  public int getCapacity(ToolStackView tool, ModifierEntry modifier) {
    return OverslimeModule.getCapacity(tool);
  }

  @Override
  public void addAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
    // yeah, I am hardcoding overworked. If you need something similar, put in an issue request on github
    // grants +100% restoring per level
    super.addAmount(tool, modifier, amount * OverslimeModule.getOverworkedBonus(tool));
  }
}
