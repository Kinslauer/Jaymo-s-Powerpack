package com.wope.armorrebalance.core.client;

import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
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
import net.minecraft.client.multiplayer.ClientLevel;
import com.wope.armorrebalance.core.client.Buffers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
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
         if (Settings.NUMBERS.get()) {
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
      Fighters.play(e, SoundEvents.SHIELD_BREAK.value(), 0.6F, 0.6F);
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

      Iterator<Entry<Integer, Marks.Foe>> foes = FOES.entrySet().iterator();

      while (foes.hasNext()) {
         Entry<Integer, Marks.Foe> en = foes.next();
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
            foes.remove();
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

   /** Does this one reel or stagger, so that the drawing has to know of them. */
   public static boolean knows(LivingEntity e) {
      return FOES.containsKey(e.getId());
   }

   public static void draw(Camera c, PoseStack pose, SubmitNodeCollector out, float pt) {
      Minecraft mc = Minecraft.getInstance();
      if (NUMBERS.isEmpty() || mc.level == null || mc.gui.hud.isHidden()) {
         return;
      }

      for (Marks.Number n : NUMBERS) {
         float t = n.t + pt;
         float pop = t < 3.0F ? 0.6F + 0.6F * V.smooth(t / 3.0F) : 1.2F - 0.2F * V.smooth((t - 3.0F) / 4.0F);
         float a = 1.0F - V.smooth((t - 16.0F) / 10.0F);
         if (!(a < 0.05F)) {
            double up = 0.45 * (1.0 - Math.pow(0.86, t));
            Vec3 d = n.at.add(0.0, up, 0.0).subtract(c.position());
            float size = 0.024F * pop * (n.strong ? 1.45F : 1.0F);
            float k = size * (float)(Mth.clamp(d.length() / 7.0, 1.0, 2.4) * Math.min(1.0, d.length() / 2.7));
            float x = -mc.font.width(n.text) / 2.0F + n.side * Math.min(11.0F, t * 1.1F);
            int alpha = Mth.clamp((int)(a * 255.0F), 8, 255) << 24;
            pose.pushPose();
            pose.translate(d.x, d.y, d.z);
            pose.rotate(c.rotation());
            pose.scale(k, -k, k);
            out.submitText(
               pose, x, 0.0F, Component.literal(n.text).getVisualOrderText(), false, Font.DisplayMode.NORMAL, 15728880, alpha | n.colour, 0, alpha | (n.strong ? 4858888 : 1513244)
            );
            pose.popPose();
         }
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
