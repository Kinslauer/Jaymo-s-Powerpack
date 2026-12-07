package vn.taczdof.limb;

public final class ConditionMathRev172 {
   /** Condition tier of {@code var0} wear: 3 good (up to 20%), 2 worn (to 50%), 1 poor. */
   public static int tier(int var0) {
      int var1 = clamp(var0);
      return var1 <= 2000 ? 3 : (var1 <= 5000 ? 2 : 1);
   }

   /** The condition bar's colour for {@code var0} wear (ARGB). */
   public static int color(int var0) {
      return switch (tier(var0)) {
         case 2 -> -1655753;
         case 3 -> -11153592;
         default -> -2143927;
      };
   }

   static final int MAX = 10000;
   static final int GUN_WEAR = 5;
   static final int MELEE_WEAR = 20;

   public static int clamp(int var0) {
      return Math.max(0, Math.min(10000, var0));
   }

   static int spend(int var0, int var1) {
      return clamp(clamp(var0) + Math.max(0, Math.min(10000, var1)));
   }

   static float fraction(int var0) {
      return 1.0F - clamp(var0) / 10000.0F;
   }

   static float damage(float var0) {
      return 1.0F - 0.4F * severity(var0);
   }

   static float spread(float var0) {
      return 1.0F;
   }

   static float severity(float var0) {
      return Math.max(0.0F, Math.min(1.0F, (0.8F - (Float.isFinite(var0) ? var0 : 1.0F)) / 0.8F));
   }

   static float jamRisk(float var0) {
      if (Float.isFinite(var0) && !(var0 >= 0.8F)) {
         var0 = Math.max(0.0F, var0);
         return var0 >= 0.5F ? 0.05F * ((0.8F - var0) / 0.3F) : Math.min(0.1F, 0.05F + 0.05F * ((0.5F - var0) / 0.5F));
      } else {
         return 0.0F;
      }
   }
}
