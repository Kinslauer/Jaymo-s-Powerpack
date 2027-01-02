package com.wope.armorrebalance.core;

public record Moveset(Blow[] chain, Blow rush, Blow plunge, Blow riposte, Blow heavy, Blow bash) {
   public static final int RUSH = 20;
   public static final int PLUNGE = 21;
   public static final int RIPOSTE = 22;
   public static final int HEAVY = 23;
   public static final int BASH = 24;
   public static final int DIG = 25;
   public static final int GATHER = 14;
   public static final float GATHERED = 1.6F;
   public static final Moveset SWORD_SHIELD = new Moveset(
      new Blow[]{
         Blow.slash(0.75, 50.0, 8.0, 0.45, 8),
         Blow.slash(0.75, 65.0, 8.0, 0.45, 8),
         Blow.pierce(0.9, 16.0, 0.3, 10.0, 0.6, 9),
         Blow.slash(1.5, 60.0, 20.0, 1.25, 12)
      },
      Blow.slash(1.25, 40.0, 14.0, 1.0, 9),
      Blow.slash(1.6, 35.0, 20.0, 1.0, 9),
      Blow.slash(2.0, 70.0, 12.0, 1.1, 10),
      Blow.slash(1.6, 45.0, 24.0, 1.4, 11),
      Blow.blunt(0.3, 45.0, 18.0, 1.7, 10)
   );
   public static final Moveset SWORD = new Moveset(
      new Blow[]{
         Blow.slash(0.8, 55.0, 9.0, 0.45, 8), Blow.slash(0.8, 70.0, 9.0, 0.45, 8), Blow.slash(0.95, 40.0, 11.0, 0.6, 9), Blow.slash(1.6, 75.0, 22.0, 1.25, 13)
      },
      Blow.slash(1.3, 45.0, 15.0, 1.0, 9),
      Blow.slash(1.7, 35.0, 22.0, 1.0, 10),
      Blow.slash(2.0, 60.0, 12.0, 1.1, 10),
      Blow.slash(1.7, 50.0, 26.0, 1.4, 12),
      Blow.blunt(0.3, 45.0, 18.0, 1.7, 10)
   );
   public static final Moveset AXE_SHIELD = new Moveset(
      new Blow[]{Blow.slash(0.8, 40.0, 12.0, 0.55, 11), Blow.slash(0.8, 60.0, 12.0, 0.55, 11), Blow.slash(1.45, 30.0, 26.0, 1.1, 15)},
      Blow.slash(1.25, 40.0, 18.0, 1.0, 12),
      Blow.slash(1.6, 35.0, 26.0, 1.0, 12),
      Blow.slash(2.0, 45.0, 14.0, 1.1, 13),
      Blow.slash(1.6, 35.0, 34.0, 1.5, 14),
      Blow.blunt(0.25, 45.0, 20.0, 1.7, 11)
   );
   public static final Moveset AXE = new Moveset(
      new Blow[]{Blow.slash(0.85, 50.0, 13.0, 0.55, 11), Blow.slash(0.85, 70.0, 13.0, 0.55, 11), Blow.slash(1.6, 35.0, 28.0, 1.1, 15)},
      Blow.slash(1.3, 60.0, 19.0, 1.0, 12),
      Blow.slash(1.7, 35.0, 28.0, 1.0, 12),
      Blow.slash(2.0, 55.0, 14.0, 1.1, 13),
      Blow.slash(1.7, 80.0, 36.0, 1.5, 15),
      Blow.blunt(0.25, 45.0, 20.0, 1.7, 11)
   );
   public static final Moveset SPEAR = new Moveset(
      new Blow[]{
         Blow.pierce(0.75, 11.0, 0.0, 7.0, 0.5, 9),
         Blow.pierce(0.75, 11.0, 0.0, 7.0, 0.5, 9),
         Blow.slash(0.8, 80.0, 11.0, 0.7, 11),
         Blow.pierce(1.5, 12.0, 0.4, 18.0, 1.3, 13)
      },
      Blow.pierce(1.35, 12.0, 0.3, 15.0, 1.2, 11),
      Blow.pierce(1.7, 25.0, 0.0, 22.0, 0.8, 11),
      Blow.pierce(2.0, 14.0, 0.3, 12.0, 1.1, 11),
      Blow.pierce(1.7, 13.0, 0.5, 26.0, 1.6, 13),
      Blow.blunt(0.3, 40.0, 18.0, 1.7, 10)
   );
   public static final Moveset SPEAR_SHIELD = new Moveset(
      new Blow[]{Blow.pierce(0.75, 11.0, 0.0, 7.0, 0.5, 9), Blow.pierce(0.75, 11.0, 0.0, 7.0, 0.5, 9), Blow.pierce(1.4, 14.0, 0.2, 17.0, 1.2, 13)},
      Blow.pierce(1.3, 12.0, 0.2, 15.0, 1.2, 11),
      Blow.pierce(1.6, 25.0, 0.0, 20.0, 0.8, 11),
      Blow.pierce(2.0, 14.0, 0.2, 12.0, 1.1, 11),
      Blow.pierce(1.6, 13.0, 0.4, 25.0, 1.5, 13),
      Blow.blunt(0.3, 45.0, 18.0, 1.7, 10)
   );
   public static final Moveset FISTS = new Moveset(
      new Blow[]{
         Blow.blunt(0.8, 12.0, 4.0, 0.3, 6), Blow.blunt(1.0, 12.0, 6.0, 0.45, 7), Blow.blunt(1.3, 16.0, 9.0, 0.7, 8), Blow.blunt(2.0, 14.0, 16.0, 1.9, 12)
      },
      Blow.blunt(2.5, 16.0, 22.0, 2.4, 14),
      Blow.blunt(2.5, 25.0, 18.0, 1.0, 11),
      null,
      null,
      null
   );
   public static final Moveset BOW = new Moveset(
      new Blow[]{Blow.blunt(2.5, 50.0, 16.0, 1.7, 9), Blow.blunt(2.5, 60.0, 16.0, 1.7, 9)},
      Blow.blunt(3.5, 40.0, 22.0, 2.2, 11),
      Blow.blunt(4.0, 35.0, 20.0, 1.6, 11),
      Blow.blunt(4.0, 60.0, 20.0, 2.2, 10),
      null,
      null
   );

   public Blow of(int code) {
      return switch (code) {
         case 20 -> this.rush;
         case 21 -> this.plunge;
         case 22 -> this.riposte;
         case 23 -> this.heavy;
         case 24 -> this.bash;
         default -> code >= 0 && code < this.chain.length ? this.chain[code] : null;
      };
   }

   public boolean strong(int code) {
      return code == this.chain.length - 1 || code >= 21 && code <= 23;
   }
}
