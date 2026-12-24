package slimeknights.mantle.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Block entity renderer that renders 1 or more items using {@link RenderItem}. The items are read into a render state
 * while the world is extracted and drawn from it when submitted.
 */
@SuppressWarnings("unused")  // API
public class InventoryBlockEntityRenderer<T extends BlockEntity & Container> implements BlockEntityRenderer<T, InventoryBlockEntityRenderer.State> {
  private final ItemModelResolver itemModelResolver;

  public InventoryBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    this.itemModelResolver = context.itemModelResolver();
  }

  /** What is drawn for one block entity */
  public static class State extends BlockEntityRenderState {
    /** Block state, for its facing */
    public BlockState state;
    /** Display settings of each item */
    public List<RenderItem> renderItems = List.of();
    /** Each item as drawn */
    public List<ItemStackRenderState> items = List.of();
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(T inventory, State state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(inventory, state, partialTicks, cameraPosition, breakProgress);
    state.state = inventory.getBlockState();
    // first, find the model for item display locations
    List<RenderItem> renderItems = inventory.isEmpty() ? List.of() : RenderItem.REGISTRY.get(state.state, List.of());
    state.renderItems = renderItems;
    if (renderItems.isEmpty()) {
      state.items = List.of();
      return;
    }
    int seed = (int) inventory.getBlockPos().asLong();
    List<ItemStackRenderState> items = new ArrayList<>(renderItems.size());
    for (int i = 0; i < renderItems.size(); i++) {
      ItemStackRenderState item = new ItemStackRenderState();
      RenderingHelper.extractItem(itemModelResolver, item, i < inventory.getContainerSize() ? inventory.getItem(i) : net.minecraft.world.item.ItemStack.EMPTY, renderItems.get(i), inventory.getLevel(), seed + i);
      items.add(item);
    }
    state.items = items;
  }

  @Override
  public void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    if (state.items.isEmpty()) return;

    // if the block is rotatable, rotate item display
    boolean isRotated = RenderingHelper.applyRotation(matrices, state.state);

    // render items
    for (int i = 0; i < state.items.size(); i++) {
      RenderingHelper.renderItem(matrices, collector, state.items.get(i), state.renderItems.get(i), state.lightCoords);
    }

    // pop back rotation
    if (isRotated) {
      matrices.popPose();
    }
  }

  /** Items can stick out of the block, so it is drawn whenever it is in range */
  @Override
  public boolean shouldRenderOffScreen() {
    return true;
  }
}
