package com.wope.armorrebalance.core.skill;

public record Look(int main, int light, int dark, int bits) {
   public static final int RUNE = 0;
   public static final int SPLINTER = 1;
   public static final int LEAF = 2;
   public static final int SPARK = 3;
   public static final int FLAKE = 4;
   public static final int STAR = 5;
   public static final int DROP = 6;
   public static final int PUFF = 7;

   public Look with(int bits) {
      return new Look(this.main, this.light, this.dark, bits);
   }
}
