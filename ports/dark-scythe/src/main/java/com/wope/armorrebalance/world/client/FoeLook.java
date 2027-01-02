package com.wope.armorrebalance.world.client;

import com.wope.armorrebalance.core.client.Buffers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.client.Glows;
import com.wope.armorrebalance.core.client.Mesh;
import com.wope.armorrebalance.core.skill.client.Draw;
import com.wope.armorrebalance.world.Body;
import com.wope.armorrebalance.world.Foe;
import java.io.BufferedReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class FoeLook<T extends Foe> extends EntityRenderer<T, FoeLook.State<T>> {
   private static final Map<Identifier, Motion> ALL = new HashMap<>();
   protected final Identifier id;

   public FoeLook(Context c, String mesh, double shadow) {
      super(c);
      this.id = Identifier.parse(mesh);
      this.shadowRadius = (float)shadow;
   }

   public static void reload() {
      ALL.clear();
   }

   public static Motion motion(Identifier id) {
      return ALL.computeIfAbsent(id, k -> {
         Optional<Resource> r = Minecraft.getInstance().getResourceManager().getResource(k.withPath("motion/" + k.getPath() + ".json"));
         if (r.isEmpty()) {
            LogUtils.getLogger().warn("There is no motion {}", k);
            return new Motion();
         } else {
            try {
               Motion var3;
               try (BufferedReader in = r.get().openAsReader()) {
                  var3 = Motion.read(in);
               }

               return var3;
            } catch (Exception var7) {
               LogUtils.getLogger().error("Bad motion {}", k, var7);
               return new Motion();
            }
         }
      });
   }

   protected float size(T e) {
      return 1.0F;
   }

   protected void more(T e, Motion.Frame f, float t) {
   }

   protected String over(T e) {
      return null;
   }

   protected float how(T e, float t) {
      return 0.0F;
   }

   protected void moved(T e, Map<String, Matrix4f> at, float t) {
   }

   protected boolean shows(T e, String bone) {
      return true;
   }

   protected int glow(T e) {
      return 0;
   }

   protected int getBlockLightLevel(T e, BlockPos p) {
      return Math.max(this.glow(e), super.getBlockLightLevel(e, p));
   }

   protected void beside(T e, Map<String, Matrix4f> at, float t, PoseStack pose, MultiBufferSource buffers, int light) {
   }

   protected float clock(T e, float t) {
      return Body.clock(e, t);
   }

   public Motion.Frame frame(T e, Motion m, float t) {
      Motion.Frame f = Body.frame(e, m, t, this.clock(e, t), this.over(e), this.how(e, t));
      this.more(e, f, t);
      return f;
   }

   @Override
   public FoeLook.State<T> createRenderState() {
      return new FoeLook.State<>();
   }

   @Override
   public void extractRenderState(T e, FoeLook.State<T> s, float t) {
      super.extractRenderState(e, s, t);
      s.foe = e;
      s.pt = t;
   }

   @Override
   public void submit(FoeLook.State<T> s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
      if (s.foe != null) {
         Buffers b = new Buffers();
         this.draw(s.foe, s.pt, pose, b, s.lightCoords);
         b.submit(out);
      }

      super.submit(s, pose, out, camera);
   }

   private static int overlay(Foe e) {
      return OverlayTexture.pack(0.0F, e.hurtTime > 0 || e.deathTime > 0);
   }

   private void draw(T e, float t, PoseStack pose, MultiBufferSource buffers, int light) {
      Mesh mesh = Mesh.get(this.id);
      Motion m = motion(this.id);
      List<String> names = mesh.bones.stream().map(bx -> bx.name).toList();
      Map<String, Vector3f> pivots = new HashMap<>();
      mesh.bones.forEach(bx -> pivots.put(bx.name, bx.pivot));
      Map<String, Matrix4f> at = m.rig(this.frame(e, m, t), names, pivots::get);
      this.moved(e, at, t);
      pose.pushPose();
      pose.rotateDegrees(Axis.YP, 180.0F - Mth.rotLerp(t, e.yBodyRotO, e.yBodyRot));
      pose.scale(this.size(e), this.size(e), this.size(e));
      if (e.isDeadOrDying() && !m.clips.containsKey("die")) {
         pose.rotateDegrees(Axis.XP, 90.0F * Mth.clamp((e.deathTime + t) / 14.0F, 0.0F, 1.0F));
      }

      pose.translate(-0.5, 0.0, -0.5);
      boolean seen = !e.isInvisible();
      int over = e.deathTime > 8 && m.clips.containsKey("die") ? OverlayTexture.NO_OVERLAY : overlay(e);
      if (seen) {
         VertexConsumer skin = buffers.getBuffer(RenderTypes.entityCutout(mesh.texture));

         for (Mesh.Bone bx : mesh.bones) {
            if (this.shows(e, bx.name)) {
               mesh.draw(bx, at.get(bx.name), false, pose, skin, light, over);
            }
         }

         if (mesh.glows) {
            VertexConsumer shine = buffers.getBuffer(Glows.of(mesh.glow));

            for (Mesh.Bone bxx : mesh.bones) {
               if (this.shows(e, bxx.name)) {
                  mesh.draw(bxx, at.get(bxx.name), true, pose, shine, 15728880, OverlayTexture.NO_OVERLAY);
               }
            }
         }

         this.beside(e, at, t, pose, buffers, light);
      }

      if (e.now() != null && m.clips.get(e.now().id) != null) {
         for (Motion.Trail r : m.clips.get(e.now().id).trails) {
            trail(m, m.clips.get(e.now().id), r, e.step() - 1 + t, names, pivots, pose, buffers);
         }
      }

      pose.popPose();
   }

   private static void trail(
      Motion m, Motion.Clip c, Motion.Trail r, float tick, List<String> names, Map<String, Vector3f> pivots, PoseStack pose, MultiBufferSource buffers
   ) {
      int n = 14;
      float back = 3.2F;
      if (!(tick < r.from()) && !(tick > r.to() + 3.2F)) {
         VertexConsumer vc = buffers.getBuffer(Draw.light(Draw.TRAIL));
         Vec3 a0 = null;
         Vec3 b0 = null;

         for (int i = 0; i <= 14; i++) {
            float at = Mth.clamp(tick - 3.2F * (14 - i) / 14.0F, r.from(), r.to());
            Matrix4f x = m.rig(m.at(c, at), names, pivots::get).get(r.bone());
            if (x == null) {
               return;
            }

            Vec3 a = of(x, r.a());
            Vec3 b = of(x, r.b());
            if (a0 != null) {
               float k = i / 14.0F;
               Draw.quad(pose.last(), vc, a0, b0, b, a, 0.12F, 0.0F, 0.9F, 1.0F, r.colour(), 0.6F * k * k);
            }

            a0 = a;
            b0 = b;
         }
      }
   }

   private static Vec3 of(Matrix4f m, Vector3f p) {
      Vector3f v = m.transformPosition(p, new Vector3f());
      return new Vec3(v.x / 16.0F, v.y / 16.0F, v.z / 16.0F);
   }

   public static final class State<T> extends EntityRenderState {
      public T foe;
      public float pt;
   }
}
