package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.Arms;
import java.util.IdentityHashMap;
import java.util.Map;

public final class Styles {
   private static final Map<Arms.Arm, Style> KNOWN = new IdentityHashMap<>();
   private static Style bare;

   private Styles() {
   }

   static Style bare() {
      return bare == null ? (bare = new BareStyle()) : bare;
   }

   public static void put(Arms.Arm a, Style s) {
      KNOWN.put(a, s);
   }

   static Style of(Arms.Arm a) {
      return KNOWN.getOrDefault(a, bare());
   }
}
