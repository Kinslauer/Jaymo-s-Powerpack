package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.core.Arms;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class Styles {
   private static final Map<Arms.Arm, Styles.Pair> KNOWN = new IdentityHashMap<>();
   private static final Map<Supplier<Style>, Style> MADE = new IdentityHashMap<>();
   private static Style bears;
   private static Style bare;

   private Styles() {
   }

   static Style bare() {
      return bare == null ? (bare = new BareStyle()) : bare;
   }

   static Style bears() {
      return bears == null ? (bears = new ShieldStyle()) : bears;
   }

   public static void put(Arms.Arm a, Supplier<Style> alone, Supplier<Style> guarded) {
      KNOWN.put(a, new Styles.Pair(alone, guarded));
   }

   public static Style of(Arms.Arm a, boolean guarded) {
      Styles.Pair p = KNOWN.get(a);
      if (p == null) {
         p = KNOWN.get(switch (a.kind()) {
            case AXE, HAMMER -> Arms.AXE;
            case SPEAR -> Arms.SPEAR;
            case BOW -> Arms.BOW;
            default -> Arms.SWORD;
         });
      }

      return MADE.computeIfAbsent(guarded ? p.guarded : p.alone, Supplier::get);
   }

   static {
      put(Arms.SWORD, SwordStyle::new, SwordShieldStyle::new);
      put(Arms.AXE, AxeStyle::new, AxeShieldStyle::new);
      put(Arms.SPEAR, SpearStyle::new, SpearShieldStyle::new);
      put(Arms.BOW, BowStyle::new, BowStyle::new);
   }

   private record Pair(Supplier<Style> alone, Supplier<Style> guarded) {
   }
}
