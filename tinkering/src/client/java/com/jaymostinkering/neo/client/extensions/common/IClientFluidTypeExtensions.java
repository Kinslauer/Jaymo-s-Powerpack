package com.jaymostinkering.neo.client.extensions.common;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * How a fluid type looks on the client, as NeoForge's IClientFluidTypeExtensions: its textures and tint in tanks, the
 * world and items, what is drawn over the screen when the camera is in it, and its fog. Registered per type with
 * {@link RegisterClientExtensionsEvent}. Fluids with no registered extension (the game's own and other mods') read
 * their textures and tint from the game's baked fluid model, so tanks show them as the world does.
 * <p>
 * Fog differs from NeoForge because 26.3's fog has no shape and no render-system calls: {@link #modifyFogRender} edits
 * the frame's {@link FogData} instead.
 */
public interface IClientFluidTypeExtensions {
  /** Extension that changes nothing, for the empty fluid */
  IClientFluidTypeExtensions DEFAULT = new IClientFluidTypeExtensions() {};

  /** Gets the extension for a fluid type, or {@link #DEFAULT} if none is registered */
  static IClientFluidTypeExtensions of(FluidType type) {
    return RegisterClientExtensionsEvent.get(type);
  }

  /** Gets the extension for a fluid: its type's registered one, or one reading the game's fluid model */
  static IClientFluidTypeExtensions of(Fluid fluid) {
    return RegisterClientExtensionsEvent.get(fluid);
  }

  /** Gets the extension for a fluid state */
  static IClientFluidTypeExtensions of(FluidState state) {
    return of(state.getType());
  }

  /* Basic properties */

  /** Tint color for the fluid in ARGB, white for no tint */
  default int getTintColor() {
    return 0xFFFFFFFF;
  }

  /** Still texture on the block atlas */
  @Nullable
  default Identifier getStillTexture() {
    return null;
  }

  /** Flowing texture on the block atlas */
  @Nullable
  default Identifier getFlowingTexture() {
    return null;
  }

  /** Texture drawn on the sides of the fluid next to glass and other see-through blocks, if any */
  @Nullable
  default Identifier getOverlayTexture() {
    return null;
  }

  /* Camera */

  /** Full texture path drawn over the screen when the camera is in this fluid, if any */
  @Nullable
  default Identifier getRenderOverlayTexture(Minecraft mc) {
    return null;
  }

  /**
   * Draws the camera overlay. Called while the camera is in this fluid in first person, after the game's own screen
   * effects; by default draws {@link #getRenderOverlayTexture(Minecraft)} the way water draws its overlay.
   */
  default void renderOverlay(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector) {
    Identifier texture = getRenderOverlayTexture(mc);
    if (texture != null) {
      ClientFluidHooks.submitCameraOverlay(mc, poseStack, collector, texture, 0.1f, -1);
    }
  }

  /**
   * Changes the fog color while the camera is in this fluid.
   * @param fluidFogColor  Color so far, red, green and blue from 0 to 1; may be changed and returned
   */
  default Vector3f modifyFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector3f fluidFogColor) {
    return fluidFogColor;
  }

  /**
   * Changes the fog distances while the camera is in this fluid.
   * @param fog             This frame's fog, set up as for open air; change its start and end distances
   * @param renderDistance  Render distance in blocks
   */
  default void modifyFogRender(Camera camera, FogData fog, float renderDistance, float partialTick) {}

  /* Level */

  /** Still texture of the fluid at a place in the world. {@code getter} may be null when asked for the fluid as a whole. */
  @Nullable
  default Identifier getStillTexture(FluidState state, @Nullable BlockAndTintGetter getter, BlockPos pos) {
    return getStillTexture();
  }

  /** Flowing texture of the fluid at a place in the world. {@code getter} may be null when asked for the fluid as a whole. */
  @Nullable
  default Identifier getFlowingTexture(FluidState state, @Nullable BlockAndTintGetter getter, BlockPos pos) {
    return getFlowingTexture();
  }

  /** Overlay texture of the fluid at a place in the world. {@code getter} may be null when asked for the fluid as a whole. */
  @Nullable
  default Identifier getOverlayTexture(FluidState state, @Nullable BlockAndTintGetter getter, BlockPos pos) {
    return getOverlayTexture();
  }

  /** Tint of the fluid at a place in the world */
  default int getTintColor(FluidState state, BlockAndTintGetter getter, BlockPos pos) {
    return getTintColor();
  }

  /* Stack */

  /** Tint of a fluid stack */
  default int getTintColor(FluidStack stack) {
    return getTintColor();
  }

  /** Still texture of a fluid stack */
  @Nullable
  default Identifier getStillTexture(FluidStack stack) {
    return getStillTexture();
  }

  /** Flowing texture of a fluid stack */
  @Nullable
  default Identifier getFlowingTexture(FluidStack stack) {
    return getFlowingTexture();
  }

  /** Overlay texture of a fluid stack */
  @Nullable
  default Identifier getOverlayTexture(FluidStack stack) {
    return getOverlayTexture();
  }
}
