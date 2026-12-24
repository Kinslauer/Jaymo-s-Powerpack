package slimeknights.tconstruct.library.modifiers.hook.mining;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.Collection;

/**
 * Hook run during {@link com.jaymostinkering.neo.event.enchanting.EnchantedBlockLootEvent} to allow modifying loot enchantment levels.
 */
public interface BlockLootEnchantmentModifierHook {
  /**
   * Gets the enchantment level for the given tool
   * @param tool         Tool instance
   * @param modifier     Modifier instance
   * @param world        Level instance
   * @param pos          Position mined
   * @param state        State mined
   * @param entity       Entity mining
   * @param enchantment  Enchantment being queried
   * @param level        Level before this enchantment makes any changes. May be negative, will be capped to 0+ after the hook runs.
   * @return Enchantment level, typically added to {@code level} instead of replacing it. May be negative, will be capped to 0+ after the hook runs.
   */
  int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, LevelAccessor world, BlockPos pos, BlockState state, @Nullable Entity entity, Holder<Enchantment> enchantment, int level);

  /** Merger that combines all modules together */
  record ComposeMerger(Collection<BlockLootEnchantmentModifierHook> modules) implements BlockLootEnchantmentModifierHook {
    @Override
    public int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, LevelAccessor world, BlockPos pos, BlockState state, @Nullable Entity entity, Holder<Enchantment> enchantment, int level) {
      for (BlockLootEnchantmentModifierHook module : modules) {
        level = module.lootEnchantmentLevel(tool, modifier, world, pos, state, entity, enchantment, level);
      }
      return level;
    }
  }
}
