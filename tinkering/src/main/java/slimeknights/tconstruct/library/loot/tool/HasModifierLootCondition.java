package slimeknights.tconstruct.library.loot.tool;

import com.jaymostinkering.neo.common.CommonHooks;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

/** Condition to check if a held tool has the given modifier */
public record HasModifierLootCondition(ModifierId modifier) implements LootItemCondition {
  public static final MapCodec<HasModifierLootCondition> CODEC = ModifierId.CODEC.fieldOf("modifier").xmap(HasModifierLootCondition::new, HasModifierLootCondition::modifier);

  @Override
  public MapCodec<HasModifierLootCondition> codec() {
    return CODEC;
  }

  @Override
  public boolean test(LootContext context) {
    ItemStack tool = CommonHooks.lootTool(context);
    return tool != null && tool.is(TinkerTags.Items.MODIFIABLE) && ModifierEntries.getLevel(tool, modifier) > 0;
  }
}
