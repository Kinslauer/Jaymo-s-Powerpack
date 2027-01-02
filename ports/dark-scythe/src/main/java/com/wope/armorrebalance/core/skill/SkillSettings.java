package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Settings;

public final class SkillSettings {
   private static final Settings.Value<Boolean> BAR = Settings.own("ability_bar", true);
   private static final Settings.Value<Integer> X = Settings.own("ability_bar_x", 0);
   private static final Settings.Value<Integer> Y = Settings.own("ability_bar_y", 0);
   private static final Settings.Value<Boolean> SHAKE = Settings.own("ability_shake", true);
   private static final Settings.Value<Double> POWER = Settings.own("ability_power", 1.0);
   private static final Settings.Value<Double> WAIT = Settings.own("ability_wait", 1.0);
   private static final Settings.Value<Double> FILL = Settings.own("ability_ultimate", 1.0);

   private SkillSettings() {
   }

   /** Called before the file is read, so that these are among what it holds. */
   public static void ready() {
   }

   public static double power() {
      return POWER.get();
   }

   public static double waits() {
      return WAIT.get();
   }

   public static double fills() {
      return FILL.get();
   }

   public static boolean bar() {
      return BAR.get();
   }

   public static boolean shakes() {
      return SHAKE.get();
   }

   public static int x() {
      return X.get();
   }

   public static int y() {
      return Y.get();
   }
}
