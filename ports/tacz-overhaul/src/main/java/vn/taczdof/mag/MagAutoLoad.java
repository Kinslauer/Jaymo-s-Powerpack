package vn.taczdof.mag;

import com.tacz.guns.api.item.IAmmo;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class MagAutoLoad {
   public static void register() {
      net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ACTIVE.remove(handler.player));
      cn.sh1rocu.tacz.api.event.PlayerTickEvent.END.register(event -> tick(event.getEntity()));
   }

   private static final Map<Player, MagAutoLoad.Session> ACTIVE = new WeakHashMap<>();

   static void stop(Player var0) {
      if (!var0.level().isClientSide()) {
         ACTIVE.remove(var0);
      }
   }

   static boolean matches(MagData var0, ItemStack var1) {
      IAmmo var2 = IAmmo.getIAmmoOrNull(var1);
      return !var1.isEmpty() && var2 != null && var0.ammo().equals(var2.getAmmoId(var1));
   }

   static void start(Player var0, Slot var1, ItemStack var2, ItemStack var3, SlotAccess var4) {
      if (ExtrasRev104.magazine()) {
         if (!var0.level().isClientSide()) {
            stop(var0);
            MagData var5 = MagData.read(var2);
            AbstractContainerMenu var6 = var0.containerMenu;
            if (var6 != null && var5 != null && true && var5.rounds() < var5.capacity() && matches(var5, var3) && var5.valid()) {
               ACTIVE.put(var0, new MagAutoLoad.Session(var6, var1, var5, var3.getCount()));
            }
         }
      }
   }

   static void tick(Player var1) {
      if (ExtrasRev104.magazine()) {
         if (!var1.level().isClientSide()) {
            MagAutoLoad.Session var2 = ACTIVE.get(var1);
            if (var2 != null) {
               try {
                  if (var1.containerMenu != var2.menu || !var2.slot.mayPickup(var1)) {
                     stop(var1);
                     return;
                  }

                  ItemStack var3 = var2.menu.getCarried();
                  ItemStack var4 = var2.slot.getItem();
                  MagData var5 = MagData.read(var4);
                  if (!var2.expected.equals(var5) || !matches(var5, var3) || var3.getCount() != var2.count || !var5.valid() || var5.rounds() >= var5.capacity()
                     )
                   {
                     stop(var1);
                     return;
                  }

                  if (--var2.delay > 0) {
                     return;
                  }

                  var2.delay = 2;
                  int var6 = CreativeAmmoRev10.fillStep(var5, var3, var1);
                  MagData.rounds(var4, var5.rounds() + var6);
                  CreativeAmmoRev10.shrink(var3, var6, var1);
                  var2.count = var3.getCount();
                  MagData.traceClipFill1511(var5, var6);
                  var2.expected = MagData.read(var4);
                  if (var3.isEmpty()) {
                     var2.menu.setCarried(ItemStack.EMPTY);
                  }

                  var2.slot.setChanged();
                  var2.menu.broadcastChanges();
                  if (var2.count <= 0 || var2.expected == null || var2.expected.rounds() >= var5.capacity()) {
                     stop(var1);
                  }
               } catch (RuntimeException | LinkageError var7) {
                  stop(var1);
                  System.err.println("[TaCZ Overhaul] Magazine auto load stopped: " + var7);
               }
            }
         }
      }
   }

   private static final class Session {
      final AbstractContainerMenu menu;
      final Slot slot;
      MagData expected;
      int count;
      int delay = 1;

      Session(AbstractContainerMenu var1, Slot var2, MagData var3, int var4) {
         this.menu = var1;
         this.slot = var2;
         this.expected = var3;
         this.count = var4;
      }
   }
}
