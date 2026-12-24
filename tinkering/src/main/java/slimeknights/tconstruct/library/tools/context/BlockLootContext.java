package slimeknights.tconstruct.library.tools.context;

import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;

/** Context for {@link slimeknights.tconstruct.library.modifiers.hook.mining.ArmorBlockLootEnchantmentModifierHook}. */
@Getter
public class BlockLootContext extends EquipmentContext {
  /** Position mined */
  private final BlockPos pos;
  /** Block mined */
  private final BlockState state;
  /** Item stack used to mine */
  private final ItemStack stack;
  /** Tool stack used to mine. Null if not a valid tool */
  @Nullable
  private final ToolStackView tool;

  public BlockLootContext(ItemStack stack, BlockPos pos, BlockState state, LivingEntity entity) {
    super(entity);
    this.stack = stack;
    this.tool = getToolStackIfModifiable(stack);
    this.pos = pos;
    this.state = state;
  }
}
