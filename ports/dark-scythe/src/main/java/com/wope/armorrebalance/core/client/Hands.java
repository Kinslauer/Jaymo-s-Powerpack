package com.wope.armorrebalance.core.client;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin.Model;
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

   public static void hand(InteractionHand hand, PoseStack pose, MultiBufferSource buffers, int light, float pt, Runnable cancel) {
      LocalPlayer p = Minecraft.getInstance().player;
      Fighter f = p == null ? null : Fighters.of(p);
      if (f != null && f.last.armed && !f.last.theirs) {
         if (Core.bears(p)) {
            if (hand != InteractionHand.MAIN_HAND && f.last.bears) {
               cancel.run();
               if (!p.isInvisible() || !p.isSpectator()) {
                  boolean mirror = Poser.left(p);
                  Fighter.View v = f.view(pt);
                  shield(p, f, v, Poser.flip(v.other(), mirror).add(by(p, f, f.hangs, pt)), mirror, pose, buffers, light);
               }
            }
         } else if (hand != InteractionHand.MAIN_HAND && SlungLayer.on(p)) {
            cancel.run();
         } else {
            boolean fists = Core.fists(p) && Fighters.bare(p);
            if (Core.armed(p) || fists && !f.last.works && !f.last.uses) {
               boolean bow = Arms.bow(p.getMainHandItem());
               boolean guarded = Core.guarded(p) && !bow;
               boolean strikes = fists && f.blow.on() && f.blow.code != 25;
               boolean slung = SlungLayer.on(p);
               boolean free = p.getOffhandItem().isEmpty() || slung || strikes || bow && f.bow(1.0F) > 0.0F;
               if (hand != InteractionHand.MAIN_HAND) {
                  if (guarded || slung || strikes || bow && f.bow(1.0F) > 0.0F) {
                     cancel.run();
                  }
               } else {
                  cancel.run();
                  if (!p.isInvisible() || !p.isSpectator()) {
                     boolean mirror = Poser.left(p);
                     int side = mirror ? -1 : 1;
                     Fighter.View v = f.view(pt);
                     Vector3f by = by(p, f, f.there, pt);
                     Quaternionf sway = sway(pt);
                     Vector3f right = Poser.flip(v.right(), mirror).add(by);
                     Vector3f other = Poser.flip(v.other(), mirror).add(guarded ? by(p, f, f.hangs, pt) : by);
                     arm(p, right, side, f.style, pose, buffers, light);
                     if (guarded) {
                        shield(p, f, v, other, mirror, pose, buffers, light);
                     } else if (v.seen() > 0.02F && free) {
                        arm(p, new Vector3f(other).add(0.0F, -14.0F * (1.0F - v.seen()), 0.0F), -side, f.style, pose, buffers, light);
                     }

                     ItemStack stack = p.getMainHandItem();
                     Quaternionf way = new Quaternionf(sway).mul(mirror ? V.mirror(v.weapon()) : v.weapon());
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
                     f.style
                        .more(
                           f,
                           pt,
                           Poser.flip(right, mirror),
                           Poser.flip(other, mirror),
                           mirror ? V.mirror(way) : way,
                           f.style.eyeSize,
                           mirror,
                           pose,
                           buffers,
                           light
                        );
                     if (f.blow.on() && f.blow.act.kicks) {
                        float out = V.smooth((f.body(pt).pose.v[24] - 3.0F) / 8.5F) * V.clamp(f.blow.weight(pt), 0.0, 1.0);
                        if (out > 0.01F) {
                           leg(p, -side, out, pose, buffers, light);
                        }
                     }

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
                  }
               }
            }
         }
      }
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

   private static void shield(LocalPlayer p, Fighter f, Fighter.View v, Vector3f at, boolean mirror, PoseStack pose, MultiBufferSource buffers, int light) {
      arm(p, at, mirror ? 1 : -1, f.style, pose, buffers, light);
      pose.pushPose();
      pose.translate(at.x / 16.0F, at.y / 16.0F, at.z / 16.0F);
      pose.rotate(sway(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true)).mul(mirror ? V.mirror(v.shield()) : v.shield()));
      float large = f.shield.size * f.style.eyeSize;
      pose.scale(large, large, large);
      Things.draw(p.getOffhandItem(), f.shield, p, pose, buffers, light, OverlayTexture.NO_OVERLAY);
      pose.popPose();
   }

   private static void arm(LocalPlayer p, Vector3f h, int k, Style style, PoseStack pose, MultiBufferSource buffers, int light) {
      arm(p, h, k, style.eyeSize, pose, buffers, light);
   }

   public static void arm(LocalPlayer p, Vector3f h, int k, float large, PoseStack pose, MultiBufferSource buffers, int light) {
      if (!p.isInvisible()) {
         boolean slim = p.getSkin().model() == Model.SLIM;
         boolean left = k < 0;
         pose.pushPose();
         pose.translate(h.x / 16.0F, h.y / 16.0F, h.z / 16.0F);
         pose.rotate(Fighter.axes(h, k));
         pose.scale(large, large, large);
         pose.translate(k * (slim ? 0.5F : 1.0F) / 16.0F, -0.5375F, 0.0F);
         skin(pose.last(), buffers.getBuffer(RenderTypes.entityCutout(p.getSkin().texture())), light, !left, slim, false);
         if (p.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
            skin(pose.last(), buffers.getBuffer(RenderTypes.entityTranslucent(p.getSkin().texture())), light, !left, slim, true);
         }

         if (Dress.of(p.getItemBySlot(EquipmentSlot.CHEST)) != null) {
            Mesh mesh = Mesh.get(Dress.of(p.getItemBySlot(EquipmentSlot.CHEST)));
            int wear = Worn.stage(p.getItemBySlot(EquipmentSlot.CHEST));

            for (Mesh.Coat c : mesh.coats(p.getItemBySlot(EquipmentSlot.CHEST))) {
               ArmorModel.sleeve(mesh, wear, left, false, pose, c.in(buffers), light);
            }

            if (mesh.glows) {
               ArmorModel.sleeve(mesh, wear, left, true, pose, buffers.getBuffer(Types.glow(mesh.glow)), 15728880);
            }
         }

         pose.popPose();
      }
   }

   private static void leg(LocalPlayer p, int k, float out, PoseStack pose, MultiBufferSource buffers, int light) {
      if (!p.isInvisible()) {
         boolean left = k < 0;
         float large = 0.8F;
         Vector3f foot = new Vector3f(k * 6.5F, -25.0F, -7.0F).lerp(new Vector3f(k * 0.8F, -7.6F, -17.0F), out);
         Vector3f hip = new Vector3f(k * 4.5F, -21.0F, 3.0F - 6.0F * out);
         Vector3f y = new Vector3f(foot).sub(hip).normalize();
         Vector3f z = new Vector3f(0.0F, -1.0F, -0.25F);
         z.sub(new Vector3f(y).mul(y.dot(z))).normalize();
         pose.pushPose();
         pose.translate(foot.x / 16.0F, foot.y / 16.0F, foot.z / 16.0F);
         pose.rotate(new Quaternionf().setFromNormalized(new Matrix3f(new Vector3f(y).cross(z), y, z)).normalize());
         pose.scale(large, large, large);
         pose.translate(0.0F, -0.75F, 0.0F);
         box(
            pose.last(),
            buffers.getBuffer(RenderTypes.entityCutout(p.getSkin().texture())),
            light,
            left ? 16.0F : 0.0F,
            left ? 48.0F : 16.0F,
            -2.0F,
            0.0F,
            4.0F,
            0.0F
         );
         if (p.isModelPartShown(left ? PlayerModelPart.LEFT_PANTS_LEG : PlayerModelPart.RIGHT_PANTS_LEG)) {
            box(
               pose.last(), buffers.getBuffer(RenderTypes.entityTranslucent(p.getSkin().texture())), light, 0.0F, left ? 48.0F : 32.0F, -2.0F, 0.0F, 4.0F, 0.25F
            );
         }

         for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.CHEST}) {
            if (Dress.of(p.getItemBySlot(slot)) != null) {
               Mesh mesh = Mesh.get(Dress.of(p.getItemBySlot(slot)));
               int wear = Worn.stage(p.getItemBySlot(slot));
               String bone = left ? "left_leg" : "right_leg";

               for (Mesh.Coat c : mesh.coats(p.getItemBySlot(slot))) {
                  ArmorModel.limb(mesh, wear, bone, false, pose, c.in(buffers), light);
               }

               if (mesh.glows) {
                  ArmorModel.limb(mesh, wear, bone, true, pose, buffers.getBuffer(Types.glow(mesh.glow)), 15728880);
               }
            }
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

   public static float pitch(float value, float pt) {
      LocalPlayer p = Minecraft.getInstance().player;
      if (p != null && (Boolean)Settings.CAMERA.get() && Fighters.first(p)) {
         Fighter f = Fighters.of(p);
         return f == null ? value : value + f.dip.get(pt) * 5.0F - f.shake.get(pt) * 1.2F;
      } else {
         return value;
      }
   }
}
