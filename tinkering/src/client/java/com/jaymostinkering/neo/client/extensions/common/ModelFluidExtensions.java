package com.jaymostinkering.neo.client.extensions.common;

import com.jaymostinkering.neo.fluids.FluidStack;
import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

import javax.annotation.Nullable;

/**
 * Extension for a fluid with none registered (the game's own and other mods'): textures from the baked fluid model the
 * world draws it with, tint from Fabric's fluid rendering.
 */
final class ModelFluidExtensions implements IClientFluidTypeExtensions {
  private final Fluid fluid;

  ModelFluidExtensions(Fluid fluid) {
    this.fluid = fluid;
  }

  private FluidModel model() {
    return Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid.defaultFluidState());
  }

  private static Identifier name(Material.Baked material) {
    return material.sprite().contents().name();
  }

  /** Fabric gives tints without alpha; tanks multiply by the full color, so make it opaque */
  private static int opaque(int color) {
    return (color >>> 24) == 0 ? color | 0xFF000000 : color;
  }

  @Override
  public int getTintColor() {
    return opaque(FluidVariantRendering.getColor(FluidVariant.of(fluid)));
  }

  @Override
  public int getTintColor(FluidStack stack) {
    return stack.isEmpty() ? getTintColor() : opaque(FluidVariantRendering.getColor(stack.toVariant()));
  }

  @Override
  public int getTintColor(FluidState state, BlockAndTintGetter getter, BlockPos pos) {
    return opaque(FluidVariantRendering.getColor(FluidVariant.of(state.getType()), getter, pos));
  }

  @Override
  public Identifier getStillTexture() {
    return name(model().stillMaterial());
  }

  @Override
  public Identifier getFlowingTexture() {
    return name(model().flowingMaterial());
  }

  @Nullable
  @Override
  public Identifier getOverlayTexture() {
    Material.Baked overlay = model().overlayMaterial();
    return overlay == null ? null : name(overlay);
  }
}
