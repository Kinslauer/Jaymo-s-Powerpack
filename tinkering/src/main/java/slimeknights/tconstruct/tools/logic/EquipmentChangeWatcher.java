package slimeknights.tconstruct.tools.logic;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.LivingEquipmentChangeEvent;
import slimeknights.tconstruct.library.events.ToolEquipmentChangeEvent;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.tools.context.EquipmentChangeContext;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Capability to make it easy for modifiers to store common data on the player, primarily used for armor
 */
public class EquipmentChangeWatcher {
  private EquipmentChangeWatcher() {}

  /** Last seen equipment of each player on the client */
  private static final Map<Player, PlayerLastEquipment> CLIENT_LAST = new WeakHashMap<>();

  /** Registers the server side listener; the client side is ticked by {@link #clientPlayerTick(Player)} */
  public static void register() {
    // equipment change is used on both sides
    NeoForge.EVENT_BUS.addListener(LivingEquipmentChangeEvent.class, EquipmentChangeWatcher::onEquipmentChange);
  }


  /* Events */

  /** Serverside modifier hooks */
  private static void onEquipmentChange(LivingEquipmentChangeEvent event) {
    runModifierHooks(event.getEntity(), event.getSlot(), event.getFrom(), event.getTo());
  }

  /** Client side modifier hooks, called at the end of each client tick for every player in the client's level */
  public static void clientPlayerTick(Player player) {
    CLIENT_LAST.computeIfAbsent(player, PlayerLastEquipment::new).update();
  }


  /* Helpers */

  /** Shared modifier hook logic */
  private static void runModifierHooks(LivingEntity entity, EquipmentSlot changedSlot, ItemStack original, ItemStack replacement) {
    EquipmentChangeContext context = new EquipmentChangeContext(entity, changedSlot, original, replacement);

    // first, fire event to notify an item was removed
    ToolStackView tool = context.getOriginalTool();
    if (tool != null && ModifierUtil.validArmorSlot(tool, changedSlot)) {
      for (ModifierEntry entry : tool.getModifierList()) {
        entry.getHook(ModifierHooks.EQUIPMENT_CHANGE).onUnequip(tool, entry, context);
      }
    }

    // next, fire event to notify an item was added
    tool = context.getReplacementTool();
    if (tool != null && ModifierUtil.validArmorSlot(tool, changedSlot)) {
      for (ModifierEntry entry : tool.getModifierList()) {
        entry.getHook(ModifierHooks.EQUIPMENT_CHANGE).onEquip(tool, entry, context);
      }
    }

    // finally, fire events on all other slots to say something changed
    for (EquipmentSlot otherSlot : EquipmentSlot.values()) {
      if (otherSlot != changedSlot) {
        tool = context.getValidTool(otherSlot);
        if (tool != null) {
          for (ModifierEntry entry : tool.getModifierList()) {
            entry.getHook(ModifierHooks.EQUIPMENT_CHANGE).onEquipmentChange(tool, entry, context, otherSlot);
          }
        }
      }
    }
    // fire event for modifiers that want to watch equipment when not equipped
    NeoForge.EVENT_BUS.post(new ToolEquipmentChangeEvent(context));
  }

  /** Last equipment of a player on the client, to run the hooks when it changes */
  private static class PlayerLastEquipment {
    private final Player player;
    private final Map<EquipmentSlot,ItemStack> lastItems = new EnumMap<>(EquipmentSlot.class);

    private PlayerLastEquipment(Player player) {
      this.player = player;
      for (EquipmentSlot slot : EquipmentSlot.values()) {
        lastItems.put(slot, ItemStack.EMPTY);
      }
    }

    /** Called on player tick to update the stacks and run the event */
    public void update() {
      for (EquipmentSlot slot : EquipmentSlot.values()) {
        ItemStack newStack = player.getItemBySlot(slot);
        ItemStack oldStack = lastItems.get(slot);
        if (!ItemStack.matches(oldStack, newStack)) {
          lastItems.put(slot, newStack.copy());
          runModifierHooks(player, slot, oldStack, newStack);
        }
      }
    }
  }
}
