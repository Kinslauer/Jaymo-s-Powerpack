package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One's own legs, in one's own eyes: the knee that comes up before a kick and the foot that snaps out of it, both knees
 * pulled in on a somersault, the leg that leads a slide. They are drawn as the hands are, in front of the eye and a
 * little larger than they are, because legs where they really are would be below the edge of the screen.
 */
public final class Legs {
   private static final float LARGE = 1.15F;
   private static final boolean BODY = FabricLoader.getInstance().isModLoaded("firstperson");
   /** A leg let down out of sight. */
   private static final Leg AWAY = new Leg(4.2F, -25.0F, -5.0F, 3.6F, -37.0F, -7.0F, 0.0F, 0.2F, -1.0F);
   /** The knee up before the foot goes out. */
   private static final Leg CHAMBER = new Leg(3.4F, -14.2F, -8.6F, 2.5F, -14.6F, -12.2F, -0.05F, 0.8F, -0.6F);
   /** The foot where the kick lands. */
   private static final Leg KICK = new Leg(3.2F, -14.2F, -8.4F, 0.7F, -6.0F, -18.6F, 0.1F, 1.0F, -0.2F);
   private static final Leg KICK_FAR = new Leg(3.0F, -13.9F, -8.9F, 0.5F, -5.5F, -19.2F, 0.1F, 1.0F, -0.2F);
   /** The other leg of a kick in the air. */
   private static final Leg TUCKED = new Leg(3.9F, -15.2F, -9.0F, 3.2F, -15.6F, -14.2F, 0.05F, 0.8F, -0.6F);
   private static final Leg BALL = new Leg(3.3F, -14.0F, -8.6F, 2.3F, -14.0F, -14.4F, 0.05F, 0.85F, -0.5F);
   private static final Leg OPENS = new Leg(3.4F, -15.0F, -9.0F, 2.9F, -14.2F, -21.0F, 0.0F, 1.0F, -0.3F);
   private static final Leg LEADS = new Leg(3.2F, -14.0F, -9.4F, 2.2F, -10.6F, -21.6F, 0.1F, 1.0F, -0.2F);
   private static final Leg TRAILS = new Leg(3.9F, -14.6F, -9.0F, 3.0F, -15.0F, -16.4F, 0.1F, 0.9F, -0.5F);
   private static ModelPart[] parts;
   private static Leg last = AWAY;

   private Legs() {
   }

   public static void reload() {
      parts = null;
   }

   /** Side is 1 for who has the right hand as the main one: the left leg, {@code -side}, is the one that kicks. */
   static void draw(LocalPlayer p, Fighter f, float pt, int side, Vector3f by, PoseStack pose, MultiBufferSource buffers, int light) {
      if (p.isInvisible()) {
         return;
      }

      Leg kicks = null;
      Leg other = null;
      if (f.blow.on() && f.blow.act.kicks) {
         float w = V.clamp(f.blow.weight(pt), 0.0, 1.0);
         float c = f.blow.clock(pt);
         float hit = f.blow.act.hit;
         boolean flies = f.blow.act == f.style.rush;
         // a kick that is cut short: the leg goes down from where it was
         kicks = Leg.mix(AWAY, hit < 0.0F ? last : (last = kick(c, hit, flies)), w);
         if (flies) {
            float up = V.smooth((c - 0.6F) / 2.0F) * (1.0F - V.smooth((c - hit - 2.2F) / 3.0F));
            other = Leg.mix(AWAY, TUCKED, up * w);
         }
      } else if (f.trick.on() && f.trick.act == f.style.hop) {
         float w = V.clamp(f.trick.weight(pt), 0.0, 1.0);
         float c = f.trick.clock(pt);
         float in = V.smooth(c / 2.8F);
         float open = V.smooth((c - 6.8F) / 2.6F);
         float down = V.smooth((c - 8.6F) / 3.2F);
         Leg l = Leg.mix(Leg.mix(AWAY, BALL, in), OPENS, open);
         kicks = Leg.mix(AWAY, Leg.mix(l, AWAY, down), w);
         other = Leg.mix(AWAY, Leg.mix(Leg.mix(Leg.mix(AWAY, BALL, V.smooth((c - 0.4F) / 2.8F)), OPENS, V.smooth((c - 7.4F) / 2.6F)), AWAY, V.smooth((c - 9.2F) / 2.8F)), w);
      } else if (f.trick.on() && f.trick.act == f.style.slide && f.slid < Fighter.SLIDE_TIME + 4) {
         float t = f.slid + pt;
         float w = V.smooth(t / 3.2F) * (1.0F - V.smooth((t - Fighter.SLIDE_TIME + 2.0F) / 5.0F));
         float shake = 0.16F * w;
         kicks = Leg.mix(AWAY, LEADS, w).add(shake * Mth.sin(t * 2.9F), shake * Mth.cos(t * 3.7F), 0.0F);
         other = Leg.mix(AWAY, TRAILS, w).add(shake * Mth.cos(t * 2.3F), shake * Mth.sin(t * 3.1F), 0.0F);
      }

      if (kicks == null) {
         return;
      }

      if (BODY) {
         // with one's whole body drawn, looking down shows its legs: not these as well
         float gone = V.smooth((p.getViewXRot(pt) - 25.0F) / 20.0F);
         kicks = Leg.mix(kicks, AWAY, gone);
         other = other == null ? null : Leg.mix(other, AWAY, gone);
      }

      one(p, kicks, -side, by, pose, buffers, light);
      if (other != null) {
         one(p, other, side, by, pose, buffers, light);
      }
   }

   private static Leg kick(float c, float hit, boolean flies) {
      float up = V.smooth(c / Math.max(0.8F, hit - 1.1F));
      float out = V.clamp((c - hit + 1.1F) / 1.1F, 0.0, 1.0);
      out = 1.0F - (1.0F - out) * (1.0F - out);
      float stays = flies ? 2.2F : 0.9F;
      float push = V.smooth((c - hit) / 0.8F);
      float back = V.smooth((c - hit - stays) / 1.8F);
      float down = V.smooth((c - hit - stays - 1.3F) / 2.6F);
      Leg l = Leg.mix(Leg.mix(AWAY, CHAMBER, up), Leg.mix(KICK, KICK_FAR, push), out);
      return Leg.mix(Leg.mix(l, CHAMBER, back), AWAY, down);
   }

   /** How far the foot of a kick is out, for the eye to feel it. */
   static float pushed(Fighter f, float pt) {
      if (!f.blow.on() || !f.blow.act.kicks) {
         return 0.0F;
      }

      float c = f.blow.clock(pt) - f.blow.act.hit;
      return V.smooth((c + 1.4F) / 1.4F) * (1.0F - V.smooth((c - 0.8F) / 3.4F)) * V.clamp(f.blow.weight(pt), 0.0, 1.0);
   }

   private static void one(LocalPlayer p, Leg l, int k, Vector3f by, PoseStack pose, MultiBufferSource buffers, int light) {
      if (l.hip.y < -24.0F) {
         return;
      }

      boolean left = k < 0;
      Vector3f hip = new Vector3f(l.hip.x * k, l.hip.y, l.hip.z).add(by.x * 0.5F, by.y * 0.5F, 0.0F);
      Vector3f foot = new Vector3f(l.foot.x * k, l.foot.y, l.foot.z).add(by.x * 0.5F, by.y * 0.5F, 0.0F);
      Quaternionf q = new Quaternionf();
      float bend = Body.solve(left ? 3 : 2, foot.sub(hip).div(LARGE), new Vector3f(l.knee.x * k, l.knee.y, l.knee.z), q);
      ModelPart[] all = parts();
      ModelPart part = all[left ? 1 : 0];
      ModelPart pants = all[left ? 3 : 2];
      Identifier skin = p.getSkin().body().texturePath();
      pose.pushPose();
      pose.translate(hip.x / 16.0F, hip.y / 16.0F, hip.z / 16.0F);
      pose.rotate(q);
      pose.scale(LARGE, LARGE, LARGE);
      pants.visible = false;
      Bend.render(part, pose, buffers.getBuffer(RenderTypes.entityCutout(skin)), light, OverlayTexture.NO_OVERLAY, -1, bend, Bend.KNEE);
      if (p.isModelPartShown(left ? PlayerModelPart.LEFT_PANTS_LEG : PlayerModelPart.RIGHT_PANTS_LEG)) {
         pants.visible = true;
         Bend.render(pants, pose, buffers.getBuffer(RenderTypes.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY, -1, bend, Bend.KNEE);
      }

      for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.CHEST}) {
         Mesh mesh = Dress.of(p.getItemBySlot(slot));
         if (mesh != null) {
            ArmorModel.limb(mesh, left ? "left_leg" : "right_leg", Bend.cut(bend, Bend.KNEE), pose, buffers, light);
         }
      }

      pose.popPose();
   }

   private static ModelPart[] parts() {
      if (parts == null) {
         ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER);
         ModelPart right = root.getChild("right_leg");
         ModelPart left = root.getChild("left_leg");
         parts = new ModelPart[]{right, left, right.getChild("right_pants"), left.getChild("left_pants")};
         for (ModelPart m : parts) {
            m.setPos(0.0F, 0.0F, 0.0F);
            m.setRotation(0.0F, 0.0F, 0.0F);
         }
      }

      return parts;
   }

   /** Where a leg starts, where its foot is, and which way its knee points, as the eye has it: right, up, back. */
   private record Leg(Vector3f hip, Vector3f foot, Vector3f knee) {
      Leg(float hx, float hy, float hz, float fx, float fy, float fz, float kx, float ky, float kz) {
         this(new Vector3f(hx, hy, hz), new Vector3f(fx, fy, fz), new Vector3f(kx, ky, kz).normalize());
      }

      static Leg mix(Leg a, Leg b, float t) {
         return new Leg(new Vector3f(a.hip).lerp(b.hip, t), new Vector3f(a.foot).lerp(b.foot, t), new Vector3f(a.knee).lerp(b.knee, t).normalize());
      }

      Leg add(float x, float y, float z) {
         return new Leg(new Vector3f(this.hip).add(x, y, z), new Vector3f(this.foot).add(x, y, z), this.knee);
      }
   }
}
