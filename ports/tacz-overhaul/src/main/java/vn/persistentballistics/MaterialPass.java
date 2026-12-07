package vn.persistentballistics;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.resource.index.CommonGunIndex;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class MaterialPass {
   private static int traceBudget = 96;
   private static final ThreadLocal<MaterialPass.Hit> LAST = new ThreadLocal<>();

   private MaterialPass() {
   }

   public static void init() {
      System.out.println("[TaCZ Overhaul] Material v1.1.9: tier budget, same-tick HP result, sequential native collision");
   }

   public static synchronized void trace(String var0) {
      if (traceBudget > 0) {
         traceBudget--;
         System.out.println("[TaCZ Overhaul] Material: " + var0);
      }
   }

   public static void clearHit() {
      LAST.remove();
   }

   public static BlockMaterial classify(BlockState var0) {
      return BlockMaterial.classify(
         String.valueOf(BuiltInRegistries.BLOCK.getKey(var0.getBlock())),
         var0.is(BlockTags.PLANKS)
            | var0.is(BlockTags.WOODEN_DOORS)
            | var0.is(BlockTags.WOODEN_TRAPDOORS)
            | var0.is(BlockTags.WOODEN_STAIRS)
            | var0.is(BlockTags.WOODEN_SLABS)
            | var0.is(BlockTags.WOODEN_FENCES)
            | var0.is(BlockTags.WOODEN_BUTTONS)
            | var0.is(BlockTags.WOODEN_PRESSURE_PLATES),
         var0.is(BlockTags.LOGS)
      );
   }

   public static int tier(AmmoClassifier.Group var0, EntityKineticBullet var1) {
      String var2 = "";
      if (var0 == AmmoClassifier.Group.INTERMEDIATE || var0 == AmmoClassifier.Group.FULL_POWER) {
         try {
            Optional var3 = TimelessAPI.getCommonGunIndex(var1.getGunId());
            if (var3.isPresent()) {
               var2 = ((CommonGunIndex)var3.get()).getType();
            }
         } catch (RuntimeException | LinkageError var4) {
            trace("gun type lookup unavailable: " + var4.getClass().getSimpleName());
         }
      }

      return BlockDamageTiers.tier(var0, var2);
   }

   public static void recordHit(EntityKineticBullet var0, BlockPos var1, BlockHpData.Wound var2, AmmoClassifier.Group var3, BlockMaterial var4) {
      if (ImpactSettings.PENETRATION && var0 != null && var2 != null) {
         LAST.set(new MaterialPass.Hit(var0, var1.asLong(), var2.state, var2.hp, var2.maxHp, var4, tier(var3, var0)));
      }
   }

   public static int capacity(int var0) {
      return var0 >= 0 && var0 < 6 ? var0 + 1 : 0;
   }

   public static int cost(BlockMaterial var0, int var1, int var2) {
      if (var0 == null || var2 <= 0 || var0 == BlockMaterial.OBSIDIAN || var0 == BlockMaterial.DEFAULT) {
         return Integer.MAX_VALUE;
      }

      if (var1 <= 0) {
         return 1;
      }

      int var3 = switch (var0) {
         case FRAGILE, FOLIAGE, SOFT, WOOD_THIN -> 1;
         case SOIL -> 2;
         case WOOD_SOLID, SOFT_STONE, MASONRY -> 3;
         case STONE, DENSE_STONE, CONCRETE, METAL_THIN, METAL -> 4;
         default -> Integer.MAX_VALUE;
      };
      if (var1 * 4L <= var2) {
         var3 = Math.max(1, var3 - 1);
      }

      return var3;
   }

   public static boolean allowed(int var0, int var1, int var2, int var3) {
      int var4 = capacity(var0);
      return var1 >= 0 && var2 >= 0 && var2 < var4 && var3 >= 1 && var3 <= var4 - var1;
   }

   public static Vec3 exitCell(int var0, int var1, int var2, Vec3 var3, Vec3 var4) {
      double var5 = Math.sqrt(var4.x * var4.x + var4.y * var4.y + var4.z * var4.z);
      if (Double.isFinite(var5) && !(var5 < 0.01)) {
         double var7 = var4.x / var5;
         double var9 = var4.y / var5;
         double var11 = var4.z / var5;
         double var13 = Math.min(bound(var0, var3.x, var7), Math.min(bound(var1, var3.y, var9), bound(var2, var3.z, var11)));
         if (Double.isFinite(var13) && !(var13 < -0.001) && !(var13 > 1.74) && !(var13 > var5)) {
            var13 = Math.max(var13, 0.0) + 0.002;
            return new Vec3(var3.x + var7 * var13, var3.y + var9 * var13, var3.z + var11 * var13);
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static double bound(int var0, double var1, double var3) {
      return Math.abs(var3) < 1.0E-9 ? Double.POSITIVE_INFINITY : ((var3 > 0.0 ? var0 + 1 : var0) - var1) / var3;
   }

   public static MaterialPass.Decision choose(ServerLevel var0, BlockHitResult var1, Vec3 var2, EntityKineticBullet var3, int var4, int var5, int var6) {
      MaterialPass.Hit var7 = LAST.get();
      LAST.remove();
      BlockPos var8 = var1.getBlockPos();
      if (var7 != null && var7.bullet() == var3 && var7.pos() == var8.asLong()) {
         int var9 = var6 == 0 ? var7.tier() : var4;
         int var10 = GameCover156.gate(cost(var7.material(), var7.hp(), var7.maxHp()), var7.state(), var7.tier());
         if (!allowed(var9, var5, var6, var10)) {
            trace("STOP tier=" + (var9 + 1) + " material=" + var7.material() + " budget=" + var5 + "/" + capacity(var9));
            return null;
         }

         BlockState var11 = var0.getBlockState(var8);
         if (var11.isAir() || var7.state().equals(FenceDamageRev186.key(var11)) && !(var11.getDestroySpeed(var0, var8) < 0.0F)) {
            int var12 = var8.getX();
            int var13 = var8.getY();
            int var14 = var8.getZ();
            Vec3 var15 = exitCell(var12, var13, var14, var1.getLocation(), var2);
            if (var15 == null) {
               trace("STOP no safe exit");
               return null;
            } else {
               int var16 = (int)Math.floor(var15.x);
               int var17 = (int)Math.floor(var15.y);
               int var18 = (int)Math.floor(var15.z);
               if (var16 == var12 && var17 == var13 && var18 == var14) {
                  return null;
               } else if (var16 >> 4 == var12 >> 4 && var18 >> 4 == var14 >> 4) {
                  trace(
                     "PASS tier=" + (var9 + 1) + " material=" + var7.material() + " count=" + (var6 + 1) + " budget=" + (var5 + var10) + "/" + capacity(var9)
                  );
                  return new MaterialPass.Decision(var15, var9, var10);
               } else {
                  trace("STOP chunk boundary");
                  return null;
               }
            }
         } else {
            return null;
         }
      } else {
         trace("STOP no current block HP event");
         return null;
      }
   }

   public record Decision(Vec3 exit, int tier, int cost) {
   }

   private record Hit(EntityKineticBullet bullet, long pos, String state, int hp, int maxHp, BlockMaterial material, int tier) {
   }
}
