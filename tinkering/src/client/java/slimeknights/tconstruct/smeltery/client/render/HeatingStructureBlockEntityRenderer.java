package slimeknights.tconstruct.smeltery.client.render;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import slimeknights.mantle.client.render.RenderItem;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.TinkerItemDisplays;
import slimeknights.tconstruct.library.client.TinkerRenderTypes;
import slimeknights.tconstruct.smeltery.block.controller.ControllerBlock;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.module.MeltingModuleInventory;
import slimeknights.tconstruct.smeltery.block.entity.multiblock.HeatingStructureMultiblock.StructureData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public class HeatingStructureBlockEntityRenderer implements BlockEntityRenderer<HeatingStructureBlockEntity, HeatingStructureBlockEntityRenderer.State> {
  private static final float ITEM_SCALE = 15f/16f;
  /** Width of the lines round the block that stops the structure from forming */
  private static final float ERROR_LINE_WIDTH = 2.5f;
  /** Quads counted for an item drawn by a special renderer, as those cost more than their quads */
  private static final int SPECIAL_ITEM_QUADS = 100;

  private final ItemModelResolver itemModelResolver;

  public HeatingStructureBlockEntityRenderer(Context context) {
    this.itemModelResolver = context.itemModelResolver();
  }

  /** An item melting inside the structure */
  public record MeltingItem(ItemStackRenderState item, float x, float y, float z, int light) {}

  /** What is drawn for one smeltery or foundry */
  public static class State extends BlockEntityRenderState {
    /** Block in the way of the structure, relative to the controller. Null to draw no outline. */
    @Nullable
    public BlockPos error;
    /** True draws the outline through walls */
    public boolean highlightError;
    /** True if the outline is for a structure that formed and could be larger */
    public boolean structureValid;
    /** Corner of the inside of the structure, relative to the controller. Null if there is no structure. */
    @Nullable
    public BlockPos min;
    /** Size of the inside of the structure, less one */
    public BlockPos size = BlockPos.ZERO;
    /** Fluids in the tank, bottom first */
    public List<FluidStack> fluids = List.of();
    /** Size of the tank */
    public int capacity;
    /** Light the fluids are drawn with */
    public int fluidLight;
    /** Way the controller faces */
    public Direction facing = Direction.NORTH;
    /** Items melting inside */
    public List<MeltingItem> items = List.of();
  }

  @Override
  public State createRenderState() {
    return new State();
  }

  @Override
  public void extractRenderState(HeatingStructureBlockEntity smeltery, State state, float partialTicks, Vec3 cameraPosition, @Nullable ModelFeatureRenderer.CrumblingOverlay breakProgress) {
    BlockEntityRenderer.super.extractRenderState(smeltery, state, partialTicks, cameraPosition, breakProgress);
    state.error = null;
    state.min = null;
    state.fluids = List.of();
    state.items = List.of();
    Level world = smeltery.getLevel();
    if (world == null) return;
    BlockState blockState = smeltery.getBlockState();
    StructureData structure = smeltery.getStructure();
    boolean structureValid = blockState.getValue(ControllerBlock.IN_STRUCTURE) && structure != null;
    BlockPos pos = smeltery.getBlockPos();

    // erroring block, done whether in the structure or not
    BlockPos errorPos = smeltery.getErrorPos();
    Minecraft minecraft = Minecraft.getInstance();
    if (errorPos != null && minecraft.player != null) {
      // either we must be holding the book, or the structure must be erroring and it be within 10 seconds of last update
      boolean highlightError = smeltery.isHighlightError();
      if ((!structureValid && highlightError) || smeltery.showDebugBlockBorder(minecraft.player)) {
        // distance check, 512 is the squared length of the diagonal of a max size structure
        BlockPos playerPos = minecraft.player.blockPosition();
        int dx = playerPos.getX() - pos.getX();
        int dz = playerPos.getZ() - pos.getZ();
        if ((dx * dx + dz * dz) < 512) {
          state.error = errorPos.subtract(pos);
          state.highlightError = highlightError;
          state.structureValid = structureValid;
        }
      }
    }

    // if no structure, nothing else to do
    if (!structureValid) {
      return;
    }

    // relevant positions
    BlockPos minPos = structure.getMinInside();
    BlockPos maxPos = structure.getMaxInside();
    state.min = minPos.subtract(pos);
    state.size = maxPos.subtract(minPos);
    state.facing = blockState.getValue(ControllerBlock.FACING);

    // tank fluids, use minPos for brightness
    List<FluidStack> tankFluids = smeltery.getTank().getFluids();
    if (!tankFluids.isEmpty()) {
      List<FluidStack> fluids = new ArrayList<>(tankFluids.size());
      for (FluidStack fluid : tankFluids) {
        fluids.add(fluid.copy());
      }
      state.fluids = fluids;
    }
    state.capacity = smeltery.getTank().getCapacity();
    state.fluidLight = LightCoordsUtil.getLightCoords(world, minPos);

    // items
    int max = Config.CLIENT.maxSmelteryItemQuads.get();
    if (max == 0) {
      return;
    }
    int xd = 1 + maxPos.getX() - minPos.getX();
    int zd = 1 + maxPos.getZ() - minPos.getZ();
    int layer = xd * zd;
    MeltingModuleInventory inventory = smeltery.getMeltingInventory();
    List<MeltingItem> items = new ArrayList<>();
    int seed = (int) pos.asLong();
    int quadsRendered = 0;
    for (int i = 0; i < inventory.getSlots(); i++) {
      ItemStack stack = inventory.getStackInSlot(i);
      if (!stack.isEmpty()) {
        // calculate position inside the smeltery from slot index
        int height = i / layer;
        int layerIndex = i % layer;
        int offsetX = layerIndex % xd;
        int offsetZ = layerIndex / xd;
        BlockPos itemPos = minPos.offset(offsetX, height, offsetZ);

        ItemStackRenderState item = new ItemStackRenderState();
        int itemSeed = seed + i;
        RenderItem.readSmall(true, () -> itemModelResolver.updateForTopItem(item, stack, TinkerItemDisplays.MELTER, world, null, itemSeed));
        items.add(new MeltingItem(item, offsetX + 0.5f, height + 0.5f, offsetZ + 0.5f, LightCoordsUtil.getLightCoords(world, itemPos)));

        // done as quads rather than items as its not that expensive to draw blocks, items are the problem
        if (max != -1) {
          for (int l = 0; l < item.activeLayerCount; l++) {
            ItemStackRenderState.LayerRenderState layerState = item.layers[l];
            // special renderers have no quads, lets pretend its 100 as they are more expensive
            quadsRendered += layerState.specialRenderer != null ? SPECIAL_ITEM_QUADS : layerState.quads.all().size();
          }
          if (quadsRendered > max) {
            break;
          }
        }
      }
    }
    state.items = items;
  }

  @Override
  public void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
    // render erroring block, done whether in the structure or not
    BlockPos error = state.error;
    if (error != null) {
      matrices.pushPose();
      matrices.translate(error.getX(), error.getY(), error.getZ());
      // color will be yellow if the structure is valid (expanding), red if invalid
      collector.submitShapeOutline(matrices, Shapes.block(), state.highlightError ? TinkerRenderTypes.ERROR_BLOCK : RenderTypes.lines(),
                                   ARGB.colorFromFloat(0.5f, 1f, state.structureValid ? 1f : 0f, 0f), ERROR_LINE_WIDTH, true);
      matrices.popPose();
    }

    // if no structure, nothing else to do
    BlockPos min = state.min;
    if (min == null) {
      return;
    }

    // offset to make rendering min pos relative
    matrices.pushPose();
    matrices.translate(min.getX(), min.getY(), min.getZ());
    // render tank fluids
    SmelteryTankRenderer.renderFluids(matrices, collector, state.fluids, state.capacity, BlockPos.ZERO, state.size, state.fluidLight);

    // render items
    float itemRotation = -90.0F * (float)state.facing.get2DDataValue();
    for (MeltingItem melting : state.items) {
      // offset to the slot position in the structure, scale, and rotate the item
      matrices.pushPose();
      matrices.translate(melting.x(), melting.y(), melting.z());
      matrices.rotateDegrees(Axis.YP, itemRotation);
      matrices.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
      melting.item().submit(matrices, collector, melting.light(), OverlayTexture.NO_OVERLAY, 0);
      matrices.popPose();
    }
    matrices.popPose();
  }

  /** The pool and the items lie outside the controller's own block */
  @Override
  public boolean shouldRenderOffScreen() {
    return true;
  }
}
