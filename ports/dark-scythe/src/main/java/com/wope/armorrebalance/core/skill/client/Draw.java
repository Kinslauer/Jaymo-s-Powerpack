package com.wope.armorrebalance.core.skill.client;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.client.Glows;
import com.wope.armorrebalance.core.client.Mesh;
import java.util.function.Function;
import net.minecraft.util.Util;
import net.minecraft.client.Camera;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.RenderStateShard.TextureStateShard;
import net.minecraft.client.renderer.RenderStateShard.TransparencyStateShard;
import net.minecraft.client.renderer.RenderType.CompositeState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Draw {
   public static final Identifier HALO = fx("halo");
   public static final Identifier FLAME = fx("flame");
   public static final Identifier RING = fx("ring");
   public static final Identifier BEAM = fx("beam");
   public static final Identifier TRAIL = fx("trail");
   public static final Identifier SWIRL = fx("swirl");
   public static final Identifier CORE = fx("core");
   public static final Identifier WAVE = fx("wave");
   public static final Identifier RAYS = fx("rays");
   public static final Identifier CIRCLE = fx("circle");
   public static final Identifier STAR = fx("star");
   private static final double SOFT = 0.85;
   public static final int FLAMES = 6;
   public static final int BRIGHT = 15728880;
   private static final Quaternionf VIEW = new Quaternionf();

   private Draw() {
   }

   static void sees(Camera c) {
      VIEW.set(c.rotation());
   }

   public static Identifier fx(String id) {
      int i = id.indexOf(58);
      return i < 0
         ? Core.rl("textures/fx/" + id + ".png")
         : Identifier.fromNamespaceAndPath(id.substring(0, i), "textures/fx/" + id.substring(i + 1) + ".png");
   }

   public static RenderType light(Identifier t) {
      return Draw.Types.LIGHT.apply(t);
   }

   public static RenderType veil(Identifier t) {
      return Draw.Types.VEIL.apply(t);
   }

   public static void point(Pose at, VertexConsumer vc, double x, double y, double z, float u, float v, int rgb, float a) {
      point(at.pose(), vc, x, y, z, u, v, rgb, a);
   }

   public static void point(Matrix4f at, VertexConsumer vc, double x, double y, double z, float u, float v, int rgb, float a) {
      vc.addVertex(at, (float)x, (float)y, (float)z)
         .setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, (int)(Math.max(0.0F, Math.min(1.0F, a)) * 255.0F))
         .setUv(u, v)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(15728880)
         .setNormal(0.0F, 1.0F, 0.0F);
   }

   public static void quad(Pose at, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int rgb, float alpha) {
      point(at, vc, a.x, a.y, a.z, u0, v0, rgb, alpha);
      point(at, vc, b.x, b.y, b.z, u1, v0, rgb, alpha);
      point(at, vc, c.x, c.y, c.z, u1, v1, rgb, alpha);
      point(at, vc, d.x, d.y, d.z, u0, v1, rgb, alpha);
   }

   public static void sprite(PoseStack pose, VertexConsumer vc, float size, float turn, int rgb, float alpha) {
      sprite(pose, vc, size, turn, 0.0F, 0.0F, 1.0F, 1.0F, rgb, alpha);
   }

   public static void sprite(PoseStack pose, VertexConsumer vc, float size, float turn, float u0, float v0, float u1, float v1, int rgb, float alpha) {
      Matrix4f m = pose.last().pose();
      Vector3f at = m.transformPosition(new Vector3f());
      rgb = mix(0, rgb, 0.85);
      float k = m.getScale(new Vector3f()).x * size;
      float c = (float)Math.cos(turn) * k;
      float s = (float)Math.sin(turn) * k;
      float[][] w = new float[][]{{-c - s, c - s, u0, v0}, {c - s, c + s, u1, v0}, {c + s, s - c, u1, v1}, {s - c, -c - s, u0, v1}};
      Vector3f offset = new Vector3f();

      for (float[] f : w) {
         offset.set(f[0], f[1], 0.0F).rotate(VIEW);
         vc.addVertex(at.x + offset.x, at.y + offset.y, at.z + offset.z)
            .setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, (int)(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F))
            .setUv(f[2], f[3])
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(15728880)
            .setNormal(0.0F, 1.0F, 0.0F);
      }
   }

   public static void halo(PoseStack pose, MultiBufferSource buffers, int rgb, float size, float strength) {
      sprite(pose, buffers.getBuffer(light(HALO)), size, 0.0F, rgb, strength);
   }

   public static void flat(PoseStack pose, MultiBufferSource buffers, Identifier tex, double r, float turn, int rgb, float alpha, boolean add) {
      if (!(alpha <= 0.01F) && !(r <= 0.0)) {
         VertexConsumer vc = buffers.getBuffer(add ? light(tex) : veil(tex));
         pose.pushPose();
         pose.rotate(Axis.YP, turn);
         quad(pose.last(), vc, new Vec3(-r, 0.0, -r), new Vec3(r, 0.0, -r), new Vec3(r, 0.0, r), new Vec3(-r, 0.0, r), 0.0F, 0.0F, 1.0F, 1.0F, rgb, alpha);
         pose.popPose();
      }
   }

   public static void upright(PoseStack pose, VertexConsumer vc, double w, double h, float u0, float v0, float u1, float v1, int rgb, float alpha) {
      quad(pose.last(), vc, new Vec3(-w, h, 0.0), new Vec3(w, h, 0.0), new Vec3(w, -h, 0.0), new Vec3(-w, -h, 0.0), u0, v0, u1, v1, rgb, alpha);
   }

   public static void strip(Pose at, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 eye, double wa, double wb, float v0, float v1, int rgb, float alphaA, float alphaB) {
      Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5).subtract(eye));
      if (!(side.lengthSqr() < 1.0E-9)) {
         side = side.normalize();
         Vec3 p = side.scale(wa);
         Vec3 q = side.scale(wb);
         point(at, vc, a.x - p.x, a.y - p.y, a.z - p.z, 0.0F, v0, rgb, alphaA);
         point(at, vc, a.x + p.x, a.y + p.y, a.z + p.z, 1.0F, v0, rgb, alphaA);
         point(at, vc, b.x + q.x, b.y + q.y, b.z + q.z, 1.0F, v1, rgb, alphaB);
         point(at, vc, b.x - q.x, b.y - q.y, b.z - q.z, 0.0F, v1, rgb, alphaB);
      }
   }

   public static void flame(PoseStack pose, VertexConsumer vc, double w, double h, int frame, int rgb, float alpha) {
      float u0 = Math.floorMod(frame, 6) / 6.0F;
      float u1 = u0 + 0.16666667F;
      Pose at = pose.last();
      quad(at, vc, new Vec3(-w, h, 0.0), new Vec3(w, h, 0.0), new Vec3(w, 0.0, 0.0), new Vec3(-w, 0.0, 0.0), u0, 0.0F, u1, 1.0F, rgb, alpha);
      quad(at, vc, new Vec3(0.0, h, -w), new Vec3(0.0, h, w), new Vec3(0.0, 0.0, w), new Vec3(0.0, 0.0, -w), u0, 0.0F, u1, 1.0F, rgb, alpha);
   }

   public static void tube(
      PoseStack pose, MultiBufferSource buffers, Identifier tex, double r, double h, float turn, float up, int rgb, float low, float high
   ) {
      tube(pose, buffers.getBuffer(light(tex)), r, h, turn, up, rgb, low, high);
   }

   public static void tube(PoseStack pose, VertexConsumer vc, double r, double h, float turn, float up, int rgb, float low, float high) {
      Pose at = pose.last();
      int n = 12;

      for (int i = 0; i < n; i++) {
         double a = turn + (Math.PI * 2) * i / n;
         double b = turn + (Math.PI * 2) * (i + 1) / n;
         float u0 = i % 4 / 4.0F;
         float u1 = u0 + 0.25F;
         float v = (float)(h / 4.0);
         point(at, vc, Math.cos(a) * r, h, Math.sin(a) * r, u0, up, rgb, high);
         point(at, vc, Math.cos(b) * r, h, Math.sin(b) * r, u1, up, rgb, high);
         point(at, vc, Math.cos(b) * r, 0.0, Math.sin(b) * r, u1, up + v, rgb, low);
         point(at, vc, Math.cos(a) * r, 0.0, Math.sin(a) * r, u0, up + v, rgb, low);
      }
   }

   public static void crescent(Pose at, VertexConsumer vc, Vec3 ahead, Vec3 side, double r, double arc, float head, int rgb, float alpha) {
      int n = 16;

      for (int i = 0; i < n; i++) {
         double[] f = new double[]{(double)i / n, (double)(i + 1) / n};
         Vec3[] in = new Vec3[2];
         Vec3[] out = new Vec3[2];
         float[] a = new float[2];

         for (int j = 0; j < 2; j++) {
            double w = (f[j] - 0.5) * arc;
            double thick = Math.sin(Math.PI * Math.max(0.02, Math.min(0.98, f[j])));
            Vec3 d = ahead.scale(Math.cos(w)).add(side.scale(Math.sin(w)));
            out[j] = d.scale(r);
            in[j] = d.scale(r * (1.0 - 0.42 * thick));
            double behind = head - f[j];
            a[j] = behind < 0.0 ? 0.0F : (float)(alpha * Math.max(0.0, 1.0 - behind * 1.15) * Math.min(1.0, thick * 3.0));
         }

         point(at, vc, out[0].x, out[0].y, out[0].z, 0.5F, 0.5F, rgb, a[0]);
         point(at, vc, out[1].x, out[1].y, out[1].z, 0.5F, 0.5F, rgb, a[1]);
         point(at, vc, in[1].x, in[1].y, in[1].z, 0.02F, 0.5F, rgb, a[1]);
         point(at, vc, in[0].x, in[0].y, in[0].z, 0.02F, 0.5F, rgb, a[0]);
      }
   }

   public static void mesh(PoseStack pose, MultiBufferSource buffers, String name, Vector3f middle, float size, int light) {
      Mesh m = Mesh.get(name);
      pose.pushPose();
      pose.scale(size, size, size);
      pose.translate(-middle.x / 16.0F, -middle.y / 16.0F, -middle.z / 16.0F);

      for (Mesh.Bone b : m.bones) {
         m.draw(b, null, false, pose, buffers.getBuffer(RenderTypes.entityCutout(m.texture)), light, OverlayTexture.NO_OVERLAY);
      }

      if (m.glows) {
         for (Mesh.Bone b : m.bones) {
            m.draw(b, null, true, pose, buffers.getBuffer(Glows.of(m.glow)), 15728880, OverlayTexture.NO_OVERLAY);
         }
      }

      pose.popPose();
   }

   public static void along(PoseStack pose, Vec3 way) {
      Vec3 d = way.normalize();
      pose.rotate(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float)d.x, (float)d.y, (float)d.z));
   }

   public static int mix(int a, int b, double k) {
      int r = 0;

      for (int i = 0; i < 24; i += 8) {
         r |= (int)((a >> i & 0xFF) + ((b >> i & 0xFF) - (a >> i & 0xFF)) * k) << i;
      }

      return r;
   }

   public static float smooth(double t) {
      t = Math.max(0.0, Math.min(1.0, t));
      return (float)(t * t * (3.0 - 2.0 * t));
   }

   private static final class Types extends RenderType {
      static final Function<Identifier, RenderType> LIGHT = Util.memoize(t -> make("light", t, LIGHTNING_TRANSPARENCY));
      static final Function<Identifier, RenderType> VEIL = Util.memoize(t -> make("veil", t, TRANSLUCENT_TRANSPARENCY));

      private Types() {
         super("", DefaultVertexFormat.NEW_ENTITY, Mode.QUADS, 0, false, false, () -> {}, () -> {});
      }

      private static RenderType make(String name, Identifier t, TransparencyStateShard mix) {
         return create(
            "armorrebalance_" + name,
            DefaultVertexFormat.NEW_ENTITY,
            Mode.QUADS,
            512,
            false,
            name.equals("veil"),
            CompositeState.builder()
               .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
               .setTextureState(new TextureStateShard(t, false, false))
               .setTransparencyState(mix)
               .setCullState(NO_CULL)
               .setWriteMaskState(COLOR_WRITE)
               .setOverlayState(OVERLAY)
               .createCompositeState(false)
         );
      }
   }
}
