package vn.taczdof.extras;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.util.InputExtraCheck;
import vn.taczdof.port.GunTime;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

public final class ActionQueue {
   private static final Map<LocalPlayerDataHolder, ActionQueue.Pending> QUEUE = new WeakHashMap<>();

   public static boolean request(LocalPlayer var0, String var1) {
      if (ExtraOptions.enabled(var1) && var0 != null) {
         IClientPlayerGunOperator var2 = IClientPlayerGunOperator.fromLocalPlayer(var0);
         LocalPlayerDataHolder var3 = var2.getDataHolder();
         if (var3 != null && !var3.isCharging && !var3.isBolting) {
            boolean var4 = var2.getClientShootCoolDown() > 0L || GunTime.nowMillis() - var3.clientShootTimestamp < 100L;
            if (!var4) {
               return false;
            }

            var3.isShootRecorded = true;
            QUEUE.put(var3, new ActionQueue.Pending(var0.getMainHandItem(), var1, System.nanoTime() + 2000000000L));
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean pending(LocalPlayerDataHolder var0) {
      return QUEUE.containsKey(var0);
   }

   public static void clear(LocalPlayerDataHolder var0) {
      QUEUE.remove(var0);
   }

   public static void tick(LocalPlayer var0, LocalPlayerDataHolder var1) {
      ActionQueue.Pending var2 = QUEUE.get(var1);
      if (var2 != null) {
         if (var0 != null && var0.getMainHandItem() == var2.stack && System.nanoTime() <= var2.expiry && InputExtraCheck.isInGame() && ExtraOptions.enabled(var2.key)) {
            IClientPlayerGunOperator var3 = IClientPlayerGunOperator.fromLocalPlayer(var0);
            if (!var1.clientStateLock
               && !var1.isCharging
               && !var1.isBolting
               && var3.getClientShootCoolDown() <= 0L
               && GunTime.nowMillis() - var1.clientShootTimestamp >= 100L) {
               QUEUE.remove(var1);
               if (var2.key.equals("reloadInterruptsShooting")) {
                  var3.reload();
               } else {
                  var3.fireSelect();
               }
            }
         } else {
            QUEUE.remove(var1);
         }
      }
   }

   private record Pending(ItemStack stack, String key, long expiry) {
   }
}
