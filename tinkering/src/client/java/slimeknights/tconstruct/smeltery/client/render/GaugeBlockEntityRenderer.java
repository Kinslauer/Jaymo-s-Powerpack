package slimeknights.tconstruct.smeltery.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import slimeknights.mantle.client.render.FluidCuboid;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.FluidRenderer;
import slimeknights.tconstruct.smeltery.block.entity.GaugeBlockEntity;

import java.util.List;

/** Renderer for the obsidian gauge block */
public class GaugeBlockEntityRenderer implements BlockEntityRenderer<GaugeBlockEntity> {
  @SuppressWarnings("unused")  // lambda parameter
  public GaugeBlockEntityRenderer(Context context) {}

  @Override
  public void render(GaugeBlockEntity tile, float pPartialTick, PoseStack matrices, MultiBufferSource buffer, int light, int pPackedOverlay) {
    List<FluidCuboid> fluids = FluidModel.getFluids(tile.getBlockState());
    if (!fluids.isEmpty()) {
      IFluidHandler tank = tile.getTank();
      if (tank.getTanks() > 0) {
        FluidStack fluid = tank.getFluidInTank(0);
        if (!fluids.isEmpty()) {
          FluidRenderer.renderCuboids(matrices, buffer.getBuffer(FluidRenderer.getRenderType(fluid.getFluid())), fluids, fluid, light);
        }
      }
    }
  }
}
