package slimeknights.tconstruct.library.advancement;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.predicates.DataComponentPredicate;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.data.codec.LoadableCodec;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.tconstruct.common.TinkerTags.Items;
import slimeknights.tconstruct.library.json.predicate.tool.ToolStackPredicate;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

/** Variant of ItemPredicate for matching Tinker tools using {@link ToolStackPredicate} */
public record ToolSubPredicate(IJsonPredicate<ToolStackView> predicate) implements DataComponentPredicate {
  public static final Codec<ToolSubPredicate> CODEC = new LoadableCodec<>(ToolStackPredicate.LOADER).xmap(ToolSubPredicate::new, ToolSubPredicate::predicate);

  @Override
  public boolean matches(DataComponentGetter components) {
    // only item stacks can hold a tool or a tank
    if (!(components instanceof ItemStack stack)) {
      return false;
    }
    // tag check is important to prevent accidentally modifying the NBT of non-tools
    return stack.is(Items.MODIFIABLE) && predicate.matches(ToolStack.from(stack));
  }
}
