package vn.persistentballistics;

import java.util.function.Predicate;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class FenceDamageRev186 {
   public static boolean target(BlockState var0) {
      return var0 != null && (var0.getBlock() == Blocks.IRON_BARS || var0.is(BlockTags.FENCES) || var0.is(BlockTags.FENCE_GATES));
   }

   public static boolean ignored(Predicate var0, Object var1) {
      return var1 instanceof BlockState && target((BlockState)var1) ? false : var0.test(var1);
   }

   public static String key(BlockState var0) {
      String var1 = var0.toString();
      if (target(var0)) {
         int var2 = var1.indexOf(91);
         if (var2 >= 0) {
            return var1.substring(0, var2);
         }
      }

      return var1;
   }
}
