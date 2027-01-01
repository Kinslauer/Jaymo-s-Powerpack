package com.wope.armorrebalance.core.skill.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.armorrebalance.core.skill.Look;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.core.skill.SkillSettings;
import com.wope.armorrebalance.core.skill.Skills;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.wope.armorrebalance.core.client.Buffers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class Shows {
   private static final List<Shows.Show> ALL = new ArrayList<>();
   private static final List<Shows.Show> NEXT = new ArrayList<>();
   private static final Map<Integer, Consumer<Fx>> OWN = new ConcurrentHashMap<>();
   private static ClientLevel level;
   private static float shake;
   private static float shakeO;

   private Shows() {
   }

   public static void own(int n, Consumer<Fx> how) {
      OWN.put(64 + n, how);
   }

   public static void add(Shows.Show s) {
      NEXT.add(s);
   }

   public static ClientLevel level() {
      return Minecraft.getInstance().level;
   }

   public static void tick() {
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isPaused()) {
         if (mc.level != level) {
            ALL.clear();
            NEXT.clear();
            level = mc.level;
            shakeO = 0.0F;
            shake = 0.0F;
         }

         if (level != null) {
            shakeO = shake;
            shake = shake < 0.02F ? 0.0F : shake * 0.8F;
            ALL.addAll(NEXT);
            NEXT.clear();
            ALL.removeIf(sx -> ++sx.age > sx.life);

            for (Shows.Show s : new ArrayList<>(ALL)) {
               s.tick();
            }
         }
      }
   }

   public static void level(Camera camera, PoseStack pose, float partialTick, boolean afterEntities) {
      Draw.sees(camera);
      if (afterEntities) {
         Minecraft mc = Minecraft.getInstance();
         boolean aims = mc.player != null && SkillClient.gather >= 0;
         if (!ALL.isEmpty() || aims) {
            BufferSource buffers = mc.renderBuffers().bufferSource();
            Vec3 eye = camera.getPosition();
            boolean solids = false;

            for (Shows.Show s : ALL) {
               if (s.solid()) {
                  draw(s, pose, buffers, eye, partialTick);
                  solids = true;
               }
            }

            if (solids) {
               buffers.endBatch();
            }

            for (Shows.Show sx : ALL) {
               if (!sx.solid()) {
                  draw(sx, pose, buffers, eye, partialTick);
               }
            }

            if (aims) {
               aims(mc.player, pose, buffers, eye, partialTick);
            }

            buffers.endBatch();
         }
      }
   }

   private static void draw(Shows.Show s, PoseStack pose, MultiBufferSource buffers, Vec3 eye, float pt) {
      float t = Math.min((float)s.life, s.age + pt);
      pose.pushPose();
      pose.translate(s.at.x - eye.x, s.at.y - eye.y, s.at.z - eye.z);
      s.draw(pose, buffers, eye.subtract(s.at), t, t / Math.max(1, s.life));
      pose.popPose();
   }

   private static void aims(LocalPlayer p, PoseStack pose, MultiBufferSource buffers, Vec3 eye, float pt) {
      Skills.Page page = Skills.page(p);
      if (page != null && SkillClient.gather < page.skills().size()) {
         Skill s = page.skills().get(SkillClient.gather);
         if (s.use() == Skill.Use.PLACE) {
            Vec3 at = Cast.spot(p, p.getViewVector(pt), s.far());
            float t = p.tickCount + pt;
            pose.pushPose();
            pose.translate(at.x - eye.x, at.y - eye.y + 0.06, at.z - eye.z);
            Draw.flat(pose, buffers, Draw.CIRCLE, s.wide(), t * 0.03F, page.colour(), 0.95F, false);
            Draw.flat(pose, buffers, Draw.RING, s.wide() * 1.06, -t * 0.02F, page.colour(), 0.75F, false);
            Draw.flat(pose, buffers, Draw.RING, s.wide() * 1.06, -t * 0.02F, page.colour(), 0.25F + 0.15F * Mth.sin(t * 0.3F), true);
            pose.popPose();
         }
      }
   }

   public static Shows.Angles camera(float pitch, float yaw, float roll, float pt) {
      if (!(shake <= 0.0F) && SkillSettings.shakes()) {
         float s = Mth.lerp(pt, shakeO, shake);
         float t = Minecraft.getInstance().gui.getGuiTicks() + pt;
         return new Shows.Angles(pitch + s * 2.2F * Mth.sin(t * 2.9F), yaw + s * 1.6F * Mth.sin(t * 2.3F + 1.0F), roll + s * 1.8F * Mth.sin(t * 2.6F + 2.0F));
      } else {
         return new Shows.Angles(pitch, yaw, roll);
      }
   }

   public static void shakes(double by) {
      shake = (float)Math.min(2.2, Math.max((double)shake, by));
      shakeO = Math.max(shakeO, shake * 0.6F);
   }

   public static RandomSource r() {
      return level().getRandom();
   }

   private static double g() {
      return r().nextGaussian();
   }

   public static void burst(Vec3 at, Look k, int n, double speed, float size, int life, double gravity) {
      for (int i = 0; i < n; i++) {
         Glint.add(
            level(),
            k.bits(),
            at,
            new Vec3(g(), g() + 0.2, g()).normalize().scale(speed * (0.35 + r().nextDouble())),
            Glint.colour(k, r()),
            size,
            life,
            gravity
         );
      }
   }

   public static void skirt(Vec3 at, Look k, int n, double speed, float size) {
      for (int i = 0; i < n; i++) {
         double a = (Math.PI * 2) * (i + r().nextDouble()) / n;
         double v = speed * (0.7 + 0.5 * r().nextDouble());
         Glint.add(
            level(),
            k.bits(),
            at.x + Math.cos(a) * 0.4,
            at.y + 0.1,
            at.z + Math.sin(a) * 0.4,
            Math.cos(a) * v,
            0.03 + r().nextDouble() * 0.06,
            Math.sin(a) * v,
            i % 2 == 0 ? k.main() : k.light(),
            size,
            12,
            0.0
         );
      }
   }

   public static void puffs(Vec3 at, int n, double wide, double up, int rgb, float size, int life) {
      for (int i = 0; i < n; i++) {
         Glint.add(
            level(),
            7,
            at.x + g() * wide * 0.5,
            at.y + g() * wide * 0.25,
            at.z + g() * wide * 0.5,
            g() * 0.02,
            up * (0.5 + r().nextDouble()),
            g() * 0.02,
            rgb,
            size,
            life,
            0.0
         );
      }
   }

   public static void dust(Vec3 at, double r, int n) {
      for (int i = 0; i < n; i++) {
         double a = r().nextDouble() * 6.283;
         double q = Math.sqrt(r().nextDouble()) * r;
         double v = 0.1 + r().nextDouble() * 0.12;
         BlockPos under = BlockPos.containing(at.x + Math.cos(a) * q, at.y - 0.2, at.z + Math.sin(a) * q);
         BlockState b = level().getBlockState(under);
         if (b.getRenderShape() != RenderShape.INVISIBLE) {
            level()
               .addParticle(
                  new BlockParticleOption(ParticleTypes.BLOCK, b),
                  at.x + Math.cos(a) * q,
                  at.y + 0.08,
                  at.z + Math.sin(a) * q,
                  Math.cos(a) * v,
                  0.18,
                  Math.sin(a) * v
               );
         }
      }
   }

   public static void ring(Vec3 at, final int rgb, final double size, int life) {
      add(new Shows.Show(at.add(0.0, 0.06, 0.0), life) {
         @Override
         public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
            float e = 1.0F - (1.0F - k) * (1.0F - k);
            Draw.flat(pose, buffers, Draw.RING, size * (0.2 + 0.85 * e), t * 0.05F, rgb, 0.95F * (1.0F - k), false);
            pose.translate(0.0, 0.01, 0.0);
            Draw.flat(pose, buffers, Draw.RING, size * (0.2 + 0.85 * e), t * 0.05F, rgb, 0.45F * (1.0F - k), true);
         }
      });
   }

   public static void flash(Vec3 at, int rgb, double size, int life) {
      flash(at, rgb, Draw.mix(rgb, 16777215, 0.55), size, life);
   }

   public static void flash(Vec3 at, final int rgb, final int heart, final double size, int life) {
      add(new Shows.Show(at, life) {
         @Override
         public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
            float e = 1.0F - (1.0F - k) * (1.0F - k);
            float u = Math.min(3, (int)(k * 4.0F)) / 4.0F;
            Draw.sprite(pose, buffers.getBuffer(Draw.veil(Draw.HALO)), (float)(size * (0.8 + 0.3 * e)), 0.0F, rgb, 0.6F * (1.0F - k));
            Draw.sprite(pose, buffers.getBuffer(Draw.veil(Draw.RING)), (float)(size * (0.3 + 0.85 * e)), 0.0F, rgb, 0.8F * (1.0F - k) * (1.0F - k));
            Draw.sprite(pose, buffers.getBuffer(Draw.veil(Draw.STAR)), (float)(size * 0.95), 0.0F, u, 0.0F, u + 0.25F, 1.0F, rgb, 1.0F);
            Draw.sprite(pose, buffers.getBuffer(Draw.light(Draw.STAR)), (float)(size * 0.6), 0.0F, u, 0.0F, u + 0.25F, 1.0F, heart, 0.9F);
         }
      });
   }

   public static void add(Fx f) {
      if (level() != null) {
         Look k = f.look();
         Vec3 at = f.a();
         float z = f.size();
         Consumer<Fx> own = OWN.get(f.kind());
         if (own != null) {
            own.accept(f);
         } else {
            switch (f.kind()) {
               case 0:
                  ring(at, k.main(), z, f.life());
                  ring(at, k.light(), z * 0.7, f.life() - 2);
                  skirt(at, k, (int)(14.0F + z * 5.0F), 0.1 + z * 0.045, 0.08F);
                  break;
               case 1:
                  burst(at, k, (int)z, f.more(), 0.07F, 16, k.bits() == 1 ? 0.4 : (k.bits() == 7 ? 0.0 : 0.05));
                  break;
               case 2:
                  flash(at, k.main(), k.light(), z, f.life());
                  break;
               case 3:
                  beam(f);
                  break;
               case 4:
                  slash(at, f.b(), k, z, f.more(), f.life());
                  break;
               case 5:
                  pillar(at, k, z, f.more(), f.life());
                  break;
               case 6:
                  mark(at, k, z, f.life());
                  break;
               case 7:
                  puffs(at, (int)f.more(), z, 0.03, k.dark(), 0.35F + 0.08F * z, f.life());
                  break;
               case 8:
                  quake(at, k, z, f.b(), f.more());
                  break;
               case 9:
                  line(at, f.b(), k);
                  break;
               case 10:
                  double far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(at);
                  if (far < z) {
                     shakes(f.more() * (1.0 - far / z));
                  }
                  break;
               case 11:
                  Vec3 way = f.b().normalize();

                  for (int i = 0; i < z; i++) {
                     double wide = Math.tan(Math.toRadians(f.life()));
                     Vec3 d = way.add(new Vec3(g(), g(), g()).scale(wide * 0.5)).normalize().scale(f.more() * (0.5 + 0.7 * r().nextDouble()));
                     Glint.add(level(), k.bits(), at, d, Glint.colour(k, r()), 0.09F, 16, 0.0);
                  }
                  break;
               case 12:
                  for (int i = 0; i < f.more(); i++) {
                     Vec3 d = new Vec3(g(), g(), g()).normalize().scale(z * (0.7 + 0.3 * r().nextDouble()));
                     Glint.add(level(), k.bits(), at.add(d), d.scale(-0.1), Glint.colour(k, r()), 0.08F, 12, 0.0);
                  }
                  break;
               case 13:
                  spin(f);
            }
         }
      }
   }

   private static void beam(final Fx f) {
      final Vec3 way = f.b().subtract(f.a());
      final double len = way.length();
      final Look c = f.look();

      for (double d = 0.5; d < len; d += 0.8) {
         Glint.add(
            level(),
            c.bits(),
            f.a().add(way.scale(d / len)).add(g() * 0.1, g() * 0.1, g() * 0.1),
            new Vec3(g(), g(), g()).scale(0.02),
            Glint.colour(c, r()),
            0.06F,
            12,
            0.0
         );
      }

      flash(f.b(), c.main(), c.light(), 0.4 + f.size() * 2.0F, 7);
      add(
         new Shows.Show(f.a(), f.life()) {
            @Override
            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float a = 1.0F - k * k;
               float w = f.size() * (1.0F - 0.8F * k);
               float v = (float)(len / 0.6);
               Draw.strip(
                  pose.last(), buffers.getBuffer(Draw.veil(Draw.BEAM)), Vec3.ZERO, way, eye, w, w, -t * 0.8F, v - t * 0.8F, c.main(), 0.8F * a, 0.8F * a
               );
               Draw.strip(
                  pose.last(), buffers.getBuffer(Draw.light(Draw.BEAM)), Vec3.ZERO, way, eye, w, w, -t * 0.8F, v - t * 0.8F, c.main(), 0.4F * a, 0.4F * a
               );
               Draw.strip(
                  pose.last(), buffers.getBuffer(Draw.light(Draw.TRAIL)), Vec3.ZERO, way, eye, w * 0.35 + 0.02, w * 0.35 + 0.02, 0.0F, 1.0F, c.light(), a, a
               );
            }
         }
      );
   }

   private static Vec3[] plane(Vec3 way, double roll) {
      Vec3 f = way.normalize();
      Vec3 s = f.cross(new Vec3(0.0, 1.0, 0.0));
      s = s.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : s.normalize();
      Vec3 u = s.cross(f);
      double a = Math.toRadians(roll);
      return new Vec3[]{f, s.scale(Math.cos(a)).add(u.scale(Math.sin(a)))};
   }

   private static void slash(Vec3 at, Vec3 way, final Look c, final double r, double code, int life) {
      final double arc = Math.round(code / 1000.0);
      double roll = code - arc * 1000.0;
      final Vec3[] p = plane(way, roll);
      add(new Shows.Show(at, life) {
         @Override
         public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
            float head = 0.15F + 1.75F * k;
            Draw.crescent(pose.last(), buffers.getBuffer(Draw.veil(Draw.TRAIL)), p[0], p[1], r * (0.92 + 0.1 * k), Math.toRadians(arc), head, c.main(), 1.0F);
            VertexConsumer vc = buffers.getBuffer(Draw.light(Draw.TRAIL));
            Draw.crescent(pose.last(), vc, p[0], p[1], r * (0.92 + 0.1 * k), Math.toRadians(arc), head, c.main(), 0.35F);
            Draw.crescent(pose.last(), vc, p[0], p[1], r * (0.93 + 0.1 * k), Math.toRadians(arc) * 0.9, head, c.light(), 0.45F);
         }
      });

      for (int i = 0; i < arc / 14.0; i++) {
         double w = Math.toRadians((r().nextDouble() - 0.5) * arc);
         Vec3 d = p[0].scale(Math.cos(w)).add(p[1].scale(Math.sin(w)));
         Glint.add(level(), c.bits(), at.add(d.scale(r * 0.95)), d.scale(0.12), Glint.colour(c, r()), 0.07F, 12, 0.0);
      }
   }

   private static void spin(final Fx f) {
      final Entity who = level().getEntity(f.owner());
      if (who != null) {
         add(
            new Shows.Show(who.position(), f.life()) {
               @Override
               public void tick() {
                  this.at = who.position();
                  if (!who.isAlive()) {
                     this.age = this.life;
                  }
               }

               @Override
               public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
                  Vec3 now = who.getPosition(t - this.age).subtract(this.at);
                  float a = Math.min(1.0F, Math.min(t / 3.0F, (this.life - t) / 4.0F));

                  for (int i = 0; i < 6; i++) {
                     boolean add = i > 2;
                     VertexConsumer vc = buffers.getBuffer(add ? Draw.light(Draw.TRAIL) : Draw.veil(Draw.TRAIL));
                     double w = -t * 0.85 + i % 3 * 2.094;
                     pose.pushPose();
                     pose.translate(now.x, now.y + 0.55 + 0.35 * (i % 3), now.z);
                     Draw.crescent(
                        pose.last(),
                        vc,
                        new Vec3(Math.cos(w), 0.06 * (i % 3 - 1), Math.sin(w)),
                        new Vec3(Math.sin(w), 0.0, -Math.cos(w)),
                        f.size() * (1.0 - 0.08 * (i % 3)),
                        3.4,
                        1.0F,
                        i % 3 == 1 ? f.look().light() : f.look().main(),
                        (add ? 0.4F : 0.9F) * a
                     );
                     pose.popPose();
                  }
               }
            }
         );
      }
   }

   private static void pillar(Vec3 at, final Look c, final double r, final double high, int life) {
      ring(at, c.main(), r * 2.0, Math.min(life, 12));
      add(
         new Shows.Show(at, life) {
            @Override
            public void tick() {
               if (this.age < this.life - 4) {
                  for (int i = 0; i < 2; i++) {
                     double a = Shows.r().nextDouble() * 6.283;
                     Glint.add(
                        Shows.level(),
                        c.bits(),
                        this.at.x + Math.cos(a) * r,
                        this.at.y + 0.1,
                        this.at.z + Math.sin(a) * r,
                        0.0,
                        0.12 + Shows.r().nextDouble() * 0.16,
                        0.0,
                        Glint.colour(c, Shows.r()),
                        0.08F,
                        18,
                        0.0
                     );
                  }
               }
            }

            @Override
            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float open = Draw.smooth(t / 3.0F);
               float shut = Draw.smooth((this.life - t) / 6.0F);
               float w = open * shut;
               Draw.tube(pose, buffers.getBuffer(Draw.veil(Draw.RAYS)), r * (0.55 + 0.45 * w), high * open, t * 0.05F, t * 0.05F, c.main(), 0.95F * w, 0.0F);
               Draw.tube(
                  pose,
                  buffers.getBuffer(Draw.light(Draw.RAYS)),
                  r * 0.55 * w,
                  high * open,
                  -t * 0.07F,
                  t * 0.08F,
                  Draw.mix(c.main(), c.light(), 0.4),
                  0.45F * w,
                  0.0F
               );
               pose.pushPose();
               pose.rotate(Axis.YP, (float)Math.atan2(eye.x, eye.z));
               pose.translate(0.0, high / 2.0 * open, 0.0);
               Draw.upright(pose, buffers.getBuffer(Draw.light(Draw.TRAIL)), r * 0.4 * w, high / 2.0 * open, 0.0F, 0.0F, 1.0F, 1.0F, c.light(), 0.35F * w);
               pose.popPose();
            }
         }
      );
   }

   private static void mark(Vec3 at, final Look c, final double r, int life) {
      add(
         new Shows.Show(at.add(0.0, 0.05, 0.0), life) {
            @Override
            public void tick() {
               if (Shows.r().nextFloat() < 0.25 + r * 0.12) {
                  double a = Shows.r().nextDouble() * 6.283;
                  double q = Math.sqrt(Shows.r().nextDouble()) * r;
                  Glint.add(
                     Shows.level(),
                     c.bits(),
                     this.at.x + Math.cos(a) * q,
                     this.at.y + 0.05,
                     this.at.z + Math.sin(a) * q,
                     0.0,
                     0.03 + Shows.r().nextDouble() * 0.05,
                     0.0,
                     Glint.colour(c, Shows.r()),
                     0.07F,
                     20,
                     0.0
                  );
               }
            }

            @Override
            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               float w = Math.min(Draw.smooth(t / 4.0F), Draw.smooth((this.life - t) / 6.0F));
               Draw.flat(pose, buffers, Draw.CIRCLE, r * (0.5 + 0.5 * w), t * 0.03F, c.main(), w, false);
               pose.translate(0.0, 0.01, 0.0);
               Draw.flat(pose, buffers, Draw.HALO, r * 1.1, 0.0F, c.main(), 0.3F * w, false);
            }
         }
      );
   }

   private static void line(final Vec3 a, final Vec3 b, final Look c) {
      final double len = a.distanceTo(b);

      for (double d = 0.0; d < len; d += 0.3) {
         Vec3 q = a.lerp(b, d / len);
         Glint.add(level(), c.bits(), q.x + g() * 0.22, q.y + g() * 0.4, q.z + g() * 0.22, 0.0, 0.0, 0.0, Glint.colour(c, r()), 0.07F, 8 + (int)(d * 0.8), 0.0);
      }

      add(
         new Shows.Show(a, 9) {
            @Override
            public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
               Vec3 to = b.subtract(a);
               Draw.strip(
                  pose.last(),
                  buffers.getBuffer(Draw.veil(Draw.BEAM)),
                  to.scale(k * 0.9),
                  to,
                  eye,
                  0.1,
                  0.55 * (1.0F - k),
                  0.0F,
                  (float)len,
                  c.main(),
                  0.2F,
                  0.8F * (1.0F - k)
               );
               Draw.strip(
                  pose.last(),
                  buffers.getBuffer(Draw.light(Draw.BEAM)),
                  to.scale(k * 0.9),
                  to,
                  eye,
                  0.1,
                  0.55 * (1.0F - k),
                  0.0F,
                  (float)len,
                  c.main(),
                  0.1F,
                  0.4F * (1.0F - k)
               );
            }
         }
      );
   }

   private static void quake(Vec3 at, Look c, double r, Vec3 way, double degrees) {
      dust(at, Math.min(r, 2.5), 24);
      double ahead = Math.atan2(way.z, way.x);
      double wide = Math.toRadians(degrees);

      for (double q = 1.0; q <= r; q += 0.95) {
         double all = degrees > 0.0 ? 2.0 * wide : Math.PI * 2;
         int n = Math.min(26, Math.max(degrees > 0.0 ? 1 : 5, (int)(all * q / 1.05)));

         for (int i = 0; i < n; i++) {
            double a = degrees > 0.0 ? ahead - wide + all * (i + 0.5) / n : all * (i + 0.5 * r().nextDouble()) / n;
            Vec3 to = at.add(Math.cos(a) * q, 0.0, Math.sin(a) * q);
            BlockPos ground = null;

            for (int y = 2; y >= -3; y--) {
               BlockPos b = BlockPos.containing(to.x, at.y + y - 0.05, to.z);
               if (level().getBlockState(b).isCollisionShapeFullBlock(level(), b)
                  && !level().getBlockState(b.above()).isCollisionShapeFullBlock(level(), b.above())) {
                  ground = b;
                  break;
               }
            }

            if (ground != null) {
               BlockState s = level().getBlockState(ground);
               if (s.getRenderShape() == RenderShape.MODEL) {
                  hops(ground, s, (int)(q * 0.95), (float)(0.55 - 0.32 * q / r), (float)(r().nextGaussian() * 0.22), (float)(r().nextGaussian() * 0.22), at);
               }
            }
         }
      }
   }

   private static void hops(final BlockPos ground, final BlockState s, final int wait, final float high, final float tiltX, final float tiltZ, Vec3 from) {
      final int light = LevelRenderer.getLightColor(level(), ground.above());
      final int rgb = Minecraft.getInstance().getBlockColors().getColor(s, level(), ground, 0);
      add(new Shows.Show(Vec3.atBottomCenterOf(ground), wait + 11) {
         @Override
         public boolean solid() {
            return true;
         }

         @Override
         public void tick() {
            if (this.age == wait + 1) {
               Shows.dustAt(ground, s);
            }
         }

         @Override
         public void draw(PoseStack pose, MultiBufferSource buffers, Vec3 eye, float t, float k) {
            float u = (t - wait) / 10.0F;
            if (!(u <= 0.0F) && !(u >= 1.0F)) {
               float up = 4.0F * u * (1.0F - u);
               Minecraft mc = Minecraft.getInstance();
               pose.translate(0.0, up * high + 0.012, 0.0);
               pose.translate(0.0, 0.5, 0.0);
               pose.rotate(Axis.XP, tiltX * up);
               pose.rotate(Axis.ZP, tiltZ * up);
               pose.translate(-0.5, -0.5, -0.5);
               RenderType type = ItemBlockRenderTypes.getRenderType(s, false);
               SkillVisuals.block(mc, pose, buffers, s, type, rgb, light);
            }
         }
      });
   }

   private static void dustAt(BlockPos b, BlockState s) {
      for (int i = 0; i < 3; i++) {
         level()
            .addParticle(
               new BlockParticleOption(ParticleTypes.BLOCK, s), b.getX() + r().nextDouble(), b.getY() + 1.05, b.getZ() + r().nextDouble(), 0.0, 0.12, 0.0
            );
      }
   }

   public record Angles(float pitch, float yaw, float roll) {
   }

   public abstract static class Show {
      public Vec3 at;
      public final int life;
      public int age;

      public Show(Vec3 at, int life) {
         this.at = at;
         this.life = life;
      }

      public void tick() {
      }

      public boolean solid() {
         return false;
      }

      public abstract void draw(PoseStack var1, MultiBufferSource var2, Vec3 var3, float var4, float var5);
   }
}
