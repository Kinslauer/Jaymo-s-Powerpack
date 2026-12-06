package vn.persistentballistics;

public final class PlankBallisticsFix {
   private static final double THIN_WOOD_EFFECTIVENESS = 10.0;

   private PlankBallisticsFix() {
   }

   public static int hitDamage(float var0, double var1, AmmoClassifier.Group var3, BlockMaterial var4) {
      if (var4 != BlockMaterial.WOOD_THIN) {
         return BlockMaterial.hitDamage(var0, var1, var3, var4);
      }

      double var5 = var0 * var1 * AmmoClassifier.multiplier(var3) * var4.transmitted * 10.0;
      return Double.isFinite(var5) && !(var5 <= 0.0) ? (int)Math.max(1L, Math.min(100L, Math.round(var5))) : 0;
   }
}
