package com.jaymostinkering.neo.client.extensions.common;

import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import slimeknights.mantle.Mantle;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Carries {@link IClientFluidTypeExtensions} into 26.3's own fluid drawing, which NeoForge does with hooks of its own:
 * <ul>
 *   <li>the world draws each fluid with a registered extension from a fluid model built from its textures and tint
 *   ({@link #refreshWorldModels()}, run on every resource reload before models are baked);</li>
 *   <li>its camera overlay is drawn after the game's screen effects (ScreenEffectRendererMixin);</li>
 *   <li>its fog comes from a fog environment ahead of the game's own.</li>
 * </ul>
 */
public final class ClientFluidHooks {
  private ClientFluidHooks() {}

  /** Fluids always drawn in the translucent layer, whatever their textures */
  private static final Set<Fluid> TRANSLUCENT = Collections.newSetFromMap(new IdentityHashMap<>());

  /** Makes the world draw a fluid in the translucent layer, as NeoForge's ItemBlockRenderTypes.setRenderLayer */
  public static synchronized void setTranslucent(Fluid fluid) {
    TRANSLUCENT.add(fluid);
  }

  /** Called once at client start-up */
  public static void init() {
    FogRenderer.FOG_ENVIRONMENTS.addFirst(new FluidFogEnvironment());
  }

  /**
   * Gives the world a fluid model for every fluid whose type has a registered extension, from the extension's current
   * textures and tint. Run during each resource reload once fluid textures are read and before the game bakes models.
   */
  public static synchronized void refreshWorldModels() {
    int count = 0;
    for (Fluid fluid : BuiltInRegistries.FLUID) {
      if (fluid == Fluids.EMPTY) {
        continue;
      }
      IClientFluidTypeExtensions extension = RegisterClientExtensionsEvent.registered(FluidType.of(fluid));
      if (extension == null) {
        continue;
      }
      FluidState state = fluid.defaultFluidState();
      try {
        Identifier still = extension.getStillTexture(state, null, BlockPos.ZERO);
        Identifier flowing = extension.getFlowingTexture(state, null, BlockPos.ZERO);
        if (still == null || flowing == null) {
          continue;
        }
        Identifier overlay = extension.getOverlayTexture(state, null, BlockPos.ZERO);
        boolean translucent = TRANSLUCENT.contains(fluid);
        FluidRenderingRegistry.register(fluid, new FluidModel.Unbaked(
          new Material(still, translucent), new Material(flowing, translucent),
          overlay == null ? null : new Material(overlay, translucent), new ExtensionTint(extension)));
        count++;
      } catch (RuntimeException e) {
        Mantle.logger.error("Failed to set up world rendering for fluid {}", BuiltInRegistries.FLUID.getKey(fluid), e);
      }
    }
    Mantle.logger.debug("Set up world rendering for {} fluids", count);
  }

  /** Tint of a fluid in the world from its extension */
  private record ExtensionTint(IClientFluidTypeExtensions extension) implements BlockTintSource {
    @Override
    public int color(BlockState state) {
      return extension.getTintColor();
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
      return extension.getTintColor(state.getFluidState(), level, pos);
    }
  }

  /** Gets the fluid the camera's eye is in, or the empty fluid */
  public static FluidState fluidAtCamera(Camera camera, Level level) {
    BlockPos pos = camera.blockPosition();
    FluidState state = level.getFluidState(pos);
    if (!state.isEmpty() && camera.position().y < pos.getY() + state.getHeightForCamera(level, pos)) {
      return state;
    }
    return Fluids.EMPTY.defaultFluidState();
  }

  /** Gets the extension of the fluid the camera is in, if that fluid's type registered one */
  @Nullable
  public static IClientFluidTypeExtensions extensionAtCamera(Camera camera, Level level) {
    FluidState state = fluidAtCamera(camera, level);
    return state.isEmpty() ? null : RegisterClientExtensionsEvent.registered(FluidType.of(state.getType()));
  }

  /** Gets the extension of the fluid at the player's eyes, if that fluid's type registered one */
  @Nullable
  public static IClientFluidTypeExtensions extensionAtEyes(Player player) {
    Level level = player.level();
    BlockPos pos = BlockPos.containing(player.getEyePosition());
    FluidState state = level.getFluidState(pos);
    if (state.isEmpty() || player.getEyeY() >= pos.getY() + state.getHeight(level, pos)) {
      return null;
    }
    return RegisterClientExtensionsEvent.registered(FluidType.of(state.getType()));
  }

  /**
   * Draws a texture over the screen the way water draws its overlay, drifting as the player turns.
   * @param opacity  Opacity from 0 to 1
   * @param color    ARGB tint, -1 for none; its alpha scales the opacity
   */
  public static void submitCameraOverlay(Minecraft minecraft, PoseStack poseStack, SubmitNodeCollector collector, Identifier texture, float opacity, int color) {
    Player player = minecraft.player;
    if (player == null) {
      return;
    }
    Level level = player.level();
    float brightness = Lightmap.getBrightness(level.dimensionType(), level.getMaxLocalRawBrightness(BlockPos.containing(player.getEyePosition())));
    int tint;
    if (color != -1) {
      tint = ARGB.colorFromFloat(opacity * ARGB.alpha(color) / 255f, brightness * ARGB.red(color) / 255f, brightness * ARGB.green(color) / 255f, brightness * ARGB.blue(color) / 255f);
    } else {
      tint = ARGB.colorFromFloat(opacity, brightness, brightness, brightness);
    }
    float u = -player.getYRot() / 64;
    float v = player.getXRot() / 64;
    collector.submitCustomGeometry(poseStack, RenderTypes.blockScreenEffect(texture), (pose, builder) -> {
      Matrix4f matrix = pose.pose();
      vertex(builder, matrix, -1, -1, u + 4, v + 4, tint);
      vertex(builder, matrix,  1, -1, u,     v + 4, tint);
      vertex(builder, matrix,  1,  1, u,     v,     tint);
      vertex(builder, matrix, -1,  1, u + 4, v,     tint);
    });
  }

  private static void vertex(VertexConsumer builder, Matrix4f matrix, float x, float y, float u, float v, int color) {
    builder.addVertex(matrix, x, y, -0.5f).setUv(u, v).setColor(color);
  }

  /** Fog while the camera is in a fluid whose type registered an extension: open-air fog, then the extension's changes */
  private static class FluidFogEnvironment extends FogEnvironment {
    private final AtmosphericFogEnvironment atmosphere = new AtmosphericFogEnvironment();
    private final Vector3f color = new Vector3f();

    @Nullable
    private static IClientFluidTypeExtensions current() {
      Minecraft minecraft = Minecraft.getInstance();
      ClientLevel level = minecraft.level;
      if (level == null) {
        return null;
      }
      return extensionAtCamera(minecraft.gameRenderer.mainCamera(), level);
    }

    @Override
    public boolean isApplicable(@Nullable FogType fogType, Entity entity) {
      // the game's water, lava and powder snow keep their own fog
      return (fogType == null || fogType == FogType.ATMOSPHERIC || fogType == FogType.NONE) && current() != null;
    }

    @Override
    public Vector3fc getBaseColor(ClientLevel level, Camera camera, int renderDistance, float partialTicks) {
      color.set(atmosphere.getBaseColor(level, camera, renderDistance, partialTicks));
      IClientFluidTypeExtensions extension = current();
      if (extension == null) {
        return color;
      }
      return extension.modifyFogColor(camera, partialTicks, level, renderDistance, 0, color);
    }

    @Override
    public void setupFog(FogData fog, Camera camera, ClientLevel level, float renderDistance, DeltaTracker deltaTracker) {
      atmosphere.setupFog(fog, camera, level, renderDistance, deltaTracker);
      IClientFluidTypeExtensions extension = current();
      if (extension != null) {
        extension.modifyFogRender(camera, fog, renderDistance, deltaTracker.getGameTimeDeltaPartialTick(false));
      }
    }
  }
}
