package slimeknights.tconstruct.smeltery.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.smeltery.block.entity.tank.ProxyItemTank;
import slimeknights.tconstruct.smeltery.block.entity.ProxyTankBlockEntity;

import javax.annotation.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Renderer for {@link ProxyTankBlockEntity}. Unlike {@link TankInventoryBlockEntityRenderer}, does not use a {@link slimeknights.tconstruct.library.fluid.FluidTankAnimated} */
public class ProxyTankBlockEntityRenderer implements BlockEntityRenderer<ProxyTankBlockEntity, TankRenderState> {
  private final ItemModelResolver itemModelResolver;

  public ProxyTankBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    this.itemModelResolver = context.itemModelResolver();
  }

  @Override
  public TankRenderState createRenderState() {
    return new TankRenderState();
  }

  @Override
  public void extractRenderState(ProxyTankBlockEntity proxyTank, TankRenderState state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(proxyTank, state, partialTicks, cameraPosition, breakProgress);
    state.state = proxyTank.getBlockState();
    state.fluids = Config.CLIENT.tankFluidModel.get() ? FluidModel.EMPTY : FluidModel.getModel(state.state);
    ProxyItemTank<?> itemTank = proxyTank.getItemTank();
    state.fluid = itemTank.getFluidInTank(0).copy();
    state.capacity = itemTank.getTankCapacity(0);
    state.offset = 0;
    TankInventoryBlockEntityRenderer.extractItems(itemModelResolver, state, proxyTank.getLevel(), (int) proxyTank.getBlockPos().asLong(), itemTank::getStackInSlot);
  }

  @Override
  public void submit(TankRenderState state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    TankInventoryBlockEntityRenderer.submit(state, matrices, collector, state.state.getValue(HORIZONTAL_FACING));
  }
}
