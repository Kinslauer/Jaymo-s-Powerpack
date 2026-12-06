package vn.taczdof.mag;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import vn.taczdof.ExtrasRev104;
import vn.taczdof.mixin.HoveredSlotAccessor;

/**
 * In creative, clicking ammo onto a magazine loads it a few rounds at a time, like a survival player would, and the
 * creative inventory is told about each step.
 */
public final class MagCreativeLoad {
   public static void register() {
      NativeMagazineItem.creativeLoad = new NativeMagazineItem.CreativeLoad() {
         @Override
         public void start(Player player, Slot slot, ItemStack magazine, ItemStack ammo, SlotAccess carried) {
            MagCreativeLoad.start(player, slot, magazine, ammo, carried);
         }

         @Override
         public void stop() {
            MagCreativeLoad.stop();
         }
      };
      ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
         if (screen instanceof CreativeModeInventoryScreen creative) {
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !mouse(creative, event.button()));
         }
      });
      ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
   }

   private static MagCreativeLoad.Session active;

   public static void stop() {
      active = null;
   }

   public static void start(Player var0, Slot var1, ItemStack var2, ItemStack var3, SlotAccess var4) {
      if (ExtrasRev104.magazine()) {
         startSession(var0, var1, var2, var3);
      }
   }

   private static boolean startSession(Player var0, Slot var1, ItemStack var2, ItemStack var3) {
      stop();
      Minecraft var4 = Minecraft.getInstance();
      if (var4.player == var0 && var4.gui.screen() instanceof CreativeModeInventoryScreen var5 && var0.getAbilities().instabuild) {
         MagData var10 = MagData.read(var2);
         if (var10 != null && true && MagAutoLoad.matches(var10, var3) && var10.rounds() < var10.capacity() && var10.valid()) {
            AbstractContainerMenu var7 = var5.getMenu();
            int var8 = -1;

            for (int var9 = 0; var9 < 36; var9++) {
               if (var0.getInventory().getItem(var9) == var2) {
                  var8 = var9;
                  break;
               }
            }

            if (var8 < 0 && var1.container == var0.getInventory()) {
               int var11 = var1.getContainerSlot();
               if (var11 >= 0 && var11 < 36 && var10.equals(MagData.read(var0.getInventory().getItem(var11)))) {
                  var8 = var11;
               }
            }

            if (var8 < 0) {
               return false;
            }

            active = new MagCreativeLoad.Session(var0, var5, var7, var8, var10, var3.getCount());
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   /** A click in the creative inventory; true when it started loading a magazine (and so is used up). */
   private static boolean mouse(CreativeModeInventoryScreen var1, int button) {
      if (ExtrasRev104.magazine()) {
         try {
            if (button != 0 && button != 1) {
               return false;
            }

            stop();
            Minecraft var7 = Minecraft.getInstance();
            if (var7.player == null) {
               return false;
            }

            Slot var3 = ((HoveredSlotAccessor)var1).taczoverhaul$hoveredSlot();
            if (var3 == null) {
               return false;
            }

            ItemStack var4 = var3.getItem();
            ItemStack var5 = var1.getMenu().getCarried();
            return startSession(var7.player, var3, var4, var5);
         } catch (RuntimeException | LinkageError var6) {
            stop();
         }
      }
      return false;
   }

   private static void tick() {
      if (ExtrasRev104.magazine()) {
         if (active != null) {
            MagCreativeLoad.Session var1 = active;
            Minecraft var2 = Minecraft.getInstance();

            try {
               if (var2.player != var1.player || var2.gui.screen() != var1.screen || var2.gameMode == null || !var1.player.getAbilities().instabuild) {
                  stop();
                  return;
               }

               ItemStack var3 = var1.menu.getCarried();
               ItemStack var4 = var1.player.getInventory().getItem(var1.index);
               MagData var5 = MagData.read(var4);
               if (!var1.expected.equals(var5)
                  || !MagAutoLoad.matches(var5, var3)
                  || var3.getCount() != var1.count
                  || !var5.valid()
                  || var5.rounds() >= var5.capacity()) {
                  stop();
                  return;
               }

               if (--var1.delay > 0) {
                  return;
               }

               var1.delay = 2;
               int var6 = CreativeAmmoRev10.fillStep(var5, var3, var1.player);
               MagData.rounds(var4, var5.rounds() + var6);
               CreativeAmmoRev10.shrink(var3, var6, var1.player);
               var1.count = var3.getCount();
               MagData.traceClipFill1511(var5, var6);
               var1.expected = MagData.read(var4);
               if (var3.isEmpty()) {
                  var1.menu.setCarried(ItemStack.EMPTY);
               }

               var2.gameMode.handleCreativeModeItemAdd(var4.copy(), var1.index < 9 ? var1.index + 36 : var1.index);
               if (var1.count <= 0 || var1.expected == null || var1.expected.rounds() >= var5.capacity()) {
                  stop();
               }
            } catch (RuntimeException | LinkageError var7) {
               stop();
               System.err.println("[TaCZ Overhaul] Creative magazine loading stopped: " + var7);
            }
         }
      }
   }

   private static class Session {
      final Player player;
      final CreativeModeInventoryScreen screen;
      final AbstractContainerMenu menu;
      final int index;
      MagData expected;
      int count;
      int delay = 1;

      Session(Player var1, CreativeModeInventoryScreen var2, AbstractContainerMenu var3, int var4, MagData var5, int var6) {
         this.player = var1;
         this.screen = var2;
         this.menu = var3;
         this.index = var4;
         this.expected = var5;
         this.count = var6;
      }
   }
}
