package slimeknights.tconstruct.smeltery.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.RenderItem;
import slimeknights.mantle.client.render.RenderingHelper;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.client.RenderUtils;
import slimeknights.tconstruct.smeltery.block.entity.ITankBlockEntity.ITankInventoryBlockEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/** Renderer for {@link ITankInventoryBlockEntity} with an inventory */
public class TankInventoryBlockEntityRenderer<T extends BlockEntity & ITankInventoryBlockEntity> implements BlockEntityRenderer<T, TankRenderState> {
  private final ItemModelResolver itemModelResolver;
  private final EnumProperty<Direction> directionProperty;

  public TankInventoryBlockEntityRenderer(BlockEntityRendererProvider.Context context, EnumProperty<Direction> directionProperty) {
    this.itemModelResolver = context.itemModelResolver();
    this.directionProperty = directionProperty;
  }

  @Override
  public TankRenderState createRenderState() {
    return new TankRenderState();
  }

  @Override
  public void extractRenderState(T melter, TankRenderState state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(melter, state, partialTicks, cameraPosition, breakProgress);
    state.state = melter.getBlockState();
    state.fluids = Config.CLIENT.tankFluidModel.get() ? FluidModel.EMPTY : FluidModel.getModel(state.state);
    TankBlockEntityRenderer.extractTank(melter.getTank(), state, partialTicks);
    // TODO: can we show count somehow?
    extractItems(itemModelResolver, state, melter.getLevel(), (int) melter.getBlockPos().asLong(), slot -> melter.getItemHandler().getStackInSlot(slot));
  }

  /** Reads the items shown on the block into the render state */
  static void extractItems(ItemModelResolver resolver, TankRenderState state, @Nullable Level level, int seed, IntFunction<ItemStack> stacks) {
    List<RenderItem> renderItems = RenderItem.REGISTRY.get(state.state, List.of());
    state.renderItems = renderItems;
    if (renderItems.isEmpty()) {
      state.items = List.of();
      return;
    }
    List<ItemStackRenderState> items = new ArrayList<>(renderItems.size());
    for (int i = 0; i < renderItems.size(); i++) {
      ItemStackRenderState item = new ItemStackRenderState();
      RenderingHelper.extractItem(resolver, item, stacks.apply(i), renderItems.get(i), level, seed + i);
      items.add(item);
    }
    state.items = items;
  }

  @Override
  public void submit(TankRenderState state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    submit(state, matrices, collector, state.state.getValue(directionProperty));
  }

  /** Draws the fluid and the items, turned to face the given way */
  static void submit(TankRenderState state, PoseStack matrices, SubmitNodeCollector collector, Direction facing) {
    if (!state.fluids.isEmpty() || !state.items.isEmpty()) {
      // rotate the matrix
      boolean isRotated = RenderingHelper.applyRotation(matrices, facing);

      // render fluids
      if (!state.fluids.isEmpty()) {
        RenderUtils.renderFluidTank(matrices, collector, state.fluids, state.fluid, state.capacity, state.offset, state.lightCoords, true);
      }

      // render items
      for (int i = 0; i < state.items.size(); i++) {
        RenderingHelper.renderItem(matrices, collector, state.items.get(i), state.renderItems.get(i), state.lightCoords);
      }

      // pop back rotation
      if (isRotated) {
        matrices.popPose();
      }
    }
  }
}
