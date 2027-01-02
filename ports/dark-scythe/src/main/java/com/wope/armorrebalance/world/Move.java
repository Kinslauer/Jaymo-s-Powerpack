package com.wope.armorrebalance.world;

import java.util.function.Predicate;
import net.minecraft.world.entity.LivingEntity;

public final class Move {
   public final String id;
   public final int length;
   public final Move.Does does;
   int locks;
   int wait = 40;
   int weight = 10;
   int phase;
   double near = 0.0;
   double far = 3.0;
   boolean firm;
   boolean asked;
   Predicate<Foe> when = f -> true;

   public Move(String id, int length, Move.Does does) {
      this.id = id;
      this.length = length;
      this.does = does;
      this.locks = length / 3;
   }

   public Move reach(double near, double far) {
      this.near = near;
      this.far = far;
      return this;
   }

   public Move locks(int tick) {
      this.locks = tick;
      return this;
   }

   public Move every(double seconds) {
      this.wait = (int)Math.round(seconds * 20.0);
      return this;
   }

   public Move often(int weight) {
      this.weight = weight;
      return this;
   }

   public Move from(int phase) {
      this.phase = phase;
      return this;
   }

   public Move when(Predicate<Foe> when) {
      this.when = when;
      return this;
   }

   public Move firm() {
      this.firm = true;
      return this;
   }

   public Move asked() {
      this.asked = true;
      return this;
   }

   @FunctionalInterface
   public interface Does {
      void at(Foe var1, int var2, LivingEntity var3);
   }
}
