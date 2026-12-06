package vn.taczdof.mag;

import java.util.Set;

public final class ShotgunFeedRev17 {
   private static final Set<String> DETACHABLE = Set.of(
      "tacz:aa12", "cib:hawk97_2", "cibs:hawk97_2_gold", "cib:origin12", "cib:origin12db", "cib:usas12", "cib:widow", "cib:qba221", "cib:qba221_burst"
   );

   public static boolean detachable(Object var0) {
      return var0 != null && DETACHABLE.contains(var0.toString());
   }
}
