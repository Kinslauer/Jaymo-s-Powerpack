package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Keeps the corners that are drawn, by render type, and hands them to the game in one go. The game draws later than it
 * collects, so everything is written down already moved and turned, and handed on with an untouched pose.
 */
public final class Buffers implements MultiBufferSource {
   private final Map<RenderType, Recorder> types = new LinkedHashMap<>();

   @Override
   public VertexConsumer getBuffer(RenderType type) {
      return this.types.computeIfAbsent(type, t -> new Recorder(Glows.adds(t)));
   }

   /** Gives all that was drawn to the game, which draws it in its own time. */
   public void submit(OrderedSubmitNodeCollector out) {
      for (Map.Entry<RenderType, Recorder> e : this.types.entrySet()) {
         Recorder r = e.getValue();
         if (r.n > 0) {
            out.submitCustomGeometry(new PoseStack(), e.getKey(), (at, vc) -> r.play(vc));
         }
      }
      this.types.clear();
   }

   private static final class Recorder implements VertexConsumer {
      private static final int FLOATS = 8;
      private static final int INTS = 3;
      private final boolean adds;
      private float[] f = new float[FLOATS * 64];
      private int[] i = new int[INTS * 64];
      private int n;

      Recorder(boolean adds) {
         this.adds = adds;
      }

      @Override
      public VertexConsumer addVertex(float x, float y, float z) {
         if ((this.n + 1) * FLOATS > this.f.length) {
            this.f = Arrays.copyOf(this.f, this.f.length * 2);
            this.i = Arrays.copyOf(this.i, this.i.length * 2);
         }
         int a = this.n * FLOATS;
         this.f[a] = x;
         this.f[a + 1] = y;
         this.f[a + 2] = z;
         this.f[a + 3] = 0.0F;
         this.f[a + 4] = 0.0F;
         this.f[a + 5] = 0.0F;
         this.f[a + 6] = 1.0F;
         this.f[a + 7] = 0.0F;
         int b = this.n * INTS;
         this.i[b] = -1;
         this.i[b + 1] = OverlayTexture.NO_OVERLAY;
         this.i[b + 2] = 15728880;
         this.n++;
         return this;
      }

      private int floats() {
         return (this.n - 1) * FLOATS;
      }

      private int ints() {
         return (this.n - 1) * INTS;
      }

      @Override
      public VertexConsumer setColor(int r, int g, int b, int a) {
         return this.setColor(a << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF);
      }

      @Override
      public VertexConsumer setColor(int argb) {
         if (this.adds) {
            // light that is added takes no notice of how see-through it is, so that goes into the colour
            int a = argb >>> 24;
            argb = 0xFF000000 | (argb >> 16 & 0xFF) * a / 255 << 16 | (argb >> 8 & 0xFF) * a / 255 << 8 | (argb & 0xFF) * a / 255;
         }
         this.i[this.ints()] = argb;
         return this;
      }

      @Override
      public VertexConsumer setUv(float u, float v) {
         int a = this.floats();
         this.f[a + 3] = u;
         this.f[a + 4] = v;
         return this;
      }

      @Override
      public VertexConsumer setUv1(int u, int v) {
         this.i[this.ints() + 1] = u & 0xFFFF | v << 16;
         return this;
      }

      @Override
      public VertexConsumer setUv2(int u, int v) {
         this.i[this.ints() + 2] = u & 0xFFFF | v << 16;
         return this;
      }

      @Override
      public VertexConsumer setUv3(float u, float v) {
         return this;
      }

      @Override
      public VertexConsumer setNormal(float x, float y, float z) {
         int a = this.floats();
         this.f[a + 5] = x;
         this.f[a + 6] = y;
         this.f[a + 7] = z;
         return this;
      }

      @Override
      public VertexConsumer setLineWidth(float w) {
         return this;
      }

      void play(VertexConsumer vc) {
         for (int k = 0; k < this.n; k++) {
            int a = k * FLOATS;
            int b = k * INTS;
            vc.addVertex(
               this.f[a], this.f[a + 1], this.f[a + 2], this.i[b], this.f[a + 3], this.f[a + 4], this.i[b + 1], this.i[b + 2], this.f[a + 5], this.f[a + 6], this.f[a + 7]
            );
         }
      }
   }
}
