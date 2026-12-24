package slimeknights.tconstruct.library.events;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymostinkering.neo.bus.Event;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.common.util.TriState;
import slimeknights.tconstruct.library.modifiers.hook.interaction.InteractionSource;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;

@AllArgsConstructor
@Getter
public abstract class TinkerToolEvent extends Event {
  private final ItemStack stack;
  private final ToolStackView tool;
  public TinkerToolEvent(ItemStack stack) {
    this.stack = stack;
    this.tool = ToolStack.from(stack);
  }

  /**
   * Event fired when a kama tries to harvest a crop.
   * Set result to {@link TriState#TRUE} if you handled the harvest yourself.
   * Set the result to {@link TriState#FALSE} if the block cannot be harvested.
   */
  @Getter
  public static class ToolHarvestEvent extends TinkerToolEvent {
    /** Item context, note this is the original context, so some information (such as position) may not be accurate */
    private final UseOnContext context;
    private final ServerLevel world;
    private final BlockState state;
    private final BlockPos pos;
    private final InteractionSource source;
    /**
     * Result of the event. Set as follows:
     * <ul>
     *   <li>{@link TriState#TRUE} if you handled the harvest yourself and wish for the tool to proceed as successful.</li>
     *   <li>{@link TriState#FALSE} to prevent default harvesting.</li>
     *   <li>{@link TriState#DEFAULT} to allow standard harvesting to proceed.</li>
     * </ul>
     */
    @Setter
    private TriState allowHarvest = TriState.DEFAULT;

    public ToolHarvestEvent(ToolStackView tool, UseOnContext context, ServerLevel world, BlockState state, BlockPos pos, InteractionSource source) {
      super(getItem(context, source), tool);
      this.context = context;
      this.world = world;
      this.state = state;
      this.pos = pos;
      this.source = source;
    }

    /** Gets the item for the event */
    private static ItemStack getItem(UseOnContext context, InteractionSource source) {
      Player player = context.getPlayer();
      if (player != null) {
        return player.getItemBySlot(source.getSlot(context.getHand()));
      }
      return context.getItemInHand();
    }

    /** Gets the item for the event */
    private static ItemStack getItem(UseOnContext context, EquipmentSlot slotType) {
      Player player = context.getPlayer();
      if (player != null) {
        return player.getItemBySlot(slotType);
      }
      return context.getItemInHand();
    }

    @Nullable
    public Player getPlayer() {
      return context.getPlayer();
    }

    /** Fires this event and posts the result */
    public TriState fire() {
      return NeoForge.EVENT_BUS.post(this).getAllowHarvest();
    }
  }

  /**
   * Event fired when a kama or scythe tries to shear an entity
   */
  @Getter
  public static class ToolShearEvent extends TinkerToolEvent {
    private final Level world;
    private final Player player;
    private final Entity target;
    /**
     * Determines if shearing is allowed.
     * <ul>
     *   <li>{@link TriState#TRUE} means you performed shearing in the event and the tool should take damage and trigger any events.</li>
     *   <li>{@link TriState#FALSE} means shearing is prevented. The tool will act like the entity is not shearable.</li>
     *   <li>{@link TriState#DEFAULT} will run the default logic with Neo's interface.</li>
     * </ul>
     */
    @Setter
    private TriState canShear = TriState.DEFAULT;
    public ToolShearEvent(ItemStack stack, ToolStackView tool, Level world, Player player, Entity target) {
      super(stack, tool);
      this.world = world;
      this.player = player;
      this.target = target;
    }

    /** Fires this event and posts the result */
    public TriState fire() {
      return NeoForge.EVENT_BUS.post(this).getCanShear();
    }
  }
}
