package slimeknights.mantle.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.level.Level;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.function.BiConsumer;

/** Utilizes for rendering, used by Mantle mods. */
public class RenderingHelper {
  private RenderingHelper() {}

  /* Rotation */

  /**
   * Applies horizontal rotation to the given TESR
   * @param matrices  Matrix stack
   * @param state     Block state, checked for {@link BlockStateProperties#HORIZONTAL_FACING}
   * @return  True if rotation was applied. Caller is expected to call {@link PoseStack#popPose()} if true
   */
  public static boolean applyRotation(PoseStack matrices, BlockState state) {
    if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
      return applyRotation(matrices, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
    }
    return false;
  }

  /**
   * Applies horizontal rotation to the given TESR
   * @param matrices  Matrix stack
   * @param facing    Direction of rotation
   * @return  True if rotation was applied. Caller is expected to call {@link PoseStack#popPose()} if true
   */
  public static boolean applyRotation(PoseStack matrices, Direction facing) {
    // south has a facing of 0, no rotation needed
    if (facing.getAxis().isHorizontal() && facing != Direction.SOUTH) {
      matrices.pushPose();
      matrices.translate(0.5, 0, 0.5);
      matrices.rotateDegrees(Axis.YP, -90f * (facing.get2DDataValue()));
      matrices.translate(-0.5, 0, -0.5);
      return true;
    }
    return false;
  }


  /* Items */

  /**
   * Reads an item for a block entity renderer's render state, leaving it empty when the render item hides it
   * @param resolver    Item model resolver from the renderer's context
   * @param output      Render state to fill
   * @param item        Item to render
   * @param renderItem  Render item for render information
   * @param level       Level the block entity is in
   * @param seed        Seed for random item models
   */
  public static void extractItem(ItemModelResolver resolver, ItemStackRenderState output, ItemStack item, RenderItem renderItem, @Nullable Level level, int seed) {
    if (renderItem.isHidden() || item.isEmpty()) {
      output.clear();
    } else {
      RenderItem.readSmall(renderItem.isSmallTools(), () -> resolver.updateForTopItem(output, item, renderItem.getTransform(), level, null, seed));
    }
  }

  /**
   * Renders a single item in a block entity renderer
   * @param matrices    Matrix stack instance
   * @param collector   Submit collector
   * @param item        Item to render, read with {@link #extractItem}
   * @param renderItem  Render item for render information
   * @param light       Model light
   */
  public static void renderItem(PoseStack matrices, SubmitNodeCollector collector, ItemStackRenderState item, RenderItem renderItem, int light) {
    renderItem(matrices, item, renderItem, (stack, state) -> state.submit(stack, collector, light, OverlayTexture.NO_OVERLAY, 0));
  }

  /**
   * Places a single item in a block entity renderer and hands it to the given drawer, for items drawn another way
   * than {@link ItemStackRenderState#submit}
   * @param matrices    Matrix stack instance
   * @param item        Item to render, read with {@link #extractItem}
   * @param renderItem  Render item for render information
   * @param drawer      Draws the item at the placed matrix
   */
  public static void renderItem(PoseStack matrices, ItemStackRenderState item, RenderItem renderItem, BiConsumer<PoseStack, ItemStackRenderState> drawer) {
    // if the item says skip, skip
    if (renderItem.isHidden()) return;
    // if no stack, skip
    if (item.isEmpty()) return;

    // start rendering
    matrices.pushPose();
    Vector3f center = renderItem.getCenterScaled();
    matrices.translate(center.x(), center.y(), center.z());

    // scale
    float scale = renderItem.getSizeScaled();
    matrices.scale(scale, scale, scale);

    // rotate X, then Y
    float x = renderItem.getX();
    if (x != 0) {
      matrices.rotateDegrees(Axis.XP, x);
    }
    float y = renderItem.getY();
    if (y != 0) {
      matrices.rotateDegrees(Axis.YP, y);
    }

    // render the actual item
    drawer.accept(matrices, item);
    matrices.popPose();
  }

  /** @deprecated use {@link FluidRenderer#renderFaucetFluids(LevelAccessor, BlockPos, Direction, PoseStack, VertexConsumer, TextureAtlasSprite, TextureAtlasSprite, int, int)} */
  @Deprecated(forRemoval = true)
  public static void renderFaucetFluids(LevelAccessor world, BlockPos pos, Direction direction, PoseStack matrices, VertexConsumer buffer, TextureAtlasSprite still, TextureAtlasSprite flowing, int color, int light) {
    FluidRenderer.renderFaucetFluids(world, pos, direction, matrices, buffer, still, flowing, color, light);
  }
}
