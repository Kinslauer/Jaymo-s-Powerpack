package com.wope.darkscythe;

import com.wope.armorrebalance.core.Settings;

/** What the suit may do to the world. */
public final class Rules {
   /** Monsters don't attack one in the whole suit first. Never bosses, nor the types in the tag darkscythe:fears_no_death. */
   private static final Settings.Value<Boolean> PEACE = Settings.own("monsters_keep_the_peace", true);
   private static final Settings.Value<Boolean> FEAR = Settings.own("villagers_are_afraid", true);
   private static final Settings.Value<Boolean> BELL = Settings.own("bell_tolls", true);
   private static final Settings.Value<Boolean> RISEN = Settings.own("skeletons_rise", true);
   private static final Settings.Value<Boolean> GIANT = Settings.own("giant_comes", true);

   private Rules() {
   }

   static void ready() {
   }

   static boolean peace() {
      return PEACE.get();
   }

   static boolean fear() {
      return FEAR.get();
   }

   static boolean bell() {
      return BELL.get();
   }

   static boolean risen() {
      return RISEN.get();
   }

   static boolean giant() {
      return GIANT.get();
   }
}
