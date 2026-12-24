package slimeknights.tconstruct.smeltery.client.render;

import com.jaymostinkering.neo.fluids.FluidStack;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.mantle.client.render.FluidModel;
import slimeknights.mantle.client.render.RenderItem;

import java.util.List;

/** What the tank renderers draw for one block: its fluid, and the items shown on it if it has any */
public class TankRenderState extends BlockEntityRenderState {
  /** Block state, for its facing */
  public BlockState state = Blocks.AIR.defaultBlockState();
  /** Where the fluid is drawn, empty to draw none */
  public FluidModel fluids = FluidModel.EMPTY;
  /** Fluid in the tank */
  public FluidStack fluid = FluidStack.EMPTY;
  /** Size of the tank */
  public int capacity;
  /** Amount the drawn level lags behind the real one */
  public float offset;
  /** Display settings of each item */
  public List<RenderItem> renderItems = List.of();
  /** Each item as drawn */
  public List<ItemStackRenderState> items = List.of();
}
