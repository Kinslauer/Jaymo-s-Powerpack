package com.wope.armorrebalance.world.client;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.wope.armorrebalance.core.client.Mesh;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Function;
import net.minecraft.util.Util;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.RenderStateShard.ShaderStateShard;
import net.minecraft.client.renderer.RenderStateShard.TextureStateShard;
import net.minecraft.client.renderer.RenderType.CompositeState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class Veil extends RenderType {
   private static final Function<Identifier, RenderType> DEEP = Util.memoize(t -> make("_deep", RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER, t, true));
   private static final Function<Identifier, RenderType> PALE = Util.memoize(t -> make("_pale", RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER, t, false));
   private static final Function<Identifier, RenderType> FULL = Util.memoize(t -> make("_full", RENDERTYPE_ENTITY_TRANSLUCENT_SHADER, t, false));

   private Veil() {
      super("", DefaultVertexFormat.NEW_ENTITY, Mode.QUADS, 0, false, false, () -> {}, () -> {});
   }

   private static RenderType make(String name, ShaderStateShard shader, Identifier t, boolean deep) {
      return create(
         "armorrebalance" + name,
         DefaultVertexFormat.NEW_ENTITY,
         Mode.QUADS,
         1536,
         false,
         false,
         CompositeState.builder()
            .setShaderState(shader)
            .setTextureState(new TextureStateShard(t, false, false))
            .setTransparencyState(deep ? NO_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
            .setCullState(NO_CULL)
            .setLightmapState(LIGHTMAP)
            .setOverlayState(OVERLAY)
            .setLayeringState(deep ? NO_LAYERING : VIEW_OFFSET_Z_LAYERING)
            .setWriteMaskState(deep ? DEPTH_WRITE : COLOR_WRITE)
            .createCompositeState(false)
      );
   }

   private static boolean whole(Veil.Of v, Vector3f[] p) {
      if (!(v.body < 0.99F) && !(v.all < 0.99F)) {
         for (Vector3f q : p) {
            if (v.at(q.y) < 0.99F) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public static void draw(Mesh mesh, Map<Mesh.Bone, Veil.Of> bones, Map<String, Matrix4f> at, PoseStack pose, MultiBufferSource buffers, int light, int over) {
      pass(mesh, bones, at, pose, buffers.getBuffer(RenderTypes.entityCutout(mesh.texture)), 0, light, over);
      pass(mesh, bones, at, pose, buffers.getBuffer(DEEP.apply(mesh.texture)), 1, light, over);
      pass(mesh, bones, at, pose, buffers.getBuffer(PALE.apply(mesh.id.withPath("textures/ghost/" + mesh.id.getPath() + ".png"))), 2, 15728880, over);
      pass(mesh, bones, at, pose, buffers.getBuffer(FULL.apply(mesh.texture)), 3, light, over);
      if (mesh.glows) {
         pass(mesh, bones, at, pose, buffers.getBuffer(PALE.apply(mesh.glow)), 4, 15728880, OverlayTexture.NO_OVERLAY);
      }
   }

   private static void pass(Mesh mesh, Map<Mesh.Bone, Veil.Of> bones, Map<String, Matrix4f> at, PoseStack pose, VertexConsumer vc, int n, int light, int over) {
      Matrix4f m = pose.last().pose();
      Matrix3f nm = pose.last().normal();
      Vector3f[] p = new Vector3f[]{new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
      Vector3f side = new Vector3f();
      Vector3f w = new Vector3f();

      for (Entry<Mesh.Bone, Veil.Of> b : bones.entrySet()) {
         Veil.Of v = b.getValue();
         if (!(v.all < 0.01F) && (n != 2 || !(v.body > 0.99F)) && (n != 3 || !(v.body < 0.01F))) {
            Matrix4f pre = at.get(b.getKey().name);

            for (Mesh.Quad q : b.getKey().quads) {
               if (n != 4 || q.glows()) {
                  float most = 0.0F;

                  for (int i = 0; i < 4; i++) {
                     p[i].set(q.pos()[i]);
                     if (pre != null) {
                        pre.transformPosition(p[i]);
                     }

                     most = Math.max(most, v.at(p[i].y));
                  }

                  boolean whole = whole(v, p);
                  if ((n == 0 == whole || n == 4) && (n != 1 || !(most < 0.3F)) && !(most < 0.02F)) {
                     side.set(q.normal());
                     if (pre != null) {
                        pre.transformDirection(side);
                     }

                     side.mul(nm).normalize();

                     for (int i = 0; i < 4; i++) {
                        float a = n < 2 ? 1.0F : v.at(p[i].y) * (n == 2 ? 1.0F - v.body : (n == 3 ? v.body : 1.0F));
                        m.transformPosition(p[i].x / 16.0F, p[i].y / 16.0F, p[i].z / 16.0F, w);
                        vc.addVertex(w.x, w.y, w.z, 16777215 | (int)(255.0F * a) << 24, q.uv()[i * 2], q.uv()[i * 2 + 1], over, light, side.x, side.y, side.z);
                     }
                  }
               }
            }
         }
      }
   }

   public record Of(float body, float all, float low, float high) {
      float at(float y) {
         return this.high <= this.low ? this.all : this.all * Mth.clamp((y - this.low) / (this.high - this.low), 0.0F, 1.0F);
      }
   }
}
