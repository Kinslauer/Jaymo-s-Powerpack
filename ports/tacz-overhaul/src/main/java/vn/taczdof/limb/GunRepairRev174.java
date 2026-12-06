package vn.taczdof.limb;

import vn.taczdof.port.StackTag;
import java.util.Objects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class GunRepairRev174 {
   static void register() {
      // Anvil repair runs inside AnvilMenu.createResult (GunAnvilMixin): Fabric has no anvil event.
   }

   /** Iron ingots mend guns at the anvil. */
   static boolean iron96(ItemStack var0) {
      return var0 != null && var0.is(Items.IRON_INGOT);
   }

   /** Repair keeps the name: the anvil's name box must hold the gun's own name, or be empty for an unnamed gun. */
   static boolean sameRequestedName(ItemStack var0, String var1) {
      return var1 != null && !var1.isBlank() ? var1.equals(var0.getHoverName().getString()) : !var0.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
   }

   public static boolean managed(ItemStack var0) {
      return WeaponConditionRev172.gun(var0) && !WeaponConditionRev172.external(var0);
   }

   public static float condition(ItemStack var0) {
      return ConditionMathRev172.fraction(WeaponConditionRev172.wear(var0));
   }

   public static int barWidth(ItemStack var0) {
      int var1 = WeaponConditionRev172.wear(var0);
      return var1 == 0 ? 13 : (var1 >= 10000 ? 0 : Math.max(1, Math.min(12, Math.round(13.0F * condition(var0)))));
   }

   public static int barColor(ItemStack var0) {
      return ConditionMathRev172.color(WeaponConditionRev172.wear(var0)) & 16777215;
   }

   public static boolean heavy(ItemStack var0) {
      return UnjamClipsRev173.heavy(GunJamRev173.id(var0));
   }

   public static int fullCost(ItemStack var0) {
      return UnjamClipsRev173.repair(GunJamRev173.id(var0));
   }

   static GunRepairRev174.Plan plan(int var0, boolean var1, boolean var2, int var3, int var4) {
      var0 = ConditionMathRev172.clamp(var0);
      var3 = Math.max(4, Math.min(64, var3));
      int var5 = var1 ? (var2 ? Math.max(2, (var3 + 7) / 8) : 1) : 0;
      if (var4 > 0 && var4 >= var5 && (var0 != 0 || var1)) {
         int var6 = (var0 * var3 + 9999) / 10000;
         int var7 = Math.min(var6, var4 - var5);
         if (var7 == 0 && !var1) {
            return null;
         }

         int var8 = Math.max(0, var0 - var7 * 10000 / var3);
         if (var7 == var6) {
            var8 = 0;
         }

         return new GunRepairRev174.Plan(var7 + var5, var8, false);
      } else {
         return null;
      }
   }

   private static GunRepairRev174.Plan plan(ItemStack var0, ItemStack var1) {
      return managed(var0) && var0.getCount() == 1 && var1 != null && !var1.isEmpty() && iron96(var1)
         ? plan(WeaponConditionRev172.wear(var0), false, heavy(var0), fullCost(var0), var1.getCount())
         : null;
   }

   private static ItemStack output(ItemStack var0, GunRepairRev174.Plan var1) {
      ItemStack var2 = var0.copy();
      StackTag.putInt(var2, "TaCZOverhaulWear172", var1.wear);
      return var2;
   }

   /** What the anvil gives for {@code var1} mended with {@code var2}, or null: the mended gun and the iron it takes. */
   public static Repair anvil(ItemStack var1, ItemStack var2, String name) {
      try {
         GunRepairRev174.Plan var3 = plan(var1, var2);
         if (var3 == null || !sameRequestedName(var1, name)) {
            return null;
         }

         return new Repair(output(var1, var3), var3.iron);
      } catch (RuntimeException | LinkageError var4) {
         System.err.println("[TaCZ Overhaul][Repair174] " + var4);
         return null;
      }
   }

   public record Repair(ItemStack output, int iron) {
   }

   public static boolean pureResult(ItemStack var0, ItemStack var1, ItemStack var2) {
      try {
         GunRepairRev174.Plan var3 = plan(var0, var1);
         if (var3 != null && var2 != null && !var2.isEmpty() && var2.getCount() == 1 && var0.getItem() == var2.getItem()) {
            ItemStack var4 = output(var0, var3);
            return Objects.equals(StackTag.get(var4), StackTag.get(var2));
         } else {
            return false;
         }
      } catch (RuntimeException | LinkageError var5) {
         return false;
      }
   }

   record Plan(int iron, int wear, boolean jam) {
   }
}
