package vn.taczdof;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

public final class WoodDoorRev49 {
   private static boolean warned;

   private static Object call(Object var0, String var1, String var2, Object... var3) throws ReflectiveOperationException {
      Class var4 = var0 instanceof Class var5 ? var5 : var0.getClass();

      label58:
      for (Method var8 : var4.getMethods()) {
         if ((var8.getName().equals(var1) || var8.getName().equals(var2)) && var8.getParameterCount() == var3.length) {
            Class[] var9 = var8.getParameterTypes();

            for (int var10 = 0; var10 < var9.length; var10++) {
               Class var11 = var9[var10];
               if (var11 == boolean.class) {
                  var11 = Boolean.class;
               } else if (var11 == float.class) {
                  var11 = Float.class;
               } else if (var11 == double.class) {
                  var11 = Double.class;
               } else if (var11 == int.class) {
                  var11 = Integer.class;
               }

               if (var3[var10] != null && !var11.isInstance(var3[var10])) {
                  continue label58;
               }
            }

            return var8.invoke(var0 instanceof Class ? null : var0, var3);
         }
      }

      throw new NoSuchMethodException(var4.getName() + "." + var1);
   }

   private static void playWood(Object var0, Object var1) {
      if (var0 instanceof ServerLevel var2 && var1 instanceof BlockPos var3) {
         SoundEvent var4 = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("taczoverhaul", "wood"));
         ThreadLocalRandom var5 = ThreadLocalRandom.current();
         var2.playSeededSound(
            null,
            var3.getX() + 0.5,
            var3.getY() + 0.5,
            var3.getZ() + 0.5,
            Holder.direct(var4),
            SoundSource.BLOCKS,
            0.75F,
            0.9F + var5.nextFloat() * 0.2F,
            var5.nextLong()
         );
      }
   }

   public static void impact(Object var0) {
      try {
         Field var1 = var0.getClass().getDeclaredField("shooter");
         var1.setAccessible(true);
         Object var2 = var1.get(var0);
         if (!Class.forName("net.minecraft.server.level.ServerPlayer").isInstance(var2) || Boolean.TRUE.equals(call(var2, "isSpectator", "isSpectator"))) {
            return;
         }

         Object var3 = call(var2, "level", "level");
         Object var4 = call(var2, "pick", "pick", 2.5, 1.0F, false);
         if (!Class.forName("net.minecraft.world.phys.BlockHitResult").isInstance(var4) || !"BLOCK".equals(((Enum)call(var4, "getType", "getType")).name())) {
            return;
         }

         Object var5 = call(var4, "getBlockPos", "getBlockPos");
         if (!Boolean.TRUE.equals(call(var2, "mayInteract", "mayInteract", var3, var5))) {
            return;
         }

         Object var6 = call(var3, "getBlockState", "getBlockState", var5);
         Object var7 = call(var6, "getBlock", "getBlock");
         if (!Class.forName("net.minecraft.world.level.block.DoorBlock").isInstance(var7)) {
            return;
         }

         Class var8 = Class.forName("net.minecraft.tags.BlockTags");

         Field var9;
         try {
            var9 = var8.getField("WOODEN_DOORS");
         } catch (NoSuchFieldException var13) {
            var9 = var8.getField("WOODEN_DOORS");
         }

         if (!Boolean.TRUE.equals(call(var6, "is", "is", var9.get(null))) || Boolean.TRUE.equals(call(var7, "isOpen", "isOpen", var6))) {
            return;
         }

         Object var10 = Class.forName("net.minecraft.world.InteractionHand").getField("MAIN_HAND").get(null);
         Object var11 = call(Class.forName("net.minecraftforge.common.ForgeHooks"), "onRightClickBlock", "onRightClickBlock", var2, var10, var5, var4);
         if (Boolean.TRUE.equals(call(var11, "isCanceled", "isCanceled")) || "DENY".equals(((Enum)call(var11, "getUseBlock", "getUseBlock")).name())) {
            return;
         }

         var6 = call(var3, "getBlockState", "getBlockState", var5);
         if (call(var6, "getBlock", "getBlock") != var7 || Boolean.TRUE.equals(call(var7, "isOpen", "isOpen", var6))) {
            return;
         }

         call(var7, "setOpen", "setOpen", var2, var3, var6, var5, true);
         Object var12 = call(var3, "getBlockState", "getBlockState", var5);
         if (call(var12, "getBlock", "getBlock") == var7 && Boolean.TRUE.equals(call(var7, "isOpen", "isOpen", var12))) {
            playWood(var3, var5);
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var14) {
         if (!warned) {
            warned = true;
            System.err.println("[TaCZ Overhaul][WOOD_DOOR] " + var14);
         }
      }
   }
}
