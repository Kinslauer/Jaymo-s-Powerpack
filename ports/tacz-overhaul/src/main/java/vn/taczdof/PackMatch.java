package vn.taczdof;

public final class PackMatch {
   private PackMatch() {
   }

   public static boolean supported(String var0) {
      return var0 != null && (var0.contains("warfield") || var0.contains("bsl_v10.1.8_tacz_pip"));
   }
}
