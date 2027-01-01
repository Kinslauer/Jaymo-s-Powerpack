package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

record Tint(VertexConsumer to, float r, float g, float b) implements VertexConsumer {
   static VertexConsumer of(VertexConsumer to, int colour) {
      return (VertexConsumer)(colour == 16777215 ? to : new Tint(to, (colour >> 16 & 0xFF) / 255.0F, (colour >> 8 & 0xFF) / 255.0F, (colour & 0xFF) / 255.0F));
   }

   static VertexConsumer of(VertexConsumer to, float r, float g, float b) {
      return (VertexConsumer)(r == 1.0F && g == 1.0F && b == 1.0F ? to : new Tint(to, r, g, b));
   }

   public VertexConsumer addVertex(float x, float y, float z) {
      this.to.addVertex(x, y, z);
      return this;
   }

   public VertexConsumer setColor(int red, int green, int blue, int alpha) {
      this.to.setColor((int)(red * this.r), (int)(green * this.g), (int)(blue * this.b), alpha);
      return this;
   }

   public VertexConsumer setUv(float u, float v) {
      this.to.setUv(u, v);
      return this;
   }

   public VertexConsumer setUv1(int u, int v) {
      this.to.setUv1(u, v);
      return this;
   }

   public VertexConsumer setUv2(int u, int v) {
      this.to.setUv2(u, v);
      return this;
   }

   public VertexConsumer setNormal(float x, float y, float z) {
      this.to.setNormal(x, y, z);
      return this;
   }
}
