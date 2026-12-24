package slimeknights.tconstruct.library.utils;

import lombok.Getter;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import com.jaymostinkering.neo.bus.EventPriority;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import com.jaymostinkering.neo.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action;
import com.jaymostinkering.neo.event.level.BlockDropsEvent;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.tconstruct.library.TinkerData;

/**
 * Logic to keep track of the side of the block that was last hit
 */
public class BlockSideHitListener {
  @Getter
  private static Direction clientSideHit = Direction.UP;
  private static boolean init = false;

  /** @apiNote Internal method to initialize the listener. */
  @Internal
  public static void init() {
    if (init) {
      return;
    }
    init = true;
    NeoForge.EVENT_BUS.addListener(LeftClickBlock.class, BlockSideHitListener::onLeftClickBlock);
    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BlockDropsEvent.class, BlockSideHitListener::breakBlock);
  }

  /** Called when the player left-clicks a block to store the face */
  private static void onLeftClickBlock(LeftClickBlock event) {
    if (event.getAction() == Action.START) {
      Direction face = event.getFace();
      if (face != null) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
          clientSideHit = face;
        } else {
          player.setData(TinkerData.LAST_HIT_FACE, face);
        }
      }
    }
  }

  /** Called on block break to store the last break XP */
  private static void breakBlock(BlockDropsEvent event) {
    Entity entity = event.getBreaker();
    if (entity != null) {
      entity.setData(TinkerData.LAST_BLOCK_XP, event.getDroppedExperience());
    }
  }

  /**
   * Gets the side this player last hit, should return correct values in most modifier hooks related to block breaking
   * @param player  Player
   * @return  Side last hit
   */
  public static Direction getSideHit(Player player) {
    if (player.level().isClientSide()) {
      return clientSideHit;
    }
    return player.getData(TinkerData.LAST_HIT_FACE);
  }

  /** Gets the last XP from the break block event */
  public static int getLastXP(Player player) {
    // TODO: is this still necessasry?
    return player.getData(TinkerData.LAST_BLOCK_XP);
  }
}
