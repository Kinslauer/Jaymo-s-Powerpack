package slimeknights.tconstruct.tools.client;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.tools.item.ModifierCrystalItem;

/** Tints a modifier crystal in the colour of the modifier it holds. Used from the item definition as {@code tconstruct:modifier_crystal}. */
public final class ModifierCrystalTint implements ItemTintSource {
  public static final Identifier ID = TConstruct.getResource("modifier_crystal");
  public static final ModifierCrystalTint INSTANCE = new ModifierCrystalTint();
  public static final MapCodec<ModifierCrystalTint> MAP_CODEC = MapCodec.unit(INSTANCE);

  private ModifierCrystalTint() {}

  @Override
  public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
    ModifierHolder modifier = ModifierCrystalItem.getModifier(stack);
    if (modifier.isBound()) {
      return ARGB.opaque(modifier.get().getColor());
    }
    return -1;
  }

  @Override
  public MapCodec<ModifierCrystalTint> type() {
    return MAP_CODEC;
  }
}
