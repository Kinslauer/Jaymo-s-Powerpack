package vn.taczdof;

public final class ScopeTransitionRev23 {
   public static float blend(float var0, float var1, float var2) {
      if (!Float.isFinite(var0)) {
         return 0.0F;
      }

      float var3 = Float.isFinite(var1) ? Math.max(0.035F, Math.min(0.2F, var1 * 0.32F)) : 0.12F;
      float var4 = Float.isFinite(var2) ? Math.max(0.9F, Math.min(0.99F, var2 + 0.18F)) : 0.96F;
      return Math.max(0.0F, Math.min(1.0F, (var0 - var3) / (var4 - var3)));
   }
}
