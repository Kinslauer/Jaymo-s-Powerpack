package com.wope.armorrebalance.core.client;

import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Hands {
   private static final Spring swayX = new Spring(0.2F, 0.72F);
   private static final Spring swayY = new Spring(0.2F, 0.72F);
   private static float yawWas;
   private static float pitchWas;

   private Hands() {
   }

   static void tick(LocalPlayer p) {
      float dy = Mth.wrapDegrees(p.getYRot() - yawWas);
      float dp = p.getXRot() - pitchWas;
      yawWas = p.getYRot();
      pitchWas = p.getXRot();
      swayX.tick(Mth.clamp(dy * 0.07F, -1.8F, 1.8F));
      swayY.tick(Mth.clamp(dp * 0.07F, -1.4F, 1.4F));
   }

   private static boolean tricks(Fighter f, float pt) {
      return f.trick.on() && f.trick.act.wild && f.trick.weight(pt) > 0.02F;
   }

   private static boolean strikes(Fighter f) {
      return f.blow.on() && f.blow.code != 25;
   }

   private static boolean takes(LocalPlayer p, Fighter f, float pt) {
      boolean bare = Fighters.bare(p);
      return Core.armed(p) || bare && Core.fists(p) && !f.last.works && !f.last.uses || tricks(f, pt) || bare && strikes(f);
   }

   /** Whether the hands in one's own view are ours to draw now, and no one else's (First-person Model's whole body keeps its arms out of it). */
   public static boolean take() {
      LocalPlayer p = Minecraft.getInstance().player;
      Fighter f = p == null ? null : Fighters.of(p);
      return f != null && f.last.armed && takes(p, f, 0.0F) && (!Fighters.bare(p) || Core.fists(p));
   }

   /** Draws what the eye sees of a fighter's hands, weapon and legs. True: the game draws nothing of this hand. */
   public static boolean hand(InteractionHand hand, PoseStack pose, SubmitNodeCollector out, int light, float pt) {
      LocalPlayer p = Minecraft.getInstance().player;
      Fighter f = p == null ? null : Fighters.of(p);
      if (f == null || !f.last.armed) {
         return false;
      }

      if (!takes(p, f, pt)) {
         return false;
      }

      boolean bare = Fighters.bare(p);
      boolean fists = bare && Core.fists(p);
      boolean tricks = tricks(f, pt);
      boolean strikes = bare && strikes(f);

      // a hand that holds something of the game's goes on holding it while the legs fly
      boolean holds = bare && !fists;
      Buffers buffers = new Buffers();
      if (holds) {
         if (hand == InteractionHand.MAIN_HAND && !p.isSpectator()) {
            Legs.draw(p, f, pt, Poser.left(p) ? -1 : 1, by(p, f, f.there, pt), pose, buffers, light);
            buffers.submit(out);
         }

         return false;
      }

      boolean free = p.getOffhandItem().isEmpty() || strikes || tricks;
      if (hand != InteractionHand.MAIN_HAND) {
         return strikes || tricks;
      }

      if (p.isSpectator()) {
         return true;
      }

      boolean mirror = Poser.left(p);
      int side = mirror ? -1 : 1;
      Fighter.View v = f.view(pt);
      Vector3f by = by(p, f, f.there, pt);
      Vector3f right = Poser.flip(v.right(), mirror).add(by);
      Vector3f other = Poser.flip(v.other(), mirror).add(by);
      Legs.draw(p, f, pt, side, by, pose, buffers, light);
      arm(p, right, side, f.style.eyeSize, pose, buffers, light);
      if (v.seen() > 0.02F && free) {
         arm(p, new Vector3f(other).add(0.0F, -14.0F * (1.0F - v.seen()), 0.0F), -side, f.style.eyeSize, pose, buffers, light);
      }

      ItemStack stack = p.getMainHandItem();
      Quaternionf way = new Quaternionf(sway(pt)).mul(mirror ? V.mirror(v.weapon()) : v.weapon());
      if (f.shape.mesh != null) {
         pose.pushPose();
         pose.translate(right.x / 16.0F, right.y / 16.0F, right.z / 16.0F);
         pose.rotate(way);
         if (mirror && f.shape.sided) {
            pose.rotateDegrees(Axis.YP, 180.0F);
         }

         float size = f.shape.size * f.style.eyeSize;
         pose.scale(size, size, size);
         Vector3f s = new Vector3f(f.style.shaft).mul(-v.slip() / 16.0F / f.shape.size);
         pose.translate(s.x, s.y, s.z);
         Things.draw(stack, f.shape, p, pose, buffers, light, OverlayTexture.NO_OVERLAY);
         pose.popPose();
      }

      f.style.more(f, pt, Poser.flip(right, mirror), Poser.flip(other, mirror), mirror ? V.mirror(way) : way, f.style.eyeSize, mirror, pose, buffers, light);
      float strong = f.trail(pt);
      if (strong > 0.0F && Fighters.TRAIL.get()) {
         Vector3f[][] rim = Trail.rim(f, pt, true);
         for (Vector3f[] r : rim) {
            for (Vector3f x : r) {
               x.x *= side;
               x.add(by).div(16.0F);
            }
         }

         Trail.draw(rim, f.shape.colour, strong * 0.7F, pose.last().pose(), buffers);
      }

      buffers.submit(out);
      return true;
   }

   private static Quaternionf sway(float pt) {
      return new Quaternionf().rotationZ(swayX.get(pt) * 0.03F).rotateX(swayY.get(pt) * 0.03F);
   }

   private static Vector3f by(LocalPlayer p, Fighter f, Spring up, float pt) {
      float low = (1.0F - V.clamp(up.get(pt), 0.0, 1.0)) * 14.0F + f.dip.get(pt) * 3.2F;
      float j = f.shake.get(pt);
      float t = p.tickCount + pt;
      return new Vector3f(-swayX.get(pt) + j * 0.14F * Mth.sin(t * 2.3F), swayY.get(pt) + j * 0.14F * Mth.cos(t * 3.1F) - low, 0.0F);
   }

   public static void arm(LocalPlayer p, Vector3f h, int k, float large, PoseStack pose, MultiBufferSource buffers, int light) {
      if (!p.isInvisible()) {
         boolean slim = p.getSkin().model() == PlayerModelType.SLIM;
         boolean left = k < 0;
         pose.pushPose();
         pose.translate(h.x / 16.0F, h.y / 16.0F, h.z / 16.0F);
         pose.rotate(Fighter.axes(h, k));
         pose.scale(large, large, large);
         pose.translate(k * (slim ? 0.5F : 1.0F) / 16.0F, -0.5375F, 0.0F);
         skin(pose.last(), buffers.getBuffer(RenderTypes.entityCutout(p.getSkin().body().texturePath())), light, !left, slim, false);
         if (p.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
            skin(pose.last(), buffers.getBuffer(RenderTypes.entityTranslucent(p.getSkin().body().texturePath())), light, !left, slim, true);
         }

         Mesh mesh = Dress.of(p.getItemBySlot(EquipmentSlot.CHEST));
         if (mesh != null) {
            ArmorModel.limb(mesh, left ? "left_arm" : "right_arm", null, pose, buffers, light);
         }

         pose.popPose();
      }
   }

   private static void skin(com.mojang.blaze3d.vertex.PoseStack.Pose at, VertexConsumer out, int light, boolean right, boolean slim, boolean over) {
      int w = slim ? 3 : 4;
      box(at, out, light, right ? 40.0F : (over ? 48.0F : 32.0F), right ? (over ? 32.0F : 16.0F) : 48.0F, right ? 1 - w : -1.0F, -2.0F, w, over ? 0.25F : 0.0F);
   }

   private static void box(com.mojang.blaze3d.vertex.PoseStack.Pose at, VertexConsumer out, int light, float u, float v, float x, float y, float w, float g) {
      float x0 = x - g;
      float x1 = x + w + g;
      float z0 = -2.0F - g;
      float z1 = 2.0F + g;
      float end = y + 12.0F + g;
      v += 4.0F;
      float[][] sides = new float[][]{
         {x1, z1, x1, z0, u + 4.0F + w, u + 8.0F + w, 1.0F, 0.0F, 0.0F},
         {x0, z0, x0, z1, u, u + 4.0F, -1.0F, 0.0F, 0.0F},
         {x1, z0, x0, z0, u + 4.0F, u + 4.0F + w, 0.0F, 0.0F, -1.0F},
         {x0, z1, x1, z1, u + 8.0F + w, u + 8.0F + 2.0F * w, 0.0F, 0.0F, 1.0F}
      };

      for (int i = 0; i < 4; i++) {
         for (float[] f : sides) {
            float low = i == 0 ? end : y - g - 4 * (i - 1);
            float high = i == 0 ? y - g : low - 4.0F;
            float to = v + (i == 0 ? 12 : 4);
            corner(at, out, light, f[0], high, f[1], f[5], v, f);
            corner(at, out, light, f[2], high, f[3], f[4], v, f);
            corner(at, out, light, f[2], low, f[3], f[4], to, f);
            corner(at, out, light, f[0], low, f[1], f[5], to, f);
         }
      }

      float[] hand = new float[]{0.0F, 0.0F, 0.0F, 0.0F, u + 4.0F + w, u + 4.0F + 2.0F * w, 0.0F, 1.0F, 0.0F};
      corner(at, out, light, x1, end, z0, hand[5], v, hand);
      corner(at, out, light, x0, end, z0, hand[4], v, hand);
      corner(at, out, light, x0, end, z1, hand[4], v - 4.0F, hand);
      corner(at, out, light, x1, end, z1, hand[5], v - 4.0F, hand);
   }

   private static void corner(
      com.mojang.blaze3d.vertex.PoseStack.Pose at, VertexConsumer out, int light, float x, float y, float z, float u, float v, float[] f
   ) {
      out.addVertex(at.pose(), x / 16.0F, y / 16.0F, z / 16.0F)
         .setColor(255, 255, 255, 255)
         .setUv(u / 64.0F, v / 64.0F)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(at, f[6], f[7], f[8]);
   }

   /**
    * What the eye feels of one's own body: up and down, to the sides, and how far down it is. Landing presses it down,
    * a blow pulls it along, a kick leans it back, a somersault dips it, and a slide is seen from near the ground.
    */
   public static float[] feels(float pt) {
      LocalPlayer p = Minecraft.getInstance().player;
      Fighter f = p == null || !Settings.CAMERA.get() || !Fighters.first(p) ? null : Fighters.of(p);
      if (f == null) {
         return null;
      }

      int side = Poser.left(p) ? -1 : 1;
      float pitch = f.dip.get(pt) * 5.0F - f.shake.get(pt) * 1.2F - 3.4F * Legs.pushed(f, pt);
      float yaw = 0.0F;
      float low = 0.0F;
      if (f.blow.on() && f.blow.act.hit >= 0.0F && !f.blow.act.kicks && f.blow.code != 25) {
         float c = f.blow.clock(pt) - f.blow.act.hit;
         float in = V.smooth((c + 2.0F) / 2.4F) * (1.0F - V.smooth((c - 0.8F) / 4.2F)) * V.clamp(f.blow.weight(pt), 0.0, 1.0);
         Vector3f from = eye(f, f.blow.act.hit - 1.2F);
         Vector3f to = eye(f, f.blow.act.hit + 1.0F);
         yaw = side * V.clamp((to.x - from.x) * 0.2F, -1.9, 1.9) * in;
         pitch += V.clamp((from.y - to.y) * 0.24F, -1.0, 2.2) * in;
      }

      if (f.trick.on()) {
         float w = V.clamp(f.trick.weight(pt), 0.0, 1.0);
         float c = f.trick.clock(pt);
         if (f.trick.act == f.style.hop) {
            float on = f.forward();
            pitch += Settings.TUMBLE.get()
               ? on * 360.0F * V.smooth(c / 11.0F)
               : w * on * (15.0F * V.smooth(c / 3.0F) * (1.0F - V.smooth((c - 3.4F) / 4.6F)) - 4.0F * V.smooth((c - 6.0F) / 2.4F) * (1.0F - V.smooth((c - 8.6F) / 3.4F)));
         } else if (f.trick.act == f.style.slide && f.slid < Fighter.SLIDE_TIME + 6) {
            float t = f.slid + pt;
            low = 0.5F * V.smooth(t / 3.0F) * (1.0F - V.smooth((t - Fighter.SLIDE_TIME + 1.0F) / 6.0F));
         }
      }

      return new float[]{pitch, yaw, low};
   }

   private static Vector3f eye(Fighter f, float at) {
      Pose p = f.blow.when(at, true);
      boolean other = p.v[Pose.SEEN] > 0.5F && p.v[Pose.BOTH] < 0.5F && Math.abs(p.v[Pose.LZ]) > Math.abs(p.v[Pose.HZ]);
      return other ? new Vector3f(p.v[Pose.LX], p.v[Pose.LY], p.v[Pose.LZ]) : new Vector3f(p.v[Pose.HX], p.v[Pose.HY], p.v[Pose.HZ]);
   }
}
