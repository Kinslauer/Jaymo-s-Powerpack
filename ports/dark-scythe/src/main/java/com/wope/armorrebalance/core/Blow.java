package com.wope.armorrebalance.core;

public record Blow(float power, float wide, float far, Blow.Hurt hurt, float impact, float shove, int rest) {
   public static Blow slash(double power, double wide, double impact, double shove, int rest) {
      return new Blow((float)power, (float)wide, 0.0F, Blow.Hurt.SLASH, (float)impact, (float)shove, rest);
   }

   public static Blow pierce(double power, double wide, double far, double impact, double shove, int rest) {
      return new Blow((float)power, (float)wide, (float)far, Blow.Hurt.PIERCE, (float)impact, (float)shove, rest);
   }

   public static Blow blunt(double power, double wide, double impact, double shove, int rest) {
      return new Blow((float)power, (float)wide, 0.0F, Blow.Hurt.BLUNT, (float)impact, (float)shove, rest);
   }

   public static enum Hurt {
      SLASH,
      PIERCE,
      BLUNT;
   }
}
