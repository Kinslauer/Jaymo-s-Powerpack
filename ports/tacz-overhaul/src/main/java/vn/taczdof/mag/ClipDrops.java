package vn.taczdof.mag;

import com.tacz.guns.entity.shooter.ShooterDataHolder;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class ClipDrops {
   private static final Map<ShooterDataHolder, Long> DONE = new WeakHashMap<>();

   public static boolean eligible(int var0, int var1, int var2, boolean var3, boolean var4, boolean var5) {
      return var0 == 0 && var1 > 1 && var2 > 1 && var3 && var4 && var5;
   }

   public static void afterFeed(LivingEntity var0, ItemStack var1, ShooterDataHolder var2, int var3, int var4) {
      if (ExtrasRev104.magazine()) {
         ;
      }
   }
}
