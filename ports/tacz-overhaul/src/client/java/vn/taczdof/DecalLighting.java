package vn.taczdof;

import java.util.Locale;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;

public final class DecalLighting {
   public static BlockPos face(BlockPos var0, Direction var1) {
      if (var0 != null && var1 != null) {
         int var2 = var0.getX();
         int var3 = var0.getY();
         int var4 = var0.getZ();
         switch (String.valueOf(var1).toLowerCase(Locale.ROOT)) {
            case "up":
               var3++;
               break;
            case "down":
               var3--;
               break;
            case "north":
               var4--;
               break;
            case "south":
               var4++;
               break;
            case "east":
               var2++;
               break;
            case "west":
               var2--;
         }

         return new BlockPos(var2, var3, var4);
      } else {
         return var0;
      }
   }

   public static int packed(ClientLevel var0, BlockPos var1) {
      if (var0 != null && var1 != null) {
         try {
            int var2 = var0.getBrightness(LightLayer.BLOCK, var1);
            int var3 = var0.getBrightness(LightLayer.SKY, var1);
            return Math.max(0, Math.min(15, var2)) << 4 | Math.max(0, Math.min(15, var3)) << 20;
         } catch (RuntimeException | LinkageError var4) {
            return 0;
         }
      } else {
         return 0;
      }
   }
}
