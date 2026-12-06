package vn.taczdof.limb;

final class InspectTime181 {
   static final int BASE = 10000;
   static final int LIMIT = 3600;

   static int encode(float var0) {
      return Float.isFinite(var0) && var0 > 0.0F && var0 <= 180.0F ? 10000 + (int)Math.ceil(var0 * 20.0) : -1;
   }

   static boolean allowed(String var0, int var1) {
      return var1 > 10000 && var1 <= 13600;
   }

   static int ticks(int var0) {
      return var0 - 10000;
   }
}
