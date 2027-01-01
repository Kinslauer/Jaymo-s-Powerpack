package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.Blow;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.skill.client.Glint;
import com.wope.armorrebalance.core.skill.client.Shows;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Font.DisplayMode;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.wope.armorrebalance.core.client.Buffers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class Marks {
   private static final List<Marks.Number> NUMBERS = new ArrayList<>();
   private static final Map<Integer, Marks.Foe> FOES = new HashMap<>();

   private Marks() {
   }

   static void clear() {
      NUMBERS.clear();
      FOES.clear();
   }

   private static Marks.Foe foe(LivingEntity e) {
      return FOES.computeIfAbsent(e.getId(), k -> new Marks.Foe());
   }

   public static void struck(int id, float amount, int look) {
      ClientLevel l = Minecraft.getInstance().level;
      if (l != null && l.getEntity(id) instanceof LivingEntity e) {
         Marks.Foe f = foe(e);
         if (f.before < 0.0F) {
            f.before = Math.min(e.getMaxHealth(), e.getHealth() + amount);
         }

         f.seen = 0;
         if ((Boolean)Settings.NUMBERS.get()) {
            Player p = Minecraft.getInstance().player;
            Vec3 to = p == null ? Vec3.ZERO : p.getEyePosition().subtract(e.position()).multiply(1.0, 0.0, 1.0);
            to = to.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : to.normalize();
            int s = e.getRandom().nextBoolean() ? 1 : -1;
            double w = e.getBbWidth();
            double near = w * 0.5 + 0.2;
            double side = -s * (0.24 + 0.22 * e.getRandom().nextDouble()) * w;
            double high = e.getBbHeight() * 0.78;
            if (p != null) {
               high = Math.min(high, Math.max(0.4, p.getEyeY() - e.getY() + 0.7));
            }

            String t = amount >= 9.95F ? String.valueOf(Math.round(amount)) : String.valueOf(Math.round(amount * 10.0F) / 10.0F).replace(".0", "");
            NUMBERS.add(
               new Marks.Number(
                  t,
                  look == 1 ? 16762940 : (look == 2 ? 10133676 : 16777215),
                  look == 1,
                  e.position().add(to.x * near - to.z * side, high, to.z * near + to.x * side),
                  s
               )
            );
            if (NUMBERS.size() > 40) {
               NUMBERS.remove(0);
            }
         }
      }
   }

   static void reel(LivingEntity e, double x, double z) {
      double n = Math.sqrt(x * x + z * z);
      if (!(n < 0.001)) {
         Marks.Foe f = foe(e);
         f.x.speed += (float)(0.2 * x / n);
         f.z.speed += (float)(0.2 * z / n);
      }
   }

   static void stagger(LivingEntity e, int ticks) {
      foe(e).reels = ticks;
      foe(e).seen = 0;
      Fighters.play(e, SoundEvents.SHIELD_BREAK, 0.6F, 0.6F);
      Vec3 v = e.position().add(0.0, e.getBbHeight() * 0.7, 0.0);

      for (int i = 0; i < 12; i++) {
         double a = i * Math.PI / 6.0;
         e.level().addParticle(ParticleTypes.CRIT, v.x, v.y, v.z, Math.cos(a) * 0.6, 0.25, Math.sin(a) * 0.6);
      }
   }

   static void blow(Player p, LivingEntity e, Entity at, Blow.Hurt h, boolean strong) {
      Strikes.sound(e, h, strong);
      Vec3 d = at.position().subtract(p.position()).multiply(1.0, 0.0, 1.0).normalize();
      Vec3 v = at.position()
         .add(0.0, Mth.clamp(p.getEyeY() - 0.25 - at.getY(), at.getBbHeight() * 0.2, at.getBbHeight() * 0.85), 0.0)
         .subtract(d.scale(at.getBbWidth() * 0.45));
      reel(e, d.x * (strong ? 1.8 : 1.0), d.z);

      for (int i = 0; i < (strong ? 9 : 5); i++) {
         RandomSource r = e.getRandom();
         double sx = -d.z * (r.nextDouble() - 0.5) * (h == Blow.Hurt.SLASH ? 1.6 : 0.5);
         double sz = d.x * (r.nextDouble() - 0.5) * (h == Blow.Hurt.SLASH ? 1.6 : 0.5);
         e.level().addParticle(ParticleTypes.CRIT, v.x, v.y, v.z, d.x * 0.35 + sx, r.nextDouble() * 0.4 - 0.05, d.z * 0.35 + sz);
      }
   }

   static void flash(Player p) {
      Minecraft mc = Minecraft.getInstance();
      boolean own = p == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
      Vec3 look = p.getViewVector(1.0F);
      Vec3 v = p.getEyePosition().add(look.scale(own ? 1.7 : 0.9)).add(0.0, -0.25, 0.0);
      Shows.flash(v, 15245376, 16774876, own ? 0.34 : 0.55, 7);
      if (p.level() instanceof ClientLevel l) {
         RandomSource var8 = p.getRandom();

         for (int i = 0; i < 14; i++) {
            Glint.add(
               l,
               3,
               v,
               new Vec3(var8.nextDouble() - 0.5, var8.nextDouble() * 0.9, var8.nextDouble() - 0.5).scale(0.36).add(look.scale(0.1)),
               var8.nextInt(3) == 0 ? 16773568 : 16761434,
               0.05F,
               14,
               0.7
            );
         }
      }
   }

   static void dodged(Player p) {
      Fighters.play(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 1.8F);

      for (int i = 0; i < 8; i++) {
         p.level().addParticle(ParticleTypes.CLOUD, p.getRandomX(0.6), p.getY() + 0.2 + p.getRandom().nextDouble(), p.getRandomZ(0.6), 0.0, 0.02, 0.0);
      }
   }

   static void gathered(Player p) {
      Vec3 v = Fighters.tip(p);

      for (int i = 0; i < 6; i++) {
         p.level()
            .addParticle(
               ParticleTypes.CRIT,
               v.x,
               v.y,
               v.z,
               (p.getRandom().nextDouble() - 0.5) * 0.5,
               p.getRandom().nextDouble() * 0.3,
               (p.getRandom().nextDouble() - 0.5) * 0.5
            );
      }
   }

   static void tick(ClientLevel level) {
      Iterator<Marks.Number> i = NUMBERS.iterator();

      while (i.hasNext()) {
         if (++i.next().t > 26) {
            i.remove();
         }
      }

      i = FOES.entrySet().iterator();

      while (i.hasNext()) {
         Entry<Integer, Marks.Foe> en = (Entry<Integer, Marks.Foe>)i.next();
         Marks.Foe f = en.getValue();
         if (level.getEntity(en.getKey()) instanceof LivingEntity e
            && (f.seen <= 140 || f.reels > 0 || !(Math.abs(f.x.at) + Math.abs(f.z.at) + f.loose.at < 0.003F))) {
            f.seen++;
            f.x.tick(0.0F);
            f.z.tick(0.0F);
            if (f.reels > 0) {
               f.reels--;
               if (e.tickCount % 3 == 0) {
                  double a = e.tickCount * 0.5;
                  double r = 0.32 + e.getBbWidth() * 0.2;
                  e.level()
                     .addParticle(ParticleTypes.CRIT, e.getX() + Math.cos(a) * r, e.getY() + e.getBbHeight() + 0.18, e.getZ() + Math.sin(a) * r, 0.0, 0.0, 0.0);
               }
            }

            f.loose.tick(f.reels > 5 ? 1.0F : 0.0F);
            f.shown = Mth.clamp(f.shown + (f.seen < 110 && e.isAlive() ? 0.25F : -0.1F), 0.0F, 1.0F);
            if (f.before >= 0.0F) {
               f.before = f.before + (e.getHealth() - f.before) * (f.seen > 9 ? 0.22F : 0.0F);
            }
         } else {
            i.remove();
         }
      }
   }

   public static void bends(LivingEntity entity, PoseStack pose, float pt) {
      Marks.Foe f = FOES.get(entity.getId());
      if (f != null) {
         float x = f.x.get(pt);
         float z = f.z.get(pt);
         float l = f.loose.get(pt);
         float t = entity.tickCount + pt;
         if (l > 0.01F) {
            float yaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot) * (float) (Math.PI / 180.0);
            float back = (0.16F + 0.05F * Mth.sin(t * 0.34F)) * l;
            float over = 0.13F * Mth.sin(t * 0.21F) * l;
            x += Mth.sin(yaw) * back + Mth.cos(yaw) * over;
            z += -Mth.cos(yaw) * back + Mth.sin(yaw) * over;
         }

         if (!(Math.abs(x) + Math.abs(z) < 0.002F)) {
            pose.rotate(new Quaternionf().rotationXYZ(Mth.clamp(z, -0.5F, 0.5F), 0.0F, Mth.clamp(-x, -0.5F, 0.5F)));
         }
      }
   }

   public static void draw(Camera c, PoseStack pose, float pt) {
      if (!NUMBERS.isEmpty() || !FOES.isEmpty()) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.level != null && !mc.options.hideGui) {
            BufferSource buffers = mc.renderBuffers().bufferSource();
            if ((Boolean)Settings.BARS.get()) {
               for (Entry<Integer, Marks.Foe> en : FOES.entrySet()) {
                  Marks.Foe f = en.getValue();
                  if (!(f.shown <= 0.02F) && !(f.before < 0.0F) && mc.level.getEntity(en.getKey()) instanceof LivingEntity e && !e.isInvisible()) {
                     Vec3 at = e.getPosition(pt).add(0.0, e.getBbHeight() + 0.42, 0.0);
                     place(pose, c, at, 0.022F);
                     bar(pose.last().pose(), buffers.getBuffer(RenderType.textBackground()), e, f);
                     pose.popPose();
                  }
               }
            }

            buffers.endBatch();
            Font font = mc.font;

            for (Marks.Number n : NUMBERS) {
               float t = n.t + pt;
               float pop = t < 3.0F ? 0.6F + 0.6F * V.smooth(t / 3.0F) : 1.2F - 0.2F * V.smooth((t - 3.0F) / 4.0F);
               float a = 1.0F - V.smooth((t - 16.0F) / 10.0F);
               if (!(a < 0.05F)) {
                  double up = 0.45 * (1.0 - Math.pow(0.86, t));
                  place(pose, c, n.at.add(0.0, up, 0.0), 0.024F * pop * (n.strong ? 1.45F : 1.0F));
                  float x = -font.width(n.text) / 2.0F + n.side * Math.min(11.0F, t * 1.1F);
                  int alpha = Mth.clamp((int)(a * 255.0F), 8, 255) << 24;
                  Matrix4f m = pose.last().pose();

                  for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     font.drawInBatch(n.text, x + o[0], o[1], alpha | (n.strong ? 4858888 : 1513244), false, m, buffers, DisplayMode.NORMAL, 0, 15728880);
                  }

                  pose.translate(0.0F, 0.0F, -0.03F);
                  font.drawInBatch(n.text, x, 0.0F, alpha | n.colour, false, pose.last().pose(), buffers, DisplayMode.NORMAL, 0, 15728880);
                  pose.popPose();
               }
            }

            buffers.endBatch();
         }
      }
   }

   private static void place(PoseStack pose, Camera c, Vec3 at, float size) {
      Vec3 d = at.subtract(c.getPosition());
      pose.pushPose();
      pose.translate(d.x, d.y, d.z);
      pose.rotateDegrees(Axis.YP, -c.getYRot());
      pose.rotateDegrees(Axis.XP, c.getXRot());
      float k = size * (float)(Mth.clamp(d.length() / 7.0, 1.0, 2.4) * Math.min(1.0, d.length() / 2.7));
      pose.scale(-k, -k, k);
   }

   private static void bar(Matrix4f m, VertexConsumer vc, LivingEntity e, Marks.Foe f) {
      float w = Mth.clamp(20.0F + e.getMaxHealth() * 0.45F, 26.0F, 64.0F);
      float h = Mth.clamp(e.getHealth() / e.getMaxHealth(), 0.0F, 1.0F);
      float b = Mth.clamp(f.before / e.getMaxHealth(), 0.0F, 1.0F);
      float x = -w / 2.0F;
      float a = f.shown;
      boolean reels = f.reels > 0;
      quad(m, vc, x - 1.0F, -1.0F, x + w + 1.0F, 4.0F, reels ? 14263354 : 1052692, 0.85F * a, 0.0F);
      quad(m, vc, x, 0.0F, x + w, 3.0F, 3875366, 0.9F * a, -0.01F);
      quad(m, vc, x, 0.0F, x + w * b, 3.0F, 15786680, 0.95F * a, -0.02F);
      quad(m, vc, x, 0.0F, x + w * h, 2.0F, 14042428, a, -0.03F);
      quad(m, vc, x, 2.0F, x + w * h, 3.0F, 10234412, a, -0.03F);
   }

   private static void quad(Matrix4f m, VertexConsumer vc, float x0, float y0, float x1, float y1, int c, float a, float z) {
      if (!(x1 <= x0)) {
         int r = c >> 16 & 0xFF;
         int g = c >> 8 & 0xFF;
         int b = c & 0xFF;
         int al = Mth.clamp((int)(a * 255.0F), 0, 255);
         vc.addVertex(m, x0, y0, z).setColor(r, g, b, al).setLight(15728880);
         vc.addVertex(m, x0, y1, z).setColor(r, g, b, al).setLight(15728880);
         vc.addVertex(m, x1, y1, z).setColor(r, g, b, al).setLight(15728880);
         vc.addVertex(m, x1, y0, z).setColor(r, g, b, al).setLight(15728880);
      }
   }

   private static final class Foe {
      int seen = 999;
      int reels;
      float before = -1.0F;
      float shown;
      final Spring x = new Spring(0.3F, 0.62F);
      final Spring z = new Spring(0.3F, 0.62F);
      final Spring loose = new Spring(0.35F, 0.6F);
   }

   private static final class Number {
      final String text;
      final int colour;
      final int side;
      final boolean strong;
      final Vec3 at;
      int t;

      Number(String text, int colour, boolean strong, Vec3 at, int side) {
         this.text = text;
         this.colour = colour;
         this.strong = strong;
         this.at = at;
         this.side = side;
      }
   }
}
