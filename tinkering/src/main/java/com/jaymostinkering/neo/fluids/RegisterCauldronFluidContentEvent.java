package com.jaymostinkering.neo.fluids;

import com.jaymostinkering.neo.bus.Event;
import net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

/** Says which fluid a cauldron block holds, as NeoForge's RegisterCauldronFluidContentEvent, through Fabric's cauldron registry */
public class RegisterCauldronFluidContentEvent extends Event {
  /**
   * @param block      The cauldron block
   * @param fluid      Its fluid
   * @param totalAmount Millibuckets when full
   * @param levelProperty Its fill level, or null for one level
   */
  public void register(Block block, Fluid fluid, int totalAmount, @Nullable IntegerProperty levelProperty) {
    if (CauldronFluidContent.getForBlock(block) != null && CauldronFluidContent.getForBlock(block).fluid == fluid) {
      return;
    }
    int levels = levelProperty == null ? 1 : levelProperty.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(1);
    try {
      CauldronFluidContent.registerCauldron(block, fluid, FluidStack.toDroplets(totalAmount) / levels, levelProperty);
    } catch (IllegalArgumentException e) {
      // already claimed by another fluid or mod; keep theirs
    }
  }
}
