package com.wope.armorrebalance.core;

public final class Tricks {
   public static final int SLIDE_TIME = 18;
   public static final int BASH_REST = 16;
   public static final int ROLL_TIME = 10;
   private static final double[] ROLL = new double[]{0.6, 0.58, 0.54, 0.48, 0.4, 0.31, 0.22, 0.15, 0.1, 0.07, 0.05};

   private Tricks() {
   }

   public static double slide(int t) {
      double k = Math.max(0.0, 1.0 - t / 18.0);
      return 0.2 + 0.42 * k * (2.0 - k);
   }

   public static double roll(int t) {
      return t < 0 ? ROLL[0] : (t >= ROLL.length ? 0.0 : ROLL[t]);
   }
}
