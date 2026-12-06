package vn.taczdof.mag;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.input.ReloadKey;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

/**
 * Hold the reload key with a gun out to pick which loaded magazine goes in: after a short hold a strip of your magazines
 * shows (scroll to choose), and letting go reloads with the chosen one. A tap reloads with a random compatible magazine.
 * TaCZ's own reload key press is held back (MagControlKeyMixin) and so is its auto reload while you're choosing.
 */
public final class MagControlClient {
   private static final long HOLD_NS = 230000000L;
   private static LocalPlayer owner;
   private static ItemStack gun;
   private static int gunSlot;
   private static int cursor;
   private static long started;
   private static List<Integer> slots = List.of();
   private static MagControlClient.Selection selection;

   private static boolean inGame(Minecraft var0) {
      return var0.gui.screen() == null && var0.player != null && var0.player.isAlive() && !var0.player.isSpectator();
   }

   private static void clear() {
      owner = null;
      gun = null;
      slots = List.of();
      cursor = 0;
      started = 0L;
   }

   private static boolean current(Minecraft var0) {
      return owner != null && inGame(var0) && owner == var0.player && sameGun(owner.getMainHandItem(), gun) && owner.getInventory().getSelectedSlot() == gunSlot;
   }

   private static boolean sameGun(ItemStack var0, ItemStack var1) {
      IGun var2 = IGun.getIGunOrNull(var0);
      IGun var3 = IGun.getIGunOrNull(var1);
      return var2 != null
         && var3 != null
         && Objects.equals(var2.getGunId(var0), var3.getGunId(var1))
         && Objects.equals(var2.getGunDisplayId(var0), var3.getGunDisplayId(var1));
   }

   private static boolean showing() {
      return owner != null && System.nanoTime() - started >= 230000000L;
   }

   public static boolean interceptPress() {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      Minecraft var0;
      try {
         var0 = Minecraft.getInstance();
         if (!inGame(var0)) {
            return false;
         }
      } catch (RuntimeException | LinkageError var9) {
         clear();
         return false;
      }

      LocalPlayer var1 = var0.player;
      ItemStack var2 = var1.getMainHandItem();

      try {
         if (owner != null) {
            return true;
         }
      } catch (RuntimeException | LinkageError var8) {
         clear();
         return false;
      }

      List<Integer> var3;
      try {
         var3 = MagControls.slots(var1, var2);
         if (var3.isEmpty()) {
            return MagControls.blockEmptySelectionRev3(var1, var2);
         }
      } catch (RuntimeException | LinkageError var6) {
         clear();
         return false;
      }

      try {
         owner = var1;
         gun = var2;
         gunSlot = var1.getInventory().getSelectedSlot();
         slots = List.copyOf(var3);
         cursor = 0;
         started = System.nanoTime();
         return true;
      } catch (RuntimeException | LinkageError var5) {
         clear();
         return false;
      }
   }

   /** TaCZ's reload key press, before TaCZ reloads: true holds the reload back to show the magazine picker. */
   public static boolean reloadPressed(int key, int scanCode, int action, int modifiers) {
      if (!ExtrasRev104.magazine() || action != 1) {
         return false;
      }
      try {
         if (!inGame(Minecraft.getInstance()) || !ReloadKey.RELOAD_KEY.matches(new KeyEvent(key, scanCode, modifiers))) {
            return false;
         }
         if (interceptPress()) {
            return true;
         }
      } catch (RuntimeException | LinkageError var2) {
         clear();
      }
      return false;
   }

   /** True while the picker holds a reload back, so TaCZ's auto reload waits too. */
   public static boolean choosing() {
      return owner != null;
   }

   public static void register() {
      ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
      HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.fromNamespaceAndPath("taczoverhaul", "magazine_picker"), (graphics, delta) -> {
         if (ExtrasRev104.magazine()) {
            MagPickerRev60.draw(graphics, owner, slots, cursor, pickerVisibleRev60());
         }
      });
   }

   private static void tick() {
      if (ExtrasRev104.magazine()) {
         if (owner != null) {
            try {
               Minecraft var1 = Minecraft.getInstance();
               if (!current(var1)) {
                  clear();
                  return;
               }

               if (ReloadKey.RELOAD_KEY.isDown()) {
                  return;
               }

               boolean var2 = showing();
               int var3 = var2 ? slots.get(Math.floorMod(cursor, slots.size())) : slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
               LocalPlayer var4 = owner;
               ItemStack var5 = var4.getMainHandItem();
               int var6 = gunSlot;
               clear();
               if (!MagControls.slots(var4, var5).contains(var3)) {
                  return;
               }

               MagData var7 = MagData.read(var4.getInventory().getItem(var3));
               IGun var8 = IGun.getIGunOrNull(var5);
               if (var7 == null || var8 == null) {
                  return;
               }

               selection = new MagControlClient.Selection(var3, var6, var8.getGunId(var5).toString().hashCode(), var7.rounds());

               try {
                  IClientPlayerGunOperator.fromLocalPlayer(var4).reload();
               } finally {
                  selection = null;
               }
            } catch (RuntimeException | LinkageError var13) {
               clear();
               selection = null;
               System.err.println("[TaCZ Overhaul] magazine selector: " + var13);
            }
         }
      }
   }

   /** TaCZ's reload packet: while a magazine was chosen, the server gets which one instead (MagControlNetwork). */
   public static void sendReload(CustomPacketPayload var1) {
      MagControlClient.Selection var2 = selection;
      if (!ExtrasRev104.magazine() || var2 == null) {
         ClientPlayNetworking.send(var1);
      } else {
         ClientMagVisualRev191.onSend(var2.slot);
         ClientPlayNetworking.send(new MagControlNetwork.Request(var2.slot, var2.gunSlot, var2.hash, var2.rounds));
      }
   }

   /** A mouse wheel turn; true when it moved the picker's cursor (and so shouldn't change the hotbar slot). */
   public static boolean scroll(double var1) {
      if (ExtrasRev104.magazine() && var1 != 0.0 && showing() && !slots.isEmpty() && current(Minecraft.getInstance())) {
         cursor = Math.floorMod(cursor + (var1 > 0.0 ? -1 : 1), slots.size());
         return true;
      }
      return false;
   }

   public static boolean pickerVisibleRev60() {
      return !ExtrasRev104.magazine() ? false : showing() & (slots.isEmpty() ^ true) & current(Minecraft.getInstance());
   }

   private record Selection(int slot, int gunSlot, int hash, int rounds) {
   }
}
