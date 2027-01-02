package com.wope.armorrebalance.gear;

import net.minecraft.resources.Identifier;

public final class Shape {
   public final Identifier mesh;
   public float x = 8.0F;
   public float y;
   public float z = 8.0F;
   public float size = 0.62F;
   public float root = 8.0F;
   public float tip = 22.0F;
   public float near;
   public float butt = 6.0F;
   public int colour = 15791359;
   public float back;
   public float up;
   public float pull;
   public float[] limbs = new float[]{8.5F, 9.0F, 7.5F, 16.0F, 1.5F, 22.5F};
   public boolean sided;

   public Shape(Identifier mesh) {
      this.mesh = mesh;
   }

   public static Shape of(String mod, String name) {
      return new Shape(Identifier.fromNamespaceAndPath(mod, name));
   }

   public Shape grip(double x, double y, double z) {
      this.x = (float)x;
      this.y = (float)y;
      this.z = (float)z;
      return this;
   }

   public Shape size(double s) {
      this.size = (float)s;
      return this;
   }

   public Shape edge(double root, double tip, double near) {
      this.root = (float)root;
      this.tip = (float)tip;
      this.near = (float)near;
      return this;
   }

   public Shape butt(double b) {
      this.butt = (float)b;
      return this;
   }

   public Shape colour(int c) {
      this.colour = c;
      return this;
   }

   public Shape bow(double back, double up, double pull) {
      this.back = (float)back;
      this.up = (float)up;
      this.pull = (float)pull;
      return this;
   }

   public Shape limbs(double x, double y, double tipX, double tipY, double endX, double endY) {
      this.limbs = new float[]{(float)x, (float)y, (float)tipX, (float)tipY, (float)endX, (float)endY};
      return this;
   }

   public Shape sided() {
      this.sided = true;
      return this;
   }
}
